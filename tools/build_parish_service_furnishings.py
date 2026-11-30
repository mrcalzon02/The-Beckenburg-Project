"""Fit usable parish furniture to the published office and service-room shell."""

import argparse
import json
import math
from pathlib import Path
import sys
from tempfile import TemporaryDirectory

import bpy

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT/'tools'))
from append_static_glb import append
from build_circulation_construction import native_write
from build_college_electrical import point
from build_college_grounds import import_scene
from build_mine_case import Case
from build_parish_chancel_arch import table, verified_base
from build_parish_vestry_fit import collision_records, digest, samples
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from verify_college_services import bvh, match_geometry

REBUILD = ROOT/'development/levels/rebuild'
LAYOUT = REBUILD/'native-foyer-door-pass/church/authored-layout.json'
STEM = 'parish-service-furnishings'
LINKS = {'L04', 'L05', 'L06', 'L07', 'L08', 'L09', 'L10', 'L12', 'L13', 'L14', 'L15', 'L18'}
FITS = (
    ('office', 'writing desk', 'level_blockout_headmaster_desk', 11.39, 27.05, 0),
    ('office', 'operator chair', 'chair_mp_5', 11.39, 27.99, math.pi),
    ('office', 'filing cabinet', 'level_blockout_archive_cabinet', 14.22, 26.56, math.pi),
    ('consultation', 'north visitor chair', 'chair_mp_5', 11.32, 23.08, 0),
    ('consultation', 'south visitor chair', 'chair_mp_5', 11.32, 24.92, math.pi),
    ('consultation', 'side table', 'level_event_side_table_worn', 10.55, 24, math.pi/2),
    ('vestry-wash', 'pedestal basin', 'level_bath_basin', 33.40, 8, -math.pi/2),
    ('vestments', 'vestment wardrobe', 'wardrobe_mp_1', 33.49, 12.70, -math.pi/2),
)
ACCESS = {
    'office-desk': ((12.5,28), (12.52,28.7), (11.38,28.62)),
    'office-cabinet': ((12.5,28), (13.3,28), (14.22,27.70)),
    'consultation-north': ((12,24), (12.08,23.08), (11.87,23.08)),
    'consultation-south': ((12,24), (12.08,24.92), (11.87,24.92)),
    'consultation-table': ((12,24), (11.32,24)),
    'wash-basin': ((32.50,8), (32.58,8)),
    'vestment-wardrobe': ((32.50,12), (32.55,12.70)),
}


def material_vertices(parts, material, min_height=0.0):
    vertices = []
    for obj in parts:
        for face in obj.data.polygons:
            if material not in obj.data.materials[face.material_index].name.lower():
                continue
            for vertex in face.vertices:
                pos = obj.matrix_world @ obj.data.vertices[vertex].co
                if pos.z >= min_height:
                    vertices.append((pos.x, pos.z, -pos.y))
    assert vertices, material
    return vertices


def working_sides(models):
    def axis_edges(label, material, axis, min_height=0.0):
        positions = [vertex[axis] for vertex in material_vertices(models[label], material, min_height)]
        return [round(min(positions), 5), round(max(positions), 5)]

    def knee_panel(start_z, direction):
        return bvh(models['writing desk']).ray_cast(point(11.39,.55,start_z),point(0,0,direction),.51)[0]

    assert knee_panel(27.67, -1) is None and knee_panel(26.46, 1) is not None
    features = {
        'operator chair back': axis_edges('operator chair','wood',2,.8),
        'north visitor chair back': axis_edges('north visitor chair','wood',2,.8),
        'south visitor chair back': axis_edges('south visitor chair','wood',2,.8),
        'filing cabinet pull': axis_edges('filing cabinet','metal',2),
        'side table pull': axis_edges('side table','brass',0),
        'basin tap': axis_edges('pedestal basin','nickel',0,.90),
        'wardrobe pulls': axis_edges('vestment wardrobe','metal',0),
    }
    assert features['operator chair back'][0] > 28.12
    assert features['north visitor chair back'][1] < 22.95 and features['south visitor chair back'][0] > 25.05
    assert features['filing cabinet pull'][0] > 26.79 and features['side table pull'][0] > 10.72
    assert features['basin tap'][0] > 33.41 and features['wardrobe pulls'][1] < 33.25
    view = bvh(models['north visitor chair'] + models['south visitor chair'] + models['side table'])
    assert view.ray_cast(point(11.32,1.13,23.08),point(0,0,1),1.84)[0] is None
    return features


