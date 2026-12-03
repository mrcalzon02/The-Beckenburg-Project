"""Fit a pointed side chapel vault beneath St. Brigid's signed roof."""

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
from build_college_electrical import bounds, point
from build_college_grounds import import_scene
from build_parish_chancel_arch import mesh, table, verified_base
from build_parish_vault import extrude_profile, ribbon
from build_parish_vestry_fit import collision_records, digest
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from verify_college_services import bvh, match_geometry

BASE = ROOT / 'development/levels/rebuild/parish-detail-pass'
OUTPUT = ROOT / 'build/parish-chapel-vault-audit/candidate'
STEM = 'parish-chapel-vault'
CAP = 'Ceiling cap chapel'
ROOF = ('side-chapel roof west', 'side-chapel roof east')
SPAN = (26.065, 33.935)
RANGE_Z = (14.18, 25.82)
SPRING, CROWN, THICKNESS = 3.82, 5.93, .12
STATIONS = (18.42, 21.58)
CROWN_HEIGHT = f'{CROWN + THICKNESS:.2f}'


def section():
    """Span across the roof slope and use the gables to close the ends."""
    start, end = SPAN
    result = []
    for index in range(33):
        x = start + (end - start) * index / 32
        rise = 1 - abs(index - 16) / 16
        y = SPRING + (CROWN - SPRING) * rise + .14 * rise * (1 - rise)
        result.append((x, y))
    return result


def shadow_faces(obj):
    return [(vertices, 6) for vertices, _ in collision_records(obj)]


def fit():
    ceiling = bpy.data.objects[CAP]
    assert bounds([ceiling]) == [[26, 3.84, 14], [34, 4, 26]]
    stone = bpy.data.materials['Parish buff limestone vault web']
    dressing = bpy.data.materials['Parish cut limestone ribs and bearings']
    roof = bvh([bpy.data.objects[name] for name in ROOF])
    profile = section()
    gaps = []
    for z in (14.18, 15.4, 16.65, 18.42, 20, 21.58, 23.35, 24.6, 25.82):
        for x, y in profile:
            hit, _, _, clearance = roof.ray_cast(point(x, y + THICKNESS, z), point(0, 1, 0), .6)
            assert hit is not None and clearance >= .10, (x, y, z, clearance)
            gaps.append(clearance)

    for name, z, direction in (('north', 14.31, -1), ('south', 25.69, 1)):
        return_wall = bvh([bpy.data.objects[f'side-chapel gable {name}']])
        for x, y in profile[1:-1]:
            shifted_z = z + .01 * direction
            hit, _, _, distance = return_wall.ray_cast(point(x, max(y + .04, 3.91), shifted_z),
                                                       point(0, 0, direction), .09)
            assert hit is not None and .04 < distance < .08, (name, x, y, distance)

    bpy.data.objects.remove(ceiling, do_unlink=True)
    built = [extrude_profile('Parish side chapel pointed vault web', ribbon(profile, 0, THICKNESS),
                             *RANGE_Z, stone, 'closed side chapel vault web')]
    east_wall = bvh([bpy.data.objects[f'Entrance rebuild Chapel east {name} jamb']
                     for name in ('north far', 'south near')])
    west_wall = bvh([bpy.data.objects[f'Wall chapel W{suffix}'] for suffix in ('', '.001')])
    for index, station in enumerate(STATIONS, 1):
        built.append(extrude_profile(f'Parish side chapel transverse rib {index:02d}', ribbon(profile, .115, .029),
                                     station - .085, station + .085, dressing, 'side chapel transverse vault rib'))
        for face, inward, label, wall in (
                (26.08, 1, 'west', west_wall), (33.88, -1, 'east', east_wall)):
            for z in (station - .135, station, station + .135):
                hit, _, _, distance = wall.ray_cast(point(face + inward * .34, 3.65, z),
                                                    point(-inward, 0, 0), .36)
                assert hit is not None and .33 < distance < .35, (label, z, distance)
            corbel = [(-.032, 3.44), (.09, 3.44), (.09, 3.52), (.155, 3.52),
                      (.155, 3.60), (.234, 3.60), (.234, 3.84), (-.032, 3.84)]
            contour = [(face + inward * x, y, station - .14) for x, y in corbel]
            built.append(mesh(f'Parish side chapel {label} corbel {index:02d}',
                              [(contour, (0, 0, .28))], dressing, 'bonded side chapel rib corbel'))
    for obj in built:
        obj['zone'] = 'chapel'

    for name in ('north', 'south'):
        aperture = bpy.data.objects[f'Chapel east {name} stone aperture reveal']
        assert not bvh(built).overlap(bvh([aperture])), (name, 'Vault clips a retained window')
    return built, min(gaps), len(gaps)


def build(base, output):
    source, editable, signatures = verified_base(base)
    assert base.resolve() != output.resolve()
    bpy.ops.wm.open_mainfile(filepath=str(editable))
    bpy.context.preferences.filepaths.save_version = 0
    parts, gap, samples = fit()
    output.mkdir(parents=True, exist_ok=True)
    blend, model, physics = (output / (STEM + ext) for ext in ('.blend', '.glb', '.hcs2'))
    with TemporaryDirectory(dir=output.parent, prefix='vault-fragment-') as scratch:
        fragment = Path(scratch) / 'chapel-vault.glb'
        export(fragment, parts)
        visual = append(base / (source + '.glb'), fragment, model, remove_mesh_names=(CAP,), reuse_embedded_images=True)
    source_physics = base / (source + '.hcs2')
    before = split_native(source_physics)
    retained = [part for part in before if part[0] != '91:' + CAP]
    assert len(retained) == len(before) - 1
    added = native_write(source_physics, physics, {CAP}, parts, mesh_records=shadow_faces)
    after = split_native(physics)
    assert after[:len(retained)] == retained and len(after) == len(retained) + len(added)
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(blend), compress=True)
    imported = import_scene(model)
    for name, faces in added:
        assert match_geometry([v for v, _ in faces], [v for v, _ in collision_records(imported[name])]), name

    rows = [row.split('\t') for row in (base / 'runtime-input.tsv').read_text(encoding='utf-8').splitlines()]
    chapel, = [row for row in rows if row[:2] == ['ROOM', 'chapel']]
    assert chapel[8] == '4'
    chapel[8] = CROWN_HEIGHT
    runtime = output / 'runtime-input.tsv'
    table(runtime, rows)
    fitted = {path.name: digest(path) for path in (model, physics, runtime)} | {
        name: signatures[name] for name in ('door-schedule.tsv', 'electrical-schedule.tsv')}
    table(output / 'source-hashes.tsv', fitted.items())
    receipt = dict(source=signatures, fitted=fitted, editable_sha256=digest(blend), removed=[CAP],
                   retained_physics=len(retained), new_parts=[name for name, _ in added], original_glb=visual,
                   roof_gap_m=round(gap, 6), roof_probes=samples, room_height_m=float(CROWN_HEIGHT),
                   ribs_aligned_to_existing_exterior_buttresses_z=STATIONS, section_xy=section())
    (output / 'construction.json').write_text(json.dumps(receipt, indent=2) + '\n', encoding='utf-8', newline='\n')
    print(f'PASS closed chapel vault, {samples} roof probes, {gap:.3f} m minimum gap and {len(retained)} retained records')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base', type=Path, default=BASE)
    parser.add_argument('--output', type=Path, default=OUTPUT)
    args = parser.parse_args(sys.argv[sys.argv.index('--') + 1:] if '--' in sys.argv else [])
    build(args.base.resolve(), args.output.resolve())
