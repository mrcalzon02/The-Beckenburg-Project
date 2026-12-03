"""Fit the existing measured Parish music archive without modifying its shell."""
import argparse
from hashlib import sha256
import json
import math
from pathlib import Path
import sys
from tempfile import TemporaryDirectory
import zipfile

import bpy
import numpy as np

ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/'tools'))
from append_static_glb import append
from bake_farmhouse_surfaces import coords, field, png
from build_circulation_construction import native_write
from build_college_electrical import point
from build_college_grounds import import_scene
from build_mine_case import Case
from build_parish_chancel_arch import table
from build_parish_service_furnishings import material_vertices
from build_parish_vestry_fit import collision_records, digest
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from verify_college_services import bvh, match_geometry

WORK=ROOT/'build/parish-music-archive-review'
SOURCE=ROOT/'development/levels/rebuild/parish-devotional-pass'
COMMON=ROOT/'development/levels/rebuild/parish-runtime-review'
FROZEN_HASH='6c5fcd715c99fc494a1a83158b735a7f120243b6fe5567ae5c2729b994aa5432'
PARENT='parish-devotional-furnishings'
STEM='parish-music-archive'
ZONE='music-archive'
Y=3.
BOX=(29.12,26.08,33.92,29.92)


SCORE_GLYPHS = {
    'A': ('01110','11011','11011','11111','11011','11011','11011'),
    'E': ('11111','11000','11000','11110','11000','11000','11111'),
    'G': ('01111','11000','11000','11011','11011','11011','01111'),
    'H': ('11011','11011','11011','11111','11011','11011','11011'),
    'I': ('111','010','010','010','010','010','111'),
    'N': ('11001','11101','10101','10101','10111','10111','10011'),
    'O': ('01110','11011','11011','11011','11011','11011','01110'),
    'P': ('11110','11011','11011','11110','11000','11000','11000'),
    'R': ('11110','11011','11011','11110','11100','11010','11001'),
    'S': ('01111','11000','11000','01110','00011','00011','11110'),
    'V': ('11011','11011','11011','11011','11011','01110','00100'),
}


