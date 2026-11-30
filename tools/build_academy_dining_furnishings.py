"""Fit Academy's dining and service rooms on the committed lecture packet."""

from math import hypot, pi
import json
from pathlib import Path
import shutil
import sys

import bpy

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
from append_static_glb import append
from build_academy_lecture_furnishings import OUTPUT as LECTURE, contact_triangles, measure_orientations, route_points
from build_academy_runtime import REBUILD, SOURCE, STEM, digest, table
from build_circulation_construction import native_write
from build_college_electrical import bounds, point, world
from build_college_grounds import import_scene
from build_mine_case import Case, DOWN
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from verify_college_services import bvh, match_geometry

OUTPUT = REBUILD / 'academy-dining-furnishing-pass'
ROOMS = ('dining', 'kitchen', 'serving')
CANTEEN = 'level_blockout_school_cafeteria_table'
TABLES = ((24.15, 10.65), (28, 10.65), (31.85, 10.65), (24.15, 13.45), (31.85, 13.45))
WORK = (
    ('kitchen', 'cooking range', 'level_blockout_domestic_kitchen_range', 35.45, 9.54, pi),
    ('kitchen', 'wash trough', 'level_trace_wash_trough', 38.65, 9.48, 0),
    ('kitchen', 'preparation table', 'table_large_2', 39.32, 12.25, pi / 2),
    ('kitchen', 'ingredient cupboard', 'level_lived_pantry_worn', 34.40, 12.75, pi / 2),
    ('serving', 'pickup table', 'table_large_2', 38.10, 18.39, 0),
)

# Rays begin at the player's work stance and meet the actual oven panel, taps,
# usable edge or provision label in the final reimported export.
FACES = (
    ('cooking range', 'oven panel', (35.45, 10.77), (0, 1), .45, 'industrial'),
    ('wash trough', 'left tap', (38.21, 10.60), (0, 1), 1.14, 'brass'),
    ('wash trough', 'right tap', (39.09, 10.60), (0, 1), 1.14, 'brass'),
    ('preparation table', 'long work edge', (38.18, 12.25), (-1, 0), .95, 'wood'),
    ('ingredient cupboard', 'provision label', (35.35, 12.77), (1, 0), 1.16, 'paper'),
    ('pickup table', 'left pickup edge', (37.55, 17.33), (0, -1), .95, 'wood'),
    ('pickup table', 'middle pickup edge', (38.10, 17.33), (0, -1), .95, 'wood'),
    ('pickup table', 'right pickup edge', (38.65, 17.33), (0, -1), .95, 'wood'),
)


def room_routes(layout):
    routes = {link['id']: [(x, z) for x, _, z in link['points']] for link in layout['links']
              if link['id'] in ('L26', 'L27', 'L28') and link['player_access'] == 'OPEN_ROUTE'}
    assert set(routes) == {'L26', 'L27', 'L28'}
    routes['dining access'] = [(28, 14), (28, 12.05), (22.6, 12.05)]
    routes['dining cross aisle'] = [(22.6, 12.05), (33.4, 12.05)]
    for asset, feature, stance, _, _, _ in FACES:
        start = (37, 17) if asset == 'pickup table' else (37, 12)
        routes[f'{asset}: {feature}'] = [start, stance]
    for group, (x, z) in enumerate(TABLES, 1):
        for side in (-1, 1):
            end = x + side * 1.55
            routes[f'table {group} end {side}'] = [(end, 12.05), (end, z)]
    return routes


