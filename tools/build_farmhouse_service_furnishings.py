"""Fit Hollowmere's children's room, food preparation, pantry and laundry."""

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
from build_college_electrical import bounds, point, world
from build_college_grounds import import_scene
from build_mine_case import Case, DOWN
from build_parish_vestry_fit import collision_records
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from review_roster_macroterrain import records, sha
from verify_college_services import bvh, match_geometry


REBUILD = ROOT/'development/levels/rebuild'
BASE = REBUILD/'farmhouse-domestic-furnishing-pass'
SHARED = REBUILD/'farmhouse-runtime-review'
OUTPUT = ROOT/'build/farmhouse-functional-room-review/candidate'
STEM = 'measured-architecture'
SCHEDULES = ('runtime-input.tsv','door-schedule.tsv','electrical-schedule.tsv')
ASSET_INDEX = ROOT/'development/assets/asset-library-index.json'
ROOMS = {'children':(12,14,20,20,3),'prep':(15,10,20,13,0),'pantry':(12,10,15,13,0),'laundry':(27,26,31,33,0)}
FLOOR_PIECES = (
    ('children','west child bed','bed_5',13.42,15.30,pi/2,.78),
    ('children','east child bed','bed_5',16.30,15.30,pi/2,.78),
    ('children','shared bedside drawer','bedside_table_1',14.85,14.62,0,1),
    ('children','toy basket','level_lived_toy_basket_worn',13.15,18.78,0,1),
    ('children','clothing trunk','level_lived_trunk_worn',16.85,19.51,pi,1),
    ('prep','garden preparation table','table_large_2',19.31,11.62,-pi/2,1),
    ('pantry','dry provisions shelf','level_lived_pantry_worn',12.43,11.55,pi/2,1),
    ('pantry','reserve produce crate','wooden_crate_1',13.82,12.53,0,1),
    ('laundry','washer','level_laundry_washer_worn',30.47,30.92,-pi/2,1),
    ('laundry','wash hamper','level_laundry_hamper_worn',30.40,28.94,0,1),
)


