"""Fit the east household and fishing shack on Mourning Marsh's playable packet."""

from math import hypot, pi
import json
from pathlib import Path
import sys

import bpy

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
from append_static_glb import append
from build_academy_lecture_furnishings import contact_triangles, route_points
from build_circulation_construction import native_write
from build_college_electrical import bounds, point, world
from build_college_grounds import import_scene
from build_lookout_native_arrival import table
from build_mine_case import Case, DOWN
from build_mourning_marsh_review import BASE, OUT as PLAYABLE, sha
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from verify_college_services import bvh, match_geometry

OUT = BASE / 'mourning-marsh-room-furnishing-pass'
STEM = 'marsh-review'
FLOOR = 1.2
ROOMS = {'house-b': (1, (52, 38, 66, 54)), 'shack': (6, (52, 18, 64, 32))}
MODELS = (
    ('house-b', 'house bed', 'bed_5', 63.60, 40.95, pi / 2),
    ('house-b', 'bedside drawer', 'bedside_table_1', 62.12, 39.83, 0),
    ('house-b', 'house dining table', 'dinner_table_1', 57.60, 42.50, 0),
    ('house-b', 'north dining chair', 'chair_mp_5', 57.60, 41.42, 0),
    ('house-b', 'south dining chair', 'chair_mp_5', 57.60, 43.58, pi),
    ('house-b', 'house provisions', 'level_lived_pantry_worn', 60.15, 53.43, pi),
    ('shack', 'fish sorting bench', 'level_blockout_fish_sorting_bench', 59.65, 20.25, 0),
    ('shack', 'net drying frame', 'level_blockout_net_drying_frame', 60.95, 29.42, 0),
    ('shack', 'shack tool shelf', 'shelf_mp_6', 63.55, 23.20, -pi / 2),
    ('shack', 'shack dry crate', 'wooden_crate_1', 55.20, 30.35, 0),
)

# Stances and approach normals use metre coordinates on the raised plank decks.
FACES = (
    ('bedside drawer', 'drawer pull', (62.12, 41.04), (0, 1), .529, 'metal'),
    ('house provisions', 'provision label', (60.17, 52.20), (0, -1), 1.16, 'paper'),
    ('fish sorting bench', 'sorting surface', (59.65, 21.60), (0, 1), 1.03, 'canvas'),
    ('net drying frame', 'woven surface', (60.95, 28.05), (0, -1), 1.42, 'canvas'),
    ('shack tool shelf', 'upper shelf edge', (62.48, 23.20), (-1, 0), .975, 'wood'),
)


def routes_from(source_rows):
    routes = {}
    for row in source_rows:
        if row[0] == 'POINT' and row[1] in ('L08', 'L12'):
            routes.setdefault(row[1], []).append((float(row[2]), float(row[4])))
    assert set(routes) == {'L08', 'L12'}
    routes.update({
        'house refuge approach': [(59, 46), (61.5, 49), (63.26, 49), (64.5, 49)],
        'house switch approach': [(59, 46), (54, 46), (53.3, 43.1)],
        'bed access': [(59, 46), (61.05, 44.55), (61.05, 40.95)],
        'drawer approach': [(59, 46), (61.05, 44.55), (61.05, 41.04), (62.12, 41.04)],
        'north seat access': [(59, 46), (55.92, 45.6), (55.92, 41.42), (56.61, 41.42)],
        'south seat access': [(59, 46), (55.92, 45.6), (55.92, 43.58), (56.61, 43.58)],
        'provisions approach': [(59, 46), (59, 50.5), (60.17, 52.2)],
        'shack switch approach': [(58, 25), (54, 25), (53.3, 27.5)],
        'sorting approach': [(58, 25), (58.1, 22.0), (59.65, 21.6)],
        'net approach': [(58, 25), (60.95, 26.5), (60.95, 28.05)],
        'shack shelf approach': [(58, 25), (62.48, 25), (62.48, 23.2)],
        'shack crate approach': [(58, 25), (56.6, 28.7), (55.2, 29.35)],
    })
    return routes


