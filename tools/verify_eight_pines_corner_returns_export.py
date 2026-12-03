"""Reimport the signed Eight Pines corner banks and measure closure and grounding."""

import argparse
from collections import Counter
from hashlib import sha256
import json
from pathlib import Path
import struct
import sys

import bpy
from mathutils import Vector
from mathutils.kdtree import KDTree

sys.path.insert(0, str(Path(__file__).resolve().parent))
from append_static_glb import read
from build_eight_pines import collision_records
from native_collision_packet import split_native
from verify_college_services import bvh, match_geometry


ROOT = Path(__file__).resolve().parents[1]
PARENT = ROOT / 'development/levels/rebuild/eight-pines-north-ridge-pass'
PARENT_STEM = 'motor-lodge-north-ridge'
STEM = 'motor-lodge-corner-returns'
TERRAIN = 'Saved editor geographic earthworks WLD-16'
TERRAIN_COMPONENT = 'terrain-site:surface'
RETURNS = ('Eight Pines northwest terrain return', 'Eight Pines northeast terrain return')
MATERIAL = 'Beckenburg site finish / Eight Pines / root-bound corner scree'


def verify_signatures(packet, construction, *, stem=STEM, parent_packet=PARENT, added_layout_rows=()):
    names = (f'{stem}.glb', f'{stem}.hcs2', 'runtime-input.tsv', 'door-schedule.tsv')
    expected = dict(line.split('\t') for line in (packet / 'source-hashes.tsv').read_text(encoding='utf-8').splitlines())
    actual = {name: sha256((packet / name).read_bytes()).hexdigest() for name in names}
    assert actual == expected == construction['signed'], f'{stem} packet signature mismatch'
    parent_receipt = json.loads((parent_packet / 'archive-receipt.json').read_text(encoding='utf-8'))
    assert construction['parent_archive_sha256'] == parent_receipt['windows_archive_sha256']
    for name, expected_hash in parent_receipt['signed_members'].items():
        assert sha256((parent_packet / name).read_bytes()).hexdigest() == expected_hash, (name, 'Parent packet changed')
    layout = (packet / 'runtime-input.tsv').read_bytes()
    source, _, payload = layout.partition(b'\n')
    assert source.rstrip(b'\r').decode('utf-8').split('\t') == ['SOURCE', actual[names[0]], actual[names[1]]]
    if added_layout_rows:
        rows = payload.splitlines(keepends=True)
        for addition in added_layout_rows:
            matches = [row for row in rows if row.rstrip(b'\r\n') == addition]
            assert len(matches) == 1, (addition, 'Expected exactly one declared layout addition')
            rows.remove(matches[0])
        payload = b''.join(rows)
    assert payload == (parent_packet / 'runtime-input.tsv').read_bytes().partition(b'\n')[2], 'Room or route payload changed'
    assert (packet / 'door-schedule.tsv').read_bytes() == (parent_packet / 'door-schedule.tsv').read_bytes(), 'Door record changed'
    return actual


def verify_render_inheritance(model, *, parent_packet=PARENT, parent_stem=PARENT_STEM, added_nodes=RETURNS):
    parent, parent_bytes = read(parent_packet / f'{parent_stem}.glb')
    candidate, candidate_bytes = read(model)
    assert candidate_bytes.startswith(parent_bytes), 'Inherited model binary changed'
    for group in ('nodes', 'meshes', 'accessors', 'bufferViews', 'materials', 'textures', 'images', 'samplers'):
        assert candidate[group][:len(parent[group])] == parent[group], (group, 'Inherited model records changed')
    scene = parent.get('scene', 0)
    assert candidate.get('scene', 0) == scene
    parent_nodes = parent['scenes'][scene]['nodes']
    candidate_nodes = candidate['scenes'][scene]['nodes']
    assert candidate_nodes[:len(parent_nodes)] == parent_nodes
    assert tuple(candidate['nodes'][index]['name'] for index in candidate_nodes[len(parent_nodes):]) == added_nodes

    material, = [row for row in parent['materials'] if row.get('name', '').endswith('north ridge turf and pale scree')]
    texture = parent['textures'][material['pbrMetallicRoughness']['baseColorTexture']['index']]
    view = parent['bufferViews'][parent['images'][texture['source']]['bufferView']]
    start = view.get('byteOffset', 0)
    return len(parent['nodes']), sha256(parent_bytes[start:start + view['byteLength']]).hexdigest()


