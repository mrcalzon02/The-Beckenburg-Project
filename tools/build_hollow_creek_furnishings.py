"""Fit the playable Hollow Creek pavilion and boat-service shed."""

import argparse
from hashlib import sha256
import json
import math
from pathlib import Path
import sys
from tempfile import TemporaryDirectory

import bmesh
import bpy
import numpy as np
from mathutils import Matrix

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT/'tools'))
from build_circulation_construction import native_write
from build_college_electrical import bounds, point
from bake_parish_site_finish import noise
from build_parish_chancel_arch import mesh, swatch, table
from build_parish_devotional_furnishings import apply_uv, box, cylinder
from build_parish_vestry_fit import collision_records, digest
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from verify_college_services import bvh

SITES = ROOT/'assets/runtime/sites'
SOURCES = ROOT/'development/levels/primitive-props-v1'
SCENE_SHA = '1b48a99c29f87f41133ab58903edee465a23391d7fba6ee3e0410b7f8221858e'
PHYSICS_SHA = '0f961b9d63f826381e860837f37f21448f74d2728015c3578b6ca9b048b4c4e4'
WASHSTAND = SOURCES/'refinement/level_blockout_refined_camp_timber_washstand.glb'
FIRST_AID = SOURCES/'models/level_blockout_field_first_aid.glb'
MODEL_SHA = {
    WASHSTAND: 'e3feada493f439879dd652faff5b7f80846a48f2f2b0d5f2b7624062461be831',
    FIRST_AID: 'fba127a60895b2efdb7339bbe9ee4fedcab10a30a4f2cd43947df76d09084de6',
}


def source_object(path):
    assert digest(path) == MODEL_SHA[path], path
    original = set(bpy.context.scene.objects)
    bpy.ops.import_scene.gltf(filepath=str(path))
    obj, = [o for o in set(bpy.context.scene.objects)-original if o.type=='MESH']
    bpy.context.view_layer.objects.active = obj
    bpy.ops.object.transform_apply(location=True,rotation=True,scale=True)
    obj['source_model'] = path.stem
    return obj


def furnishing(name, shapes, material, zone):
    obj = mesh(name, shapes, material, 'measured Hollow Creek fit')
    obj['zone'] = zone
    if any(n.type=='TEX_IMAGE' for n in material.node_tree.nodes):
        apply_uv(obj)
    return obj


def finish(name, colour, roughness, kind, gate):
    material = swatch('Beckenburg site finish / Hollow Creek / '+name,(*colour,1))
    size = 192
    u,v = np.meshgrid((np.arange(size)+.5)/size,(np.arange(size)+.5)/size)
    detail = .11*noise(u,v,3)+.08*noise(u,v,15)+.04*noise(u,v,64)
    if kind in ('oak','larch'):
        warp = .012*np.sin(math.tau*v)+.021*noise(u,v,4)
        detail += .055*np.sin(math.tau*22*(u+warp)) + .020*np.sin(math.tau*61*(u+warp))
    elif kind=='cloth':
        detail += .07*np.cos(math.tau*48*u)*np.cos(math.tau*64*v)
    else:
        detail *= .58
    pixels = np.ones((size,size,4),dtype=np.float32)
    pixels[:,:,:3] = np.clip(np.asarray(colour)[None,None,:]*(1+detail[:,:,None]),0,1)
    image = bpy.data.images.new(name,width=size,height=size,alpha=False)
    image.pixels.foreach_set(pixels.ravel())
    image.filepath_raw = str(gate/(kind+'.png'))
    image.file_format = 'PNG'
    image.save()
    image.pack()
    shader = material.node_tree.nodes.get('Principled BSDF')
    shader.inputs['Roughness'].default_value = roughness
    shader.inputs['Metallic'].default_value = .08
    texture = material.node_tree.nodes.new('ShaderNodeTexImage')
    texture.image = image
    material.node_tree.links.new(texture.outputs['Color'],shader.inputs['Base Color'])
    return material


def replace_materials(obj, mapping):
    for i, mat in enumerate(obj.data.materials):
        key = mat.name.split('.')[0]
        obj.data.materials[i] = mapping[key]


