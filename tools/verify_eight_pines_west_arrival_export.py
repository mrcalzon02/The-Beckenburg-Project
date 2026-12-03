"""Reimport and measure the signed west arrival bank and its tie-ins."""

import argparse
from hashlib import sha256
import json
from pathlib import Path
import sys

import bpy
from mathutils import Vector
from mathutils.bvhtree import BVHTree

sys.path.insert(0, str(Path(__file__).resolve().parent))
from append_static_glb import read
from native_collision_packet import split_native
from verify_college_services import bvh
from verify_eight_pines_corner_returns_export import (
    MATERIAL, TERRAIN, TERRAIN_COMPONENT, clip_plane, match_component, native_triangles,
    verify_render_inheritance, verify_return, verify_signatures,
)
from verify_eight_pines_north_ridge_export import verify_roots


ROOT = Path(__file__).resolve().parents[1]
PARENT = ROOT / 'development/levels/rebuild/eight-pines-corner-returns-pass'
PARENT_STEM = 'motor-lodge-corner-returns'
STEM = 'motor-lodge-west-arrival'
RETURN = 'Eight Pines west arrival return'
PLANT_PREFIX = 'Eight Pines west arrival '
TURN_ROW = b'SPACE\twest office turn\t13\t17.35\t57\t19.4\t58.08\t0\t3\ttrue'


def bounds(triangles):
    vertices = [vertex for triangle in triangles for vertex in triangle]
    return tuple(tuple(reduce(vertex[axis] for vertex in vertices) for axis in range(3))
                 for reduce in (min, max))


def clip_box(triangles, lower, upper):
    for triangle in triangles:
        polygon = triangle
        for axis in range(3):
            polygon = clip_plane(polygon, axis, lower[axis], True)
            polygon = clip_plane(polygon, axis, upper[axis], False)
        if len(polygon) >= 3:
            yield polygon


def verify_office_joint(bank, native):
    pier_min, pier_max = bounds(native_triangles('WLD-16 clean office S pier0', native))
    end_min, _ = bounds(native_triangles('WLD-16 clean office S end', native))
    lintel_min, _ = bounds(native_triangles('WLD-16 clean office S lintel0', native))
    _, west_wall_max = bounds(native_triangles('WLD-16 clean office W pier0', native))
    east_wall_min, _ = bounds(native_triangles('WLD-16 clean office E end', native))
    _, north_wall_max = bounds(native_triangles('WLD-16 clean office N pier0', native))

    touch = list(clip_box(bank, pier_min, pier_max))
    assert touch, 'West return misses the existing south office pier'
    height_min, height_max = bounds(touch)
    assert height_min[1] <= pier_min[1] + .05 and height_max[1] >= pier_min[1] + 1.0, (height_min, height_max)

    opening_west, opening_east = pier_max[0], end_min[0]
    approach = list(clip_box(bank, (-float('inf'), pier_min[1], pier_min[2]),
                             (float('inf'), lintel_min[1], pier_max[2] + 1)))
    assert approach, 'West approach has no measurable bank face'
    _, approach_max = bounds(approach)
    clearance = opening_west - approach_max[0]
    assert clearance >= .001, (clearance, 'Bank truncates the existing doorway or its exterior approach')

    room_min = (west_wall_max[0] + .001, pier_min[1] + .001, north_wall_max[2] + .001)
    room_max = (east_wall_min[0] - .001, pier_max[1], pier_min[2] - .001)
    intrusion = list(clip_box(bank, room_min, room_max))
    if intrusion:
        raise AssertionError(('West return intrudes into the office interior', bounds(intrusion)))
    bank_min, _ = bounds(bank)
    return dict(contact_height_range_m=[round(height_min[1], 6), round(height_max[1], 6)],
                signed_clear_opening_m=round(opening_east - opening_west, 6),
                minimum_clearance_west_of_jamb_m=round(clearance, 6),
                minimum_clearance_from_office_inside_face_m=round(bank_min[2] - pier_min[2], 6),
                measured_approach_depth_m=1.0)


