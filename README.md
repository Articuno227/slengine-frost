# Slengine Frost ❄️

English (primary) · [Українська](https://github.com/Articuno227/slengine-frost/blob/feat/instant-team-picks/README.uk.md)

**An experimental, private Android fork of Slengine focused on fast team recommendations during Brawl Stars ranked drafts.**

Frost helps players make the most of the short window when a teammate is about to pick. It reads the draft from the screen, prepares a provisional team recommendation in advance, and updates the advice as the draft is confirmed. Players remain in control of their decisions and submit suggestions manually.

> Slengine Frost is the working name of a private test fork of [Slengine](https://github.com/Slesta21/slengine-ios), not an official release or a separate commercial product. Server-side evaluations are provided by [Slesdrafts](https://slesdrafts.com).

## Development status

Frost is being developed on the [`feat/instant-team-picks` branch](https://github.com/Articuno227/slengine-frost/tree/feat/instant-team-picks). The default branch retains the upstream source; the features and private test-build instructions below refer to the Frost development branch. For the original app, see [Slengine's official repository](https://github.com/Slesta21/slengine-ios), [Android release](https://github.com/Slesta21/slengine-ios/releases/tag/android-latest), and [iOS release](https://github.com/Slesta21/slengine-ios/releases/tag/ios-latest).

## What's different in Frost

- **Team Pick:** provisional recommendations for the next team turn, including double picks.
- **Overlay styles:** provisional team cards and confirmed TEAM/SUGGEST cards across all overlay styles; personal picks and YOU + MATE may use the regular recommendation layout.
- **Built-in demonstration:** the Live screen shows a Team pick example without needing to open the game.
- **Live status:** see whether Frost is waiting for a draft, map, confirmed pick, or evaluation. Demo data is clearly distinguished from live data.
- **Local recommendations:** when sufficiently recent local data is available, Frost can provide provisional advice before the server responds, without inventing win rates.
- **Frost UI:** a deep navy palette, icy accents, a custom snowflake icon, and visible app name and installed version.

## Quick start

Requires **Android 8 or later**. The unchanged package ID, `io.github.articuno227.draftcue`, allows the original Slengine and the test fork to remain installed separately.

1. The fork owner can download `SlengineFrost.apk` from the [draft release](https://github.com/Articuno227/slengine-frost/releases) while signed in to GitHub. There is no public Frost build.
2. Open Frost. The header should show **Slengine Frost** and the version number. On the Live tab, switch between **Ban**, **Your pick**, and **Team pick**. The latter shows an example of provisional team advice, not a live evaluation.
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

- [Dataset, methodology, limitations, and validation](https://github.com/Articuno227/slengine-frost/blob/feat/instant-team-picks/DATA.md)
- [Android builds and GitHub Actions reports](https://github.com/Articuno227/slengine-frost/actions/workflows/build-android-apk.yml)
- [Android source code](https://github.com/Articuno227/slengine-frost/tree/feat/instant-team-picks/android-app)

Automated tests cover recognition, drafting, local/server recommendations, and overlay rendering. They do not establish real-device FPS, latency, or accuracy. Testing on the Redmi Note 9 Pro is still needed.

## Updates and signing

Private test drafts are installed manually. If an APK uses a one-time test signing key, it cannot update an older installation signed with a different key; uninstalling before reinstalling may erase local settings. The signing method is listed in the draft release notes. The public-update check points to this fork rather than the original repository.

## Credits and license

- **Slesta** — original Slengine author. [Original repository](https://github.com/Slesta21/slengine-ios) · [iOS version](https://github.com/Slesta21/slengine-ios/tree/main/ios-app).
- **Articuno227** — fork owner and project direction.
- **Dottie (ChatGPT, by OpenAI)** — AI-assisted development, UI redesign, documentation, and testing support for the Frost fork.
- [Slesdrafts Source-Available License 1.0](LICENSE) permits private testing and fork modifications for proposing changes to the author. Public distribution of modified builds or using the original name as one's own product requires the author's written permission.
- [Separate ranked dataset license](https://github.com/Articuno227/slengine-frost/blob/feat/instant-team-picks/android-app/app/src/main/assets/ranked-LICENSE.txt).

An unofficial fan project; not affiliated with, endorsed by, or sponsored by Supercell.
