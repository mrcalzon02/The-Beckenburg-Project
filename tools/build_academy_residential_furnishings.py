"""Fit the Academy's visitor washroom, residential washrooms, study and Dormitory 3."""

import argparse
import json
from math import hypot, pi
from pathlib import Path
import sys
from tempfile import TemporaryDirectory

import bpy
from mathutils import Matrix

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
from append_static_glb import append
from build_academy_lecture_furnishings import contact_triangles, measure_orientations, route_points
from build_academy_runtime import REBUILD, SOURCE, STEM, digest, table
from build_circulation_construction import native_write
from build_college_electrical import bounds, point, world
from build_college_grounds import import_scene
from build_deliberate_entrances import solid
from build_mine_case import Case, DOWN
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from verify_college_services import bvh, match_geometry

BASE = REBUILD / 'academy-dining-furnishing-pass'
LECTURE = REBUILD / 'academy-lecture-furnishing-pass'
OUTPUT = ROOT / 'build/academy-residential-fit/candidate'
LINKS = ('L04', 'L47', 'L48', 'L49', 'L58', 'L64')
ROOMS = ('visitor-wc', 'student-wc', 'student-change', 'student-shower', 'study', 'dorm-3')
TOILET = 'toilet_mp_1'
BASIN = 'level_bath_basin'
SHOWER = 'level_bath_shower'
BUNK = 'level_blockout_dorm_bunk_partition'
LOCKERS = 'level_blockout_school_locker_bank'
BOOKCASE = 'level_blockout_domestic_wall_bookcase'
DESK = 'level_student_desk'
CHAIR = 'chair_mp_5'
STUDY_STATIONS = ((47.90, 34.55), (53.20, 34.55), (47.90, 42.05), (53.20, 42.05))
FIXTURES = (
    ('visitor-wc', 'visitor toilet', TOILET, 34.50, 45.64, 0),
    ('visitor-wc', 'visitor basin', BASIN, 35.13, 48.51, pi),
    ('student-wc', 'student west toilet', TOILET, 8.44, 9.64, 0),
    ('student-wc', 'student east toilet', TOILET, 11.56, 9.64, 0),
    ('student-wc', 'student toilet privacy screen', 'level_stall', 10, 10.10, pi / 2),
    ('student-wc', 'student double wash trough', 'level_trace_wash_trough', 7.53, 12.48, pi / 2),
    ('student-change', 'student west lockers', LOCKERS, 9.18, 18.52, 0),
    ('student-change', 'student east lockers', LOCKERS, 15.28, 18.52, 0),
    ('student-shower', 'student west shower', SHOWER, 14.52, 9.75, 0),
    ('student-shower', 'student east shower', SHOWER, 17.48, 9.75, 0),
    ('study', 'study north reference shelves', BOOKCASE, 56.53, 35.40, pi / 2),
    ('study', 'study south reference shelves', BOOKCASE, 56.53, 42.90, pi / 2),
    ('dorm-3', 'dormitory west bunk', BUNK, 35.37, 7.35, 0),
    ('dorm-3', 'dormitory east bunk', BUNK, 38.63, 7.35, pi),
)
FACES = (
    ('visitor toilet', 'bowl rim', (34.50, 46.80), (0, 1), .455, 'toilet'),
    ('visitor basin', 'faucet', (35.13, 47.59), (0, -1), 1.12, 'nickel'),
    ('student west toilet', 'bowl rim', (8.44, 10.86), (0, 1), .455, 'toilet'),
    ('student east toilet', 'bowl rim', (11.56, 10.86), (0, 1), .455, 'toilet'),
    ('student double wash trough', 'north tap', (8.70, 12.04), (1, 0), 1.14, 'brass'),
    ('student double wash trough', 'south tap', (8.70, 12.92), (1, 0), 1.14, 'brass'),
    ('student west lockers', 'door pull', (8.62, 17.38), (0, -1), 1.13, 'silver'),
    ('student east lockers', 'door pull', (14.72, 17.38), (0, -1), 1.13, 'silver'),
    ('student west shower', 'mixer handle', (14.67, 10.62), (0, 1), .66, 'brass'),
    ('student east shower', 'mixer handle', (17.63, 10.62), (0, 1), .66, 'brass'),
    ('study north reference shelves', 'book spines', (55.46, 35.25), (-1, 0), .95, 'leather'),
    ('study south reference shelves', 'book spines', (55.46, 42.75), (-1, 0), .95, 'leather'),
    ('dormitory west bunk', 'third ladder rung', (37, 7.23), (1, 0), 1.025, 'metal'),
    ('dormitory east bunk', 'third ladder rung', (37, 7.47), (-1, 0), 1.025, 'metal'),
) + tuple(
    (f'study station {index} desk', 'writing edge', (x + .99, z + .25), (1, 0), .72, 'oak')
    for index, (x, z) in enumerate(STUDY_STATIONS, 1)
)


