"""Build the measured Wharf sorting station fit from the exact preceding Wharf packet."""
import argparse
from hashlib import sha256
from pathlib import Path
import json
import math
import sys
from tempfile import TemporaryDirectory

import bmesh
import bpy
import numpy as np
from mathutils import Matrix

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT/'tools'))

from append_static_glb import append
from build_circulation_construction import native_write
from build_college_electrical import bounds, point, world
from build_hollow_creek_furnishings import finish, noise
from build_mine_case import Case, DOWN
from build_parish_chancel_arch import mesh
from build_parish_devotional_furnishings import apply_uv, box, cylinder
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from review_roster_macroterrain import records
from verify_college_containment import triangles
from verify_college_electrical import native_records
from verify_college_services import bvh, match_geometry

REBUILDS = ROOT/'development/levels/rebuild'
PARENT = REBUILDS/'wharf-case-pass'
BLEND = PARENT/'wharf-case.blend'
DEFAULT_OUTPUT = ROOT/'build/wharf-sorter-fit/fitted'
BASE = {
    'case.glb': PARENT/'wharf-case.glb',
    'case.hcs2': PARENT/'wharf-case.hcs2',
    'room-layout.tsv': PARENT/'room-layout.tsv',
    'door-schedule.tsv': PARENT/'door-schedule.tsv',
    'tide.water': REBUILDS/'wharf-landward-pass/wharf-tide.water',
}
BENCH = 'level_blockout_fish_sorting_bench.001'
SHEET = 'Wharf case crossing_sheet 01'
OLD_BENCH_PIVOT = (39.34, 0, 13.574)
NEW_BENCH_PIVOT = (39.17, 0, 13.574)
NEW_RECORD = (38.49, .8405, 14.13)
STANCE = (37.64, 0, 14.13)
BASE_HASHES = {
    'case.glb': '28fd1f0578233d204ea601389517383ce495d495fde1b7a2f455b95dc3e82a90',
    'case.hcs2': 'f8373bc5fe2e07d9090581276ea330839ba600f2c30aeda80e8f6406cd39bffe',
    'room-layout.tsv': 'bb46c2b3dbaee2b6242bb7ae29b816e0fbc2fb4ff2ed86eec2206f4e68dbcc37',
    'door-schedule.tsv':'d2acf236185150f4660af99dd81f637dd06ab7634b32ef54b338b3e73917634c',
    'tide.water':'7e1e938d27f92bb2c111f55f929fc8618588ceeafb753254d3e5fbe98ea6d3e0',
}


def digest(path):
    return sha256(path.read_bytes()).hexdigest()


def material(name, color, roughness, kind, temporary):
    mat = finish(name, color, roughness, kind, temporary)
    mat.name = 'Beckenburg site finish / Wharf / '+name
    return mat


def make_ledge(bench, work):
    maple = material('Salt-bleached ash reading ledge',(.37,.29,.208),.86,'oak',work)
    iron = material('Corroded galvanized support cleats',(.213,.235,.232),.62,'wash-cleats',work)
    fasteners = material('Oxidized ledge fastener heads',(.16,.145,.125),.54,'ledge-fasteners',work)
    ledge = mesh('Wharf sorting station attached reading ledge',[
        box(38.28,.815,13.91,38.677,.84,14.35),
        box(38.285,.84,13.91,38.675,.853,13.94),
        box(38.285,.84,14.32,38.675,.853,14.35),
    ],maple,'west-facing paper ledge supported by sorter apron')
    plates = []
    screws = []
    contacts = []
    fixture = bvh([bench])
    for z in (13.985,14.27):
        plates.append(box(38.651,.79,z-.023,38.678,.872,z+.023))
        # Steel angle extends 22 cm back from the free ledge nose into the apron.
        plates.append(box(38.413,.803,z-.022,38.670,.817,z+.022))
        for y in (.797,.861):
            hit, normal, _, _ = fixture.ray_cast(point(38.55,y,z), point(1,0,0), .3)
            assert hit is not None and abs(hit.x-38.67)<.001 and normal.x<-.98,(y,z,hit,normal)
            contacts.append(world(hit))
            screws.append(cylinder((38.644,y,z),(38.655,y,z),.009,8))
    bracket = mesh('Wharf sorting station two mounted ledger cleats',plates,iron,'galvanized bends on measured bench apron')
    bolts = mesh('Wharf sorting station ledge bolts',screws,fasteners,'round fasteners on the mounted cleats')
    for obj in (ledge,bracket,bolts):
        apply_uv(obj)
    ledge_support = bvh([ledge])
    paper = bpy.context.scene.objects[SHEET]
    moved = paper.matrix_world.copy()
    moved.translation = point(*NEW_RECORD)
    paper.matrix_world=moved
    bpy.context.view_layer.update()
    lo, hi = bounds([paper])
    assert abs(lo[1]-.8407)<.001,(lo,hi)
    for x in (lo[0]+.009,hi[0]-.009):
        for z in (lo[2]+.009,hi[2]-.009):
            surface, n, _, _ = ledge_support.ray_cast(point(x,.88,z), DOWN, .1)
            assert surface is not None and abs(surface.z-.84)<.00002 and n.z>.99
    paper_surface,_,_,_=bvh([paper]).ray_cast(point(38.515,.95,14.147),DOWN,.2)
    assert paper_surface is not None
    return [ledge,bracket,bolts],contacts,world(paper_surface)