def remove_faces(obj, material):
    slot = next(i for i,mat in enumerate(obj.data.materials) if mat.name.split('.')[0]==material)
    shape = bmesh.new()
    shape.from_mesh(obj.data)
    bmesh.ops.delete(shape,geom=[face for face in shape.faces if face.material_index==slot],context='FACES')
    return shape


def wash_basin(enamel, inner):
    # The outer wall, rounded rim, recessed bowl and drain throat form one
    # closed shell. The former library cap occupied the bowl's opening.
    profile = ((.018,.801),(.099,.797),(.165,.817),(.242,.865),(.28,.912),(.28,.925),
               (.262,.927),(.247,.916),(.222,.888),(.156,.843),(.071,.824),(.024,.817),(.018,.813))
    sides = 20
    vertices = [point(radius*math.cos(theta),height,radius*math.sin(theta))
                for radius,height in profile for theta in (i*math.tau/sides for i in range(sides))]
    faces = [(i*sides+j, i*sides+(j+1)%sides, ((i+1)%len(profile))*sides+(j+1)%sides,
              ((i+1)%len(profile))*sides+j) for i in range(len(profile)) for j in range(sides)]
    data = bpy.data.meshes.new('Recessed enamel basin shell')
    data.from_pydata(vertices,[],faces)
    data.materials.append(enamel)
    data.materials.append(inner)
    for poly in data.polygons:
        if poly.index//sides >= 7:
            poly.material_index = 1
    shape = bmesh.new()
    shape.from_mesh(data)
    bmesh.ops.recalc_face_normals(shape,faces=list(shape.faces))
    assert all(edge.is_manifold for edge in shape.edges)
    shape.to_mesh(data)
    shape.free()
    basin = bpy.data.objects.new('Pavilion recessed enamel bowl',data)
    bpy.context.scene.collection.objects.link(basin)
    basin['zone'], basin['role'] = 'pavilion','recessed washstand bowl with open drain throat'
    apply_uv(basin)
    return basin


def pavilion(work):
    stand = source_object(WASHSTAND)
    stand.name = 'Hollow Creek pavilion library washstand'
    stand['zone'] = 'pavilion'
    timber = finish('weathered pavilion larch',(.245,.177,.110),.80,'larch',work)
    enamel = finish('aged pale green sink enamel',(.40,.49,.425),.54,'enamel',work)
    bowl_interior = finish('rubbed enamel basin interior',(.28,.37,.311),.49,'basin-interior',work)
    tin = finish('oxidized galvanized drain',(.27,.29,.28),.67,'galvanized',work)
    shell = remove_faces(stand,'blockout_ceramic')
    shell.to_mesh(stand.data)
    shell.free()
    replace_materials(stand,{'blockout_wood':timber,'blockout_ceramic':enamel,'blockout_metal':tin})
    apply_uv(stand)
    basin = wash_basin(enamel,bowl_interior)
    rack = furnishing('Washstand lower larch support and stretcher', [box(-.544,.18,-.221,.544,.219,.221),
          box(-.567,.115,-.200,-.462,.188,.196),box(.462,.115,-.200,.567,.188,.196)],timber,'pavilion')
    drain = furnishing('Washstand trap under basin', [cylinder((0,.804,0),(0,.475,0),.030),
          cylinder((0,.489,0),(0,.432,.065),.030),cylinder((0,.445,.057),(0,.385,.074),.028)],tin,'pavilion')
    rad = .155
    # Broad, low catch pan resting on the supported lower shelf.
    pan = [cylinder((0,.219,.067),(0,.241,.067),rad,14)]
    for i in range(14):
        a,b = [math.tau*j/14 for j in (i,i+1)]
        profile=[(math.cos(a)*r,.234,.067+math.sin(a)*r) for r in (rad-.009,rad)]
        profile.extend((math.cos(b)*r,.234,.067+math.sin(b)*r) for r in (rad,rad-.009))
        pan.append((profile,(0,.084,0)))
    catch = furnishing('Washstand removable tin catch pan', pan,tin,'pavilion')
    cloth = finish('pavilion folded faded cotton',(.148,.295,.267),.91,'cloth',work)
    counter = bvh([stand])
    for x in (.345,.554):
        for z in (-.167,.055):
            hit,normal,_,_ = counter.ray_cast(point(x,1.05,z),point(0,-1,0),.30)
            assert hit is not None and abs(hit.z-.805)<.001 and normal.z>.98, (x,z,hit)
    towel = furnishing('Pavilion washing towel and stitched folds',[
        box(.342,.805,-.171,.557,.819,.057), box(.352,.819,-.164,.551,.833,.051),
        box(.363,.833,-.150,.538,.845,.044), box(.35,.808,-.177,.552,.815,-.171)],cloth,'pavilion')
    return [stand,basin,rack,drain,catch,towel]


