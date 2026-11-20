"""Release packaging guards: exact version tags, correct application, contained APK paths."""
import hashlib
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('collect_apk', Path(__file__).with_name('collect-apk.py'))
collector = importlib.util.module_from_spec(spec)
spec.loader.exec_module(collector)


class PackagingTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.folder = self.root / 'app/build/outputs/apk/release'
        self.folder.mkdir(parents=True)
        self.apk = self.folder / 'app-release.apk'
        self.apk.write_bytes(b'APK test fixture')
        self.metadata = {'applicationId': 'org.modernleanback.launcher', 'elements': [
            {'versionName': '1.0.1', 'outputFile': self.apk.name}]}
        self.location = patch.object(collector, '__file__', str(self.root / 'scripts/collect-apk.py'))
        self.location.start()
        self.addCleanup(self.location.stop)

    def collect(self, tag='v1.0.1'):
        (self.folder / 'output-metadata.json').write_text(json.dumps(self.metadata))
        collector.collect('release', tag)

    def test_valid_release_has_versioned_apk_and_matching_checksum(self):
        self.collect()
        name = 'ModernLeanback-1.0.1-release.apk'
        self.assertEqual((self.root / 'dist' / name).read_bytes(), self.apk.read_bytes())
        checksum = hashlib.sha256(self.apk.read_bytes()).hexdigest()
        self.assertEqual((self.root / 'dist' / (name + '.sha256')).read_text(), f'{checksum}  {name}\n')

    def test_mismatched_tag_is_rejected_before_packaging(self):
        with self.assertRaisesRegex(ValueError, 'does not match'):
            self.collect('v1.0.0')
        self.assertFalse((self.root / 'dist').exists())

    def test_foreign_application_is_rejected(self):
        self.metadata['applicationId'] = 'example.other.app'
        with self.assertRaisesRegex(ValueError, 'application ID'):
            self.collect()

    def test_output_cannot_escape_apk_directory(self):
        outside = self.folder.parent / 'outside.apk'
        outside.write_bytes(b'not the expected APK')
        self.metadata['elements'][0]['outputFile'] = '../outside.apk'
        with self.assertRaisesRegex(ValueError, 'output path'):
            self.collect()


if __name__ == '__main__':
    unittest.main()