def fit(assembly, layout):
    volumes = {zone['id']: zone for zone in layout['zones'] if zone['id'] in ROOMS}
    assert all(zone['owner'] == 4 and zone['y'] == 0 and zone['player_access'] == 'OPEN_SEARCH'
               for zone in volumes.values())
    floors = {f'Floor {room}' for room in ROOMS}
    obstacles = bvh([obj for obj in assembly.scene.objects if obj.type == 'MESH'
                     and obj.visible_get() and obj.name not in floors])
    routes = room_routes(layout)
    samples = tuple(route_points(routes))
    model_rows = [('dining', f'four-seat table {i}', CANTEEN, x, z, 0)
                  for i, (x, z) in enumerate(TABLES, 1)] + list(WORK)
    installed = {}
    for room, name, model, x, z, yaw in model_rows:
        pieces, info = assembly.fit(model, name, room, x, 0, z, yaw=yaw)
        part, = pieces
        part.name = f'Academy {name}'
        part['placement_id'] = f'ACADEMY:{room}:{name.replace(" ", "-")}'
        part['role'] = 'supported Academy dining and food service furniture'
        lo, hi = info['bounds']
        x0, z0, x1, z1 = volumes[room]['bounds']
        assert lo[0] >= x0 + .10 and hi[0] <= x1 - .10 and lo[2] >= z0 + .10 and hi[2] <= z1 - .10, name
        assert not obstacles.overlap(bvh(pieces)), name
        for other in installed.values():
            a, b = other['bounds']
            assert not (lo[0] < b[0] and hi[0] > a[0] and lo[2] < b[2] and hi[2] > a[2]), (name, other['node'])
        gap, route = min((hypot(max(lo[0] - px, 0, px - hi[0]), max(lo[2] - pz, 0, pz - hi[2])), label)
                         for label, px, pz in samples)
        assert gap >= .35, (name, route, gap)
        installed[name] = dict(node=part.name, id=part['placement_id'], room=room, owner=4,
                               at=[x, 0, z], route_clearance_m=round(gap, 6), nearest_route=route, **info)
    serving = assembly.scene.objects[installed['pickup table']['node']]
    x, z = 37.92, 18.38
    top, normal, _, _ = bvh([serving]).ray_cast(point(x, 1.18, z), DOWN, .29)
    assert top is not None and normal.z > .99 and abs(top.z - .96) < .002
    y = top.z + .0006
    pieces, info = assembly.fit('level_lived_kitchenware_worn', 'pickup dishes', 'serving', x, y, z, support=[serving])
    part, = pieces
    part.name = 'Academy pickup dishes'
    part['placement_id'] = 'ACADEMY:serving:pickup-dishes'
    part['role'] = 'supported Academy serving tabletop objects'
    assert not obstacles.overlap(bvh(pieces)), part.name
    installed['pickup dishes'] = dict(node=part.name, id=part['placement_id'], room='serving', owner=4,
                                    at=[x, y, z], **info)
    return installed, routes


def working_faces(exported, installed):
    result = []
    for name, feature, (x, z), facing, y, expected in FACES:
        piece = installed[name]
        model = exported[piece['node']]
        dx, dz = facing
        inward = point(-dx, 0, -dz)
        hit, normal, face, distance = bvh([model]).ray_cast(point(x, y, z), inward, 1.45)
        assert hit is not None, (name, feature)
        material = model.data.materials[model.data.polygons[face].material_index].name
        assert expected in material.lower() and normal.dot(-inward) > .35, (name, feature, material)
        result.append(dict(name=name, feature=feature, room=piece['room'], mesh=model.name, stance=[x, 0, z],
                           facing_xz=facing, hit=world(hit), material=material, reach_m=round(distance, 6)))
    return result


def seats(exported, installed):
    result = []
    for name, entry in installed.items():
        if entry['asset'] != CANTEEN:
            continue
        table_mesh = exported[entry['node']]
        surface = bvh([table_mesh])
        low, high = bounds([table_mesh])
        cx, cz = (low[0] + high[0]) * .5, (low[2] + high[2]) * .5
        for side in (-1, 1):
            for passenger, shift in enumerate((-.52, .52), 1):
                # Confirm usable continuous seat, table top and the open slot
                # between them on the assembled production triangles.
                x = cx + shift
                for check_x in (x - .20, x, x + .20):
                    top, normal, _, _ = surface.ray_cast(point(check_x, 1.05, cz + side * .22), DOWN, .30)
                    hit, n, _, _ = surface.ray_cast(point(check_x, .72, cz + side * .73), DOWN, .26)
                    gap, _, _, _ = surface.ray_cast(point(check_x, .73, cz + side * .47), DOWN, .24)
                    assert top is not None and normal.z > .99 and abs(top.z - .865) < .002, (name, side, 'tabletop')
                    assert hit is not None and n.z > .99 and abs(hit.z - .525) < .002, (name, side, 'seat')
                    assert gap is None, (name, side, 'open slot')
                result.append(dict(table=name, side=side, passenger=passenger,
                                   seat=[x, .525, cz + side * .73], facing_xz=[0, -side],
                                   top_y=.865, open_slot_m=.19, near_aisle=[cx + (1 if shift > 0 else -1) * 1.55, 0, cz]))
    assert len(result) == 20
    return result


