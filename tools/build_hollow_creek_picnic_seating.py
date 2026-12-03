"""Fit the west picnic chairs and cleanup tray to the signed Hollow Creek scene."""

import argparse
from collections import Counter
from hashlib import sha256
from pathlib import Path
import json
import math
import struct
import sys
from tempfile import TemporaryDirectory
from zipfile import ZipFile

import bpy
import numpy as np
from mathutils import Matrix, Vector
from mathutils.bvhtree import BVHTree

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT/'tools'))
from append_static_glb import read
from bind_site_finishes import accessor
from build_college_electrical import bounds, point
from build_parish_chancel_arch import mesh, swatch
from build_parish_devotional_furnishings import box
from build_parish_vestry_fit import collision_records
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from verify_college_services import match_geometry

BASE = ROOT/'development/levels/rebuild/hollow-creek-furnishing-pass'
DEFAULT_OUTPUT = ROOT/'build/hollow-creek-picnic-seating/fitted'
TARGET = {'Camp folding chair 2': ('level_hc_native_387_0', 15.70, -.412667855, 30.40),
          'Camp folding chair 3': ('level_hc_native_388_0', 18.42, -.295183497, 30.94)}
TABLE = (16.450000763, 32.299999237)
LEGS = (-1, 1)
TRAY_ID = 'level_hc_native_389_0'
TRAY_NAME = 'West picnic cleanup tray and discarded tin'
TIN_ID = 'level_loose_tin_worn'
TIN_SHA = 'fef263a52b924f87a3aaccc1a4cbf7064de1f77abe278c8478080f83c682a40e'


def digest(path):
    return sha256(path.read_bytes()).hexdigest()


def triangles(piece):
    name, _, payload = piece
    return list(struct.iter_unpack('>9fB',payload[7+len(name.encode()):]))


def terrain(prior):
    piece, = [p for p in prior if p[0]=='level_camp_terrain_amenities#0']
    raw = triangles(piece)
    vertices, faces = [], []
    for line in raw:
        face = np.asarray(line[:9]).reshape(3,3)
        if face[:,0].max()<14 or face[:,0].min()>20 or face[:,2].max()<29 or face[:,2].min()>34:
            continue
        faces.append(tuple(range(len(vertices),len(vertices)+3)))
        vertices.extend(Vector(point) for point in face)
    assert len(faces)>25
    return BVHTree.FromPolygons(vertices,faces,all_triangles=True)


def height(tree,x,z):
    hit,n,_,_ = tree.ray_cast(Vector((x,0,z)),Vector((0,-1,0)),1.2)
    assert hit is not None and n.y>.90,(x,z,hit,n)
    return hit.y


def pose(x,y,z,yaw):
    c,s=math.cos(yaw),math.sin(yaw)
    return np.asarray(((c,0,s,x),(0,1,0,y),(-s,0,c,z),(0,0,0,1)))


def point_pose(transform,p):
    return transform[:3,:3] @ np.asarray(p) + transform[:3,3]


def shape_fit(points, frame, ground):
    bottom = {}
    ends = {}
    for sx in LEGS:
        for sz in LEGS:
            ids=np.flatnonzero((points[:,0]*sx>.223)&(points[:,2]*sz>.230)&(points[:,1]<.265))
            assert len(ids)>=30,(sx,sz,len(ids))
            base = float(points[ids,1].min())
            bottom[sx,sz] = base
            ends[sx,sz] = sorted(set(tuple(p) for p in points[ids] if p[1]<=base+.014))

    def deform(p):
        x,y,z = p
        if y>=.225 or abs(x)<.207:
            return float(y)
        sx=1 if x>0 else -1
        blend = min(1,max(0,(z+.15)/.3))
        low = bottom[sx,-1]*(1-blend)+bottom[sx,1]*blend
        a,b,c = point_pose(frame,p)
        floor = height(ground,a,c)-frame[1,3]
        toward_foot = min(1,max(0,(.225-y)/(.225-low)))
        lateral = min(1,max(0,(abs(x)-.207)/.033))
        return float(y+(floor-low)*toward_foot**1.65*lateral)

    measurements = []
    for quadrant, source in ends.items():
        positions=[]
        for p in source:
            endpoint=point_pose(frame,(p[0],deform(p),p[2]))
            ground_y=height(ground,endpoint[0],endpoint[2])
            positions.append((float(endpoint[1]-ground_y),endpoint,ground_y))
        lowest, actual, ground_y = min(positions,key=lambda row:row[0])
        assert abs(lowest)<.000015,(quadrant,lowest)
        assert min(r[0] for r in positions)>-.000015,(quadrant,positions)
        measurements.append(dict(local_quadrant=quadrant,actual_contact=actual.tolist(),receiver_height=ground_y,
                                 contact_error_m=lowest,checked_source_end_vertices=len(positions)))
    return deform, measurements


