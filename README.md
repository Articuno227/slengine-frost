# Slengine Frost ❄️

English · [Українська](README.uk.md)

An independent, unofficial Android fork of [Slengine](https://github.com/Slesta21/slengine-ios) for Brawl Stars ranked drafts.

## Features

- Separate own and teammate recommendations, early team tips and ranked alternatives.
- Frost overlay, Material You control centre, recoverable permission setup and draft diagnostics.
- Optimized recognition with [reproducible benchmarks](android-app/benchmarks/recognition/README.md).

## Status

**1.4:** private owner preview, no public APK yet. The 1.5 private candidate adds compact per-pick explanations, conditional own/teammate advice, confirmed swaps, local comfort editing from history, and a wallpaper-coloured launcher icon on Android 12+.

[Development notes](DEVELOPMENT.md) · [Ranked data](DATA.md) · [Upstream-ready recognition patch](https://github.com/Articuno227/slengine-frost/tree/upstream/vision-performance)

Android 8+. Live requires screen capture and overlay permissions. Players make in-game decisions manually.

## Credits

**Unofficial fork of [Slengine by Slesta](https://github.com/Slesta21/slengine-ios). Slengine API by [slesdrafts.com](https://slesdrafts.com).**
Fork owner: **Articuno227** · AI-assisted development: **Dottie (ChatGPT, by OpenAI)**

[License](LICENSE): publication permitted by Slesta in writing, subject to his terms. Identical successful draft GETs are reused for up to five minutes; profile and recognition cache stay on-device, with manual refresh instead of automatic polling. Exact lobby Elo is temporarily not fetched automatically. Report Frost bugs to [our issues](https://github.com/Articuno227/slengine-frost/issues), not Slengine. Unofficial fan project, not endorsed by Supercell.