def intersection_tree(polygons):
    vertices, faces = [], []
    for polygon in polygons:
        start = len(vertices)
        vertices.extend(Vector((x, -z, y)) for x, y, z in polygon)
        faces.extend((start, start + index, start + index + 1) for index in range(1, len(polygon) - 1))
    assert faces, 'No southern joint faces in the surveyed join zone'
    return BVHTree.FromPolygons(vertices, faces, all_triangles=True)


def verify_south_joint(bank, native):
    # Isolate elevated terrain in the roadhead, above the yard's flat footings.
    lower = (13, .60, 72.2)
    upper = (20.8, 4.0, 74.0)
    old_bank = intersection_tree(clip_box(native_triangles(TERRAIN_COMPONENT, native), lower, upper))
    west_bank = intersection_tree(clip_box(bank, lower, upper))
    contacts = old_bank.overlap(west_bank)
    assert contacts, 'West return fails to contact the elevated south roadhead'
    return dict(overlapping_triangle_pairs=len(contacts), sampled_x_m=[lower[0], upper[0]],
                sampled_z_m=[lower[2], upper[2]], minimum_tested_elevation_m=lower[1])


def verify_turn(bank, soil, construction):
    _, name, room, lo_x, lo_z, hi_x, hi_z, grade, _, _ = TURN_ROW.decode().split('\t')
    lo_x, lo_z, hi_x, hi_z, grade = map(float, (lo_x, lo_z, hi_x, hi_z, grade))
    assert construction['room_13_turn'] == dict(space=name, x_min=lo_x, x_max=hi_x, z_min=lo_z, z_max=hi_z)
    elevations = []
    for i in range(4):
        for j in range(4):
            x = lo_x + .05 + (hi_x - lo_x - .10) * i / 3
            z = lo_z + .05 + (hi_z - lo_z - .10) * j / 3
            hit, _, _, _ = soil.ray_cast(Vector((x, -z, 10.0)), Vector((0.0, 0.0, -1.0)))
            assert hit is not None and abs(hit.z - grade) <= .03, (x, z, hit, 'Office turn lacks ground at walking grade')
            elevations.append(hit.z)
    bank_in_turn = list(clip_box(bank, (lo_x, grade, lo_z), (hi_x, grade + 1.72, hi_z)))
    assert bank_in_turn, 'New boundary has no surveyed face at the turn'
    _, bank_max = bounds(bank_in_turn)
    clear_width = hi_x - bank_max[0]
    assert clear_width >= 1.0, (clear_width, 'West return consumes the office turn')
    return dict(room=int(room), footing_samples=len(elevations),
                terrain_elevation_range_m=[round(f(elevations), 6) for f in (min, max)],
                minimum_clear_width_in_declared_turn_m=round(clear_width, 6))


def verify_van_clearance(bank, layout):
    _, x, y, z, yaw = next(line.split('\t') for line in layout.splitlines() if line.startswith('DOCK\t'))
    x, y, z, yaw = map(float, (x, y, z, yaw))
    # The signed Eight Pines dock faces along world Z. VanStaging gives the
    # shell half-width, deck rear, cab reach and cargo-ramp support length.
    assert yaw == 0
    half_width, cab_reach, ramp_reach = 1.0295, 2.128 + 2.268, 2.128 + 1.5 + .25
    corridor_min = (x - half_width, y, 52.0)
    corridor_max = (x + half_width, y + 2.72, z + cab_reach)
    assert not any(clip_box(bank, corridor_min, corridor_max)), 'New bank overlaps the van or its approach'
    _, maximum = bounds(bank)
    clearance = corridor_min[0] - maximum[0]
    assert clearance > 0
    return dict(dock=[x, y, z, yaw], van_half_width_m=half_width, cargo_support_start_z_m=round(z - ramp_reach, 6),
                measured_approach_start_z_m=corridor_min[2], bank_clearance_to_van_west_plane_m=round(clearance, 6))