def direction_normal(deform,p,n):
    if p[1]>=.226 or abs(p[0])<.206:
        return n
    basis=np.identity(3)*.00005
    slope=np.asarray([(deform(p+offset)-deform(p-offset))/.0001 for offset in basis])
    assert slope[1]>.2,(p,slope)
    y=n[1]/slope[1]
    v=np.asarray((n[0]-slope[0]*y,y,n[2]-slope[2]*y))
    return v/np.linalg.norm(v)


def write_model(path, document, binary):
    assert len(binary)%4==0
    header=json.dumps(document,ensure_ascii=False,separators=(',',':')).encode()
    header+=b' '*(-len(header)%4)
    path.write_bytes(struct.pack('<5I',0x46546c67,2,28+len(header)+len(binary),len(header),0x4e4f534a)
                     +header+struct.pack('<2I',len(binary),0x004e4942)+binary)


def fit_one(row, prior, ground, source_models, output_models):
    label=row[-1]
    old_id,source_hash=row[:2]
    model=source_models/(old_id+'.glb')
    assert digest(model)==source_hash
    new_id,x,y,z=TARGET[label]
    yaw=math.atan2(TABLE[0]-x,TABLE[1]-z)
    frame=pose(x,y,z,yaw)
    original=np.asarray([float(v) for v in row[2:18]]).reshape(4,4)
    inverse=np.linalg.inv(original)
    document, raw=read(model)
    binary=bytearray(raw)
    primitive,=document['meshes'][0]['primitives']
    fields=primitive['attributes']
    pos=accessor(document,binary,fields['POSITION'])
    norm=accessor(document,binary,fields['NORMAL'])
    old=pos.astype(np.float64)
    assert list(fields)==['POSITION','NORMAL','TEXCOORD_0']
    deform, feet=shape_fit(old,frame,ground)
    pose_rows=[]
    for i, point in enumerate(old):
        target = deform(point)
        if abs(point[1]-target)>1e-8:
            norm[i]=direction_normal(deform,point,norm[i])
            pos[i,1]=target
        pose_rows.append(point_pose(frame,pos[i]).tolist())
    limits=document['accessors'][fields['POSITION']]
    limits['min']=pos.min(axis=0).tolist()
    limits['max']=pos.max(axis=0).tolist()
    document['nodes'][0]['extras']=dict(source_native_model=old_id, placement=label, fitted_contact_count=4)
    path=output_models/(new_id+'.glb')
    write_model(path,document,binary)
    # The same indexed native mesh vertices supply the signed collision. Use
    # the exact source triangles as a topology oracle before refitting them.
    faces=accessor(document,binary,primitive['indices']).reshape(-1,3)
    world_before=[tuple(point_pose(original,old[i])) for i in range(len(old))]
    chairs=[p for p in prior if p[0].startswith(label+'#')]
    authored=[line[:9] for p in chairs for line in triangles(p)]
    graphics=[tuple(c for i in ids for c in world_before[i]) for ids in faces]
    assert len(chairs)==18 and len(graphics)==len(authored)==2648 and match_geometry(authored,graphics),label
    world=np.asarray(pose_rows)
    def key(a):return tuple(round(float(q),4) for q in a)
    index={key(p):i for i,p in enumerate(world_before)}
    def changed(scene_point):
        i=index.get(key(scene_point))
        if i is not None and math.dist(world_before[i],scene_point)<.000025:
            return world[i]
        old_point=point_pose(inverse,scene_point)
        return point_pose(frame,(old_point[0],deform(old_point),old_point[2]))
    fixed = {}
    counts=Counter()
    for name, count, wire in chairs:
        start=7+len(name.encode())
        chunk=bytearray(wire[:start])
        for f in triangles((name,count,wire)):
            vs=[changed(f[j:j+3]) for j in range(0,9,3)]
            flag=f[-1]
            chunk.extend(struct.pack('>9fB',*(k for v in vs for k in v),flag))
            counts[flag]+=1
        fixed[name]=bytes(chunk)
    new_native=[f[:9] for p in chairs for f in triangles((p[0],p[1],fixed[p[0]]))]
    current=[tuple(c for i in ids for c in world[i]) for ids in faces]
    assert match_geometry(new_native,current),label
    preview=np.asarray(world)
    extent=tuple(preview.min(axis=0))+tuple(preview.max(axis=0))
    revised=[new_id,digest(path),*[str(round(float(c),10)) for c in frame.ravel()],*[str(round(float(c),9)) for c in extent],*row[24:]]
    receipt=dict(object=label,prior_asset=old_id,new_asset=new_id,original_asset_sha256=source_hash,
                 new_asset_sha256=digest(path),pivot=[x,y,z],yaw_radians=yaw,foot_contact=feet,
                 original_collider_components=len(chairs),exact_render_collision_triangles=len(current),collision_flags=dict(counts),
                 mesh_facing_to_table_dot=1.0)
    return revised,fixed,receipt