def install(assembly, routes):
    floors = {f'Floor {room}' for room in ROOMS}
    obstacles = bvh([obj for obj in assembly.scene.objects if obj.type == 'MESH'
                     and obj.visible_get() and obj.name not in floors])
    samples = tuple(route_points(routes))
    installed = {}
    for room, name, asset, x, z, yaw in MODELS:
        parts, info = assembly.fit(asset, name, room, x, FLOOR, z, yaw=yaw)
        placement = f'WLD-11:{room}:{name.replace(" ", "-")}'
        for index, part in enumerate(parts, 1):
            part.name = 'Marsh ' + name if len(parts) == 1 else f'Marsh {name} {index:02d}'
            part['placement_id'] = placement
            part['role'] = 'supported Marsh household or workshop furniture'
        lo, hi = info['bounds']
        owner, (x0, z0, x1, z1) = ROOMS[room]
        assert lo[0] >= x0 + .13 and hi[0] <= x1 - .13 and lo[2] >= z0 + .13 and hi[2] <= z1 - .13, name
        assert not obstacles.overlap(bvh(parts)), name
        for other in installed.values():
            a, b = other['bounds']
            assert not (lo[0] < b[0] and hi[0] > a[0] and lo[2] < b[2] and hi[2] > a[2]), (name, other['id'])
        gap, route = min((hypot(max(lo[0] - px, 0, px - hi[0]), max(lo[2] - pz, 0, pz - hi[2])), label)
                         for label, px, pz in samples)
        assert gap >= .35, (name, route, gap)
        installed[name] = dict(nodes=[obj.name for obj in parts], id=placement, room=room, owner=owner,
                               at=[x, FLOOR, z], route_clearance_m=round(gap, 6), nearest_route=route, **info)
    dining = assembly.scene.objects[installed['house dining table']['nodes'][0]]
    x, z = 57.9, 42.49
    top, normal, _, _ = bvh([dining]).ray_cast(point(x, FLOOR + 1.15, z), DOWN, .38)
    assert top is not None and normal.z > .99 and abs(top.z - (FLOOR + .86)) < .002
    y = top.z + .0006
    parts, info = assembly.fit('level_lived_kitchenware_worn', 'house dishes', 'house-b', x, y, z, support=[dining])
    part, = parts
    part.name = 'Marsh house dishes'
    part['placement_id'] = 'WLD-11:house-b:tabletop-dishes'
    part['role'] = 'supported Marsh household tableware'
    assert not obstacles.overlap(bvh(parts)), part.name
    installed['house dishes'] = dict(nodes=[part.name], id=part['placement_id'], room='house-b', owner=1, at=[x, y, z], **info)
    return installed


def inspect_fronts(exported, installed):
    fronts = []
    for name, feature, (x, z), (dx, dz), y, expected in FACES:
        ray = point(-dx, 0, -dz)
        origin = point(x, FLOOR + y, z)
        hits = []
        for node in installed[name]['nodes']:
            model = exported[node]
            hit, normal, face, distance = bvh([model]).ray_cast(origin, ray, 2.2)
            if hit is not None:
                hits.append((distance, hit, normal, face, model))
        assert hits, (name, feature)
        distance, hit, normal, face, model = min(hits, key=lambda item: item[0])
        material = model.data.materials[model.data.polygons[face].material_index].name
        assert expected in material.lower() and normal.dot(-ray) > .28, (name, feature, material, world(hit))
        fronts.append(dict(name=name, feature=feature, room=installed[name]['room'], stance=[x, FLOOR, z],
                           facing_xz=[dx, dz], hit=world(hit), material=material, reach_m=round(distance, 6)))
    return fronts


def inspect_chairs(exported, installed):
    table_lo, table_hi = bounds([exported[installed['house dining table']['nodes'][0]]])
    centre_z = (table_lo[2] + table_hi[2]) / 2
    result = []
    for label, sign in (('north dining chair', 1), ('south dining chair', -1)):
        piece = exported[installed[label]['nodes'][0]]
        vertices = [piece.matrix_world @ vertex.co for vertex in piece.data.vertices]
        seat = [v for v in vertices if FLOOR + .49 <= v.z <= FLOOR + .55]
        back = [v for v in vertices if v.z >= FLOOR + .79]
        assert seat and back, label
        sz = -(min(v.y for v in seat) + max(v.y for v in seat)) / 2
        bz = -(min(v.y for v in back) + max(v.y for v in back)) / 2
        assert sign * (sz - bz) > .16 and sign * (centre_z - sz) > .70, (label, sz, bz, centre_z)
        result.append(dict(name=label, direction_z=sign, seat_z=round(sz, 6), backrest_z=round(bz, 6),
                           approach=[56.61, FLOOR, installed[label]['at'][2]]))
    return result


