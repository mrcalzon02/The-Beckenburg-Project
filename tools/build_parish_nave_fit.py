"""Build the cumulative nave seating and widened chancel opening for review."""

import argparse
import json
from pathlib import Path
import sys
from tempfile import TemporaryDirectory

import bpy

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
from append_static_glb import append
from build_circulation_construction import native_write
from build_college_grounds import import_scene
from build_mine_case import Case
from build_parish_vestry_fit import collision_records, digest
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from verify_college_services import bvh, match_geometry


REBUILD = ROOT / 'development/levels/rebuild'
BASE = REBUILD / 'parish-chapel-fit-pass'
SOURCE = REBUILD / 'native-foyer-door-pass/church'
NAMED = REBUILD / 'parish-runtime-review'
OUT = REBUILD / 'parish-nave-fit-pass'
STEM, OLD = 'parish-nave-fit', 'parish-chapel-fit'
OLD_ALTAR = 'level_blockout_stone_altar.001'
OLD_PEW = 'Parish chapel fit nave chancel pew 01'
INTERFACE = ('Wall nave N', 'Wall nave N.001', 'Header nave N', 'Wall chancel S',
             'Wall chancel S.001', 'Header chancel S')
OPENING = (20, 24, 0, 2.45, 11.92, 12.08)
BACK = 1.18
ALTAR_TARGET = (22, 1.52, 7.25)
NORTH_ROWS = (13.10, 14.30, 15.50, 16.70, 17.90)
BANKS = {'west': (20, NORTH_ROWS + (23.50, 24.72), 18.61, 21.38),
         'east': (24, NORTH_ROWS + (22.27, 23.49), 25.39, 22.62)}
EXTERIOR = {'L02', 'L17', 'L18'}


def verified_base():
    previous = json.loads((BASE / 'construction.json').read_bytes())
    identities = dict(line.split('\t') for line in (BASE / 'source-hashes.tsv').read_text().splitlines())
    for name, expected in identities.items():
        path = (NAMED if name.endswith('.tsv') else BASE) / name
        assert digest(path) == expected, path
    blend = BASE / (OLD + '.blend')
    layout = SOURCE / 'authored-layout.json'
    assert digest(blend) == previous['fitted_blend_sha256'] and digest(layout) == previous['authored_layout_sha256']
    return blend, layout, identities


def table(path, rows):
    path.write_text(''.join('\t'.join(map(str, row))+'\n' for row in rows), encoding='utf-8', newline='\n')


def shape_pew(obj, center, short):
    obj.data = obj.data.copy()
    local = obj.matrix_world.inverted()
    for vertex in obj.data.vertices:
        point = obj.matrix_world @ vertex.co
        if short:
            point.x = center + (point.x-center)*.75
        # Keep the furniture seat top and legs at their original datums.
        if point.z > .5651:
            point.z = .565 + (point.z-.565)*(BACK-.565)/(1.305-.565)
        vertex.co = local @ point
    obj.data.update()


def fit(blend):
    bpy.ops.wm.open_mainfile(filepath=str(blend))
    bpy.context.preferences.filepaths.save_version = 0
    removed = set(INTERFACE) | {OLD_ALTAR, OLD_PEW}
    finish = bpy.data.objects[INTERFACE[0]].data.materials[0]
    for name in removed:
        bpy.data.objects.remove(bpy.data.objects[name], do_unlink=True)
    scene = Case()
    obstacles = [obj for obj in scene.scene.objects if obj.type == 'MESH' and not any(
        cause in obj.get('role', '').lower() for cause in ('floor', 'terrain', 'route support'))]

    x0, x1, sill, header, z0, z1 = OPENING
    wall = []
    # The two previous wall sets occupy the same slab. Rebuild their exact
    # exterior union around the wider aperture, with no overlap between solids.
    for label, box, low in [('west jamb', (18, z0, x0, z1), sill), ('east jamb', (x1, z0, 26, z1), sill),
                            ('lintel', (x0, z0, x1, z1), header)]:
        obj = scene.box(label, box, low, 6, finish, 'chancel interface', 'nave')
        obj.name = 'Parish nave fit ' + label
        wall.append(obj)

    def place(asset, name, room, x, z, short=False):
        parts, identity = scene.fit(asset, name, room, x, 0, z)
        for obj in parts:
            obj.name = 'Parish nave fit ' + obj.name.removeprefix('Mine case ')
            obj['role'] = 'supported Parish nave furnishing'
            if asset == 'level_blockout_pew':
                shape_pew(obj, x, short)
        assert not bvh(obstacles).overlap(bvh(parts)), name
        obstacles.extend(parts)
        return parts[0].name, identity['sha256']

    altar, altar_hash = place('level_blockout_stone_altar', 'centered altar', 'chancel', 22, 7.25)
    seating, placements, access = [], [], []
    for bank, (x, rows, outer, inner) in BANKS.items():
        access.append((bank+'-wall-aisle', ((outer, 0, 12.58), (outer, 0, 25.35))))
        for number, z in enumerate(rows, 1):
            short = number == 1
            name, source_hash = place('level_blockout_pew', f'{bank} pew {number:02d}', 'nave', x, z, short)
            offsets = (-.28, .28) if short else (-.50, 0, .50)
            seating.extend((name, x+offset, z-.03) for offset in offsets)
            access.append((f'{bank}-pew-{number:02d}', ((outer, 0, z-.55), (x, 0, z-.55), (inner, 0, z-.55))))
            placements.append(dict(component=name, source_asset='level_blockout_pew', source_sha256=source_hash,
                location=[x, 0, z], front_axis='-Z', seat_positions=len(offsets), width_scale=.75 if short else 1,
                original_seat_top_metres=.565, back_top_metres=BACK))
    assert len(seating) == 40
    for x in (x0+.32, 22, x1-.32):
        access.append((f'chancel-portal-{x:.2f}', ((x, 0, 12.51), (x, 0, 11.36))))
    access.append(('chancel-front-cross-aisle', ((x0+.32, 0, 12.51), (x1-.32, 0, 12.51))))
    altar_details = dict(component=altar, source_asset='level_blockout_stone_altar', source_sha256=altar_hash,
                          location=[22, 0, 7.25], sight_target=ALTAR_TARGET)
    return scene.built, wall, removed, seating, placements, altar_details, access


