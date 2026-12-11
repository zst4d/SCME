# Vanilla 1.20.1 chunk pipeline — threading investigation

Findings from the decompiled Minecraft 1.20.1 sources (official Mojang mappings,
via Loom). No code was changed for this investigation. Class and method names below
are the Mojang-mapped names used in this project.

## The short version

Vanilla already has a priority-aware, mailbox-based chunk scheduler. Chunk
generation and lighting run on background threads; ticket bookkeeping and chunk
promotion run on the main thread. The clearest SCME-relevant fact:

> `Util.makeExecutor` sizes the shared background `ForkJoinPool` at
> `clamp(availableProcessors - 1, 1, 255)` — every logical processor except one.
> On a 2-core / 4-thread machine that is 3 background workers competing with the
> main thread, the render thread, the IO pool, and the GC.

That is the contention point SCME exists to address, with a **cap**, not with more
threads.

## Thread pools in play

| Pool | Created by | Size | Used for |
|---|---|---|---|
| `Util.backgroundExecutor()` | `Util.makeExecutor("Main")` | `clamp(processors - 1, 1, 255)` `ForkJoinPool`, async mode | worldgen mailbox, light mailbox, sorter mailbox, distance-manager sorter, chunk NBT read/upgrade, profile cache |
| `Util.ioPool()` | `Util.makeIoExecutor()` | cached thread pool, unbounded | region file IO (`ChunkStorage`), save/load |
| Main thread | server/client thread | 1 | ticking, ticket updates, promotions, `protoChunkToFullChunk` completion |
| Common pool | JDK default | `processors - 1` | incidental `CompletableFuture` stages without an explicit executor |

Notes:

- Vanilla's cap for the background pool is the `max.bg.threads` system
  property (`Util.getMaxThreads`, valid range 1–255, default 255). It caps the
  pool size but is global and manual.
- On single-processor machines vanilla falls back to a direct executor
  (`MoreExecutors.newDirectExecutorService`), which runs background tasks inline.

## Mailboxes and the sorter

`ProcessorMailbox` is the core primitive: a `ConcurrentLinkedQueue` behind an
`AtomicInteger` status word (closed bit + scheduled bit). `tell()` enqueues and
dispatches `this` to the backing executor once; `run()` polls tasks until the
queue drains **one pass** (`pollUntil(i -> i == 0)`), then re-registers. There is
no lock. Each mailbox processes its queue from **one dispatcher thread at a time**,
in FIFO order (`StrictQueue.QueueStrictQueue`).

Three mailboxes matter for chunks, created in the `ChunkMap` constructor:

| Mailbox | Dispatcher | Work queued |
|---|---|---|
| `"worldgen"` | background executor | `ChunkStatus.generate(...)` steps per chunk |
| `"light"` | background executor | `ThreadedLevelLightEngine` light tasks |
| `"main"` (handle over `BlockableEventLoop.tell`) | main thread event loop | completion stages that must touch level state (`protoChunkToFullChunk`, `prepareTickingChunk` continuations) |

All three sit behind one `ChunkTaskPriorityQueueSorter`:

- It owns a `ChunkTaskPriorityQueue` per mailbox, keyed by priority level
  (ticket level, `ChunkLevel.MAX_LEVEL + 2` levels) and then by chunk position
  (`Long2ObjectLinkedOpenHashMap`, insertion ordered).
- Its internal mailbox (`"sorter"`, a `StrictQueue.FixedPriorityQueue(4)`) runs on
  the **same background executor** and serializes submit/release/poll decisions.
  Queue mutation therefore happens on sorter-mailbox threads, not on arbitrary
  caller threads — callers only `tell()` the sorter.
- A per-chunk `acquired` set enforces vanilla's key invariant: **at most one
  in-flight generation step and one lighting step per chunk position**. `pop()`
  returns `null` once `acquired.size() >= maxTasks` (`Integer.MAX_VALUE` for the
  chunk sorter, so the sorter itself never stalls submission; the practical limit
  is the mailbox drain behaviour plus pool size).
- `resortChunkTasks` moves a chunk's queued work between priority levels when its
  ticket level changes, preserving FIFO order within the chunk.

The `DistanceManager` keeps a **second, separate** sorter on the same executor with
`maxTasks = 4` for the player-ticket throttler. Releases flow back through
`mainThreadExecutor`, so ticket removal itself stays on the main thread.

