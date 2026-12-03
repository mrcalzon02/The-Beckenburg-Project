"""Reimport the signed Eight Pines road, grille, sign, and terrain contacts."""

import argparse
from collections import Counter
from hashlib import sha256
import json
from pathlib import Path
import struct
import sys

import bpy
from mathutils import Vector

sys.path.insert(0, str(Path(__file__).resolve().parent))
from append_static_glb import image_identity, read
from bind_site_finishes import accessor
from build_eight_pines_town_gate import PREFIX
from build_eight_pines_town_road import MATERIAL, PARENT, PARENT_STEM, ROOT, SIGN, STEM
from native_collision_packet import split_native
from verify_college_services import bvh
from verify_eight_pines_corner_returns_export import (
    TERRAIN, TERRAIN_COMPONENT, match_component, native_faces, verify_signatures,
)


def face_key(face):
    return tuple(sorted(face[index:index + 3] for index in (0, 3, 6)))


def exact_faces(triangles):
    return Counter(map(face_key, triangles))


def world_point(obj, index):
    point = obj.matrix_world @ obj.data.vertices[index].co
    return point.x, point.z, -point.y


def imported_faces(obj, material_slot=None):
    obj.data.calc_loop_triangles()
    for tri in obj.data.loop_triangles:
        if material_slot is None or obj.data.polygons[tri.polygon_index].material_index == material_slot:
            yield tuple(value for index in tri.vertices for value in world_point(obj, index))


def verify_render_records(model, gate_names):
    parent, parent_bin = read(PARENT / f'{PARENT_STEM}.glb')
    candidate, candidate_bin = read(model)
    assert candidate_bin.startswith(parent_bin), 'Parent binary changed'
    for group in ('meshes', 'accessors', 'bufferViews', 'materials', 'samplers'):
        assert candidate[group][:len(parent[group])] == parent[group], group
    assert len(candidate['textures']) >= len(parent['textures'])
    for old, new in zip(parent['textures'], candidate['textures']):
        assert {k: v for k, v in old.items() if k != 'source'} == {k: v for k, v in new.items() if k != 'source'}
        assert image_identity(parent, parent_bin, old['source']) == image_identity(candidate, candidate_bin, new['source'])
    for original, current in zip(parent['nodes'], candidate['nodes']):
        if original.get('name') == TERRAIN:
            assert {k: v for k, v in original.items() if k != 'mesh'} == {k: v for k, v in current.items() if k != 'mesh'}
        else:
            assert current == original, original.get('name')
    assert [node['name'] for node in candidate['nodes'][len(parent['nodes']):]] == [SIGN, *gate_names]
    scene = parent.get('scene', 0)
    assert candidate.get('scene', 0) == scene
    roots = parent['scenes'][scene]['nodes']
    assert candidate['scenes'][scene]['nodes'] == [*roots, *range(len(parent['nodes']), len(candidate['nodes']))]
    return candidate, candidate_bin, len(parent['nodes'])


def verify_terrain(terrain, native, receipt):
    signed, _ = match_component(terrain, TERRAIN_COMPONENT, native)
    counts = receipt['triangle_counts']
    assert len(signed) == counts['terrain_faces_after']
    slot, = [i for i, material in enumerate(terrain.data.materials) if material.name == MATERIAL]
    material = terrain.data.materials[slot]
    link, = material.node_tree.nodes.get('Principled BSDF').inputs['Base Color'].links
    atlas = link.from_node.image
    assert atlas.packed_file is not None and list(atlas.size) == receipt['texture_size']
    road_faces = list(imported_faces(terrain, slot))
    new_count = counts['new_road_faces']
    assert len(road_faces) == new_count
    assert exact_faces(road_faces) == exact_faces(signed[-new_count:]), 'New road render/native coordinate mismatch'
    return {'signed_terrain_triangles': len(signed), 'exact_new_road_triangles': len(road_faces),
            'atlas_dimensions': list(atlas.size), 'atlas_sha256': sha256(bytes(atlas.packed_file.data)).hexdigest()}


