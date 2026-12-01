"""Fit a second, optional folding station to the validated laundry correction."""
import argparse
from copy import deepcopy
from pathlib import Path
import json
import struct

import numpy as np
from build_eight_pines_laundry import REVIEW, sha, write_glb
from append_static_glb import read
from bind_site_finishes import accessor, active_nodes

SOURCE=REVIEW/'packet'
OUT=REVIEW/'packet-folding'
TOP=.906667
TABLE='Eight Pines linen folding table 01'
TOWELS='Eight Pines stacked folding towels 01'


def placement(doc,binary,old_name,new_name,center,lowest,scale,part_material=None):
    old,pose=next((node,pose) for _,node,pose in active_nodes(doc) if node.get('name')==old_name)
    clone=deepcopy(old)
    clone['name']=new_name
    clone.pop('extras',None)
    mesh=doc['meshes'][old['mesh']]
    if part_material:
        pieces=[part for part in mesh['primitives'] if doc['materials'][part['material']]['name']==part_material]
        assert len(pieces)==1
        clone['mesh']=len(doc['meshes'])
        doc['meshes'].append({'name':new_name,'primitives':pieces})
    else:
        pieces=mesh['primitives']
    triangles=[]
    for part in pieces:
        vertex=accessor(doc,binary,part['attributes']['POSITION']).astype(float)
        ids=accessor(doc,binary,part['indices']).reshape((-1,3))
        triangles.extend((vertex @ pose[:3,:3].T+pose[:3,3])[ids])
    old_faces=np.array(triangles)
    low,high=old_faces.min(axis=(0,1)),old_faces.max(axis=(0,1))
    shift=np.array((center[0],lowest,center[1])) + np.array((-(high[0]+low[0])/2,-low[1],-(high[2]+low[2])/2))*scale
    new_faces=old_faces*scale+shift
    edit=np.diag((*scale,1.))
    edit[:3,3]=shift
    for key in ('rotation','translation','scale','matrix'):
        clone.pop(key,None)
    clone['matrix']=(edit@pose).T.reshape(-1).tolist()
    doc['scenes'][doc.get('scene',0)]['nodes'].append(len(doc['nodes']))
    doc['nodes'].append(clone)
    return new_faces


def append_native(prior,target,parts):
    wire=prior.read_bytes()
    magic,count,triangles=struct.unpack_from('>III',wire)
    assert magic==0x48435332
    output=bytearray(struct.pack('>III',magic,count+len(parts),triangles+sum(len(faces) for _,faces,_ in parts)))
    output.extend(wire[12:])
    for name, faces, flags in parts:
        name=name.encode()
        output.extend(struct.pack('>H',len(name))+name+struct.pack('>BI',0,len(faces)))
        for triangle in faces:
            cross=np.cross(triangle[1]-triangle[0],triangle[2]-triangle[0])
            assert np.linalg.norm(cross)>1e-9
            output.extend(struct.pack('>9fB',*triangle.reshape(-1),flags))
    target.write_bytes(output)


def build(source, output):
    output.mkdir(parents=True,exist_ok=True)
    model=output/'motor-lodge-laundry.glb'
    physics=output/'motor-lodge-laundry.hcs2'
    doc,binary=read(source/model.name)
    table=placement(doc,binary,'Eight Pines office reception counter 01',TABLE,(45.35,43.99),0,np.array((.67,1.,.84)))
    towels=placement(doc,binary,'Eight Pines laundry linen shelf 01',TOWELS,(45.32,44.15),TOP+.0005,np.ones(3),
        'Rebuild Original cloth worn.001')
    table_bounds=(table.min(axis=(0,1)),table.max(axis=(0,1)))
    towels_bounds=(towels.min(axis=(0,1)),towels.max(axis=(0,1)))
    assert abs(table_bounds[1][1]-TOP)<.0001
    assert table_bounds[0][0]>45.06 and table_bounds[1][0]<45.64 and table_bounds[0][2]>43.30 and table_bounds[1][2]<44.68
    assert np.all(table_bounds[0][[0,2]] < towels_bounds[0][[0,2]]) and np.all(table_bounds[1][[0,2]] > towels_bounds[1][[0,2]])
    assert len(table)==92 and len(towels)==132
    write_glb(doc,binary,model)
    append_native(source/physics.name,physics,((TABLE,table,6),(TOWELS,towels,2)))
    row,_,authority=(source/'runtime-input.tsv').read_bytes().partition(b'\n')
    tail=b'\r\n' if row.endswith(b'\r') else b'\n'
    (output/'runtime-input.tsv').write_bytes(f'SOURCE\t{sha(model.read_bytes())}\t{sha(physics.read_bytes())}'.encode()+tail+authority)
    (output/'door-schedule.tsv').write_bytes((source/'door-schedule.tsv').read_bytes())
    proof=json.loads((source/'construction.json').read_bytes())
    signed={name:sha((output/name).read_bytes()) for name in (model.name,physics.name,'runtime-input.tsv','door-schedule.tsv')}
    (output/'source-hashes.tsv').write_text(''.join(f'{name}\t{digest}\n' for name,digest in signed.items()),encoding='utf8',newline='\n')
    proof.update(signed=signed,folding_station={
        'source_table_node':'Eight Pines office reception counter 01 / table_large_2',
        'source_towels_node':'Eight Pines laundry linen shelf 01 / level_laundry_shelf_worn',
        'table_bounds':[bound.round(6).tolist() for bound in table_bounds],
        'towels_bounds':[bound.round(6).tolist() for bound in towels_bounds],
        'body_open_side':'west / negative X',
        'new_faces':len(table)+len(towels),'runtime_added_sockets':0})
    (output/'construction.json').write_text(json.dumps(proof,indent=2)+'\n',encoding='utf8',newline='\n')
    print(signed)
    print(proof['folding_station'])


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--input",type=Path,default=SOURCE)
    parser.add_argument("--output",type=Path,default=OUT)
    args=parser.parse_args()
    build(args.input,args.output)
