# Slengine Frost ❄️

English · [Українська](README.uk.md) · [Español](README.es.md) · [Português (Brasil)](README.pt-BR.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · [Polski](README.pl.md) · [Türkçe](README.tr.md) · [日本語](README.ja.md) · [한국어](README.ko.md)

An independent, unofficial Android fork of [Slengine](https://github.com/Slesta21/slengine-ios) for Brawl Stars ranked drafts.

## Features
- Early team plans with three brawlers and up to two compatible alternatives per slot; separate suggestions for you and teammates.
- Compact two-column Frost overlay, Material You controls, moving-card recognition, and recoverable permission setup.
- Final preparation with win chance, target / avoid / cover advice for all three allies; Frost defaults to 90% size, corrected 40% tap-through transparency and optional single match minimization.
- Lossless ranked data compression, optimized recognition, and faster CI.
- Optional manual match notes and aggregate performance measurements: local only, off by default, explicit consent.

## Status
**[1.8 — Latest public release](https://github.com/Articuno227/slengine-frost/releases/tag/android-latest).** 1,052 automated tests passed (4 existing skips); installation/update, overlay and a full draft verified by the maintainer on a real phone.

**1.9 development preview:** manual backup/restore, one-time minimization after the match-start countdown disappears (enabled by default), and optional local result hints with explicit confirmation for personal advice. When opponents are unknown during event picks, a local map/team baseline offers provisional recommendations without inventing opponents or modeling event modifiers.

[Source for 1.8](https://github.com/Articuno227/slengine-frost/tree/c5ac40d4ef4d85ea49e8b5ff222172f05a366212)

## Preview
Synthetic demonstration screens from version 1.8 CI, not live matches.
<p align="center">
  <img src="docs/screenshots/live.png" width="220" alt="Live demo">
  <img src="docs/screenshots/overlay.png" width="220" alt="Overlay settings">
  <img src="docs/screenshots/settings.png" width="220" alt="Overlay behavior">
</p>

## Use and privacy
Android 8+. Live requires screen capture and overlay permissions. Players make decisions manually. Identical successful draft GETs are reused for up to five minutes; profile and recognition caches stay on-device. Manual refresh; no extra polling, screenshot uploads, or automatic match-result recording.

## Credits
Unofficial fork of [Slengine by Slesta](https://github.com/Slesta21/slengine-ios). Slengine API by [slesdrafts.com](https://slesdrafts.com).
Fork owner: **Articuno227** · AI-assisted development: **Dottie and Astra (ChatGPT, by OpenAI)**.
[License](LICENSE): publication permitted by Slesta in writing, subject to his terms. Report Frost bugs to [our issues](https://github.com/Articuno227/slengine-frost/issues), not Slengine. Unofficial fan project, not endorsed by Supercell.

[Development](https://github.com/Articuno227/slengine-frost/blob/c5ac40d4ef4d85ea49e8b5ff222172f05a366212/DEVELOPMENT.md) · [Ranked data](https://github.com/Articuno227/slengine-frost/blob/c5ac40d4ef4d85ea49e8b5ff222172f05a366212/DATA.md) · [Recognition benchmarks](https://github.com/Articuno227/slengine-frost/blob/c5ac40d4ef4d85ea49e8b5ff222172f05a366212/android-app/benchmarks/recognition/README.md)
