"""Fit the indexed camp hand pump and an exact library pail to the washhouse clearing."""

import argparse
from hashlib import sha256
from pathlib import Path
import json
import math
import struct
import sys
from tempfile import TemporaryDirectory

import bmesh
import bpy
from mathutils import Vector
from mathutils.bvhtree import BVHTree

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/'tools'))
from append_static_glb import read
from build_college_electrical import bounds, point, world
from build_hollow_creek_furnishings import finish, manifest_row, place
from build_parish_chancel_arch import mesh
from build_parish_devotional_furnishings import apply_uv, box, cylinder
from build_parish_vestry_fit import collision_records
from build_prison_sally_gate import export
from compose_room_terrain import split_native

BASE = ROOT/'development/levels/rebuild/hollow-creek-picnic-seating-pass'
DEFAULT_OUTPUT = ROOT/'build/hollow-creek-wash-point/fitted'
PUMP_FILE = ROOT/'development/levels/primitive-props-v1/models/level_blockout_camp_manual_water_pump.glb'
PUMP_HASH = 'adca071a700f6489f792ed3ee910814ae9feaa422cc67fdee22fa2796560f57b'
PAIL_FILE = ROOT/'assets/runtime/models/level_trace_leak_bucket.glb'
PAIL_HASH = '034760c773aeab5077e35f92d9bd5b3e00cc0ce9292cc7c26de9ea928c4ed613'
SCENE_HASH = 'cb3b8e6a17510480bc9cd7ed1bf6c4ab2a73b78570a7cd3a1ce840d2224a59ad'
PHYSICS_HASH = 'd215ed6d8a82e1f2ff3ba4d7b1a5dd22c85e3a1fe067b08a6d32853d8b35b0ce'
ORIGIN = (50.77,.4173471594,53.37)
YAW = math.pi/2
MODEL_ID = 'level_hc_native_390_0'


def digest(file):
    return sha256(file.read_bytes()).hexdigest()


def read_mesh(path,expected):
    assert digest(path)==expected
    old=set(bpy.context.scene.objects)
    bpy.ops.import_scene.gltf(filepath=str(path))
    obj,=[o for o in set(bpy.context.scene.objects)-old if o.type=='MESH']
    bpy.context.view_layer.objects.active=obj
    bpy.ops.object.transform_apply(location=True,rotation=True,scale=True)
    obj['source_model']=path.stem
    return obj


def region(prior):
    name, _, wire = next(row for row in prior if row[0]=='level_camp_terrain_amenities#0')
    vertices,faces=[],[]
    for triangle in struct.iter_unpack('>9fB',wire[7+len(name.encode()):]):
        xyz=list(zip(triangle[0:9:3],triangle[1:9:3],triangle[2:9:3]))
        if max(v[0] for v in xyz)<48 or min(v[0] for v in xyz)>53 or max(v[2] for v in xyz)<51 or min(v[2] for v in xyz)>55:
            continue
        start=len(vertices)
        faces.append((start,start+1,start+2))
        vertices.extend(Vector(q) for q in xyz)
    return BVHTree.FromPolygons(vertices,faces),vertices,faces


def floor_at(terrain,u,v):
    # A positive quarter-turn places the source spout toward the clearing.
    x,z=ORIGIN[0]+v,ORIGIN[2]-u
    hit,n,_,_=terrain.ray_cast(Vector((x,2,z)),Vector((0,-1,0)),2)
    assert hit is not None and n.y>.96,(u,v,hit,n)
    return hit.y


def ground_skirt(obj,terrain,blend_top,contact_cut):
    contacts=[]
    for v in obj.data.vertices:
        u,y,t=world(v.co)
        if y>=blend_top:
            continue
        height=floor_at(terrain,u,t)
        if y<=contact_cut:
            final=height-ORIGIN[1]-.0012
            contacts.append((ORIGIN[0]+t,height,ORIGIN[2]-u))
        else:
            final=y+(height-ORIGIN[1])*max(0,1-y/blend_top)**1.35
        v.co=point(u,final,t)
    obj.data.update()
    assert len(contacts)>=4,obj.name
    return sorted(set(tuple(round(c,7) for c in row) for row in contacts))