def fit(case):
    index = {row['id']: row['sha256'] for row in json.loads(ASSET_INDEX.read_bytes())['model_files']
             if row['path'].startswith('assets/runtime/models/')}
    obstacles = [obj for obj in case.scene.objects if obj.type=='MESH' and obj.visible_get()
                 and not obj.name.startswith('Floor ') and 'terrain' not in obj.name.lower()]
    fits, groups = {}, {}

    def accept(room, label, asset, parts, receipt, support=None):
        shape = bvh(parts)
        others = [obj for obj in obstacles if support is None or obj not in support]
        if shape.overlap(bvh(others)):
            raise ValueError((label,[obj.name for obj in others if shape.overlap(bvh([obj]))]))
        low, high = bounds(parts)
        x0,z0,x1,z1,_ = ROOMS[room]
        assert x0+.08 < low[0] < high[0] < x1-.075 and z0+.08 < low[2] < high[2] < z1-.08, (label,low,high)
        for number, part in enumerate(parts,1):
            part.name = f'Hollowmere {label} {number:02d}'
            part['role'] = 'supported Hollowmere household furnishing'
        fits[label] = dict(room=room, source_asset=asset, objects=[obj.name for obj in parts], **receipt)
        groups[label] = parts
        obstacles.extend(parts)

    for room,label,asset,x,z,yaw,scale in FLOOR_PIECES:
        y = ROOMS[room][-1]
        parts, receipt = case.fit(asset,label,room,x,y,z,yaw=yaw,scale=scale)
        assert receipt['sha256'] == index[asset]
        accept(room,label,asset,parts,receipt)

    asset = 'level_bedding_single'
    for name in ('west','east'):
        bed = name+' child bed'
        x,y,z = fits[bed]['pivot']
        scale = fits[bed]['scale']
        # The linen's pillow is at local -X, while this frame's head is +X.
        # Turn the matching draped quilt and pillow as a unit at the same scale.
        pivot = (x,y-.025,z)
        pose = Matrix.Translation(point(*pivot)) @ Matrix.Rotation(-pi/2,4,'Z') @ Matrix.Scale(scale,4)
        label = name+' bed linen'
        cloth = case.place(asset,pose,label,'mattress-fitted bedding','children')
        assert sha(ROOT/f'assets/runtime/models/{asset}.glb') == index[asset]
        mattress, textile = bvh(groups[bed]), bvh(cloth)
        assert mattress.overlap(textile), 'The shaped linen must contact its mattress'
        clearance = []
        for dz in (-.33,0,.33):
            bed_top,_,_,_ = mattress.ray_cast(point(x,3.71,z+dz),DOWN,.37)
            sheet_top,_,_,_ = textile.ray_cast(point(x,3.71,z+dz),DOWN,.37)
            assert bed_top is not None and sheet_top is not None and -.005 < sheet_top.z-bed_top.z < .070, label
            clearance.append(round(sheet_top.z-bed_top.z,5))
        accept('children',label,asset,cloth,dict(pivot=pivot,yaw=-pi/2,scale=scale,sha256=index[asset],
            support=bed, measured_quilt_above_mattress_m=clearance),groups[bed])

    table = groups['garden preparation table']
    x,z = 19.34,11.66
    top,normal,_,_ = bvh(table).ray_cast(point(x,1.3,z),DOWN,.5)
    assert top is not None and abs(top.z-.96)<.01 and normal.z>.98
    asset = 'level_lived_kitchenware_worn'
    parts, receipt = case.fit(asset,'preparation utensils','prep',x,top.z+.0007,z,yaw=-pi/2,support=table)
    assert receipt['sha256'] == index[asset]
    accept('prep','preparation utensils',asset,parts,receipt,table)

    # Its source pivot is floor-relative. The bracket rear reaches the actual
    # east wall plane while all three shelves/containers face into the room.
    receiver = case.scene.objects['Wall repair W']
    asset = 'level_laundry_shelf_worn'
    pivot = (30.918,0,29.64)
    frame = Matrix.Translation(point(*pivot)) @ Matrix.Rotation(-pi/2,4,'Z')
    shelf = case.place(asset,frame,'backed laundry shelf','supported laundry shelf','laundry')
    assert sha(ROOT/f'assets/runtime/models/{asset}.glb') == index[asset]
    wall = bvh([receiver])
    fixture = bvh(shelf)
    contacts = []
    for z in (29.36,29.92):
        receiver_hit, _, _, _ = wall.ray_cast(point(30.4,1.23,z),point(1,0,0),.6)
        bracket_hit, _, _, _ = fixture.ray_cast(point(31.0,1.23,z),point(-1,0,0),.19)
        assert receiver_hit is not None and bracket_hit is not None and abs(receiver_hit.x-bracket_hit.x)<.004, z
        contacts.append(world(bracket_hit))
    accept('laundry','wall backed laundry shelf',asset,shelf,dict(pivot=pivot,yaw=-pi/2,sha256=index[asset],
        backing=receiver.name, bracket_contacts=contacts),[receiver])
    return fits


def measure_fronts(exported, fittings):
    proof = {}
    for label in ('west child bed','east child bed'):
        obj, = (exported[name] for name in fittings[label]['objects'])
        vertices = [world(obj.matrix_world @ vertex.co) for vertex in obj.data.vertices]
        low,high = bounds([obj])
        high_board = [z for _, y, z in vertices if y>3.67]
        assert high_board and max(high_board)<14.34 and high[2]>16.35, (label,high_board)
        proof[label] = dict(headboard_z_m=[min(high_board),max(high_board)], foot_end_z_m=high[2])
    for label in ('west bed linen','east bed linen'):
        pillow = []
        for name in fittings[label]['objects']:
            obj = exported[name]
            for face in obj.data.polygons:
                if 'pillow' in obj.data.materials[face.material_index].name.lower():
                    pillow.extend(world(obj.matrix_world @ obj.data.vertices[i].co)[2] for i in face.vertices)
        assert pillow and 14.34 < min(pillow) < max(pillow) < 14.85, (label,pillow)
        proof[label] = dict(pillow_facing_head_end_z_m=[min(pillow),max(pillow)])

    for label, start, direction, reach, material in (
        ('shared bedside drawer',(14.85,3.53,15.32),(0,0,-1),.65,'metal'),
        ('clothing trunk',(16.85,3.49,18.64),(0,0,1),.80,'brass'),
        ('garden preparation table',(18.10,.93,11.62),(1,0,0),1.10,'wood'),
        ('dry provisions shelf',(13.52,1.16,11.57),(-1,0,0),1.16,'paper'),
        ('washer',(29.35,.405,30.92),(1,0,0),1.15,'black worn'),
    ):
        candidates = []
        for name in fittings[label]['objects']:
            obj = exported[name]
            hit,normal,triangle,distance = bvh([obj]).ray_cast(point(*start),point(*direction),reach)
            if hit is not None:
                candidates.append((distance,obj,hit,normal,triangle))
        assert candidates,label
        _,obj,hit,normal,triangle = min(candidates,key=lambda candidate:candidate[0])
        assert normal.dot(-point(*direction))>.25, (label,hit,normal)
        actual = obj.data.materials[obj.data.polygons[triangle].material_index].name.lower()
        assert material in actual, (label,actual,world(hit))
        proof[label] = dict(working_stance=list(start), visible_front=world(hit), actual_surface=actual)
    return proof


