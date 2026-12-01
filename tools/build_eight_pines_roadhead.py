"""Regrade the exact Eight Pines south margin with a physical roadside cutting."""
import argparse
from collections import Counter
from copy import deepcopy
from hashlib import file_digest, sha256
import json
import math
from pathlib import Path
import struct
import sys
import zipfile

import numpy as np

ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/'tools'))
from append_static_glb import read
from bake_farmhouse_surfaces import coords, field, png
from bind_site_finishes import active_nodes, accessor

SIGNED=ROOT/'development/levels/rebuild/eight-pines-laundry-pass'
OLD='motor-lodge-laundry'
STEM='motor-lodge-south-bank'
JOIN=72.
GLTF_TERRAIN='Saved editor geographic earthworks WLD-16'
PHYSICS_TERRAIN='terrain-site:surface'
SOURCE_PREFIX='org/beckenburg/sites/wld-16/laundry/'
SOURCE_ARCHIVE='290c0f43cd6d351743e17c9e71db89c4e470629ca6c5d4e865c914f3c73d0cd6'
SOURCE_HASHES='4eb7157b00597975fc255e19463a59a46dfb7d52e24977ebd45f8cf41421f8e7'
ATLAS=(-4.,72.,67.,98.)
ATLAS_SIZE=(1536,640)


def hash_bytes(data):
    return sha256(data).hexdigest()


def cut_triangle(vertices):
    if max(v[2] for v in vertices)<=JOIN:
        return [vertices]
    if min(v[2] for v in vertices)>=JOIN:
        return []
    keep=[]
    a=vertices[-1]
    for b in vertices:
        if (a[2]<JOIN)!=(b[2]<JOIN):
            cut=a+(b-a)*(JOIN-a[2])/(b[2]-a[2])
            cut[2]=JOIN
            keep.append(cut)
        if b[2]<JOIN:
            keep.append(b)
        a=b
    return [np.asarray([keep[0],keep[i],keep[i+1]]) for i in range(1,len(keep)-1)]


def slope_parameters(x):
    turnout=np.exp(-((x-29.2)/2.25)**2)
    toe=72.89+.50*turnout+.24*np.sin(.29*x-.65)+.10*np.sin(.97*x)
    cut_depth=.160+.040*np.sin(.89*x+1.4)+.020*np.sin(2.60*x)
    cut_height=1.93+.095*np.sin(.71*x-.3)+.065*np.sin(1.67*x+1.7)
    climb=4.4+1.3*np.sin(.23*x+.1)+.58*np.sin(.78*x+1.1)
    peak=3.37+.63*np.sin(.39*x+1.4)+.41*np.sin(.98*x-.3)+.28*np.sin(1.75*x)
    sweep=87+2.6*np.sin(.19*x+.4)+1.9*np.sin(.33*x-1.2)
    return toe,cut_depth,cut_height,climb,peak,sweep


def road_distance(x,z):
    base=26.8+1.17*(z-71.6)+.83*np.maximum(0,z-71.6)**1.2
    fade=np.clip((73.98-z)/.69,0,1)
    edge=2.12-.82*np.clip((z-72)/1.5,0,1)
    return np.clip((edge+.3-np.abs(x-base))/.60,0,1)*fade


def seal_material(path):
    (x,z),_,_=coords(ATLAS,ATLAS_SIZE)
    toe,cut_depth,cut_height,_,_,_=slope_parameters(x)
    offset=z-toe
    lip=-cut_depth+.7*cut_height
    patch=field(x,z,.85,914)-.5
    silt=field(x,z,.21,118)-.5
    stone=field(x,z,.074,97)-.5
    fine=field(x,z,.036,243)-.5
    tuft=field(x,z,.51,719)
    ground=np.clip((offset+.12)/.27,0,1)*np.clip((lip+.31-offset)/.34,0,1)
    shoulders=np.clip((tuft-.44)/.37,0,1)
    grass=np.asarray((87,103,58),dtype=float)+(31*patch+16*silt+18*stone+9*fine)[:,:,None]*np.asarray((.91,1.,.81))
    grass+=shoulders[:,:,None]*np.asarray((12,13,4))
    rock_bank=np.asarray((135,109,83),dtype=float)+(41*patch+26*silt+33*stone+16*fine)[:,:,None]
    bent=offset-.20*np.sin(x*.83)-.15*patch-.08*silt
    strata=(.55*np.sin(21*bent)+.32*np.sin(41*bent)+.13*np.sin(89*bent))*np.clip(.74+.63*patch,0,1)
    rock_bank+=strata[:,:,None]*np.asarray((17,16,14))
    shale=np.clip((patch+.48*silt+.06)/.27,0,1)
    rock_bank-=shale[:,:,None]*np.asarray((18,12,3))
    roots=np.exp(-((offset-lip+.14+.25*np.sin(x*.93))/.23)**2)*np.maximum(0,tuft-.39)
    rock_bank-=roots[:,:,None]*np.asarray((53,45,30))
    lower=np.clip(ground*(.94-.50*roots),0,1)
    terrain=grass*(1-lower[:,:,None])+rock_bank*lower[:,:,None]
    road=road_distance(x,z)*np.clip(.98+.20*silt+.14*stone,0,1)*np.clip((.11-offset)/.13,0,1)
    lane=np.asarray((150,137,114),dtype=float)+(19*patch+25*stone+39*fine)[:,:,None]
    verge=np.exp(-(((offset+.33+.10*patch)/.35)**2))*np.maximum(0,.42+patch)
    terrain-=verge[:,:,None]*np.asarray((15,12,7))
    texture=terrain*(1-road[:,:,None])+lane*road[:,:,None]
    path.write_bytes(png(np.clip(np.round(texture),0,255).astype('u1')))