def wall_cabinet(gate):
    obj = source_object(FIRST_AID)
    obj.name = 'Hollow Creek dock wall first-aid case'
    obj['zone'] = 'boat-service shed'
    shape = remove_faces(obj,'blockout_wood')
    for vert in shape.verts:
        vert.co.z -= 1.105
        vert.co *= .57
    shape.to_mesh(obj.data)
    shape.free()
    frame = finish('dock dark green painted steel',(.091,.213,.177),.56,'green-paint',gate)
    panel = finish('dock oyster-colored first aid label',(.49,.462,.387),.84,'label',gate)
    sign = finish('dock rust-red first aid marking',(.43,.029,.021),.73,'red-paint',gate)
    replace_materials(obj,{'blockout_wood':frame,'blockout_metal':frame,'blockout_canvas':panel,'blockout_accent':sign})
    apply_uv(obj)
    mount = furnishing('Dock first aid wall stand-offs and hinge pins', [box(x-.022,.045,.080,x+.022,.387,.096)
        for x in (-.182,.182)],frame,'boat-service shed')
    steel = finish('dock service galvanized steel',(.26,.30,.28),.52,'dock-galvanized',gate)
    cedar = finish('dock service shelf timber',(.29,.185,.101),.77,'oak',gate)
    shelf_top = -.194
    shelf = furnishing('Dock fitted service shelf and bracket shoulders',[
        box(-.265,-.224,-.211,.265,shelf_top,.096),
        ([(-.213,-.375,.096),(-.213,-.231,-.193),(-.213,-.224,.096)],(.039,0,0)),
        ([(.174,-.375,.096),(.174,-.231,-.193),(.174,-.224,.096)],(.039,0,0))],cedar,'boat-service shed')
    tray = furnishing('Dock latched spare parts tray',[
        box(-.217,shelf_top,-.175,-.033,-.123,-.016),box(-.221,-.123,-.179,-.029,-.102,-.012),
        box(-.173,-.056,-.108,-.077,-.038,-.084),
        box(-.172,-.106,-.106,-.149,-.055,-.085),box(-.101,-.106,-.106,-.078,-.055,-.085)],frame,'boat-service shed')
    latch = furnishing('Dock spare parts tray zinc hinges and latch',[
        box(-.145,-.15,-.185,-.107,-.105,-.176),box(-.207,-.137,-.016,-.171,-.114,-.009),
        box(-.074,-.137,-.016,-.039,-.114,-.009)],steel,'boat-service shed')
    tool = furnishing('Dock stubby spanner on service shelf',[
        box(.028,shelf_top,-.063,.19,-.184,-.041),
        box(.170,shelf_top,-.092,.205,-.184,-.015),
        box(.205,shelf_top,-.092,.237,-.184,-.074),
        box(.205,shelf_top,-.036,.232,-.184,-.015)],steel,'boat-service shed')
    return [obj,mount,shelf,tray,latch,tool]


def sill(work):
    timber = finish('dock threshold rough-sawn cedar',(.22,.143,.069),.88,'oak',work)
    contour = [(-.61,-.05,0),(-.61,-.05,.76),(-.61,0,.76),(-.61,.09,0)]
    return [furnishing('Dock shed formed timber sill',[(contour,(1.22,0,0))],timber,'boat-service shed')]


