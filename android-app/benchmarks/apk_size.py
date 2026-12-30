#!/usr/bin/env python3
"""Read-only size accounting for local APK/ZIP files and checked-in source assets.

Examples:
  python benchmarks/apk_size.py source
  python benchmarks/apk_size.py archive app-release.apk --baseline previous.apk --require-preserved
  python benchmarks/apk_size.py archive app-release.apk --json

No build, signing, extraction, install, download, or dependency resolution is performed.
Archive bytes are delivery size, not the installed footprint, memory use, or performance.
"""
import argparse
from collections import defaultdict
import hashlib
import json
from pathlib import Path
import re
import sys
import zipfile
import zlib

DEX = re.compile(r"classes(?:[0-9]+)?\.dex$")
FONT_SUFFIXES = {".ttf", ".otf", ".ttc", ".woff", ".woff2"}
RASTER_SUFFIXES = {".png", ".jpg", ".jpeg", ".webp", ".gif", ".bmp"}
COMPRESSION_NAMES = {zipfile.ZIP_STORED: "stored", zipfile.ZIP_DEFLATED: "deflate"}


def bucket(name):
    parts = name.split("/")
    if len(parts) >= 3 and parts[0] == "lib" and name.endswith(".so"):
        return "native/" + parts[1]
    if DEX.fullmatch(name):
        return "dex"
    if name.startswith("assets/"):
        return "assets"
    if name.startswith("res/"):
        return "fonts" if Path(name).suffix.lower() in FONT_SUFFIXES else "resources"
    if name in ("resources.arsc", "AndroidManifest.xml"):
        return "manifest/resource-table"
    if name.startswith("META-INF/"):
        return "meta-inf"
    return "other"


def protected(name):
    """Conservative guard for data, fonts, raster assets, and bundled notices/licenses.

    This is not a general APK equivalence check. Deliberate content updates should be
    reviewed rather than assumed to be safe size optimizations.
    """
    leaf = name.rsplit("/", 1)[-1].lower()
    return (name.startswith("assets/") or Path(name).suffix.lower() in FONT_SUFFIXES
            or name.startswith("res/") and Path(name).suffix.lower() in RASTER_SUFFIXES
            or any(word in leaf for word in ("license", "licence", "notice", "copyright", "ofl", "lgpl"))
            or leaf == "al2.0")


def inspect_archive(path):
    path = Path(path)
    groups = defaultdict(lambda: {"entries": 0, "compressed_bytes": 0, "uncompressed_bytes": 0})
    entries = {}
    with zipfile.ZipFile(path) as archive:
        for info in archive.infolist():
            if info.is_dir():
                continue
            name = info.filename
            if name in entries:
                raise ValueError(f"duplicate ZIP member: {name}")
            group = bucket(name)
            values = {
                "category": group,
                "compressed_bytes": info.compress_size,
                "uncompressed_bytes": info.file_size,
                "compression": COMPRESSION_NAMES.get(info.compress_type, str(info.compress_type)),
            }
            if protected(name) or group.startswith("native/"):
                # Hash the decoded content, not compressed bytes. Identical contents can use
                # different ZIP compression. Stream; never extract to a filesystem.
                with archive.open(info) as src:
                    digest = hashlib.file_digest(src, "sha256").hexdigest()
                values["native_sha256" if group.startswith("native/") else "protected_sha256"] = digest
            entries[name] = values
            groups[group]["entries"] += 1
            groups[group]["compressed_bytes"] += info.compress_size
            groups[group]["uncompressed_bytes"] += info.file_size
    payload = sum(x["compressed_bytes"] for x in groups.values())
    size = path.stat().st_size
    if payload > size:
        raise ValueError("ZIP entry sizes exceed archive size")
    return {
        "file": str(path),
        "archive_bytes": size,
        "compressed_member_bytes": payload,
        # Includes ZIP headers, central directory, padding and any APK signing block.
        "archive_overhead_bytes": size - payload,
        "uncompressed_member_bytes": sum(x["uncompressed_bytes"] for x in groups.values()),
        "categories": dict(sorted(groups.items())),
        "entries": dict(sorted(entries.items())),
    }