def normal(triangle):
    vector=np.cross(triangle[1,:3]-triangle[0,:3],triangle[2,:3]-triangle[0,:3])
    length=np.linalg.norm(vector)
    assert length>1e-8
    return vector/length


def fragment(source):
    d,data=read(source)
    located=[(i,n,m) for i,n,m in active_nodes(d) if n.get('name')==GLTF_TERRAIN]
    (index,node,pose),=located
    original=d['meshes'][node['mesh']]['primitives']
    seam={}
    kept=[]
    for part in original:
        attrs=part['attributes']
        local=accessor(d,data,attrs['POSITION']).astype(float)
        positions=local@pose[:3,:3].T+pose[:3,3]
        normals=accessor(d,data,attrs['NORMAL']).astype(float)@np.linalg.inv(pose[:3,:3])
        normals/=np.linalg.norm(normals,axis=1)[:,None]
        uvs=accessor(d,data,attrs['TEXCOORD_0']).astype(float) if 'TEXCOORD_0' in attrs else positions[:,[0,2]]*.20
        rows=np.concatenate((positions,normals,uvs),axis=1)
        ids=accessor(d,data,part['indices']).reshape((-1,3))
        triangles=[]
        for corners in rows[ids]:
            for piece in cut_triangle(corners):
                triangles.append(piece)
                for x,y,z,*_ in piece:
                    if abs(z-JOIN)<1e-6:
                        key=round(x,5)
                        assert key not in seam or abs(seam[key][1]-y)<.001,(key,y,seam.get(key))
                        seam[key]=(x,y,JOIN)
        kept.append((part['material'],triangles))
    return d,data,index,kept,np.array([seam[key] for key in sorted(seam)])


def mesh_bank(seam):
    x,y,z=seam.T
    toe,cut_depth,cut_height,climb,peak,outer=slope_parameters(x)
    rows=[seam]
    for fraction in (.34,.68,1.):
        q=z+(toe-z)*fraction
        into=y-.016*np.sin(math.pi*fraction)*(1-road_distance(x,q))
        rows.append(np.column_stack((x,into,q)))
    for f,overhang in ((.18,.07),(.48,.72),(.68,1.),(.86,1.),(1.,1.)):
        # The projecting shale ledge meets the jumping capsule while its full landing footprint remains on the toe.
        rows.append(np.column_stack((x,y+cut_height*f,toe-cut_depth*overhang)))
    for f in (.12,.29,.48,.72,1.):
        q=toe-cut_depth+climb*f
        rise=cut_height+(peak-cut_height)*f**1.15
        hummocks=(.31*np.sin(1.1*x+1.7*f)+.24*np.sin(.51*x+.7))*np.sin(math.pi*f)
        xoff=.14*np.sin(x*.21+.9)*f
        rows.append(np.column_stack((x+xoff,y+rise+hummocks,q)))
    for f in (.12,.29,.51,.72,1.):
        base=toe-cut_depth+climb
        q=base+(outer-base)*f
        roll=peak*(1.-.34*f)+.43*np.sin(.19*x+.69*q)*np.sin(math.pi*f)
        excursion=.14*np.sin(x*.21+.9)*(1-f)+(x-31)/31*(2.1*f**1.5)+.44*np.sin(x*.28)*f
        rows.append(np.column_stack((x+excursion,y+roll,q)))
    tris=[]
    for a,b in zip(rows,rows[1:]):
        for i in range(len(a)-1):
            tris.extend((np.array([a[i],b[i],a[i+1]]),np.array([a[i+1],b[i],b[i+1]])))
    return rows,tris


