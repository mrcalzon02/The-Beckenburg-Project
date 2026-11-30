"""Fit the measured Parish vestry with retained library furniture and equipment."""

import argparse
from hashlib import sha256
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
from build_college_electrical import point
from build_college_grounds import import_scene
from build_mine_case import Case, DOWN
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from review_roster_macroterrain import records
from verify_college_services import bvh, match_geometry

REBUILD = ROOT / 'development/levels/rebuild'
SOURCE = REBUILD / 'native-foyer-door-pass/church'
NAMED = REBUILD / 'parish-runtime-review'
OUT = REBUILD / 'parish-vestry-fit-pass'
FITTED_STEM = 'parish-vestry-fit'
ROUTES = {'L12', 'L13', 'L14', 'L15', 'L18'}
TABLES = ('runtime-input.tsv', 'door-schedule.tsv', 'electrical-schedule.tsv')

# Source mesh fronts are +Z for the chair and press. The installed chair
# faces west across the worktop edge, and the press faces east into the aisle.
FURNISHINGS = (
    ('linen press', 'level_lived_linen_press_worn', 'Store clean vestments and linens', 26.66, 7.2, math.pi / 2),
    ('preparation table', 'dinner_table_1', 'Lay out and mend vestments', 26.80, 11.90, math.pi / 2),
    ('mending chair', 'chair_mp_5', 'Seated work at the table', 27.69, 12.50, -math.pi / 2),
)
TIN = ('sewing tin', 'level_story_sewing_tin_worn', 'Keep hand-mending supplies together', 26.8, 11.80)
LIBRARY_HASHES = {
    'level_lived_linen_press_worn': '0423b74fbd766023dbf207e3ba7aeb51bf7282b52dc9dca020da6ada1fbc10c4',
    'dinner_table_1': '482303ac80e40371c9ffe2462a9fad6e946f66c7aebc8417b6b2c2c73400086a',
    'chair_mp_5': '21e96aeb9e78f2bebce82944595e5bd5f5e19c055232ae2f8c23c9c0480398c6',
    'level_story_sewing_tin_worn': '09d06dad997d55276ce497a95008ba60b3c322c170b2b51457110b89bb4dcb04',
}


def digest(path):
    return sha256(path.read_bytes()).hexdigest()


def collision_records(obj):
    # The press and tin contain zero-area source faces. Leave their render
    # meshes exact while enforcing the native reader's collision area limit.
    def valid(face):
        vertices, _ = face
        ax, ay, az = (vertices[i+3] - vertices[i] for i in range(3))
        bx, by, bz = (vertices[i+6] - vertices[i] for i in range(3))
        return (ay*bz-az*by)**2 + (az*bx-ax*bz)**2 + (ax*by-ay*bx)**2 >= 1e-24

    return [face for face in records(obj) if valid(face)]


def samples(routes):
    for link in routes:
        points = link['points']
        for start, end in zip(points, points[1:]):
            count = max(1, math.ceil(math.dist(start, end) / .05))
            for index in range(count + 1):
                yield link['id'], tuple(a + (b - a) * index / count for a, b in zip(start, end))


def evaluate(piece, function, location, track):
    (x0, y0, z0), (x1, y1, z1) = piece['bounds']
    margin, link = min((math.hypot(max(x0 - x, 0, x - x1), max(z0 - z, 0, z - z1)), tag)
                       for tag, (x, y, z) in track if y0 - 1.8 <= y <= y1 + .03)
    assert margin > .43, (function, link, margin)
    assert 26.10 <= x0 < x1 <= 30.90 and 6.10 <= z0 < z1 <= 13.90, (function, piece)
    return dict(function=function, location=location, nearest_route=link, centreline_clearance_metres=margin, **piece)


def fit(routes):
    case = Case()
    existing = [o for o in case.scene.objects if o.type == 'MESH']
    obstacles = [o for o in existing if not any(t in o.get('role', '').lower()
        for t in ('floor', 'terrain', 'route support'))]
    track = list(samples(routes))
    placed = {}
    details = []
    for label, asset, function, x, z, yaw in FURNISHINGS:
        parts, proof = case.fit(asset, label, 'vestry', x, 0, z, yaw=yaw)
        assert not bvh(obstacles).overlap(bvh(parts)), (label, [o.name for o in obstacles if bvh([o]).overlap(bvh(parts))])
        obstacles.extend(parts)
        placed[label] = parts
        details.append(dict(name=label, **evaluate(proof, function, [x, 0, z], track)))

    label, asset, function, x, z = TIN
    support = placed['preparation table']
    hit, normal, _, _ = bvh(support).ray_cast(point(x, 1.7, z), DOWN, 1.6)
    assert hit is not None and normal.z > .99, 'Measured hands-on worktop missing'
    parts, proof = case.fit(asset, label, 'vestry', x, hit.z, z, support=support)
    assert not bvh([o for o in obstacles if o not in support]).overlap(bvh(parts)), label
    details.append(dict(name=label, **evaluate(proof, function, [x, hit.z, z], track)))
    for obj in case.built:
        obj.name = 'Parish vestry ' + obj.name.removeprefix('Mine case ')
        obj['role'] = 'fitted Parish vestry furniture and equipment'
    return case.built, details


