# Slengine Frost ❄️

English · [Українська](README.uk.md)

An independent, unofficial Android fork of [Slengine](https://github.com/Slesta21/slengine-ios) for Brawl Stars ranked drafts.

## Features

- Separate own and teammate recommendations, early team tips and ranked alternatives.
- Frost overlay, Material You control centre, recoverable permission setup and draft diagnostics.
- Optimized recognition with [reproducible benchmarks](android-app/benchmarks/recognition/README.md).

## Status

**1.7 development:** private preview planned; full CI and real-phone validation pending. Frost separates team plans and alternatives from other draft information, and withholds stale advice while a locked portrait is unreadable, reuses exact map-name scores within each observation, follows verified brawler swaps during final preparation, and reads the acting ally row and opening order from the same verified frame. No public release yet. 1.6 introduced local three-brawler ban plans and up to two valid replacements per slot, moving-card recognition, more readable advice portraits, 40% default tap-through transparency, lossless ranked-table compression, and parallel JVM tests. Optional personal result notes and aggregate timing measurements stay on the device, are off by default, and require explicit consent. No automatic match-result recording or telemetry.

[Development notes](DEVELOPMENT.md) · [Ranked data](DATA.md) · [Upstream-ready recognition patch](https://github.com/Articuno227/slengine-frost/tree/upstream/vision-performance)

Android 8+. Live requires screen capture and overlay permissions. Players make in-game decisions manually.

## Credits

**Unofficial fork of [Slengine by Slesta](https://github.com/Slesta21/slengine-ios). Slengine API by [slesdrafts.com](https://slesdrafts.com).**
Fork owner: **Articuno227** · AI-assisted development: **Dottie and Astra (ChatGPT, by OpenAI)**

[License](LICENSE): publication permitted by Slesta in writing, subject to his terms. Identical successful draft GETs are reused for up to five minutes; profile and recognition cache stay on-device, with manual refresh instead of automatic polling. Exact lobby Elo is temporarily not fetched automatically. Report Frost bugs to [our issues](https://github.com/Articuno227/slengine-frost/issues), not Slengine. Unofficial fan project, not endorsed by Supercell.