def remove_material(obj, material_name):
    slot = next(i for i, mat in enumerate(obj.data.materials) if mat.name.startswith(material_name))
    shape = bmesh.new()
    shape.from_mesh(obj.data)
    bmesh.ops.delete(shape, geom=[face for face in shape.faces if face.material_index==slot], context='FACES')
    bmesh.ops.delete(shape, geom=[vert for vert in shape.verts if not vert.link_faces], context='VERTS')
    shape.to_mesh(obj.data)
    shape.free()


def timber_uv(obj):
    for prior in list(obj.data.uv_layers):
        obj.data.uv_layers.remove(prior)
    uv = obj.data.uv_layers.new(name='Board grain around the crate')
    obj.data.update()
    for face in obj.data.polygons:
        normal = (obj.matrix_world.to_3x3() @ face.normal).normalized()
        for loop in face.loop_indices:
            position = obj.matrix_world @ obj.data.vertices[obj.data.loops[loop].vertex_index].co
            along = position.y if abs(normal.x)>.6 else position.x
            across = position.z if abs(normal.z)<.6 else position.y
            uv.data[loop].uv = (across*1.79,along*.82)


def wood_finish(work):
    wood=material('Bleached fish crate pine with damp plank seams',(.294,.237,.166),.88,'larch',work)
    size=192
    across,along=np.meshgrid((np.arange(size)+.5)/size,(np.arange(size)+.5)/size)
    seam=np.abs((across*3.05+.22)%1-.5)
    joint=.1*np.maximum(0,1-seam/.03)
    warp=.02*noise(across,along,4)
    grain=.03*np.sin(math.tau*27*(across+warp)) + .02*np.sin(math.tau*61*(across+warp))
    wash=.39+.06*noise(across,along,7)+grain-joint-.052*np.exp(-across*4.2)
    pixels=np.ones((size,size,4),dtype=np.float32)
    pixels[:,:,:3]=wash[:,:,None]*np.array((.80,.675,.48))[None,None,:]
    image=next(node.image for node in wood.node_tree.nodes if node.type=='TEX_IMAGE')
    image.pixels.foreach_set(pixels.ravel())
    image.save()
    image.pack()
    return wood


def line_coils(crate,work):
    source = ROOT/'development/levels/primitive-props-v1/models/level_blockout_mooring_rope_coils.glb'
    assert digest(source)=='9637a7e8a41de8c1d02992bfb828a7602dd2d606e739e5e7da909f9d7e682be5'
    before=set(bpy.context.scene.objects)
    bpy.ops.import_scene.gltf(filepath=str(source))
    coils,=[o for o in set(bpy.context.scene.objects)-before if o.type=='MESH']
    remove_material(coils,'blockout_wood')
    coils.name='Wharf returned net lines in north crate'
    coils['source_asset']=source.stem
    rope=material('Salt-faded hemp line',(.30,.282,.196),.94,'cloth',work)
    for i in range(len(coils.data.materials)):
        coils.data.materials[i]=rope
    bpy.context.view_layer.update()
    old=coils.matrix_world.copy()
    scale=.36
    low,high=bounds([coils])
    center=point((low[0]+high[0])/2,low[1],(low[2]+high[2])/2)
    top=.1428
    coils.matrix_world=Matrix.Translation(point(39.19,top+.0005,16.963)) @ Matrix.Scale(scale,4) @ Matrix.Translation(-center) @ old
    bpy.context.view_layer.update()
    support=bvh([crate])
    lo,hi=bounds([coils])
    for x in (lo[0]+.01,hi[0]-.01):
        for z in (lo[2]+.01,hi[2]-.01):
            hit,normal,_,_=support.ray_cast(point(x,.48,z),DOWN,.42)
            assert hit is not None and abs(hit.z-top)<.0001 and normal.z>.98,(x,z,hit)
    apply_uv(coils)
    return coils


