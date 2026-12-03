"""Verify exported railway fittings against the signed collision in Blender."""

import argparse
from pathlib import Path
import struct
import sys

import bpy
import numpy as np

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
from append_static_glb import read
from bind_site_finishes import accessor, active_nodes
from build_parish_vestry_fit import collision_records
from compose_room_terrain import split_native
from verify_college_services import match_geometry

FITTINGS = (
    'Gallows fitted rail-tool chest',
    'Gallows disconnected points relay spare',
    'Gallows bench points card and shims',
)


def check_packet(packet):
    path = packet / 'railway-stores.glb'
    bpy.ops.import_scene.gltf(filepath=str(path))
    document, binary = read(path)
    physics = {name: (count, wire) for name, count, wire in split_native(packet / 'railway-stores.hcs2')}
    faces = 0
    card_fronts = 0
    nodes = {node['name']: (node, pose) for _, node, pose in active_nodes(document) if node.get('name') in FITTINGS}
    for name in FITTINGS:
        obj = bpy.context.scene.objects[name]
        count, wire = physics[name]
        start = 2 + len(name.encode()) + 5
        reference = [struct.unpack_from('>9f', wire, start + 37 * face) for face in range(count)]
        triangles = [coords for coords, _ in collision_records(obj)]
        assert len(triangles) == count and match_geometry(triangles, reference), name

        node, pose = nodes[name]
        for primitive in document['meshes'][node['mesh']]['primitives']:
            attributes = primitive['attributes']
            indices = accessor(document, binary, primitive['indices']).reshape(-1, 3)
            uv = accessor(document, binary, attributes['TEXCOORD_0']).astype(float)[indices]
            edge = uv[:, 1:] - uv[:, :1]
            area = edge[:, 0, 0] * edge[:, 1, 1] - edge[:, 0, 1] * edge[:, 1, 0]
            assert np.isfinite(uv).all() and min(abs(area)) > 1e-10, name

            if name == FITTINGS[2]:
                local = accessor(document, binary, attributes['POSITION']).astype(float)
                world = local @ pose[:3, :3].T + pose[:3, 3]
                for xyz, uv_face in zip(world[indices], uv, strict=True):
                    if max(xyz[:, 0]) > 57.796 or np.max(abs(xyz[:, 1] - .931)) > .0002:
                        continue
                    basis = np.column_stack((xyz[:, 0], xyz[:, 2], np.ones(3)))
                    if abs(np.linalg.det(basis)) < 1e-10:
                        continue
                    slope = np.linalg.solve(basis, uv_face)
                    assert slope[0, 0] < 0 and slope[1, 1] > 0, (xyz, uv_face)
                    card_fronts += 1

        shader, = [node for node in obj.data.materials[0].node_tree.nodes if node.type == 'BSDF_PRINCIPLED']
        normal, = shader.inputs['Normal'].links
        assert normal.from_node.type == 'NORMAL_MAP', name
        image, = normal.from_node.inputs['Color'].links
        assert image.from_node.image.colorspace_settings.name == 'Non-Color', name
        faces += count
        print(name, count)

    assert faces == 1456 and card_fronts >= 2, (faces, card_fronts)
    print(f'PASS {faces} reimported UV triangles agree with signed HCS2 and embedded non-color normals')
    print('PASS left-to-right card alignment from the southern aisle')


if __name__ == '__main__':
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument('--packet', type=Path, default=ROOT / 'development/levels/rebuild/gallows-track-stores-pass')
    check_packet(args.parse_args(sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else []).packet)