def build():
    baseline = json.loads((LECTURE / 'placements.json').read_bytes())
    layout_path = SOURCE / 'authored-layout.json'
    assert digest(layout_path) == baseline['baseline'][layout_path.relative_to(ROOT).as_posix()]
    original = {ext: LECTURE / f'{STEM}.{ext}' for ext in ('blend', 'glb', 'hcs2')}
    for path in original.values():
        assert digest(path) == baseline['output_sha256'][path.name], path
    bpy.ops.wm.open_mainfile(filepath=str(original['blend']))
    bpy.context.preferences.filepaths.save_version = 0
    layout = json.loads(layout_path.read_bytes())
    assembly = Case()
    installed, routes = fit(assembly, layout)
    OUTPUT.mkdir(parents=True, exist_ok=True)
    target = {ext: OUTPUT / path.name for ext, path in original.items()}
    fragment = ROOT / 'build/academy-dining-addition.glb'
    fragment.parent.mkdir(exist_ok=True)
    export(fragment, assembly.built)
    append(original['glb'], fragment, target['glb'], reuse_embedded_images=True)
    prior = split_native(original['hcs2'])
    added = native_write(original['hcs2'], target['hcs2'], set(), assembly.built,
                         open_components={part.name for part in assembly.built}, mesh_records=contact_triangles)
    saved = split_native(target['hcs2'])
    assert saved[:len(prior)] == prior and len(saved) - len(prior) == len(installed)
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(target['blend']), compress=True)
    exported = import_scene(target['glb'])
    for name, original_faces in added:
        assert match_geometry([tri for tri, _ in original_faces], [tri for tri, _ in contact_triangles(exported[name])]), name
    retained = measure_orientations(exported, baseline['placements'])
    assert retained == baseline['station_orientations'] and len(retained) == 16
    seat_positions = seats(exported, installed)
    fronts = working_faces(exported, installed)

    schedules = ('runtime-input.tsv', 'door-schedule.tsv', 'electrical-schedule.tsv')
    for name in schedules:
        assert digest(LECTURE / name) == baseline['output_sha256'][name], name
        shutil.copyfile(LECTURE / name, OUTPUT / name)
    files = (target['glb'].name, target['hcs2'].name, *schedules)
    table(OUTPUT / 'source-hashes.tsv', ((name, digest(OUTPUT / name)) for name in files))
    probes = [('BODY', label, *row['at']) for label, row in installed.items() if row['at'][1] == 0]
    probes.extend(('ROUTE', label, x, 0, z) for label, route in routes.items() for x, z in route)
    probes.extend(('FACE', row['name'], row['feature'], row['room'], *row['stance'], *row['facing_xz'], *row['hit'])
                  for row in fronts)
    table(OUTPUT / 'runtime-probes.tsv', probes)
    receipt = dict(rooms=ROOMS, owner=4, retained_lecture_stations=len(retained), dining_seats=seat_positions,
        baseline={path.name: digest(path) for path in original.values()}, retained_collision_records=len(prior),
        appended_collision_records=len(added), output_sha256={name: digest(OUTPUT / name) for name in (*files, target['blend'].name)},
        placements=installed, routes=routes, working_faces=fronts)
    (OUTPUT / 'placements.json').write_text(json.dumps(receipt, indent=2) + '\n', encoding='utf-8', newline='\n')
    print(f'PASS {len(seat_positions)} dining seats, {len(fronts)} working faces, {len(retained)} unchanged lecture stations')


if __name__ == '__main__':
    build()