def add_terrain(doc,old,terrain_node,kept,bank,pngfile,out):
    d=deepcopy(doc);data=bytearray(old)
    def view(block,target=None):
        data.extend(b'\0'*(-len(data)%4))
        row={'buffer':0,'byteOffset':len(data),'byteLength':len(block)}
        if target is not None:row['target']=target
        d['bufferViews'].append(row)
        data.extend(block)
        return len(d['bufferViews'])-1

    def packed(array,kind,component,target):
        row={'bufferView':view(array.tobytes(),target),'count':len(array),'type':kind,'componentType':component}
        if kind=='VEC3' and target==34962:
            row['min']=array.min(axis=0).tolist()
            row['max']=array.max(axis=0).tolist()
        d['accessors'].append(row)
        return len(d['accessors'])-1

    def primitive(material,full):
        raw=np.concatenate(full,axis=0).astype('<f4')
        pos=packed(raw[:,:3],'VEC3',5126,34962)
        nrm=packed(raw[:,3:6],'VEC3',5126,34962)
        uv=packed(raw[:,6:8],'VEC2',5126,34962)
        ix=packed(np.arange(len(raw),dtype='<u4'),'SCALAR',5125,34963)
        return {'attributes':{'POSITION':pos,'NORMAL':nrm,'TEXCOORD_0':uv},'indices':ix,'material':material}

    nodes=d['nodes']
    terr=nodes[terrain_node]
    for key in ('translation','rotation','scale','matrix'):
        terr.pop(key,None)
    texture_name='Eight Pines south roadside terrain albedo'
    d.setdefault('images',[]).append({'bufferView':view(pngfile.read_bytes()),'mimeType':'image/png','name':texture_name})
    d.setdefault('samplers',[]).append({'magFilter':9729,'minFilter':9987,'wrapS':33071,'wrapT':33071})
    d.setdefault('textures',[]).append({'sampler':len(d['samplers'])-1,'source':len(d['images'])-1})
    d['materials'].append({'name':'Beckenburg site finish / Eight Pines / folded roadside gravel and shale',
        'pbrMetallicRoughness':{'baseColorTexture':{'index':len(d['textures'])-1},'metallicFactor':0,'roughnessFactor':.92}})
    bank_mat=len(d['materials'])-1
    elements=[primitive(mat,tris) for mat,tris in kept]
    x0,z0,x1,z1=ATLAS
    new=[]
    for triangle in bank:
        n=normal(triangle)
        assert n[1]>0 or n[2]<-.65
        # Give the steep faces real unfolded atlas area instead of smearing a top projection.
        unfolded=triangle[:,2]+.7*triangle[:,1]
        coords=np.column_stack(((triangle[:,0]-x0)/(x1-x0),(unfolded-z0)/(z1-z0)))
        new.append(np.column_stack((triangle,np.broadcast_to(n,(3,3)),coords)))
    elements.append(primitive(bank_mat,new))
    terr['mesh']=len(d['meshes'])
    d['meshes'].append({'name':'Eight Pines regraded roadside terrain','primitives':elements})
    d['buffers'][0]['byteLength']=len(data)
    data.extend(b'\0'*(-len(data)%4))
    header=json.dumps(d,ensure_ascii=False,separators=(',',':')).encode()
    header+=b' '*(-len(header)%4)
    out.write_bytes(struct.pack('<III',0x46546C67,2,12+8+len(header)+8+len(data))+
        struct.pack('<II',len(header),0x4E4F534A)+header+struct.pack('<II',len(data),0x004E4942)+data)
    assert data[:len(old)]==old


