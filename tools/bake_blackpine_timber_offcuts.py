"""Surface Blackpine's catalogued offcut rough and retain the grounded boards."""

import argparse
import json
from copy import deepcopy
from hashlib import sha256
from pathlib import Path
import sys

import numpy as np

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/'tools'))
from append_static_glb import read
from bake_blackwater_surfaces import save
from bake_farmhouse_surfaces import coords,field,png,texture_pair
from bind_site_finishes import Projection,bind

NAME = 'level_blockout_timber_offcut_pile'
RUNTIME = 'level_work_timber_offcuts'
PATH = Path('development/levels/primitive-props-v1/models')/(NAME+'.glb')
OUT = ROOT/'build/blackpine-furnishing-review'
PREFIX = 'Beckenburg site finish / Blackpine / '


def texture(endgrain):
    (u,v),du,dv=coords((0,0,.64,.64),(256,256))
    grain=field(u*.31,v*4.1,.075,17)-.5
    fine=field(u,v,.009,31)-.5
    sawn=np.maximum(0,np.sin((u+v*.03)*1080)*.09)*.7 if endgrain else 0
    if endgrain:
        distance=np.hypot(u-.22,(v-.27)*.85)
        rings=np.sin((distance+.01*grain)*164)
        rough=grain*.25 + .21*rings
        base=(150,120,79)
    else:
        rough=grain
        base=(96,76,54)
    rgb=np.asarray(base)+(47*rough+8*fine-16*sawn)[:,:,None]*np.array((1,.92,.77))
    height=.0015*rough+.0006*fine-.001*sawn
    colour,normal=texture_pair(rgb,height,du,dv)
    return png(colour),png(normal),True


def projection(_name,_source,_centre,normal):
    nx,ny,nz=normal
    if abs(nx)>.8:
        return Projection(PREFIX+'sawn timber end',(0,0,1/.64),(0,-1/.64,0))
    if abs(ny)>.6:
        return Projection(PREFIX+'worn longitudinal wood',(1/.64,0,0),(0,0,1/.64))
    return Projection(PREFIX+'worn longitudinal wood',(1/.64,0,0),(0,-1/.64,0))


def build(output):
    output.mkdir(parents=True,exist_ok=True)
    index=json.loads((ROOT/'development/assets/asset-library-index.json').read_bytes())
    indexed=[r for rows in index.values() if isinstance(rows,list) for r in rows
             if isinstance(r,dict) and r.get('path')==PATH.as_posix()]
    source_sha=sha256((ROOT/PATH).read_bytes()).hexdigest()
    assert len(indexed)==1 and indexed[0]['sha256']==source_sha
    d,b=read(ROOT/PATH)
    original_materials=deepcopy(d['materials'])
    removed=0
    for mesh in d['meshes']:
        parts=mesh['primitives']
        mesh['primitives']=[p for p in parts if d['materials'][p['material']]['name']=='blockout_wood']
        removed+=len(parts)-len(mesh['primitives'])
    assert removed==1 and all(mesh['primitives'] for mesh in d['meshes'])
    for material in d['materials']:
        if material['name']=='blockout_wood':
            material['pbrMetallicRoughness'].pop('baseColorTexture',None)
    grounded=output/'grounded-timber-source.glb'
    save(d,b,grounded)
    fitted=output/(RUNTIME+'.glb')
    receipt=bind(grounded,fitted,{PREFIX+'sawn timber end':texture(True),PREFIX+'worn longitudinal wood':texture(False)},projection)
    assert len(receipt['rebound_triangles_by_material'])==2
    materialized,payload=read(fitted)
    materialized['materials'][:len(original_materials)]=original_materials
    save(materialized,payload,fitted)
    grounded.unlink()
    (output/'offcut-materials.json').write_text(json.dumps(dict(source=PATH.as_posix(),source_sha256=source_sha,
        source_asset_id=NAME,runtime_asset_id=RUNTIME,runtime_model_sha256=sha256(fitted.read_bytes()).hexdigest(),
        removed_unsupported_canvas_mm=55,**receipt),indent=2)+'\n',encoding='utf-8',newline='\n')
    print('PASS catalogued offcut boards resurfaced; unsupported decorative canvas removed')


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output',type=Path,default=OUT/'staged-model')
    args=parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
    build(args.output.resolve())