GLYPHS = {
    'E':('11111','10000','10000','11110','10000','10000','11111'),
    'I':('11111','00100','00100','00100','00100','00100','11111'),
    'L':('10000','10000','10000','10000','10000','10000','11111'),
    'M':('10001','11011','10101','10101','10001','10001','10001'),
    'N':('10001','11001','10101','10011','10001','10001','10001'),
    'P':('11110','10001','10001','11110','10000','10000','10000'),
    'T':('11111','00100','00100','00100','00100','00100','00100'),
    'Y':('10001','10001','01010','00100','00100','00100','00100'),
}


def stencil(text,z,work):
    width,height=144,50
    letters=np.zeros((height,width),dtype=bool)
    magnification=4
    left=(width-(6*len(text)-1)*magnification)//2
    for i,letter in enumerate(text):
        for row,bits in enumerate(reversed(GLYPHS[letter])):
            for col,bit in enumerate(bits):
                if bit=='1':
                    x=left+(i*6+col)*magnification
                    y=11+row*magnification
                    letters[y:y+4,x:x+4]=True
    u,v=np.meshgrid(np.arange(width)/width,np.arange(height)/height)
    abrasion=noise(u,v,22)+.28*noise(u,v,52)
    chips=letters & (abrasion>-.54)
    color=np.empty((height,width,4),dtype=np.float32)
    color[:,:,:3]=np.array((.27,.238,.179))*(.94+abrasion[:,:,None]*.16)
    color[chips,:3]=np.array((.49,.50,.413))*(.94+abrasion[chips,None]*.21)
    color[:,:,3]=1
    mat=material('Crate face '+text,(.27,.238,.179),.92,'label-'+text,work)
    image=next(node.image for node in mat.node_tree.nodes if node.type=='TEX_IMAGE')
    image.scale(width,height)
    image.pixels.foreach_set(color.ravel())
    image.save()
    image.pack()
    label=mesh('Wharf crate lettered tag '+text,[box(38.885,.295,z-.192,38.891,.428,z+.192)],mat,
               'salt abraded work-use label fixed to crate front')
    uv=label.data.uv_layers.new(name='Stencilled front label')
    for poly in label.data.polygons:
        for loop in poly.loop_indices:
            x,y,zz=world(label.data.vertices[label.data.loops[loop].vertex_index].co)
            uv.data[loop].uv=((zz-z+.192)/.384,(y-.295)/.133)
    return label


def fit_crates(work):
    crates, receipt = Case().fit('level_blockout_wharf_open_fish_crates','sorter waiting crates',
                                 'fish',39.19,0,16.46,yaw=math.pi/2,scale=.84)
    assert len(crates)==1
    crate=crates[0]
    crate.name='Wharf fish house nested-use line and return crates'
    crate['role']='floor-supported two fish bins for unused line and returns'
    remove_material(crate,'blockout_silver')
    wood=wood_finish(work)
    for index in range(len(crate.data.materials)):
        crate.data.materials[index]=wood
    timber_uv(crate)
    rope=line_coils(crate,work)
    labels=[stencil('LINE',16.94,work),stencil('EMPTY',15.96,work)]
    crate_wall=bvh([crate])
    for z in (15.96,16.94):
        hit,n,_,_=crate_wall.ray_cast(point(38.6,.359,z),point(1,0,0),.5)
        assert hit is not None and abs(hit.x-38.8897)<.0002 and n.x<-.99,(hit,n)
    receipt['retains_box_geometry_replaces_placeholder_contents']=True
    receipt['net_line_asset']='level_blockout_mooring_rope_coils'
    receipt['net_line_source_sha256']='9637a7e8a41de8c1d02992bfb828a7602dd2d606e739e5e7da909f9d7e682be5'
    receipt['net_line_bounds']=bounds([rope])
    return [crate,rope,*labels],receipt


