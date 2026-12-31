"""Verify the three signed release APKs and their exact packaged React Native bundle."""
import hashlib
import json
import os
import re
import subprocess
import zipfile
from pathlib import Path

root = Path(__file__).resolve().parents[2]
sdk = Path(os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT') or Path.home() / 'Library/Android/sdk') / 'build-tools/37.0.0'
expected = '1b195a17fa1167e906e023b1ec1a27cad0677284c502f0b7f52aa49ca14322a6'
bundle = (root / "app/build/generated/tvNextAssets/index.android.bundle").read_bytes()
release = root / 'Release/apk'
devices = {'Phone': 'mobile', 'Tablet': 'mobile', 'TV': 'leanback'}
elf_class = {'armeabi-v7a': 1, 'arm64-v8a': 2}
version_name, version_code = '7.0.0', 700
packages = {device: release / f'MQTV-{device}-{version_name}.apk' for device in devices}
assert set(release.rglob('*.apk')) == set(packages.values()), 'Unexpected or missing release APKs'
results = []
for device, path in packages.items():
    flavor = devices[device]
    badging = subprocess.check_output([str(sdk / 'aapt2'), 'dump', 'badging', str(path)], text=True)
    manifest = subprocess.check_output([str(sdk / 'aapt2'), 'dump', 'xmltree', str(path), '--file', 'AndroidManifest.xml'], text=True)
    certs = subprocess.check_output([str(sdk / 'apksigner'), 'verify', '--print-certs', str(path)], text=True)
    cert = re.search(r'certificate SHA-256 digest: ([0-9a-f]+)', certs).group(1)
    assert cert == expected, path
    assert f"versionCode='{version_code}'" in badging and f"versionName='{version_name}'" in badging
    assert "application-label:'MQTV'" in badging
    assert 'application-debuggable' not in badging
    assert 'com.fongmi.android.tv.webui.NativeAppActivity' in badging
    assert 'com.fongmi.android.tv.probe' not in manifest
    assert ('android.intent.category.LEANBACK_LAUNCHER' in manifest) == (flavor == 'leanback'), path
    live_manifest = manifest.split('com.fongmi.android.tv.ui.activity.LiveActivity', 1)[1].split('E: activity', 1)[0]
    assert re.search(r'android:exported[^\n]*=false', live_manifest), 'Live selection activity must be internal'
    subprocess.check_call([str(sdk / 'zipalign'), '-c', '-P', '16', '4', str(path)], stdout=subprocess.DEVNULL)
    with zipfile.ZipFile(path) as archive:
        assert bundle and archive.read('assets/index.android.bundle') == bundle, path
        assert not any(n.startswith('assets/webui/') for n in archive.namelist()), path
        native = [name for name in archive.namelist() if name.startswith('lib/') and name.endswith('.so')]
        abis = {name.split('/')[1] for name in native}
        assert abis == set(elf_class), (path, abis)
        for abi in abis:
            for library in ('libreactnative.so', 'libhermesvm.so', 'libplayer.so', 'libmpv.so'):
                assert f'lib/{abi}/{library}' in native, (path, abi, library)
            for asset in ('stdlib', 'requirements'):
                assert f'assets/chaquopy/{asset}-{abi}.imy' in archive.namelist(), (path, abi, asset)
            assert any(n.startswith(f'assets/chaquopy/bootstrap-native/{abi}/') for n in archive.namelist()), (path, abi)
        for name in native:
            with archive.open(name) as entry:
                header = entry.read(5)
            assert header[:4] == b'\x7fELF' and header[4] == elf_class[name.split('/')[1]], (path, name)
    results.append({
        'source': str(path), 'fileName': path.name, 'applicationLabel': 'MQTV',
        'versionCode': version_code, 'versionName': version_name, 'flavor': flavor, 'device': device,
        'nativeAbis': sorted(abis), 'nativeLibraryCount': len(native), 'elfClassVerified': True,
        'debuggable': False, 'noProbeActivity': True, 'reactLauncherVerified': True,
        'liveSelectionInternal': True, 'signatureVerified': True, 'certificateSHA256': cert,
        'zipalignVerified': True, 'nativeBundleBytes': len(bundle),
        'sizeMiB': round(path.stat().st_size / 1048576, 1),
        'sha256': hashlib.sha256(path.read_bytes()).hexdigest(),
    })
print(json.dumps(results, ensure_ascii=False, indent=2))