def native_faces(name, native):
    total, raw = native[name]
    offset = 2 + len(name.encode('utf-8'))
    closed, faces = struct.unpack_from('>BI', raw, offset)
    assert total == faces
    signed = [values[:9] for values in struct.iter_unpack('>9fB', raw[offset + 5:])]
    assert len(signed) == total
    return signed, closed


def match_component(obj, name, native):
    signed, closed = native_faces(name, native)
    imported = [face for face, _ in collision_records(obj)]
    assert len(signed) == len(imported) and match_geometry(signed, imported), (name, len(signed), len(imported))
    return signed, closed


def check_closed_edges(faces):
    edges = Counter()
    origin = Vector(faces[0][:3])
    volume = 0.0
    for face in faces:
        a, b, c = (face[index:index + 3] for index in (0, 3, 6))
        edges.update(((a, b), (b, c), (c, a)))
        da, db, dc = (Vector(point) - origin for point in (a, b, c))
        volume += da.dot(db.cross(dc)) / 6
    assert all(count == edges.get((b, a)) == 1 for (a, b), count in edges.items()), 'Return hull has open or duplicate edges'
    assert abs(volume) > .01, 'Return hull encloses no physical volume'
    return len(edges) // 2, abs(volume)


def verify_anchors(obj, soil, anchors):
    assert anchors, f'{obj.name} has no surveyed toe and back anchors'
    points = [obj.matrix_world @ vertex.co for vertex in obj.data.vertices]
    tree = KDTree(len(points))
    for index, point in enumerate(points):
        tree.insert(point, index)
    tree.balance()

    contacts = []
    for x, y, z in anchors:
        anchor = Vector((x, -z, y))
        point, _, error = tree.find(anchor)
        assert error < .0001, (obj.name, (x, y, z), 'Surveyed anchor absent in reimport')
        ground, _, _, _ = soil.ray_cast(Vector((point.x, point.y, 100.0)), Vector((0.0, 0.0, -1.0)))
        assert ground is not None, (obj.name, (x, y, z), 'No signed parent terrain below anchor')
        clearance = point.z - ground.z
        assert clearance <= .02, (obj.name, (x, y, z), clearance, 'Bank anchor sits above terrain')
        contacts.append(clearance)
    return dict(anchors=len(contacts), max_ground_clearance_m=round(max(contacts), 6),
                deepest_existing_ground_overlap_m=round(min(contacts), 6))


def clip_plane(vertices, axis, plane, retain_positive):
    if not vertices:
        return []
    kept = []
    start = vertices[-1]
    direction = 1 if retain_positive else -1
    for end in vertices:
        a = (start[axis] - plane) * direction
        b = (end[axis] - plane) * direction
        if (a >= 0) != (b >= 0):
            scale = a / (a - b)
            kept.append(tuple(u + (v - u) * scale for u, v in zip(start, end)))
        if b >= 0:
            kept.append(end)
        start = end
    return kept


def native_triangles(name, native):
    return [tuple(face[index:index + 3] for index in (0, 3, 6)) for face in native_faces(name, native)[0]]


def verify_west_wall_joint(native):
    wall = [vertex for triangle in native_triangles('WLD-16 clean room1 N end', native) for vertex in triangle]
    pier = [vertex for triangle in native_triangles('WLD-16 clean room1 E pier0', native) for vertex in triangle]
    west, east = min(vertex[0] for vertex in wall), max(vertex[0] for vertex in wall)
    north, south = min(vertex[2] for vertex in wall), max(vertex[2] for vertex in wall)
    clear_east = min(vertex[0] for vertex in pier)
    wall_bottom, wall_top = min(vertex[1] for vertex in wall), max(vertex[1] for vertex in wall)
    behind_wall, wall_contacts = [], []
    for triangle in native_triangles(RETURNS[0], native):
        rear = clip_plane(triangle, 2, north, True)
        behind_wall.extend(rear)
        inside = clip_plane(clip_plane(rear, 2, south + .001, True), 0, clear_east - .001, False)
        assert not clip_plane(inside, 1, wall_bottom + .001, True), 'Return surface enters the guest room'
        joint = clip_plane(rear, 2, south, False)
        joint = clip_plane(clip_plane(joint, 0, west, True), 0, east, False)
        wall_contacts.extend(clip_plane(clip_plane(joint, 1, wall_bottom, True), 1, wall_top, False))
    assert wall_contacts, 'Corner bank does not touch the signed guest-wing wall'
    clearance = east - max(vertex[0] for vertex in behind_wall)
    assert clearance >= -.001, 'Corner bank projects beyond the guest-wing east plane'
    return dict(clearance_inside_east_plane_m=round(clearance, 6),
                wall_contact_height_range_m=[round(f(vertex[1] for vertex in wall_contacts), 6) for f in (min, max)])