def build(output):
    assert digest(BLEND)=='052d1fa0269f960a4463111a8ff37f182ff1b69b1e471c8e97ce3adc22f97a23'
    for name, expected in BASE_HASHES.items():
        assert digest(BASE[name])==expected
    output.mkdir(parents=True,exist_ok=True)
    bpy.ops.wm.open_mainfile(filepath=str(BLEND))
    bpy.context.preferences.filepaths.save_version=0
    bench=bpy.context.scene.objects[BENCH]
    paper=bpy.context.scene.objects[SHEET]
    old_bounds=bounds([bench])
    bench.matrix_world=(Matrix.Translation(point(*NEW_BENCH_PIVOT)) @ Matrix.Rotation(math.pi,4,'Z')
        @ Matrix.Translation(-point(*OLD_BENCH_PIVOT)) @ bench.matrix_world)
    bpy.context.view_layer.update()
    new_bounds=bounds([bench])
    assert abs(new_bounds[0][1])<.00001 and new_bounds[1][0] < 39.68,new_bounds
    with TemporaryDirectory(dir=output,prefix='textures-') as scratch:
        temporary=Path(scratch)
        ledge,contacts,aim=make_ledge(bench,temporary)
        crates,crate_receipt=fit_crates(temporary)
        built=[bench,paper,*ledge,*crates]
        glb=output/'wharf-sorter-fit.glb'
        physics=output/'wharf-sorter-fit.hcs2'
        fragment=Path(scratch)/'fragment.glb'
        for part in built:
            part['wharf_fit_part']=part.name
        export(fragment,built)
        removed={BENCH,SHEET}
        glb_proof=append(BASE['case.glb'],fragment,glb,remove_mesh_names=removed,reuse_embedded_images=True)
        native_write(BASE['case.hcs2'],physics,removed,built,open_components={obj.name for obj in built})
        prior=split_native(BASE['case.hcs2'])
        after=split_native(physics)
        retained=[record for record in prior if record[0].split(':',1)[-1] not in removed]
        assert len(retained)==len(prior)-2 and after[:len(retained)]==retained
        layout=[]
        for line in BASE['room-layout.tsv'].read_text(encoding='utf-8').splitlines():
            row=line.split('\t')
            if row[0]=='SOURCE':
                row=['SOURCE',digest(glb),digest(physics)]
            elif row[:3]==['STORY','wharf-story-crossing_sheet','CROSSING_SHEET']:
                row=[*row[:5],*map(str,NEW_RECORD),*row[8:10],*map(str,STANCE),*map(str,aim)]
            layout.append('\t'.join(row))
        (output/'room-layout.tsv').write_text('\n'.join(layout)+'\n',encoding='utf-8',newline='\n')
        for file in ('door-schedule.tsv','tide.water'):
            (output/file).write_bytes(BASE[file].read_bytes())
        bpy.ops.file.pack_all()
        bpy.ops.wm.save_as_mainfile(filepath=str(output/'wharf-sorter-fit.blend'),compress=True)
    proof=dict(old_bench_bounds=old_bounds,new_bench_bounds=new_bounds,turn_radians=math.pi,
               old_aisle_splash_x=[38.835,38.945],new_wall_splash_x=[39.565,39.675], old_ledge_y=1.06,
               new_ledge_y=.84,attached_cleat_contacts=contacts,crossing_sheet_aim=aim,working_stance=STANCE,
               crate=crate_receipt,retained_native_parts=len(retained),prior_count=len(prior),
               glb_sha256=digest(glb),hcs2_sha256=digest(physics),exact_static_geometry=glb_proof)
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=str(glb))
    extras=native_records(physics)[len(retained):]
    for part in extras:
        visible,=[o for o in bpy.context.scene.objects if o.type=='MESH' and o.get('wharf_fit_part')==part[0]]
        assert match_geometry(triangles(part),[face for face,_ in records(visible)]),part[0]
    proof['reimported_render_native_faces']={part[0]:part[2] for part in extras}
    (output/'construction.json').write_text(json.dumps(proof,indent=2)+'\n',encoding='utf-8',newline='\n')
    print('PASS',len(retained),'unaltered native components and',len(extras),'reimported fitted parts')


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output',type=Path,default=DEFAULT_OUTPUT)
    arguments=parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
    build(arguments.output.resolve())
