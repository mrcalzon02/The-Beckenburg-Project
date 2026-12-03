"""Place the manager's loose register and shift mug on the signed side table."""

import argparse
from hashlib import file_digest
import json
from pathlib import Path
from zipfile import ZipFile

import numpy as np

from append_static_glb import read
from build_eight_pines_guest_bath import ROOT
from build_eight_pines_housekeeping import registered_faces
from build_eight_pines_north_ridge import digest
from native_collision_packet import split_native


PARENT = ROOT / 'development/levels/rebuild/eight-pines-heating-plant-pass'
PARENT_STEM = 'motor-lodge-heating-plant'
PARENT_ARCHIVE = '18dc2fc898b2374a621210648559cdea6292ac3639e8deac6ce17dcfd44d0a73'
PARENT_MANIFEST = {
    f'{PARENT_STEM}.glb': '02b192c8975c19f736ca17880635a74cbd01bc5e34af2163f538bef1052563de',
    f'{PARENT_STEM}.hcs2': '12e0452c521aa4f9b7341c8d0cd01596c81bddd2a971f4e753e0a09817f863bb',
    'runtime-input.tsv': '5821a5f4cb8d1fea74cf1af4890dd0eadb4d0f642b7ccd3d818ef7357ec71e74',
    'door-schedule.tsv': '1dbc037e6eee77a5f1829d92a5e8a7c97eba288706daa56eb131cbe5cec2648c',
}
STEM = 'motor-lodge-manager-story'
ASSETS = ROOT / 'assets/runtime/models'
TABLE = 'Eight Pines manager side table 01'
TABLE_Y = .6400001645088196
TABLE_FACES = 470
BODY_AND_OPTICAL = 6
LOOSE_SUPPORT = 8
REVIEWED_HCS = '41c438f82c533ac85a9c8a32bab954af998409532bad69a017efc4edf7a28071'
BELONGINGS = (
    ('PINES_MANAGER_TRAVELLER_REGISTER', 'BOOK', 10.57, 49.405, -.21,
     'cbeb20e3f7d0575e196cc3c14c6b16607a2c9d1623cb22301b62f523126a3bc8'),
    ('PINES_MANAGER_SHIFT_MUG', 'MUG', 10.815, 49.57, -.48,
     '449cdc544ed7304630ad63a128acabb03d8fb3b85182abdb04d7b50c90d3320a'),
)


def asset_for(kind):
    return f'level_loose_{kind.lower()}_worn.glb'


def verify_predecessor(archive):
    files = {name: (PARENT / name).read_bytes() for name in PARENT_MANIFEST}
    manifest = (PARENT / 'source-hashes.tsv').read_bytes()
    if (dict(row.split('\t') for row in manifest.decode().splitlines()) != PARENT_MANIFEST
            or {name: digest(data) for name, data in files.items()} != PARENT_MANIFEST):
        raise ValueError('Manager story input differs from the signed Heating Plant packet')
    stock = {}
    for _, kind, _, _, _, sha in BELONGINGS:
        asset = asset_for(kind)
        stock[asset] = (ASSETS / asset).read_bytes()
        if digest(stock[asset]) != sha:
            raise ValueError(f'Manager story stock model differs for {kind}')
    if archive is not None:
        with archive.open('rb') as stream:
            if file_digest(stream, 'sha256').hexdigest() != PARENT_ARCHIVE:
                raise ValueError('Manager story input archive differs from signed Heating Plant')
            with ZipFile(stream) as package:
                prefix = 'org/beckenburg/sites/wld-16/heating-plant/'
                for name, data in {**files, 'source-hashes.tsv': manifest}.items():
                    if package.read(prefix + name) != data:
                        raise ValueError(f'Heating Plant archive mismatch for {name}')
                for name, data in stock.items():
                    if package.read(f'org/beckenburg/models/{name}') != data:
                        raise ValueError(f'Heating Plant archive model mismatch for {name}')
    return files


