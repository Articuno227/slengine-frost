#!/usr/bin/env python3
"""Fail closed unless all six JVM lanes returned complete, disjoint reports.

The exact exclusions come from the same manifest Gradle uses. Unlisted debug
tests remain in debug-rest; a selected class owns its new methods too.
The exact previous successful inventory prevents a new test from masking a missing one.
The old combined human-readable report is retained as a collection of shard
reports, rather than overwriting partial classes in merged HTML.
"""
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

IDENT = r"[A-Za-z_][A-Za-z0-9_]*"
QUALIFIED = rf"{IDENT}(?:\.{IDENT})+"
GROUPS = ("debug-hud-a", "debug-hud-b", "debug-hud-c", "debug-hud-d")
SHARDS = ("debug-rest", *GROUPS, "release")
PREFIX = "Slengine-Android-Tests-"
# Last verified full test counts (run 52832240764). Lower counts require a deliberate
# change to this verification policy, rather than accidentally skipping a class.
MIN_DEBUG = 587
MIN_RELEASE = 373
# Existing optional desktop/video fixtures; no newly ignored test is accepted.
IGNORED = {
    ("com.slesdrafts.slengine.vision.CyrillicMapTest", "theIPhoneHasTheSameNames"),
    ("com.slesdrafts.slengine.vision.VideoReplayTest", "replay"),
}


def need(condition, message):
    if not condition:
        raise ValueError(message)


def load_plan(path):
    classes, methods = {}, {}
    for line in path.read_text().splitlines():
        line = line.split("#", 1)[0].strip()
        if not line:
            continue
        parts = line.split()
        need(len(parts) == 3 and parts[0] in GROUPS
             and parts[1] in ("class", "method") and re.fullmatch(QUALIFIED, parts[2]),
             f"Invalid JVM shard manifest entry: {line}")
        group, kind, selector = parts
        if kind == "class":
            need(selector not in classes, f"Duplicate class: {selector}")
            classes[selector] = group
        else:
            cls, method = selector.rsplit(".", 1)
            need(re.fullmatch(QUALIFIED, cls) and re.fullmatch(IDENT, method),
                 f"Invalid method selector: {selector}")
            key = cls, method
            need(key not in methods, f"Duplicate method: {selector}")
            methods[key] = group
    need(not (classes.keys() & {cls for cls, _ in methods}), "Class and method selector overlap")
    need(set(classes.values()) | set(methods.values()) == set(GROUPS), "Empty debug shard")
    return classes, methods


def load_baseline(path):
    debug, release = set(), set()
    for line in path.read_text().splitlines():
        line = line.split("#", 1)[0].strip()
        if not line:
            continue
        parts = line.split()
        need(len(parts) == 3 and parts[0] in ("debug", "both")
             and re.fullmatch(QUALIFIED, parts[1]) and re.fullmatch(IDENT, parts[2]),
             f"Invalid JVM baseline entry: {line}")
        mode, cls, method = parts
        key = cls, method
        need(key not in debug, f"Duplicate baseline test: {key}")
        debug.add(key)
        if mode == "both":
            release.add(key)
    need(len(debug) >= MIN_DEBUG and len(release) >= MIN_RELEASE, "Truncated baseline")
    return debug, release


def expected_group(key, plan):
    classes, methods = plan
    return classes.get(key[0]) or methods.get(key) or "debug-rest"


def read_shard(artifact_dir, shard):
    mode = "Release" if shard == "release" else "Debug"
    path = artifact_dir / (PREFIX + shard)
    files = sorted(path.rglob("TEST-*.xml"))
    need(files, f"No JUnit XML for {shard}")
    tests = {}
    for file in files:
        need(file.parent.name == f"test{mode}UnitTest",
             f"Wrong build variant in {shard}: {file}")
        suite = ET.parse(file).getroot()
        cases = suite.findall("testcase")
        need(suite.tag == "testsuite" and int(suite.get("tests", "-1")) == len(cases),
             f"Incomplete report: {file}")
        need(int(suite.get("failures", "0")) == 0 and int(suite.get("errors", "0")) == 0,
             f"Test failures in {file}")
        for case in cases:
            key = case.get("classname"), case.get("name")
            need(all(key) and key not in tests, f"Duplicate / unnamed test in {shard}: {key}")
            need(case.find("failure") is None and case.find("error") is None,
                 f"Failed test: {key}")
            skipped = case.find("skipped") is not None
            need(not skipped or key in IGNORED, f"Unexpectedly ignored test: {key}")
            tests[key] = skipped
    need(tests, f"Empty shard: {shard}")
    return tests


def verify(artifact_dir, plan, baseline):
    all_reports = {s: read_shard(artifact_dir, s) for s in SHARDS}
    classes, methods = plan
    debug = {}
    for shard in SHARDS[:-1]:
        report = all_reports[shard]
        need(not (debug.keys() & report.keys()), f"Duplicate debug test in {shard}")
        wrong = {key for key in report if expected_group(key, plan) != shard}
        need(not wrong, f"Incorrect coverage in {shard}: {wrong}")
        debug.update(report)
    need(methods.keys() <= debug.keys(), f"Missing assigned methods: {methods.keys()-debug.keys()}")
    need(classes.keys() <= {key[0] for key in debug}, "Missing assigned class")
    release = all_reports["release"]
    need(len(debug) >= MIN_DEBUG and len(release) >= MIN_RELEASE,
         f"Unexpectedly low test count: debug={len(debug)}, release={len(release)}")
    old_debug, old_release = baseline
    need(old_debug <= debug.keys(), f"Known debug tests missing: {old_debug-debug.keys()}")
    need(old_release <= release.keys(), f"Known release tests missing: {old_release-release.keys()}")
    need(release.keys() <= debug.keys(),
         f"Release tests missing from debug: {release.keys()-debug.keys()}")
    need({k for k,v in debug.items() if v} == IGNORED, "Changed debug ignored-test set")
    need({k for k,v in release.items() if v} == IGNORED, "Changed release ignored-test set")
    for shard, report in all_reports.items():
        print(f"{shard}: {len(report)} tests, {sum(report.values())} ignored")
    print(f"Combined full checks: debug={len(debug)}, release={len(release)}, "
          f"passed={len(debug)+len(release)-sum(debug.values())-sum(release.values())}")


if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit("Usage: check-jvm-shards.py <downloaded-artifact-directory>")
    try:
        verify(Path(sys.argv[1]), load_plan(Path(__file__).with_name("jvm-shards.txt")),
               load_baseline(Path(__file__).with_name("jvm-baseline.txt")))
    except (ValueError, OSError, ET.ParseError) as exc:
        raise SystemExit(f"JVM shard verification failed: {exc}") from exc
