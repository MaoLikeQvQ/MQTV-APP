"""Generate GitHub release deltas from two directories of signed MQTV APKs."""
import argparse
import hashlib
import mmap
from pathlib import Path
import re
import struct
import zipfile


def offset(data, entry):
    pos = entry.header_offset
    return pos + 30 + sum(struct.unpack_from("<HH", data, pos + 26))


def generate(old, new, out):
    # Copy unchanged compressed ZIP payloads verbatim, including native libraries.
    # Headers, alignment, signing block and central directory remain target bytes.
    with old.open("rb") as a, new.open("rb") as b, zipfile.ZipFile(old) as base, \
            zipfile.ZipFile(new) as target, mmap.mmap(a.fileno(), 0, access=mmap.ACCESS_READ) as src, \
            mmap.mmap(b.fileno(), 0, access=mmap.ACCESS_READ) as dst, out.open("wb") as patch:
        patch.write(b"MQD1" + hashlib.sha256(src).digest())
        cursor = 0
        for entry in sorted(target.infolist(), key=lambda e: e.header_offset):
            size = entry.compress_size
            if size < 64:
                continue
            try:
                previous = base.getinfo(entry.filename)
            except KeyError:
                continue
            if previous.compress_size != size or previous.CRC != entry.CRC:
                continue
            start = offset(dst, entry)
            source = offset(src, previous)
            if src[source:source + size] != dst[start:start + size]:
                continue
            if start > cursor:
                patch.write(struct.pack(">i", start - cursor))
                patch.write(dst[cursor:start])
            patch.write(struct.pack(">ii", -size, source))
            cursor = start + size
        if cursor < len(dst):
            patch.write(struct.pack(">i", len(dst) - cursor))
            patch.write(dst[cursor:])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("old", type=Path)
    parser.add_argument("new", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=True)
    for device in ("Phone", "Tablet", "TV"):
        prefix = "MQTV-" + device + "-"
        old, = args.old.glob(prefix + "*.apk")
        new, = args.new.glob(prefix + "*.apk")
        def code(path):
            version = path.stem[len(prefix):]
            if not re.fullmatch(r"[0-9]+\.[0-9]\.[0-9]", version):
                raise ValueError(path)
            return int(version.replace(".", ""))
        if code(old) >= code(new):
            raise ValueError("Expected a newer target APK")
        out = args.output / f"{new.stem}-from-{code(old)}.mqd"
        generate(old, new, out)
        if out.stat().st_size >= new.stat().st_size:
            out.unlink()
            print(device, "full APK only")
        else:
            print(out, out.stat().st_size, "/", new.stat().st_size)


if __name__ == "__main__":
    main()