def tabletop(source):
    parts = split_native(PARENT / f'{PARENT_STEM}.hcs2')
    _, count, raw = next(part for part in parts if part[0] == TABLE)
    faces, flags, closed = registered_faces(raw)
    assert len(parts) == 484 and count == TABLE_FACES and not closed and set(flags) == {BODY_AND_OPTICAL}
    normals = np.cross(faces[:, 1] - faces[:, 0], faces[:, 2] - faces[:, 0])
    bear = np.flatnonzero((normals[:, 1] > 0) & (faces[..., 1] == TABLE_Y).all(axis=1))
    assert len(bear) == 2 and TABLE_Y == float(faces[..., 1].max())
    revised = bytearray(raw)
    for index in bear:
        offset = 7 + len(TABLE.encode()) + 37 * int(index) + 36
        assert revised[offset] == BODY_AND_OPTICAL
        revised[offset] |= LOOSE_SUPPORT
    physical = source[:12] + b''.join(revised if name == TABLE else record for name, _, record in parts)
    if digest(physical) != REVIEWED_HCS:
        raise ValueError('Manager tabletop does not match the signed two-face object-only bearing study')
    points = faces[bear].reshape(-1, 3)
    return physical, {'component': TABLE, 'faces': TABLE_FACES, 'added_loose_bearing_faces': bear.tolist(),
                      'flags_before_after': [BODY_AND_OPTICAL, BODY_AND_OPTICAL | LOOSE_SUPPORT],
                      'bounds_m': [points.min(axis=0).tolist(), points.max(axis=0).tolist()],
                      'unchanged_collision_components': len(parts) - 1}


def build(output, archive):
    source = verify_predecessor(archive)
    physical, placement = tabletop(source[f'{PARENT_STEM}.hcs2'])
    images = len(read(PARENT / f'{PARENT_STEM}.glb')[0]['images'])
    assert images == 64
    output.mkdir(parents=True, exist_ok=True)
    resources = {f'{STEM}.glb': source[f'{PARENT_STEM}.glb'], f'{STEM}.hcs2': physical}
    header, newline, body = source['runtime-input.tsv'].partition(b'\n')
    assert newline and header.startswith(b'SOURCE\t')
    ending = b'\r\n' if header.endswith(b'\r') else b'\n'
    assert body.endswith(ending)
    signed = {name: digest(data) for name, data in resources.items()}
    authority = ('SOURCE\t' + '\t'.join(signed.values())).encode()
    rows = [f'LOOSE\t{label}\t9\t{kind}\t{TABLE}\t{x}\t{TABLE_Y}\t{z}\t{yaw}'
            for label, kind, x, z, yaw, _ in BELONGINGS]
    resources['runtime-input.tsv'] = authority + ending + body + ending.join(row.encode() for row in rows) + ending
    resources['door-schedule.tsv'] = source['door-schedule.tsv']
    signed.update({name: digest(data) for name, data in resources.items()})
    for name, data in resources.items():
        (output / name).write_bytes(data)
    (output / 'source-hashes.tsv').write_text(''.join(f'{name}\t{sha}\n' for name, sha in signed.items()),
                                              encoding='utf8', newline='\n')
    report = dict(predecessor_archive_sha256=PARENT_ARCHIVE, predecessor_files=PARENT_MANIFEST,
                  active_images=images, tabletop=placement,
                  loose_belongings=[dict(id=label, kind=kind, owner=9, source_asset=asset_for(kind),
                                         source_sha256=sha, pivot_m=[x, TABLE_Y, z], yaw_radians=yaw)
                                    for label, kind, x, z, yaw, sha in BELONGINGS], signed=signed)
    (output / 'construction.json').write_text(json.dumps(report, indent=2) + '\n', encoding='utf8', newline='\n')
    print(json.dumps(signed, indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--archive', type=Path, help='verify and bind the original signed Heating Plant JAR')
    options = parser.parse_args()
    build(options.output, options.archive)
