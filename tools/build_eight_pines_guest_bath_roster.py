"""Extend the signed Eight Pines bathroom fits to the other six guest rooms."""

import argparse
import copy
from dataclasses import asdict, dataclass
from hashlib import file_digest
import json
from pathlib import Path
import struct
from zipfile import ZipFile

from append_static_glb import read
from bind_site_finishes import active_nodes, transform
from build_eight_pines_guest_bath import COLLISION_TRIANGLE, ROOT, component, number, shape_triangles
from build_eight_pines_north_ridge import digest, save_glb
from native_collision_packet import split_native


PARENT = ROOT / 'development/levels/rebuild/eight-pines-guest-bath-pass'
PARENT_STEM = 'motor-lodge-guest-bath'
PARENT_ARCHIVE = '0e371907dc021b870b52b4cbdd27a99f11026175192ad38d327b55c6e7314207'
PARENT_MANIFEST = {
    f'{PARENT_STEM}.glb': 'c5f1d0a74fea67a2f862c929af4d43a750d925e798f6d46c1dde9f7cc69e2771',
    f'{PARENT_STEM}.hcs2': '688df1d546c640b673008d8f2181eaee4c92cf8fcfc184ebe78456cceef004e7',
    'runtime-input.tsv': 'a08872cc5029e865acc7401184d1f576cc45b59241ed9f5535fdc9b2c3a0b49b',
    'door-schedule.tsv': 'd4a0ea57637f540238aac2c166db8d3ead2c226e262777251bd35cb14e45612b',
}
STEM = 'motor-lodge-guest-bath-roster'


@dataclass(frozen=True)
class Placement:
    room: int
    owner: int
    prototype: int
    offset_z: int
    portal: int


PLACEMENTS = (
    Placement(1, 0, 2, -5, 1416),
    Placement(3, 2, 2, 5, 1417),
    Placement(4, 3, 2, 10, 1418),
    Placement(5, 5, 6, -5, 1419),
    Placement(7, 7, 6, 5, 1420),
    Placement(8, 8, 6, 10, 1421),
)


def source_files(archive):
    files = {name: (PARENT / name).read_bytes() for name in PARENT_MANIFEST}
    if {name: digest(contents) for name, contents in files.items()} != PARENT_MANIFEST:
        raise ValueError('Guest bathroom prototype files differ from the signed C7 baseline')
    manifest = (PARENT / 'source-hashes.tsv').read_bytes()
    declared = dict(row.split('\t') for row in manifest.decode().splitlines())
    if declared != PARENT_MANIFEST:
        raise ValueError('Guest bathroom prototype manifest differs from the signed C7 baseline')
    if archive is not None:
        with archive.open('rb') as stream:
            if file_digest(stream, 'sha256').hexdigest() != PARENT_ARCHIVE:
                raise ValueError('Guest bathroom prototype archive is not the signed C7 package')
        with ZipFile(archive) as package:
            prefix = 'org/beckenburg/sites/wld-16/guest-bath/'
            for name, contents in {**files, 'source-hashes.tsv': manifest}.items():
                if package.read(prefix + name) != contents:
                    raise ValueError(f'Guest bathroom prototype archive mismatch for {name}')
    return files


def translated_node(source, name, dz):
    node = copy.deepcopy(source)
    node['name'] = name
    if 'matrix' in node:
        node['matrix'][14] += dz
    else:
        x, y, z = node.get('translation', (0, 0, 0))
        node['translation'] = [x, y, z + dz]
    return node


def collision_faces(document, binary, source, source_pose, instance, raw, label):
    label_bytes, = struct.unpack_from('>H', raw)
    closed, count = struct.unpack_from('>BI', raw, 2 + label_bytes)
    records = list(COLLISION_TRIANGLE.iter_unpack(raw[7 + label_bytes:]))
    assert len(records) == count, label
    # Map each physical face to its exact rendered source position. Re-evaluating
    # after the move also preserves GLB precision near the tile step and shower tray.
    before = [face for face, _ in shape_triangles(document, binary, source, source_pose)]
    after = [face for face, _ in shape_triangles(document, binary, instance, transform(instance))]
    render = {tuple(old.flat): new for old, new in zip(before, after, strict=True)}
    try:
        faces = [render[row[:9]] for row in records]
    except KeyError as exc:
        raise ValueError(f'Signed collision face differs from its prototype mesh for {label}') from exc
    return component(label, faces, [row[9] for row in records], closed)