def tray_surface(work):
    from bake_parish_site_finish import noise

    material = swatch('Hollow Creek weathered sage cleanup tray',(.13,.20,.162,1))
    pairs = (192,128)
    u,v = np.meshgrid(*((np.arange(size)+.5)/size for size in pairs))
    edge = np.minimum.reduce((u,1-u,v,1-v))
    chips = np.clip((.070-edge)*17+noise(u,v,37)*.48,0,1)
    satin = .13*noise(u,v,8)+.065*noise(u,v,53)
    rub = .15*np.exp(-(((u-.66)/.24)**2+((v-.48)/.33)**2))
    enamel = np.asarray((.111,.184,.148)) * (1+satin[...,None]+rub[...,None])
    under = np.asarray((.34,.33,.29)) * (1+satin[...,None])
    pixels = np.ones((pairs[1],pairs[0],4),dtype=np.float32)
    pixels[:,:,:3] = np.clip(enamel*(1-chips[...,None])+under*chips[...,None],0,1)
    image = bpy.data.images.new('Chipped campground tray enamel',width=pairs[0],height=pairs[1],alpha=False)
    image.pixels.foreach_set(pixels.ravel())
    image.filepath_raw = str(work/'tray-albedo.png')
    image.file_format = 'PNG'
    image.save()
    image.pack()
    surface = material.node_tree.nodes.get('Principled BSDF')
    surface.inputs['Roughness'].default_value = .76
    surface.inputs['Metallic'].default_value = .18
    texture = material.node_tree.nodes.new('ShaderNodeTexImage')
    texture.image = image
    material.node_tree.links.new(texture.outputs['Color'],surface.inputs['Base Color'])
    return material


