"""Baked floors and interior shell finishes for the two measured Gallows railway huts."""

import argparse
from collections import Counter
from hashlib import sha256
import json
from pathlib import Path
import shutil
import sys

import numpy as np

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
from append_static_glb import read
from bake_farmhouse_surfaces import coords, distance, field, hash_noise, png, texture_pair
from bind_site_finishes import Projection, accessor, active_nodes, bind

BASE = ROOT / 'build/gallows-site-finish-review'
SOURCE = ROOT / 'development/levels/rebuild/gallows-track-stores-pass'
PREFIX = 'Beckenburg site finish / Gallows / '
FLOORS = {
    'track stores aggregate service slab': ((52., 16., 64., 30.), (576, 672)),
    'signal hut tarred pitch pine': ((12., 62., 28., 76.), (768, 672)),
}
STORE, SIGNAL = FLOORS
STORE_WALL = 'track stores red stock brick and lime skim'
SIGNAL_WALL = 'signal blue verdigris matchboarding and cream distemper'
WALL_SIZE = (5.28, 3.0)
SOURCE_HASH = 'f2131f19ceb0fc18b393d12f5a23ade6a2ee25d00cab069798460a113270f9f1'
PHYSICS_HASH = 'fb6b83fe7f1ca73f192f4926fe308243fdaa46224e6c43c159bfe98d42eaeb79'
TRAFFIC = {
    STORE: (
        (.47, .82, ((58, 29.88), (58, 23), (58, 18.45))),
        (.34, .79, ((54.895, 17.75), (54.895, 19.30), (60.46, 19.30), (60.46, 18.21))),
        (.45, .51, ((57.64, 18.28), (57.64, 19.30))),
        (.49, .35, ((58, 23), (60.37, 22.82))),
    ),
    SIGNAL: (
        (.51, .84, ((20, 76), (20, 69), (19.6, 67), (17.6, 65.17))),
        (.46, .56, ((14, 62.12), (14.1, 63.2), (16.2, 66.0), (19.6, 67))),
        (.61, .79, ((27.88, 69), (24, 69), (20, 69))),
        (.42, .76, ((20, 69), (24, 69), (24, 73.22), (26.1, 73.98))),
        (.43, .57, ((20, 69), (18, 72.5), (16.24, 72.5))),
    ),
}


def digest(path):
    return sha256(path.read_bytes()).hexdigest()


def blob(x, z, cx, cz, rx, rz):
    return np.exp(-(((x-cx)/rx)**2 + ((z-cz)/rz)**2))


def tapered(edge, width):
    return np.clip(1-np.abs(edge)/width, 0, 1)