def verify_gate_meshes(scene, gate_names, native, construction):
    assert len(gate_names) == construction['components']
    count = 0
    for name in gate_names:
        signed, closed = native_faces(name, native)
        assert closed == 1 and exact_faces(signed) == exact_faces(imported_faces(scene.objects[name])), name
        count += len(signed)
        _, raw = native[name]
        flag_start = 2 + len(name.encode('utf-8')) + 5 + 36
        assert set(raw[flag_start::37]) == {6}, name
        edges = Counter()
        origin = Vector(signed[0][:3])
        volume = 0.0
        for face in signed:
            a, b, c = (face[index:index + 3] for index in (0, 3, 6))
            edges.update(((a, b), (b, c), (c, a)))
            aa, bb, cc = (Vector(point) - origin for point in (a, b, c))
            volume += aa.dot(bb.cross(cc)) / 6
        assert volume > 0 and all(total == edges.get((b, a)) == 1 for (a, b), total in edges.items()), name
    assert count == construction['triangles']
    return {'closed_solids': len(gate_names), 'exact_gate_triangles': count}


def ground_at(soil, x, z):
    hit, _, _, _ = soil.ray_cast(Vector((x, -z, 100.0)), Vector((0, 0, -1)))
    assert hit is not None, (x, z, 'No reimported terrain beneath sample')
    return hit.z


def ground_contact(scene, terrain, soil, gate_names, gate):
    z, grade = gate['gate_z'], gate['road_grade']
    piers = {}
    for side, direction in (('west', -1), ('east', 1)):
        footing = scene.objects[PREFIX + side + ' buried footing']
        points = [world_point(footing, index) for index in range(len(footing.data.vertices))]
        bottom = min(point[1] for point in points)
        assert abs(bottom - gate['pier_min_y']) < 1e-5
        seats = {(x, depth) for x, y, depth in points if y < bottom + 1e-5}
        embeds = [ground_at(soil, x, depth) - bottom for x, depth in sorted(seats)]
        assert min(embeds) >= .40, (side, embeds, 'Gate foundation floats or loses its minimum burial')
        center = (min(p[0] for p in points) + max(p[0] for p in points)) / 2
        outer_x = center + direction * .38
        depths = (z - .2, z, z + .2)
        side_grades = [ground_at(soil, outer_x, depth) for depth in depths]
        assert side_grades[0] >= grade - .025 and min(side_grades[1:]) >= grade + .14, (
            side, side_grades, 'Gate pier loses its bank tie-in across the closing plane')
        pier_meshes = [obj for obj in scene.objects if obj.name.startswith(PREFIX + side + ' ')
                       and any(part in obj.name for part in ('footing', 'joints', 'course', 'coping'))]
        pier = bvh(pier_meshes)
        exposure = [ground_at(pier, outer_x, depth) - soil_y for depth, soil_y in zip(depths, side_grades)]
        assert min(exposure) >= .25, (side, exposure, 'Side berm overtops the fitted pier')
        piers[side] = {'minimum_foundation_burial_m': round(min(embeds), 6),
                       'outer_pier_probe_x': round(outer_x, 6),
                       'outer_pier_ground_y': [round(value, 6) for value in side_grades],
                       'minimum_exposed_pier_height_m': round(min(exposure), 6)}

    lane = [ground_at(soil, x, depth) for x in (22.62, 23, 24.5, 26, 27.5, 29, 29.38)
            for depth in (z - .45, z - .2, z, z + .2, z + .52)]
    assert max(abs(y - grade) for y in lane) <= .02, ('Earthwork obstructs the clear gate opening', min(lane), max(lane))
    west_shelf = [ground_at(soil, x, depth) for x in (22.15, 22.40, 22.65)
                  for depth in (z - .6, z - .35, z - .1)]
    assert max(abs(y - grade) for y in west_shelf) <= .02, ('West approach shelf loses landing grade', west_shelf)
    corridor = ((26, 75), (26.4, 78), (26, 83.9593), (25.4, 87.2), (24.1, 91.5), (22.2, 95.2), (20.8, 101.1))
    onward = [(x, ground_at(soil, x, depth), depth) for x, depth in corridor]
    assert all(-.54 <= y <= .8 for _, y, _ in onward), ('Portal road is interrupted by a ridge or missing ground', onward)

    geometry = bvh([terrain, *(scene.objects[name] for name in gate_names)])
    slots = bars = 0
    for leaf in gate['leaves'].values():
        spacing = leaf['bar_spacing']
        for index in range(1, leaf['bar_count'] - 1):
            x = leaf['first_bar_x'] + index * spacing
            hit, _, _, _ = geometry.ray_cast(Vector((x, -(z - .35), grade + .72)), Vector((0, -1, 0)), .7)
            assert hit is not None, (x, 'Visible bar does not intercept ray')
            bars += 1
            hit, _, _, _ = geometry.ray_cast(Vector((x + spacing / 2, -(z - .35), grade + .72)), Vector((0, -1, 0)), .7)
            assert hit is None, (x, 'Bar slot occluded by earthwork or added collision sheet')
            slots += 1
    return {'pier_contacts': piers, 'graded_opening_samples': len(lane),
            'opening_grade_range_m': [round(y, 6) for y in (min(lane), max(lane))],
            'west_landing_shelf_grade_range_m': [round(y, 6) for y in (min(west_shelf), max(west_shelf))],
            'measured_bar_hits': bars, 'measured_optical_slots': slots,
            'continuation_ground': [[round(coord, 6) for coord in point] for point in onward]}


