"""Bake measured concrete, linoleum, waterproofing and work-area wear for Blackwater."""

import argparse
from copy import deepcopy
from hashlib import sha256
import json
from pathlib import Path
import shutil
import struct
import sys

import numpy as np

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/'tools'))
from append_static_glb import read
from bake_farmhouse_surfaces import coords, distance, field, hash_noise, mip_review, png, texture_pair
from bind_site_finishes import Projection, accessor, active_nodes, bind


REBUILD = ROOT/'development/levels/rebuild'
SOURCE = REBUILD/'blackwater-functional-furnishing-pass'
SHARED = REBUILD/'dam-ventilation-pass/wld-09'
CONCEPT = ROOT/'assets/runtime/mission-board/wld-09.png'
SITE_STUDY = ROOT/'development/levels/previews/terrain-foundations/wld-09/site-native-fitout.png'
OUTPUT = ROOT/'build/blackwater-surface-review/candidate'
PREVIOUS = 'blackwater-functional-furnishings'
STEM = 'blackwater-site-finishes'
PREFIX = 'Beckenburg site finish / Blackwater / '
ATLASES = {
    'control and records floor': ((7.7,21.7,36.3,48.3),(896,832),(93,107,112)),
    'turbine and maintenance slabs': ((25.7,21.7,72.3,62.3),(1024,896),(110,119,109)),
    'switchgear deck': ((35.7,7.7,54.3,22.3),(640,512),(113,123,104)),
    'lower hydraulic galleries': ((35.7,21.7,64.3,48.3),(896,832),(82,102,103)),
    'crest and apron concrete': ((7.7,47.7,72.3,88.3),(1024,640),(118,119,105)),
}
TRAFFIC = {
    'control and records floor': (
        (.95,((17,48),(17,41),(17,34),(17,28),(26,28),(31,28))),
        (.75,((17,28),(21.30,26.10),(21.30,25.12))),(.73,((17,28),(13.1,26.8),(12.5,25.87))),
        (.64,((17,41),(12.5,39.4),(12.5,37.6))),(.57,((12.5,37.6),(12.1,35.45))),
    ),
    'turbine and maintenance slabs': (
        (1.15,((36.2,35),(50,35),(64,35))),(.88,((52,35),(52,43),(45,43),(45,48.1),(45,55))),
        (.73,((45,55),(43,56.05),(38.3,56.6),(38.3,60.25))),(.79,((45,55),(49.8,56.8),(49.8,59.7))),
        (.66,((45,55),(40.5,55.55),(39.3,55.55))),(.96,((50,35),(45,25.5),(45,22.0))),
    ),
    'switchgear deck': (
        (.86,((45,22),(45,15),(47.8,12.1),(48.95,9.4))),(.81,((45,15),(42.1,13.8),(41.1,10.5))),
        (.63,((45,15),(39.4,12.25),(38.6,12.25))),
    ),
    'lower hydraulic galleries': (
        (.91,((43,32),(43,40),(50,40),(57,40),(57,32),(57,28.85),(43,28.85),(43,32))),
        (.58,((43,39),(40.2,36.3),(39.65,33.65))),(.75,((57,35),(60.3,35),(60.3,36.3))),
    ),
    'crest and apron concrete': (
        (1.1,((36,82),(36,69),(40,69),(40,52),(17,52),(17,48))),
        (.83,((40,52),(68,52),(68,48))),
    ),
}
VERTICAL = ('gauge-house enamel and skimcoat','board-formed dam concrete','wicking lower concrete',
            'sealed rolled roofing','powdered concrete soffits')


def save(document,binary,path):
    image = json.dumps(document,separators=(',',':'),ensure_ascii=False).encode()
    image += b' '*(-len(image)%4)
    binary += b'\0'*(-len(binary)%4)
    path.write_bytes(struct.pack('<III',0x46546c67,2,28+len(image)+len(binary))
                     +struct.pack('<II',len(image),0x4e4f534a)+image+struct.pack('<II',len(binary),0x004e4942)+binary)