def modify_physics(source,bank,output):
    raw=source.read_bytes()
    magic,count,total=struct.unpack_from('>III',raw)
    cursor=12
    rebuilt=[]
    retained=Counter()
    for _ in range(count):
        start=cursor
        length,=struct.unpack_from('>H',raw,cursor)
        cusp=cursor+2+length
        name=raw[cursor+2:cusp].decode()
        closed,faces=struct.unpack_from('>BI',raw,cusp)
        cursor=cusp+5+37*faces
        if name!=PHYSICS_TERRAIN:
            rebuilt.append((faces,raw[start:cursor]))
            retained['components_exact']+=1
            continue
        terrain=[]
        for j in range(faces):
            at=cusp+5+37*j
            row=struct.unpack_from('>9fB',raw,at)
            points=np.asarray(row[:9]).reshape(3,3)
            flags=row[-1]
            if max(points[:,2])<=JOIN:
                terrain.append(raw[at:at+37])
                retained['terrain_triangles_exact']+=1
            else:
                for tri in cut_triangle(points):
                    if np.linalg.norm(np.cross(tri[1]-tri[0],tri[2]-tri[0]))<=1e-9:continue
                    terrain.append(struct.pack('>9fB',*tri.reshape(-1),flags))
                    retained['terrain_triangles_clipped_added']+=1
        for tri in bank:
            n=normal(tri)
            flags=7 if n[1]>0 and np.linalg.norm(n[[0,2]])<=.20*n[1] else 6
            if flags==6:retained['nonwalkable_natural_bank_triangles']+=1
            terrain.append(struct.pack('>9fB',*tri.reshape(-1),flags))
        rebuilt.append((len(terrain),raw[start:cusp]+struct.pack('>BI',closed,len(terrain))+b''.join(terrain)))
        retained['terrain_candidate_triangles']=len(terrain)
        retained['terrain_source_triangles']=faces
    assert cursor==len(raw) and retained['components_exact']==277,retained
    output.write_bytes(struct.pack('>III',magic,count,sum(c for c,_ in rebuilt))+b''.join(block for _,block in rebuilt))
    return retained


def build(output,archive_path):
    output.mkdir(parents=True,exist_ok=True)
    authority=(SIGNED/'source-hashes.tsv').read_bytes()
    assert hash_bytes(authority)==SOURCE_HASHES
    inputs=dict(line.split('\t') for line in authority.decode().splitlines())
    for name,digest in inputs.items():
        assert hash_bytes((SIGNED/name).read_bytes())==digest,name
    if archive_path:
        with archive_path.open('rb') as stream:
            assert file_digest(stream,'sha256').hexdigest()==SOURCE_ARCHIVE
        with zipfile.ZipFile(archive_path) as archive:
            for name in (*inputs,'source-hashes.tsv'):
                assert archive.read(SOURCE_PREFIX+name)==(SIGNED/name).read_bytes(),name
    original,oldbin,terrain,kept,seam=fragment(SIGNED/(OLD+'.glb'))
    assert abs(seam[0,0])<.001 and abs(seam[-1,0]-62)<.001,len(seam)
    rows,bank=mesh_bank(seam)
    model,physics=(output/(STEM+ext) for ext in ('.glb','.hcs2'))
    pngfile=output/'roadside-gravel-shale.png'
    seal_material(pngfile)
    add_terrain(original,oldbin,terrain,kept,bank,pngfile,model)
    retained=modify_physics(SIGNED/(OLD+'.hcs2'),bank,physics)
    old_layout=(SIGNED/'runtime-input.tsv').read_bytes()
    header,_,layout=old_layout.partition(b'\n')
    ending=b'\r\n' if header.endswith(b'\r') else b'\n'
    (output/'runtime-input.tsv').write_bytes(f'SOURCE\t{hash_bytes(model.read_bytes())}\t{hash_bytes(physics.read_bytes())}'.encode()+ending+layout)
    (output/'door-schedule.tsv').write_bytes((SIGNED/'door-schedule.tsv').read_bytes())
    signed={member:hash_bytes((output/member).read_bytes()) for member in (model.name,physics.name,'runtime-input.tsv','door-schedule.tsv')}
    (output/'source-hashes.tsv').write_text(''.join(f'{name}\t{digest}\n' for name,digest in signed.items()),encoding='utf8',newline='\n')
    details=dict(source='290c0f43 exact published laundry map', seam_z=JOIN,seam_vertices=len(seam),atlas=ATLAS,
        atlas_dimensions=ATLAS_SIZE,bank_rows=len(rows),new_bank_triangles=len(bank),max_ground_y_m=float(np.max(rows,axis=(0,1))[1]),
        retained_and_clipped=dict(retained),signed=signed)
    (output/'construction.json').write_text(json.dumps(details,indent=2)+'\n',encoding='utf8',newline='\n')
    print(json.dumps(details,indent=2))


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output',type=Path,required=True)
    parser.add_argument('--archive',type=Path,help='Optional immutable parent archive for an additional byte check')
    parameters=parser.parse_args()
    build(parameters.output,parameters.archive)
