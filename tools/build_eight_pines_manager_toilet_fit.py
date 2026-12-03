"""Seat the original Eight Pines manager toilet against the finished wall."""

import argparse
from hashlib import file_digest
import json
from pathlib import Path
from zipfile import ZipFile

import numpy as np

from append_static_glb import read
from bind_site_finishes import active_nodes
from build_eight_pines_guest_bath import ROOT, component, shape_triangles
from build_eight_pines_housekeeping import registered_faces
from build_eight_pines_north_ridge import digest, save_glb
from native_collision_packet import split_native


PARENT = ROOT / 'development/levels/rebuild/eight-pines-manager-story-pass'
PARENT_STEM = 'motor-lodge-manager-story'
PARENT_ARCHIVE = 'e6e86010f78831a7d920aa354d195a81485a4f344e88586abfb0ee593f76caf3'
PARENT_MANIFEST = {
    f'{PARENT_STEM}.glb': '02b192c8975c19f736ca17880635a74cbd01bc5e34af2163f538bef1052563de',
    f'{PARENT_STEM}.hcs2': '41c438f82c533ac85a9c8a32bab954af998409532bad69a017efc4edf7a28071',
    'runtime-input.tsv': '0818b7c811dfe0f3f28c7f3b0bd1f8f6b34f905607eb35237d0abeba6c7e4ff2',
    'door-schedule.tsv': '1dbc037e6eee77a5f1829d92a5e8a7c97eba288706daa56eb131cbe5cec2648c',
}
STEM = 'motor-lodge-manager-toilet-fit'
PREFIX = 'Eight Pines manager bath '
TOILET = PREFIX + 'toilet'
ASSET = 'toilet_mp_1'
ASSET_SHA = '4fe48e46a8a10acf35167ddc6cc62aaaba645c9996b5325bb505d164d9512f3e'
TRANSLATION = np.array([.05575, 0, -.0295])


def signed_predecessor(archive):
    files = {name: (PARENT / name).read_bytes() for name in PARENT_MANIFEST}
    manifest = (PARENT / 'source-hashes.tsv').read_bytes()
    if (dict(row.split('\t') for row in manifest.decode().splitlines()) != PARENT_MANIFEST
            or {name: digest(data) for name, data in files.items()} != PARENT_MANIFEST):
        raise ValueError('Toilet fit input differs from the signed Manager Story packet')
    asset_name = f'{ASSET}.glb'
    stock = (ROOT / 'assets/runtime/models' / asset_name).read_bytes()
    if digest(stock) != ASSET_SHA:
        raise ValueError('Original manager toilet model differs from the reviewed asset')
    if archive is not None:
        with archive.open('rb') as stream:
            if file_digest(stream, 'sha256').hexdigest() != PARENT_ARCHIVE:
                raise ValueError('Toilet fit input archive differs from signed Manager Story')
        with ZipFile(archive) as package:
            prefix = 'org/beckenburg/sites/wld-16/manager-story/'
            for name, data in {**files, 'source-hashes.tsv': manifest}.items():
                if package.read(prefix + name) != data:
                    raise ValueError(f'Manager Story archive mismatch for {name}')
            if package.read(f'org/beckenburg/models/{asset_name}') != stock:
                raise ValueError('Manager Story archive does not contain the original toilet model')
    return files


def clearances(faces, room):
    points = faces.reshape(-1, 3)
    north_z = room['north tile facing'][..., 2].max()
    south_z = room['south partition'][..., 2].min()
    floor_y = room['supported tile floor'][..., 1].max()
    # Heights isolate the full cistern lid and the low rear waste connection.
    lid = points[(points[:, 1] >= .9600) & (points[:, 1] < .990)]
    waste = points[points[:, 1] < .252]
    return dict(lid_to_wall_m=float(lid[:, 2].min() - north_z),
                waste_into_wall_m=float(north_z - waste[:, 2].min()),
                pedestal_below_tile_m=float(floor_y - points[:, 1].min()),
                bowl_to_partition_m=float(south_z - points[:, 2].max()),
                basin_gap_m=float(points[:, 0].min() - room['basin'][..., 0].max()),
                shower_gap_m=float(room['shower'][..., 0].min() - points[:, 0].max()))