def build(output):
    original = dict(line.split('\t') for line in (NAMED / 'source-hashes.tsv').read_text().splitlines())
    for name, identity in original.items():
        path = NAMED / name if name.endswith('.tsv') else SOURCE / name
        assert digest(path) == identity, path
    for asset, identity in LIBRARY_HASHES.items():
        assert digest(ROOT / 'assets/runtime/models' / (asset + '.glb')) == identity, asset
    construction = json.loads((SOURCE / 'construction.json').read_bytes())
    layout = SOURCE / 'authored-layout.json'
    assert digest(layout) == construction['layout_sha256']
    source_blend = SOURCE / 'fitted-approaches.blend'
    assert digest(source_blend) == construction['blend_sha256']
    routes = [l for l in json.loads(layout.read_bytes())['links'] if l['id'] in ROUTES]
    assert {r['id'] for r in routes} == ROUTES
    assert all('vestry' in (l['a'], l['b']) and l['player_access'] == 'OPEN_ROUTE' for l in routes)

    output.mkdir(parents=True, exist_ok=True)
    bpy.ops.wm.open_mainfile(filepath=str(source_blend))
    bpy.context.preferences.filepaths.save_version = 0
    built, details = fit(routes)
    blend, model, physics = (output / (FITTED_STEM + suffix) for suffix in ('.blend', '.glb', '.hcs2'))
    with TemporaryDirectory(dir=ROOT / 'build', prefix='parish-vestry-') as temporary:
        fragment = Path(temporary) / 'fittings.glb'
        export(fragment, built)
        preserved = append(SOURCE / 'fitted-approaches.glb', fragment, model)
    original_native = split_native(SOURCE / 'fitted-approaches.hcs2')
    additions = native_write(SOURCE / 'fitted-approaches.hcs2', physics, set(), built,
        open_components={o.name for o in built}, mesh_records=collision_records)
    omitted = {obj.name: len(records(obj)) - len(triangles) for obj, (_,triangles) in zip(built, additions)}
    result = split_native(physics)
    assert result[:len(original_native)] == original_native and len(result) == len(original_native) + len(additions)
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(blend), compress=True)
    imported = import_scene(model)
    for name, triangles in additions:
        assert match_geometry([t for t, _ in triangles], [t for t, _ in collision_records(imported[name])]), name

    # Both candidates use the existing schedule bytes. The fitted source has a
    # separate coherent manifest, binding only this GLB/HCS2 pair to them.
    identities = {p.name: digest(p) for p in (model, physics)} | {k: original[k] for k in TABLES}
    (output / 'source-hashes.tsv').write_text(''.join(f'{k}\t{v}\n' for k,v in identities.items()),
        encoding='utf-8', newline='\n')
    route_rows = (f"{r['id']}\t" + '\t'.join(str(v) for point in r['points'] for v in point) for r in routes)
    (output / 'vestry-routes.tsv').write_text('\n'.join(route_rows)+'\n', encoding='utf-8', newline='\n')
    proof = dict(room='vestry', status='candidate_awaiting_runtime_review', baseline_hashes=original,
        authored_layout_sha256=digest(layout), fitted_identities=identities, fitted_blend_sha256=digest(blend),
        original_native_records_preserved=len(original_native), original_glb=preserved,
        added_native_components=[name for name, _ in additions],
        zero_area_source_faces_omitted_from_collision=omitted,
        placement=details, route_links=[l['id'] for l in routes], route_guides_sha256=digest(output/'vestry-routes.tsv'))
    (output / 'construction.json').write_text(json.dumps(proof, indent=2)+'\n', encoding='utf-8', newline='\n')
    print('PASS Parish vestry placed', len(details), 'approved props and retained', len(original_native), 'native records')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, default=OUT)
    build(parser.parse_args(sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else []).output)
