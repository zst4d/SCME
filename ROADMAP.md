# SCME — Roadmap

## Milestone 0 — Investigation (current)

- [x] Scaffold the Fabric mod for Minecraft 1.20.1 (Java 17, Mojang mappings,
      Fabric Loader 0.16.14, Fabric API 0.92.2+1.20.1) and build it successfully
- [x] Investigate vanilla 1.20.1 chunk management and generation pipeline from
      decompiled sources — see [docs/THREADING.md](docs/THREADING.md)
- [x] Document thread ownership and synchronization; mark safe/unsafe integration points
- [x] Layer 1 test harness (JUnit) with the first real test: the worker budget rule
- [ ] Run `./gradlew runClient` smoke test on a development machine

## Milestone 1 — First scheduling improvement (to be proposed)

One small, independently reviewable change, chosen from the candidates in
`docs/THREADING.md` once its findings are reviewed. Likely shape: cap SCME-controlled
concurrency to the `ScmeConfig` budget on low-core machines, measured against vanilla
with identical workloads (Layer 1 + Layer 2, then Layer 3 on the i5-3210M).

No scheduler rewrite. No speculative optimizations.

## Later milestones

- Priority/latency refinements based on measured queue behaviour
- Compatibility investigation with other optimization mods (including optional
  C2ME comparison runs — never a dependency)
- Port to a newer Minecraft version when there is a demonstrated need

## Testing strategy (applies to every milestone)

Three layers, in order of confidence:

1. **Synthetic Java benchmarks** — isolated scheduling components, identical
   workloads per comparison. Rapid feedback only; never proof of real gains.
2. **Minecraft integration tests** — correctness inside the real runtime:
   generation, loading, dependencies, main-thread safety, vanilla compatibility.
3. **Real-world hardware tests** — Intel Core i5-3210M (2C/4T, Intel HD 4000,
   Linux). This layer decides whether SCME actually delivers its benefits.

Full rules in [docs/BENCHMARKING.md](docs/BENCHMARKING.md).
