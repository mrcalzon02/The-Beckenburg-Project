"""Fit the manager apartment's original dry furnishings and accessible sink fixtures."""

import argparse
from copy import deepcopy
from hashlib import file_digest
import json
import math
from pathlib import Path
import struct
from tempfile import TemporaryDirectory
from zipfile import ZipFile

import numpy as np

from append_static_glb import append, read
from bind_site_finishes import accessor, active_nodes
from build_eight_pines_guest_bath import ROOT, component, transform
from build_eight_pines_manager_bath import encode
from build_eight_pines_north_ridge import digest, save_glb
from native_collision_packet import split_native


PARENT = ROOT / 'development/levels/rebuild/eight-pines-manager-bath-pass'
PARENT_STEM = 'motor-lodge-manager-bath'
PARENT_ARCHIVE = '2e04c199524f619a2f9cb180aa82294beca215a7e4a8e0a1989e9ccbbece7db5'
PARENT_MANIFEST = {
    f'{PARENT_STEM}.glb': '8aecdc4d6374e579f1c0f1a7c7d8c8e1fc04f3a925d0191131886a3b0b7def13',
    f'{PARENT_STEM}.hcs2': '5b68221b8e063bc44fb37fe47d09cf036a3b038d5f1bff9fae5e65aa0d8ea485',
    'runtime-input.tsv': '6d46d51b9a28ef17eefade65e9bcb6f86941cc1ee3cc2cb9398dd4825f599cbe',
    'door-schedule.tsv': '1dbc037e6eee77a5f1829d92a5e8a7c97eba288706daa56eb131cbe5cec2648c',
}
STEM = 'motor-lodge-manager-living'
ASSETS = ROOT / 'assets/runtime/models'
TABLES = ('meshes', 'accessors', 'materials', 'textures', 'samplers', 'images', 'bufferViews')
ALLOWED_EXTENSIONS = {'KHR_materials_ior', 'KHR_materials_specular'}
PLACEMENTS = (
    ('Eight Pines manager kitchenette 01', 'level_kitchen_counter', (12.435, 0, 43.05), -90,
     'a554b18711ba31848a55a28be3674d7e7d1a11a595e21bb70d9466dc6cdeca53'),
    ('Eight Pines manager armchair 01', 'armchair_1', (9.60, 0, 49.75), 180,
     'a9c0fcc00ddaca7089c3b547ede695a665f98c16c193674af9fe95b66c659597'),
    ('Eight Pines manager side table 01', 'bedside_table_1', (10.68, 0, 49.47), 180,
     '89f2a871791cd9388fd04035ea35ef6197978a96d840cf00eeb4ce254e55bc80'),
)
KITCHEN = 'Eight Pines manager kitchen sink'
BASIN = 'Eight Pines manager bath basin'
DEVICES = (
    ('SERVICE', KITCHEN, 'native-device', 9, '12.435', '0.92', '42.45', str(math.pi / 2), 'SINK_KITCHEN'),
    ('SERVICE', BASIN, 'native-device', 9, '10.53', '0.86', '40.491', '0', 'SINK_BATH'),
)
REVIEWED_RENDER_SHA = 'f3e00f91b692ca2235cf01f0bb9c52f2cc36b3232039d8274a85f16881a537ad'
# Reviewed collision suffix, omitting name fields to allow stable production names.
REVIEWED_LIVING_FACES_SHA = 'e588ee0ecb931f082e9dc903c52e7da08864f17f5a570830e3fbe82bad13528e'


def textures_in(value):
    if isinstance(value,dict):
        for name,branch in value.items():
            if isinstance(branch,dict):
                if name.endswith('Texture') and 'index' in branch:
                    yield branch
                yield from textures_in(branch)


def views_in(accessor):
    if 'bufferView' in accessor:
        yield accessor
    if 'sparse' in accessor:
        yield accessor['sparse']['indices']
        yield accessor['sparse']['values']


def payload(data, view):
    start = view.get('byteOffset',0)
    assert view['buffer']==0 and 0 <= start <= len(data) - view['byteLength']
    return data[start:start+view['byteLength']]