def floor_finish(name):
    (x, z), dx, dz = coords(*FLOORS[name])
    haze = field(x, z, .45, 111) - .5
    scuff = field(x, z, .093, 52) - .5
    grain = field(x, z, .033, 75) - .5
    durable = field(x, z, .81, 23)
    traffic = np.maximum.reduce([
        strength*np.exp(-(distance(x, z, route)/width)**2) for width, strength, route in TRAFFIC[name]
    ])
    if name == STORE:
        edge = np.minimum.reduce((x-52,64-x,z-16,30-z))
        grit = np.clip(.69 - edge + haze*.5, 0, .65)
        grit += .38*blob(x,z,58,29.70,.85,.64)
        chips = np.maximum(field(x,z,.024,15)-.65,0)
        chipped = np.maximum(field(x,z,.072,28)-.52,0) * (1-traffic)
        aggregate = 20*haze + 15*scuff + 22*grain + 112*chips + 9*chipped
        seam_z = tapered((z-20.96 + .016*haze + .027*np.sin(x*.52)), .039)
        seam_x = tapered((x-56.19 + .027*np.sin(z*.66)), .034) * np.clip((z-20.9)/.12,0,1)
        repair = tapered((z-17.8+.19*np.sin((x-55)*.71)),.028) * blob(x,z,55.2,17.8,1.70,.42)
        joints = np.maximum(seam_z, seam_x)
        stains = .7*blob(x,z,58.46,17.90,.55,.67) + .64*blob(x,z,60.10,17.56,.44,.39)
        stains += .31*blob(x,z,54.7,16.91,.67,.39)
        stains *= np.clip(.73+1.14*scuff+1.2*haze,.05,1)
        setting = np.asarray((109.,105.,96.))
        rgb = setting + (aggregate - 19*joints - 13*repair)[:,:,None]*np.asarray((1.0,.94,.81))
        rgb += grit[:,:,None]*np.asarray((19,8,-2))
        rgb += traffic[:,:,None]*np.asarray((17,15,11)) - stains[:,:,None]*np.asarray((39,40,36))
        relief = .0038*grain + .0018*scuff + .0033*chips - .0032*joints - .0014*repair
        relief *= 1-.48*traffic
    else:
        # 210 mm wide pine boards. End joints stagger along the grain by board.
        width, length = .21, 2.38
        board = np.floor((x-12.06)/width)
        along = (z-62.15+1.8*hash_noise(board,0,14))/length
        seam = tapered((x-12.06)-np.round((x-12.06)/width)*width, .021)
        ends = tapered((along-np.round(along))*length,.025)
        apron = .59*blob(x,z,20,75.81,.81,.68) + .34*blob(x,z,27.72,69,.45,.61)
        apron += .25*blob(x,z,14,62.25,.47,.59)
        oil = .62*blob(x,z,24.25,73.82,.80,.64)*(durable+.35)
        saw = field(x*3.9,z*.18,.092,21)-.5
        rays = field(x*5.2,z*.12,.135,61)-.5
        board_value = hash_noise(board,0,43)-.5
        wood = 28*board_value + 24*saw + 11*rays + 12*scuff - 34*seam - 23*ends
        nail_x = .048 - np.minimum((x-12.06)%width, (12.06-x)%width)
        nail_z = np.abs(along-np.round(along))*length-.059
        steel = np.exp(-(nail_x/.015)**2-(nail_z/.018)**2)
        worn = traffic * np.clip(.66+haze*1.35+.4*scuff,.11,1)
        rgb = np.asarray((103.,77.,58.))+(wood-25*steel)[:,:,None]*np.asarray((1,.88,.67))
        rgb += worn[:,:,None]*np.asarray((39,32,20))
        rgb -= oil[:,:,None]*np.asarray((24,23,16))
        rgb += apron[:,:,None]*np.asarray((13,11,9))
        relief = .0028*saw + .0014*rays - .0048*seam - .0037*ends - .0033*steel
        relief *= 1-.53*traffic
    return texture_pair(rgb,relief,dx,dz)


def periodic_wall_field(u, v, scale, seed):
    columns = max(2, round(WALL_SIZE[0]/scale))
    x, y = u*columns/WALL_SIZE[0], v/scale
    a, b = np.floor(x), np.floor(y)
    t, s = x-a, y-b
    t, s = t*t*(3-2*t), s*s*(3-2*s)
    left, right = a % columns, (a+1) % columns
    top = hash_noise(left,b,seed)*(1-t) + hash_noise(right,b,seed)*t
    bottom = hash_noise(left,b+1,seed)*(1-t) + hash_noise(right,b+1,seed)*t
    return top*(1-s)+bottom*s