def write_geometry(output, source):
    document, binary = read(PARENT / f'{PARENT_STEM}.glb')
    original_parts = split_native(PARENT / f'{PARENT_STEM}.hcs2')
    roots = document['scenes'][document.get('scene', 0)]['nodes']
    root_ids = set(roots)
    nodes = {node['name']: (node, pose) for index, node, pose in active_nodes(document)
             if index in root_ids and 'mesh' in node and not node.get('children') and 'name' in node}
    added = []
    for placement in PLACEMENTS:
        old_label = f'Eight Pines room{placement.prototype} bath '
        new_label = f'Eight Pines room{placement.room} bath '
        parts = [(name.removeprefix(old_label), raw) for name, _, raw in original_parts
                 if name.startswith(old_label)]
        if len(parts) != 13:
            raise ValueError(f'Unexpected prototype component count for Room {placement.prototype}')
        for part, raw in parts:
            old_name = old_label + part
            new_name = new_label + part
            if part == 'light fitting':
                old_name = f'pines-room{placement.prototype}-bath-light 01'
                new_name = f'pines-room{placement.room}-bath-light 01'
            node, pose = nodes[old_name]
            instance = translated_node(node, new_name, placement.offset_z)
            added.append(collision_faces(document, binary, node, pose, instance, raw, new_label + part))
            roots.append(len(document['nodes']))
            document['nodes'].append(instance)
    model = output / f'{STEM}.glb'
    save_glb(document, binary, model)
    if model.stat().st_size > 16_000_000:
        raise ValueError(f'Guest room roster exceeds the native GLB byte limit ({model.stat().st_size})')
    physical = output / f'{STEM}.hcs2'
    new_face_count = sum(count for _, count, _ in added)
    original_hcs = source[f'{PARENT_STEM}.hcs2']
    magic, old_parts, old_faces = struct.unpack_from('>III', original_hcs)
    physical.write_bytes(struct.pack('>III', magic, old_parts + len(added), old_faces + new_face_count)
                         + original_hcs[12:] + b''.join(data for _, _, data in added))
    return model, physical, {
        'original_collision_components': old_parts,
        'added_collision_components': len(added),
        'added_collision_triangles': new_face_count,
        'glb_bytes': model.stat().st_size,
        'embedded_images': len(document['images']),
        'mesh_instances': len(added),
        'shared_binary_bytes': len(binary),
    }


def write_layout(output, source, model, physical):
    layout = source['runtime-input.tsv']
    schedule = source['door-schedule.tsv']
    old_header, _, unchanged_layout = layout.partition(b'\n')
    layout_end = b'\r\n' if old_header.endswith(b'\r') else b'\n'
    door_end = b'\r\n' if b'\r\n' in schedule else b'\n'
    assert old_header.startswith(b'SOURCE\t') and layout.endswith(layout_end) and schedule.endswith(door_end)
    layout_rows = {tuple(row[:2]): row for row in
                   (line.split('\t') for line in unchanged_layout.decode().splitlines())}
    door_rows = {row[1]: row for row in (line.split('\t') for line in schedule.decode().splitlines())}
    added_layout, added_doors = [], []
    for fit in PLACEMENTS:
        space = layout_rows['SPACE', f'room{fit.prototype}-bath'].copy()
        light = layout_rows['SERVICE', f'pines-room{fit.prototype}-bath-light'].copy()
        door = door_rows[f'WLD-16-bath-room{fit.prototype}'].copy()
        space[1:3] = [f'room{fit.room}-bath', str(fit.owner)]
        space[4] = number(float(space[4]) + fit.offset_z)
        space[6] = number(float(space[6]) + fit.offset_z)
        light[1] = f'pines-room{fit.room}-bath-light'
        light[3] = str(fit.owner)
        light[6] = number(float(light[6]) + fit.offset_z)
        door[:6] = [str(fit.portal), f'WLD-16-bath-room{fit.room}', f'room{fit.room}', space[1],
                    str(fit.owner), str(fit.owner)]
        door[8] = number(float(door[8]) + fit.offset_z)
        added_layout.extend((space, light))
        added_doors.append(door)

    def encode(rows, ending):
        return b''.join('\t'.join(row).encode() + ending for row in rows)

    header = f'SOURCE\t{digest(model.read_bytes())}\t{digest(physical.read_bytes())}'.encode()
    (output / 'runtime-input.tsv').write_bytes(header + layout_end + unchanged_layout
                                               + encode(added_layout, layout_end))
    (output / 'door-schedule.tsv').write_bytes(schedule + encode(added_doors, door_end))


def build(output, archive):
    source = source_files(archive)
    output.mkdir(parents=True, exist_ok=True)
    model, physical, counts = write_geometry(output, source)
    write_layout(output, source, model, physical)
    signed = {name: digest((output / name).read_bytes()) for name in
              (model.name, physical.name, 'runtime-input.tsv', 'door-schedule.tsv')}
    (output / 'source-hashes.tsv').write_text(
        ''.join(f'{name}\t{value}\n' for name, value in signed.items()), encoding='utf8', newline='\n')
    construction = {
        'prototype_archive_sha256': PARENT_ARCHIVE,
        'prototype_files': PARENT_MANIFEST,
        'guest_baths': [asdict(fit) for fit in PLACEMENTS],
        'toilet_asset': 'toilet_mp_1',
        'toilet_yaw_degrees': 180,
        **counts,
        'signed': signed,
    }
    report = json.dumps(construction, indent=2) + '\n'
    (output / 'construction.json').write_text(report, encoding='utf8', newline='\n')
    print(report, end='')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('output', type=Path)
    parser.add_argument('--archive', type=Path, help='verify all five signed members of the C7 prototype JAR')
    args = parser.parse_args()
    build(args.output, args.archive)
