#!/usr/bin/env python3
"""Build/validate a read-only Android art bundle from the official PIXUBI roster ZIP.

Web character IDs are a separate namespace. This tool never edits RobotSeries,
player data, Genesis, KAGE, MK, or firmware, and uses only the explicit additive Android identity table.
"""
import argparse
import hashlib
import io
import json
from pathlib import Path, PurePosixPath
import shutil
import subprocess
import tempfile
import zipfile

IDS = ('sai', 'vira', 'shum', 'sova', 'plyushch', 'mavka', 'karto', 'lira', 'kliuch', 'bast', 'arka', 'bit')
TIERS = ('MK1', 'MK2', 'MK3', 'MK4')
MOTIONS = {'agile', 'hover', 'organic', 'phase', 'utility', 'heavy'}
BINDINGS = {key: key.upper() for key in IDS}
MAX_TOTAL = 32 * 1024 * 1024


def digest(data):
    return hashlib.sha256(data).hexdigest()


def safe_path(path):
    p = PurePosixPath(path)
    if (not isinstance(path, str) or str(p) != path or p.is_absolute()
            or any(part in ('', '.', '..') for part in p.parts)
            or not path.startswith('images/') or '\\' in path):
        raise ValueError('Invalid asset path: ' + str(path))
    return p


def validate(manifest, files):
    if manifest.get('schemaVersion') != 1 or manifest.get('packageId') != 'pixubi.web-hangar':
        raise ValueError('Unsupported web hangar package')
    if manifest.get('androidBindings') != BINDINGS:
        raise ValueError('Only the explicit additive Android identity table is allowed')
    if not isinstance(manifest.get('sourceCommit'), str) or len(manifest['sourceCommit']) != 40:
        raise ValueError('Missing exact source commit')
    robots = manifest['characters']
    if len(robots) != 12 or {r['id'] for r in robots} != set(IDS):
        raise ValueError('Expected exactly the 12 web IDs; protected/unknown/duplicate characters are rejected')
    referenced = set()
    for r in robots:
        if r['motion'] not in MOTIONS or not r['name'].strip():
            raise ValueError('Invalid character metadata')
        forms = r['forms']
        if len(forms) != 4 or {f['tierId'] for f in forms} != set(TIERS):
            raise ValueError('Expected exactly MK1..MK4 for ' + r['id'])
        for f in forms:
            if f['webStageIndex'] != TIERS.index(f['tierId']):
                raise ValueError('Stage index mismatch')
            if not 1 <= f['width'] <= 1024 or not 1 <= f['height'] <= 1024:
                raise ValueError('Canvas dimensions exceed the decode budget')
            paths = [f['image']]
            if r['id'] == 'sova':
                flight = f['flight']
                if len(flight['frames']) != 6 or flight['frameMillis'] != [75] * 6:
                    raise ValueError('Sova must retain all six original flight frames and timings')
                paths += flight['frames']
            elif 'flight' in f:
                raise ValueError('Unexpected flight clip')
            prefix = f"images/{r['id']}/{f['tierId']}/"
            for path in paths:
                safe_path(path)
                if not path.startswith(prefix) or path in referenced:
                    raise ValueError('Duplicate/cross-character asset: ' + path)
                referenced.add(path)
    inventory = manifest['files']
    if len(inventory) != 72 or len({e['path'] for e in inventory}) != len(inventory):
        raise ValueError('Expected 48 portraits and 24 flight frames')
    if {e['path'] for e in inventory} != referenced or set(files) != referenced:
        raise ValueError('Asset inventory is incomplete or contains extra files')
    if sum(len(data) for data in files.values()) > MAX_TOTAL:
        raise ValueError('Package exceeds the byte budget')
    for entry in inventory:
        data = files[entry['path']]
        if len(data) != entry['size'] or digest(data) != entry['sha256']:
            raise ValueError('Asset integrity failed: ' + entry['path'])
    return manifest