def table_support(prior, center):
    parts = [part for part in prior if part[0].startswith('west-table#')]
    vertices, faces, labels = [], [], []
    for part in parts:
        for row in triangles(part):
            if not row[-1]&2:
                continue
            start = len(vertices)
            vertices.extend(Vector(row[i:i+3]) for i in (0,3,6))
            faces.append((start,start+1,start+2))
            labels.append(part[0])
    support = BVHTree.FromPolygons(vertices,faces,all_triangles=True)
    contacts = []
    for dx in (-.170,.170):
        for dz in (-.103,.103):
            hit, n, face, _ = support.ray_cast(Vector((center[0]+dx,.7,center[2]+dz)),Vector((0,-1,0)),.32)
            assert hit is not None and abs(hit.y-.41)<.00003 and n.y>.98,(dx,dz,hit,n)
            contacts.append(dict(point=list(hit),plate=labels[face]))
    return contacts


def clutter(prior, source_models, output_models):
    center = (16.92,.410,32.30)
    contacts = table_support(prior,center)
    source = source_models/(TIN_ID+'.glb')
    assert digest(source)==TIN_SHA
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.import_scene.gltf(filepath=str(source))
    tin, = [obj for obj in bpy.context.scene.objects if obj.type=='MESH']
    tin.name = 'Picnic discarded original worn tin'
    tin['source_model'] = TIN_ID
    tin.scale *= .85
    tin.location = point(.083,.024,-.019)
    tin.rotation_euler.z += .38
    with TemporaryDirectory(dir=output_models.parent,prefix='picnic-texture-') as directory:
        tray = mesh('West picnic chipped enamel tray',[
            box(-.214,.010,-.132,.214,.024,.132),
            box(-.214,.021,-.132,.214,.054,-.120),box(-.214,.021,.120,.214,.054,.132),
            box(-.214,.021,-.120,-.201,.051,.120),box(.201,.021,-.120,.214,.051,.120),
            box(-.183,0,-.110,.183,.011,-.096),box(-.183,0,.096,.183,.011,.110),
        ],tray_surface(Path(directory)),'weathered camp cleanup tray with two support rails')
        tray['zone'] = 'west picnic table'
        uv = tray.data.uv_layers.new(name='Cleanup tray face UV')
        for loop in tray.data.loops:
            v = tray.data.vertices[loop.vertex_index].co
            uv.data[loop.index].uv = ((v.x+.215)/.430,(-v.y+.133)/.266)
        bpy.context.view_layer.update()
        assert abs(bounds([tin])[0][1]-.024)<.000015,'Tin must sit on the actual tray pan'
        props = [tray,tin]
        path = output_models/(TRAY_ID+'.glb')
        export(path,props)
    appearance,_ = read(path)
    assert all('baseColorTexture' in m['pbrMetallicRoughness'] for m in appearance['materials'])
    extent = Matrix.Translation(point(*center))
    encoded = []
    for obj in props:
        obj.matrix_world = extent@obj.matrix_world
        bpy.context.view_layer.update()
        faces = collision_records(obj)
        name = obj.name.encode()
        wire = struct.pack('>H',len(name))+name+struct.pack('>BI',0,len(faces))
        encoded.append((obj.name,len(faces),wire+b''.join(struct.pack('>9fB',*xyz,6) for xyz,_ in faces)))
    size = bounds(props)
    matrix = pose(*center,0).ravel()
    line = '\t'.join(map(str,(TRAY_ID,digest(path),*matrix,*size[0],*size[1],0,TRAY_NAME)))
    info = dict(runtime_model=TRAY_ID,sha256=digest(path),pivot=center,extent=size,table_contacts=contacts,
                retained_library_tin=TIN_ID,retained_library_sha256=TIN_SHA,triangle_count=sum(p[1] for p in encoded),
                tint='Chipped sage enamel with abrasion under the retained paper-labelled tin')
    return line,encoded,info


