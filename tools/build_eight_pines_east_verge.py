"""Regrade the east service verge from the exact cumulative Eight Pines roadhead."""
import argparse
from collections import Counter
from copy import deepcopy
from hashlib import file_digest, sha256
import json
from pathlib import Path
import struct
import sys
from zipfile import ZipFile

import numpy as np

WORK=Path(__file__).resolve().parent
ROOT=WORK.parent
sys.path.insert(0,str(ROOT/'tools'))
from append_static_glb import append,read
from bake_farmhouse_surfaces import coords,field,png
from bind_site_finishes import active_nodes,accessor

ARCHIVE_SHA='57301f2460585eab18e033362733e01b800844df8c697a302291fe4d84895388'
PARENT_HASHES='fa9efbe5619ba1077d6b90e3ceb5b74faa72536533e85521b2ee7903f9e78650'
PREFIX='org/beckenburg/sites/wld-16/roadhead/'
SIGNED=ROOT/'development/levels/rebuild/eight-pines-roadhead-pass'
PARENT='motor-lodge-south-bank'
STEM='motor-lodge-east-verge'
GLTF_TERRAIN='Saved editor geographic earthworks WLD-16'
PHYSICS_TERRAIN='terrain-site:surface'
SEAM_X=53.5
NORTH=15.5
SOUTH=59.5
ATLAS=(15.,52.75,60.,76.)
SIZE=(1536,768)
PLANTS={
    'level_camp_fern_refined':('baf6d26cf9ed1a302ff91830aa405d831b17a5e25a8bc59c2655774c38c8be61',
        [(24.7,.43,1.11,.9),(29.1,.72,.98,-.6),(33.7,.47,1.15,-1.1),(37.4,.61,1.09,.24),
         (43.7,.53,1.02,-1.9),(49.6,.58,1.16,1.3)]),
    'level_woodland_boulder':('4b24808d3fb3180d0f859ebc5f9c265a78558d5e5253a7e5fbd4294f2dd674e4',
        [(23.2,.51,1.05,.9),(27.7,.84,1.07,1.4),(32.1,.67,.91,-.42),(36.2,.67,1.01,.3),
         (40.8,.85,.87,1.17),(45.8,.62,1.06,.6),(51.1,.67,.91,.3)])}


def sha(data):
    return sha256(data).hexdigest()


def fragments(triangle):
    outside=[]
    inside=list(triangle)
    for index,value,direction in ((0,SEAM_X,1),(2,NORTH,1),(2,SOUTH,-1)):
        if not inside:break
        retain,remove=[],[]
        a=inside[-1]
        for b in inside:
            da=(a[index]-value)*direction
            db=(b[index]-value)*direction
            if (da<0)!=(db<0):
                intersection=a+(b-a)*(da/(da-db))
                intersection[index]=value
                retain.append(intersection)
                remove.append(intersection)
            (retain if db>=0 else remove).append(b)
            a=b
        if len(remove)>=3:outside.append(remove)
        inside=retain
    if len(inside)<3:return [triangle],[]
    points=np.asarray(inside)[:,:3]
    if abs(np.cross(points[1]-points[0],points[-1]-points[0])[1])<1e-8:
        if all(abs(np.cross(points[i]-points[0],points[i+1]-points[0])[1])<1e-8 for i in range(1,len(points)-1)):
            return [triangle],[]
    parts=[]
    for polygon in outside:
        for i in range(1,len(polygon)-1):
            piece=np.asarray([polygon[0],polygon[i],polygon[i+1]])
            if np.linalg.norm(np.cross(piece[1,:3]-piece[0,:3],piece[2,:3]-piece[0,:3]))>1e-8:
                parts.append(piece)
    return parts,inside


