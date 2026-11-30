"""Bake measured church materials onto the signed St. Brigid furnished scene."""

from argparse import ArgumentParser
from collections import Counter
from hashlib import sha256
from math import ceil
from pathlib import Path
import json
import re
import sys

import numpy as np

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT/'tools'))
from append_static_glb import read
from bake_blackthorn_kitchen_floor import png
from bind_site_finishes import Projection, accessor, active_nodes, bind
from build_parish_chancel_arch import table, verified_base

REBUILD = ROOT/'development/levels/rebuild'
BASE = REBUILD/'parish-service-furnishing-pass'
OUTPUT = ROOT/'build/parish-site-finish'
STEM = 'parish-site-finishes'
PREFIX = 'Beckenburg site finish / Parish / '
CONCEPT = ROOT/'assets/concept-art/v001/04-environments/church-environment-original.png'
NAVE_ROUTES = REBUILD/'parish-nave-fit-pass/routes.tsv'
PLAN = {
    'belfry slate': (3.12,2.24,512,384),
    'honey limestone ashlar': (4.32,2.80,512,336),
    'crypt rubble stone': (3.30,2.70,384,320),
    'lime plaster vault web': (3.60,3.40,384,352),
    'carved limestone dressings': (3.00,2.40,384,304),
    'old oak boards': (2.52,3.60,384,384),
    'service quarry tile': (2.40,2.40,384,384),
    'worn limestone flags': (3.60,3.20,384,352),
}
FLOORS = {
    'nave':'processional paving', 'chancel':'altar paving', 'chapel':'chapel quarry tile',
    'office':'office oak', 'consultation':'consultation oak', 'vestry':'vestry oak',
    'vestry-wash':'basin quarry tile', 'vestments':'vestment oak',
}
WOOD_ROOMS = {'office','consultation','records','vestry','vestments','organ-service','choir','music-archive','confessional'}
WET_ROOMS = {'vestry-wash','parish-wc'}
STONE = re.compile(r'wall|masonry|pillar|parapet|ashlar|jamb|lintel|header|pier region|buttress|gable|eave closure|fascia')
TREAD = re.compile(r'tread|flight|stair landing|sill region|porch|threshold|plinth|bay complete plate|ceiling cap|floor ')
KEEP = re.compile(r'candle flame|candle stand|stained .* pane|lead lattice|fit .*pew|fit .*altar|votive stand|terrain|native door')
FITTINGS = re.compile(r'parish .*(?:pew|altar|candle stand|votive stand|wardrobe|wash|basin|desk|cabinet|chair|side table|linen press)')


def digest(path):
    return sha256(path.read_bytes()).hexdigest()


def hex_color(text):
    return np.frombuffer(bytes.fromhex(text),dtype=np.uint8).astype(np.float64)


def palette(dark,light,blend):
    return hex_color(dark) + (hex_color(light)-hex_color(dark))*np.clip(blend,0,1)[...,None]


def noise(x,y,frequency):
    qx,qy = x*frequency,y*frequency
    i,j = np.floor(qx),np.floor(qy)
    u,v = qx-i,qy-j
    u,v = u*u*(3-2*u),v*v*(3-2*v)
    return ((1-u)*hash01(i,j)+u*hash01(i+1,j))*(1-v)+((1-u)*hash01(i,j+1)+u*hash01(i+1,j+1))*v-.5


def hash01(i,j):
    return np.mod(np.sin(i*57.711+j*151.71+4.779)*43745.83,1)


def cell(x,y,w,h,joint_width,bond=2):
    j = np.floor(y/h)
    x = x+np.mod(j,bond)*w/bond
    i = np.floor(x/w)
    u,v = np.mod(x,w),np.mod(y,h)
    edge = np.minimum(np.minimum(u,w-u), np.minimum(v,h-v))
    seam = 1-np.clip((edge-.36*joint_width)/joint_width,0,1)
    return seam,hash01(i,j)-.5,u,v


def coordinates(w,h,width,height):
    return np.meshgrid((np.arange(w)+.5)*width/w,(np.arange(h)+.5)*height/h)


def blend(color,under,mask):
    return color*(1-mask[...,None])+under*mask[...,None]


