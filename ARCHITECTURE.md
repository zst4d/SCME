# SCME — Architecture

Single-module Fabric mod for Minecraft 1.20.1 (Java 17, official Mojang mappings).
No subprojects. No cross-version abstraction until a port is actually planned.

## Guiding principle

Efficient chunk processing through controlled concurrency, intelligent scheduling,
and minimal overhead. More threads do not automatically mean better performance,
especially on 2-core and 4-core hardware.

## Package layout

```
com.zst4d.scme
├── ScmeMod            common entry point; logs the resolved config. Milestone 0 only
├── config/
│   └── ScmeConfig     hardware-aware worker budget (pure value, owns no threads)
└── mixin/             Mixin classes (empty in Milestone 0)
src/test/
└── ScmeConfigTest     Layer 1 synthetic tests for the budget rule
docs/
├── THREADING.md       vanilla chunk pipeline: thread ownership, synchronization,
│                      safe and unsafe integration points (Milestone 0 findings)
└── BENCHMARKING.md    three-layer testing strategy and benchmark rules
```

## Scheduling model (design intent, not yet implemented)

Vanilla 1.20.1 already runs chunk generation, lighting, and loading on background
threads through a priority sorter (`ChunkTaskPriorityQueueSorter`) over per-stage
mailboxes (`worldgen`, `light`, `main`). SCME does not replace that pipeline.
Milestone 1 will propose **one** small, measurable change on top of it — candidates
are listed in [docs/THREADING.md](docs/THREADING.md#milestone-1-candidates) — and
nothing speculative will be implemented before that proposal is approved.

Design rules for any future scheduler work:

1. Bounded concurrency derived from `Runtime.availableProcessors()`, never unbounded.
2. Priority order comes from vanilla ticket levels — SCME does not invent its own
   ordering semantics.
3. At most one in-flight generation step and one in-flight lighting step per chunk
   position (vanilla already enforces this via its `acquired` set; SCME must not
   break it).
4. No global locks. Cross-thread handoff goes through the existing mailbox /
   `CompletableFuture` machinery.
5. Main-thread-only work stays on the main thread. Background workers only receive
   work that vanilla already proves is safe off the main thread.
6. Every scheduling decision is documented in this file before it is coded.

## Worker budget rule

Implemented in `ScmeConfig.automaticBudget` and unit-tested:

| Logical processors | Budget |
|---|---|
| ≤ 2 | 1 |
| ≤ 4 | 2 |
| ≤ 8 | 4 |
| > 8 | min(8, processors − 2) |

The budget is a **cap** for future SCME-controlled concurrency. It is not a count
of threads SCME creates today (it creates none). Vanilla's own background pool
(`Util.backgroundExecutor`, a `ForkJoinPool` sized `clamp(processors − 1, 1, 255)`)
already exists independently; see `docs/THREADING.md` for the full picture.

Rationale: on a 2-core / 4-thread machine the main thread, the render thread, the
IO pool, and garbage collection all compete for the same cores. Spending every
logical processor on chunk workers starves the main thread and inflates frame-time
tails (p95/p99), which SCME optimizes for — not just average FPS.

## Decisions log

| # | Decision | Reason |
|---|---|---|
| D1 | Target Minecraft 1.20.1, Java 17 | Approved target; mature Fabric tooling; Mojang mappings available; lightest baseline for the i5-3210M test machine |
| D2 | Official Mojang mappings, not Yarn | Project requirement; also eases a future port (26.x ships Mojang names) |
| D3 | Single module, one common source set | Keeps the initial project simple; no subproject or split source sets without demonstrated need |
| D4 | Milestone 0 changes no vanilla behaviour | Understand the existing pipeline before optimizing it |
| D5 | `ScmeConfig` as a pure record with a tested budget rule | The one piece of logic Milestone 0 needs; gives Layer 1 tests something real to verify |