def build(output, archive):
    source = signed_predecessor(archive)
    output.mkdir(parents=True, exist_ok=True)
    model = output / f'{STEM}.glb'
    physical = output / f'{STEM}.hcs2'
    document, binary = read(PARENT / f'{PARENT_STEM}.glb')
    (index, node, before_pose), = [entry for entry in active_nodes(document)
                                  if entry[1].get('name') == TOILET]
    if (index not in document['scenes'][document.get('scene', 0)]['nodes'] or node.get('children')
            or node.get('extras', {}).get('sourceAsset') != ASSET
            or set(node).intersection({'matrix', 'translation', 'rotation', 'scale'}) != {'matrix'}
            or not np.allclose(before_pose[:3, :3], np.eye(3), rtol=0, atol=1e-12)
            or not np.array_equal(before_pose[:3, 3], [11.30, .23454, 40.84325])):
        raise ValueError('Original manager toilet no longer has the reviewed pose')
    pose = before_pose.copy()
    pose[:3, 3] += TRANSLATION
    node['matrix'] = pose.T.ravel().tolist()

    parts = split_native(PARENT / f'{PARENT_STEM}.hcs2')
    room = {name.removeprefix(PREFIX): registered_faces(raw)[0] for name, _, raw in parts
            if name.startswith(PREFIX)}
    (old_raw,) = [raw for name, _, raw in parts if name == TOILET]
    old_faces, flags, closed = registered_faces(old_raw)
    rendered = np.asarray([face for face, _ in shape_triangles(document, binary, node, pose)])
    lengths = np.linalg.norm(np.cross(rendered[:, 1] - rendered[:, 0],
                                      rendered[:, 2] - rendered[:, 0]), axis=1)
    rendered = rendered[lengths > 3e-12]
    if (len(parts) != 484 or len(rendered) != 750 or set(flags) != {6}
            or not np.allclose(old_faces + TRANSLATION, rendered, rtol=0, atol=4e-6)):
        raise ValueError('The moved toilet collision does not match the original rendered faces')
    _, _, new_raw = component(TOILET, rendered, flags, closed)
    new_faces, _, _ = registered_faces(new_raw)
    before = clearances(old_faces, room)
    after = clearances(new_faces, room)
    if (not .029 < before['lid_to_wall_m'] < .031
            or not 0 < after['lid_to_wall_m'] < .001
            or not .03 < after['waste_into_wall_m'] < .04
            or not 0 < after['pedestal_below_tile_m'] < .005
            or before['bowl_to_partition_m'] >= .60 or after['bowl_to_partition_m'] <= .61
            or abs(after['basin_gap_m'] - after['shower_gap_m']) > .001):
        raise ValueError('The moved toilet no longer fits the wall, floor and aisle')

    save_glb(document, binary, model)
    if model.stat().st_size > 16_000_000 or read(model)[1] != binary:
        raise ValueError('The toilet fit changed the signed GLB mesh data or exceeds its limit')
    original_collision = source[f'{PARENT_STEM}.hcs2']
    physical.write_bytes(original_collision[:12] + b''.join(
        new_raw if name == TOILET else raw for name, _, raw in parts))
    header, newline, body = source['runtime-input.tsv'].partition(b'\n')
    assert newline and header.startswith(b'SOURCE\t')
    ending = b'\r\n' if header.endswith(b'\r') else b'\n'
    signed = {path.name: digest(path.read_bytes()) for path in (model, physical)}
    authority = ('SOURCE\t' + '\t'.join(signed.values())).encode()
    for name, data in {'runtime-input.tsv': authority + ending + body,
                       'door-schedule.tsv': source['door-schedule.tsv']}.items():
        (output / name).write_bytes(data)
        signed[name] = digest(data)
    (output / 'source-hashes.tsv').write_text(''.join(f'{name}\t{sha}\n' for name, sha in signed.items()),
                                              encoding='utf8', newline='\n')
    report = dict(predecessor_archive_sha256=PARENT_ARCHIVE, predecessor_files=PARENT_MANIFEST,
                  original_asset=ASSET, original_asset_sha256=ASSET_SHA, moved_node=TOILET, faces=len(rendered),
                  unchanged_collision_components=len(parts) - 1, translation_m=TRANSLATION.tolist(),
                  pivot_before_m=before_pose[:3, 3].tolist(), pivot_after_m=pose[:3, 3].tolist(),
                  before=before, after=after, signed=signed)
    (output / 'construction.json').write_text(json.dumps(report, indent=2) + '\n', encoding='utf8', newline='\n')
    print(json.dumps(signed, indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--archive', type=Path, help='verify and bind the original signed Manager Story JAR')
    options = parser.parse_args()
    build(options.output, options.archive)