def guides(layout, access):
    rows = []
    for line in (BASE / 'routes.tsv').read_text().splitlines():
        name, *points = line.split('\t')
        if name not in EXTERIOR and (name.startswith('L') or name.startswith('chapel-')):
            rows.append(('continuity', name, *points))
    for link in json.loads(layout.read_bytes())['links']:
        name = link['id']
        if name in EXTERIOR | {'L03', 'L04'}:
            rows.append(('exterior' if name in EXTERIOR else 'continuity', name, *(v for point in link['points'] for v in point)))
    rows.extend(('access', name, *(v for point in points for v in point)) for name, points in access)
    return rows


def build(output):
    blend_source, layout, baseline = verified_base()
    output.mkdir(parents=True, exist_ok=True)
    built, wall, removed, seats, placements, altar, access = fit(blend_source)
    blend, model, physics = [output / (STEM + extension) for extension in ('.blend', '.glb', '.hcs2')]
    with TemporaryDirectory(dir=ROOT / 'build', prefix='parish-nave-') as temporary:
        fragment = Path(temporary) / 'fit.glb'
        export(fragment, built)
        preserved = append(BASE / (OLD + '.glb'), fragment, model, remove_mesh_names=tuple(sorted(removed)))
    original = split_native(BASE / (OLD + '.hcs2'))
    keep = [part for part in original if part[0].split(':', 1)[-1] not in removed]
    assert len(original)-len(keep) == len(removed)
    added = native_write(BASE / (OLD + '.hcs2'), physics, removed, built,
                         open_components={obj.name for obj in built if obj not in wall}, mesh_records=collision_records)
    candidate = split_native(physics)
    assert candidate[:len(keep)] == keep and len(candidate) == len(keep)+len(added)
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(blend), compress=True)
    imported = import_scene(model)
    for name, faces in added:
        assert match_geometry([points for points, _ in faces], [points for points, _ in collision_records(imported[name])]), name

    approach = NAMED / 'runtime-input.tsv'
    old_portal = b'OPEN\t1632\t0\t4\t22\t0\t12\t2\tz\ttrail\n'
    new_portal = old_portal.replace(b'\t2\tz', b'\t4\tz')
    data = approach.read_bytes()
    assert data.count(old_portal) == 1
    runtime = output / approach.name
    runtime.write_bytes(data.replace(old_portal, new_portal))
    identities = {p.name: digest(p) for p in (model, physics, runtime)} | {
        key: baseline[key] for key in ('door-schedule.tsv', 'electrical-schedule.tsv')}
    table(output/'source-hashes.tsv', identities.items())
    table(output/'seats.tsv', seats)
    table(output/'routes.tsv', guides(layout, access))
    table(output/'altar-target.tsv', ((altar['component'], *altar['sight_target']),))
    record = dict(state='mounted_review_pending', previous_packet=BASE.relative_to(ROOT).as_posix(),
        original_glb=preserved, predecessor_hashes=baseline, authored_layout_sha256=digest(layout),
        fitted_identities=identities, editable_sha256=digest(blend), wall_opening=dict(x=[20,24], y=[0,2.45], z=[11.92,12.08]),
        portal_id=1632, removed_components=sorted(removed), retained_native_records=len(keep),
        added_native_components=[name for name, _ in added], altar=altar, seating=placements,
        review_guides_sha256={name:digest(output/name) for name in ('seats.tsv','routes.tsv','altar-target.tsv')})
    (output/'construction.json').write_text(json.dumps(record,indent=2)+'\n',encoding='utf-8',newline='\n')
    print(f'PASS {len(seats)} seat positions on {len(placements)} pews; preserved {len(keep)} retained native records')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, default=OUT)
    build(parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else []).output)
