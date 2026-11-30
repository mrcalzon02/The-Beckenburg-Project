"""Place visible flames and two bounded emitters on the actual chancel candle stands."""

import argparse
import json
import math
from pathlib import Path
import sys
from tempfile import TemporaryDirectory

import bmesh
import bpy

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
from append_static_glb import append, read
from build_college_electrical import point, world
from build_mine_case import DOWN
from build_parish_chancel_arch import swatch, table, verified_base
from build_parish_vestry_fit import digest
from build_prison_sally_gate import export
from verify_college_services import bvh

STEM = 'parish-detail'
SETS = (
    ('west', 19.35, (18.70, 18.92, 19.14, 19.35, 19.56, 19.78, 20.00)),
    ('east', 24.65, (24.00, 24.22, 24.44, 24.65, 24.86, 25.08, 25.30)),
)


def flame_mesh(name, centres, rings, colour, translucent=False):
    vertices, faces = [], []
    sides = 7
    for index, (x, y, z) in enumerate(centres):
        start = len(vertices)
        lean = .009 if index % 2 == 0 else -.009
        for rise, radius in rings:
            for side in range(sides):
                theta = math.tau * side / sides
                vertices.append(point(x + radius * math.cos(theta) + lean * rise / .13,
                                      y + rise, z + radius * math.sin(theta)))
        faces.append(tuple(start + side for side in reversed(range(sides))))
        for ring in range(len(rings) - 1):
            first = start + ring * sides
            for side in range(sides):
                following = (side + 1) % sides
                faces.append((first + side, first + following, first + sides + following, first + sides + side))
        last = start + (len(rings) - 1) * sides
        faces.append(tuple(last + side for side in range(sides)))
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata(vertices, [], faces)
    mesh.update()
    structure = bmesh.new()
    structure.from_mesh(mesh)
    bmesh.ops.recalc_face_normals(structure, faces=list(structure.faces))
    assert all(edge.is_manifold for edge in structure.edges)
    structure.to_mesh(mesh)
    structure.free()
    material = swatch(name, colour, glass=translucent)
    shader = material.node_tree.nodes.get('Principled BSDF').inputs
    shader['Emission Color'].default_value = (*colour[:3], 1)
    shader['Emission Strength'].default_value = 1.0
    mesh.materials.append(material)
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.scene.collection.objects.link(obj)
    obj['zone'] = 'chancel'
    obj['role'] = 'supported chancel candle flame'
    return obj


def build(base, output):
    source, editable, prior = verified_base(base)
    assert base != output, 'Choose a separate candle output directory'
    output.mkdir(parents=True, exist_ok=True)
    bpy.ops.wm.open_mainfile(filepath=str(editable))
    bpy.context.preferences.filepaths.save_version = 0
    centres, lights = [], []
    for side, emitter_x, positions in SETS:
        stand = bpy.data.objects[f'Parish {side} chancel candle stand']
        surface = bvh([stand])
        for x in positions:
            hit, normal, _, _ = surface.ray_cast(point(x, 2.15, 8.25), DOWN, .20)
            assert hit is not None and normal.z > .96 and abs(hit.z - 2.010) < .004, (side, x, hit)
            centres.append(tuple(world(hit)))
        lights.append(('CANDLE', f'parish-{side}-chancel-candles', 4, emitter_x, 2.07, 8.25))

    parts = [
        flame_mesh('Parish candle flame core', centres, ((.007, .007), (.020, .015), (.051, .012), (.086, .001)),
                   (1.0, .79, .38, 1.0)),
        flame_mesh('Parish candle flame outer', centres, ((.013, .008), (.036, .026), (.074, .019), (.138, .001)),
                   (1.0, .42, .08, .62), translucent=True),
    ]
    blend, model, physics = (output / (STEM + ext) for ext in ('.blend', '.glb', '.hcs2'))
    with TemporaryDirectory(dir=ROOT/'build', prefix='parish-candles-') as scratch:
        fragment = Path(scratch) / 'flames.glb'
        export(fragment, parts)
        doc, _ = read(fragment)
        assert {mat['name'] for mat in doc['materials']} == {obj.name for obj in parts}
        visual = append(base/(source+'.glb'), fragment, model, reuse_embedded_images=True)
    physics.write_bytes((base/(source+'.hcs2')).read_bytes())
    original_runtime = (base/'runtime-input.tsv').read_text(encoding='utf-8').splitlines()
    assert all(not row.startswith('CANDLE\t') for row in original_runtime)
    runtime = output/'runtime-input.tsv'
    table(runtime, [row.split('\t') for row in original_runtime] + lights)
    fitted = {path.name: digest(path) for path in (model, physics, runtime)} | {
        name: prior[name] for name in ('door-schedule.tsv', 'electrical-schedule.tsv')}
    assert fitted[physics.name] == prior[source+'.hcs2']
    table(output/'source-hashes.tsv', fitted.items())
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(blend), compress=True)
    proof = dict(source=prior, fitted=fitted, editable_sha256=digest(blend), wax_contacts=centres,
                 candle_groups=lights, original_glb=visual)
    (output/'construction.json').write_text(json.dumps(proof, indent=2)+'\n', encoding='utf-8', newline='\n')
    print(f'PASS {len(centres)} measured flame bases, {len(lights)} signed sources, identical collision bytes')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
    build(args.base.resolve(), args.output.resolve())
