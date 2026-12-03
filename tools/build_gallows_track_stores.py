"""Fit the signed Gallows Pass railway store with a supported maintenance cluster."""

import argparse
import json
from math import pi
from pathlib import Path
import sys

import bpy
from mathutils import Matrix
import numpy as np

ROOT=Path(__file__).resolve().parents[1]
BASE=ROOT/'development/levels/rebuild/gallows-pass'
OUT=ROOT/'build/gallows-stores-review/packet'
INDEX=ROOT/'development/assets/asset-library-index.json'
ROUGH=ROOT/'development/levels/primitive-props-v1/models'
sys.path.insert(0,str(ROOT/'tools'))
from append_static_glb import append,read
from bake_farmhouse_surfaces import coords,field,png,texture_pair
from build_blackwater_prop_polish import box,join,tube,PARTS
from build_circulation_construction import native_write
from build_college_electrical import bounds,point,world
from build_parish_vestry_fit import collision_records
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from review_roster_macroterrain import sha
from verify_college_services import bvh

CHEST='level_blockout_rail_trackside_toolbox.001'
RELAY='level_blockout_rail_signal_relay_box'
SWATCH=(('brushed iron',(64,68,66),(100,77,61)),('dull railway green',(59,83,70),(101,93,71)),
        ('bitumen timber',(91,72,53),(120,105,78)),('ash planking',(124,108,76),(81,64,49)),
        ('old zinc tag',(119,108,79),(82,72,58)),('grey plinth',(108,108,100),(87,83,73)),
        ('oiled ruby handle',(101,46,42),(63,59,53)),('stock card',(176,167,132),(117,96,59)))
LETTERS={
 'G':('01110','10000','10000','10111','10001','10001','01110'), 'P':('11110','10001','10001','11110','10000','10000','10000'),
 'R':('11110','10001','10001','11110','10100','10010','10001'), 'O':('01110','10001','10001','10001','10001','10001','01110'),
 'I':('01110','00100','00100','00100','00100','00100','01110'), 'N':('10001','11001','10101','10011','10001','10001','10001'),
 'T':('11111','00100','00100','00100','00100','00100','00100'), 'S':('01111','10000','10000','01110','00001','00001','11110'),
 'F':('11111','10000','10000','11110','10000','10000','10000'), 'A':('01110','10001','10001','11111','10001','10001','10001'),
 'E':('11111','10000','10000','11110','10000','10000','11111'), 'U':('10001','10001','10001','10001','10001','10001','01110'),
 '7':('11111','00001','00010','00100','01000','01000','01000'),
 '1':('00100','01100','00100','00100','00100','00100','01110'), ' ':('00000',)*7}


def lettering(pixels,value,left,top,scale,ink):
    for i,ch in enumerate(value):
        for y,row in enumerate(LETTERS[ch]):
            for x,mark in enumerate(row):
                if mark=='1':
                    start=left+(i*6+x)*scale
                    pixels[top+y*scale:top+(y+1)*scale,start:start+scale]=ink


def materials(output):
    size=176
    atlas=np.zeros((size*2,size*4,3),dtype=np.uint8)
    normals=atlas.copy()
    for i,(label,base,exposed) in enumerate(SWATCH):
        (u,v),du,dv=coords((0,0,1,1),(size,size))
        broad=field(u,v,.16,7+i)-.5
        fine=field(u,v,.025,27+i)-.5
        wood='timber' in label or 'planking' in label
        grain=field(u*3.9,v*.38,.06,34+i)-.5 if wood else fine
        erosion=np.clip((broad+.54*fine-.39)*2,0,.7)
        rgb=np.asarray(base)+(17*broad+14*fine+26*grain if wood else 26*broad+19*fine)[:,:,None]
        rgb=rgb+erosion[:,:,None]*(np.asarray(exposed)-np.asarray(base))
        height=.0009*broad+.0015*grain-.0011*erosion
        diffuse,normal=texture_pair(rgb,height,du,dv)
        if i==4:
            lettering(diffuse,'G P R',27,57,4,(53,41,29))
            lettering(diffuse,'17',69,105,4,(47,39,34))
        if i==7:
            lettering(diffuse,'POINTS',35,25,3,(47,53,41))
            for line in range(3):
                yy=56+line*22
                diffuse[yy:yy+1,26:149]=(118,115,88)
                diffuse[yy+4:yy+16,32:34]=(93,98,70)
            lettering(diffuse,'RETURN',36,124,3,(78,68,48))
        row,col=divmod(i,4)
        atlas[row*size:(row+1)*size,col*size:(col+1)*size]=diffuse
        normals[row*size:(row+1)*size,col*size:(col+1)*size]=normal
    material=bpy.data.materials.new('Beckenburg site finish / Gallows / railway stores fittings')
    material.use_nodes=True
    nodes=material.node_tree.nodes
    links=material.node_tree.links
    shader=nodes.get('Principled BSDF')
    shader.inputs['Roughness'].default_value=.81
    for channel,image in (('albedo',atlas),('normal',normals)):
        path=output/('railway-fittings-'+channel+'.png')
        path.write_bytes(png(image))
        texture=nodes.new('ShaderNodeTexImage')
        texture.image=bpy.data.images.load(str(path))
        texture.extension='EXTEND'
        if channel=='albedo':
            links.new(texture.outputs['Color'],shader.inputs['Base Color'])
        else:
            texture.image.colorspace_settings.name='Non-Color'
            normal=nodes.new('ShaderNodeNormalMap')
            links.new(texture.outputs['Color'],normal.inputs['Color'])
            links.new(normal.outputs['Normal'],shader.inputs['Normal'])
    return material