def input_geometry(source):
    doc,binary=read(source)
    (index,node,transform),=[p for p in active_nodes(doc) if p[1].get('name')==GLTF_TERRAIN]
    assert np.max(np.abs(transform-np.eye(4)))<1e-9
    stems=[]
    north,south,west={},{},{}
    for part in doc['meshes'][node['mesh']]['primitives']:
        attributes=part['attributes']
        data=np.column_stack([accessor(doc,binary,attributes[name]).astype(float)
                              for name in ('POSITION','NORMAL','TEXCOORD_0')])
        original=data[accessor(doc,binary,part['indices']).reshape((-1,3))]
        kept=[]
        for tri in original:
            remaining,section=fragments(tri)
            kept.extend(remaining)
            for x,y,z,*_ in section:
                if abs(x-SEAM_X)<1e-7:west[round(z,7)]=y
                if abs(z-NORTH)<1e-7:north[round(x,7)]=y
                if abs(z-SOUTH)<1e-7:south[round(x,7)]=y
        stems.append((part['material'],kept))
    for d in (north,south):assert min(d)==SEAM_X and max(d)==62,d
    assert min(west)==NORTH and max(west)==SOUTH,west
    return doc,binary,index,stems,north,south,west


def cross_section(z):
    # The two curved returns reach toward the existing margins of the utility loop.
    toe=55.63+.31*np.sin(.32*z-.9)+.20*np.sin(.72*z+1.3)+.14*np.sin(1.31*z)
    toe-=.52*np.exp(-((z-20.15)/2.5)**2)+.71*np.exp(-((z-53.9)/2.5)**2)
    toe-=.87*np.exp(-((z-19.25)/.93)**2)+.97*np.exp(-((z-54.72)/.96)**2)
    exposure=.19+.050*np.sin(.81*z)+.034*np.sin(1.93*z+.65)
    face=1.99+.105*np.sin(.55*z+.2)+.069*np.sin(1.73*z)
    rise=3.27+.53*np.sin(.43*z)+.36*np.sin(.93*z+1.2)+.24*np.sin(1.5*z)
    ridge=4.1+1.32*np.sin(.24*z-.45)+.69*np.sin(.53*z+.96)
    outer=66.8+2.7*np.sin(.16*z+.2)+1.15*np.sin(.34*z+.9)
    return toe,exposure,face,rise,ridge,outer


def smooth(x):
    c=np.clip(x,0,1)
    return c*c*(3-2*c)


def mesh(north,south,west):
    base=np.array([0,.07,.16,.26,.34,.385,.424,.463,.501,.54,.585,.645,.713,.785,.866,.935,1])
    sections=[]
    west_profile=np.array(sorted(west.items()))
    northern=np.array(sorted(north.items()))
    southern=np.array(sorted(south.items()))
    # Preserve real seam breaks. Skip redundant points along the flat court edge.
    necessary=[NORTH,SOUTH]
    for i in range(1,len(west_profile)-1):
        a,b,c=west_profile[i-1:i+2]
        if abs(b[1]-np.interp(b[0],(a[0],c[0]),(a[1],c[1])))>.00002:necessary.append(b[0])
    stations=sorted({round(v,7) for v in (*necessary,*np.arange(16.,59.5,1.05),18.,19.25,19.7,20.,20.5,
                                         53.5,54.,54.4,54.72,55.25,56.)})
    for z in stations:
        y0=np.interp(z,west_profile[:,0],west_profile[:,1])
        toe,exposure,face,rise,ridge,outer=cross_section(z)
        # Tiny crossfall moves surface runoff out of the service apron. The steep
        # face projects back over a continuous full-footprint shoulder.
        xx=[SEAM_X, SEAM_X+.32*(toe-SEAM_X),SEAM_X+.68*(toe-SEAM_X),toe,
            toe-.08*exposure,toe-.72*exposure,toe-exposure,toe-exposure,toe-exposure]
        yy=[y0,y0-.028,y0-.052,y0-.052,y0-.052+.17*face,y0-.052+.53*face,
            y0-.052+.73*face,y0-.052+.86*face,y0-.052+face]
        for f in (.17,.39,.68,1.):
            xx.append(toe-exposure+ridge*f)
            wave=(.29*np.sin(z*1.13+3*f)+.18*np.sin(.59*z))*np.sin(np.pi*f)
            yy.append(y0+face+(rise-face)*f**1.35+wave)
        for f in (.21,.46,.75,1.):
            xx.append(toe-exposure+ridge+(outer-toe+exposure-ridge)*f)
            yy.append(y0+rise*(1.-.38*f)+.29*np.sin(.55*z+f*3)*np.sin(np.pi*f))
        boundary=north if z==NORTH else south if z==SOUTH else ()
        fractions=np.array(sorted({*base,*((v-SEAM_X)/(62-SEAM_X) for v in boundary)}))
        x=np.interp(fractions,base,xx)
        y=np.interp(fractions,base,yy)
        # The keyed returns blend back to the original cross-sections at both ends.
        parent_x=SEAM_X+(62-SEAM_X)*fractions
        weight=smooth(min((z-NORTH)/4.,(SOUTH-z)/5.0))
        parent=northern if z<.5*(NORTH+SOUTH) else southern
        parent_y=np.interp(parent_x,parent[:,0],parent[:,1])
        parent_y+=y0-parent[0,1]
        sections.append((fractions,np.column_stack((x*weight+parent_x*(1-weight),y*weight+parent_y*(1-weight),
                                                    np.full(len(x),z)))))
    tris=[]
    for (af,a),(bf,b) in zip(sections,sections[1:]):
        i=j=0
        while i+1<len(a) or j+1<len(b):
            if j+1==len(b) or i+1<len(a) and af[i+1]<=bf[j+1]:
                tris.append(np.array([a[i],b[j],a[i+1]]));i+=1
            else:
                tris.append(np.array([a[i],b[j],b[j+1]]));j+=1
    return sections,tris


