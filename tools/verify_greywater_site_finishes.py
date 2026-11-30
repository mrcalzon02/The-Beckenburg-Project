"""Check Greywater's signed texture packet against the exact furnished source."""

import argparse
from collections import Counter
from hashlib import sha256
import json
from pathlib import Path
import struct

import numpy as np

from bind_site_finishes import accessor, active_nodes, read


ROOT = Path(__file__).resolve().parents[1]
REBUILD = ROOT / 'development/levels/rebuild'
SOURCE = REBUILD / 'greywater-processing-furnishing-pass'
PREFIX = 'Beckenburg site finish / Greywater / '
MODEL = 'greywater-review.glb'


def triangles(document, binary, node):
    fingerprint, bound = Counter(), Counter()
    for primitive in document['meshes'][node['mesh']]['primitives']:
        indices = accessor(document, binary, primitive['indices']).reshape(-1, 3)
        attrs = primitive['attributes']
        name = document['materials'][primitive['material']]['name']
        if name.startswith(PREFIX):
            bound[name] += len(indices)
            assert {'TEXCOORD_0', 'TANGENT', 'NORMAL'} <= attrs.keys(), name
            used = np.unique(indices)
            tangents = accessor(document, binary, attrs['TANGENT'])[used]
            normals = accessor(document, binary, attrs['NORMAL'])[used]
            assert np.isfinite(tangents).all() and np.all(np.abs(tangents[:, -1]) == 1), name
            assert np.max(np.abs(np.linalg.norm(tangents[:, :3], axis=1) - 1)) < 3e-7, name
            assert np.max(np.abs(np.sum(tangents[:, :3] * normals, axis=1))) < 3e-6, name
        for corners in indices:
            fingerprint[(attrs['POSITION'], attrs.get('NORMAL'), tuple(map(int, corners)))] += 1
    return fingerprint, bound


def image_bytes(document, binary, texture_reference, repeat):
    texture = document['textures'][texture_reference['index']]
    wrap = 10497 if repeat else 33071
    sampler = document['samplers'][texture['sampler']]
    assert sampler['wrapS'] == sampler['wrapT'] == wrap
    image = document['images'][texture['source']]
    assert image['mimeType'] == 'image/png'
    view = document['bufferViews'][image['bufferView']]
    offset = view.get('byteOffset', 0)
    return bytes(binary[offset:offset + view['byteLength']])


def verify_images(document, binary, proof):
    materials = [m for m in document['materials'] if m['name'].startswith(PREFIX)]
    assert len(materials) == len(proof['finishes']) == 9
    for material in materials:
        role = proof['finishes'][material['name'].removeprefix(PREFIX)]
        sources = {'albedo': material['pbrMetallicRoughness']['baseColorTexture'], 'normal': material['normalTexture']}
        for channel, reference in sources.items():
            assert reference.get('texCoord', 0) == 0
            png = image_bytes(document, binary, reference, role['repeat'])
            assert sha256(png).hexdigest() == role[channel]['sha256']
            assert png[:8] == b'\x89PNG\r\n\x1a\n'
            assert struct.unpack_from('>II', png, 16) == (role['width'], role['height'])
            position, chunks = 8, []
            while position < len(png):
                size, kind = struct.unpack_from('>I4s', png, position)
                chunks.append(kind)
                position += size + 12
            assert chunks[-1] == b'IEND' and (b'sRGB' in chunks) == (channel == 'albedo')


def verify(packet):
    hashes = dict(row.split('\t') for row in (packet / 'source-hashes.tsv').read_text(encoding='utf-8').splitlines())
    for name, value in hashes.items():
        assert sha256((packet / name).read_bytes()).hexdigest() == value, name
    for name in ('greywater-review.hcs2', 'door-schedule.tsv', 'routes.tsv'):
        assert (packet / name).read_bytes() == (SOURCE / name).read_bytes(), name
    parent_schedule = (SOURCE / 'runtime-input.tsv').read_bytes().splitlines(keepends=True)
    schedule = (packet / 'runtime-input.tsv').read_bytes().splitlines(keepends=True)
    assert schedule[0].decode().strip().split('\t') == ['SOURCE', hashes[MODEL], hashes['greywater-review.hcs2']]
    assert schedule[1:] == parent_schedule[1:]

    stock, old_binary = read(SOURCE / MODEL)
    candidate, candidate_binary = read(packet / MODEL)
    assert candidate_binary[:len(old_binary)] == old_binary
    old_nodes = list(active_nodes(stock))
    new_nodes = list(active_nodes(candidate))
    assert len(old_nodes) == len(new_nodes)
    rebound, retained_faces, inherited = Counter(), 0, 0
    for (i, before, pose), (j, after, resolved) in zip(old_nodes, new_nodes):
        assert i == j and np.array_equal(pose, resolved)
        assert {k: v for k, v in before.items() if k != 'mesh'} == {k: v for k, v in after.items() if k != 'mesh'}
        if 'mesh' not in before:
            continue
        old_faces, _ = triangles(stock, old_binary, before)
        new_faces, bound = triangles(candidate, candidate_binary, after)
        assert old_faces == new_faces, before.get('name')
        rebound.update(bound)
        retained_faces += sum(old_faces.values())
        for primitive in stock['meshes'][before['mesh']]['primitives']:
            material = stock['materials'][primitive['material']]
            if material.get('pbrMetallicRoughness', {}).get('baseColorTexture') or material.get('alphaMode', 'OPAQUE') != 'OPAQUE':
                assert primitive in candidate['meshes'][after['mesh']]['primitives'], before.get('name')
                inherited += 1
    proof = json.loads((packet / 'material-proof.json').read_text(encoding='utf-8'))
    assert dict(rebound) == proof['rebound_triangles_by_material']
    assert len(candidate['images']) - len(stock['images']) == 18
    verify_images(candidate, candidate_binary, proof)
    return {'retained_scene_triangles': retained_faces, 'retained_draw_nodes': len(old_nodes),
            'retained_authored_texture_primitives': inherited, 'retained_exact_source_binary_bytes': len(old_binary),
            'retained_world_positions_topology_normals': True, 'new_normals_tangents_unit_and_signed': True,
            'albedo_and_normal_images': 18, 'rebound_count_by_material': dict(sorted(rebound.items()))}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--packet', type=Path, default=REBUILD / 'greywater-site-finish-pass')
    parser.add_argument('--output', type=Path)
    args = parser.parse_args()
    report = json.dumps(verify(args.packet), indent=2) + '\n'
    if args.output:
        args.output.write_text(report, encoding='utf-8')
    print(report, end='')
