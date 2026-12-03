"""Fit St. Brigid's chancel vault inside the signed east–west roof ridge."""

import argparse
import json
from math import pi
from pathlib import Path
import sys
from tempfile import TemporaryDirectory

import bpy
from mathutils import Matrix

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
from append_static_glb import append
from build_circulation_construction import native_write
from build_college_electrical import bounds, point
from build_college_grounds import import_scene
from build_deliberate_entrances import solid
from build_parish_chancel_arch import table, verified_base
from build_parish_vault import extrude_profile, ribbon
from build_parish_vestry_fit import collision_records, digest
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from verify_college_services import bvh, match_geometry


BASE = ROOT / 'development/levels/rebuild/parish-architecture-pass'
OUTPUT = ROOT / 'build/parish-chancel-vault-audit/candidate'
STEM = 'parish-chancel-vault'
CAP = 'Ceiling cap chancel'
ROOF = ('chancel roof north', 'chancel roof south')
SPRING_Z = (6.06, 11.94)
SPRING, CROWN, THICKNESS = 4.81, 6.70, .14
RIBS = (19.10, 22.00, 24.90)
MINIMUM_ROOF_GAP = .10


def section():
    # The roof ridge runs along X. Span the shorter Z direction, easing the
    # two cheeks into the eaves while leaving a pointed meeting at the ridge.
    start, end = SPRING_Z
    profile = []
    for index in range(25):
        z = start + (end - start) * index / 24
        rise = 1 - abs(index - 12) / 12
        profile.append((z, SPRING + (CROWN - SPRING) * rise + .26 * rise * (1 - rise)))
    return profile


def transverse(name, profile, x0, x1, finish, role):
    obj = extrude_profile(name, profile, x0, x1, finish, role)
    obj.data.transform(Matrix.Translation(point(0, 0, 18)) @ Matrix.Rotation(pi / 2, 4, 'Z'))
    obj.data.update()
    obj['zone'] = 'chancel'
    return obj


def fit():
    ceiling = bpy.data.objects[CAP]
    assert bounds([ceiling]) == [[18.0, 4.84, 6.0], [26.0, 5.0, 12.0]]
    arch = bpy.data.objects['Parish dressed chancel arch stone']
    reveal = bpy.data.objects['North chancel stone aperture reveal']
    assert bounds([arch])[1][1] == 4.72 and bounds([reveal])[1][1] == 4.58
    stone = bpy.data.materials['Parish buff limestone vault web']
    dressing = bpy.data.materials['Parish cut limestone ribs and bearings']
    profile = section()
    roof = bvh([bpy.data.objects[name] for name in ROOF])
    gaps = []
    for x in (18.06, 19.1, 21.25, 22, 23.5, 24.9, 25.94):
        for z, y in profile:
            hit, _, _, distance = roof.ray_cast(point(x, y + THICKNESS, z), point(0, 1, 0), 1)
            assert hit is not None and distance >= MINIMUM_ROOF_GAP, (x, y, z, distance)
            gaps.append(distance)

    bpy.data.objects.remove(ceiling, do_unlink=True)
    built = [transverse('Parish chancel pointed vault web', ribbon(profile, 0, THICKNESS),
                        18.05, 25.95, stone, 'closed chancel vault web')]
    for number, x in enumerate(RIBS, 1):
        built.append(transverse(f'Parish chancel transverse rib {number:02d}', ribbon(profile, .075, .03),
                                x - .09, x + .09, dressing, 'chancel transverse vault rib'))
        for side, (z0, z1), surface in (
            ('north', (6.055, 6.278), 'North chancel pointed head masonry' if number == 2 else
             f'Entrance rebuild North chancel {"west" if number == 1 else "east"} jamb'),
            ('south', (11.722, 11.945), 'Parish raised chancel arch wall' if number == 2 else
             f'Parish nave fit {"west" if number == 1 else "east"} jamb'),
        ):
            wall = bvh([bpy.data.objects[surface]])
            direction = -1 if side == 'north' else 1
            bearing = 6.28 if side == 'north' else 11.72
            for sample in (x - .09, x, x + .09):
                hit, _, _, distance = wall.ray_cast(point(sample, 4.92, bearing), point(0, 0, direction), .23)
                assert hit is not None and .19 < distance < .21, (side, x, sample, distance)
            lower = 4.75 if number == 2 else 4.62
            built.append(solid(f'Parish chancel {side} corbel {number:02d}',
                               (x - .13, z0, x + .13, z1), lower, 4.96, dressing,
                               'wall-bearing chancel vault corbel', 'chancel'))

    # All visible dressings sit over the two retained clear apertures.
    assert not bvh(built).overlap(bvh([arch, reveal])), 'Vault obscures a retained arch or window'
    return built, min(gaps), len(gaps)


