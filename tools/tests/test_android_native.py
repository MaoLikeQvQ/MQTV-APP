import importlib.util
import io
import struct
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

spec = importlib.util.spec_from_file_location('android_native', Path(__file__).parents[1] / 'check-android-native.py')
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)


def elf(align=16384, relro_end=32768, machine=183):
    data = bytearray(176)
    data[:6] = b'\x7fELF\x02\x01'
    struct.pack_into('<H', data, 18, machine)
    struct.pack_into('<Q', data, 32, 64)
    struct.pack_into('<HH', data, 54, 56, 2)
    struct.pack_into('<IIQQQQQQ', data, 64, 1, 6, 0, 0, 0, 176, 65536, align)
    struct.pack_into('<IIQQQQQQ', data, 120, 0x6474e552, 4, 0, 16384, 0, 4096, relro_end - 16384, 1)
    return bytes(data)


class NativeAuditTest(unittest.TestCase):
    def test_aligned_aarch64(self):
        self.assertEqual([], module.inspect_elf(elf())['errors'])

    def test_4k_load_is_rejected(self):
        self.assertTrue(any('LOAD' in e for e in module.inspect_elf(elf(align=4096))['errors']))

    def test_unaligned_relro_warns_without_loader_failure(self):
        result = module.inspect_elf(elf(relro_end=20480))
        self.assertEqual([], result['errors'])
        self.assertTrue(any('RELRO' in warning for warning in result['warnings']))

    def test_wrong_machine_or_truncated_header(self):
        for data in [elf(machine=40), elf()[:80]]:
            with self.assertRaises(ValueError):
                module.inspect_elf(data)

    def test_embedded_python_native_and_unclassified_32bit_asset(self):
        nested = io.BytesIO()
        with ZipFile(nested, 'w') as archive:
            archive.writestr('lxml/etree.so', elf(align=4096))
        with tempfile.TemporaryDirectory() as directory:
            apk = Path(directory) / 'test.apk'
            with ZipFile(apk, 'w') as archive:
                archive.writestr('lib/arm64-v8a/libgood.so', elf(relro_end=20480))
                archive.writestr('assets/chaquopy/requirements-arm64-v8a.imy', nested.getvalue())
                archive.writestr('assets/libold.so', b'\x7fELF\x01\x01' + b'\0' * 100)
                archive.writestr('lib/armeabi-v7a/libgood.so', b'ignored')
            report = module.audit(apk)
            self.assertEqual(3, report['libraryCount'])
            self.assertEqual(2, report['failedCount'])
            self.assertEqual(1, report['warningCount'])
            self.assertEqual(1, report['warningLibraryCount'])


if __name__ == '__main__':
    unittest.main()