def import_roster(package, metadata_path, destination):
    from PIL import Image
    metadata = json.loads(metadata_path.read_text())
    files, characters = {}, []
    with zipfile.ZipFile(package) as source:
        names = source.namelist()
        if len(names) != len(set(names)) or len(names) > 60 or sum(e.file_size for e in source.infolist()) > MAX_TOTAL:
            raise ValueError('Invalid source archive inventory')
        raw = json.loads(source.read('manifest.json'))
        if raw['schemaVersion'] != 1 or raw['sourceCommit'] != metadata['sourceCommit']:
            raise ValueError('Source commit and metadata do not match')
        robots = raw['robots']
        if len(robots) != 12 or {r['id'] for r in robots} != set(IDS):
            raise ValueError('Unexpected/duplicate/protected source identities')
        used = {'manifest.json', 'README.uk.md'}
        for r in robots:
            extra = metadata['characters'][r['id']]
            stages = r['stages']
            if len(stages) != 4 or {f['stage'] for f in stages} != {1, 2, 3, 4}:
                raise ValueError('Missing or duplicate source stage')
            forms = []
            for form in stages:
                stage = form['stage']
                tier = TIERS[stage - 1]  # Explicit 1 -> MK1, 2 -> MK2, 3 -> MK3, 4 -> MK4.
                portrait = form['portrait']
                expected = f"art/{r['id']}/stage-{stage}/portrait.webp"
                if portrait['file'] != expected:
                    raise ValueError('Cross-character or unsafe source path')
                data = source.read(expected)
                used.add(expected)
                if digest(data) != portrait['sha256']:
                    raise ValueError('Source portrait checksum mismatch')
                im = Image.open(io.BytesIO(data))
                if im.size != (portrait['width'], portrait['height']) or im.n_frames != portrait['frames'] or im.n_frames != 1:
                    raise ValueError('Source portrait dimensions/frame count mismatch')
                if im.mode != 'RGBA' or im.getchannel('A').getextrema() != (0, 255):
                    raise ValueError('Portrait must contain visible pixels and transparency')
                target = f"images/{r['id']}/{tier}/portrait.webp"
                files[target] = data
                f = dict(tierId=tier, webStageIndex=stage - 1, name=form['name'],
                         description=extra['descriptions'][stage - 1], image=target, width=im.width, height=im.height)
                if r['id'] == 'sova':
                    original = form['optionalFlight']
                    path = f"art/sova/stage-{stage}/flight.webp"
                    if original['file'] != path:
                        raise ValueError('Invalid source flight path')
                    encoded = source.read(path)
                    used.add(path)
                    if digest(encoded) != original['sha256']:
                        raise ValueError('Source flight checksum mismatch')
                    flight = Image.open(io.BytesIO(encoded))
                    if flight.size != im.size or flight.n_frames != original['frames'] or flight.n_frames != 6:
                        raise ValueError('Source flight dimensions/frame count mismatch')
                    frames, durations = [], []
                    for n in range(flight.n_frames):
                        flight.seek(n)
                        rgba = flight.convert('RGBA')
                        frame = io.BytesIO()
                        rgba.save(frame, format='PNG')
                        frame_path = f"images/sova/{tier}/flight-{n:03}.png"
                        files[frame_path] = frame.getvalue()
                        frames.append(frame_path)
                        durations.append(flight.info['duration'])
                    f['flight'] = dict(frames=frames, frameMillis=durations)
                forms.append(f)
            characters.append(dict(id=r['id'], name=r['name'], motion=extra['motion'], role=extra['role'], trait=extra['trait'], forms=forms))
        if used != set(names):
            raise ValueError('Extra or missing source archive entries')
    manifest = dict(schemaVersion=1, packageId='pixubi.web-hangar', packageVersion='1.0.0',
                    sourceCommit=raw['sourceCommit'], sourceArchiveSha256=digest(package.read_bytes()),
                    androidBindings=BINDINGS, characters=characters,
                    files=[dict(path=path, size=len(data), sha256=digest(data)) for path, data in sorted(files.items())])
    validate(manifest, files)
    destination.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(destination, 'w', zipfile.ZIP_DEFLATED) as z:
        z.writestr('manifest.json', json.dumps(manifest, ensure_ascii=False, indent=2) + '\n')
        for path, data in sorted(files.items()):
            z.writestr(path, data)
    return manifest


def read_package(path):
    with zipfile.ZipFile(path) as z:
        names = z.namelist()
        if len(names) != len(set(names)) or len(names) != 73:
            raise ValueError('Duplicate or unexpected ZIP entries')
        if sum(e.file_size for e in z.infolist()) > MAX_TOTAL:
            raise ValueError('ZIP exceeds the byte budget')
        for name in names:
            if name != 'manifest.json':
                safe_path(name)
        manifest = json.loads(z.read('manifest.json'))
        files = {n: z.read(n) for n in names if n != 'manifest.json'}
    return validate(manifest, files), files


def install_package(package, destination):
    manifest, files = read_package(package)  # Validate the complete package before changing any files.
    destination.parent.mkdir(parents=True, exist_ok=True)
    if destination.exists():
        raise ValueError('Destination already exists; choose a new package version')
    with tempfile.TemporaryDirectory(dir=destination.parent) as temp:
        stage = Path(temp) / 'bundle'
        stage.mkdir()
        (stage / 'manifest.json').write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + '\n')
        for name, data in files.items():
            p = stage / name
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_bytes(data)
        shutil.move(str(stage), destination)
    return manifest


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest='command', required=True)
    export = sub.add_parser('import-roster')
    export.add_argument('source', type=Path)
    export.add_argument('metadata', type=Path)
    export.add_argument('package', type=Path)
    check = sub.add_parser('validate')
    check.add_argument('package', type=Path)
    install = sub.add_parser('install')
    install.add_argument('package', type=Path)
    install.add_argument('destination', type=Path)
    args = parser.parse_args()
    if args.command == 'import-roster':
        manifest = import_roster(args.source, args.metadata, args.package)
    elif args.command == 'validate':
        manifest, _ = read_package(args.package)
    else:
        manifest = install_package(args.package, args.destination)
    print(json.dumps(dict(sourceCommit=manifest['sourceCommit'], characters=12, forms=48, flightFrames=24,
                          androidBindings=manifest['androidBindings']), ensure_ascii=False))


if __name__ == '__main__':
    main()