## Generation pipeline, step by step

`ChunkHolder.getOrScheduleFuture(status)` asks `ChunkMap.schedule(holder, status)`
once per unfinished `ChunkStatus`. Ticket levels decide which statuses are
scheduled at all. The statuses run `EMPTY → STRUCTURE_STARTS → STRUCTURE_REFERENCES
→ BIOMES → NOISE → SURFACE → CARVERS → FEATURES → INITIALIZE_LIGHT → LIGHT → SPAWN
→ FULL` in enum order; each step
either loads (chunk already reaches that status on disk) or generates.

| Step | Where it runs | Thread owner | Notes |
|---|---|---|---|
| Ticket add/remove, distance updates (`DistanceManager.runAllUpdates`) | main thread tick | **main only** | `tickets`, `playersPerChunk` are plain fastutil maps — no synchronization. Never call off-thread. |
| `ChunkHolder.updateFutures` | main thread (from `runAllUpdates`) | main only | Computes generation/full status from ticket level; schedules promotions. |
| `scheduleChunkLoad` (`EMPTY`): file read | IO pool (`IOWorker` mailbox on `Util.ioPool()`), then NBT upgrade on the background pool (`readChunk` → `thenApplyAsync(..., backgroundExecutor)`) | background (IO + pool) | `thenApplyAsync(..., mainThreadExecutor)` for the `ChunkSerializer.read` + `createEmptyChunk` part — **main thread**. |
| `scheduleChunkGeneration`: dependency range future | main-thread mailbox | main | `thenComposeAsync(..., worldgenExecutor)` — the scheduling body itself runs on a worldgen pool thread; main state is only touched through the main mailbox and main executor below. |
| `ChunkStatus.generate` body (noise, features, structures per status) | `worldgenMailbox` via sorter | **background pool** | CPU-bound. This is the work SCME wants to budget, not multiply. |
| `ChunkStatus.load` body | caller thread (usually main or the completing stage) | varies | Only taken when the chunk on disk already satisfies the status. Do not assume a thread. |
| LIGHT status ticket | `DistanceManager.addTicket` | main | Adds a light ticket; enables the light engine path. |
| `ThreadedLevelLightEngine` tasks | `"light"` mailbox via sorter; engine stages run as `supplyAsync(..., addTask)` onto the light mailbox | background pool | Sorter acquires per chunk. |
| `protoChunkToFullChunk` (FULL promotion) | `mainThreadMailbox` stage, then main executor | main | Creates `LevelChunk`, registers block entities, tick containers. Main-thread-only by construction. |
| `prepareTickingChunk` / `prepareAccessibleChunk` | main mailbox + main executor | main | `postProcessGeneration`, `startTickingChunk`, chunk packets to players. |
| Save (`ChunkHolder` save dependency chain) | IO pool via `ChunkStorage` | background (IO) | `chunkToSave` future chains generation futures; ordering enforced by future composition, not locks. |

`CompletableFuture` notes that matter for SCME:

- `generate()` uses `thenApply` (no executor) on the generation future, so the
  status-set + profiler finish run on whichever thread completed the step —
  in practice a worldgen pool thread.
- `scheduleChunkGeneration` runs its scheduling body via
  `thenComposeAsync(..., worldgenExecutor)`, i.e. on a worldgen pool thread.
  SCME must not assume completion-thread identity anywhere downstream of that call.
- Exceptions during generation are caught, wrapped in a `CrashReport`, rethrown on
  a background thread, **and** rethrown on the main thread via
  `mainThreadExecutor.execute(...)`. Any SCME scheduling change must preserve this
  crash visibility.

## Synchronization inventory

- **No `synchronized` blocks** exist in `server.level` or `util.thread` pipeline
  classes. Synchronization is: `ConcurrentLinkedQueue` (mailbox queues),
  `AtomicInteger`/`AtomicReferenceArray` (mailbox status, `ChunkHolder.futures`),
  `volatile` (chunk futures, `ChunkTaskPriorityQueue.firstQueue`), completion
  futures, and single-threaded mailbox draining.
