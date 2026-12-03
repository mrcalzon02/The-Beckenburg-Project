"""Fit the processing floor and cold store on Greywater's measured packet."""

import json
from math import hypot, pi
from pathlib import Path
import sys
from tempfile import TemporaryDirectory

import bpy

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
from append_static_glb import append
from build_academy_lecture_furnishings import contact_triangles, route_points
from build_circulation_construction import native_write
from build_college_electrical import point, world
from build_college_grounds import import_scene
from build_mine_case import Case
from build_parish_vestry_fit import digest
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from verify_college_services import bvh, match_geometry

REBUILD = ROOT/'development/levels/rebuild'
BASE = REBUILD/'greywater-native-pass'
OUT = REBUILD/'greywater-processing-furnishing-pass'
STEM = 'greywater-review'
ROOMS = {'processing': (24, 26, 48, 56), 'cold': (48, 26, 64, 44)}
MODELS = (
    ('processing', 'rinse bench', 'level_blockout_cannery_rinse_bench', 39.20, 31.20, 0, 39.20, 32.58, 0, 1, .92, 'metal'),
    ('processing', 'conveyor', 'level_blockout_cannery_conveyor', 42.20, 42.40, pi/2, 40.72, 42.40, -1, 0, .92, 'metal'),
    ('processing', 'can seamer', 'level_blockout_cannery_can_seamer', 42.20, 45.80, pi/2, 40.30, 45.80, -1, 0, 1.50, 'accent'),
    ('processing', 'pallet dolly', 'level_blockout_cannery_cart_dolly', 44.55, 48.20, pi/2, 43.05, 48.20, -1, 0, .28, 'wood'),
    ('cold', 'fish bins', 'level_blockout_wharf_open_fish_crates', 57.80, 29.20, 0, 57.20, 30.65, 0, 1, .54, 'wood'),
)
LINKS = {'L02', 'L05', 'L06', 'L07', 'L09', 'L10', 'L11', 'L12', 'L19'}
WORK = {
    'rinse': ((36,35),(39.2,33.6),(39.2,32.58)),
    'conveyor operator': ((36,41),(39.5,41),(40.72,42.4)),
    'loading conveyor end': ((36,41),(39.5,40.1),(42.2,40.1)),
    'seamer operator': ((36,41),(39.5,43),(39.5,45.8),(40.3,45.8)),
    'pallet dolly': ((36,48.45),(43.05,48.45),(43.05,48.2)),
    'processing switch': ((44.5,35),(45.6,32.3),(46.55,31.1)),
    'cold intake': ((56,35),(57.8,32.37),(57.8,30.65)),
    'cold switch': ((56,35),(61.85,34.6),(62.65,33.5)),
    'cold refuge': ((56,35),(59,39),(61.15,39),(62.45,39)),
}


def get_routes(layout):
    routes = {link['id']: link['points'] for link in layout['links'] if link['id'] in LINKS}
    assert set(routes) == LINKS
    routes['L19'] = [(x, .1764705777168274 if (x,z) == (27,51) else y, z) for x,y,z in routes['L19']]
    return routes | {label: [(x,0,z) for x,z in path] for label,path in WORK.items()}