def routes(layout, faces, heights):
    selected = {link['id']: link['points'] for link in layout['links'] if link['id'] in LINKS
                and link['player_access'] == 'OPEN_ROUTE'}
    assert set(selected) == set(LINKS)
    origins = {
        'visitor-wc': [(34, 47)],
        'student-wc': [(10, 11.5)],
        'student-change': [(13, 16.5)],
        'student-shower': [(16, 11.5)],
        'study': [(51, 38.5)],
        'dorm-3': [(37, 10)],
    }
    fixture_rooms = {label: room for room, label, *_ in FIXTURES}
    for label, face, (x, z), *_ in faces:
        room = fixture_rooms.get(label, 'study')
        assert room == 'study' or label in fixture_rooms
        route = list(origins[room])
        if room == 'student-wc' and (z < 11 or x < 9):
            route.append((x, 11.5))
        if room == 'study':
            route.append((x, 38.5))
        selected[f'{label}: {face}'] = [(u, heights[room], v) for u, v in (*route, (x, z))]
    for index, (x, z) in enumerate(STUDY_STATIONS, 1):
        selected[f'study station {index} approach'] = [(51, 3.6, 38.5), (x + .99, 3.6, 38.5),
                                                       (x + .99, 3.6, z + .74)]
    return selected


def contact_parts(obj):
    triangles = contact_triangles(obj)
    if obj.get('source_asset') != SHOWER:
        return [(tri, flags & ~1) for tri, flags in triangles]
    # Keep shoe bearing on the low enamel tray only. The mixer, enclosure roof,
    # and curtain cannot be mistaken for a walking surface.
    return [(tri, flags if max(tri[1], tri[4], tri[7]) < 3.77 else flags & ~1) for tri, flags in triangles]


def adjust(part, x, y, z, size):
    origin = Matrix.Translation(point(x, y, z))
    part.matrix_world = origin @ Matrix.Diagonal((*size, 1)) @ origin.inverted() @ part.matrix_world
    bpy.context.view_layer.update()


def close_privacy_screen(part):
    # Retain the indexed gate's rails and posts, with a continuous inset behind
    # them where the Academy programme calls for screened WC bays.
    interior = solid('Academy inset privacy board', (9.973, 9.24, 10.027, 10.95), 3.60, 5.44,
                     part.data.materials[0], 'inset washroom privacy panel', 'student-wc')
    bpy.ops.object.select_all(action='DESELECT')
    part.select_set(True)
    interior.select_set(True)
    bpy.context.view_layer.objects.active = part
    bpy.ops.object.join()


def flush_shower_threshold(part, floor):
    # Seat the original enamel tray flush with the room's existing slab.
    # Preserve the shower frame, curtain, controls, and complete collision.
    part.data = part.data.copy()
    inverse = part.matrix_world.inverted()
    for vertex in part.data.vertices:
        pos = part.matrix_world @ vertex.co
        if pos.z < floor + .160:
            pos.z = floor + max(0, pos.z - floor) * .026
            vertex.co = inverse @ pos
    part.data.update()
    bpy.context.view_layer.update()