def ashlar(name,x,y,low,high):
    rows = {
        'honey limestone ashlar':(.72,.28,.012,'554a3a','a89672','766d58'),
        'crypt rubble stone':(.55,.30,.014,'484739','92846a','595848'),
        'belfry slate':(.312,.224,.007,'3d322b','736456','403831'),
        'carved limestone dressings':(.60,.48,.007,'978660','dac698','958565'),
    }
    w,h,g,base,top,grout = rows[name]
    warp = .004*high if name=='crypt rubble stone' else 0
    seam,tone,_,v = cell(x+warp,y,w,h,g)
    pits = np.maximum(0,high-.35)
    colors = palette(base,top,.56+.25*low+.26*high+.31*tone)
    colors = blend(colors,hex_color(grout),seam*.86)
    height = .001*high-.0034*seam-.001*pits
    if name=='belfry slate':
        overlap = np.exp(-np.abs(v-.19)/.016)
        colors = blend(colors,hex_color('413731'),.16*overlap)
        height += .0016*overlap
    return colors,height


def timber(x,y,low,high):
    column = np.floor(x/.21)
    length = 1.43+1.24*hash01(column,18.17)
    longitudinal = y + length*hash01(column,27.81)
    row = np.floor(longitudinal/length)
    u,v=np.mod(x,.21),np.mod(longitudinal,length)
    edge = np.minimum(np.minimum(u,.21-u),np.minimum(v,length-v))
    seam = 1-np.clip((edge-.002)/.009,0,1)
    grain = .092*np.sin(112*x+np.sin(y*3.2)+low*3.5)+.046*np.sin(243*x+high*3)
    tone = hash01(column,row)-.5
    color = palette('4c3223','ad7448',.55+.27*low+.43*tone+grain)
    return blend(color,hex_color('523a29'),seam*.78),-.0021*seam+.0011*grain


def pigment(name,x,y):
    low,high = noise(x,y,.85),noise(x,y,12.6)
    if name in STONE_TEXTURES:
        return ashlar(name,x,y,low,high)
    if name == 'lime plaster vault web':
        bloom = noise(x,y,3.4)
        return palette('a99773','d4c39e',.54+.43*low+.20*bloom+.05*high),.00027*high
    if name=='old oak boards':
        return timber(x,y,low,high)
    tile = name=='service quarry tile'
    if tile:
        seam,tone,u,v = cell(x,y,.30,.30,.008,1)
        color = palette('675041','b98056',.53+.37*tone+.16*low+.21*high)
        return blend(color,hex_color('746352'),seam*.85),-.0029*seam+.0005*high
    seam,tone,_,_ = cell(x,y,.60,.48,.010,2)
    color = palette('766252','bb9d7a',.52+.22*low+.30*tone+.15*high)
    return blend(color,hex_color('6b5c4e'),seam*.73),-.003*seam+.00054*high


STONE_TEXTURES = {'honey limestone ashlar','crypt rubble stone','belfry slate','carved limestone dressings'}


def line_distance(x,z,a,b):
    ax,az = a
    dx,dz = b[0]-ax,b[1]-az
    length_sq = dx*dx+dz*dz
    if length_sq < .00002:
        return (x-ax)**2+(z-az)**2
    t = np.clip(((x-ax)*dx+(z-az)*dz)/length_sq,0,1)
    return (x-ax-t*dx)**2+(z-az-t*dz)**2


def traffic_fields(x,z,box,y,routes,fittings):
    ax,az,bx,bz = box
    path = np.zeros_like(x)
    use_spots = np.zeros_like(x)
    for key,points in routes.items():
        strength = 1.0 if key.startswith('L') or 'aisle' in key else .65
        for a,b in zip(points,points[1:]):
            if abs(a[1]-y)>.022 or abs(b[1]-y)>.022:
                continue
            if max(a[0],b[0])<ax or min(a[0],b[0])>bx or max(a[2],b[2])<az or min(a[2],b[2])>bz:
                continue
            path = np.maximum(path,strength*np.exp(-line_distance(x,z,(a[0],a[2]),(b[0],b[2]))/.46**2))
        a,b,c=points[-1]
        if ax<a<bx and az<c<bz and abs(b-y)<.022 and not key.startswith('L'):
            use_spots = np.maximum(use_spots,np.exp(-((x-a)**2+(z-c)**2)/.32**2))
    footprint=np.zeros_like(x)
    for _,(low,high) in fittings.items():
        if abs(low[1]-y)>.07 or low[0]<ax or low[2]<az or high[0]>bx or high[2]>bz:
            continue
        gx = np.maximum(np.maximum(low[0]-x,x-high[0]),0)
        gz = np.maximum(np.maximum(low[2]-z,z-high[2]),0)
        footprint=np.maximum(footprint,np.exp(-(gx*gx+gz*gz)/.22**2))
    boundary=np.minimum.reduce((x-ax,bx-x,z-az,bz-z))
    return path,use_spots,footprint,boundary