def sheet_pixels():
    width,height=384,256
    (u,v),_,_=coords((0,0,1,1),(width,height))
    fibre=field(u,v,.52,11)-.5
    fleck=field(u,v,.043,71)-.5
    age=np.exp(-np.minimum(v,1-v)/.063)*.84+np.exp(-abs(u-.5)/.067)*1.15
    shade=15*fibre+11*fleck-36*age
    paper=np.asarray((174.,157.,120.)) + shade[:,:,None]*np.asarray((1,.85,.71))
    score=np.clip(np.round(paper),0,255).astype('u1')

    def label(word,x,y,ink):
        for letter in word:
            pattern=SCORE_GLYPHS[letter]
            for row,line in enumerate(pattern):
                for column,value in enumerate(line):
                    if value=='1':
                        score[y+row*2:y+(row+1)*2,x+column*2:x+(column+1)*2]=ink
            x+=2*(len(pattern[0])+2)

    ink=(68,54,44)
    label('EVENSONG',36,23,(89,49,39))
    label('PARISH',235,23,(89,49,39))
    sx,sy=np.meshgrid(np.arange(width),np.arange(height))
    for page in (0,192):
        for line in range(3):
            top=56+57*line
            for y in range(top,top+21,5):
                score[y:y+2,page+18:page+172]=(87,71,54)
            for index,x in enumerate((28,44,61,77,96,115,131,153)):
                note_y=top+4+((index+2*line+page//192)*7)%16
                note_x=page+x
                head=((sx-note_x)/3.)**2+((sy-note_y+.16*(sx-note_x))/2.2)**2<=1.
                score[head]=ink
                score[note_y-13:note_y+1,note_x+2:note_x+3]=ink
            for x in (87,143,169):
                score[top:top+21,page+x:page+x+1]=ink
    return score


def bind_score(pieces,reference,output):
    image_file=output/'parish-evensong-pages.png'
    image_file.write_bytes(png(sheet_pixels()))
    image=bpy.data.images.load(str(image_file))
    image.pack()
    page_material=bpy.data.materials.new('Parish evensong score printed leaves')
    page_material.use_nodes=True
    shader=page_material.node_tree.nodes.get('Principled BSDF')
    shader.inputs['Roughness'].default_value=.91
    texture=page_material.node_tree.nodes.new('ShaderNodeTexImage')
    texture.image=image
    page_material.node_tree.links.new(texture.outputs['Color'],shader.inputs['Base Color'])
    page_count=0
    for obj in pieces:
        mesh=obj.data
        mesh.update()
        mesh.materials.append(page_material)
        uv=mesh.uv_layers.active
        world=[obj.matrix_world @ vertex.co for vertex in mesh.vertices]
        marks=[world[index] for face in mesh.polygons
               if all(world[index].z>reference+.025 for index in face.vertices)
               and (obj.matrix_world.to_3x3() @ face.normal).normalized().z>.80
               for index in face.vertices]
        x0,x1=min(p.x for p in marks),max(p.x for p in marks)
        y0,y1=min(p.y for p in marks),max(p.y for p in marks)
        for face in mesh.polygons:
            if not all(world[index].z>reference+.025 for index in face.vertices):
                continue
            if (obj.matrix_world.to_3x3() @ face.normal).normalized().z<=.80:
                continue
            face.material_index=len(mesh.materials)-1
            for loop in face.loop_indices:
                p=world[mesh.loops[loop].vertex_index]
                uv.data[loop].uv=((p.x-x0)/(x1-x0),(p.y-y0)/(y1-y0))
            page_count+=1
    assert page_count==16,page_count
    return dict(top_face_count=page_count,image_sha256=digest(image_file),reads_from='positive world Z')

def fitted_positions(case):
    furniture=(
        ('score desk','level_blockout_headmaster_desk',32.10,26.87,0,.90),
        ('score chair','chair_mp_5',32.10,28.14,math.pi,1),
        ('folio cabinet','level_blockout_archive_cabinet',33.55,28.85,math.pi/2,1),
    )
    fitted={}
    for label,asset,x,z,yaw,scale in furniture:
        parts,proof=case.fit(asset,label,ZONE,x,Y,z,yaw=yaw,scale=scale)
        fitted[label]=(parts,proof)
    desk=fitted['score desk'][0]
    check=bvh(desk)
    stock=(
        ('open working score','open_book_mp_1',31.96,26.87,math.pi,1.08),
        ('spare bound folio','book_mp_2',32.65,26.96,math.pi-.12,1.07),
    )
    for label,asset,x,z,yaw,scale in stock:
        bearing,normal,_,_=check.ray_cast(point(x,4.1,z),point(0,-1,0),.6)
        assert bearing is not None and normal.z>.999,(label,bearing,normal)
        parts,proof=case.fit(asset,label,ZONE,x,bearing.z+.0005,z,yaw=yaw,scale=scale,support=desk)
        proof['tabletop_contact_y']=bearing.z
        proof['contact_gap_m']=.0005
        fitted[label]=(parts,proof)
    for label,(parts,proof) in fitted.items():
        for index,part in enumerate(parts,1):
            part.name=f'Parish {label} {index:02d}'
            part['role']='fitted music archive furnishing'
        proof['nodes']=[part.name for part in parts]
        lo,hi=proof['bounds']
        a,b,c,d=BOX
        assert a+.06<lo[0]<hi[0]<c-.06 and b+.06<lo[2]<hi[2]<d-.06,(label,lo,hi)
    return fitted


def features(models):
    desk=bvh(models['score desk'])
    knee_front=desk.ray_cast(point(32.10,3.50,27.43),point(0,0,-1),.45)[0]
    desk_back=desk.ray_cast(point(32.10,3.50,26.34),point(0,0,1),.65)[0]
    assert knee_front is None and desk_back is not None,(knee_front,desk_back)
    chair=[p[2] for p in material_vertices(models['score chair'],'wood',3.83)]
    cabinet=[p[0] for p in material_vertices(models['folio cabinet'],'metal',3.30)]
    assert min(chair)>28.22 and max(cabinet)<33.32,(chair,cabinet)
    return {'open_knee_gap_faces':'positive world Z',
        'chair_back_z_m':[min(chair),max(chair)],'cabinet_pulls_x_m':[min(cabinet),max(cabinet)]}


def build(output, frozen_archive):
    output.mkdir(parents=True,exist_ok=True)
    hashes=dict(row.split('\t') for row in (SOURCE/'source-hashes.tsv').read_text().splitlines())
    for name,expected in hashes.items():
        base=COMMON if name in ('door-schedule.tsv','electrical-schedule.tsv') else SOURCE
        assert digest(base/name)==expected,name
    if frozen_archive is not None:
        assert digest(frozen_archive)==FROZEN_HASH
        with zipfile.ZipFile(frozen_archive) as archive:
            for name,expected in hashes.items():
                directory='' if name in ('door-schedule.tsv','electrical-schedule.tsv') else 'devotional-furnishings/'
                assert sha256(archive.read('org/beckenburg/sites/church/'+directory+name)).hexdigest()==expected,name
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=str(SOURCE/(PARENT+'.glb')))
    bpy.context.preferences.filepaths.save_version=0
    case=Case()
    furniture=fitted_positions(case)
    score_parts,score_proof=furniture['open working score']
    score_proof['printed_leaves']=bind_score(score_parts,score_proof['bounds'][0][1],output)
    original_physics=SOURCE/(PARENT+'.hcs2')
    model=output/(STEM+'.glb')
    physics=output/(STEM+'.hcs2')
    with TemporaryDirectory(dir=output,prefix='fragment-') as temporary:
        fragment=Path(temporary)/'music-archive.glb'
        export(fragment,case.built)
        visual=append(SOURCE/(PARENT+'.glb'),fragment,model,reuse_embedded_images=True)
    new=native_write(original_physics,physics,set(),case.built,
                     open_components={part.name for part in case.built},mesh_records=collision_records)
    before,after=split_native(original_physics),split_native(physics)
    assert after[:len(before)]==before and len(after)==len(before)+len(new)
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(output/(STEM+'.blend')),compress=True)
    imported=import_scene(model)
    for name,triangles in new:
        assert match_geometry([face for face,_ in triangles],[face for face,_ in collision_records(imported[name])]),name
    readback=features({key:[imported[node] for node in proof['nodes']] for key,(_,proof) in furniture.items()})
    for label,(_,proof) in furniture.items():
        print(label,proof['bounds'])
    layout=output/'runtime-input.tsv'
    layout.write_bytes((SOURCE/layout.name).read_bytes())
    signed={model.name:digest(model),physics.name:digest(physics),layout.name:digest(layout),
            'door-schedule.tsv':hashes['door-schedule.tsv'],'electrical-schedule.tsv':hashes['electrical-schedule.tsv']}
    table(output/'source-hashes.tsv',signed.items())
    result=dict(source=hashes,exact_parent_archive_sha256=FROZEN_HASH,signed=signed,
                floor_authority='CHURCH bay complete plate ([26, 26, 34, 34], 3) region0',
                inherited_component_bytes=len(before),added_components=len(new),
                exported_faces=sum(len(triangles) for _,triangles in new),original_glb=visual,
                delivered={key:proof for key,(_,proof) in furniture.items()},working_faces=readback)
    (output/'construction.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf8',newline='\n')
    print(json.dumps({'signed':signed,'working_faces':readback,'preserved':len(before),'added':len(new)},indent=2))


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output',type=Path,default=WORK/'packet')
    argv=sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else []
    parser.add_argument('--verify-archive',type=Path)
    args=parser.parse_args(argv)
    build(args.output.resolve(),args.verify_archive)