def references(document, active_node_ids):
    for index in active_node_ids:
        node = document['nodes'][index]
        if 'mesh' in node:
            yield 'meshes', node, 'mesh'
    for mesh in document['meshes']:
        assert not mesh.get('weights') and not mesh.get('extensions')
        for primitive in mesh['primitives']:
            assert primitive.get('mode',4)==4 and not primitive.get('targets') and not primitive.get('extensions')
            for name in primitive['attributes']:
                yield 'accessors', primitive['attributes'], name
            yield 'accessors', primitive, 'indices'
            yield 'materials', primitive, 'material'
    for material in document['materials']:
        assert set(material.get('extensions',{})) <= ALLOWED_EXTENSIONS
        for info in textures_in(material):
            yield 'textures', info, 'index'
    for texture in document['textures']:
        assert 'source' in texture and not texture.get('extensions')
        yield 'images', texture, 'source'
        if 'sampler' in texture:
            yield 'samplers', texture, 'sampler'
    for source in document['accessors']:
        yield from (('bufferViews', view, 'bufferView') for view in views_in(source))
    for image in document['images']:
        assert image['mimeType']=='image/png' and 'uri' not in image
        yield 'bufferViews', image, 'bufferView'


def reachable(document, active):
    live = {name:set() for name in TABLES}
    live['meshes'] = {document['nodes'][index]['mesh'] for index in active if 'mesh' in document['nodes'][index]}
    for index in live['meshes']:
        for primitive in document['meshes'][index]['primitives']:
            live['materials'].add(primitive['material'])
            live['accessors'].update((primitive['indices'],*primitive['attributes'].values()))
    for index in live['materials']:
        live['textures'].update(info['index'] for info in textures_in(document['materials'][index]))
    for index in live['textures']:
        texture = document['textures'][index]
        live['images'].add(texture['source'])
        if 'sampler' in texture:
            live['samplers'].add(texture['sampler'])
    for index in live['accessors']:
        live['bufferViews'].update(view['bufferView'] for view in views_in(document['accessors'][index]))
    live['bufferViews'].update(document['images'][index]['bufferView'] for index in live['images'])
    return {name:sorted(indices) for name,indices in live.items()}


def compact(source, target):
    original, data = read(source)
    assert len(original['scenes'])==1 and not original.get('extensions') and not original.get('extensionsRequired')
    assert set(original.get('extensionsUsed',[])) <= ALLOWED_EXTENSIONS
    assert not any(original.get(name) for name in ('skins','animations','cameras'))
    active = [index for index,_,_ in active_nodes(original)]
    assert len(set(active)) == len(active)
    live = reachable(original,active)
    remap = {name:{old:new for new,old in enumerate(indices)} for name,indices in live.items()}
    packed = deepcopy(original)
    for name in TABLES:
        packed[name] = [packed[name][old] for old in live[name]]
    retained = set(active)
    for index,node in enumerate(packed['nodes']):
        assert not node.get('extensions') and 'skin' not in node and 'camera' not in node
        if index not in retained:
            node.pop('mesh',None)
    for name,owner,field in references(packed,active):
        owner[field] = remap[name][owner[field]]
    binary = bytearray()
    for packed_view, old_index in zip(packed['bufferViews'],live['bufferViews'],strict=True):
        binary.extend(b'\0'*(-len(binary)%4))
        packed_view['byteOffset'] = len(binary)
        binary.extend(payload(data,original['bufferViews'][old_index]))
    save_glb(packed,binary,target)
    round_trip, checked = read(target)
    assert [index for index,_,_ in active_nodes(round_trip)]==active
    for name,owner,field in references(round_trip,active):
        owner[field] = live[name][owner[field]]
    for name in TABLES[:-1]:
        assert round_trip[name] == [original[name][index] for index in live[name]], name
    for index in active:
        assert round_trip['nodes'][index] == original['nodes'][index]
    assert round_trip['scenes']==original['scenes']
    for view,old_index in zip(round_trip['bufferViews'],live['bufferViews'],strict=True):
        prior = original['bufferViews'][old_index]
        assert payload(data,prior)==payload(checked,view)
        assert view | {'byteOffset':prior.get('byteOffset',0)} == prior | {'byteOffset':prior.get('byteOffset',0)}
    return {'old_counts': {name:len(original[name]) for name in TABLES},
            'retained_counts': {name:len(indices) for name,indices in live.items()},
            'dormant_view_bytes': sum(view['byteLength'] for index,view in enumerate(original['bufferViews'])
                                     if index not in remap['bufferViews']),
            'retained_active_node_ids':len(active)}


def prepare(original, label, origin, yaw, target):
    model, binary = read(original)
    scene = model['scenes'][model.get('scene',0)]
    matrix = transform(*origin,yaw)
    scene['nodes'], children = [len(model['nodes'])], scene['nodes']
    model['nodes'].append(dict(name=label,matrix=matrix.T.ravel().tolist(),children=children,
                               extras={'source_asset':original.stem}))
    save_glb(model,binary,target)