def shadow_faces(obj):
    return [(vertices, 6) for vertices, _ in collision_records(obj)]


def build(base, output):
    source, editable, identities = verified_base(base)
    assert output != base, 'Choose a separate chancel output directory'
    bpy.ops.wm.open_mainfile(filepath=str(editable))
    bpy.context.preferences.filepaths.save_version = 0
    built, roof_gap, roof_samples = fit()
    output.mkdir(parents=True, exist_ok=True)
    blend, model, physics = (output / (STEM + suffix) for suffix in ('.blend', '.glb', '.hcs2'))
    with TemporaryDirectory(dir=ROOT / 'build', prefix='parish-chancel-vault-') as directory:
        fragment = Path(directory) / 'vault.glb'
        export(fragment, built)
        visual = append(base / (source + '.glb'), fragment, model,
                        remove_mesh_names=(CAP,), reuse_embedded_images=True)

    original_physics = base / (source + '.hcs2')
    before = split_native(original_physics)
    retained = [part for part in before if part[0] != '81:' + CAP]
    assert len(retained) == len(before) - 1
    added = native_write(original_physics, physics, {CAP}, built, mesh_records=shadow_faces)
    after = split_native(physics)
    assert after[:len(retained)] == retained and len(after) == len(retained) + len(added)

    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(blend), compress=True)
    reopened = import_scene(model)
    for name, faces in added:
        assert match_geometry([tri for tri, _ in faces], [tri for tri, _ in collision_records(reopened[name])]), name

    source_rows = (base / 'runtime-input.tsv').read_text(encoding='utf-8').splitlines()
    rows = [row.split('\t') for row in source_rows]
    chancel, = [row for row in rows if row[:2] == ['ROOM', 'chancel']]
    assert chancel[8] == '5'
    chancel[8] = f'{CROWN + THICKNESS:.2f}'
    runtime = output / 'runtime-input.tsv'
    table(runtime, rows)
    pane_probes = base / 'pane-probes.tsv'
    if pane_probes.is_file():
        (output / pane_probes.name).write_bytes(pane_probes.read_bytes())
    fitted = {path.name: digest(path) for path in (model, physics, runtime)} | {
        name: identities[name] for name in ('door-schedule.tsv', 'electrical-schedule.tsv')}
    table(output / 'source-hashes.tsv', fitted.items())
    proof = dict(source=identities, fitted=fitted, editable_sha256=digest(blend),
                 replaced=[CAP], original_glb=visual, retained_physics=len(retained),
                 structural=[name for name, _ in added], ridge='X at Z9', section_zy=section(),
                 rib_stations_x=RIBS, roof_probes=roof_samples, minimum_roof_gap_m=round(roof_gap, 6),
                 retained_north_window_apex_m=4.58, retained_south_arch_apex_m=4.56)
    (output / 'construction.json').write_text(json.dumps(proof, indent=2) + '\n', encoding='utf-8', newline='\n')
    print(f'PASS raised chancel vault, {roof_samples} roof probes, {roof_gap:.3f} m clearance, {len(retained)} retained components')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base', type=Path, default=BASE)
    parser.add_argument('--output', type=Path, default=OUTPUT)
    args = parser.parse_args(sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else [])
    build(args.base.resolve(), args.output.resolve())