def authoring_blend(lines, source_models, output):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.context.preferences.filepaths.save_version = 0
    axes=Matrix(((1,0,0,0),(0,0,-1,0),(0,1,0,0),(0,0,0,1)))
    for line in lines:
        row=line.split('\t')
        if row[-1] not in (*TARGET,'west-table',TRAY_NAME):
            continue
        model_source = source_models if row[-1]=='west-table' else output/'models'
        before=set(bpy.context.scene.objects)
        bpy.ops.import_scene.gltf(filepath=str(model_source/(row[0]+'.glb')))
        transform=axes@Matrix(np.asarray(row[2:18],dtype=float).reshape(4,4).tolist())@axes.inverted()
        for obj in set(bpy.context.scene.objects)-before:
            if obj.type=='MESH':
                obj.matrix_world=transform@obj.matrix_world
                obj['placement']=row[-1]
    bpy.ops.file.pack_all()
    editable=output/'west-picnic-fitted.blend'
    bpy.ops.wm.save_as_mainfile(filepath=str(editable),compress=True)
    return digest(editable)


def build(source_models, output):
    scene = BASE/'hollow-creek-scene.tsv'
    base_physics = BASE/'hollow-creek-physics.bin'
    prior = split_native(base_physics)
    ground = terrain(prior)
    models = output/'models'
    models.mkdir(parents=True,exist_ok=True)
    lines = scene.read_text(encoding='utf-8').splitlines()
    replacements={}
    measurements=[]
    for i, line in enumerate(lines):
        row=line.split('\t')
        if row[-1] in TARGET:
            revised,fixed,receipt=fit_one(row,prior,ground,source_models,models)
            lines[i]='\t'.join(revised)
            replacements.update(fixed)
            measurements.append(receipt)
    assert len(replacements)==36 and len(measurements)==2
    tray,extra,clutter_receipt = clutter(prior,source_models,models)
    physics=output/base_physics.name
    manifest=output/scene.name
    physics.write_bytes(struct.pack('>3I',0x48435332,len(prior)+len(extra),sum(p[1] for p in (*prior,*extra)))+
                        b''.join(replacements.get(name,wire) for name,_,wire in (*prior,*extra)))
    lines.append(tray)
    manifest.write_text('\n'.join(lines)+'\n',encoding='utf-8',newline='\n')
    (output/'source-hashes.tsv').write_text(''.join(f'{p.name}\t{digest(p)}\n' for p in (manifest,physics)),encoding='utf-8',newline='\n')
    with (output/'foot-probes.tsv').open('w',encoding='utf-8',newline='\n') as receipt:
        for chair in measurements:
            for contact in chair['foot_contact']:
                receipt.write(chair['object']+'\t'+'\t'.join(map(str,contact['actual_contact']))+'\n')
    proof=dict(source_manifest_sha256=digest(scene),source_physics_sha256=digest(base_physics),
               manifest_sha256=digest(manifest),physics_sha256=digest(physics),retained_native_regions=len(prior)-36,
               replaced_native_regions=36,unchanged_scene_rows=len(lines)-4,chairs=measurements,cleanup_tray=clutter_receipt,
               editable_sha256=authoring_blend(lines,source_models,output))
    (output/'construction.json').write_text(json.dumps(proof,indent=2)+'\n',encoding='utf-8',newline='\n')
    print('PASS signed chairs with eight native foot contacts and measured tabletop cleanup tray')


if __name__=='__main__':
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument('--archive',type=Path,default=ROOT/'build/beckenburg-game.jar')
    cli.add_argument('--output',type=Path,default=DEFAULT_OUTPUT)
    args=cli.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
    args.output.mkdir(parents=True,exist_ok=True)
    with TemporaryDirectory(dir=args.output,prefix='signed-picnic-source-') as scratch:
        archive_models=Path(scratch)
        with ZipFile(args.archive) as archive:
            for name in ('hollow-creek-scene.tsv','hollow-creek-physics.bin','source-hashes.tsv'):
                assert archive.read('org/beckenburg/sites/hollow-creek/furnishings/'+name)==(BASE/name).read_bytes(),name
            for key in ('level_hc_native_044_0','level_hc_native_045_0','level_hc_native_376_0',TIN_ID):
                (archive_models/(key+'.glb')).write_bytes(archive.read('org/beckenburg/models/'+key+'.glb'))
        build(archive_models,args.output.resolve())