def build():
    construction = json.loads((PLAYABLE / 'construction.json').read_bytes())
    source = {ext: PLAYABLE / f'{STEM}.{ext}' for ext in ('blend', 'glb', 'hcs2')}
    for ext, path in source.items():
        assert sha(path) == construction['geometry_sha256'][ext], path
    original_schedule = (PLAYABLE / 'runtime-input.tsv').read_bytes()
    first, _, remaining = original_schedule.partition(b'\n')
    assert first.decode().split() == ['SOURCE', sha(source['glb']), sha(source['hcs2'])]
    rows = [row.split('\t') for row in original_schedule.decode().splitlines()]
    for row in rows:
        if row[0] == 'ROOM' and row[1] in ROOMS:
            owner, room = ROOMS[row[1]]
            assert int(row[2]) == owner and tuple(map(float, row[3:7])) == room and float(row[7]) == FLOOR
    routes = routes_from(rows)
    bpy.ops.wm.open_mainfile(filepath=str(source['blend']))
    bpy.context.preferences.filepaths.save_version = 0
    assembly = Case()
    installed = install(assembly, routes)
    OUT.mkdir(parents=True, exist_ok=True)
    target = {ext: OUT / path.name for ext, path in source.items()}
    fragment = ROOT / 'build/mourning-marsh-furnishing/house-and-shack.glb'
    fragment.parent.mkdir(parents=True, exist_ok=True)
    export(fragment, assembly.built)
    append(source['glb'], fragment, target['glb'], reuse_embedded_images=True)
    prior = split_native(source['hcs2'])
    added = native_write(source['hcs2'], target['hcs2'], set(), assembly.built,
                         open_components={part.name for part in assembly.built}, mesh_records=contact_triangles)
    collision = split_native(target['hcs2'])
    assert collision[:len(prior)] == prior and len(collision) - len(prior) == sum(len(p['nodes']) for p in installed.values())
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(target['blend']), compress=True)
    exported = import_scene(target['glb'])
    for name, faces in added:
        assert match_geometry([tri for tri, _ in faces], [tri for tri, _ in contact_triangles(exported[name])]), name
    fronts = inspect_fronts(exported, installed)
    chairs = inspect_chairs(exported, installed)
    (OUT / 'runtime-input.tsv').write_bytes(f'SOURCE\t{sha(target["glb"])}\t{sha(target["hcs2"])}\n'.encode() + remaining)
    (OUT / 'door-schedule.tsv').write_bytes((PLAYABLE / 'door-schedule.tsv').read_bytes())
    paths = [*target.values(), OUT / 'runtime-input.tsv', OUT / 'door-schedule.tsv']
    table(OUT / 'source-hashes.tsv', ((p.name, sha(p)) for p in paths if p.suffix != '.blend'))
    probes = [('BODY', name, *part['at']) for name, part in installed.items() if part['at'][1] == FLOOR]
    probes.extend(('ROUTE', name, x, FLOOR, z) for name, route in routes.items() for x, z in route)
    probes.extend(('FACE', row['name'], row['feature'], row['room'], *row['stance'], *row['facing_xz'], *row['hit'])
                  for row in fronts)
    table(OUT / 'runtime-probes.tsv', probes)
    receipt = dict(rooms=ROOMS, original_hashes={p.name: sha(p) for p in source.values()},
                   output_hashes={p.name: sha(p) for p in paths}, retained_collision_records=len(prior),
                   appended_collision_records=len(added), placements=installed, routes=routes,
                   working_faces=fronts, dining_chairs=chairs)
    (OUT / 'placements.json').write_text(json.dumps(receipt, indent=2) + '\n', encoding='utf-8', newline='\n')
    print(f'PASS {len(installed)} supported assemblies, {len(fronts)} working faces and two dining chair orientations')


if __name__ == '__main__':
    build()
