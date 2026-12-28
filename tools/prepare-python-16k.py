#!/usr/bin/env python3
"""Rebuild ABI-compatible ARM64 XML/XSLT wheels with 16 KB linker alignment.

Requires Python 3.12+, Android NDK 29, make and a Unix host. Retains the original
library versions and wheel metadata; this is not a security upgrade or runtime
acceptance. ARM32 packages are unaffected. Run strict device probes separately.
"""
import argparse
import base64
import csv
import hashlib
import io
import os
from pathlib import Path
import platform
import shutil
import subprocess
import tarfile
import urllib.request
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

ROOT = Path(__file__).resolve().parents[1]
NDK_VERSION = '29.0.14206865'
PACKAGES = {
    'libxml2': ('2.9.8', 'dcca21d624bbbe094fcc104e1f15f2eacfb65aecd0e38ed220aeca56b62c81e2',
                'f8a7adf4f565e4cec6add811a9886be2191e8214913987dce24a3bb522dcb4e3', ['libxml2.so']),
    'libxslt': ('1.1.32', 'b7da90eaa6b0dae9e9a3769e29a757342eef0edb9a7b431424814375414422af',
                '0526c414fc0af6f02b9e922042c79e3aa0e3c28fe093de3a38d834755ffc2a27', ['libxslt.so', 'libexslt.so']),
}
LINK_FLAGS = '-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384'


def download(url, target, expected):
    if not target.exists():
        print(f'Downloading {url}', flush=True)
        partial = target.with_suffix(target.suffix + '.part')
        with urllib.request.urlopen(url, timeout=60) as response, partial.open('wb') as out:
            shutil.copyfileobj(response, out)
        partial.replace(target)
    if hashlib.sha256(target.read_bytes()).hexdigest() != expected:
        raise SystemExit(f'Checksum mismatch: {target}')
    return target


def replace_once(path, before, after):
    text = path.read_text()
    if text.count(before) != 1:
        raise SystemExit(f'Expected exactly one source patch match in {path}: {before!r}')
    path.write_text(text.replace(before, after))


def source(cache, package, version, checksum, url=None):
    archive = download(url or f'https://download.gnome.org/sources/{package}/{".".join(version.split(".")[:2])}/{package}-{version}.tar.xz',
                       cache / f'{package}-{version}.tar.xz', checksum)
    directory = cache / f'{package}-{version}'
    marker = directory / '.tv-verified-source'
    if not directory.exists():
        with tarfile.open(archive) as bundle:
            bundle.extractall(cache, filter='data')
        marker.write_text(checksum + '\n')
    if not marker.exists() or marker.read_text().strip() != checksum:
        raise SystemExit(f'Unverified existing source directory: {directory}')
    return directory


def run(command, cwd, env, log):
    print(' '.join(map(str, command)), flush=True)
    with log.open('w') as stream:
        try:
            subprocess.run(command, cwd=cwd, env=env, stdout=stream, stderr=subprocess.STDOUT, check=True)
        except subprocess.CalledProcessError:
            raise SystemExit(f'Build command failed; see {log}')


def build(cache, ndk, jobs):
    if not (ndk / 'source.properties').exists() or f'Pkg.Revision = {NDK_VERSION}' not in (ndk / 'source.properties').read_text():
        raise SystemExit(f'Requires pinned NDK {NDK_VERSION}: {ndk}')
    host = {'Darwin': 'darwin-x86_64', 'Linux': 'linux-x86_64'}.get(platform.system())
    if host is None:
        raise SystemExit('Build on macOS or Linux')
    tools = ndk / 'toolchains/llvm/prebuilt' / host / 'bin'
    if not (tools / 'aarch64-linux-android24-clang').is_file():
        raise SystemExit(f'Missing NDK compiler: {tools}')
    prefix = cache / 'prefix'
    env = os.environ.copy()
    env.update(PATH=str(tools) + os.pathsep + env['PATH'], CC='aarch64-linux-android24-clang',
               AR='llvm-ar', RANLIB='llvm-ranlib', STRIP='llvm-strip', CFLAGS='-O2 -fPIC',
               LDFLAGS=LINK_FLAGS + ' -Wl,--undefined-version')
    # The original wheel includes XZ support. Build liblzma statically so XML
    # keeps that capability without introducing a new Android shared library.
    xz = source(cache, 'xz', '5.2.5',
                '3e1e518ffc912f86608a8cb35e4bd41ad1aec210df2a47aaa1f95e7f5576ef56',
                'https://download.sourceforge.net/lzmautils/xz-5.2.5.tar.xz')
    run(['./configure', '--host=aarch64-linux-android', f'--prefix={prefix}',
         '--disable-shared', '--enable-static', '--with-pic', '--disable-xz',
         '--disable-xzdec', '--disable-lzmadec', '--disable-lzmainfo', '--disable-scripts',
         '--disable-doc'], xz, env, cache / 'xz-config.log')
    run(['make', f'-j{jobs}'], xz, env, cache / 'xz-build.log')
    run(['make', 'install'], xz, env, cache / 'xz-install.log')
    env.update(CPPFLAGS=f'-I{prefix}/include',
               LDFLAGS=f'-L{prefix}/lib ' + LINK_FLAGS + ' -Wl,--undefined-version')
    xml = source(cache, 'libxml2', *PACKAGES['libxml2'][:2])
    run(['./configure', '--host=aarch64-linux-android', f'--prefix={prefix}', '--without-python',
         f'--with-lzma={prefix}', '--without-iconv', '--with-zlib', '--disable-static'], xml, env, cache / 'xml-config.log')
    replace_once(xml / 'Makefile', '-version-info $(LIBXML_VERSION_INFO)', '-avoid-version')
    run(['make', f'-j{jobs}'], xml, env, cache / 'xml-build.log')
    run(['make', 'install'], xml, env, cache / 'xml-install.log')
    xslt = source(cache, 'libxslt', *PACKAGES['libxslt'][:2])
    patch = xslt / 'libxslt/extensions.c'
    before = ('xsltHashScannerModuleFree(void *payload ATTRIBUTE_UNUSED,\n'
              '                          void *data ATTRIBUTE_UNUSED,\n'
              '                          xmlChar * name ATTRIBUTE_UNUSED)')
    after = before.replace('xmlChar * name', 'const xmlChar * name')
    # An exact post-image check makes repeated builds safe without broad substitutions.
    if after not in patch.read_text():
        replace_once(patch, before, after)
    env.update(LDFLAGS=f'-L{prefix}/lib ' + LINK_FLAGS,
               CPPFLAGS=f'-I{prefix}/include/libxml2')
    run(['./configure', '--host=aarch64-linux-android', f'--prefix={prefix}', '--without-python',
         '--without-crypto', f'--with-libxml-prefix={prefix}', '--disable-static'], xslt, env, cache / 'xslt-config.log')
    for folder, variable in [('libxslt', 'LIBXSLT_VERSION_INFO'), ('libexslt', 'LIBEXSLT_VERSION_INFO')]:
        replace_once(xslt / folder / 'Makefile', f'-version-info $({variable})', '-avoid-version')
    run(['make', f'-j{jobs}'], xslt, env, cache / 'xslt-build.log')
    run(['make', 'install'], xslt, env, cache / 'xslt-install.log')
    return prefix


