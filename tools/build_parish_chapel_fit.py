"""Fit the Parish side chapel and correct the retained nave pew."""

import argparse
import json
import math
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
BASE = REBUILD / 'parish-vestry-fit-pass'
SOURCE = REBUILD / 'native-foyer-door-pass/church'
NAMED = REBUILD / 'parish-runtime-review'
OUT = REBUILD / 'parish-chapel-fit-pass'
STEM = 'parish-chapel-fit'
OLD_STEM = 'parish-vestry-fit'
OLD_PEW = 'level_blockout_pew.001'
LINKS = {'L08', 'L11', 'L12', 'L13', 'L16', 'L17', 'L31', 'L32'}

# Both chapel pews and the retained replacement face -Z because the archive
# model backrest is on +Z. The chapel altar's +Z accents face the seats.
# The votive asset has candle rows offset toward +Z, which must face west.
FITTINGS = (
    ('nave chancel pew', 'level_blockout_pew', 'nave', 'Replace reversed pew with a clear chancel view', 24, 16.70, 0),
    ('altar', 'level_blockout_stone_altar', 'chapel', 'Quiet chapel focal point', 32.35, 15, 0),
    ('north pew', 'level_blockout_pew', 'chapel', 'Seating facing the chapel altar', 32.35, 17.05, 0),
    ('south pew', 'level_blockout_pew', 'chapel', 'Seating facing the chapel altar', 32.35, 18.30, 0),
    ('votive stand', 'level_blockout_votive_candle_stand', 'chapel', 'Aisle-facing votive candle trays', 32.83, 23.80, -math.pi/2),
)

ACCESS = {
    'nave-pew-access': ((25.39, 0, 16.13), (24, 0, 16.13), (22.62, 0, 16.13)),
    'nave-east-aisle': ((25.39, 0, 12.58), (25.39, 0, 25.35)),
    'nave-west-aisle': ((18.61, 0, 12.58), (18.61, 0, 25.35)),
    'chapel-altar-access': ((30, 0, 20), (30.7, 0, 16), (32.35, 0, 16)),
    'chapel-north-pew-access': ((30.85, 0, 16.49), (32.35, 0, 16.49), (33.55, 0, 16.49)),
    'chapel-south-pew-access': ((30.85, 0, 17.74), (32.35, 0, 17.74), (33.55, 0, 17.74)),
    'chapel-votive-access': ((30, 0, 20), (31.6, 0, 22.40), (31.85, 0, 23.80)),
}


def table(path, rows):
    path.write_text(''.join('\t'.join(map(str, row))+'\n' for row in rows), encoding='utf-8', newline='\n')


def verify_source():
    previous = json.loads((BASE / 'construction.json').read_bytes())
    identities = dict(row.split('\t') for row in (BASE / 'source-hashes.tsv').read_text().splitlines())
    for name, expected in identities.items():
        actual = (NAMED if name.endswith('.tsv') else BASE) / name
        assert digest(actual) == expected, actual
    source_blend = BASE / (OLD_STEM + '.blend')
    assert digest(source_blend) == previous['fitted_blend_sha256'], source_blend
    layout = SOURCE / 'authored-layout.json'
    assert digest(layout) == previous['authored_layout_sha256'], layout
    return source_blend, layout, identities


def fit(source_blend):
    bpy.ops.wm.open_mainfile(filepath=str(source_blend))
    bpy.context.preferences.filepaths.save_version = 0
    old = bpy.data.objects[OLD_PEW]
    assert old['placement_id'] == 'CHURCH:nave:0:0' and old['asset'] == 'level_blockout_pew'
    bpy.data.objects.remove(old, do_unlink=True)
    scene = Case()
    obstacles = [obj for obj in scene.scene.objects if obj.type == 'MESH' and not any(
        token in obj.get('role', '').lower() for token in ('floor', 'terrain', 'route support'))]
    placement = []
    for name, asset, room, function, x, z, yaw in FITTINGS:
        parts, proof = scene.fit(asset, name, room, x, 0, z, yaw=yaw)
        shape = bvh(parts)
        assert not bvh(obstacles).overlap(shape), (name, [obj.name for obj in obstacles if bvh([obj]).overlap(shape)])
        for obj in parts:
            obj.name = 'Parish chapel fit ' + obj.name.removeprefix('Mine case ')
            obj['role'] = 'supported Parish chapel or nave furnishing'
        obstacles.extend(parts)
        placement.append(dict(name=name, function=function, room=room, location=[x, 0, z], **proof))
    return scene.built, placement


def build(output):
    source_blend, layout, original = verify_source()
    output.mkdir(parents=True, exist_ok=True)
    built, placements = fit(source_blend)
    export_paths = [output / (STEM + extension) for extension in ('.blend', '.glb', '.hcs2')]
    blend, model, physics = export_paths
    with TemporaryDirectory(dir=ROOT / 'build', prefix='parish-chapel-') as temporary:
        fragment = Path(temporary) / 'fittings.glb'
        export(fragment, built)
        visual = append(BASE / (OLD_STEM + '.glb'), fragment, model, remove_mesh_names=(OLD_PEW,))
    original_native = split_native(BASE / (OLD_STEM + '.hcs2'))
    retained = [part for part in original_native if part[0].split(':', 1)[-1] != OLD_PEW]
    assert len(retained) == len(original_native) - 1
    additions = native_write(BASE / (OLD_STEM + '.hcs2'), physics, {OLD_PEW}, built,
        open_components={obj.name for obj in built}, mesh_records=collision_records)
    final = split_native(physics)
    assert final[:len(retained)] == retained and len(final) == len(retained) + len(additions)
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(blend), compress=True)
    imported = import_scene(model)
    for name, triangles in additions:
        assert match_geometry([v for v, _ in triangles], [v for v, _ in collision_records(imported[name])]), name

    shared = {name: identity for name, identity in original.items() if name.endswith('.tsv')}
    identities = {p.name: digest(p) for p in (model, physics)} | shared
    table(output / 'source-hashes.tsv', identities.items())
    authored = {link['id']: link['points'] for link in json.loads(layout.read_bytes())['links'] if link['id'] in LINKS}
    assert authored.keys() == LINKS
    routes = authored | ACCESS
    table(output / 'routes.tsv', ((ident, *(n for point in points for n in point)) for ident, points in routes.items()))
    proof = dict(state='mounted_review_pending', previous_packet=BASE.relative_to(ROOT).as_posix(), baseline_hashes=original,
        authored_layout_sha256=digest(layout), fitted_identities=identities, fitted_blend_sha256=digest(blend),
        removed_reversed_pew=OLD_PEW, retained_native_records=len(retained), original_glb=visual,
        added_native_components=[name for name, _ in additions], placements=placements,
        legacy_route_ids=list(authored), routes_sha256=digest(output/'routes.tsv'))
    (output / 'construction.json').write_text(json.dumps(proof, indent=2)+'\n', encoding='utf-8', newline='\n')
    print(f'PASS {len(placements)} fittings; preserved {len(retained)} native records from the vestry source')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, default=OUT)
    build(parser.parse_args(sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else []).output)
