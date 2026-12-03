"""Bake Blackthorn's own plaster, oak, stone and slate on its furnished plan."""

import argparse
from hashlib import sha256
import json
from pathlib import Path
import sys

import numpy as np

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/'tools'))
from bake_blackthorn_kitchen_floor import png
from bind_site_finishes import Projection, bind

REBUILD = ROOT/'development/levels/rebuild'
SOURCE = REBUILD/'blackthorn-domestic-furnishing-pass'
STEM = 'blackthorn-domestic-furnishings'
LAYOUT = REBUILD/'interior-stair-landing-pass/mansion/authored-layout.json'
KITCHEN = REBUILD/'blackthorn-kitchen-floor-pass'
PALETTE = 'Beckenburg site finish / Blackthorn / '
ROOM_FLOORS = {'morning', 'ballroom', 'guest-a', 'staff-a', 'staff-b', 'archive'}
SEED = 1983471


def digest(path):
    return sha256(path.read_bytes()).hexdigest()


def rgb(hex_):
    return np.array(list(bytes.fromhex(hex_)),dtype=float)


def mix(a,b,amount):
    return np.asarray(a)*(1-amount[...,None])+np.asarray(b)*amount[...,None]


def grid(size):
    axis=(np.arange(size)+.5)/size
    return np.meshgrid(axis,axis)


def field(u,v,frequency,random):
    values=random.random((frequency,frequency))-.5
    x,y=u*frequency,v*frequency
    a,b=np.floor(x).astype(int),np.floor(y).astype(int)
    fx,fy=x-a,y-b
    fx=fx*fx*(3-2*fx)
    fy=fy*fy*(3-2*fy)
    q,r=a%frequency,b%frequency
    s,t=(q+1)%frequency,(r+1)%frequency
    return (values[r,q]*(1-fx)+values[r,s]*fx)*(1-fy)+(values[t,q]*(1-fx)+values[t,s]*fx)*fy


def texture(image,height,repeat):
    # The PNG convention uses a top-left V axis. Green stores +V relief.
    if repeat:
        dx=(np.roll(height,-1,axis=1)-np.roll(height,1,axis=1))*.5
        dy=(np.roll(height,-1,axis=0)-np.roll(height,1,axis=0))*.5
    else:
        dy,dx=np.gradient(height)
    normal=np.stack((-dx*3.4,-dy*3.4,np.ones_like(height)),axis=-1)
    normal/=np.linalg.norm(normal,axis=-1,keepdims=True)
    size=image.shape[0]
    albedo=np.rint(np.clip(image,0,255)).astype(np.uint8)
    bump=np.rint(normal*127+128).clip(0,255).astype(np.uint8)
    return png(albedo.tobytes(),size,size,True),png(bump.tobytes(),size,size,False),repeat


def timber(x,z,parquet,grain,pixel_width=.008):
    if parquet:
        # Basketweave blocks alternate the orientation of five oak staves.
        # Soften their grooves over the measured texel footprint.
        module=.96
        cell_x,cell_z=np.floor(x/module),np.floor(z/module)
        block=((cell_x+cell_z).astype(int)&1)==0
        cross=np.where(block,x,z)
        reach=np.where(block,z,x)
        course=cross/(module/5)
        narrow=np.minimum(course%1,1-course%1)*(module/5)
        ends=np.minimum((reach/module)%1,1-(reach/module)%1)*module
        seam=np.clip((.008+pixel_width*.5-np.minimum(narrow,ends))/pixel_width,0,1)
    else:
        cross,reach=z,x
        course=cross/.19
        end=(reach+np.floor(course)*.72)/1.44
        joint=np.minimum(np.minimum(course%1,1-course%1)*.19,np.minimum(end%1,1-end%1)*1.44)
        seam=np.clip((.006+pixel_width*.5-joint)/pixel_width,0,1)
    board=(np.sin(np.floor(course)*11.421)*.5+.5)
    lines=np.sin(cross*235+np.sin(reach*.91)*2.4+grain*2)*.026
    lines+=np.sin(cross*463+np.sin(reach*3.1)*1.4+grain*3)*.017
    variation=np.clip(.35+board*.25+grain*.26+lines,0,1)
    color=mix(rgb('6d452d'),rgb('b07a4c'),variation)
    color-=seam[...,None]*22
    return color,.40+lines*2.7+grain*.10-seam*.21