def normals(triangle):
    direction=np.cross(triangle[1]-triangle[0],triangle[2]-triangle[0])
    magnitude=np.linalg.norm(direction)
    assert magnitude>1e-8,triangle
    return direction/magnitude


def bake(target):
    (s,u),_,_=coords(ATLAS,SIZE)
    toe,exposure,face,_,_,_=cross_section(s)
    out=u-toe
    lip=.57*face-exposure
    macro=field(s,u,.92,413)-.5
    grains=field(s,u,.092,845)-.5
    grit=field(s,u,.037,625)-.5
    earthy=field(s,u,.22,519)-.5
    wood=field(s,u,.44,271)-.5
    wash=.53*np.sin(13*(out+.19*np.sin(.66*s)+.16*macro))+.25*np.sin(29*(out+.09*earthy))
    clay=np.asarray((151,120,88),dtype=float)+(51*macro+27*earthy+25*grains+19*grit)[:,:,None]
    clay+=wash[:,:,None]*np.asarray((15,14,11))
    quarry=np.clip((wood+earthy*.35-.015)/.23,0,1)
    clay-=quarry[:,:,None]*np.asarray((26,19,6))
    roots=np.exp(-((out-lip-.13*np.sin(s*1.31)-.16*macro)/.21)**2)
    clay-=roots[:,:,None]*np.asarray((21,17,12))
    leaf=np.asarray((81,105,55),dtype=float)+(39*macro+26*earthy+17*grains+10*grit)[:,:,None]*np.asarray((1,.9,.7))
    scarp=smooth((out+.23)/.39)*smooth((lip+.27-out)/.31)
    moss=smooth((out-lip+.23+.61*np.maximum(0,macro+earthy*.49))/.33)*smooth((wood+.19)/.36)
    scarp*=1-.62*moss
    earth=leaf*(1-scarp[:,:,None])+clay*scarp[:,:,None]
    verge=(1-smooth((out+.44+.09*macro)/.33))*smooth((out+2.3)/1.5)
    gravel=np.asarray((104,100,85),dtype=float)+(22*macro+19*earthy+24*grains+38*grit)[:,:,None]
    gravel[:, :, 1]+=6*np.maximum(0,wood)
    texture=earth*(1-verge[:,:,None])+gravel*verge[:,:,None]
    target.write_bytes(png(np.clip(np.round(texture),0,255).astype('u1')))


