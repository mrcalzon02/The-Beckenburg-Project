"""Fit working office and maintenance furniture to Blackwater's signed native scene."""

import argparse
import json
from math import hypot, pi
from pathlib import Path
import shutil
import sys
from tempfile import TemporaryDirectory

import bpy
from mathutils import Matrix

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
from append_static_glb import append
from build_circulation_construction import native_write
from build_college_electrical import bounds, point, world
from build_college_grounds import import_scene
from build_mine_case import DOWN
from build_parish_vestry_fit import collision_records
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from review_roster_macroterrain import records, sha
from verify_college_services import bvh, match_geometry


REBUILD = ROOT / 'development/levels/rebuild'
BASE = REBUILD / 'dam-ventilation-pass/wld-09'
SIGNED = REBUILD / 'dam-named-pass/source-hashes.tsv'
OUTPUT = ROOT / 'build/blackwater-functional-furnishings/candidate'
BASE_STEM = 'dam-with-ventilation'
STEM = 'blackwater-functional-furnishings'
SCHEDULES = ('runtime-input.tsv', 'door-schedule.tsv', 'electrical-schedule.tsv', 'blackwater.water')
ASSET_INDEX = ROOT / 'development/assets/asset-library-index.json'
FURNITURE = (
    ('office writing desk', 'level_student_desk', 'office', (21.30, 0, 24.40), 0, (0, 1)),
    ('office worker chair', 'chair_mp_5', 'office', (21.30, 0, 25.12), pi, (0, -1)),
    ('workshop spare shelving', 'level_blockout_storage_shelf', 'workshop', (37, -6, 57.60), pi / 2, (1, 0)),
    ('workshop repair toolbox', 'level_blockout_rail_trackside_toolbox', 'workshop', (37.15, -6.045, 59.50), -pi / 2, (1, 0)),
)
FLOORS = {'office': 'Floor office', 'workshop': 'WLD-09 restored workshop full floor region0'}


def indexed_asset(asset):
    directory = 'development/levels/primitive-props-v1/models' if asset.startswith('level_blockout_') else 'assets/runtime/models'
    return f'{directory}/{asset}.glb'


def corners(objects):
    return [world(obj.matrix_world @ vertex.co) for obj in objects for vertex in obj.data.vertices]


def intersects(box, other):
    return all(lo <= end + .0001 and hi >= start - .0001 for lo, hi, start, end in zip(*box, *other))


