# SCME — Streamlined Chunk Management Engine

A Fabric optimization mod for Minecraft that improves chunk loading and generation
performance on low-core-count CPUs through **controlled concurrency**: bounded worker
budgets, priority-aware scheduling, and minimal synchronization overhead.

SCME is an independent alternative to C2ME — not a fork and not a replacement.
Where C2ME focuses on aggressive concurrent chunk processing, SCME caps background
work to what the hardware can sustain, because on 2-core and 4-core machines extra
threads usually mean more contention, not more throughput.

## Status

**Milestone 0 (investigation only).** The mod scaffolds and builds. It changes no
vanilla behaviour yet — there is no scheduler and no Mixin behaviour active.
See [ROADMAP.md](ROADMAP.md) for phases and [docs/THREADING.md](docs/THREADING.md)
for the vanilla chunk pipeline investigation that Milestone 1 will build on.

## Hardware targets

| Class | Logical threads | SCME worker budget |
|---|---|---|
| 2 cores / 2 threads | 2 | 1 |
| 2 cores / 4 threads (primary test machine) | 4 | 2 |
| 4 cores / 4 threads | 4 | 2 |
| 4 cores / 8 threads | 8 | 4 |
| Modern high-core-count | 16+ | up to 8, headroom kept for main/render threads |

The budget rule is implemented in `ScmeConfig` and covered by JUnit tests.
A user override is available via the `scme.workerBudget` system property and is
always clamped to `[1, availableProcessors]`.

## Requirements

- Minecraft **1.20.1** (initial target)
- Java **17**
- Fabric Loader ≥ 0.16.14
- Fabric API 0.92.2+1.20.1 (included as a mod dependency)

## Build

```bash
java -version   # must be 17
./gradlew build
```

Output: `build/libs/scme-0.1.0-SNAPSHOT.jar`

Run the Layer 1 synthetic tests with `./gradlew test`.

## Performance claims and benchmarking

SCME does not claim performance improvements without measurements. Testing follows
a three-layer strategy — synthetic Java benchmarks, Minecraft integration tests, and
real-world hardware tests on an Intel Core i5-3210M (2 cores / 4 threads, Linux).
See [docs/BENCHMARKING.md](docs/BENCHMARKING.md).

## Compatibility

SCME is independent of C2ME. Compatibility with other optimization mods is
investigated before any integration is implemented. SCME avoids invasive changes
to unrelated rendering and gameplay systems.

## License

MIT — see [LICENSE](LICENSE).