def compact_static_source(source,output):
    """Omit retired buffer views while preserving live node identities and exact retained bytes."""
    original,old = read(source)
    document = deepcopy(original)
    assert len(document['scenes'])==1 and not any(document.get(k) for k in ('animations','skins','cameras'))
    active = {index for index,_,_ in active_nodes(original)}
    meshes = sorted({node['mesh'] for index,node in enumerate(original['nodes']) if index in active and 'mesh' in node})
    mesh_ids = {old_index:new for new,old_index in enumerate(meshes)}
    document['meshes'] = [deepcopy(original['meshes'][i]) for i in meshes]
    for index,node in enumerate(document['nodes']):
        if 'mesh' in node:
            if index in active:
                node['mesh'] = mesh_ids[node['mesh']]
            else:
                del node['mesh']
    primitives = [primitive for mesh in document['meshes'] for primitive in mesh['primitives']]
    assert all(not primitive.get('extensions') and not primitive.get('targets') for primitive in primitives)
    accessors = sorted({a for p in primitives for a in [p['indices'],*p['attributes'].values()]})
    accessor_ids = {previous:replacement for replacement,previous in enumerate(accessors)}
    document['accessors'] = [deepcopy(original['accessors'][i]) for i in accessors]
    for primitive in primitives:
        primitive['indices'] = accessor_ids[primitive['indices']]
        primitive['attributes'] = {name:accessor_ids[i] for name,i in primitive['attributes'].items()}
    assert not any('sparse' in acc for acc in document['accessors'])
    image_and_accessor = document['images']+document['accessors']
    selected = sorted({item['bufferView'] for item in image_and_accessor})
    replacement_views = {previous:replacement for replacement,previous in enumerate(selected)}
    binary = bytearray()
    document['bufferViews'] = []
    for index in selected:
        record = deepcopy(original['bufferViews'][index])
        start = record.get('byteOffset',0)
        data = old[start:start+record['byteLength']]
        assert len(data)==record['byteLength'] and record.get('buffer',0)==0,index
        binary.extend(b'\0'*(-len(binary)%4))
        record['byteOffset'] = len(binary)
        binary.extend(data)
        document['bufferViews'].append(record)
    for item in image_and_accessor:
        item['bufferView'] = replacement_views[item['bufferView']]
    document['buffers'][0]['byteLength'] = len(binary)
    save(document,binary,output)
    reopened,exported = read(output)
    for before,after in zip((original['bufferViews'][i] for i in selected),reopened['bufferViews'],strict=True):
        start = before.get('byteOffset',0)
        assert old[start:start+before['byteLength']]==exported[after['byteOffset']:after['byteOffset']+after['byteLength']]
    return dict(retained_views=len(selected),retired_views=len(original['bufferViews'])-len(selected),
                original_payload_bytes=len(old),compact_payload_bytes=len(exported),retained_node_ids=len(original['nodes']),
                retained_active_meshes=len(meshes))


