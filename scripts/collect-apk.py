#!/usr/bin/env python3
"""Collect one AGP-built APK with its version and SHA-256; validate release tag metadata."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil


def collect(variant, tag=None):
    root = Path(__file__).resolve().parent.parent
    folder = root / 'app/build/outputs/apk' / variant
    metadata = json.loads((folder / 'output-metadata.json').read_text())
    if metadata['applicationId'] != 'org.modernleanback.launcher':
        raise ValueError('Unexpected application ID')
    elements = metadata['elements']
    if len(elements) != 1:
        raise ValueError('Expected exactly one universal APK')
    element = elements[0]
    version = element['versionName']
    if not version or any(c not in '0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ.-+' for c in version):
        raise ValueError('Invalid version name')
    if tag and tag != 'v' + version:
        raise ValueError(f'Tag {tag!r} does not match application version v{version}')
    apk = (folder / element['outputFile']).resolve()
    if apk.parent != folder.resolve() or not apk.is_file():
        raise ValueError('Invalid APK output path')
    output = root / 'dist'
    output.mkdir(exist_ok=True)
    name = f'ModernLeanback-{version}-{variant}.apk'
    target = output / name
    shutil.copyfile(apk, target)
    checksum = hashlib.sha256(target.read_bytes()).hexdigest()
    (output / (name + '.sha256')).write_text(f'{checksum}  {name}\n')
    print(target.relative_to(root))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('variant', choices=('debug', 'release'))
    parser.add_argument('--tag')
    args = parser.parse_args()
    collect(args.variant, args.tag)
