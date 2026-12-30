# Slengine Frost ❄️

**EN** · [UK](docs/readme/README.uk.md) · [DE](docs/readme/README.de.md) · [PL](docs/readme/README.pl.md) · [ES](docs/readme/README.es.md) · [FR](docs/readme/README.fr.md) · [PT](docs/readme/README.pt.md) · [TR](docs/readme/README.tr.md) · [JA](docs/readme/README.ja.md) · [ZH](docs/readme/README.zh.md)

Independent Android fork for ranked drafts in Brawl Stars (Android 8+).

## Features

Own and teammate recommendations, team composition advice, the Frost overlay and Material You. Live requires screen capture and overlay permissions; all in-game decisions remain manual.

## Screenshots

<p align="center">
  <a href="docs/screenshots/live.jpg"><img src="docs/screenshots/live.jpg" width="220" alt="Slengine Frost 1.4 — live"></a>
  <a href="docs/screenshots/overlay.jpg"><img src="docs/screenshots/overlay.jpg" width="220" alt="Slengine Frost 1.4 — overlay"></a>
  <a href="docs/screenshots/settings.jpg"><img src="docs/screenshots/settings.jpg" width="220" alt="Slengine Frost 1.4 — settings"></a>
</p>

*Actual Slengine Frost 1.4 screens with demonstration data.*

## Status

**1.4:** private test candidate, not final. No public APK yet. Slesta granted written permission to publish on 30 December 2026, subject to his conditions. Publication requires passing tests, owner verification on a real phone (install, update, overlay and full draft) and approval of the exact APK. [CI ✓](https://github.com/Articuno227/slengine-frost/actions/runs/52762248714).

## Conditions

Existing GET API and caching only; no extra polling, bulk or background requests. Stop on 429; pause five minutes on 503. No ads, payments, paid features or donations for advantages. No new tracking or screenshot uploads.

Active drafts still use server GETs. Identical successful responses are reused in memory for up to five minutes (32 entries; not persistent). The saved profile and bundled/cached recognition assets are stored on-device. Manual refresh replaces automatic post-match polling and background data refresh; exact lobby Elo is temporarily unavailable automatically. No automatic refresh loop.

## Credits and support

Unofficial fork of [Slengine by Slesta](https://github.com/Slesta21/slengine-ios). Slengine API by [slesdrafts.com](https://slesdrafts.com).

Slengine Frost is made by **Articuno227**. [Report Frost bugs here](https://github.com/Articuno227/slengine-frost/issues), not to Slengine.

[LICENSE](LICENSE) · AI-assisted development: Dottie (ChatGPT, by OpenAI). Unofficial fan project; not endorsed by Supercell.
