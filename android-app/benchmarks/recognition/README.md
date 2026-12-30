# Recognition fixture replay (desktop JVM)

Run from a checkout containing the recognition improvement (commit
same analyzer changes as the [upstream-ready patch](https://github.com/Articuno227/slengine-frost/commit/749f743effa600f85782231e270aabaf8ffcfa84)):

```sh
android-app/benchmarks/recognition/run.sh
# For offline operation, supply the directory of compiler dependency jars listed in compiler-dependencies.txt:
KOTLIN_JARS_DIR=/path/to/jars android-app/benchmarks/recognition/run.sh 10
```

Requires Git history containing the baseline
`ddfe662616724793c9538f7d4b2d124cd8630bd2` (analyzer identical in
`acedab60294e502facc99290fc85a2118a213f9f` used for original measurement), Bash, JDK 17+, and curl/network unless exact compiler dependencies
are cached. The script builds the baseline class from git history, with its
class name changed and unchanged shared value-type definitions reused. It
compiles both analyzers in the same JVM with Kotlin 2.0.21. No APK, Android
SDK, CI, production dependencies or uploaded input is involved.

The actual source files exercised include the candidate and baseline
`DraftFrameAnalyzer`, production `vision/core`, `ReferenceEngine` and
`BrawlerCatalog`, and repository `TestAssets` with bundled reference vectors
and all 17 JPEG screenshots, downscaled identically to existing tests.
`Models.kt` and `Matcher.kt` are benchmark-only substitutes for Android-linked
wrappers: team enum, static default map catalog (copied at baseline), in-memory
reference matcher and buffer shape. The dynamic map service is not exercised.
The same wrappers and engine are used on both sides. No private data is used.

Initial measurement: Debian OpenJDK 21.0.13.1 (64-bit HotSpot, x86_64), virtual
AMD EPYC 9V74, shared environment; heap 1–2 GiB. Both sides run alternated per
pair in fresh JVM per scenario. Exact timings vary with CPU load/JIT/GC.
The recorded initial console summaries are in `fixture-replay.txt`,
`hover-replay.txt` and `parity-tests.txt`. Fixture replay is 4 warm-up rounds,
10 measured rounds, 17 screenshots each, one fresh and two immediately repeated
analyses per fixture. The changed-hover replay is 20 warm-up rounds, 50 measured
rounds, four actual same-draft screenshot fixtures (empty, Frank, Bea, Leon)
sequenced synthetically, not a captured lock transition. Each scenario asserts
matching recognition fingerprints including portrait vectors hashed by content;
fixture replay also asserts full exact float equality for both descriptor types
on 3,400 deterministic random crop bounds each. Fingerprints do not constitute
a comprehensive accuracy audit; exact descriptor equality separately covers
the modified functions. Percentiles use nearest rank of measured per-analysis
wall-clock time (no image decode included).

| Scenario | Samples per side | p50 old → new | p95 old → new |
|---|---:|---|---|
| Fresh analyzer | 170 | 36.509 → 29.462 ms (1.24×) | 75.140 → 65.460 ms (1.15×) |
| Cached same screenshot | 340 | 7.836 → 2.683 ms (2.92×) | 24.078 → 23.397 ms (1.03×) |
| Changed-hover sequence | 200 | 14.003 → 8.050 ms (1.74×) | 34.030 → 26.131 ms (1.30×) |

994 paired fingerprints matched including warm-up, and 6,800 exact crop
comparisons passed. A separate JUnit run (12 tests) passed the descriptor
parity regression plus existing draft-place and lock-flash fixture tests.
This is recognition-only evidence on desktop JVM, not end-to-end 2× speed,
actual Android thermals, game FPS, network/server or lock-to-advice latency.