def floor_texture(name,bounds,size,base,props):
    (x,z),dx,dz = coords(bounds,size)
    walk = np.maximum.reduce([np.exp(-(distance(x,z,line)/radius)**2) for radius,line in TRAFFIC[name]])
    shadow = np.zeros_like(x)
    for low,high in props:
        deck = -6 if name=='turbine and maintenance slabs' else 0
        if abs(low[1]-deck)>.025:
            continue
        d = np.hypot(np.maximum.reduce([low[0]-x,x-high[0],np.zeros_like(x)]),
                     np.maximum.reduce([low[2]-z,z-high[2],np.zeros_like(x)]))
        shadow = np.maximum(shadow,np.exp(-d*5)*(1-walk*.55))
    haze=field(x,z,.68,11)-.5
    stone=field(x,z,.233,23)-.5
    fines=field(x,z,.092,37)-.5
    width,depth = (.40,.38) if name=='control and records floor' else (3.15,3.5)
    if name=='lower hydraulic galleries': width,depth=1.82,2.24
    if name=='switchgear deck': width,depth=2.2,2.2
    xcell,zcell=x/width,z/depth
    joint = np.maximum(0,1-np.minimum(np.abs(xcell-np.round(xcell))*width,np.abs(zcell-np.round(zcell))*depth)/.038)
    chip = np.clip((np.abs(fines)-.28)*2,0,.50)
    scuffs = np.maximum(0,field(x,z,.16,7)-.7)*walk
    grime = 18*shadow+10*np.maximum(0,-haze)*(1-walk)
    relief=.0024*fines+.0014*stone-.0028*joint-.0016*chip
    seams = hash_noise(np.floor(xcell),np.floor(zcell),3)-.5
    value=20*haze+12*stone+9*fines-26*joint-11*chip-grime+17*walk+17*scuffs+seams*11
    rgb = np.asarray(base)+value[:,:,None]*np.asarray((1,.94,.87))
    if name=='control and records floor':
        control = z>34
        control = control | (x>26)
        chips = np.clip((field(x,z,.086,72)-.65)*40,0,10)
        rgb[:,:,0] += np.where(control,12,3)+chips*.81
        rgb[:,:,1] += np.where(control,8,4)+chips*.93
        rgb[:,:,2] += np.where(control,-7,5)+chips
    if name=='turbine and maintenance slabs':
        fluid = np.maximum.reduce([np.exp(-((x-a)/u)**2-((z-b)/v)**2)
                                  for a,b,u,v in ((40.1,54.62,1.24,1.14),(38,59.2,1.33,2.1),(49.3,34.1,2.1,1.43))])
        rust = fluid*np.clip(.65+haze+stone,0,1)
        rgb -= rust[:,:,None]*np.asarray((12,29,37))
        relief -= rust*.0016
    if name=='lower hydraulic galleries':
        wet = np.clip(field(x,z,.87,51)*.7+np.exp(-((z-32)/2.2)**2)*.6,0,1)
        rgb-=wet[:,:,None]*np.asarray((30,27,18))
        relief-=wet*.0020
    if name=='switchgear deck':
        heel = np.exp(-((x-48.14)/.71)**2-((z-9.25)/.83)**2)
        rgb-=heel[:,:,None]*np.asarray((21,24,17))
    return texture_pair(rgb,relief,dx,dz)


def hard_finish(name):
    (u,v),du,dv=coords((0,0,5.4,3.15),(576,336))
    macro=field(u,v,.87,80)-.5
    concrete=field(u,v,.16,11)-.5
    shale=field(u,v,.053,77)-.5
    aging=field(u,v,.35,51)-.5
    surf = (v/.315)%1
    shutter = np.maximum(0,1-np.minimum(surf,1-surf)/.052)
    texture=18*macro+16*concrete+7*shale-20*shutter
    relief=-.0027*shutter+.0013*concrete+.0020*shale
    if name=='gauge-house enamel and skimcoat':
        skirting=np.clip((v-1.94)/.034,0,1)
        peel=np.maximum(0,field(u,v,.135,42)-.66)*np.maximum(0,aging+.27)
        texture=22*macro+9*concrete+4*shale-14*(v/3.15)**4
        rgb=np.asarray((164,167,141))+texture[:,:,None]*np.asarray((.9,1,.85))
        rgb-=skirting[:,:,None]*np.asarray((78,43,28))
        rgb+=peel[:,:,None]*np.asarray((40,30,13))
        relief=.0009*concrete-.0015*peel
    elif name=='sealed rolled roofing':
        panel=u/.63
        seam=np.maximum(1-np.abs(panel-np.round(panel))/.017,0)
        oxidization=field(u,v,.58,62)-.5
        texture=22*macro+8*concrete+13*shale+12*oxidization+17*seam
        rgb=np.asarray((66,74,82))+texture[:,:,None]*np.asarray((.82,.94,1.10))
        relief=seam*.0028+.0014*shale
    else:
        rows=np.floor(v/.7875)
        drill=np.hypot((u+(rows%2)*.24)%.9-.45,(v%.7875)-.24)
        hole=np.clip(1-drill/.023,0,1)
        stripe=np.exp(-(((u+.09*macro)%.9)-.45)**2/.011)*np.maximum(0,aging+.22)*(v/3.15)
        wet=name=='wicking lower concrete'
        rgb=np.asarray((91,108,110) if wet else (127,137,133) if name=='board-formed dam concrete' else (112,122,127))
        rgb=rgb+(texture-45*hole)[:,:,None]*np.asarray((1,.92,.86))
        rgb-=stripe[:,:,None]*np.asarray((19,32,38) if wet else (12,18,18))
        if wet: rgb-=np.maximum(0,macro+.37)[:,:,None]*np.asarray((15,21,16))
        relief-=hole*.0060
    return texture_pair(rgb,relief,du,dv)