def build(base, output):
    source, editable, previous = verified_base(base)
    layout = json.loads(LAYOUT.read_bytes())
    zones = {zone['id']: zone for zone in layout['zones']}
    routes = [row for row in layout['links'] if row['id'] in LINKS]
    assert {row['id'] for row in routes} == LINKS
    centreline = list(samples(routes))
    bpy.ops.wm.open_mainfile(filepath=str(editable))
    bpy.context.preferences.filepaths.save_version = 0
    case = Case()
    obstacles = [part for part in case.scene.objects if part.type == 'MESH' and not any(
        role in part.get('role','').lower() for role in ('floor','terrain','route support'))]
    proofs = []
    for room, label, asset, x, z, yaw in FITS:
        parts, fit = case.fit(asset,label,room,x,0,z,yaw=yaw)
        assert not bvh(obstacles).overlap(bvh(parts)), label
        (lo_x,_,lo_z),(hi_x,_,hi_z) = fit['bounds']
        x0,z0,x1,z1 = zones[room]['bounds']
        assert x0+.11 < lo_x < hi_x < x1-.11 and z0+.11 < lo_z < hi_z < z1-.11, label
        clearance, link = min((math.hypot(max(lo_x-u,0,u-hi_x),max(lo_z-v,0,v-hi_z)),key)
                              for key,(u,y,v) in centreline if abs(y) < .7)
        assert clearance >= .40, (label,link,clearance)
        for index, part in enumerate(parts,1):
            part.name = f'Parish {label} {index:02d}'
            part['role'] = 'supported parish service room furnishing'
        obstacles.extend(parts)
        proofs.append(dict(room=room,label=label,coords=[x,0,z],nodes=[part.name for part in parts],
                           nearest_route=link,centreline_clearance_m=round(clearance,5),**fit))

    output.mkdir(parents=True,exist_ok=True)
    blend, model, physics = (output/(STEM+ext) for ext in ('.blend','.glb','.hcs2'))
    with TemporaryDirectory(dir=output,prefix='service-fragment-') as temporary:
        fragment = Path(temporary)/'service.glb'
        export(fragment,case.built)
        visual = append(base/(source+'.glb'),fragment,model,reuse_embedded_images=True)
    original_physics = base/(source+'.hcs2')
    before = split_native(original_physics)
    new = native_write(original_physics,physics,set(),case.built,
                       open_components={part.name for part in case.built},mesh_records=collision_records)
    after = split_native(physics)
    assert after[:len(before)] == before and len(after) == len(before)+len(new)
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(blend),compress=True)
    imported = import_scene(model)
    for name, triangles in new:
        assert match_geometry([face for face,_ in triangles],
                              [face for face,_ in collision_records(imported[name])]), name
    features = working_sides({fit['label']:[imported[name] for name in fit['nodes']] for fit in proofs})

    runtime = output/'runtime-input.tsv'
    prior_rows = (base/runtime.name).read_text(encoding='utf-8').splitlines()
    assert sum(row.startswith('CANDLE\t') for row in prior_rows) == 2
    glb_hash, physics_hash = digest(model),digest(physics)
    table(runtime,[row.split('\t') for row in prior_rows])
    assert runtime.read_bytes() == (base/runtime.name).read_bytes(), 'Room, candle and control rows should be identical'
    fitted = {model.name:glb_hash,physics.name:physics_hash,runtime.name:digest(runtime),**{
        name:previous[name] for name in ('door-schedule.tsv','electrical-schedule.tsv')}}
    table(output/'source-hashes.tsv',fitted.items())
    checks = {row['id']:row['points'] for row in routes} | {
        name:[(x,0,z) for x,z in route] for name,route in ACCESS.items()}
    table(output/'service-routes.tsv',[(name,*(v for point in route for v in point)) for name,route in checks.items()])
    report = dict(source=previous,fitted=fitted,editable_sha256=digest(blend),original_glb=visual,
                  retained_components=len(before),added_components=len(new),furnishings=proofs,readback_work_sides=features)
    (output/'construction.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf-8',newline='\n')
    print(f'PASS {len(proofs)} furnished positions, {len(new)} added and {len(before)} preserved native components')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base',type=Path,required=True)
    parser.add_argument('--output',type=Path,required=True)
    args = parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
    build(args.base.resolve(),args.output.resolve())