def verify_predecessor(archive):
    files = {name: (PARENT / name).read_bytes() for name in PARENT_MANIFEST}
    manifest = (PARENT / 'source-hashes.tsv').read_bytes()
    if (dict(row.split('\t') for row in manifest.decode().splitlines()) != PARENT_MANIFEST
            or {name: digest(data) for name, data in files.items()} != PARENT_MANIFEST):
        raise ValueError('Manager living input differs from the signed manager bath packet')
    if archive is not None:
        with archive.open('rb') as stream:
            if file_digest(stream, 'sha256').hexdigest() != PARENT_ARCHIVE:
                raise ValueError('Manager living input archive differs from signed manager bath')
            with ZipFile(stream) as package:
                prefix = 'org/beckenburg/sites/wld-16/manager-bath/'
                for name, data in {**files, 'source-hashes.tsv': manifest}.items():
                    if package.read(prefix + name) != data:
                        raise ValueError(f'Manager bath archive mismatch for {name}')
    for _, asset, _, _, sha in PLACEMENTS:
        path = ASSETS / f'{asset}.glb'
        if digest(path.read_bytes()) != sha:
            raise ValueError(f'Manager living stock source changed for {asset}')
    return files


def local_surfaces(path):
    model, binary = read(path)
    for _, node, pose in active_nodes(model):
        if 'mesh' not in node:
            continue
        for primitive in model['meshes'][node['mesh']]['primitives']:
            assert primitive.get('mode', 4) == 4
            points = accessor(model, binary, primitive['attributes']['POSITION'])
            points = points @ pose[:3, :3].T + pose[:3, 3]
            faces = points[accessor(model, binary, primitive['indices']).reshape(-1, 3)]
            edges = np.cross(faces[:, 1] - faces[:, 0], faces[:, 2] - faces[:, 0])
            faces = faces[np.linalg.norm(edges, axis=1) > 1e-11]
            yield model['materials'][primitive['material']]['name'], faces


def roof_faces(faces):
    return ((np.abs(faces[..., 1] - .86) < 1e-5) & (faces[..., 0] < 0)).all(axis=1)


def faucet_faces(faces):
    return ((faces[..., 0] < -.57) & (faces[..., 0] > -.63) & (faces[..., 1] > .90)).all(axis=1)


def kitchen_parts(surfaces):
    body, sink, removed = [], [], []
    for material, faces in surfaces:
        if material.endswith('Aged ivory enamel'):
            sink.extend(faces)
        elif material.endswith('Tarnished nickel'):
            faucet = faucet_faces(faces)
            sink.extend(faces[faucet])
            body.extend(faces[~faucet])
        elif 'oak grain' in material:
            roof = roof_faces(faces)
            removed.extend(faces[roof])
            body.extend(faces[~roof])
        else:
            body.extend(faces)
    assert (len(body), len(sink), len(removed)) == (1270, 422, 2)
    roof = np.asarray(removed)
    assert np.allclose(roof.reshape(-1, 3).min(0), [-1.178, .86, -.283], rtol=0, atol=1e-6)
    assert np.allclose(roof.reshape(-1, 3).max(0), [-.022, .86, .283], rtol=0, atol=1e-6)
    return body, sink


def open_sink(source, target):
    model, binary = read(source)
    _, counter, _ = next(row for row in active_nodes(model) if row[1].get('name') == PLACEMENTS[0][0])
    child, = counter['children']
    node = model['nodes'][child]
    primitive, = (row for row in model['meshes'][node['mesh']]['primitives']
                  if 'oak grain' in model['materials'][row['material']]['name'])
    index = primitive['indices']
    definition = model['accessors'][index]
    view = model['bufferViews'][definition['bufferView']]
    assert 'byteStride' not in view
    vertices = accessor(model, binary, primitive['attributes']['POSITION'])
    indices = accessor(model, binary, index).reshape(-1, 3)
    blocked = roof_faces(vertices[indices])
    assert blocked.sum() == 2
    retained = indices[~blocked].reshape(-1)
    output = bytearray(binary)
    offset = view.get('byteOffset', 0) + definition.get('byteOffset', 0)
    written = retained.tobytes()
    output[offset:offset + len(written)] = written
    definition['count'] = len(retained)
    for key, limit in (('min', np.min), ('max', np.max)):
        if key in definition:
            definition[key] = [int(limit(retained))]
    save_glb(model, output, target)