def png_maps(color,relief,width,height,repeat):
    rows,cols=relief.shape
    if repeat:
        du=(np.roll(relief,-1,axis=1)-np.roll(relief,1,axis=1))*cols/(2*width)
        dv=(np.roll(relief,-1,axis=0)-np.roll(relief,1,axis=0))*rows/(2*height)
    else:
        dv,du=np.gradient(relief,height/rows,width/cols)
    normal=np.stack((-du,-dv,np.ones_like(du)),axis=-1)
    normal/=np.linalg.norm(normal,axis=-1,keepdims=True)
    assert np.isfinite(normal).all() and np.max(np.abs(np.linalg.norm(normal,axis=-1)-1))<1e-12
    convert=lambda values:np.rint(values).clip(0,255).astype(np.uint8).tobytes()
    return png(convert(color),cols,rows,True),png(convert(normal*127+128),cols,rows,False),repeat


def floor_map(name,room,routes,fittings):
    x0,z0,x1,z1,y=room
    width,height=x1-x0,z1-z0
    cols=min(704,ceil(64*width/32)*32)
    rows=min(704,ceil(64*height/32)*32)
    u,v=coordinates(cols,rows,width,height)
    x,z=u+x0,v+z0
    material='service quarry tile' if name in ('chapel','vestry-wash') else 'old oak boards' if name in WOOD_ROOMS else 'worn limestone flags'
    color,relief=pigment(material,x,z)
    traffic,touch,dust,boundary=traffic_fields(x,z,(x0,z0,x1,z1),y,routes,fittings)
    grain=.57+.43*noise(x,z,4.8)
    perimeter=np.exp(-boundary/.24)
    dull=np.clip((.16*dust+.23*perimeter+.10*touch)*grain*(1-.57*traffic),0,.33)
    color=blend(color,hex_color('625141'),dull)
    color=blend(color,hex_color('c0a37f'),(.07*traffic+.05*touch)*(1-.8*dust))
    if name=='nave':
        cross=np.abs(x-22)
        # Two worn narrow terracotta bands lie along the measured central aisle.
        bands=np.exp(-((cross-.62)/.042)**4)*(z>12.52)
        color=blend(color,hex_color('805c49'),.83*bands)
        relief-=.0008*bands
    if name=='chancel':
        far=np.abs(x-22)
        bands=np.exp(-((far-.97)/.04)**4)*(z>6.4)
        color=blend(color,hex_color('8f6649'),.76*bands)
        relief-=.001*bands
    if name=='chapel':
        edge=np.exp(-((boundary-.22)/.07)**4)
        color=blend(color,hex_color('765343'),.70*edge)
    proof=dict(texels=[cols,rows],metres=[width,height],traffic_texels=int(np.count_nonzero(traffic>.49)),
               work_scuff_texels=int(np.count_nonzero(touch>.55)),fixture_edge_texels=int(np.count_nonzero(dust>.55)),
               max_wear_mask=float(np.max(dull)))
    return png_maps(color,relief*(1-.46*traffic),width,height,False),proof


def path_rows(path,shift):
    result={}
    for line in path.read_text(encoding='utf-8').splitlines():
        row=line.split('\t')
        if (len(row)-shift-1)%3==0:
            result[row[shift]]=[tuple(map(float,row[i:i+3])) for i in range(shift+1,len(row),3)]
    return result