def build():
    construction = json.loads((BASE/'construction.json').read_bytes())
    before = {ext: BASE/f'{STEM}.{ext}' for ext in ('blend','glb','hcs2')}
    assert all(digest(path) == construction['geometry_sha256'][ext] for ext,path in before.items())
    runtime = (BASE/'runtime-input.tsv').read_bytes()
    first, _, remaining = runtime.partition(b'\n')
    assert first.decode().split() == ['SOURCE', digest(before['glb']), digest(before['hcs2'])]
    routes = get_routes(json.loads((ROOT/construction['source']).read_bytes()))
    samples = tuple(route_points({key: [(x,z) for x,_,z in path] for key,path in routes.items()}))
    bpy.ops.wm.open_mainfile(filepath=str(before['blend']))
    bpy.context.preferences.filepaths.save_version = 0
    case = Case()
    slabs = {'Floor processing','Floor cold','Cannery continuous processing ground floor'}
    obstacles = [obj for obj in case.scene.objects if obj.type == 'MESH' and obj.visible_get() and obj.name not in slabs]
    placements = []
    for room, label, asset, x, z, yaw, sx, sz, dx, dz, y, material in MODELS:
        parts, item = case.fit(asset, label, room, x, 0, z, yaw=yaw)
        lo, hi = item['bounds']
        x0,z0,x1,z1 = ROOMS[room]
        assert x0+.15 <= lo[0] and z0+.15 <= lo[2] and hi[0] <= x1-.15 and hi[2] <= z1-.15, label
        assert not bvh(obstacles).overlap(bvh(parts)), label
        gap, route = min((hypot(max(lo[0]-px,0,px-hi[0]),max(lo[2]-pz,0,pz-hi[2])), name) for name,px,pz in samples)
        assert gap >= .40, (label, route, gap)
        assert hypot(max(lo[0]-36,0,36-hi[0]),max(lo[2]-41,0,41-hi[2])) >= 2.2, label
        for index,obj in enumerate(parts,1):
            obj.name = f'Greywater {label} {index:02d}'
            obj['role'] = 'supported cannery equipment'
        obstacles.extend(parts)
        placements.append(dict(work_area=room,label=label,centre=[x,0,z],nearest_route=route,clearance_m=round(gap,4),
                               nodes=[obj.name for obj in parts],work_stance=(sx,sz),direction=(dx,dz),ray_height=y,
                               expected_front_material=material,**item))

    OUT.mkdir(parents=True, exist_ok=True)
    output = {ext: OUT/path.name for ext,path in before.items()}
    with TemporaryDirectory(dir=ROOT/'build', prefix='greywater-fit-') as scratch:
        additions = Path(scratch)/'fittings.glb'
        export(additions, case.built)
        append(before['glb'], additions, output['glb'], reuse_embedded_images=True)
    saved = split_native(before['hcs2'])
    added = native_write(before['hcs2'], output['hcs2'], set(), case.built,
                         open_components={obj.name for obj in case.built}, mesh_records=contact_triangles)
    assert split_native(output['hcs2'])[:len(saved)] == saved
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(output['blend']), compress=True)
    reopened = import_scene(output['glb'])
    for name, faces in added:
        assert match_geometry([face for face,_ in faces], [face for face,_ in contact_triangles(reopened[name])]), name
    for placement in placements:
        x,z = placement['work_stance']
        dx,dz = placement['direction']
        direction = point(-dx,0,-dz)
        hits = []
        for name in placement['nodes']:
            obj = reopened[name]
            hit,normal,face,distance = bvh([obj]).ray_cast(point(x,placement['ray_height'],z),direction,2.5)
            if hit is not None:
                hits.append((distance,world(hit),obj.data.materials[obj.data.polygons[face].material_index].name,normal.dot(-direction)))
        distance,hit,material,facing = min(hits, key=lambda hit: hit[0])
        assert facing > .65 and placement['expected_front_material'] in material.lower(), placement['label']
        placement.update(visible_front=hit,front_material=material,reach_m=round(distance,4))

    (OUT/'runtime-input.tsv').write_bytes(f'SOURCE\t{digest(output["glb"])}\t{digest(output["hcs2"])}\n'.encode()+remaining)
    (OUT/'door-schedule.tsv').write_bytes((BASE/'door-schedule.tsv').read_bytes())
    (OUT/'routes.tsv').write_text(''.join(name+'\t'+'\t'.join(','.join(map(str,p)) for p in path)+'\n'
        for name,path in routes.items()),encoding='utf-8',newline='\n')
    signed = {p.name:digest(p) for p in (*output.values(),OUT/'runtime-input.tsv',OUT/'door-schedule.tsv')}
    (OUT/'placements.json').write_text(json.dumps(dict(placements=placements,retained_components=len(saved),
        added_components=len(added),fitted=signed),indent=2)+'\n',encoding='utf-8',newline='\n')
    print(f'PASS {len(placements)} supported Greywater work stations with fitted working fronts')


if __name__ == '__main__':
    build()
