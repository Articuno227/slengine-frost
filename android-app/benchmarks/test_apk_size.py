import contextlib
import io
import json
from pathlib import Path
import tempfile
import unittest
import warnings
import zipfile

from apk_size import compare, inspect_archive, main, source_audit


class ArchiveAccountingTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)

    def archive(self, filename, entries, compression=zipfile.ZIP_DEFLATED):
        path = self.root / filename
        # Synthetic ZIP fixtures only; these are not Android packages or build outputs.
        with zipfile.ZipFile(path, "w", compression=compression) as output:
            for name, data in entries.items():
                output.writestr(name, data)
        return path

    def test_categories_sum_to_member_payload_and_archive_overhead(self):
        path = self.archive("categories.zip", {
            "classes.dex": b"dex" * 100,
            "classes2.dex": b"more" * 10,
            "assets/recognition.json": b"data" * 20,
            "res/font/f.ttf": b"font" * 20,
            "lib/arm64-v8a/model.so": b"lib" * 100,
            "lib/x86_64/model.so": b"x86" * 100,
            "META-INF/NOTICE": b"notice",
            "AndroidManifest.xml": b"manifest",
            "res/drawable-other/a.png": b"image",
        })
        report = inspect_archive(path)
        categories = report["categories"]
        self.assertEqual(categories["dex"]["entries"], 2)
        self.assertEqual(categories["native/arm64-v8a"]["uncompressed_bytes"], 300)
        self.assertIn("protected_sha256", report["entries"]["assets/recognition.json"])
        self.assertIn("protected_sha256", report["entries"]["res/font/f.ttf"])
        self.assertIn("protected_sha256", report["entries"]["META-INF/NOTICE"])
        self.assertIn("native_sha256", report["entries"]["lib/x86_64/model.so"])
        self.assertIn("protected_sha256", report["entries"]["res/drawable-other/a.png"])
        self.assertEqual(report["compressed_member_bytes"], sum(g["compressed_bytes"] for g in categories.values()))
        self.assertEqual(report["uncompressed_member_bytes"], sum(g["uncompressed_bytes"] for g in categories.values()))
        self.assertEqual(path.stat().st_size, report["compressed_member_bytes"] + report["archive_overhead_bytes"])
        self.assertGreater(report["archive_overhead_bytes"], 0)

    def test_smaller_archive_with_same_decoded_content_passes(self):
        entries = {"assets/ref.json": b"ref" * 300, "res/font/f.ttf": b"font" * 300,
                   "lib/arm64-v8a/model.so": b"lib" * 100, "META-INF/LICENSE.txt": b"test"}
        baseline = inspect_archive(self.archive("stored.zip", entries, zipfile.ZIP_STORED))
        candidate = inspect_archive(self.archive("deflate.zip", entries))
        result = compare(baseline, candidate)
        self.assertLess(result["archive_delta_bytes"], 0)
        self.assertTrue(result["preserved"])
        # Content preservation is not runtime/installed footprint equivalence.
        self.assertEqual(result["native_compression_changed"], ["lib/arm64-v8a/model.so"])

    def test_missing_model_font_license_abi_or_data_cannot_pass_guard(self):
        baseline = self.archive("baseline.zip", {"assets/ranked.bin": b"rank", "assets/grid-ref.json": b"old",
            "assets/model.tflite": b"model", "res/font/f.ttf": b"font", "META-INF/NOTICE": b"test",
            "lib/arm64-v8a/model.so": b"arm", "lib/x86_64/model.so": b"x86"})
        candidate = self.archive("candidate.zip", {"assets/ranked.bin": b"rank", "assets/grid-ref.json": b"new",
            "lib/arm64-v8a/model.so": b"changed native code"})
        result = compare(inspect_archive(baseline), inspect_archive(candidate))
        self.assertEqual(result["protected_changed"], ["assets/grid-ref.json"])
        self.assertEqual(result["protected_missing"], ["META-INF/NOTICE", "assets/model.tflite", "res/font/f.ttf"])
        self.assertEqual(result["native_abi_missing"], ["native/x86_64"])
        self.assertEqual(result["native_libraries_missing"], ["lib/x86_64/model.so"])
        self.assertEqual(result["native_libraries_changed"], ["lib/arm64-v8a/model.so"])
        self.assertFalse(result["preserved"])
        with contextlib.redirect_stdout(io.StringIO()) as output:
            self.assertEqual(main(["archive", str(candidate), "--baseline", str(baseline),
                                   "--require-preserved", "--json"]), 1)
        self.assertFalse(json.loads(output.getvalue())["comparison"]["preserved"])

    def test_duplicate_zip_entries_fail_instead_of_undercounting(self):
        path = self.root / "duplicate.zip"
        with warnings.catch_warnings(), zipfile.ZipFile(path, "w") as output:
            warnings.simplefilter("ignore", UserWarning)
            output.writestr("assets/ref.json", b"a")
            output.writestr("assets/ref.json", b"b")
        with self.assertRaisesRegex(ValueError, "duplicate ZIP member"):
            inspect_archive(path)

    def test_source_scope_excludes_source_code_and_inactive_test_resources(self):
        main_dir = self.root / "app/src/main"
        assets = main_dir / "assets"
        assets.mkdir(parents=True)
        (assets / "ref.json").write_bytes(b"abc")
        (main_dir / "java").mkdir()
        (main_dir / "java/Foo.kt").write_bytes(b"not direct APK bytes")
        test = self.root / "app/src/test/resources"
        test.mkdir(parents=True)
        (test / "fixture.png").write_bytes(b"not packaged")
        result = source_audit(self.root)
        self.assertEqual(result["source_bytes"], 3)
        self.assertEqual(list(result["categories"]["assets"]["entries"]), ["assets/ref.json"])
        self.assertNotIn("ranked_dcq1_expected_uncompressed_bytes", result)


if __name__ == "__main__":
    unittest.main()