def model(doc,binary,node_index,kept,bank,texture,target):
    doc=deepcopy(doc)
    data=bytearray(binary)
    def view(block,target_id=None):
        data.extend(b'\0'*(-len(data)%4))
        item={'buffer':0,'byteOffset':len(data),'byteLength':len(block)}
        if target_id:item['target']=target_id
        doc['bufferViews'].append(item)
        data.extend(block)
        return len(doc['bufferViews'])-1
    def pack(array,kind,component,target_id):
        row={'bufferView':view(array.tobytes(),target_id),'count':len(array),'type':kind,'componentType':component}
        if kind=='VEC3':row.update(min=array.min(axis=0).tolist(),max=array.max(axis=0).tolist())
        doc['accessors'].append(row)
        return len(doc['accessors'])-1
    def primitive(material,triangles):
        rows=np.concatenate(triangles).astype('<f4')
        attrs=dict(POSITION=pack(rows[:,:3],'VEC3',5126,34962),NORMAL=pack(rows[:,3:6],'VEC3',5126,34962),
                   TEXCOORD_0=pack(rows[:,6:8],'VEC2',5126,34962))
        return dict(attributes=attrs,indices=pack(np.arange(len(rows),dtype='<u4'),'SCALAR',5125,34963),material=material)
    embedded=texture.read_bytes()
    doc['images'].append(dict(bufferView=view(embedded),mimeType='image/png',name='Eight Pines service-cut red shale and gravel'))
    doc['samplers'].append(dict(magFilter=9729,minFilter=9987,wrapS=33071,wrapT=33071))
    doc['textures'].append(dict(sampler=len(doc['samplers'])-1,source=len(doc['images'])-1))
    doc['materials'].append(dict(name='Beckenburg site finish / Eight Pines / service-cut red shale and gravel',
        pbrMetallicRoughness=dict(baseColorTexture=dict(index=len(doc['textures'])-1),metallicFactor=0,roughnessFactor=.94)))
    extra=[]
    s0,u0,s1,u1=ATLAS
    for tri in bank:
        n=normals(tri)
        coordinates=np.column_stack(((tri[:,2]-s0)/(s1-s0),(tri[:,0]+.57*tri[:,1]-u0)/(u1-u0)))
        extra.append(np.column_stack((tri,np.broadcast_to(n,(3,3)),coordinates)))
    elements=[primitive(material,triangles) for material,triangles in kept]
    elements.append(primitive(len(doc['materials'])-1,extra))
    doc['nodes'][node_index]['mesh']=len(doc['meshes'])
    doc['meshes'].append(dict(name='Eight Pines native terrain with south roadhead and east service cut',primitives=elements))
    doc['buffers'][0]['byteLength']=len(data)
    data.extend(b'\0'*(-len(data)%4))
    header=json.dumps(doc,separators=(',',':'),ensure_ascii=False).encode()
    header+=b' '*(-len(header)%4)
    target.write_bytes(struct.pack('<III',0x46546c67,2,12+8+len(header)+8+len(data))+
        struct.pack('<II',len(header),0x4e4f534a)+header+struct.pack('<II',len(data),0x004e4942)+data)
    assert data[:len(binary)]==binary


def elevation(triangles,x,z):
    ground=[]
    for tri in triangles:
        if min(tri[:,0])>x or max(tri[:,0])<x or min(tri[:,2])>z or max(tri[:,2])<z:continue
        a,b,c=tri[:,[0,2]]
        u,v=b-a,c-a
        det=u[0]*v[1]-u[1]*v[0]
        if abs(det)<1e-9:continue
        p=np.array([x,z])-a
        g=(v[1]*p[0]-v[0]*p[1])/det
        h=(u[0]*p[1]-u[1]*p[0])/det
        if g>=-1e-7 and h>=-1e-7 and g+h<=1+1e-7:ground.append((1-g-h)*tri[0,1]+g*tri[1,1]+h*tri[2,1])
    assert ground,(x,z)
    return max(ground)