def fit(case, routes, zones):
    obstacles = bvh([o for o in case.scene.objects if o.type == 'MESH' and o.visible_get()
                     and not any(role in o.get('role','').lower() for role in ('floor', 'terrain', 'route support'))])
    installed = {}
    route_samples = {}
    for route, positions in routes.items():
        floor = positions[0][1]
        horizontal = [(x, z) for x, _, z in positions]
        route_samples.setdefault(floor, []).extend(route_points({route: horizontal}))
    furniture = list(FIXTURES)
    for index, (x, z) in enumerate(STUDY_STATIONS, 1):
        furniture.extend((('study', f'study station {index} desk', DESK, x, z, 0),
                          ('study', f'study station {index} chair', CHAIR, x, z + .74, pi)))
    for room, name, asset, x, z, yaw in furniture:
        zone = zones[room]
        y = zone['y']
        base_scale = .64 if name == 'student toilet privacy screen' else 1
        part_list, data = case.fit(asset, name, room, x, y, z, yaw=yaw, scale=base_scale)
        part, = part_list
        part.name = 'Academy ' + name
        part['role'] = 'supported Academy residential or study furnishing'
        part['placement_id'] = f'ACADEMY:{room}:{name.replace(" ", "-")}'
        size = None
        if name == 'student toilet privacy screen':
            size = (1 / base_scale, 1, 1.43 / base_scale)
        if asset == SHOWER:
            size = (1.21, 1, 1)
        if size:
            adjust(part, x, y, z, size)
            data['installed_xyz_scale'] = size
            data['bounds'] = bounds([part])
        if name == 'student toilet privacy screen':
            close_privacy_screen(part)
            data['fitting_detail'] = 'continuous inset privacy board between retained posts'
        elif asset == SHOWER:
            flush_shower_threshold(part, y)
            data['fitting_detail'] = 'flush enamel entry at the unchanged slab'
        data['bounds'] = bounds([part])
        lo, hi = data['bounds']
        for px in (lo[0] + .016, hi[0] - .016):
            for pz in (lo[2] + .016, hi[2] - .016):
                bearing, normal, _, _ = case.support_surfaces.ray_cast(point(px, y + .032, pz), DOWN, .08)
                assert bearing is not None and abs(bearing.z - y) < .004 and normal.z > .98, (name, px, pz, bearing)
        x0, z0, x1, z1 = zone['bounds']
        assert lo[0] > x0 + .10 and hi[0] < x1 - .10 and lo[2] > z0 + .10 and hi[2] < z1 - .10, (name, lo, hi)
        assert not obstacles.overlap(bvh([part])), name
        for other in installed.values():
            a, b = other['bounds']
            if other['room'] == room:
                assert not (lo[0] < b[0] and hi[0] > a[0] and lo[2] < b[2] and hi[2] > a[2]), (name, other['node'])
        gap, closest = min(
            (hypot(max(lo[0] - u, 0, u - hi[0]), max(lo[2] - v, 0, v - hi[2])), label)
            for label, u, v in route_samples[y]
        )
        assert gap >= .35, (name, closest, round(gap, 4))
        installed[name] = dict(node=part.name, room=room, owner=zone['owner'], at=(x, y, z),
                               route_clearance_m=round(gap, 6), nearest_route=closest, **data)
    return installed


def working_faces(exported, installed, check):
    result = []
    for name, feature, (x, z), (dx, dz), level_y, token in check:
        record = installed[name]
        model = exported[record['node']]
        y = record['at'][1]
        inward = point(-dx, 0, -dz)
        hit, normal, face, distance = bvh([model]).ray_cast(point(x, y + level_y, z), inward, 1.42)
        assert hit is not None, (name, feature)
        material = model.data.materials[model.data.polygons[face].material_index].name
        assert token in material.lower() and normal.dot(-inward) > .20, (name, feature, material)
        result.append(dict(name=name, feature=feature, room=record['room'], mesh=model.name, stance=(x, y, z),
                           facing_xz=(dx, dz), hit=world(hit), material=material, reach_m=round(distance, 6)))
    return result


def sleeping_and_study(exported, installed):
    positions = []
    for name, x in (('dormitory west bunk', 35.30), ('dormitory east bunk', 38.70)):
        part = exported[installed[name]['node']]
        surface = bvh([part])
        for height in (.635, 1.695):
            for offset in (-.27, 0, .27):
                hit, normal, face, _ = surface.ray_cast(point(x + offset, 3.6 + height + .09, 7.35), DOWN, .16)
                assert hit is not None and abs(hit.z - (3.6 + height)) < .0015 and normal.z > .98, (name, height, offset, world(hit) if hit is not None else None, normal)
                assert 'canvas' in part.data.materials[part.data.polygons[face].material_index].name.lower()
            positions.append((name, x, 3.6 + height, 7.35))
    orientations = []
    for index, (x, z) in enumerate(STUDY_STATIONS, 1):
        model = exported[installed[f'study station {index} chair']['node']]
        verts = [world(model.matrix_world @ vertex.co) for vertex in model.data.vertices]
        chair_seat = [v[2] for v in verts if .49 <= v[1] - 3.6 <= .55]
        chair_back = [v[2] for v in verts if v[1] - 3.6 >= .79]
        assert min(chair_back) >= z + .88 and min(chair_seat) < z + .62, (index, min(chair_back), min(chair_seat))
        desk = bvh([exported[installed[f'study station {index} desk']['node']]])
        top, normal, _, _ = desk.ray_cast(point(x, 4.45, z), DOWN, .25)
        assert top is not None and abs(top.z - 4.34) < .001 and normal.z > .98
        orientations.append((index, x, z, (0, -1), top.z))
    return positions, orientations