def selector():
    def walking(name):
        (x0,z0,x1,z1),_,_ = ATLASES[name]
        dx,dz=x1-x0,z1-z0
        return Projection(PREFIX+name,(1/dx,0,0),(0,0,1/dz),(-x0/dx,-z0/dz))

    def wall(name,n,y):
        horiz=(0,0,1/5.4) if abs(n[0])>abs(n[2]) else (1/5.4,0,0)
        return Projection(PREFIX+name,horiz,(0,-1/3.15,0),(0,1+round(y,2)/3.15))

    def plane(name):
        return Projection(PREFIX+name,(1/5.4,0,0),(0,0,1/3.15))

    def choose(name,old,p,n):
        x,y,z=p
        key,source=name.lower(),old.lower()
        architecture = source.startswith(('neutral shell','interior floors')) or any(term in source for term in (
            'concrete','dam slate roof','masonry','architectural finish','retained envelope finish'))
        if not architecture or any(term in key for term in ('fitted doorway','view envelope','water surface','generator','flue','guard','cabinet')):
            return None
        if n[1]>.96 and any(term in key for term in ('floor','roof','crest','apron','landing','walk','spillway','switchgear')):
            if -10.05<y<-9.92 and 35.9<x<64.1 and 21.9<z<48.1:
                return walking('lower hydraulic galleries')
            if -6.06<y<-5.92 and 35.9<x<54.1 and 7.9<z<22.1:
                return walking('switchgear deck')
            if -6.06<y<-5.92 and 25.9<x<72.1 and 21.9<z<62.1:
                return walking('turbine and maintenance slabs')
            if -.08<y<.12 and 7.9<x<36.1 and 21.9<z<48.1:
                return walking('control and records floor')
            if -.08<y<.12 and 7.9<x<72.1 and 47.9<z<88.1:
                return walking('crest and apron concrete')
        roof = 'roof' in key or key in ('ceiling cap control','ceiling cap office','ceiling cap plant')
        if roof and n[1]>.38:
            return plane('sealed rolled roofing')
        if n[1]<-.8 and any(word in key for word in ('roof','cap','ceiling','deck','floor','landing')):
            return plane('powdered concrete soffits')
        if abs(n[1])>.27:
            return None
        if 7.9<x<26.1 and 21.9<z<48.1 and 0<y<3 and (8.2<x+n[0]*.31<25.8 and 22.2<z+n[2]*.31<47.8):
            return wall('gauge-house enamel and skimcoat',n,0)
        lower_civil = y<-6.025 and 33<x<70 and 21.75<z<48.25
        if lower_civil or any(term in key for term in ('issuing tailrace','carrier receiving','retaining wall','training wall')):
            return wall('wicking lower concrete',n,-10 if lower_civil else 0)
        return wall('board-formed dam concrete',n,0)
    return choose