def build(output):
    assert output != BASE, 'Choose a separate service furnishing output directory'
    source = dict(row.split('\t') for row in (BASE/'source-hashes.tsv').read_text(encoding='utf-8').splitlines())
    original_blend, original_glb, original_hcs = (BASE/f'{STEM}.{ext}' for ext in ('blend','glb','hcs2'))
    manifest = json.loads((BASE/'placements.json').read_bytes())
    assert sha(original_blend)==manifest['exports'][original_blend.name]
    assert all(sha((SHARED if name in SCHEDULES else BASE)/name)==digest for name,digest in source.items())
    layout = (SHARED/'runtime-input.tsv').read_text(encoding='utf-8').splitlines()
    physical = {item[1]: tuple(map(float,item[3:8])) for row in layout if (item:=row.split('\t'))[0] in ('ROOM','SPACE') and item[1] in ROOMS}
    assert physical==ROOMS

    bpy.ops.wm.open_mainfile(filepath=str(original_blend))
    bpy.context.preferences.filepaths.save_version=0
    case = Case()
    fits = fit(case)
    output.mkdir(parents=True,exist_ok=True)
    blend,model,physics = (output/f'{STEM}.{ext}' for ext in ('blend','glb','hcs2'))
    with TemporaryDirectory(dir=output,prefix='hollowmere-service-') as path:
        fragment = Path(path)/'service-furnishings.glb'
        export(fragment,case.built)
        visual = append(original_glb,fragment,model,reuse_embedded_images=True)
    assert model.stat().st_size < 16_000_000
    before = split_native(original_hcs)
    added = native_write(original_hcs,physics,set(),case.built,mesh_records=collision_records,
                         open_components={obj.name for obj in case.built})
    after = split_native(physics)
    assert after[:len(before)]==before and len(after)==len(before)+len(added)
    zero_area = sum(len(records(obj)) for obj in case.built)-sum(len(faces) for _,faces in added)
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(blend),compress=True)
    exported = import_scene(model)
    for name, faces in added:
        assert match_geometry([face for face,_ in faces],[face for face,_ in collision_records(exported[name])]),name
    front = measure_fronts(exported,fits)
    fitted = {**source,model.name:sha(model),physics.name:sha(physics)}
    (output/'source-hashes.tsv').write_text(''.join(f'{file}\t{digest}\n' for file,digest in fitted.items()),encoding='utf-8',newline='\n')
    proof = dict(site='FARMHOUSE',source=source,source_editable_sha256=sha(original_blend),
                 exports={blend.name:sha(blend),**fitted},visual=visual,retained_components=len(before),
                 added_components=len(added),omitted_zero_area_collision_faces=zero_area, placements=fits, physical_fronts=front)
    (output/'placements.json').write_text(json.dumps(proof,indent=2)+'\n',encoding='utf-8',newline='\n')
    print(f'PASS four Hollowmere rooms, {len(fits)} supported furnishings, {len(before)} exact retained native components')


if __name__=='__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output',type=Path,default=OUTPUT)
    args = parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
    build(args.output.resolve())
