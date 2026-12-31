#!/usr/bin/env python3
"""Exercise the actual shard gate, including same-count missing-test regressions."""
import contextlib
import importlib.util
import io
from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET

CI = Path(__file__).parent
spec = importlib.util.spec_from_file_location("gate", CI / "check-jvm-shards.py")
gate = importlib.util.module_from_spec(spec)
spec.loader.exec_module(gate)


class GateTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.plan = gate.load_plan(CI / "jvm-shards.txt")
        self.baseline = gate.load_baseline(CI / "jvm-baseline.txt")
        debug, release = self.baseline
        self.cases = {k: set() for k in gate.SHARDS}
        for key in debug:
            self.cases[gate.expected_group(key, self.plan)].add(key)
        self.cases["release"] = release.copy()

    def write_reports(self, extra_skip=None):
        for lane, tests in self.cases.items():
            variant = "Release" if lane == "release" else "Debug"
            folder = self.root / (gate.PREFIX + lane) / "test-results" / f"test{variant}UnitTest"
            folder.mkdir(parents=True, exist_ok=True)
            suite = ET.Element("testsuite", tests=str(len(tests)), failures="0", errors="0")
            for cls, method in sorted(tests):
                case = ET.SubElement(suite, "testcase", classname=cls, name=method)
                if (cls, method) in gate.IGNORED or (cls, method) == extra_skip:
                    ET.SubElement(case, "skipped")
            ET.ElementTree(suite).write(folder / "TEST-fixture.xml")

    def run_gate(self):
        with contextlib.redirect_stdout(io.StringIO()):
            gate.verify(self.root, self.plan, self.baseline)

    def test_complete_and_new_methods(self):
        # Explicitly assigned whole class owns new methods, unassigned class stays in rest.
        cls, group = next(iter(self.plan[0].items()))
        self.cases[group].add((cls, "newFutureTest"))
        self.cases["debug-rest"].add(("com.example.NewClass", "newTest"))
        self.write_reports()
        self.run_gate()

    def test_same_count_missing_known_debug_method_is_rejected(self):
        key = next(k for k in self.cases["debug-rest"] if k not in self.baseline[1] and k not in gate.IGNORED)
        self.cases["debug-rest"].remove(key)
        self.cases["debug-rest"].add(("com.example.NewClass", "replacement"))
        self.write_reports()
        with self.assertRaisesRegex(ValueError, "Known debug tests missing"):
            self.run_gate()

    def test_same_count_missing_known_release_method_is_rejected(self):
        key = next(k for k in self.cases["release"] if k not in gate.IGNORED)
        self.cases["release"].remove(key)
        new = ("com.example.NewClass", "replacement")
        self.cases["release"].add(new)
        self.cases["debug-rest"].add(new)
        self.write_reports()
        with self.assertRaisesRegex(ValueError, "Known release tests missing"):
            self.run_gate()

    def test_wrong_lane_duplicate_and_new_skip_are_rejected(self):
        g = gate.GROUPS[0]
        key = next(iter(self.cases[g]))
        self.cases[g].remove(key)
        self.cases["debug-rest"].add(key)
        self.write_reports()
        with self.assertRaisesRegex(ValueError, "Incorrect coverage"):
            self.run_gate()
        self.cases[g].add(key)
        self.cases["debug-rest"].remove(key)
        # Duplicate unassigned test in a second lane. Placement or overlap must fail.
        extra = next(iter(self.cases["debug-rest"]))
        self.cases[g].add(extra)
        self.write_reports()
        with self.assertRaises(ValueError):
            self.run_gate()
        self.cases[g].remove(extra)
        self.write_reports(extra_skip=key)
        with self.assertRaisesRegex(ValueError, "Unexpectedly ignored"):
            self.run_gate()

    def test_overlapping_whole_class_and_method_rejected(self):
        cls, group = next(iter(self.plan[0].items()))
        manifest = self.root / "bad.txt"
        manifest.write_text((CI / "jvm-shards.txt").read_text() + f"\n{group} method {cls}.overlap\n")
        with self.assertRaisesRegex(ValueError, "overlap"):
            gate.load_plan(manifest)


if __name__ == "__main__":
    unittest.main()
