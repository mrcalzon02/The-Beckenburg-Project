"""Mount the original Eight Pines laundry shelf on its signed masonry wall."""

import argparse
from collections import Counter
from hashlib import file_digest
import json
from pathlib import Path
import struct
from zipfile import ZipFile

import numpy as np

from append_static_glb import read
from bind_site_finishes import active_nodes, transform
from build_eight_pines_guest_bath import COLLISION_TRIANGLE, ROOT, component, shape_triangles
from build_eight_pines_north_ridge import digest, save_glb
from native_collision_packet import split_native


PARENT = ROOT / 'development/levels/rebuild/eight-pines-guest-bath-roster-pass'
PARENT_STEM = 'motor-lodge-guest-bath-roster'
PARENT_ARCHIVE = '517b47f26a06fc2b482927344aa00dd05a053a289fe8ef8a052e1bea39e26f10'
PARENT_MANIFEST = {
    f'{PARENT_STEM}.glb': 'bcddbc20bab1bca2c503142e90adb7f08211bec9f9a739c5f8a95ff32edd6339',
    f'{PARENT_STEM}.hcs2': '7586bc65497aa84f6d8950f9ff87905d6d3ec9474e3cc8054b63d088dd34048d',
    'runtime-input.tsv': '54f3bd9114edc794e6672bf2c9d180702f275b0341e7e7563064ffc37f6e6d71',
    'door-schedule.tsv': '041c815a9f010478f2366bf2c419460d941c38a1dad48f1fec19b72cd6a3a1d0',
}
STEM = 'motor-lodge-housekeeping'
ASSET = 'level_laundry_shelf_worn'
ASSET_PATH = ROOT / 'assets/runtime/models' / f'{ASSET}.glb'
ASSET_SHA256 = '0762ab6403e0027893a072a39bc5afdf9d25e9c7b20e478d76f8db479979c3b9'
SHELF = 'Eight Pines laundry linen shelf 01'
WALL = 'WLD-16 clean laundry S end'
IRON = 'Rebuild Original iron worn'
BRACKET_SEAT_M = .004


def verify_sources(archive):
    files = {name: (PARENT / name).read_bytes() for name in PARENT_MANIFEST}
    manifest = (PARENT / 'source-hashes.tsv').read_bytes()
    if (dict(row.split('\t') for row in manifest.decode().splitlines()) != PARENT_MANIFEST
            or {name: digest(data) for name, data in files.items()} != PARENT_MANIFEST
            or digest(ASSET_PATH.read_bytes()) != ASSET_SHA256):
        raise ValueError('Housekeeping input differs from the signed roster or stock shelf')
    if archive is not None:
        with archive.open('rb') as stream:
            if file_digest(stream, 'sha256').hexdigest() != PARENT_ARCHIVE:
                raise ValueError('Housekeeping input archive differs from the signed guest bath roster')
            with ZipFile(stream) as package:
                prefix = 'org/beckenburg/sites/wld-16/guest-bath-roster/'
                for name, data in {**files, 'source-hashes.tsv': manifest}.items():
                    if package.read(prefix + name) != data:
                        raise ValueError(f'Guest bath roster archive mismatch for {name}')
                if digest(package.read(f'org/beckenburg/models/{ASSET}.glb')) != ASSET_SHA256:
                    raise ValueError('Guest bath roster archive contains a different stock shelf')
    return files


def registered_faces(raw):
    size, = struct.unpack_from('>H', raw)
    closed, count = struct.unpack_from('>BI', raw, 2 + size)
    rows = list(COLLISION_TRIANGLE.iter_unpack(raw[7 + size:]))
    if len(rows) != count:
        raise ValueError('Truncated native collision part')
    faces = np.asarray([row[:9] for row in rows]).reshape((-1, 3, 3))
    return faces, [row[9] for row in rows], closed