def fit(architecture):
    scene = bpy.context.scene
    source = json.loads(ASSET_INDEX.read_bytes())
    index = {record['path']: record for records in source.values() if isinstance(records, list)
             for record in records if isinstance(record, dict) and 'path' in record and 'id' in record}
    retained = [obj for obj in scene.objects if obj.type == 'MESH' and obj.visible_get()]
    obstacles = [(obj, bounds([obj])) for obj in retained]
    all_parts, receipt = [], []
    groups = {}

    def place(label, asset, room, xyz, yaw, front, support, floor):
        key = indexed_asset(asset)
        asset_file = ROOT / key
        assert index[key]['id'] == asset and index[key]['sha256'] == sha(asset_file), key
        prior = set(scene.objects)
        bpy.ops.import_scene.gltf(filepath=str(asset_file))
        new = sorted(set(scene.objects) - prior, key=lambda part: part.name)
        pose = Matrix.Translation(point(*xyz)) @ Matrix.Rotation(yaw, 4, 'Z')
        installed = []
        for part in new:
            if part.type != 'MESH':
                continue
            obj = bpy.data.objects.new(f'Blackwater {label} {len(installed) + 1:02d}', part.data)
            scene.collection.objects.link(obj)
            obj.matrix_world = pose @ part.matrix_world
            obj['zone'], obj['role'], obj['source_asset'] = room, 'supported Blackwater furnishing', asset
            installed.append(obj)
        for part in new:
            bpy.data.objects.remove(part, do_unlink=True)
        assert installed, key
        bpy.context.view_layer.update()

        vertices = corners(installed)
        box = bounds(installed)
        assert abs(box[0][1] - floor) <= .001, (label, box, floor)
        floor_hits = {(x, z) for x, y, z in vertices if abs(y - box[0][1]) <= .0001}
        backing = bvh([support])
        for x, z in floor_hits:
            hit, normal, _, _ = backing.ray_cast(point(x, floor + .055, z), DOWN, .075)
            assert hit is not None and normal.z > .98 and abs(world(hit)[1] - floor) <= .0015, (label, x, z, hit)
        shape = bvh(installed)
        overlap = [obj.name for obj, other in obstacles if obj != support and intersects(box, other)
                   and shape.overlap(bvh([obj]))]
        assert not overlap, (label, overlap)
        lo, hi = box
        x0, z0, x1, z1 = architecture[room]
        assert x0 + .1 < lo[0] < hi[0] < x1 - .1 and z0 + .1 < lo[2] < hi[2] < z1 - .1, (room, box)
        all_parts.extend(installed)
        obstacles.extend((part, bounds([part])) for part in installed)
        groups[label] = installed
        receipt.append(dict(label=label, source=key, source_sha256=sha(asset_file), parts=[obj.name for obj in installed],
                            room=room, source_pivot_world_xyz=xyz, yaw_radians=yaw, working_front_xz=front,
                            support=support.name, bearing_vertices=len(floor_hits), bounds=box))

    for label, asset, room, xyz, yaw, front in FURNITURE:
        place(label, asset, room, xyz, yaw, front, scene.objects[FLOORS[room]], -6 if room == 'workshop' else 0)
    desk, = groups['office writing desk']
    x, z = 21.30, 24.44
    contact, normal, _, _ = bvh([desk]).ray_cast(point(x, 1.2, z), DOWN, .6)
    assert contact is not None and abs(contact.z - .740) < .001 and normal.z > .98
    top = world(contact)[1]
    place('office shift ledger and papers', 'level_lived_desk_clutter_worn', 'office', (x, top + .0007, z), 0, (0, 1), desk, top)
    shelf, = groups['workshop spare shelving']
    x, z = 37.0, 57.21
    contact, normal, _, _ = bvh([shelf]).ray_cast(point(x, -5.39, z), DOWN, .50)
    assert contact is not None and abs(contact.z + 5.8225) < .001 and normal.z > .98
    top = world(contact)[1]
    place('workshop spare stock crate', 'wooden_crate_1', 'workshop', (x, top + .0007, z), pi / 2, None, shelf, top)
    return all_parts, receipt


def measure_working_faces(scene, fittings):
    placed = {fit['label']: fit for fit in fittings}

    def objects(label):
        return [scene[name] for name in placed[label]['parts']]

    desk = bvh(objects('office writing desk'))
    chair = corners(objects('office worker chair'))
    back = [z for _, y, z in chair if y > .92]
    seat = [z for _, y, z in chair if .49 < y < .54]
    assert min(back) > 25.27 and min(seat) < 24.90, (min(back), min(seat))
    # The long front of the installed desk is open at knees. Its apron is
    # independently found at the far edge, just past the working depth.
    panel, _, _, _ = desk.ray_cast(point(21.30, .62, 25.12), point(0, 0, -1), 1.12)
    assert panel is not None and 24.13 < world(panel)[2] < 24.18, panel
    edge, _, _, _ = desk.ray_cast(point(21.30, .72, 25.12), point(0, 0, -1), .55)
    assert edge is not None and abs(world(edge)[2] - 24.725) < .003, edge
    chair_pivot = placed['office worker chair']['source_pivot_world_xyz']
    ledger_pivot = placed['office shift ledger and papers']['source_pivot_world_xyz']
    reach = round(hypot(chair_pivot[0] - ledger_pivot[0], chair_pivot[2] - ledger_pivot[2]), 4)
    assert .60 < reach < .71

    shelf = bvh(objects('workshop spare shelving'))
    shelf_bays = []
    for y in (-4.1, -4.70, -5.30):
        hit, normal, _, _ = shelf.ray_cast(point(37.18, y, 57.60), DOWN, .74)
        if hit is not None and normal.z > .98:
            shelf_bays.append(world(hit)[1])
    assert len(set(shelf_bays)) == 3, shelf_bays
    for low, high in zip(sorted(shelf_bays), sorted(shelf_bays)[1:]):
        y = (low + high) / 2
        assert shelf.ray_cast(point(38.25, y, 57.60), point(-1, 0, 0), 1.4)[0] is None, y

    toolbox = bvh(objects('workshop repair toolbox'))
    pull, _, _, _ = toolbox.ray_cast(point(38.25, -5.53, 59.50), point(-1, 0, 0), 1.08)
    assert pull is not None and abs(world(pull)[0] - 37.51) < .003, pull
    return dict(chair_back_min_z_m=min(back), chair_nose_z_m=min(seat), desk_rear_apron=world(panel),
                desk_near_work_edge=world(edge), seated_horizontal_ledger_reach_m=reach,
                workshop_open_shelf_heights_m=sorted(shelf_bays), workshop_toolbox_latch=world(pull))