def plant_crest(out,source,bank,output):
    receipts=[]
    collision=[]
    for index,(name,(digest,positions)) in enumerate(PLANTS.items()):
        asset=ROOT/'assets/runtime/models'/(name+'.glb')
        assert sha(asset.read_bytes())==digest
        temporary=out/f'resource-merge-{index}.glb'
        append(source,asset,temporary,reuse_embedded_images=True)
        doc,blob=read(temporary)
        scene=doc['scenes'][doc.get('scene',0)]['nodes']
        original=scene.pop()
        base=doc['nodes'][original]
        assert 'mesh' in base and 'children' not in base
        definition,part_blob=read(asset)
        (_,local,frame),=[entry for entry in active_nodes(definition) if 'mesh' in entry[1]]
        raw=[]
        for part in definition['meshes'][local['mesh']]['primitives']:
            vertices=accessor(definition,part_blob,part['attributes']['POSITION']).astype(float)
            actual=vertices@frame[:3,:3].T+frame[:3,3]
            face_ids=accessor(definition,part_blob,part['indices']).reshape(-1,3)
            raw.extend(actual[face_ids])
        lower_y=min(float(np.min(t[:,1])) for t in raw)
        for placement,(z,behind,scale,heading) in enumerate(positions,1):
            toe,overhang,*_=cross_section(z)
            x=toe-overhang+behind
            soil=elevation(bank,x,z)
            rock=name.endswith('boulder')
            y=soil-(.163 if rock else lower_y*scale+.055)
            cs,sn=np.cos(heading)*scale,np.sin(heading)*scale
            transform=np.array([[cs,0,sn,x],[0,scale,0,y],[-sn,0,cs,z],[0,0,0,1]])
            actual=transform@frame
            stem=f'Eight Pines service verge {"boulder" if rock else "fern"} {placement:02d}'
            scene.append(len(doc['nodes']))
            doc['nodes'].append(dict(name=stem,mesh=base['mesh'],matrix=actual.T.reshape(-1).tolist(),
                                     extras=dict(source_asset=name,role='rooted east service slope')))
            receipts.append(dict(asset=name,sha256=digest,node=stem,center=[x,y,z],sampled_ground_y=soil,
                                 buried_vertex_y=y+lower_y*scale,scale=scale,heading=heading,faces=len(raw)))
            if rock:
                posed=[tri@transform[:3,:3].T+transform[:3,3] for tri in raw]
                collision.append((stem,posed))
        source=output if index==len(PLANTS)-1 else out/'verge-with-ferns.glb'
        header=json.dumps(doc,separators=(',',':'),ensure_ascii=False).encode()
        header+=b' '*((-len(header)%4))
        source.write_bytes(struct.pack('<III',0x46546c67,2,12+8+len(header)+8+len(blob))+
            struct.pack('<II',len(header),0x4e4f534a)+header+struct.pack('<II',len(blob),0x004e4942)+blob)
        temporary.unlink()
    return receipts,collision


def physics(data,bank,rocks,target):
    magic,count,total=struct.unpack_from('>III',data)
    assert magic==0x48435332
    at=12
    pieces=[]
    stats=Counter()
    for i in range(count):
        start=at
        size,=struct.unpack_from('>H',data,at)
        at+=2
        name=data[at:at+size].decode()
        at+=size
        header=at
        closed,faces=struct.unpack_from('>BI',data,at)
        at+=5
        stop=at+37*faces
        if name!=PHYSICS_TERRAIN:
            pieces.append((faces,data[start:stop]))
            stats['other_components_exact']+=1
            at=stop
            continue
        rows=[]
        for loc in range(at,stop,37):
            record=data[loc:loc+37]
            values=struct.unpack('>9fB',record)
            triangle=np.asarray(values[:9]).reshape((3,3))
            kept,replaced=fragments(triangle)
            if not replaced:
                rows.append(record)
                stats['original_terrain_records_exact']+=1
                if min(triangle[:,2])>=72:stats['south_roadhead_records_exact']+=1
                continue
            stats['original_terrain_records_intersecting_cut']+=1
            for piece in kept:
                rows.append(struct.pack('>9fB',*piece.reshape(-1),values[-1]))
                stats['original_terrain_records_clipped']+=1
        for tri in bank:
            n=normals(tri)
            support=n[1]>0 and np.linalg.norm(n[[0,2]])<=.20*n[1]
            if not support:stats['east_nonwalkable_ground']+=1
            rows.append(struct.pack('>9fB',*tri.reshape(-1),7 if support else 6))
        pieces.append((len(rows),data[start:header]+struct.pack('>BI',closed,len(rows))+b''.join(rows)))
        stats['east_triangles']=len(bank)
        stats['total_terrain_triangles']=len(rows)
        at=stop
    assert at==len(data) and stats['other_components_exact']==277
    assert stats['south_roadhead_records_exact']==1116,stats
    for name,triangles in rocks:
        label=name.encode()
        rows=b''.join(struct.pack('>9fB',*tri.reshape(-1),6) for tri in triangles)
        pieces.append((len(triangles),struct.pack('>H',len(label))+label+struct.pack('>BI',0,len(triangles))+rows))
    stats['grounded_rock_components_added']=len(rocks)
    target.write_bytes(struct.pack('>III',magic,len(pieces),sum(n for n,p in pieces))+b''.join(p for n,p in pieces))
    return dict(stats)