def toolbox(m):
    x,z=54.895,16.63
    for dx in (-.53,.53):
        box(m,'Liftable toolbox skid',(x+dx,.045,z),(.14,.09,.56),0)
    box(m,'Oil-dark long plank toolbox body',(x,.362,z),(1.24,.57,.605),2)
    box(m,'Service lid',(x,.683,z),(1.29,.100,.631),1,.014)
    for dx in (-.52,.52):
        box(m,'Riveted front angle',(x+dx,.36,z+.293),(.065,.57,.052),0)
        box(m,'Galvanized hinge strap',(x+dx,.739,z),(.075,.016,.642),0,.004)
        for h in (.21,.51): tube(m,'End rivet',(x+dx,h,z+.316),(x+dx,h,z+.331),.014,4,6)
    for dx in (-.124,.124):
        box(m,'Handle fixing',(x+dx,.46,z+.323),(.057,.107,.045),0)
        tube(m,'Pull stand-off',(x+dx,.455,z+.337),(x+dx,.455,z+.371),.017,0,8)
    tube(m,'Draw grip',(x-.124,.455,z+.371),(x+.124,.455,z+.371),.020,6,10)
    box(m,'Worn plate on the aisle face',(x+.34,.48,z+.312),(.20,.115,.023),4,.004)
    return join('Gallows fitted rail-tool chest')


def spare_relay(m):
    before=set(bpy.context.scene.objects)
    bpy.ops.import_scene.gltf(filepath=str(ROUGH/(RELAY+'.glb')))
    added=set(bpy.context.scene.objects)-before
    source,=[obj for obj in added if obj.type=='MESH']
    pose=Matrix.Translation(point(60.46,0,16.91)) @ Matrix.Rotation(pi,4,'Z')
    source.matrix_world=pose @ source.matrix_world
    for layer in list(source.data.uv_layers): source.data.uv_layers.remove(layer)
    data=source.data
    uv=data.uv_layers.new(name='Fitting atlas')
    lo,hi=bounds([source])
    colour_swatches={'blockout_industrial':1,'blockout_metal':0,'blockout_dark':1,'blockout_silver':4,'blockout_stone':5}
    for poly in data.polygons:
        index=colour_swatches[data.materials[poly.material_index].name.split('.')[0]]
        co,row=index%4,index//4
        n=source.matrix_world.to_3x3()@poly.normal
        axis=max(range(3),key=lambda i:abs((n.x,n.z,-n.y)[i]))
        ux,vy=((2,1),(0,2),(0,1))[axis]
        for loop in poly.loop_indices:
            p=world(source.matrix_world@data.vertices[data.loops[loop].vertex_index].co)
            u=(p[ux]-lo[ux])/(hi[ux]-lo[ux]); v=(p[vy]-lo[vy])/(hi[vy]-lo[vy])
            uv.data[loop].uv=((co+.06+.88*u)/4,1-(row+.06+.88*(1-v))/2)
    data.materials.clear();data.materials.append(m)
    for poly in data.polygons: poly.material_index=0
    PARTS.append(source)
    for x in (60.21,60.71):
        for y in (.48,.82,1.15):
            box(m,'Pressed relay guard lip',(x,y+.052,17.355),(.181,.025,.019),0,.003)
            tube(m,'Guard fastening',(x-.063,y+.052,17.359),(x-.063,y+.052,17.368),.010,4,6)
            tube(m,'Guard fastening',(x+.063,y+.052,17.359),(x+.063,y+.052,17.368),.010,4,6)
    box(m,'Spare relay asset number plate',(60.61,1.295,17.332),(.208,.100,.018),4,.004)
    return join('Gallows disconnected points relay spare')


def working_stock(m,bench):
    y=.9225
    separation=.0005
    card=box(m,'Points clearance card',(57.64,y+separation+.004,17.455),(.31,.008,.197),7,.001)
    card.rotation_euler.z+=pi
    bpy.context.view_layer.update()
    for x,z in ((57.91,17.416),(57.92,17.474)):
        box(m,'Oiled interchangeable shim',(x,y+separation+.007,z),(.105,.014,.034),0,.002)
    for piece in PARTS:
        lo,hi=bounds([piece])
        assert abs(lo[1]-y)<.002,piece.name
        for x in (lo[0]+.007,hi[0]-.007):
            for z in (lo[2]+.006,hi[2]-.006):
                hit,normal,_,_=bvh([bench]).ray_cast(point(x,y+.044,z),point(0,-1,0),.085)
                assert hit and abs(hit.z-y)<.002 and normal.z>.98,(piece.name,x,z,hit)
    return join('Gallows bench points card and shims')