def physical_fixtures():
    parts = []
    for name, asset, position, yaw, _ in PLACEMENTS:
        surfaces = list(local_surfaces(ASSETS / f'{asset}.glb'))
        pose = transform(*position, yaw)
        if asset == 'level_kitchen_counter':
            body, sink = kitchen_parts(surfaces)
            groups = ((name, body), (KITCHEN, sink))
        else:
            groups = ((name, np.concatenate([faces for _, faces in surfaces])),)
        for component_name, faces in groups:
            placed = np.asarray(faces) @ pose[:3, :3].T + pose[:3, 3]
            parts.append(component(component_name, placed, [6] * len(placed), False))
    expected = (1270, 422, 592, 470)
    assert tuple(count for _, count, _ in parts) == expected
    payload = b''.join(raw[2 + len(name.encode('utf8')):] for name, _, raw in parts)
    if digest(payload) != REVIEWED_LIVING_FACES_SHA:
        raise ValueError('New collision face bytes or ordering differ from the verified open-bowl study')
    return parts


def render_fixtures(output):
    with TemporaryDirectory(prefix='manager-living-', dir=output.parent) as directory:
        work = Path(directory)
        current = work / 'wet-active.glb'
        compaction = compact(PARENT / f'{PARENT_STEM}.glb', current)
        for label, asset, origin, yaw, _ in PLACEMENTS:
            staged = work / f'{asset}-placed.glb'
            prepare(ASSETS / f'{asset}.glb', label, origin, yaw, staged)
            combined = work / f'{asset}-assembled.glb'
            append(current, staged, combined, reuse_embedded_images=True)
            current = combined
        compacted = work / 'dry-active.glb'
        final = compact(current, compacted)
        open_sink(compacted, output)
    if digest(output.read_bytes()) != REVIEWED_RENDER_SHA:
        raise ValueError('Render bytes differ from the verified open-bowl study')
    if output.stat().st_size > 16_000_000 or final['retained_counts']['images'] > 64:
        raise ValueError('Manager living model exceeds the native resource budget')
    return compaction, final


def build(output, archive):
    source = verify_predecessor(archive)
    inherited = split_native(PARENT / f'{PARENT_STEM}.hcs2')
    assert len(inherited) == 472 and any(name == BASIN for name, _, _ in inherited)
    added = physical_fixtures()
    output.mkdir(parents=True, exist_ok=True)
    model, physical = output / f'{STEM}.glb', output / f'{STEM}.hcs2'
    wet_compaction, final_compaction = render_fixtures(model)
    combined = inherited + added
    physical.write_bytes(struct.pack('>III', 0x48435332, len(combined), sum(count for _, count, _ in combined))
                         + b''.join(raw for _, _, raw in combined))
    signed = {path.name: digest(path.read_bytes()) for path in (model, physical)}
    header, newline, authority = source['runtime-input.tsv'].partition(b'\n')
    assert newline and header.startswith(b'SOURCE\t')
    ending = b'\r\n' if header.endswith(b'\r') else b'\n'
    assert authority.endswith(ending)
    (output / 'runtime-input.tsv').write_bytes(encode(('SOURCE', *signed.values()), ending)
                                               + authority + b''.join(encode(row, ending) for row in DEVICES))
    (output / 'door-schedule.tsv').write_bytes(source['door-schedule.tsv'])
    for name in ('runtime-input.tsv', 'door-schedule.tsv'):
        signed[name] = digest((output / name).read_bytes())
    (output / 'source-hashes.tsv').write_text(''.join(f'{name}\t{sha}\n' for name, sha in signed.items()),
                                              encoding='utf8', newline='\n')
    report = dict(predecessor_archive_sha256=PARENT_ARCHIVE, predecessor_files=PARENT_MANIFEST,
                  wet_active_compaction=wet_compaction, final_active_compaction=final_compaction,
                  glb_bytes=model.stat().st_size, retained_native_components=len(inherited),
                  living_collision_triangles={name: count for name, count, _ in added},
                  placements=PLACEMENTS, native_devices=DEVICES, hidden_sink_roof_faces_removed=2,
                  reviewed_collision_payload_sha256=REVIEWED_LIVING_FACES_SHA, signed=signed)
    (output / 'construction.json').write_text(json.dumps(report, indent=2) + '\n', encoding='utf8', newline='\n')
    print(json.dumps(signed, indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--archive', type=Path, help='verify and bind the original signed manager bath JAR')
    options = parser.parse_args()
    build(options.output, options.archive)
