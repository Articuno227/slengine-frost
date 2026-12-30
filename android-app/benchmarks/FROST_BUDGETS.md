# Frost performance verification

This is a development protocol, not a claim of device-wide acceleration. Preserve
accuracy, the existing API and cache contract, and the player's ability to use the game.

| Metric | Reference: private Frost 1.5 test 22 | Verify next candidate |
|---|---:|---|
| Full JVM job duration | 32m37s; 555 debug + 344 release cases | Six balanced shards; historical critical path ~5m16s of tests, actual wall time pending. No missing or newly skipped tests. |
| Signed APK build | 3m34s Gradle build; signed ~4m after runner start | Target 8–12m to verified private APK including full CI, conditional on available runners; same runner class, warm/cold distinguished. |
| Download size | 18,517,259 bytes | Signed universal APK, asset hashes and all supported ABIs preserved |
| Ranked table payload | 468,308 bytes compressed, DCQ1 | Exact reconstruction of all 594,072 signed values; no ranking changes |
| Rank-table load (desktop JVM) | p50 14.955ms, p95 23.976ms | DCQ2 measured p50 8.243ms, p95 14.588ms; repeat on comparable hardware |
| End-to-end on phone | Not established | Local consented technical timing, identical replay captures where possible |
| Game FPS, CPU, RAM, battery/heat | Not established | Device-side measurement in comparable gameplay; never infer from desktop timings |

## Gates

- A faster CI may split work over independent runners. Retain the complete set of
  checks and verify disjoint test identities, allowed skips, and release gate.
  Materialize screenshots only when necessary; discarded test frames must still
  exercise production rendering and retain the assertions.
- For recognition, compare known captured or synthetic input frames with exact
  placements/identities and negative controls. Never relax identification merely
  to get more hits. Measure steady and moving workloads separately.
- For ranking/data layouts, compare exact decoded values, recommendations and
  status. Keep compatibility or fall back for data that violates a compact encoding
  invariant. Do not extend an expired data window without valid new evidence.
- Separate local/retained/server response sources in timing summaries. No new
  API calls, polling, background refresh, screenshot uploads, or central telemetry.
- Technical measurements are optional and local; they are disabled by default and
  store only aggregate duration counts, not screenshots or player data.
- Compare APK bytes against the signed reference, not source file sizes. Do not
  remove an ABI, model, font, license, or other functional asset without review.
  The universal APK remains the supported primary artifact.

## Real-device acceptance

1. Update the installed private candidate without changing its signing key or app ID.
2. Check new permission and update UI, overlay/tap-through, and whole draft flow.
3. If the owner elects to enable local performance measurements, clear them before
   the comparison, record several normal drafts under similar conditions, and
   inspect p50/p95 and sample count after stopping Live. No automatic transfer.
4. Report results by phase/source and separately assess game smoothness, heat and
   responsiveness. A frame-to-analysis or accepted-pick-to-answer time is not
   the true time from on-screen pixel appearance to rendered recommendation.
5. Only publish the exact tested signed APK after explicit owner approval.