def verify_plant_instances(model, placements):
    parent, _ = read(PARENT / f'{PARENT_STEM}.glb')
    candidate, _ = read(model)
    expected = {seat['node']: seat for seat in placements}
    assert expected and len(expected) == len(placements)
    added = candidate['nodes'][len(parent['nodes']):]
    assert len(added) == len(expected) + 1 and added[0]['name'] == RETURN
    assert len(candidate['meshes']) == len(parent['meshes']) + 1
    for group in ('materials', 'textures', 'images', 'samplers'):
        assert candidate[group] == parent[group], (group, 'Expected exact reuse of existing visual resources')
    for node in added[1:]:
        name = node['name']
        seat = expected[name]
        asset = seat['asset']
        inherited_meshes = {original['mesh'] for original in parent['nodes']
                            if original.get('extras', {}).get('source_asset') == asset}
        assert name.startswith(PLANT_PREFIX) and node['mesh'] in inherited_meshes, (name, asset)
        assert node['extras']['source_asset'] == asset, (name, asset)
        source = ROOT / 'assets/runtime/models' / f'{asset}.glb'
        assert sha256(source.read_bytes()).hexdigest() == seat['sha256'], asset


def inspect(packet, output):
    construction = json.loads((packet / 'construction.json').read_text(encoding='utf-8'))
    signed = verify_signatures(packet, construction, stem=STEM, parent_packet=PARENT, added_layout_rows=(TURN_ROW,))
    parent_components = split_native(PARENT / f'{PARENT_STEM}.hcs2')
    candidate_components = split_native(packet / f'{STEM}.hcs2')
    assert construction['preserved_native_components'] == len(parent_components)
    assert candidate_components[:-1] == parent_components and candidate_components[-1][0] == RETURN
    native = {name: (count, raw) for name, count, raw in candidate_components}
    assert len(native) == len(candidate_components), 'Duplicate component label'

    model = packet / f'{STEM}.glb'
    record = construction['return']
    placements = construction['crest_placements']
    assert record['name'] == RETURN
    names = (RETURN, *(seat['node'] for seat in placements))
    inherited_nodes, atlas_hash = verify_render_inheritance(model, parent_packet=PARENT, parent_stem=PARENT_STEM,
                                                            added_nodes=names)
    verify_plant_instances(model, placements)

    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=str(model.resolve()))
    scene = bpy.context.scene
    terrain = scene.objects[TERRAIN]
    bank = scene.objects[RETURN]
    terrain_faces, _ = match_component(terrain, TERRAIN_COMPONENT, native)
    soil = bvh([terrain])
    report = verify_return(bank, record, native, soil, atlas_hash, construction['texture_size'],
                           material_name=MATERIAL)
    bank_triangles = native_triangles(RETURN, native)
    office = verify_office_joint(bank_triangles, native)
    south = verify_south_joint(bank_triangles, native)
    turn = verify_turn(bank_triangles, soil, construction)
    van = verify_van_clearance(bank_triangles, (packet / 'runtime-input.tsv').read_text(encoding='utf-8'))
    roots = verify_roots(bank, native, placements, plant_prefix=PLANT_PREFIX, excluded_nodes=(RETURN,))

    output.mkdir(parents=True, exist_ok=True)
    bpy.ops.file.pack_all()
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str((output / f'{STEM}-editable.blend').resolve()), compress=True)
    receipt = dict(parent_native_components_exact=len(parent_components), inherited_terrain_triangles=len(terrain_faces),
                   inherited_render_nodes_exact=inherited_nodes, west_arrival_return=report,
                   office_wall_and_door=office, retained_south_bank_joint=south, room_13_turn_support=turn,
                   van_approach=van, plant_contacts=roots,
                   shared_packed_albedo_size=construction['texture_size'], shared_packed_albedo_sha256=atlas_hash,
                   signed=signed)
    (output / 'reimport.json').write_text(json.dumps(receipt, indent=2) + '\n', encoding='utf-8', newline='\n')
    print(f'PASS {report["signed_triangles"]} matching west return faces, {report["anchors"]} ground anchors, '
          f'{len(roots)} rooted plant instances, both terrain joints and office and van approach clearances')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('packet', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args(sys.argv[sys.argv.index('--') + 1:])
    inspect(args.packet, args.output)