def compare(baseline, candidate):
    old, new = baseline["entries"], candidate["entries"]
    missing = sorted(n for n, e in old.items() if "protected_sha256" in e and n not in new)
    changed = sorted(n for n, e in old.items() if "protected_sha256" in e and n in new
                     and e["protected_sha256"] != new[n].get("protected_sha256"))
    added = sorted(n for n, e in new.items() if "protected_sha256" in e and n not in old)
    old_abis = {e["category"] for e in old.values() if e["category"].startswith("native/")}
    new_abis = {e["category"] for e in new.values() if e["category"].startswith("native/")}
    old_native = {n for n, e in old.items() if e["category"].startswith("native/")}
    new_native = {n for n, e in new.items() if e["category"].startswith("native/")}
    native_changed = sorted(n for n in old_native & new_native
                            if old[n]["native_sha256"] != new[n]["native_sha256"])
    compression_changes = sorted(n for n in old_native & new_native
                                 if old[n]["compression"] != new[n]["compression"])
    categories = sorted(set(baseline["categories"]) | set(candidate["categories"]))
    return {
        "archive_delta_bytes": candidate["archive_bytes"] - baseline["archive_bytes"],
        "compressed_category_delta_bytes": {
            name: candidate["categories"].get(name, {}).get("compressed_bytes", 0)
            - baseline["categories"].get(name, {}).get("compressed_bytes", 0) for name in categories
        },
        "protected_missing": missing,
        "protected_changed": changed,
        "protected_added": added,
        "native_abi_missing": sorted(old_abis - new_abis),
        "native_abi_added": sorted(new_abis - old_abis),
        "native_libraries_missing": sorted(old_native - new_native),
        "native_libraries_added": sorted(new_native - old_native),
        "native_libraries_changed": native_changed,
        "native_compression_changed": compression_changes,
        # A file-size reduction that removes a model, font, translation, license, or
        # native library must not silently count as a no-loss optimization.
        "preserved": not (missing or changed or native_changed or old_native - new_native or old_abis - new_abis),
    }


def deflated_size(data):
    codec = zlib.compressobj(6, zlib.DEFLATED, -15)
    return len(codec.compress(data) + codec.flush())


def source_audit(android_dir):
    android_dir = Path(android_dir)
    main = android_dir / "app/src/main"
    if not main.is_dir():
        raise ValueError(f"source directory missing: {main}")
    groups = {}
    for category, root in (("assets", main / "assets"), ("fonts", main / "res/font"),
                           ("drawable-nodpi", main / "res/drawable-nodpi")):
        files = sorted(p for p in root.rglob("*") if p.is_file())
        raw, compressed = 0, 0
        entries = {}
        for path in files:
            data = path.read_bytes()
            packed = deflated_size(data)
            entries[str(path.relative_to(main))] = {
                "source_bytes": len(data), "hypothetical_deflate_bytes": packed,
            }
            raw += len(data)
            compressed += packed
        groups[category] = {"source_bytes": raw, "hypothetical_deflate_bytes": compressed,
                            "entries": entries}
    result = {
        "source_root": str(main),
        "scope": "assets, fonts, drawable-nodpi only; not compiled APK",
        "categories": groups,
        "source_bytes": sum(g["source_bytes"] for g in groups.values()),
        "hypothetical_deflate_bytes": sum(g["hypothetical_deflate_bytes"] for g in groups.values()),
    }
    # Optional data format check, not a rebuild. The DCQ1 payload has a signed short
    # per map/brawler and two map/pair matrices, plus four length-prefixed strings.
    # Only report this estimate when the schema and generator marker are present.
    cfg, catalog, generator = (android_dir / "data/window.json", main / "assets/builds.json",
                               android_dir / "data/ranked.py")
    if cfg.is_file() and catalog.is_file() and generator.is_file() and "b'DCQ1'" in generator.read_text():
        window, builds = json.loads(cfg.read_text()), json.loads(catalog.read_text())
        keys, maps = sorted(builds["b"]), builds["maps"]
        header = 4 + sum(2 + len(text.encode("ascii")) for text in
                         (window["start"], window["expireExclusive"], ",".join(keys), ",".join(maps)))
        payload = 2 * len(maps) * len(keys) + 4 * len(maps) * len(keys)**2
        result["ranked_dcq1_expected_uncompressed_bytes"] = header + payload
        ranked = main / "assets/ranked.bin"
        if ranked.is_file():
            result["ranked_actual_source_bytes"] = ranked.stat().st_size
    return result