def zone_bounds(lines):
    result={}
    for line in lines:
        row=line.split('\t')
        if row[0] in ('ROOM','SPACE') and row[9]=='false':
            result[row[1]]=tuple(map(float,row[3:8]))
    return result


def named_fittings(model):
    document,data=read(model)
    result={}
    for _,node,pose in active_nodes(document):
        if 'mesh' not in node or not FITTINGS.search(node.get('name','').lower()):
            continue
        vertices=[]
        for primitive in document['meshes'][node['mesh']]['primitives']:
            local=accessor(document,data,primitive['attributes']['POSITION'])
            vertices.append(local@pose[:3,:3].T+pose[:3,3])
        world=np.concatenate(vertices)
        result[node['name']]=(world.min(0).tolist(),world.max(0).tolist())
    return result


def plain(face,normal,repetitions):
    width,height=repetitions
    axis=int(np.argmax(np.abs(normal)))
    u,v=((0,0,1),(0,-1,0)) if axis==0 else ((1,0,0),(0,0,1)) if axis==1 else ((1,0,0),(0,-1,0))
    return Projection(PREFIX+face,tuple(f/width for f in u),tuple(f/height for f in v))


def chooser(node,material,center,normal,rooms):
    label=node.lower()
    source=material.lower()
    if KEEP.search(label) or 'candle flame' in source or 'lead' in source or 'glass' in source:
        return None
    if 'roof' in source:
        if normal[1]>.36 and (' roof ' in label or 'hip face' in label):
            index=0 if abs(normal[0])>=abs(normal[2]) else 2
            along=np.zeros(3)
            down=np.zeros(3)
            along[2-index]=1/PLAN['belfry slate'][0]
            down[index]=np.sign(normal[index])/(max(.36,round(normal[1],5))*PLAN['belfry slate'][1])
            return Projection(PREFIX+'belfry slate',tuple(along),tuple(down))
        finish='honey limestone ashlar' if abs(normal[1])<.36 else 'lime plaster vault web'
        return plain(finish,normal,PLAN[finish][:2])
    if 'parish buff limestone vault web' in source or 'ceiling cap' in label and abs(normal[1])>.66:
        return plain('lime plaster vault web',normal,PLAN['lime plaster vault web'][:2])
    if 'parish cut limestone' in source or 'stone aperture reveal' in label or 'dressed chancel arch' in label:
        return plain('carved limestone dressings',normal,PLAN['carved limestone dressings'][:2])
    if label=='wall vault-west-b e' and normal[1]>.90 and abs(center[1])<.002:
        # The source crypt coping reaches the public nave floor at Y=0.
        # Use the same measured processional atlas on both coincident surfaces.
        x,z,x1,z1,_=rooms['nave']
        w,h=x1-x,z1-z
        return Projection(PREFIX+FLOORS['nave'],(1/w,0,0),(0,0,1/h),(-x/w,-z/h))
    if TREAD.search(label) and not STONE.search(label) and not 'rail' in label:
        room = label.removeprefix('floor ')
        if normal[1]>.68 and room in FLOORS and abs(center[1]-rooms[room][-1])<.023:
            x,z,x1,z1,y=rooms[room]
            w,h=x1-x,z1-z
            return Projection(PREFIX+FLOORS[room],(1/w,0,0),(0,0,1/h),(-x/w,-z/h))
        if normal[1]>.56:
            finish='old oak boards' if room in WOOD_ROOMS else 'service quarry tile' if room in WET_ROOMS else 'worn limestone flags'
        elif normal[1]<-.60:
            finish='lime plaster vault web'
        else:
            finish='crypt rubble stone' if center[1]<-.16 else 'honey limestone ashlar'
        return plain(finish,normal,PLAN[finish][:2])
    if STONE.search(label) or 'exterior masonry' in source:
        finish='crypt rubble stone' if center[1]<-.16 else 'honey limestone ashlar'
        return plain(finish,normal,PLAN[finish][:2])
    return None


