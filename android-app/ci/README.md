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