def wall_finish(name):
    # Image V runs down the wall. Use actual wall height for trim and masonry courses.
    (u,v), du, dv = coords((0,0,*WALL_SIZE),(528,300))
    y = 3-v
    wash = periodic_wall_field(u,v,.67,57)-.5
    haze = periodic_wall_field(u,v,.27,43)-.5
    grain = periodic_wall_field(u,v,.043,62)-.5
    powder = periodic_wall_field(u,v,.086,13)-.5
    if name == STORE_WALL:
        course = .088
        brick = .264
        row = np.floor(y/course)
        cross = (u+.5*(row%2)*brick) / brick
        col = np.floor(cross)
        dy_edge = np.minimum(y%course,(-y)%course)
        dx_edge = np.minimum(cross%1,(-cross)%1)*brick
        mortar = np.maximum(np.clip(1-(dy_edge+.0012*powder)/.007,0,1),np.clip(1-(dx_edge+.0019*grain)/.008,0,1))
        shade = 28*(hash_noise(col%20,row,11)-.5)+22*haze+17*grain+13*wash
        lower = np.asarray((143.,88.,62.)) + shade[:,:,None]*np.asarray((1,.88,.66))
        joint = np.asarray((147.,132.,113.)) +(11*wash+10*grain)[:,:,None]
        base = lower*(1-mortar[:,:,None])+joint*mortar[:,:,None]
        line = y-1.65+.028*haze+.008*grain
        skim = np.clip(.74+(line/.17)*2.1+.74*powder+1.3*wash,0,1)
        skim *= np.clip(1.13+.3*wash+.44*powder,0,1)
        plaster = np.asarray((181.,167.,140.))+(18*wash+10*grain+13*powder)[:,:,None]
        rgb = base*(1-skim[:,:,None])+plaster*skim[:,:,None]
        damp = np.exp(-(y/.32)**1.3)*(.52+wash)*(.79+haze*.8)
        rgb -= damp[:,:,None]*np.asarray((28,29,23))
        relief = (-.0053*mortar + .0018*powder + .0010*grain)*(1-.76*skim)
        relief += .0010*wash + .0008*powder
    else:
        plank = .22
        q = u/plank
        board = np.floor(q)
        groove = tapered((q-np.round(q))*plank,.012)
        wood = periodic_wall_field(u,v*.061,.031,16)-.5
        outline = .99+wash*.012
        inset = np.clip((outline-y)/.015,0,1)
        rail = tapered(y-1.025,.041)
        baseboard = np.clip((.13-y)/.017,0,1)
        lost = np.maximum(0,(haze+powder*.43-.19))*np.exp(-((y-.39)/.38)**2)
        lower = np.asarray((68.,104.,105.))+(23*wood+22*wash+15*grain+18*(hash_noise(board%24,0,27)-.5)-21*groove)[:,:,None]
        lower += lost[:,:,None]*np.asarray((69,36,11))
        plaster = np.asarray((186.,178.,147.))+(14*wash+12*haze+8*grain)[:,:,None]
        rgb = plaster*(1-inset[:,:,None])+lower*inset[:,:,None]
        rgb = rgb*(1-rail[:,:,None])+rail[:,:,None]*np.asarray((48,74,77))
        rgb -= baseboard[:,:,None]*np.asarray((20,21,17))
        relief = (.0011*wood - .0033*groove)*inset + .0036*rail + .0010*powder + .0013*baseboard
    return texture_pair(rgb,relief,du,dv)


def projection(name, origin, length, v_axis):
    u = (1/length,0,0) if v_axis else (0,0,1/length)
    return Projection(PREFIX+name,u,(0,-1/3,0),(-origin/length,1))


def select(node, material, position, normal):
    x,y,z = position
    nx,ny,nz = normal
    if material == 'Interior floors' and ny > .99 and abs(y)<.001:
        role = {'Floor store':STORE,'Floor signal':SIGNAL}.get(node)
        if role:
            (x0,z0,x1,z1),_ = FLOORS[role]
            dx,dz = x1-x0,z1-z0
            return Projection(PREFIX+role,(1/dx,0,0),(0,0,1/dz),(-x0/dx,-z0/dz))
    shells = (
        (STORE_WALL, 'WLD-12 clean store ', 'Neutral shell', (52.24,16.24,63.76,29.76)),
        (SIGNAL_WALL, 'WLD-12 clean signal ', 'Neutral shell', (12.24,62.24,27.76,75.88)),
        (SIGNAL_WALL, 'Gallows Pass Railway signal exterior facade ', 'Gallows Pass Railway foundation stone', (12.24,62.24,27.76,75.88)),
    )
    for role, prefix, original, (west,north,east,south) in shells:
        if material != original or not node.startswith(prefix):
            continue
        inward_x = nx > .99 and abs(x-west)<.002 or nx < -.99 and abs(x-east)<.002
        inward_z = nz > .99 and abs(z-north)<.002 or nz < -.99 and abs(z-south)<.002
        if inward_x or inward_z:
            return projection(role, north if inward_x else west, WALL_SIZE[0], inward_z)
    return None


