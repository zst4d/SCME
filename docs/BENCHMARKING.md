# SCME — Benchmarking and Testing Strategy

Three layers, in order of increasing confidence. A claim is only as strong as the
highest layer that supports it.

## Layer 1 — Synthetic Java benchmarks

Lightweight JUnit tests for isolated components (no Minecraft runtime, no threads
unless the component under test owns threads).

- Scheduling throughput, queue latency, worker utilization
- Thread contention and scheduling overhead
- Memory allocation overhead
- Identical workloads for every comparison; repeatable runs

Current coverage: `ScmeConfigTest` (worker budget rule for 1, 2, 4, 8, 16, 32
logical processors, plus override clamping). Scheduler benchmarks land with the
first scheduler component in Milestone 1.

## Layer 2 — Minecraft integration tests

SCME inside the real 1.20.1 runtime.

- Chunk generation correctness and loading behaviour
- Task dependency handling across `ChunkStatus` steps
- Main-thread safety (nothing main-thread-only moves to a worker)
- Worker scheduling behaviour against vanilla
- Compatibility with vanilla systems and other optimization mods

## Layer 3 — Real-world hardware tests

Physical low-core hardware. Primary test machine:

- Intel Core i5-3210M — 2 cores / 4 threads
- Intel HD Graphics 4000
- Linux

Metrics: chunk generation throughput, chunk loading latency, CPU utilization,
frame-time consistency, p95/p99 frame times, memory usage.

## Benchmarking rules

1. Never compare different workloads as if they were equivalent.
2. Separate CPU-bound generation performance from rendering performance.
3. Record Minecraft version, Java version, JVM arguments, and mod configuration
   with every result set.
4. Run multiple trials; report spread, not a single best run.
5. Always compare against vanilla Minecraft with the same setup.
6. C2ME is an optional comparison when compatible — never a dependency.
7. Do not claim improvements from synthetic benchmarks alone.
8. Preserve benchmark results across revisions so regressions are visible.