def place(parts, at, yaw):
    transform = Matrix.Translation(point(*at)) @ Matrix.Rotation(yaw,4,'Z')
    for obj in parts:
        obj.matrix_world = transform @ obj.matrix_world
    bpy.context.view_layer.update()


def manifest_row(asset, path, at, yaw, extent, label):
    x,y,z = at
    c,s = round(math.cos(yaw),12),round(math.sin(yaw),12)
    matrix = (c,0,s,x,0,1,0,y,-s,0,c,z,0,0,0,1)
    numbers = tuple(float(f'{v:.9f}') for v in (*matrix,*extent[0],*extent[1]))
    return '\t'.join(map(str,(asset,digest(path),*numbers,0,label)))+'\n'


def build(output):
    source, physics = (SITES/name for name in ('hollow-creek-scene.tsv','hollow-creek-physics.bin'))
    manifest = source.read_bytes().replace(b'\r\n',b'\n')
    assert manifest.endswith(b'\n') and digest(physics)==PHYSICS_SHA
    assert sha256(manifest).hexdigest()==SCENE_SHA
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.context.preferences.filepaths.save_version=0
    models = output/'models'
    models.mkdir(parents=True,exist_ok=True)
    rows, additions, fittings = [], [], []
    with TemporaryDirectory(dir=output, prefix='textures-') as name:
        work = Path(name)
        installs = (
            ('level_hc_native_384_0','Pavilion dry washstand',pavilion(work),(36.45,0,46.6),math.pi/2),
            ('level_hc_native_385_0','Boat-service first aid and repairs',wall_cabinet(work),(27.465,-.37,-7.12),math.pi/2),
            ('level_hc_native_386_0','Boat-service fitted threshold',sill(work),(26.84,-1.30,-6.50),0),
        )
        for asset,label,parts,at,yaw in installs:
            model = models/(asset+'.glb')
            export(model,parts)
            place(parts,at,yaw)
            extent = bounds(parts)
            rows.append(manifest_row(asset,model,at,yaw,extent,label))
            additions.extend(parts)
            fittings.append(dict(label=label,runtime_model=asset,source_models=[o['source_model'] for o in parts if 'source_model' in o],
                                 origin=at,yaw=yaw,bounds=extent,sha256=digest(model)))
        editable = output/'hollow-creek-furnishings.blend'
        bpy.ops.file.pack_all()
        bpy.ops.wm.save_as_mainfile(filepath=str(editable),compress=True)
    staged_scene = output/source.name
    staged_scene.write_bytes(manifest+''.join(rows).encode('utf-8'))
    staged_physics = output/physics.name
    ramp = additions[-1]
    native_write(physics,staged_physics,(),additions,
        open_components=tuple(o.name for o in additions if o!=ramp),
        mesh_records=lambda o: collision_records(o) if o==ramp else [(tri,6) for tri,_ in collision_records(o)])
    old = split_native(physics)
    new = split_native(staged_physics)
    assert old==new[:len(old)]
    table(output/'source-hashes.tsv',((path.name,digest(path)) for path in (staged_scene,staged_physics)))
    proof = dict(base_manifest_sha256=SCENE_SHA,base_hcs2_sha256=PHYSICS_SHA,
        manifest_sha256=digest(staged_scene),hcs2_sha256=digest(staged_physics),editable_sha256=digest(editable),
        retained_scene_instances=len(manifest.splitlines())-1,retained_collision_records=len(old),
        new_collision_faces={name:count for name,count,_ in new[len(old):]},fittings=fittings,
        support=dict(pavilion_slab_y=0,sill_rise=.09,sill_run=.76,sill_grade=.09/.76,
                     service_cabinet_wall_x=27.56,incident='vertical shed threshold blocks native capsule'))
    (output/'construction.json').write_text(json.dumps(proof,indent=2)+'\n',encoding='utf-8',newline='\n')
    print(f'PASS retained all {len(old)} source HCS2 records and {len(manifest.splitlines())-1} named placements')


if __name__=='__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output',type=Path,default=ROOT/'build/hollow-creek-furnishing-audit/fitted')
    build(parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else []).output.resolve())