def verify_return(obj, record, native, soil, atlas_hash, texture_size, *, material_name=MATERIAL):
    faces, closed = match_component(obj, obj.name, native)
    assert closed == 1 and len(faces) == record['triangles'], (obj.name, closed, len(faces))
    _, raw = native[obj.name]
    first_flag = 2 + len(obj.name.encode('utf-8')) + 5 + 36
    assert all(flag == 6 for flag in raw[first_flag::37]), 'Return unexpectedly becomes a walking surface'
    edges, volume = check_closed_edges(faces)
    assert abs(volume - record['volume_m3']) < .0002, (obj.name, volume, record['volume_m3'])
    assert [item.name for item in obj.data.materials] == [material_name], obj.name
    material = obj.data.materials[0]
    (base_color,) = material.node_tree.nodes.get('Principled BSDF').inputs['Base Color'].links
    image = base_color.from_node.image
    assert image.packed_file is not None and list(image.size) == texture_size, obj.name
    assert sha256(bytes(image.packed_file.data)).hexdigest() == atlas_hash, 'Corner atlas differs from signed North Ridge atlas'
    return dict(name=obj.name, signed_triangles=len(faces), paired_edges=edges, enclosed_volume_m3=round(volume, 6),
                **verify_anchors(obj, soil, record['anchors']))


def inspect(packet, output):
    construction = json.loads((packet / 'construction.json').read_text(encoding='utf-8'))
    signed = verify_signatures(packet, construction)
    parent_components = split_native(PARENT / f'{PARENT_STEM}.hcs2')
    assert construction['preserved_native_components'] == len(parent_components)
    candidate_components = split_native(packet / f'{STEM}.hcs2')
    assert [part for part in candidate_components if part[0] not in RETURNS] == parent_components, 'Inherited native record changed'
    assert tuple(name for name, _, _ in candidate_components if name in RETURNS) == RETURNS
    native = {name: (count, raw) for name, count, raw in candidate_components}
    assert len(native) == len(candidate_components), 'Duplicate component label'

    output.mkdir(parents=True, exist_ok=True)
    bpy.ops.wm.read_factory_settings(use_empty=True)
    model = packet / f'{STEM}.glb'
    original_nodes, atlas_hash = verify_render_inheritance(model)
    bpy.ops.import_scene.gltf(filepath=str(model.resolve()))
    scene = bpy.context.scene
    terrain = scene.objects[TERRAIN]
    terrain_faces, _ = match_component(terrain, TERRAIN_COMPONENT, native)
    soil = bvh([terrain])
    sheets = {record['name']: record for record in construction['corners']}
    assert len(sheets) == len(construction['corners']) and set(sheets) == set(RETURNS)
    texture_size = construction['texture_size']
    result = [verify_return(scene.objects[name], sheets[name], native, soil, atlas_hash, texture_size) for name in RETURNS]
    west_wall_joint = verify_west_wall_joint(native)

    bpy.ops.file.pack_all()
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str((output / f'{STEM}-editable.blend').resolve()), compress=True)
    receipt = dict(parent_native_components_exact=len(parent_components), inherited_terrain_triangles=len(terrain_faces),
                   inherited_render_nodes_exact=original_nodes, corner_returns=result, west_wall_joint=west_wall_joint,
                   shared_packed_albedo_size=texture_size,
                   shared_packed_albedo_sha256=atlas_hash, signed=signed)
    (output / 'reimport.json').write_text(json.dumps(receipt, indent=2) + '\n', encoding='utf-8', newline='\n')
    print(f'PASS {len(parent_components)} exact parent components, {len(terrain_faces)} inherited terrain triangles, '
          f'{sum(item["signed_triangles"] for item in result)} paired corner-hull faces and '
          f'{sum(item["anchors"] for item in result)} terrain anchors')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('packet', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args(sys.argv[sys.argv.index('--') + 1:])
    inspect(args.packet, args.output)
