# Fast development feedback

Use a dedicated branch `dev/fast/smoke/<topic>`, `dev/fast/core/<topic>`,
`dev/fast/ui/<topic>`, or `dev/fast/vision/<topic>`. Pushes of Android
changes run the read-only **Frost fast feedback** job; it selects only debug
JVM tests and never builds, signs, uploads, or publishes an APK. It uses
the existing verified Robolectric image cache.

Locally, from the repository root (Gradle/Android SDK required):

```sh
bash android-app/ci/fast-tests.sh smoke
bash android-app/ci/fast-tests.sh core
bash android-app/ci/fast-tests.sh ui
bash android-app/ci/fast-tests.sh vision
```

- **smoke:** own/team advice, local preference, defaults, diagnostics, Frost
  idle/appearance, permissions, specific ranking/opacity/menu/PiP, example UI
  and exact recognition parity tests.
- **core:** smoke plus all engine/model/service/update/relay tests.
- **ui:** smoke plus UI screen/navigation, mark/preview tests and fast PiP
  selection transitions.
- **vision:** smoke plus all vision tests and fixture checks.

Use `--dry-run` to print the selected command. Unknown profiles fail.
None of these is a release gate. The full **DraftCue Android** workflow,
including every release/debug JVM test, data/package verification and
owner-preview signing checks, runs unchanged on the release branch
`feat/instant-team-picks` before a private APK is saved. Do not merge or
publish on a fast report alone.

Measured 1.3 initial run: 485 debug tests in total; HudStylesTest consumed
11m39s and the vision package 2m20s. The targeted lane avoids the expensive
exhaustive renderer-transition suite unless the full gate is running.
The actual wall time of the new targeted workflow must be measured.

## 1.5 candidate

The smoke profile includes conditional own/teammate advice, eligibility and comfort preferences, verified ally swaps, per-rank explanations, grid-cache and portrait parity tests, alongside the permission and overlay regressions. A green smoke report allows the exact same tree to advance to the owner-preview branch for full CI; it does not authorize public release. If GitHub Actions has recovered from an incident but a run is still stuck in the queue, submit at most one verified retry and follow the new head. Do not alter application code or skip tests to work around a runner delay.

The shared Robolectric fetch script validates the pinned SHA-512 of cached and downloaded files before testing. It uses Google Cloud’s official Maven Central mirror first, then Maven Central itself with bounded retries. Both the fast and full workflows use the same script.

## Owner-preview critical path (next candidate)

The full gate uses six parallel JVM lanes: debug-rest, four exact HUD
method groups, and the unfiltered release suite. The Gradle filter and the
report validator share the manifest; a missing assigned method, duplicate,
new skip or lower-than-baseline total fails verification. A new test remains
in debug-rest until deliberately assigned. Historical run 52803002255
measured approximately 309 seconds per balanced HUD group, 316 seconds
for other debug tests, and 225 seconds for release; these are projections of
test execution only, not a measured next-candidate wall time.

The trusted long-lived owner branch may write Gradle's dependency/user-home
cache; other refs remain read-only. On a real owner-preview request, check-fork
retains the independent data validation while the exact package built by
owner-preview is checked for application ID and nonempty ranked data before
stable signing. Normal fork checks still assemble and verify their own APK.
The signed APK stays on the owner runner until the complete gate succeeds,
then becomes a private draft release asset, never a public Actions artifact.
No change to the public-release requirements.
