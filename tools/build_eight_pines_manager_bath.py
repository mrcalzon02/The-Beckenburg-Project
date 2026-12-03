"""Fit a private manager bath into the signed Eight Pines housekeeping packet."""

import argparse
from collections import Counter
from copy import deepcopy
from hashlib import file_digest
import json
from pathlib import Path
import struct
from zipfile import ZipFile

import numpy as np

from append_static_glb import read
from bind_site_finishes import accessor, active_nodes
from build_eight_pines_guest_bath import (CEILING, DOOR_HEIGHT, DOOR_WIDTH, DOOR_Y, FLOOR_Y,
                                        LEAF_SHA, ROOT, component, number, shape_triangles)
from build_eight_pines_housekeeping import registered_faces
from build_eight_pines_north_ridge import digest, save_glb
from native_collision_packet import split_native


PARENT = ROOT / 'development/levels/rebuild/eight-pines-housekeeping-pass'
PARENT_STEM = 'motor-lodge-housekeeping'
PARENT_ARCHIVE = 'bf7b1ceb76cd93bb0fe4d83c37c6b3255e9c03da4cb20e9f3e1bcd556da676e4'
PARENT_MANIFEST = {
    f'{PARENT_STEM}.glb': 'f9362dd7277dd9432afae0dc2b63b9394d11b4bcc908621d1973bf340d437d23',
    f'{PARENT_STEM}.hcs2': '8ec9284eea119a37be1f4e81de626c40daab596abaf6cac5be7c0a72618c6059',
    'runtime-input.tsv': '49bf4f3f247a2c20cfc477b37af584cb48568692175dea90b024cdcb0542a2a5',
    'door-schedule.tsv': '041c815a9f010478f2366bf2c419460d941c38a1dad48f1fec19b72cd6a3a1d0',
}
STEM = 'motor-lodge-manager-bath'
SOURCE_PREFIX = 'Eight Pines room2 bath '
TARGET_PREFIX = 'Eight Pines manager bath '
REFLECTION_Z = 70.0
GLB_LIMIT = 16_000_000
SPACE = ('SPACE', 'manager-bath', 9, 10.04, 40.246, 12.754, 41.72, 0, CEILING, 'false')
LIGHT = ('SERVICE', 'pines-manager-bath-light', 'light', 9, 11.48, 2.35, 40.424, 0, 'native-string')
DOOR = (1422, 'WLD-16-bath-manager', 'manager', 'manager-bath', 9, 9, 9.98, DOOR_Y, 41.07,
        DOOR_WIDTH, 'x', 9.92, 10.04, DOOR_HEIGHT, 1, -1, -1, LEAF_SHA)
REFLECTED_NAMES = {'north partition': 'south partition', 'side return north pier': 'side return south pier',
                   'side return south pier': 'side return north pier', 'south tile facing': 'north tile facing',
                   'arcade wall tile facing': 'east wall tile facing'}
FIXTURES = {'basin': 'level_bath_basin', 'toilet': 'toilet_mp_1', 'shower': 'level_bath_shower'}


def verify_predecessor(archive):
    files = {name: (PARENT / name).read_bytes() for name in PARENT_MANIFEST}
    manifest = (PARENT / 'source-hashes.tsv').read_bytes()
    if (dict(row.split('\t') for row in manifest.decode().splitlines()) != PARENT_MANIFEST
            or {name: digest(data) for name, data in files.items()} != PARENT_MANIFEST):
        raise ValueError('Manager bath input differs from the signed housekeeping packet')
    if archive is not None:
        with archive.open('rb') as stream:
            if file_digest(stream, 'sha256').hexdigest() != PARENT_ARCHIVE:
                raise ValueError('Manager bath input archive differs from signed housekeeping')
            with ZipFile(stream) as package:
                prefix = 'org/beckenburg/sites/wld-16/housekeeping/'
                for name, data in {**files, 'source-hashes.tsv': manifest}.items():
                    if package.read(prefix + name) != data:
                        raise ValueError(f'Housekeeping archive mismatch for {name}')
    return files


def view_references(value):
    if isinstance(value, dict):
        if 'bufferView' in value:
            yield value
        for child in value.values():
            yield from view_references(child)
    elif isinstance(value, list):
        for child in value:
            yield from view_references(child)


def view_bytes(binary, view):
    start = view.get('byteOffset', 0)
    return binary[start:start + view['byteLength']]


