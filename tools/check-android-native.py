#!/usr/bin/env python3
"""Audit the ARM64 ELF files in an APK, including Chaquopy's nested ZIP assets.

Exit 1 when a native library fails the 64-bit / 16 KB structural checks.
This is a release prerequisite, not a substitute for device playback tests.
"""
import argparse
import hashlib
import io
import json
import struct
from pathlib import Path
from zipfile import ZipFile

PAGE = 16384


def inspect_elf(data):
    if len(data) < 64 or data[:6] != b'\x7fELF\x02\x01':
        raise ValueError('Expected little-endian ELF64')
    machine = struct.unpack_from('<H', data, 18)[0]
    if machine != 183:
        raise ValueError(f'Expected AArch64, got machine {machine}')
    offset = struct.unpack_from('<Q', data, 32)[0]
    entry_size, count = struct.unpack_from('<HH', data, 54)
    if entry_size < 56 or offset + entry_size * count > len(data):
        raise ValueError('Invalid program header table')
    loads, relro, errors, warnings = [], [], [], []
    for index in range(count):
        kind, flags, file_offset, address, _, file_size, mem_size, align = struct.unpack_from(
            '<IIQQQQQQ', data, offset + entry_size * index)
        if kind == 1:
            loads.append({'offset': file_offset, 'vaddr': address, 'align': align})
            if align < PAGE or (address - file_offset) % PAGE:
                errors.append(f'LOAD[{index}] is not 16 KB aligned')
        elif kind == 0x6474e552:
            end = address + mem_size
            relro.append({'vaddr': address, 'memsz': mem_size, 'endMod16k': end % PAGE})
            if end % PAGE:
                # Bionic rounds the protection range to system pages; this is a
                # layout risk requiring runtime checks, not a loader rejection rule.
                warnings.append(f'RELRO[{index}] end is not 16 KB aligned; rounded protection may cover writable data')
    if not loads:
        errors.append('No LOAD segments')
    return {'loads': loads, 'relro': relro, 'errors': errors, 'warnings': warnings}


def libraries(archive, prefix=''):
    for entry in archive.infolist():
        # ARM32 Python assets can coexist in debug splits; audit the selected ARM64 ABI.
        if 'armeabi-v7a/' in entry.filename or '-armeabi-v7a.imy' in entry.filename:
            continue
        name = prefix + entry.filename
        if entry.filename.endswith('.so'):
            yield name, archive.read(entry)
        elif entry.filename.endswith('.imy'):
            with ZipFile(io.BytesIO(archive.read(entry))) as nested:
                yield from libraries(nested, name + '!/')


def audit(apk):
    rows = []
    with ZipFile(apk) as archive:
        if not any(n.startswith('lib/arm64-v8a/') for n in archive.namelist()):
            raise ValueError('APK does not contain ARM64 native libraries')
        for name, data in libraries(archive):
            row = {'library': name, 'sha256': hashlib.sha256(data).hexdigest(), 'warnings': []}
            try:
                row.update(inspect_elf(data))
            except (ValueError, struct.error) as error:
                row['errors'] = [str(error)]
            rows.append(row)
    return {'apk': str(apk.resolve()), 'sha256': hashlib.sha256(apk.read_bytes()).hexdigest(),
            'pageSize': PAGE, 'libraryCount': len(rows),
            'failedCount': sum(bool(row['errors']) for row in rows),
            'warningCount': sum(len(row['warnings']) for row in rows),
            'warningLibraryCount': sum(bool(row['warnings']) for row in rows), 'libraries': rows}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('apk', type=Path)
    parser.add_argument('--output', type=Path)
    args = parser.parse_args()
    report = audit(args.apk)
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + '\n')
    print(f"ARM64 / 16 KB: {report['libraryCount']} libraries, {report['failedCount']} failed, {report['warningCount']} warnings in {report['warningLibraryCount']} libraries")
    for row in report['libraries']:
        if row['errors']:
            print(row['library'] + ': ' + '; '.join(row['errors']))
        for warning in row['warnings']:
            print(row['library'] + ': WARNING: ' + warning)
    return 1 if report['failedCount'] else 0


if __name__ == '__main__':
    raise SystemExit(main())
