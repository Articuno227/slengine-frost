"""Quick failure-path checks for the CI verifier; real aapt2 runs on the CI APK."""
import importlib.util
import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch
import warnings
from zipfile import ZipFile, ZIP_STORED, BadZipFile

spec = importlib.util.spec_from_file_location('verifier', Path(__file__).with_name('verify-release-package.py'))
verifier = importlib.util.module_from_spec(spec)
spec.loader.exec_module(verifier)


class PackageVerifierTest(unittest.TestCase):
    def test_reject_corrupt_stale_duplicate_or_wrong_identity(self):
        with tempfile.TemporaryDirectory() as folder:
            base = Path(folder)
            ranked = base / 'ranked.bin'
            apk = base / verifier.OUTPUT
            ranked.write_bytes(b'DCQ2-test-data')
            metadata = {'applicationId': verifier.APP_ID, 'elements': [
                {'outputFile': verifier.OUTPUT, 'versionCode': 42, 'versionName': '1.6'}]}
            def write_meta(data=metadata):
                (base / 'output-metadata.json').write_text(json.dumps(data))
            def write_zip(entries):
                with warnings.catch_warnings():
                    warnings.simplefilter('ignore', UserWarning)
                    with ZipFile(apk, 'w', compression=ZIP_STORED) as archive:
                        for name, payload in entries:
                            archive.writestr(name, payload)
            correct = [(verifier.RANKED, ranked.read_bytes())]
            good = f"package: name='{verifier.APP_ID}' versionCode='42' versionName='1.6'"
            def inspect(badging=good):
                with patch.object(verifier.subprocess, 'run', return_value=subprocess.CompletedProcess([], 0, badging)) as cmd:
                    verifier.verify(base, ranked, Path('aapt2'))
                    cmd.assert_called_once_with(['aapt2', 'dump', 'badging', str(apk)], check=True, text=True, capture_output=True)
            write_meta(); write_zip(correct); inspect()
            for description, contents in [('missing', []), ('empty', [(verifier.RANKED,b'')]),
                    ('stale', [(verifier.RANKED,b'DCQ2-OLD!-data')]), ('duplicate', correct+correct)]:
                with self.subTest(description=description):
                    write_zip(contents)
                    with self.assertRaises(ValueError): inspect()
            write_zip(correct)
            apk.write_bytes(apk.read_bytes().replace(b'DCQ2-test-data', b'DCQ2-OLD!-data', 1))
            with self.assertRaises(BadZipFile): inspect()
            write_zip(correct)
            for altered in [dict(metadata, applicationId='wrong'), dict(metadata, elements=[dict(metadata['elements'][0], outputFile='other.apk')]),dict(metadata,elements=metadata['elements']*2)]:
                write_meta(altered)
                with self.assertRaises(ValueError): inspect()
            write_meta()
            for badging in [good.replace(verifier.APP_ID,'wrong'), good.replace("versionCode='42'", "versionCode='41'"), good.replace("versionName='1.6'", "versionName='1.5'"), '',good+'\n'+good]:
                with self.subTest(badging=badging):
                    with self.assertRaises(ValueError): inspect(badging)
            inspect()


if __name__ == '__main__':
    unittest.main()