def build(output):
    assert output != BASE, 'The named source needs a separate output directory'
    before = dict(row.split('\t') for row in SIGNED.read_text(encoding='utf-8').splitlines())
    assert set(before) == {BASE_STEM+'.glb', BASE_STEM+'.hcs2', *SCHEDULES}
    assert all(sha(BASE / name) == digest for name, digest in before.items())
    editable = BASE / (BASE_STEM + '.blend')
    authority = json.loads((BASE/'construction.json').read_bytes())
    assert sha(editable) == authority['blend_sha256']
    room_bounds = {}
    for line in (BASE/'runtime-input.tsv').read_text(encoding='utf-8').splitlines():
        row = line.split('\t')
        if row[0] == 'ROOM' and row[1] in FLOORS:
            room_bounds[row[1]] = tuple(map(float,row[3:7]))
    assert room_bounds == {'office': (8,22,26,34), 'workshop': (36,48,54,62)}

    bpy.ops.wm.open_mainfile(filepath=str(editable))
    bpy.context.preferences.filepaths.save_version = 0
    built, fits = fit(room_bounds)
    output.mkdir(parents=True, exist_ok=True)
    model, collision, blend = (output / (STEM + ext) for ext in ('.glb','.hcs2','.blend'))
    with TemporaryDirectory(dir=output, prefix='furnishings-') as temporary:
        fragment = Path(temporary)/'fitted.glb'
        export(fragment,built)
        visual = append(BASE/(BASE_STEM+'.glb'),fragment,model,reuse_embedded_images=True)
    assert model.stat().st_size < 16_000_000, 'Native scene exceeds the runtime GLB budget'
    original = BASE/(BASE_STEM+'.hcs2')
    prior = split_native(original)
    added = native_write(original,collision,set(),built,open_components={part.name for part in built},mesh_records=collision_records)
    omitted_degenerate_faces = sum(len(records(part)) for part in built) - sum(len(faces) for _, faces in added)
    reopened = split_native(collision)
    assert reopened[:len(prior)] == prior and len(reopened) == len(prior) + len(added)
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(blend),compress=True)
    exported = import_scene(model)
    for name, faces in added:
        assert match_geometry([tri for tri,_ in faces],[tri for tri,_ in collision_records(exported[name])]), name
    measured = measure_working_faces(exported,fits)

    for name in SCHEDULES:
        shutil.copyfile(BASE/name,output/name)
        assert sha(output/name) == before[name]
    signed = {name: sha(output/name) for name in (model.name,collision.name,*SCHEDULES)}
    (output/'source-hashes.tsv').write_text(''.join(f'{name}\t{digest}\n' for name,digest in signed.items()),
                                          encoding='utf-8', newline='\n')
    proof = dict(source=before, source_editable_sha256=sha(editable), fitted=signed, editable_sha256=sha(blend),
                 original_glb=visual, retained_physics=len(prior), added_physics=len(added),
                 model_bytes=model.stat().st_size, omitted_degenerate_collision_faces=omitted_degenerate_faces,
                 placements=fits, working_faces=measured)
    (output/'construction.json').write_text(json.dumps(proof,indent=2)+'\n',encoding='utf-8',newline='\n')
    print(f'PASS {len(fits)} supported Blackwater furnishings, actual working faces and {len(prior)} retained native components')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output',type=Path,default=OUTPUT)
    args = parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
    build(args.output.resolve())
