# ARM64 XML/XSLT wheels

These local build-100 wheels replace only the ARM64 native libraries in the
original Chaquopy `chaquopy-libxml2==2.9.8` and `chaquopy-libxslt==1.1.32` wheels.
The library versions stay fixed to preserve lxml ABI compatibility; this is not
a security version upgrade. ARM32 uses the upstream wheels for the same versions.

Rebuild from pinned source archives and wheel templates:

```sh
python3 tools/prepare-python-16k.py --ndk "$ANDROID_SDK_ROOT/ndk/29.0.14206865"
```

The script verifies downloaded SHA256 hashes, builds PIC liblzma statically,
retains XML/XPath/XSLT/EXSLT and XZ input support, links with 16 KB max/common page
sizes, preserves the unversioned SONAMEs expected by lxml, and regenerates wheel
RECORD hashes. See `tools/android-compatibility.md` for strict runtime checks and
remaining vendor-library blockers.
