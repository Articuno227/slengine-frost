#!/usr/bin/env python3
"""Fail closed unless all six JVM lanes returned complete, disjoint reports.

The exact exclusions come from the same manifest Gradle uses. Unlisted debug
tests remain in debug-rest, even when new tests are added after the manifest.
The old combined human-readable report is retained as a collection of shard
reports, rather than overwriting partial classes in merged HTML.
"""
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

HUD = "com.slesdrafts.slengine.ui.HudStylesTest"
GROUPS = ("debug-hud-a", "debug-hud-b", "debug-hud-c", "debug-hud-d")
SHARDS = ("debug-rest", *GROUPS, "release")
PREFIX = "Slengine-Android-Tests-"
# Last verified full test counts (run 52803002255). Lower counts require a deliberate
# change to this verification policy, rather than accidentally skipping a class.
MIN_DEBUG = 555
MIN_RELEASE = 344
# Existing optional desktop/video fixtures; no newly ignored test is accepted.
IGNORED = {
    ("com.slesdrafts.slengine.vision.CyrillicMapTest", "theIPhoneHasTheSameNames"),
    ("com.slesdrafts.slengine.vision.VideoReplayTest", "replay"),
}


def need(condition, message):
    if not condition:
        raise ValueError(message)


def load_plan(path):
    plan = {g: set() for g in GROUPS}
    seen = set()
    for line in path.read_text().splitlines():
        line = line.split("#", 1)[0].strip()
        if not line:
            continue
        parts = line.split()
        need(len(parts) == 2 and parts[0] in GROUPS
             and re.fullmatch(r"[A-Za-z][A-Za-z0-9_]*", parts[1]),
             f"Invalid JVM shard manifest entry: {line}")
        group, method = parts
        key = HUD, method
        need(key not in seen, f"Duplicate method in shard manifest: {key}")
        seen.add(key)
        plan[group].add(key)
    need(all(plan.values()), "Empty HUD shard in manifest")
    return plan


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


def verify(artifact_dir, plan):
    all_reports = {s: read_shard(artifact_dir, s) for s in SHARDS}
    assigned = set().union(*(plan[group] for group in GROUPS))
    for group in GROUPS:
        report = all_reports[group]
        need(set(report) == plan[group],
             f"Incorrect coverage in {group}: missing={plan[group]-set(report)}, unexpected={set(report)-plan[group]}")
        need(not any(report.values()), f"Skipped HUD test in {group}")
    need(not (set(all_reports["debug-rest"]) & assigned), "HUD shard ran twice in debug-rest")
    debug = {}
    for shard in SHARDS[:-1]:
        report = all_reports[shard]
        need(not (debug.keys() & report.keys()), f"Duplicate debug test in {shard}")
        debug.update(report)
    release = all_reports["release"]
    need(len(debug) >= MIN_DEBUG and len(release) >= MIN_RELEASE,
         f"Unexpectedly low test count: debug={len(debug)}, release={len(release)}")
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
        verify(Path(sys.argv[1]), load_plan(Path(__file__).with_name("jvm-shards.txt")))
    except (ValueError, OSError, ET.ParseError) as exc:
        raise SystemExit(f"JVM shard verification failed: {exc}") from exc