def audit(source, target):
    old_doc, old_bytes = read(source)
    doc, data = read(target)
    assert data[:len(old_bytes)] == old_bytes
    old_nodes = dict((index,(node,pose)) for index,node,pose in active_nodes(old_doc))
    counts = Counter()
    smallest = float('inf')
    for index,node,pose in active_nodes(doc):
        old_node, old_pose = old_nodes[index]
        assert np.array_equal(pose, old_pose)
        if 'mesh' not in node or node['mesh'] == old_node['mesh']:
            continue
        for primitive in doc['meshes'][node['mesh']]['primitives']:
            material = doc['materials'][primitive['material']]
            name = material['name']
            if not name.startswith(PREFIX):
                continue
            sampler = doc['samplers'][doc['textures'][material['normalTexture']['index']]['sampler']]
            assert sampler['minFilter']==9987
            assert {'POSITION','NORMAL','TEXCOORD_0'} == primitive['attributes'].keys()
            attrs = primitive['attributes']
            ids = accessor(doc,data,primitive['indices']).reshape(-1,3)
            uv = accessor(doc,data,attrs['TEXCOORD_0']).astype(float)[ids]
            positions = accessor(doc,data,attrs['POSITION']).astype(float) @ pose[:3,:3].T + pose[:3,3]
            p, q = positions[ids][:,1] - positions[ids][:,0],positions[ids][:,2] - positions[ids][:,0]
            u, v = uv[:,1]-uv[:,0], uv[:,2]-uv[:,0]
            determinant = u[:,0]*v[:,1]-u[:,1]*v[:,0]
            assert np.isfinite(uv).all() and min(np.abs(determinant)) > 1e-9,name
            n = np.cross(p,q)
            t,b = p*v[:,1,None]-q*u[:,1,None], q*u[:,0,None]-p*v[:,0,None]
            for direction in (n,t,b):
                direction /= np.linalg.norm(direction,axis=1)[:,None]
            h = np.abs(np.sum(np.cross(t,b)*n,axis=1))
            smallest = min(smallest,float(h.min()))
            assert h.min()>.999,name
            counts[name.removeprefix(PREFIX)] += len(ids)
    return dict(rebound_faces=dict(sorted(counts.items())), min_orthogonal_tangent_handedness=smallest)


def build(output):
    output.mkdir(parents=True,exist_ok=True)
    previews=output/'surfaces'
    previews.mkdir(exist_ok=True)
    assets={}
    for tag in (*FLOORS,STORE_WALL,SIGNAL_WALL):
        is_wall=tag not in FLOORS
        a,n = wall_finish(tag) if is_wall else floor_finish(tag)
        ap,npng=png(a),png(n)
        assets[PREFIX+tag]=ap,npng,is_wall
        stem=tag.replace(' ','-')
        (previews/(stem+'-color.png')).write_bytes(ap)
        (previews/(stem+'-normal.png')).write_bytes(npng)
    source=SOURCE/'railway-stores.glb'
    physical=SOURCE/'railway-stores.hcs2'
    assert digest(source)==SOURCE_HASH and digest(physical)==PHYSICS_HASH
    stem='railway-site-finishes'
    model=output/(stem+'.glb')
    result=bind(source,model,assets,select)
    report=audit(source,model)
    assert report['rebound_faces']=={STORE:2,SIGNAL:2,STORE_WALL:12,SIGNAL_WALL:20},report
    layout=(SOURCE/'runtime-input.tsv').read_bytes()
    _,_,authority=layout.partition(b'\n')
    physics=output/(stem+'.hcs2')
    shutil.copyfile(physical,physics)
    (output/'runtime-input.tsv').write_bytes(f'SOURCE\t{digest(model)}\t{PHYSICS_HASH}\n'.encode()+authority)
    shutil.copyfile(SOURCE/'door-schedule.tsv',output/'door-schedule.tsv')
    members=(model.name,physics.name,'runtime-input.tsv','door-schedule.tsv')
    source_hashes={name:digest(output/name) for name in members}
    (output/'source-hashes.tsv').write_text(''.join(f'{name}\t{v}\n' for name,v in source_hashes.items()),encoding='utf8',newline='\n')
    result.update(source_track_stores_glb=SOURCE_HASH,signed=source_hashes,tangent_audit=report,
                  traffic_world_metres=TRAFFIC,minor_material_work_only=True,atlas_sizes_px={
                      **{name:size for name,(_,size) in FLOORS.items()}, STORE_WALL:(528,300),SIGNAL_WALL:(528,300)})
    (output/'surface-receipt.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf8',newline='\n')
    print(json.dumps(result,indent=2))


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output',type=Path,default=BASE/'packet')
    build(parser.parse_args().output)