def verify_sign(scene, soil, candidate, binary, sign):
    assert sign['node'] == SIGN
    asset = sign['asset']
    library = ROOT / 'development/levels/primitive-props-v1'
    sign_source = library / 'models' / f'{asset}.glb'
    assert asset == 'level_blockout_motel_sign' and sha256(sign_source.read_bytes()).hexdigest() == sign['sha256']
    catalog = json.loads((library / 'catalog.json').read_text(encoding='utf8'))
    indexed, = [row for row in catalog['models'] if row['id'] == asset]
    assert 'WLD-16' in indexed['maps'] and indexed['authoring_hints']['mount'] == 'floor'
    source, original = read(sign_source)
    source_node, = source['scenes'][source.get('scene', 0)]['nodes']
    base = source['meshes'][source['nodes'][source_node]['mesh']]['primitives']
    node, = [row for row in candidate['nodes'] if row.get('name') == SIGN]
    assert node['translation'] == sign['translation'] and node['extras']['source_asset'] == asset
    assert not {'matrix', 'rotation', 'scale'}.intersection(node), node
    fitted = candidate['meshes'][node['mesh']]['primitives']
    assert len(base) == len(fitted)
    for old, new in zip(base, fitted):
        assert old['attributes'].keys() == new['attributes'].keys()
        source_accessors = [old['indices'], *old['attributes'].values()]
        new_accessors = [new['indices'], *(new['attributes'][key] for key in old['attributes'])]
        assert all((accessor(source, original, a) == accessor(candidate, binary, b)).all()
                   for a, b in zip(source_accessors, new_accessors)), 'Indexed sign geometry changed'
    x, y, z = sign['translation']
    ground = ground_at(soil, x, z)
    assert x == 20.55 and z == 82.30
    obj = scene.objects[SIGN]
    pivot = obj.matrix_world.translation
    assert (pivot - Vector((x, -z, y))).length < 1e-5, 'Blender applied the wrong sign pivot'
    points = [world_point(obj, i) for i in range(len(obj.data.vertices))]
    bottom = min(point[1] for point in points)
    assert abs(bottom - y) < 1e-5, 'Sign source does not have a floor pivot'
    contacts = {}
    soil_heights = []
    for side, direction in (('west', -1), ('east', 1)):
        underside = {(px, pz) for px, py, pz in points if py <= bottom + 1e-5 and direction * (px - x) > 0}
        heights = [ground_at(soil, px, pz) for px, pz in underside]
        soil_heights.extend(heights)
        embeds = [height - bottom for height in heights]
        assert len(embeds) >= 4 and min(embeds) >= .075, (side, embeds, 'Sign post lacks its surveyed soil embed')
        contacts[side] = round(min(embeds), 6)
    soil_range = [min(soil_heights), max(soil_heights)]
    assert all(abs(a - b) < .0001 for a, b in zip(soil_range, sign['foot_ground_y'], strict=True))
    assert abs(soil_range[0] - bottom - .085) < .0001, 'Lowest sign post seat differs from its signed embed'
    world = bvh([mesh for mesh in scene.objects if mesh != obj and mesh.type == 'MESH' and not mesh.hide_get()])
    panel = [Vector((x + width, -(z - .105), y + height))
             for width in (-.92, -.46, 0, .46, .92) for height in (2.99, 3.15, 3.31)]
    visible = {}
    for posture, height in (('standing', 1.62), ('crouched', .92)):
        eye = Vector((28.25, -73.05, height))
        clear = 0
        for target in panel:
            delta = target - eye
            hit, _, _, _ = world.ray_cast(eye, delta.normalized(), delta.length - .001)
            clear += hit is None
        assert clear >= 3, (posture, 'No visible sign face from the right grille approach')
        visible[posture] = clear
    return {'asset': asset, 'sha256': sign['sha256'], 'translation': sign['translation'],
            'center_ground_y': round(ground, 6), 'foot_ground_y': [round(y, 6) for y in soil_range],
            'minimum_post_burial_m': contacts, 'right_flank_clear_face_rays': visible}