def compact_views(original, binary):
    if (set(original['extensionsUsed']) != {'KHR_materials_ior', 'KHR_materials_specular'}
            or original.get('extensionsRequired')):
        raise ValueError('Unreviewed buffer consumers in signed GLB extensions')
    document = deepcopy(original)
    original_views = document.pop('bufferViews')
    references = list(view_references(document))
    used = sorted({reference['bufferView'] for reference in references})
    remap = {old: new for new, old in enumerate(used)}
    compact = bytearray()
    views = document['bufferViews'] = []
    for index in used:
        old = original_views[index]
        assert old['buffer'] == 0 and not tuple(view_references(old))
        compact.extend(b'\0' * (-len(compact) % 4))
        views.append(dict(old, byteOffset=len(compact)))
        compact.extend(view_bytes(binary, old))
    for reference in references:
        reference['bufferView'] = remap[reference['bufferView']]
    assert all(view_bytes(binary, original_views[old]) == view_bytes(compact, views[new])
               for old, new in remap.items())
    round_trip = deepcopy(document)
    round_trip.pop('bufferViews')
    for reference in view_references(round_trip):
        reference['bufferView'] = used[reference['bufferView']]
    assert dict(round_trip, bufferViews=original_views) == original
    return document, compact, {'retained_live_views': len(used),
                               'discarded_unreferenced_views': len(original_views) - len(used),
                               'compacted_binary_bytes': len(binary) - len(compact)}


def fitted_accessor(document, binary, source, values):
    old = document['accessors'][source]
    target = document['bufferViews'][old['bufferView']]['target']
    binary.extend(b'\0' * (-len(binary) % 4))
    document['bufferViews'].append(dict(buffer=0, byteOffset=len(binary), byteLength=values.nbytes, target=target))
    binary.extend(values.tobytes())
    fitted = {key: value for key, value in old.items() if key not in ('byteOffset', 'min', 'max')}
    fitted['bufferView'] = len(document['bufferViews']) - 1
    for key, limit in (('min', np.min), ('max', np.max)):
        if key in old:
            fitted[key] = limit(values, axis=0).tolist()
    document['accessors'].append(fitted)
    return len(document['accessors']) - 1


def reflect_shell(document, binary, source, mesh_id, name):
    mesh = deepcopy(document['meshes'][mesh_id])
    mesh['name'] = name
    for primitive in mesh['primitives']:
        attributes = primitive['attributes']
        assert set(attributes) == {'POSITION', 'NORMAL', 'TEXCOORD_0'}
        for attribute in ('POSITION', 'NORMAL'):
            index = attributes[attribute]
            values = accessor(document, source, index).copy()
            values[:, 2] = (REFLECTION_Z if attribute == 'POSITION' else 0) - values[:, 2]
            attributes[attribute] = fitted_accessor(document, binary, index, values)
        index = primitive['indices']
        indices = accessor(document, source, index).reshape(-1, 3)[:, [0, 2, 1]].reshape(-1, 1)
        primitive['indices'] = fitted_accessor(document, binary, index, indices)
    document['meshes'].append(mesh)
    return len(document['meshes']) - 1


def fixture_motion(part):
    placement = np.eye(4)
    if part == 'shower':
        placement[2, 3] = 41.16 - 28.84
    else:
        pivot_x = {'basin': 10.53, 'toilet': 11.30, 'light fitting': 11.48}[part]
        placement[0, 0] = placement[2, 2] = -1
        placement[0, 3] = 2 * pivot_x
        placement[2, 3] = REFLECTION_Z
    return placement