def pump_mesh(terrain,work):
    pump=read_mesh(PUMP_FILE,PUMP_HASH)
    pump.name='Hollow Creek wash point iron pump'
    pump['source_front']='-Z'
    pump['zone']='washhouse approach'
    colors={
        'blockout_stone':('Damp granite pump footing',(.253,.264,.23),.91,'footing'),
        'blockout_industrial':('Weathered moss green cast iron',(.10,.205,.157),.57,'cast-iron'),
        'blockout_metal':('Dull galvanized spout and pivot',(.30,.326,.321),.48,'spout'),
        'blockout_wood':('Worn oiled hand-pump grip',(.248,.16,.08),.82,'oak'),
    }
    shape=bmesh.new()
    shape.from_mesh(pump.data)
    cap=[f for f in shape.faces if all(world(v.co)[2]<-.6399 for v in f.verts)]
    assert len(cap)>=6,len(cap)
    bmesh.ops.delete(shape,geom=cap,context='FACES')
    shape.to_mesh(pump.data)
    shape.free()
    for i,mat in enumerate(pump.data.materials):
        label,color,rough,kind=colors[mat.name.split('.')[0]]
        pump.data.materials[i]=finish(label,color,rough,kind,work)
    contacts=ground_skirt(pump,terrain,.18,.011)
    apply_uv(pump)
    return pump,contacts


def nozzle(work):
    name='Hollow Creek wash point open spout ferrule'
    metal=finish('Weathered bronze nozzle rim',(.24,.224,.165),.45,'nozzle-bronze',work)
    recess=finish('Oxidation inside the recessed spout',(.033,.044,.038),.84,'nozzle-recess',work)
    profile=((-0.611,.060),(-.639,.075),(-.645,.074),(-.645,.043),(-.629,.040),(-.568,.037),(-.568,.047))
    sides=8
    verts=[point(.16+r*math.cos(theta),.51+r*math.sin(theta),z)
           for z,r in profile for theta in (math.tau*i/sides for i in range(sides))]
    faces=[(i*sides+j,i*sides+(j+1)%sides,((i+1)%len(profile))*sides+(j+1)%sides,((i+1)%len(profile))*sides+j)
           for i in range(len(profile)) for j in range(sides)]
    data=bpy.data.meshes.new(name)
    data.from_pydata(verts,[],faces)
    data.materials.append(metal)
    data.materials.append(recess)
    for p in data.polygons:
        if p.index//sides in (3,4,5):
            p.material_index=1
    shape=bmesh.new()
    shape.from_mesh(data)
    bmesh.ops.recalc_face_normals(shape,faces=list(shape.faces))
    assert all(edge.is_manifold for edge in shape.edges)
    shape.to_mesh(data)
    shape.free()
    outer=bpy.data.objects.new(name,data)
    bpy.context.scene.collection.objects.link(outer)
    apply_uv(outer)
    # The cavity ends inside the retained tapered stock spout.
    cap=mesh('Hollow Creek wash point recessed spout throat',
             [cylinder((.16,.51,-.566),(.16,.51,-.554),.037,8)],recess,'dark recess at original spout junction')
    apply_uv(cap)
    return outer,cap


def pivot_hardware(work):
    metal=finish('Scrubbed pump pivot iron',(.20,.229,.214),.50,'hinge',work)
    bolts=finish('Tarnished mounting bolt heads',(.158,.131,.095),.54,'pin',work)
    plates=[box(-.071,1.268,z-.013,.057,1.411,z+.013) for z in (-.071,.071)]
    bracket=mesh('Hollow Creek wash point seated lever cheeks',plates,metal,'iron lever hinge and bracket')
    pins=[cylinder((-.014,1.374,-.105),(-.014,1.374,.105),.026,8)]
    pins.extend(cylinder((x,.248,z),(x,.278,z),.029,6) for x in (-.178,.178) for z in (-.144,.144))
    pin=mesh('Hollow Creek wash point pivot pin and base fasteners',pins,bolts,'housing pivot and granite fasteners')
    for obj in (bracket,pin):
        apply_uv(obj)
    return bracket,pin