def build(base, output):
    assert base != output
    source = {ext: base / f'{STEM}.{ext}' for ext in ('blend', 'glb', 'hcs2')}
    baseline = json.loads((base / 'placements.json').read_bytes())
    for path in source.values():
        assert digest(path) == baseline['output_sha256'][path.name], path
    lecture = json.loads((LECTURE / 'placements.json').read_bytes())
    layout = json.loads((SOURCE / 'authored-layout.json').read_bytes())
    zones = {zone['id']: zone for zone in layout['zones'] if zone['id'] in ROOMS}
    assert set(zones) == set(ROOMS) and all(zone['player_access'] == 'OPEN_SEARCH' for zone in zones.values())
    route_book = routes(layout, FACES, {room: zone['y'] for room, zone in zones.items()})
    bpy.ops.wm.open_mainfile(filepath=str(source['blend']))
    bpy.context.preferences.filepaths.save_version = 0
    case = Case()
    installed = fit(case, route_book, zones)
    output.mkdir(parents=True, exist_ok=True)
    final = {ext: output / p.name for ext, p in source.items()}
    with TemporaryDirectory(dir=output.parent, prefix='academy-room-fragment-') as staging:
        fragment = Path(staging) / 'academy-residential.glb'
        export(fragment, case.built)
        glb_append = append(source['glb'], fragment, final['glb'], reuse_embedded_images=True)
    old = split_native(source['hcs2'])
    added = native_write(source['hcs2'], final['hcs2'], set(), case.built,
                         open_components={obj.name for obj in case.built}, mesh_records=contact_parts)
    after = split_native(final['hcs2'])
    assert after[:len(old)] == old and len(after) == len(old) + len(added)
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(final['blend']), compress=True)
    exported = import_scene(final['glb'])
    for name, triangles in added:
        assert match_geometry([v for v, _ in triangles], [v for v, _ in contact_triangles(exported[name])]), name
    assert measure_orientations(exported, lecture['placements']) == lecture['station_orientations']
    fronts = working_faces(exported, installed, FACES)
    sleep, study = sleeping_and_study(exported, installed)
    files = [final['glb'], final['hcs2']]
    for name in ('runtime-input.tsv', 'door-schedule.tsv', 'electrical-schedule.tsv'):
        data = base / name
        assert digest(data) == baseline['output_sha256'][name], data
        target = output / name
        target.write_bytes(data.read_bytes())
        files.append(target)
    table(output / 'source-hashes.tsv', [(file.name, digest(file)) for file in files])
    probes = [('ROUTE', label, *p) for label, route in route_book.items() for p in route]
    probes += [('FACE', row['name'], row['feature'], row['room'], *row['stance'], *row['facing_xz'], *row['hit']) for row in fronts]
    table(output / 'runtime-probes.tsv', probes)
    report = dict(rooms=ROOMS, baseline={p.name: digest(p) for p in source.values()}, runtime_glb_append=glb_append,
        retained_collision_records=len(old), appended_collision_records=len(added),
        output_sha256={file.name: digest(file) for file in (*files, final['blend'])}, placements=installed,
        working_faces=fronts, beds=sleep, station_orientation=study, routes=route_book)
    (output / 'placements.json').write_text(json.dumps(report, indent=2) + '\n', encoding='utf-8', newline='\n')
    print(f'PASS {len(ROOMS)} rooms, {len(installed)} furnishings, {len(fronts)} working faces, {len(sleep)} beds')


if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('--base', type=Path, default=BASE)
    cli.add_argument('--output', type=Path, default=OUTPUT)
    args = cli.parse_args(sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else [])
    build(args.base.resolve(), args.output.resolve())