def fit(document, binary, original_parts):
    source = bytes(binary)
    records, measurements = [], []
    original_by_name = {name: raw for name, _, raw in original_parts}
    roots = document['scenes'][document.get('scene', 0)]['nodes']
    for node_id, reference, pose in list(active_nodes(document)):
        name = reference.get('name', '')
        is_light = name == 'pines-room2-bath-light 01'
        if not is_light and not name.startswith(SOURCE_PREFIX):
            continue
        assert node_id in roots and not reference.get('children')
        part = 'light fitting' if is_light else name.removeprefix(SOURCE_PREFIX)
        collision_name = TARGET_PREFIX + REFLECTED_NAMES.get(part, part)
        fitted = {key: value for key, value in reference.items() if key not in ('matrix', 'translation', 'rotation', 'scale')}
        fitted['name'] = 'pines-manager-bath-light 01' if is_light else collision_name
        expected, flags, closed = registered_faces(original_by_name[SOURCE_PREFIX + part])
        source_asset = reference.get('extras', {}).get('sourceAsset')
        if is_light or part in FIXTURES:
            assert is_light or source_asset == FIXTURES[part]
            motion = fixture_motion(part)
            fitted_pose = motion @ pose
            assert np.linalg.det(fitted_pose[:3, :3]) > 0
            fitted['matrix'] = fitted_pose.T.ravel().tolist()
            expected = expected @ motion[:3, :3].T + motion[:3, 3]
        else:
            assert np.array_equal(pose, np.eye(4))
            fitted_pose = pose
            fitted['mesh'] = reflect_shell(document, binary, source, reference['mesh'], fitted['name'])
            expected[..., 2] = REFLECTION_Z - expected[..., 2]
            expected = expected[:, [0, 2, 1]]
        rendered = np.asarray([face for face, _ in shape_triangles(document, binary, fitted, fitted_pose)])
        lengths = np.linalg.norm(np.cross(rendered[:, 1] - rendered[:, 0], rendered[:, 2] - rendered[:, 0]), axis=1)
        rendered = rendered[lengths > (1e-11 if is_light else 3e-12)]
        if expected.shape != rendered.shape or not np.allclose(expected, rendered, rtol=0, atol=4e-6):
            raise ValueError(f'Signed mesh face order or winding differs from collision for {part}')
        records.append(component(collision_name, rendered, flags, closed))
        document['nodes'].append(fitted)
        roots.append(len(document['nodes']) - 1)
        measurements.append(dict(component=collision_name, node=fitted['name'], original_asset=source_asset,
                                 collision_triangles=len(rendered), collision_flags=dict(sorted(Counter(flags).items())),
                                 original_registration_error_m=float(np.max(np.abs(expected-rendered))),
                                 bounds=[rendered.min(axis=(0,1)).tolist(), rendered.max(axis=(0,1)).tolist()]))
    assert len(records) == 13 and len({name for name, _, _ in records}) == 13
    return records, measurements


def encode(row, ending):
    return '\t'.join(number(value) if isinstance(value, (int, float)) else value for value in row).encode() + ending


def build(output, archive):
    source = verify_predecessor(archive)
    output.mkdir(parents=True, exist_ok=True)
    model = output / f'{STEM}.glb'
    physical = output / f'{STEM}.hcs2'
    original, source_binary = read(PARENT / f'{PARENT_STEM}.glb')
    document, binary, compaction = compact_views(original, source_binary)
    inherited = split_native(PARENT / f'{PARENT_STEM}.hcs2')
    additions, measurements = fit(document, binary, inherited)
    save_glb(document, binary, model)
    if model.stat().st_size > GLB_LIMIT:
        raise ValueError('Manager bath GLB exceeds the native resource limit')
    count = sum(faces for _, faces, _ in inherited + additions)
    physical.write_bytes(struct.pack('>III', 0x48435332, len(inherited) + len(additions), count)
                         + b''.join(raw for _, _, raw in inherited + additions))
    parent_header, newline, body = source['runtime-input.tsv'].partition(b'\n')
    assert newline and parent_header.startswith(b'SOURCE\t')
    ending = b'\r\n' if parent_header.endswith(b'\r') else b'\n'
    original_doors = source['door-schedule.tsv']
    door_ending = b'\r\n' if b'\r\n' in original_doors else b'\n'
    assert body.endswith(ending) and original_doors.endswith(door_ending)
    signed = {path.name: digest(path.read_bytes()) for path in (model, physical)}
    (output / 'runtime-input.tsv').write_bytes(encode(('SOURCE', *signed.values()), ending) + body
                                               + encode(SPACE, ending) + encode(LIGHT, ending))
    (output / 'door-schedule.tsv').write_bytes(original_doors + encode(DOOR, door_ending))
    for name in ('runtime-input.tsv', 'door-schedule.tsv'):
        signed[name] = digest((output / name).read_bytes())
    (output / 'source-hashes.tsv').write_text(''.join(f'{name}\t{value}\n' for name, value in signed.items()),
                                              encoding='utf8', newline='\n')
    report = dict(predecessor_archive_sha256=PARENT_ARCHIVE, predecessor_files=PARENT_MANIFEST,
                  retained_collision_components=len(inherited), added_collision_components=len(additions),
                  compaction=compaction, glb_bytes=model.stat().st_size, glb_limit_bytes=GLB_LIMIT,
                  manager_bath_space=SPACE[1:], light=LIGHT[1:], door=DOOR, floor_y=FLOOR_Y,
                  components=measurements, signed=signed)
    (output / 'construction.json').write_text(json.dumps(report, indent=2) + '\n', encoding='utf8', newline='\n')
    print(json.dumps(signed, indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--archive', type=Path, help='verify and bind the original signed housekeeping JAR')
    options = parser.parse_args()
    build(options.output, options.archive)