def independent_readback(parent,candidate):
    a,old=read(parent)
    b,new=read(candidate)
    assert new[:len(old)]==old
    assert b['materials'][:len(a['materials'])]==a['materials']
    counts=[]
    protect=[]
    for (i,node,matrix),(j,current,changed) in zip(active_nodes(a),active_nodes(b),strict=True):
        assert i==j and np.array_equal(matrix,changed)
        assert {k:v for k,v in current.items() if k!='mesh'}=={k:v for k,v in node.items() if k!='mesh'}
        if 'mesh' not in node:
            continue
        same=lambda doc,data,n:Counter(
            (p['attributes']['POSITION'],p['attributes'].get('NORMAL'),*ids)
            for p in doc['meshes'][n['mesh']]['primitives']
            for ids in map(tuple,accessor(doc,data,p['indices']).reshape(-1,3)))
        geometry=same(a,old,node)
        assert geometry==same(b,new,current),node.get('name')
        counts.append(sum(geometry.values()))
        if KEEP.search(node.get('name','').lower()):
            assert node['mesh']==current['mesh'],node['name']
            protect.append(node['name'])
    return sum(counts),protect


def build(base,output):
    assert base.resolve() != output.resolve()
    source,editable,identities=verified_base(base)
    parent=base/(source+'.glb')
    routes=path_rows(NAVE_ROUTES,1)|path_rows(base/'service-routes.tsv',0)
    rooms=zone_bounds((base/'runtime-input.tsv').read_text(encoding='utf-8').splitlines())
    assert set(FLOORS)<=set(rooms)
    fitted_objects=named_fittings(parent)
    materials={}
    metadata={}
    for material,(w,h,cols,rows) in PLAN.items():
        x,y=coordinates(cols,rows,w,h)
        color,relief=pigment(material,x,y)
        materials[PREFIX+material]=png_maps(color,relief,w,h,True)
        metadata[material]=dict(texels=[cols,rows],metres=[w,h])
    for room,name in FLOORS.items():
        maps,proof=floor_map(room,rooms[room],routes,fitted_objects)
        materials[PREFIX+name]=maps
        metadata[name]=proof|dict(room=room)
    output.mkdir(parents=True,exist_ok=True)
    target=output/(STEM+'.glb')
    proof=bind(parent,target,materials,lambda *args:chooser(*args,rooms))
    geometry,protected=independent_readback(parent,target)
    result=proof['rebound_triangles_by_material']
    assert all(result.get(PREFIX+name,0)>0 for name in PLAN),result
    assert all(result.get(PREFIX+name,0)>=2 for name in FLOORS.values()),result
    assert target.stat().st_size<16_000_000
    hcs=output/(STEM+'.hcs2')
    hcs.write_bytes((base/(source+'.hcs2')).read_bytes())
    layout=output/'runtime-input.tsv'
    layout.write_bytes((base/layout.name).read_bytes())
    assert digest(hcs)==identities[source+'.hcs2'] and digest(layout)==identities[layout.name]
    hashes={target.name:digest(target),hcs.name:digest(hcs),layout.name:digest(layout),
            **{n:identities[n] for n in ('door-schedule.tsv','electrical-schedule.tsv')}}
    table(output/'source-hashes.tsv',hashes.items())
    for name,row in metadata.items():
        a,b,_=materials[PREFIX+name]
        row.update(albedo_sha256=sha256(a).hexdigest(),normal_sha256=sha256(b).hexdigest())
    receipt=dict(source=identities,source_editable_sha256=digest(editable),concept_sha256=digest(CONCEPT),
                 source_bytes=parent.stat().st_size,fitted_bytes=target.stat().st_size,unchanged_triangles=geometry,
                 fitted=hashes,binding=proof,normal_and_color=metadata,exact_protected_nodes=protected,
                 routes=len(routes),fixture_footprints=len(fitted_objects))
    (output/'surface-receipt.json').write_text(json.dumps(receipt,indent=2)+'\n',encoding='utf-8',newline='\n')
    print(f'PASS {len(proof["modified_architecture_nodes"])} nodes and {sum(result.values())} bound triangles, {geometry} original faces, {len(protected)} unchanged protected nodes')


if __name__=='__main__':
    parser=ArgumentParser(description=__doc__)
    parser.add_argument('--base',type=Path,default=BASE)
    parser.add_argument('--output',type=Path,default=OUTPUT)
    args=parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
    build(args.base.resolve(),args.output.resolve())
