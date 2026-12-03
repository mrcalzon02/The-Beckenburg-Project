"""Fit the sixteen-place lecture room to the measured Academy scene in Blender."""

from math import ceil, hypot, pi
import json
from pathlib import Path
import shutil
import sys

import bpy

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
from append_static_glb import append
from build_academy_runtime import OUTPUT as SCHEDULES, REBUILD, SOURCE, STEM, digest, table
from build_circulation_construction import native_write
from build_college_electrical import bounds, point
from build_college_grounds import import_scene
from build_mine_case import Case
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from review_roster_macroterrain import records
from verify_college_services import bvh, match_geometry

OUTPUT = REBUILD / 'academy-lecture-furnishing-pass'
ROOM = 'lecture'
DESK = 'level_student_desk'
CHAIR = 'chair_mp_5'
SHA = {
    DESK: '5bfe0085ab7c72f3f1a8d1c277454853e3beb0bd6ec7517225c9758817ff60e1',
    CHAIR: '21e96aeb9e78f2bebce82944595e5bd5f5e19c055232ae2f8c23c9c0480398c6',
}

# The short wall at z32 is the teaching front. Keep the transverse entrance
# from the west threshold at (45,38) open to the middle investigation spawn.
ROWS = (34.65, 36.75, 39.90, 42.10)
COLUMNS = (47.20, 49.35, 52.65, 54.80)
CHAIR_OFFSET = .74
CLEARANCE = .35


def route_points(routes):
    for name, points in routes.items():
        for (xa, za), (xb, zb) in zip(points, points[1:]):
            count = max(1, ceil(hypot(xb - xa, zb - za) / .05))
            for i in range(count + 1):
                f = i / count
                yield name, xa + (xb - xa) * f, za + (zb - za) * f


def layout_routes(layout):
    link = next(link for link in layout['links'] if link['id'] == 'L35')
    assert link['b'] == ROOM
    assert link['threshold'] == [45, 0, 38]
    routes = {'measured entrance L35': [(x, z) for x, _, z in link['points']],
              'middle transverse aisle': [(45.8, 38.5), (56.1, 38.5)],
              'front transverse aisle': [(45.8, 33.75), (56.1, 33.75)],
              'rear transverse aisle': [(45.8, 44.0), (56.1, 44.0)],
              'central aisle': [(51.0, 33.75), (51.0, 44.0)],
              'west aisle': [(45.8, 33.75), (45.8, 44.0)],
              'east aisle': [(56.1, 33.75), (56.1, 44.0)]}
    for row, z in enumerate(ROWS, 1):
        for column, x in enumerate(COLUMNS, 1):
            routes[f'seat {row}-{column} approach'] = [(x + .95, 38.5), (x + .95, z + CHAIR_OFFSET)]
    return routes


def fit(layout, assembly):
    room = next(zone for zone in layout['zones'] if zone['id'] == ROOM)
    assert room['player_access'] == 'OPEN_SEARCH'
    assert room['bounds'] == [45, 32, 57, 45] and room['y'] == 0
    original_obstacles = bvh([obj for obj in assembly.scene.objects
        if obj.type == 'MESH' and obj.visible_get() and obj.name != 'Floor lecture'])
    routes = layout_routes(layout)
    samples = tuple(route_points(routes))
    reserved = [(51, 38.5, .42)]
    reserved.extend((x, z, .44) for rite in layout['rituals'] if rite['zone'] == ROOM
                    for x, _, z in (rite['point'],))
    footprints = []
    installed = []
    for row, z in enumerate(ROWS, 1):
        for column, x in enumerate(COLUMNS, 1):
            for function, asset, near, yaw in (('desk', DESK, z, 0), ('chair', CHAIR, z + CHAIR_OFFSET, pi)):
                label = f'lecture row {row} station {column} {function}'
                parts, fit = assembly.fit(asset, label, ROOM, x, 0, near, yaw=yaw)
                assert len(parts) == 1 and fit['sha256'] == SHA[asset], label
                part, = parts
                part.name = 'Academy ' + label
                part['placement_id'] = f'ACADEMY:lecture:r{row}c{column}:{function}'
                part['role'] = 'supported Academy lecture furniture'
                low, high = fit['bounds']
                x0, z0, x1, z1 = room['bounds']
                assert low[0] >= x0 + .10 and high[0] <= x1 - .10
                assert low[2] >= z0 + .10 and high[2] <= z1 - .10
                assert not original_obstacles.overlap(bvh(parts)), part.name
                for other_low, other_high in footprints:
                    assert not (low[0] < other_high[0] and high[0] > other_low[0]
                                and low[2] < other_high[2] and high[2] > other_low[2]), part.name
                for px, pz, radius in reserved:
                    assert hypot(max(low[0] - px, 0, px - high[0]), max(low[2] - pz, 0, pz - high[2])) >= radius
                gap, nearest = min((hypot(max(low[0] - px, 0, px - high[0]),
                                          max(low[2] - pz, 0, pz - high[2])), name) for name, px, pz in samples)
                assert gap >= CLEARANCE - .0001, (part.name, nearest, gap)
                footprints.append((low, high))
                installed.append(dict(node=part.name, id=part['placement_id'], room=ROOM, owner=2,
                                      nearest_route=nearest, clearance_m=round(gap, 6), **fit))
    return installed, routes


def contact_triangles(obj):
    # The source desk carries collapsed triangles. Match HCS2's area threshold
    # on the same float32 coordinates written by records().
    contact = []
    for xyz, flags in records(obj):
        ax, ay, az, bx, by, bz, cx, cy, cz = xyz
        ux, uy, uz = bx - ax, by - ay, bz - az
        vx, vy, vz = cx - ax, cy - ay, cz - az
        cross = uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx
        if sum(v * v for v in cross) >= 1e-24:
            contact.append((xyz, flags))
    return contact