def mount(output, source, parts):
    document, binary = read(PARENT / f'{PARENT_STEM}.glb')
    index, shelf, old_pose = next(entry for entry in active_nodes(document) if entry[1].get('name') == SHELF)
    if (index not in document['scenes'][document.get('scene', 0)]['nodes'] or shelf.get('children')
            or shelf.get('extras', {}).get('source_asset') != ASSET
            or set(shelf) != {'name', 'mesh', 'scale', 'translation', 'extras'}
            or not np.allclose(old_pose[:3, :3], np.eye(3) * shelf['scale'][0])):
        raise ValueError('Signed shelf no longer has its original root placement and scale')
    by_name = {name: raw for name, _, raw in parts}
    wall, _, _ = registered_faces(by_name[WALL])
    physical, flags, closed = registered_faces(by_name[SHELF])
    old_faces = np.asarray([face for face, _ in shape_triangles(document, binary, shelf, old_pose)])
    if old_faces.shape != physical.shape or not np.allclose(old_faces, physical, rtol=0, atol=1e-6):
        raise ValueError('Signed shelf collision does not follow the mesh face and winding order')

    stock, original = read(ASSET_PATH)
    (_, model, stock_pose), = list(active_nodes(stock))
    brackets = np.asarray([face for face, material in shape_triangles(stock, original, model, stock_pose)
                           if material == IRON])
    wall_z = float(wall[..., 2].min())
    bracket_rear = float(brackets[..., 2].min())
    shelf['translation'] = [float(old_pose[0, 3]), 0, wall_z + BRACKET_SEAT_M + bracket_rear * shelf['scale'][2]]
    shelf['rotation'] = [0, 1, 0, 0]
    new_faces = np.asarray([face for face, _ in shape_triangles(document, binary, shelf, transform(shelf))])
    _, _, replacement = component(SHELF, new_faces, flags, closed)
    model_file = output / f'{STEM}.glb'
    save_glb(document, binary, model_file)
    if model_file.stat().st_size > 16_000_000:
        raise ValueError('Housekeeping GLB exceeds the native resource limit')
    physical_file = output / f'{STEM}.hcs2'
    physical_file.write_bytes(source[f'{PARENT_STEM}.hcs2'][:12] + b''.join(
        replacement if name == SHELF else raw for name, _, raw in parts))
    return model_file, physical_file, {
        'shelf_instance': SHELF,
        'stock_source': str(ASSET_PATH.relative_to(ROOT).as_posix()),
        'stock_source_sha256': ASSET_SHA256,
        'scale': shelf['scale'],
        'translation': shelf['translation'],
        'yaw_degrees': 180,
        'south_wall_z': wall_z,
        'bracket_seat_m': BRACKET_SEAT_M,
        'previous_render_collision_max_registration_error_m': float(np.max(np.abs(physical - old_faces))),
        'unchanged_collision_components': len(parts) - 1,
        'shelf_triangles': len(new_faces),
        'shelf_collision_flags': dict(sorted(Counter(flags).items())),
        'glb_bytes': model_file.stat().st_size,
    }


def build(output, archive):
    source = verify_sources(archive)
    output.mkdir(parents=True, exist_ok=True)
    parts = split_native(PARENT / f'{PARENT_STEM}.hcs2')
    model, physical, placement = mount(output, source, parts)
    layout = source['runtime-input.tsv']
    old_header, newline, body = layout.partition(b'\n')
    if not old_header.startswith(b'SOURCE\t') or not newline:
        raise ValueError('Signed roster has an invalid source header')
    ending = b'\r\n' if old_header.endswith(b'\r') else b'\n'
    signed = {name: digest((output / name).read_bytes()) for name in (model.name, physical.name)}
    header = ('SOURCE\t' + '\t'.join(signed.values())).encode()
    (output / 'runtime-input.tsv').write_bytes(header + ending + body)
    (output / 'door-schedule.tsv').write_bytes(source['door-schedule.tsv'])
    for name in ('runtime-input.tsv', 'door-schedule.tsv'):
        signed[name] = digest((output / name).read_bytes())
    (output / 'source-hashes.tsv').write_text(
        ''.join(f'{name}\t{value}\n' for name, value in signed.items()), encoding='utf8', newline='\n')
    report = json.dumps(dict(predecessor_archive_sha256=PARENT_ARCHIVE, predecessor_files=PARENT_MANIFEST,
                             placement=placement, signed=signed), indent=2) + '\n'
    (output / 'construction.json').write_text(report, encoding='utf8', newline='\n')
    print(report, end='')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('output', type=Path)
    parser.add_argument('--archive', type=Path, help='verify the signed roster resources in the predecessor JAR')
    args = parser.parse_args()
    build(args.output, args.archive)