def inspect(packet, output):
    construction = json.loads((packet / 'construction.json').read_text(encoding='utf8'))
    signed = verify_signatures(packet, construction, stem=STEM, parent_packet=PARENT)
    original = split_native(PARENT / f'{PARENT_STEM}.hcs2')
    components = split_native(packet / f'{STEM}.hcs2')
    inherited = [part for part in original if part[0] != TERRAIN_COMPONENT]
    assert inherited == [part for part in components if part[0] != TERRAIN_COMPONENT and not part[0].startswith(PREFIX)]
    assert len(inherited) == construction['terrain']['triangle_counts']['inherited_nonterrain_exact']
    native = {name: (count, raw) for name, count, raw in components}
    assert len(native) == len(components) and SIGN not in native
    gate_names = [name for name in native if name.startswith(PREFIX)]
    model = packet / f'{STEM}.glb'
    candidate, binary, retained_nodes = verify_render_records(model, gate_names)

    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=str(model.resolve()))
    scene = bpy.context.scene
    terrain = scene.objects[TERRAIN]
    terrain_report = verify_terrain(terrain, native, construction['terrain'])
    gate = verify_gate_meshes(scene, gate_names, native, construction['gate'])
    soil = bvh([terrain])
    gate.update(ground_contact(scene, terrain, soil, gate_names, construction['gate']))
    sign = verify_sign(scene, soil, candidate, binary, construction['terrain']['sign'])

    output.mkdir(parents=True, exist_ok=True)
    bpy.ops.file.pack_all()
    files = [image for image in bpy.data.images if image.source == 'FILE']
    assert files and all(image.packed_file is not None for image in files)
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str((output / f'{STEM}-editable.blend').resolve()), compress=True)
    receipt = {'parent_archive_sha256': construction['parent_archive_sha256'],
               'parent_native_components_exact': len(inherited), 'parent_render_nodes_retained': retained_nodes,
               'terrain': terrain_report, 'gate': gate, 'sign': sign, 'packed_images': len(files), 'signed': signed}
    (output / 'reimport.json').write_text(json.dumps(receipt, indent=2) + '\n', encoding='utf8', newline='\n')
    print(f'PASS {len(inherited)} inherited native components, {terrain_report["exact_new_road_triangles"]} exact road triangles, '
          f'{gate["closed_solids"]} closed gate solids, {gate["measured_optical_slots"]} real gaps, both founded piers and sign posts, packed edit')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('packet', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args(sys.argv[sys.argv.index('--') + 1:])
    inspect(args.packet, args.output)