def print_archive(report, top):
    print(f"{report['file']}: archive {report['archive_bytes']:,} bytes")
    print(f"ZIP member bytes {report['compressed_member_bytes']:,} compressed, "
          f"{report['uncompressed_member_bytes']:,} uncompressed; "
          f"overhead {report['archive_overhead_bytes']:,}")
    print(f"{'Category':<27}  {'entries':>7} {'ZIP member bytes':>16} {'Uncompressed':>16}")
    for name, sizes in report["categories"].items():
        print(f"{name:<27}  {sizes['entries']:>7,} {sizes['compressed_bytes']:>16,} "
              f"{sizes['uncompressed_bytes']:>16,}")
    if top:
        print("\nLargest ZIP members (compressed bytes):")
        for name, sizes in sorted(report["entries"].items(), key=lambda item: -item[1]["compressed_bytes"])[:top]:
            print(f"{sizes['compressed_bytes']:>12,}  {sizes['compression']:<8} {name}")
    print("Archive delivery size only; Android installation/extraction, RAM and frame latency not measured.")


def print_comparison(result):
    print(f"\nCandidate minus baseline archive bytes: {result['archive_delta_bytes']:+,}")
    for category, delta in result["compressed_category_delta_bytes"].items():
        print(f"  {category:<27} {delta:+,}")
    for field, value in result.items():
        if isinstance(value, list):
            print(f"{field}: {', '.join(value) if value else 'none'}")
    print("Protected content and native library guard:", "PASS" if result["preserved"] else "REVIEW")
    print("Guard checks hashes and member presence only; it does not prove equivalent app behavior.")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="mode", required=True)
    source = sub.add_parser("source", help="measure local checked-in assets")
    source.add_argument("--android-dir", type=Path, default=Path(__file__).resolve().parents[1])
    source.add_argument("--json", action="store_true")
    archive = sub.add_parser("archive", help="measure already existing local ZIP/APK")
    archive.add_argument("path", type=Path)
    archive.add_argument("--baseline", type=Path)
    archive.add_argument("--require-preserved", action="store_true",
                         help="fail if protected assets/fonts/rasters/notices or native libraries changed/disappeared")
    archive.add_argument("--top", type=int, default=15)
    archive.add_argument("--json", action="store_true")
    args = parser.parse_args(argv)
    try:
        if args.mode == "source":
            result = source_audit(args.android_dir)
            if args.json:
                print(json.dumps(result, indent=2))
            else:
                print(result["scope"])
                for name, group in result["categories"].items():
                    print(f"{name}: {group['source_bytes']:,} source bytes, "
                          f"{group['hypothetical_deflate_bytes']:,} if individually raw-DEFLATE encoded")
                print(f"Total source bytes: {result['source_bytes']:,}; "
                      f"hypothetical DEFLATE bytes: {result['hypothetical_deflate_bytes']:,}")
                if "ranked_dcq1_expected_uncompressed_bytes" in result:
                    print(f"ranked.bin expected DCQ1 format bytes: {result['ranked_dcq1_expected_uncompressed_bytes']:,}"
                          " (generated by existing data script; not built by this audit)")
            return 0
        if args.require_preserved and not args.baseline:
            parser.error("--require-preserved needs --baseline")
        if args.top < 0:
            parser.error("--top must be nonnegative")
        report = inspect_archive(args.path)
        comparison = compare(inspect_archive(args.baseline), report) if args.baseline else None
        if args.json:
            print(json.dumps({"candidate": report, "comparison": comparison}, indent=2))
        else:
            print_archive(report, args.top)
            if comparison is not None:
                print_comparison(comparison)
        return 1 if args.require_preserved and comparison is not None and not comparison["preserved"] else 0
    except (OSError, ValueError, RuntimeError, KeyError, zipfile.BadZipFile, UnicodeError) as error:
        print(f"Cannot audit local archive/source: {error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