def measure_orientations(exported, installed):
    lectern_min, lectern_max = bounds([exported['level_blockout_lecture_lectern.001']])
    teacher_x = (lectern_min[0] + lectern_max[0]) / 2
    teacher_z = (lectern_min[2] + lectern_max[2]) / 2
    chairs = {item['id'].rsplit(':', 1)[0]: item for item in installed if item['id'].endswith(':chair')}
    result = []
    for desk in (item for item in installed if item['id'].endswith(':desk')):
        station = desk['id'].rsplit(':', 1)[0]
        chair = exported[chairs[station]['node']]
        vertices = [chair.matrix_world @ vertex.co for vertex in chair.data.vertices]
        seat = [v for v in vertices if .49 <= v.z <= .55]
        backrest = [v for v in vertices if v.z >= .79]
        assert seat and backrest, station
        sx = (min(v.x for v in seat) + max(v.x for v in seat)) / 2
        sz = -(min(v.y for v in seat) + max(v.y for v in seat)) / 2
        bx = (min(v.x for v in backrest) + max(v.x for v in backrest)) / 2
        bz = -(min(v.y for v in backrest) + max(v.y for v in backrest)) / 2
        dx, dz = sx - bx, sz - bz
        assert dz < -.16 and abs(dx) < .02, (station, dx, dz)

        model = exported[desk['node']]
        low, high = bounds([model])
        cx, cz = (low[0] + high[0]) / 2, (low[2] + high[2]) / 2
        assert dx * (cx - sx) + dz * (cz - sz) > 0, station
        assert dx * (teacher_x - sx) + dz * (teacher_z - sz) > 0, station
        assert sz > high[2], station
        underframe = bvh([model])
        openings = []
        for side, edge in ((1, high[2]), (-1, low[2])):
            spaces = []
            for lateral in (-.16, 0, .16):
                _, _, _, hit = underframe.ray_cast(point(cx + lateral, .62, edge + side * .06),
                                                    point(0, 0, -side), .8)
                assert hit is not None, (station, side, lateral)
                spaces.append(hit - .06)
            openings.append(min(spaces))
        assert openings[0] > .53 and openings[1] < .09, (station, openings)
        length = hypot(dx, dz)
        result.append(dict(station=station, chair_facing=[round(dx/length, 6), 0, round(dz/length, 6)],
                           chair_backrest_z=round(bz, 6), chair_seat_z=round(sz, 6),
                           working_face='+Z', working_knee_depth_m=round(openings[0], 6),
                           opposite_knee_depth_m=round(openings[1], 6)))
    return result


def build():
    layout_path = SOURCE / 'authored-layout.json'
    layout = json.loads(layout_path.read_bytes())
    meta = json.loads((SOURCE / 'construction.json').read_bytes())
    original = {ext: SOURCE / f'{STEM}.{ext}' for ext in ('blend', 'glb', 'hcs2')}
    for path, key in ((layout_path, 'layout_sha256'), (original['blend'], 'blend_sha256'),
                      (original['glb'], 'glb_sha256'), (original['hcs2'], 'physics_sha256')):
        assert digest(path) == meta[key], path
    bpy.ops.wm.open_mainfile(filepath=str(original['blend']))
    bpy.context.preferences.filepaths.save_version = 0
    scene = Case()
    installed, routes = fit(layout, scene)
    assert len(installed) == 32

    OUTPUT.mkdir(parents=True, exist_ok=True)
    target = {ext: OUTPUT / f'{STEM}.{ext}' for ext in original}
    fragment = ROOT / 'build/academy-lecture-addition.glb'
    fragment.parent.mkdir(exist_ok=True)
    export(fragment, scene.built)
    append(original['glb'], fragment, target['glb'], reuse_embedded_images=True)
    prior = split_native(original['hcs2'])
    added = native_write(original['hcs2'], target['hcs2'], set(), scene.built,
                         open_components={obj.name for obj in scene.built},
                         mesh_records=contact_triangles)
    saved = split_native(target['hcs2'])
    assert saved[:len(prior)] == prior and len(saved) - len(prior) == 32
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(target['blend']), compress=True)
    exported = import_scene(target['glb'])
    degenerate = 0
    for name, source in added:
        visible = exported[name]
        active = [tri for tri, _ in contact_triangles(visible)]
        assert match_geometry([tri for tri, _ in source], active), name
        degenerate += len(records(visible)) - len(active)
    orientations = measure_orientations(exported, installed)

    schedules = ('runtime-input.tsv', 'door-schedule.tsv', 'electrical-schedule.tsv')
    for name in schedules:
        shutil.copyfile(SCHEDULES / name, OUTPUT / name)
    package_files = [target['glb'].name, target['hcs2'].name, *schedules]
    table(OUTPUT / 'source-hashes.tsv', ((name, digest(OUTPUT / name)) for name in package_files))
    receipt = dict(room=ROOM, owner=2, pupil_stations=16, baseline={
        path.relative_to(ROOT).as_posix(): digest(path) for path in (*original.values(), layout_path)},
        retained_collision_records=len(prior), appended_collision_records=len(added),
        zero_area_source_triangles_omitted_from_hcs2=degenerate,
        output_sha256={name: digest(OUTPUT / name) for name in [*package_files, target['blend'].name]},
        routes=routes, placements=installed, station_orientations=orientations)
    (OUTPUT / 'placements.json').write_text(json.dumps(receipt, indent=2) + '\n', encoding='utf-8', newline='\n')
    print(f'PASS sixteen desks and chairs, {len(prior)} original collision records, 32 new matched meshes')


if __name__ == '__main__':
    build()