def audit_uv(document,binary):
    count,lowest = 0,1.
    for _,node,pose in active_nodes(document):
        if 'mesh' not in node: continue
        for primitive in document['meshes'][node['mesh']]['primitives']:
            if not document['materials'][primitive['material']]['name'].startswith(PREFIX): continue
            attrs=primitive['attributes']; ix=accessor(document,binary,primitive['indices']).reshape(-1,3)
            uv=accessor(document,binary,attrs['TEXCOORD_0']).astype(np.float64)[ix]
            p=accessor(document,binary,attrs['POSITION']).astype(np.float64) @ pose[:3,:3].T+pose[:3,3]
            p=p[ix]; a,b=p[:,1]-p[:,0],p[:,2]-p[:,0]; u,v=uv[:,1]-uv[:,0],uv[:,2]-uv[:,0]
            determinant=u[:,0]*v[:,1]-u[:,1]*v[:,0]
            assert np.min(np.abs(determinant))>1e-10,node.get('name')
            normal=np.cross(a,b); tangent=a*v[:,1,None]-b*u[:,1,None]; bitangent=b*u[:,0,None]-a*v[:,0,None]
            for direction in (normal,tangent,bitangent): direction/=np.linalg.norm(direction,axis=1)[:,None]
            h=np.abs(np.sum(np.cross(tangent,bitangent)*normal,axis=1))
            assert h.min()>.67,node.get('name')
            lowest=min(lowest,float(h.min())); count+=len(ix)
    return dict(tangent_triangles_checked=count,minimum_absolute_handedness=lowest)


def build(output):
    output.mkdir(parents=True,exist_ok=True)
    textures=output/'textures'; textures.mkdir(exist_ok=True)
    signed=dict(line.split('\t') for line in (SOURCE/'source-hashes.tsv').read_text(encoding='utf-8').splitlines())
    assert all(sha256(((SOURCE if name.startswith(PREVIOUS) else SHARED)/name).read_bytes()).hexdigest()==digest
               for name,digest in signed.items())
    props=[row['bounds'] for row in json.loads((SOURCE/'construction.json').read_bytes())['placements']]
    props.extend(row['bounds'] for row in json.loads((SHARED/'construction.json').read_bytes())['furnishings'])
    prepared=output/'reachable-source.glb'
    compaction=compact_static_source(SOURCE/(PREVIOUS+'.glb'),prepared)
    assets,checks={},{}
    for name in (*ATLASES,*VERTICAL):
        floor=name in ATLASES
        diffuse,normal=floor_texture(name,*ATLASES[name],props) if floor else hard_finish(name)
        colour,bump=png(diffuse),png(normal)
        for kind,image in (('albedo',colour),('normal',bump)):
            (textures/(name.replace(' ','-')+'-'+kind+'.png')).write_bytes(image)
        assets[PREFIX+name]=(colour,bump,not floor)
        checks[name]=dict(albedo_sha256=sha256(colour).hexdigest(),normal_sha256=sha256(bump).hexdigest(),
                          offline_mips=mip_review(diffuse,normal))
    model=output/(STEM+'.glb')
    rebound=bind(prepared,model,assets,selector())
    prepared.unlink()
    document,binary=read(model)
    assert len(document['images'])<=64 and model.stat().st_size<16_000_000
    normals=audit_uv(document,binary)
    used=rebound['rebound_triangles_by_material']
    assert set(used)==set(assets) and normals['tangent_triangles_checked']==sum(used.values()),used
    physics=output/(STEM+'.hcs2')
    shutil.copyfile(SOURCE/(PREVIOUS+'.hcs2'),physics)
    result={model.name:sha256(model.read_bytes()).hexdigest(),physics.name:sha256(physics.read_bytes()).hexdigest()}
    result.update({name:digest for name,digest in signed.items() if not name.startswith(PREVIOUS)})
    (output/'source-hashes.tsv').write_text(''.join(f'{name}\t{digest}\n' for name,digest in result.items()),encoding='utf-8',newline='\n')
    receipt=dict(source=signed,fitted=result,source_concept_sha256=sha256(CONCEPT.read_bytes()).hexdigest(),
                 site_study_sha256=sha256(SITE_STUDY.read_bytes()).hexdigest(),measured_fitting_footprints=len(props),
                 glb_bytes=model.stat().st_size,embedded_images=len(document['images']),compaction=compaction,
                 binding=rebound,uv_audit=normals,material_bakes=checks)
    (output/'surface-receipt.json').write_text(json.dumps(receipt,indent=2)+'\n',encoding='utf-8',newline='\n')
    print(f'PASS {len(used)} Blackwater materials, {model.stat().st_size} GLB bytes after retaining {compaction["retained_views"]} live source buffers')


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--output',type=Path,default=OUTPUT)
    build(p.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else []).output.resolve())