def package_wheels(cache, prefix, output):
    staged = []
    for package, (version, _, wheel_hash, libraries) in PACKAGES.items():
        filename = f'chaquopy_{package}-{version}-2-py3-none-android_21_arm64_v8a.whl'
        template = download(f'https://chaquo.com/pypi-13.1/chaquopy-{package}/{filename}', cache / filename, wheel_hash)
        with ZipFile(template) as wheel:
            contents = {name: wheel.read(name) for name in wheel.namelist() if not name.endswith('/')}
        for library in libraries:
            data = (prefix / 'lib' / library).read_bytes()
            if data[:6] != b'\x7fELF\x02\x01' or data[18:20] != b'\xb7\x00':
                raise SystemExit(f'Expected ARM64 ELF: {library}')
            key = f'chaquopy/lib/{library}'
            if key not in contents:
                raise SystemExit(f'Template is missing {key}')
            contents[key] = data
        metadata = f'chaquopy_{package}-{version}.dist-info'
        wheel_key = metadata + '/WHEEL'
        text = contents[wheel_key].decode()
        if text.count('Build: 2\n') != 1:
            raise SystemExit(f'Unexpected build metadata: {template}')
        contents[wheel_key] = text.replace('Build: 2\n', 'Build: 100\n').encode()
        record_key = metadata + '/RECORD'
        contents.pop(record_key)
        record = io.StringIO(newline='')
        writer = csv.writer(record, lineterminator='\n')
        for name, data in sorted(contents.items()):
            digest = base64.urlsafe_b64encode(hashlib.sha256(data).digest()).rstrip(b'=').decode()
            writer.writerow([name, 'sha256=' + digest, len(data)])
        writer.writerow([record_key, '', ''])
        contents[record_key] = record.getvalue().encode()
        target = cache / filename.replace('-2-py3-', '-100-py3-')
        with ZipFile(target, 'w', compression=ZIP_DEFLATED) as wheel:
            for name, data in sorted(contents.items()):
                entry = ZipInfo(name, date_time=(2026, 1, 1, 0, 0, 0))
                entry.compress_type = ZIP_DEFLATED
                entry.external_attr = 0o100644 << 16
                wheel.writestr(entry, data)
        staged.append(target)
    output.mkdir(parents=True, exist_ok=True)
    for target in staged:
        shutil.copy2(target, output / target.name)
        print(f'Created {output / target.name}', flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--ndk', type=Path, help=f'Android NDK {NDK_VERSION} directory')
    parser.add_argument('--cache', type=Path, default=ROOT / 'build/python-16k-lzma')
    parser.add_argument('--output', type=Path, default=ROOT / 'core/chaquo/wheels')
    parser.add_argument('--jobs', type=int, default=min(os.cpu_count() or 1, 8))
    parser.add_argument('--prefix-built', type=Path, help='Package existing prefix/lib outputs without compiling')
    args = parser.parse_args()
    if args.jobs < 1:
        parser.error('--jobs must be positive')
    if not args.prefix_built and not args.ndk:
        parser.error('Set --ndk, or use --prefix-built for an existing build')
    cache = args.cache.resolve()
    cache.mkdir(parents=True, exist_ok=True)
    prefix = args.prefix_built.resolve() if args.prefix_built else build(cache, args.ndk.resolve(), args.jobs)
    package_wheels(cache, prefix, args.output.resolve())


if __name__ == '__main__':
    main()