- `BlockableEventLoop.managedBlock` lets the main thread help drain its own queue
  while waiting (`pollTask` loop, `Thread.yield` + `parkNanos(100µs)` in
  `waitForTasks`). This is how a `getChunk` call from a worker re-enters main-thread
  work — SCME workers must respect it, never block on it in a new way.
- `ServerChunkCache.getChunk` from a non-main thread submits to the main-thread
  processor and `join()`s. Any new background worker that calls back into chunk
  lookup can deadlock against a saturated main queue. Treat as unsafe (below).

## Safe integration points

| Point | Why it is safe | SCME use |
|---|---|---|
| `ScmeConfig` budget at startup (no behaviour change) | Pure computation; creates no threads | Milestone 0 (done) |
| Observing executor/queue sizes via existing metrics (`ProcessorMailbox.profiledMetrics`, event-loop pending counts) | Read-only, already exposed | Layer 2 instrumentation later |
| Capping the `maxTasks` argument of the chunk sorter **with vanilla semantics intact** | `pop()` already refuses work beyond the cap; raising/lowering the cap only changes how many chunks are in flight | **Milestone 1 candidate #1** — in-flight window is the controlled-concurrency knob on low-core machines |
| Adjusting the player-ticket throttler cap (`maxTasks = 4` in `DistanceManager`) | Same mechanism; throttles how fast new player tickets become generation work | Milestone 1 candidate #2 |
| System-property / config surface for the budget (`scme.workerBudget`) | No vanilla state touched | Already stubbed in `ScmeConfig` |

## Unsafe integration points (do not touch without proof)

| Point | Why it is unsafe |
|---|---|
| `DistanceManager` ticket maps and trackers | Main-thread-only plain maps. Off-thread access corrupts state silently. |
| `ChunkHolder.futures` replacement / `updateFutures` | Drives promotion/demotion; wrong-thread writes break the save-dependency chain. |
| `protoChunkToFullChunk`, `prepareTickingChunk`, packet sending | Main-thread level mutation and client packets. |
| `ChunkStatus.load` thread assumptions | Caller-thread dependent; moving it changes races vanilla deliberately avoids. |
| Calling `ServerChunkCache.getChunk` / `getChunkFuture` from new workers and joining | Re-enters the main event loop via `managedBlock`; deadlock risk under load. |
| Replacing the sorter or mailboxes wholesale | Priority, acquire/release, and resort semantics are subtle and load-bearing; a rewrite is exactly what SCME's principles forbid before measurement. |
| Adding threads on top of `backgroundExecutor` + IO pool | Double-subscribes the same cores; worsens the contention SCME targets. |

## Milestone 1 candidates

To be proposed formally after this document is reviewed. In priority order:

1. **In-flight window cap.** Lower the chunk sorter's `maxTasks` from
   `Integer.MAX_VALUE` to a `ScmeConfig`-derived budget on low-core machines, so
   at most N chunks generate/light concurrently. Hypothesis: identical throughput,
   lower contention, better p95/p99 on 2C/4T and 4C/4T. Measure: Layer 1 synthetic
   sorter test → Layer 2 in-game generation throughput/latency → Layer 3 i5-3210M.
2. **Ticket throttler tuning.** Budget-aware value for the distance-manager
   throttler cap (currently 4) so ticket admission does not spike generation
   bursts after teleports.
3. **Nothing else.** If 1 and 2 do not measure well, SCME stops and reports that,
   rather than reaching for speculative optimizations.

## Open questions for Milestone 1 design

- Does lowering `maxTasks` below the pool size actually reduce contention, or does
  the mailbox drain pattern (one pass, then re-register) already self-limit? Needs
  a Layer 1 experiment against the real sorter classes before any Mixin.
- How does the client singleplayer path differ (same `ChunkMap`, integrated server
  thread = main thread)? The budget must apply identically on both sides.
- Interaction with vanilla's `-Dmax.bg.threads` property: SCME config should
  compose with it, not fight it.

## Sources

Decompiled 1.20.1 (Mojang mappings) classes read for this investigation:
`Util`, `ProcessorHandle`, `ProcessorMailbox`, `StrictQueue`,
`BlockableEventLoop`, `ChunkTaskPriorityQueueSorter`, `ChunkTaskPriorityQueue`,
`DistanceManager`, `ChunkHolder`, `ChunkMap`, `ServerChunkCache`,
`ThreadedLevelLightEngine`, `ChunkStatus`.