def bearing(obj,floor):
    lo,hi=bounds([obj])
    contacts=set()
    for vertex in obj.data.vertices:
        x,y,z=world(obj.matrix_world@vertex.co)
        if abs(y-lo[1])<.0002: contacts.add((x,z))
    assert abs(lo[1])<.0002 and len(contacts)>=4
    for x,z in sorted(contacts):
        hit,normal,_,_=floor.ray_cast(point(x,.045,z),point(0,-1,0),.090)
        assert hit and abs(hit.z)<.001 and normal.z>.98,(obj.name,x,z,hit)
    return len(contacts)


def build():
    OUT.mkdir(parents=True,exist_ok=True)
    truth=json.loads((BASE/'construction.json').read_bytes())['exports']
    assert all(sha(BASE/f'railway.{ext}')==digest for ext,digest in truth.items())
    index=json.loads(INDEX.read_bytes())
    source_paths={name:(ROUGH/(name+'.glb')).relative_to(ROOT).as_posix() for name in (RELAY,CHEST.removesuffix('.001'))}
    indexed={p:{r['path']:r for rows in index.values() if isinstance(rows,list) for r in rows
                if isinstance(r,dict) and r.get('path')==p}[p] for p in source_paths.values()}
    assert all(sha(ROOT/p)==entry['sha256'] for p,entry in indexed.items())
    bpy.ops.wm.open_mainfile(filepath=str(BASE/'railway.blend'))
    scene=bpy.context.scene
    original={o.name:o for o in scene.objects if o.type=='MESH'}
    bpy.data.objects.remove(original.pop(CHEST),do_unlink=True)
    m=materials(OUT)
    chest,relay=toolbox(m),spare_relay(m)
    stock=working_stock(m,original['Gallows Track repair bench 01'])
    pieces=[chest,relay,stock]
    floor=bvh([original['Floor store']])
    fitted=[dict(name=o.name,bounds=bounds([o]),floor_support_contacts=bearing(o,floor)) for o in pieces[:2]]
    for o in pieces:
        lo,hi=bounds([o]); assert 52.24<lo[0]<hi[0]<63.76 and 16.24<lo[2]<hi[2]<29.76
        for prior in original.values():
            a,b=bounds([prior])
            if all(x<hi[i] and y>lo[i] for i,(x,y) in enumerate(zip(a,b))):
                assert not bvh([o]).overlap(bvh([prior])),(o.name,prior.name)
    fragment=OUT/'stores-fragment.glb'; export(fragment,pieces)
    authored,_=read(fragment)
    assert all(set(part['attributes'])=={'POSITION','NORMAL','TEXCOORD_0'}
               for mesh in authored['meshes'] for part in mesh['primitives'])
    model=OUT/'railway-stores.glb'; physical=model.with_suffix('.hcs2')
    scene_record=append(BASE/'railway.glb',fragment,model,(CHEST,),reuse_embedded_images=True)
    native_write(BASE/'railway.hcs2',physical,{CHEST},pieces,{o.name for o in pieces},collision_records)
    old=split_native(BASE/'railway.hcs2')
    retained=[part for part in old if part[0].split(':',1)[-1]!=CHEST]
    assert len(old)-len(retained)==1 and split_native(physical)[:len(retained)]==retained
    document,_=read(model)
    assert model.stat().st_size<16_000_000 and len(document['images'])<=64
    runtime=(BASE/'runtime-input.tsv').read_bytes().splitlines()
    source_row=f'SOURCE\t{sha(model)}\t{sha(physical)}\n'.encode()
    # Preserve the signed packet's schedules on both LF and CRLF checkouts.
    (OUT/'runtime-input.tsv').write_bytes(source_row+b'\r\n'.join(runtime[1:])+b'\r\n')
    doors=(BASE/'door-schedule.tsv').read_bytes().splitlines()
    (OUT/'door-schedule.tsv').write_bytes(b'\r\n'.join(doors)+b'\r\n')
    bpy.ops.file.pack_all()
    bpy.context.preferences.filepaths.save_version=0
    bpy.ops.wm.save_as_mainfile(filepath=str(OUT/'railway-stores-editable.blend'),compress=True)
    signed={path:sha(OUT/path) for path in (model.name,physical.name,'runtime-input.tsv','door-schedule.tsv')}
    (OUT/'source-hashes.tsv').write_text(''.join(f'{name}\t{digest}\n' for name,digest in signed.items()),encoding='utf-8',newline='\n')
    result=dict(base=truth,assets={p:r['sha256'] for p,r in indexed.items()},signed=signed,visual=scene_record,
                kept_hcs_records=len(retained),floor_fits=fitted,working_stock=bounds([stock]),native_images=len(document['images']))
    (OUT/'construction.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf-8',newline='\n')
    print('PASS Gallows signed fit, floor contacts and',len(retained),'identical retained collision records')


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output',type=Path,default=OUT)
    OUT=parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else []).output.resolve()
    build()