def build(out,archive_path):
    out.mkdir(parents=True,exist_ok=True)
    authority=(SIGNED/'source-hashes.tsv').read_bytes()
    assert sha(authority)==PARENT_HASHES
    resources=dict(line.split('\t') for line in authority.decode().splitlines())
    for name,digest in resources.items():
        assert sha((SIGNED/name).read_bytes())==digest,name
    if archive_path:
        with archive_path.open('rb') as f:assert file_digest(f,'sha256').hexdigest()==ARCHIVE_SHA
        with ZipFile(archive_path) as archive:
            for name in (*resources,'source-hashes.tsv'):
                assert archive.read(PREFIX+name)==(SIGNED/name).read_bytes(),name
    doc,blob,node,kept,north,south,west=input_geometry(SIGNED/(PARENT+'.glb'))
    sections,bank=mesh(north,south,west)
    texture=out/'service-cut-albedo.png'
    geometry=out/(STEM+'.glb')
    hcs=out/(STEM+'.hcs2')
    bake(texture)
    terrain=out/'terrain-without-plants.glb'
    model(doc,blob,node,kept,bank,texture,terrain)
    placements,rock_collision=plant_crest(out,terrain,bank,geometry)
    stats=physics((SIGNED/(PARENT+'.hcs2')).read_bytes(),bank,rock_collision,hcs)
    terrain.unlink()
    (out/'verge-with-ferns.glb').unlink()
    original=(SIGNED/'runtime-input.tsv').read_bytes()
    header,_,payload=original.partition(b'\n')
    eol=b'\r\n' if header.endswith(b'\r') else b'\n'
    (out/'runtime-input.tsv').write_bytes(f'SOURCE\t{sha(geometry.read_bytes())}\t{sha(hcs.read_bytes())}'.encode()+eol+payload)
    (out/'door-schedule.tsv').write_bytes((SIGNED/'door-schedule.tsv').read_bytes())
    signatures={name:sha((out/name).read_bytes()) for name in (geometry.name,hcs.name,'runtime-input.tsv','door-schedule.tsv')}
    (out/'source-hashes.tsv').write_text(''.join(f'{name}\t{digest}\n' for name,digest in signatures.items()),encoding='utf8',newline='\n')
    receipt=dict(parent=ARCHIVE_SHA,limits=dict(west=SEAM_X,north=NORTH,south=SOUTH),
                 sections=len(sections),triangles=stats,crest_placements=placements,texture_size=list(SIZE),signed=signatures)
    (out/'construction.json').write_text(json.dumps(receipt,indent=2)+'\n',encoding='utf8')
    print(json.dumps(receipt,indent=2))


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output',type=Path,required=True)
    parser.add_argument('--archive',type=Path,help='Optional immutable 70d7bf18 parent JAR for additional byte checks')
    options=parser.parse_args()
    build(options.output,options.archive)