def wear_floor(size,room,routes,fixtures,index):
    x0,z0,x1,z1=room['bounds']
    u,v=grid(size)
    random=np.random.default_rng(SEED+index)
    grain=field(u,v,24,random)*.65+field(u,v,49,random)*.35
    x,z=x0+u*(x1-x0),z0+v*(z1-z0)
    parquet=room['id'] in {'morning','ballroom'}
    color,height=timber(x-x0,z-z0,parquet,grain,max(x1-x0,z1-z0)/size)
    travelled=np.zeros_like(x)
    for path in routes:
        for start,end in zip(path,path[1:]):
            if abs(start[1]-room['y'])>.02 or abs(end[1]-room['y'])>.02:
                continue
            ax,_,az=start
            bx,_,bz=end
            dx,dz=bx-ax,bz-az
            if dx*dx+dz*dz < .02:
                continue
            t=np.clip(((x-ax)*dx+(z-az)*dz)/(dx*dx+dz*dz),0,1)
            d2=(x-ax-t*dx)**2+(z-az-t*dz)**2
            travelled=np.maximum(travelled,np.exp(-d2/(.40**2)))
    margin=np.minimum.reduce((x-x0,x1-x,z-z0,z1-z))
    dust=np.exp(-margin*5.3)*(.3+.15*grain)
    chair_scuffs=np.zeros_like(x)
    for label,fit in fixtures.items():
        if fit['room']!=room['id'] or 'bounds' not in fit:
            continue
        (lo_x,_,lo_z),(hi_x,_,hi_z)=fit['bounds']
        d=np.hypot(np.maximum.reduce((lo_x-x,x-hi_x,np.zeros_like(x))),
                   np.maximum.reduce((lo_z-z,z-hi_z,np.zeros_like(x))))
        if 'chair' in label or 'sofa' in label:
            chair_scuffs=np.maximum(chair_scuffs,np.exp(-((d-.12)/.14)**2)*(.12+.09*grain))
        else:
            dust+=np.exp(-d*8.5)*(.06+.04*grain)
    dull=np.clip(dust*(1-travelled*.83)+chair_scuffs,0,.42)
    color=mix(color,rgb('554237'),dull)
    color=mix(color,rgb('bc8c59'),travelled*(.10+np.clip(grain,-.15,.15)*.10))
    scraps=(random.random(x.shape)<.008)&(margin<.30)&(travelled<.16)
    color[scraps]=mix(color[scraps],rgb('6b573d'),np.full(np.count_nonzero(scraps),.65))
    return texture(color,height-dull*.10,False),dict(travel_variation=float(np.std(travelled)),
        chair_scuff_pixels=int(np.count_nonzero(chair_scuffs>.045)),perimeter_debris_texels=int(np.count_nonzero(scraps)))


def ashlar(u,v,grain,slate=False):
    courses=v*(14 if slate else 5)
    row=np.floor(courses)
    span=u*(10 if slate else 4)+(row%2)*.5
    fx,fy=span%1,courses%1
    joint=(np.minimum(fx,1-fx)<(.032 if slate else .018))|(np.minimum(fy,1-fy)<(.070 if slate else .024))
    stone=np.sin(np.floor(span)*16.37+row*4.10)*.23+.5+grain*.46
    color=mix(rgb('27313e' if slate else '564c43'),rgb('506073' if slate else 'a39480'),np.clip(stone,0,1))
    color=mix(color,rgb('242735' if slate else '81766a'),joint*.82)
    chipped=(fy<.15) if slate else ((fy<.13)&(grain>.15))
    color+=chipped[...,None]*4.5
    return color,.6+grain*.37-joint*.20+chipped*.08


