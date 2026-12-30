# Slengine Frost ❄️

English (primary) · [Українська](README.uk.md)

**An experimental, private Android fork of Slengine focused on fast team recommendations during Brawl Stars ranked drafts.**

Frost helps players make the most of the short window when a teammate is about to pick. It reads the draft from the screen, prepares a provisional team recommendation in advance, and updates the advice as the draft is confirmed. Players remain in control of their decisions and submit suggestions manually.

> Slengine Frost is the working name of a private test fork of [Slengine](https://github.com/Slesta21/slengine-ios), not an official release or a separate commercial product. Server-side evaluations are provided by [Slesdrafts](https://slesdrafts.com).

## What's different in Frost

- **Team Pick:** provisional recommendations for the next team turn, including double picks.
- **Overlay styles:** provisional team cards and confirmed TEAM/SUGGEST cards across all overlay styles; personal picks and YOU + MATE may use the regular recommendation layout.
- **Built-in demonstration:** the Live screen shows a Team pick example without needing to open the game.
- **Live status:** see whether Frost is waiting for a draft, map, confirmed pick, or evaluation. Demo data is clearly distinguished from live data.
- **Local recommendations:** when sufficiently recent local data is available, Frost can provide provisional advice before the server responds, without inventing win rates.
- **Frost UI:** a deep navy palette, icy accents, a custom snowflake icon, and visible app name and installed version.

## 1.2 development

- The release name is controlled by `android-app/version-name.txt` (`1.2`). Android's integer `versionCode` continues to increase with CI runs. Failed builds and unrelated branches do not advance the public-facing Frost name.
- The floating menu keeps sizing, filters, touch lock, minimize and stop actions; style changes stay in the app's Overlay settings, preventing accidental switches in a live draft.
- **Frost overlay:** choose Frost under Overlay; its fixed, resizable panel reserves separate space for the actionable team/own-pick advice and up to three current ranked choices. It displays up to two actual server-provided reasons for the first ranked choice if available, never a fabricated reason for a local or forecast-only tip. The new layout is recommended for phones on fresh installs; prior style choices remain intact.
- **Material You:** Settings → App → Wallpaper colors (Material You) uses a cached Android 12+ wallpaper accent for app chrome when contrast is sufficient, with an optional fixed Frost palette. Native HUD and team/grade colors remain unchanged.
- **Draft Diagnostics:** Settings → Not working? → Copy error report includes a bounded session-only journal of sampled frame-analysis and accepted-lock-to-advice-state times, source and context counts, p50 and p95 with sample sizes. Advice availability in state is not the same as pixels drawn on screen. No pictures, names, automatic upload, or persisted diagnostic history.
- **Stable private signing:** a private signing secret is configured for owner previews. The first APK signed with the new key requires reinstalling older one-time-key test builds; subsequent builds signed with the same key can update in place. The combined 1.2 owner-preview CI verified the configured certificate.
- **Separate verified advice:** dedicated own and teammate slots, plus a truthful unknown-slot state. Current and next advice are independently classified. Server rankings keep their supplied rank, scores and reasons; mismatched board/pool results, unavailable picks and unsupported pair assignments are not used. Choose the Frost overlay to see both roles and ranked alternatives side by side.
- **Recognition optimization:** reduce repeated crop indexing and replace per-channel median sorting with exact histograms. [Reproducible JVM benchmark](android-app/benchmarks/recognition/README.md) on 17 repository screenshots and changed-hover sequences found 6,800 identical crop vectors, 994 paired recognition fingerprints matching and 12/12 selected tests passing. This is analyzer-only on desktop JVM:

  | Scenario | p50 before → after | p95 before → after |
  | --- | --- | --- |
  | Fresh | 36.51 → 29.46 ms (1.24×) | 75.14 → 65.46 ms |
  | Cached | 7.84 → 2.68 ms (2.92×) | 24.08 → 23.40 ms |
  | Changed hover | 14.00 → 8.05 ms (1.74×) | 34.03 → 26.13 ms |

  A 2× end-to-end improvement is a target, not a verified result. Compare the same real draft conditions, device, overlay style and sample sizes; report timing and recognition accuracy separately. The standalone [upstream-ready vision patch](https://github.com/Articuno227/slengine-frost/tree/upstream/vision-performance) contains only these recognition changes and tests, with no Frost UI or release settings.
- Functional changes are developed separately from Frost branding, theme and release settings so they can be reviewed for a clean upstream contribution. No upstream pull request has been submitted.

The [combined 1.2 CI](https://github.com/Articuno227/slengine-frost/actions/runs/52729788068) passed package validation, JVM unit tests and owner-preview signing. The unpublished APK is undergoing phone testing.

## 1.3 private build candidate

- **In-app settings redesign:** Overlay now has fixed Style, Display, Marks and Behavior sections, with readable controls, a single real selected preview, light static style silhouettes, explicit selection, and an always-available full-size preview. Live and general Settings link to it instead of duplicating controls. Previously saved style and sizing remain; the app's 12 translated locale dictionaries retain identical keys.

- **Grid recommendations:** a large confirmed team recommendation no longer suppresses up to three verified ranked alternatives. Alternatives retain their original numbers, including gaps where unavailable choices were filtered out. No ranks are borrowed from next-turn, local, stale or opponent results. Repeated reads of the same HUD state reuse its recommendation map.
- **Overlay defaults:** fresh installs and Reset overlay enable Mark in the game / Best one large, 40% see-through background and Read through the window (single-app capture requires Android 14+ and selecting Brawl Stars at the system prompt). Existing explicit choices remain; retired match hiding and dimming are always off. Disable game marks if the device heats up or the game stutters.

- **Extended Material You:** background, cards and raised app surfaces use a cached dark Monet palette on supported Android 12+ devices; the fixed Frost palette remains the fallback. Palette generation runs when the app configuration or preference changes, with bounded contrast checks and no per-frame work. Native overlays and team colors are unchanged. Actual device CPU/memory impact is not yet measured.

- **APK size audit:** `python android-app/benchmarks/apk_size.py source` accounts for source assets; `python android-app/benchmarks/apk_size.py archive NEW.apk --baseline OLD.apk --require-preserved` compares actual archived bytes, DEX, native ABIs, and hashes of protected resources. The 1.2 source assets/fonts/raster files totaled 3,740,489 bytes before packaging; generated ranked data is expected to be 1,189,108 bytes. These are not the final APK or installed size. Existing release shrinking/compression stays enabled; no recognition models, supported ABI or data has been removed just to reach a size target.

- **Personal recommendations:** manually mark less-comfortable brawlers; a separate own-single-pick suggestion can prefer a near-tied alternative without excluding the brawler or altering the server rank, model chance, points or reasons. Up to the first four verified parsed rows are considered; manual preference can trade at most two percentage points of model chance, profile familiarity is a much weaker 0.5-point maximum signal. Only a verified current own single turn can personalize. Teammate-only, opponent, unknown-slot, double-pick, forecasts and local advice remain unchanged.
- **Connected profile familiarity:** cached relative trophy observations only, age/coverage/sample safeguards; not a measured win rate or a claim of skill. No new live API calls. The existing profile endpoint does not provide per-brawler Ranked battle history and the stored draft archive lacks linked actual outcomes. Teammate identities/inventories are not reliably available before picks, so teammate profiling is not implemented. Low or missing trophies are neutral, not penalized.

- **Permission setup:** first guided launch after accepting the terms opens app information through an explicit action, explains restricted settings, offers overlay access and requests optional notifications once on Android 13+. Android grants remain under user control; permission setup never starts screen capture. Skip is remembered and Settings can reopen the setup.

- **Team plan and idle feedback:** the plan keeps verified current/next roles, known locked roster and candidate role facts separate from ranked alternatives. No role is claimed mandatory for a map; finished tactical advice is shown only when it belongs to the confirmed draft. Frost collapses to 192×48dp while waiting outside a recognized draft and expands for a draft, notice or menu. It does not hide the finished match view.
- **Opacity:** Frost shell and internal cards share the selected background alpha (40% transparency = 60% opacity) without double layering; text and portraits stay opaque. The menu lock shortcut is removed, but Tap through remains available in Settings and the active unlock control remains.
- **Documentation screenshots:** three synthetic app UI views collected by the existing CI test report, to be inspected before inclusion in the repository README.
- **Verified 1.2 APK baseline:** 18,459,915 bytes, configured stable certificate; the three bundled native OCR ABIs total 12,402,527 compressed bytes. Universal architecture support and offline OCR are preserved. A device-specific ARM64 distribution could save about 8 MB of archive members, but is not substituted for the universal APK. Installed size and runtime speed need separate device measurement.

The private 1.3 preview passed [CI](https://github.com/Articuno227/slengine-frost/actions/runs/52745075986) (486 debug and 290 release test executions, two skipped in each, zero failures; suites overlap). The signed universal APK was 18,476,299 bytes (+16,384 bytes / +0.09% compared with 1.2). Compressed DEX shrank by 6,387 bytes; all three native ABI libraries, OCR assets and ranked data were preserved. Phone testing and end-to-end latency remain separate from CI results.

## 1.4 development snapshot (private testing only)

- **Control centre:** primary Live controls before the demo, static Material navigation, dedicated Overlay sections and settings destinations. Removing whole-page graphics recording avoids recurring shader and navigation animation work; dark Monet remains available.
- **Permissions:** the setup can be reopened from Live and Settings, and a missing/revoked overlay permission is not treated as granted merely because setup was skipped. Notifications stay optional.
- **Rendering:** a single HUD geometry snapshot per draw/interaction and a bounded exact text-fit cache reduce repeated work. Bulk-read the short RGBA plane path and crop directly from the stride-aware frame. Synthetic desktop 1488×670 fallback copy: p50 1.060 → 0.215 ms, p95 1.710 → 0.523 ms, identical 996,960 pixels and no temporary ~4 MB array per fallback frame. Normal native path unchanged. Not a whole-app or phone-speed result.
- **Transport:** coalesce simultaneous identical GETs (including failed responses) with the same five-minute completed-cache freshness and size limit; reuse the existing HTTP client, remove automatic evaluation/grade retry loops and startup portrait prefetch, avoid unused owner-filter rebuilding, and cancel obsolete prefetch waiters at draft reset. No new endpoint, polling or live-server benchmark. Inherited automatic account/lobby and vector refresh, repeated connection/grade attempts, and bulk portrait prefetch were removed with owner approval. Exact lobby Elo and set score are no longer fetched automatically; saved own profile and familiarity remain. Optional individual manual actions update maps, boosts and recognition base/standard data, with no refresh-all or retry loop. Successful identical GET replies are cached in memory up to five minutes (32 entries); profile and validated asset data stay on the device. Each Slesdrafts HTTP exchange gets the Frost identifier, including redirects; 429 stops server calls and honors a valid Retry-After if supplied, otherwise remains stopped until the maintainer clarifies the reset. 503 stops all Slesdrafts requests for five minutes. Both limits survive process restarts. Existing rankings and response filtering retained.
- **Release policy:** written permission from Slesta was provided on 30 December 2026, subject to his conditions. Separate package/signature, Frost-only release/update source, attribution, no additional server load or tracking, no monetization, and manual phone testing before publishing the exact verified APK. The user must approve public promotion separately.
- **Validation:** isolated local graphics JVM 5/5 and network/core JVM harness passed on the experimental branch with narrow desktop stubs as needed. The first integrated Android test-only lane passed 104/104 with zero failures or skipped (run 52756732640), before the server-contract changes. Seven separate local JVM checks for the header and limits passed. The final integrated test-only lane and real-device installation, update, rendering, full draft, latency and performance are still to be verified. No APK has been assembled or released from this snapshot.

## 1.5 private candidate (awaiting CI and phone testing)

- Active Frost overlay uses 326 × 168 dp (16% less area). Each of the three current ranked recommendations shows its own first positive server reason when supplied; no reason is invented, no extra API call is made, and a duo's reason belongs to the pair.
- During an opponent turn, conditional advice for a known upcoming own, teammate or mixed allied turn uses the valid local table on the confirmed board, only if the candidate stays available. Own predictions respect the locally verifiable eligible pool and are withheld if evidence is missing. Observed forecast/server advice takes precedence.
- Physical ally assignments are tracked separately from chronological picks; verified swaps update the player's local build without reevaluating the unchanged roster.
- Settings has a dedicated Overlay behavior destination; Tap through defaults on, explicit existing values are retained, and the window lock remains available. Permission setup keeps Continue reachable and offers optional installation access.
- The default adaptive launcher icon uses Android 12+ wallpaper palette resources (light/dark), retains the original snowflake and Android 8–11 fallback, and provides an unchanged monochrome layer for system themed icons. The launcher controls the global themed-icons setting. No runtime work or additional permission.
- History portraits allow editing local comfort preferences without reevaluating previous drafts.
- Astra's local-performance branch adds three optimizations: exact-pixel/scale grid reuse, indexed portrait matching and fewer redundant mark projections/redraws. Reported desktop JVM p50: pick matching 0.890 → 0.354 ms (2.51×), ban matching 6.526 → 3.757 ms (1.74×), changed request on the unchanged grid 15.945 → 0.407 ms (39.16×). First frame 52.566 → 49.571 ms; repeated analysis 5.658 → 5.740 ms; no proven gain when pixels changed. 26/26 separate local tests, 102 identical frame analyses and 2,400 identical draw sequences were reported; actual phone FPS/response remains unmeasured. No new API calls.
- Recovery tests: 50 targeted local JVM advice tests, 54 swap/recognition tests, 9 permission-state and default-setting tests and 4 comfort/explanation tests passed in separate desktop harnesses. Full Android compilation, renderer regressions and real-device performance are pending. No public APK is authorized; the candidate requires CI and a complete real-phone test before promotion.

## Quick start

Requires **Android 8 or later**. The unchanged package ID, `io.github.articuno227.draftcue`, allows the original Slengine and the test fork to remain installed separately.

1. The fork owner can download `SlengineFrost.apk` from the [draft release](https://github.com/Articuno227/slengine-frost/releases) while signed in to GitHub. There is no public Frost build.
2. Open Frost. The header should show **Slengine Frost** and the version number. On the Live tab, switch between **Ban phase**, **Your pick**, and **Team pick**. The latter shows an example of provisional team advice, not a live evaluation.
3. Tap **Start live**, grant Android's overlay and screen-capture permissions, and open Brawl Stars.
4. Enable **Mark in the game** to highlight recommended portraits in the draft grid. On a slower or hot device, leave it disabled if the game begins to stutter. The team card works without it.
5. During a ranked draft, look for NEXT / LOCAL / TEAM / SUGGEST. Submit any in-game suggestion manually. Stop Live after the game.

## Understanding team recommendations

| Label | Meaning |
| --- | --- |
| **NEXT** | Provisional advice if the current opposing or allied pick is confirmed. It may change or disappear. |
| **LOCAL** | Provisional evaluation from the local table. A server response for the same draft position takes precedence. |
| **SUGGEST** | Confirmed teammate turn; one recommended brawler to suggest. |
| **TEAM** | Team advice; may include a pair during a double pick. |
| **YOU + MATE** | A double pick involving your own account. The first brawler is for you, the second for your teammate. |

If the game hides a provisional pick, advance advice may be unavailable. If a portrait is off-screen or dimmed, use the name displayed in the card. A random teammate's roster and brawler availability are unknown. Frost does not press in-game buttons or guarantee wins.

## Data and freshness

The bundled table was built from **4,635,067 ranked series in Season 57**, spanning 24 maps and 109 brawlers; the local catalogue contains 111 brawlers. If local evidence is insufficient, the app waits for a server evaluation. This table version expires for local recommendations after January 8, 2027.

- [Dataset, methodology, limitations, and validation](DATA.md)
- [Android builds and GitHub Actions reports](https://github.com/Articuno227/slengine-frost/actions/workflows/build-android-apk.yml)
- [Android source code](android-app/)

Automated tests cover recognition, drafting, local/server recommendations, and overlay rendering. They do not establish real-device FPS, latency, or accuracy. Testing on the Redmi Note 9 Pro is still needed.

## Updates and signing

Private test drafts are installed manually. If an APK uses a one-time test signing key, it cannot update an older installation signed with a different key; uninstalling before reinstalling may erase local settings. The signing method is listed in the draft release notes. The public-update check points to this fork rather than the original repository.

## Credits and license

- **Slesta** — original Slengine author. [Original repository](https://github.com/Slesta21/slengine-ios) · [iOS version](https://github.com/Slesta21/slengine-ios/tree/main/ios-app).
- **Articuno227** — fork owner and project direction.
- **Dottie (ChatGPT, by OpenAI)** — AI-assisted development, UI redesign, documentation, and testing support for the Frost fork.
- [Slesdrafts Source-Available License 1.0](LICENSE) permits private testing and fork modifications for proposing changes to the author. Public distribution of modified builds or using the original name as one's own product requires the author's written permission.
- [Separate ranked dataset license](android-app/app/src/main/assets/ranked-LICENSE.txt).

An unofficial fan project; not affiliated with, endorsed by, or sponsored by Supercell.