def bucket_mesh(terrain):
    pail=read_mesh(PAIL_FILE,PAIL_HASH)
    pail.name='Hollow Creek wash point galvanized pail'
    pail['zone']='washhouse approach'
    stain=next(i for i,m in enumerate(pail.data.materials) if 'rust' in m.name.lower())
    shape=bmesh.new()
    shape.from_mesh(pail.data)
    # Keep the actual bowl and handle. Retire the old trace-context decal.
    bmesh.ops.delete(shape,geom=[face for face in shape.faces if face.material_index==stain],context='FACES')
    for vert in shape.verts:
        u,y,v=world(vert.co)
        vert.co=point(.16+.73*u,.73*y,-.675+.73*v)
    shape.to_mesh(pail.data)
    shape.free()
    contacts=ground_skirt(pail,terrain,.078,.002)
    return pail,contacts


def encode(parts):
    rows=[]
    for obj in parts:
        faces=collision_records(obj)
        name=obj.name.encode('utf-8')
        rows.append((obj.name,len(faces),struct.pack('>H',len(name))+name+struct.pack('>BI',0,len(faces))+
                     b''.join(struct.pack('>9fB',*tri,6) for tri,_ in faces)))
    return rows


def create(output):
    scene, original = (BASE/name for name in ('hollow-creek-scene.tsv','hollow-creek-physics.bin'))
    assert digest(scene)==SCENE_HASH and digest(original)==PHYSICS_HASH
    prior=split_native(original)
    terrain,ground_vertices,ground_faces=region(prior)
    models=output/'models'
    models.mkdir(parents=True,exist_ok=True)
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.context.preferences.filepaths.save_version=0
    with TemporaryDirectory(dir=output,prefix='wash-point-texture-') as work:
        pump,base_contacts=pump_mesh(terrain,Path(work))
        pail,pail_contacts=bucket_mesh(terrain)
        props=[pump,pail,*nozzle(Path(work)),*pivot_hardware(Path(work))]
        model=models/(MODEL_ID+'.glb')
        export(model,props)
        doc,_=read(model)
        assert all('baseColorTexture' in m['pbrMetallicRoughness'] for m in doc['materials'])
        place(props,ORIGIN,YAW)
        extents=bounds(props)
        appended=encode(props)
        signed=output/scene.name
        signed.write_bytes(scene.read_bytes()+manifest_row(MODEL_ID,model,ORIGIN,YAW,extents,'Washhouse approach hand pump and pail').encode())
        binary=output/original.name
        rows=(*prior,*appended)
        binary.write_bytes(struct.pack('>3I',0x48435332,len(rows),sum(row[1] for row in rows))+b''.join(row[2] for row in rows))
        assert split_native(binary)[:len(prior)]==prior
        (output/'source-hashes.tsv').write_text(''.join(f'{p.name}\t{digest(p)}\n' for p in (signed,binary)),encoding='utf-8',newline='\n')
        plane=bpy.data.meshes.new('Exact native washhouse terrain for placement inspection')
        plane.from_pydata([point(*v) for v in ground_vertices],[],ground_faces)
        bpy.context.scene.collection.objects.link(bpy.data.objects.new(plane.name,plane))
        bpy.ops.file.pack_all()
        bpy.ops.wm.save_as_mainfile(filepath=str(output/'wash-point.blend'),compress=True)
    verification=dict(prior_archive_sha256='212d5e49c1634686d62f525e87c5fca36bd21d6ba68a60625834206e069d895c',
        prior_scene_sha256=SCENE_HASH,prior_hcs2_sha256=PHYSICS_HASH,scene_sha256=digest(signed),physics_sha256=digest(binary),
        model_id=MODEL_ID,model_sha256=digest(model),retained_native_components=len(prior),retained_scene_rows=len(scene.read_bytes().splitlines())-1,
        installed_triangles=sum(part[1] for part in appended),authoring_model_sha256=digest(output/'wash-point.blend'),
        origin=ORIGIN,yaw_radians=YAW,bounds=extents,actual_spout_end=(50.125,.9273471594,53.21),
        actual_pail_center=(50.095,53.21),base_ground_contacts=base_contacts,pail_ground_contacts=pail_contacts,
        pump_source_sha256=PUMP_HASH,pail_source_sha256=PAIL_HASH)
    (output/'construction.json').write_text(json.dumps(verification,indent=2)+'\n',encoding='utf-8',newline='\n')
    print(f'PASS retained all {len(prior)} prior collision records; fitted {len(base_contacts)} pump and {len(pail_contacts)} pail bearings')


if __name__=='__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, default=DEFAULT_OUTPUT)
    args = parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
    create(args.output.resolve())