def wallpaper(u,v,grain,formal):
    # Burnished walnut wainscot and oxblood damask from the estate's formal rooms.
    panel=v>.63
    inset=np.minimum((u*4)%1,1-(u*4)%1)
    carved=(np.abs(inset-.095)<.012)|((v>.64)&(v<.66))|((v>.95)&(v<.965))
    wood=mix(rgb('483024'),rgb('8c5533'),np.clip(.47+grain*.6+np.sin(u*348+grain*5)*.055,0,1))
    wood+=carved[...,None]*13
    motif=np.cos(u*8*np.pi)*np.cos(v*14*np.pi)+.38*np.cos((u+v)*16*np.pi)
    base=rgb('643737' if formal else '968066')
    faded=rgb('80564a' if formal else 'c3ad8b')
    upper=mix(base,faded,np.clip(.55+grain*.76+np.maximum(0,motif)*.16,0,1))
    image=np.where(panel[...,None],wood,upper)
    return image,.52+grain*.24+panel*.07+((panel&carved)*.13)


def build(output):
    source=SOURCE/f'{STEM}.glb'
    physical=SOURCE/f'{STEM}.hcs2'
    manifest=dict(row.split('\t') for row in (SOURCE/'source-hashes.tsv').read_text(encoding='utf-8').splitlines())
    assert manifest[source.name]==digest(source) and manifest[physical.name]==digest(physical)
    rooms={room['id']:room for room in json.loads(LAYOUT.read_bytes())['zones'] if room['kind']!='outside'}
    placements=json.loads((SOURCE/'placements.json').read_bytes())['placements']
    routes=[]
    for line in (SOURCE/'routes.tsv').read_text(encoding='utf-8').splitlines():
        row=line.split('\t')
        routes.append([tuple(map(float,row[i:i+3])) for i in range(1,len(row),3)])
    output.mkdir(parents=True,exist_ok=True)
    assets={}
    wear={}
    u,v=grid(256)
    random=np.random.default_rng(SEED)
    grain=field(u,v,7,random)*.50+field(u,v,23,random)*.30+field(u,v,71,random)*.20
    for name,bake in (
        ('salt-aged exterior ashlar',lambda:ashlar(u,v,grain)),
        ('blue-black coursed roofing slate',lambda:ashlar(u,v,grain,True)),
        ('waxed walnut and oxblood damask',lambda:wallpaper(u,v,grain,True)),
        ('worn walnut and tobacco plaster',lambda:wallpaper(u,v,grain,False)),
        ('honeyed carriage and gallery oak',lambda:timber(u*2.88,v*1.52,False,grain)),
        ('aged ivory shadowed plaster soffit',lambda:(mix(rgb('8e7d66'),rgb('c9b796'),.57+grain),.5+grain*.33)),
    ):
        image,height=bake()
        assets[PALETTE+name]=texture(image,height,True)
    for ordinal,room in enumerate(sorted(ROOM_FLOORS),1):
        asset,proof=wear_floor(512 if room in ('morning','ballroom') else 384,rooms[room],routes,placements,ordinal)
        assets[PALETTE+room+' worn oak']=asset
        wear[room]=proof
    # The two equally sized staff rooms use the same millwork. Preserve their
    # separate furniture wear colors while sharing the measured plank relief.
    staff_b,_,repeat=assets[PALETTE+'staff-b worn oak']
    assets[PALETTE+'staff-b worn oak']=(staff_b,assets[PALETTE+'staff-a worn oak'][1],repeat)
    assets[PALETTE+'measured kitchen checker tile']=((KITCHEN/'kitchen-floor-albedo.png').read_bytes(),
        (KITCHEN/'kitchen-floor-normal.png').read_bytes(),False)

    def enclosing(x,y,z):
        return any(r['bounds'][0]<x<r['bounds'][2] and r['bounds'][1]<z<r['bounds'][3]
                   and r['y']-.04<=y<=r['y']+r['height']+.04 for r in rooms.values()
                   if r['kind'] not in ('outside','terrain','yard'))

    def select(node,material,centroid,normal):
        x,y,z=centroid
        nx,ny,nz=normal
        key=node.lower()
        wall_vector=(0,0,1/2.8) if abs(nx)>abs(nz) else (1/2.8,0,0)
        if material=='MANSION slate roof blocking':
            if 'gable' in key or 'eave closure' in key:
                return Projection(PALETTE+'salt-aged exterior ashlar',wall_vector,(0,-1/1.5,0))
            across=(0,0,1/2.8) if abs(nx)>abs(nz) else (1/2.8,0,0)
            return Projection(PALETTE+'blue-black coursed roofing slate',across,(0,-1/1.9,0))
        if material.startswith('Neutral shell') or material=='Blackthorn Manor exterior masonry':
            # Retained service partitions overlap these measured ballroom faces.
            # Both copies need the same finish and UV origin on the ballroom side.
            ballroom_north=40<=x<=54 and abs(z-30.08)<.025 and nz>.8
            ballroom_west=30<=z<=50 and abs(x-40.08)<.025 and nx>.8
            if ballroom_north or ballroom_west:
                return Projection(PALETTE+'waxed walnut and oxblood damask',wall_vector,(0,-1/7.2,0),(0,1))
            outside=material=='Blackthorn Manor exterior masonry' or ('outside' in key or
                not enclosing(x+nx*.20,y,z+nz*.20))
            if outside:
                return Projection(PALETTE+'salt-aged exterior ashlar',wall_vector,(0,-1/1.5,0))
            formal=any(room in key for room in ('ballroom','foyer','dining','drawing','morning','library','suite'))
            height=7.2 if 'ballroom' in key and y<6.7 else 3.6
            floor=0 if height==7.2 else (0 if y<3.602 else 3.6 if y<7.202 else 7.2)
            kind='waxed walnut and oxblood damask' if formal else 'worn walnut and tobacco plaster'
            return Projection(PALETTE+kind,wall_vector,(0,-1/height,0),(0,1+floor/height))
        if material=='Interior floors' or material=='Amber stair and grade reservation' and 'tread' in key:
            if key.startswith('ceiling cap') or ny<-.30:
                return Projection(PALETTE+'aged ivory shadowed plaster soffit',(1/3.2,0,0),(0,0,1/3.2))
            if ny<.75:
                return Projection(PALETTE+'honeyed carriage and gallery oak',wall_vector,(0,-.42,0))
            name=key.removeprefix('floor ').split('.')[0]
            if name=='kitchen':
                return Projection(PALETTE+'measured kitchen checker tile',(1/8,0,0),(0,0,1/8),(-28/8,-20/8))
            if name in ROOM_FLOORS:
                lo_x,lo_z,hi_x,hi_z=rooms[name]['bounds']
                width,length=hi_x-lo_x,hi_z-lo_z
                return Projection(PALETTE+name+' worn oak',(1/width,0,0),(0,0,1/length),(-lo_x/width,-lo_z/length))
            return Projection(PALETTE+'honeyed carriage and gallery oak',(1/2.88,0,0),(0,0,1/1.52))
        return None

    target=output/f'{STEM}.glb'
    proof=bind(source,target,assets,select)
    assert target.stat().st_size < 16_000_000, f'{target.name} exceeds the native loader budget'
    (output/f'{STEM}.hcs2').write_bytes(physical.read_bytes())
    manifest[source.name]=digest(target)
    (output/'source-hashes.tsv').write_text(''.join(f'{name}\t{value}\n' for name,value in manifest.items()),
        encoding='utf-8',newline='\n')
    room_textures={name.removeprefix(PALETTE):dict(albedo_sha256=sha256(albedo).hexdigest(),
        tangent_normal_sha256=sha256(bump).hexdigest(),repeat=repeat) for name,(albedo,bump,repeat) in assets.items()}
    data=dict(source_sha256=digest(source),candidate_sha256=digest(target),collision_sha256=digest(physical),
        approved_board=digest(ROOT/'assets/concept-art/v001/04-environments/mansion-environment-original.png'),
        surfaces=room_textures,room_wear=wear,bind=proof)
    (output/'material-proof.json').write_text(json.dumps(data,indent=2)+'\n',encoding='utf-8',newline='\n')
    print('PASS Blackthorn authored opaque wall, roof, soffit and walking surfaces',target.stat().st_size,'GLB bytes')


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output',type=Path,required=True)
    options=parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
    build(options.output.resolve())
