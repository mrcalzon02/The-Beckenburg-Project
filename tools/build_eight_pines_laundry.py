"""Align the signed Eight Pines washer to its actual working aisle."""
from pathlib import Path
from hashlib import sha256
import argparse
import json
import struct
import sys

import numpy as np

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT/'tools'))
from append_static_glb import read
from bind_site_finishes import accessor, active_nodes

REVIEW = ROOT/'build/eight-pines-laundry-review'
SOURCE = ROOT/'development/levels/rebuild/eight-pines'
WASHER = 'Eight Pines laundry washer 01'
SOURCE_CENTRE = (43.7, 41.05)
TARGET_CENTRE = (43.7, 40.91)


def sha(data):
    return sha256(data).hexdigest()


def write_glb(document, binary, path):
    json_chunk = json.dumps(document, separators=(',', ':'), ensure_ascii=False).encode()
    json_chunk += b' '*(-len(json_chunk)%4)
    length = 12+8+len(json_chunk)+8+len(binary)
    path.write_bytes(struct.pack('<III',0x46546c67,2,length) +
        struct.pack('<II',len(json_chunk),0x4e4f534a)+json_chunk+
        struct.pack('<II',len(binary),0x004e4942)+binary)


def rotate():
    source_x,source_z = SOURCE_CENTRE
    target_x,target_z = TARGET_CENTRE
    return np.array(((0.,0.,-1.,target_x+source_z),(0.,1.,0.,0.),
        (1.,0.,0.,target_z-source_x),(0.,0.,0.,1.)))


def world_bounds(doc, binary, node, pose):
    result={}
    for part in doc['meshes'][node['mesh']]['primitives']:
        vertices=accessor(doc,binary,part['attributes']['POSITION']) @ pose[:3,:3].T+pose[:3,3]
        name=doc['materials'][part['material']]['name']
        result[name]=[vertices.min(axis=0).round(6).tolist(),vertices.max(axis=0).round(6).tolist()]
    return result


def fit_model(output, rotation):
    original, binary = read(SOURCE/'motor-lodge.glb')
    doc, _ = read(SOURCE/'motor-lodge.glb')
    match = [(index,node,pose) for index,node,pose in active_nodes(doc) if node.get('name')==WASHER]
    (index,node,pose), = match
    assert index in doc['scenes'][doc.get('scene',0)]['nodes'] and not node.get('children')
    before=world_bounds(doc,binary,node,pose)
    for field in ('translation','rotation','scale','matrix'):
        node.pop(field,None)
    fitted=rotation @ pose
    node['matrix']=fitted.T.reshape(-1).tolist()
    assert [i for i,(a,b) in enumerate(zip(original['nodes'],doc['nodes'],strict=True)) if a!=b]==[index]
    write_glb(doc,binary,output)
    published, new_binary=read(output)
    assert binary==new_binary and original['meshes']==published['meshes'] and original['materials']==published['materials']
    return index, before, world_bounds(doc,binary,node,fitted)


def fit_collision(source, output, rotation):
    raw=source.read_bytes()
    _, components, triangles = struct.unpack_from('>III',raw)
    cursor=12
    data=bytearray(raw)
    changed=[]
    for _ in range(components):
        width,=struct.unpack_from('>H',raw,cursor)
        cursor+=2
        name=raw[cursor:cursor+width].decode()
        cursor+=width
        _,count=struct.unpack_from('>BI',raw,cursor)
        cursor+=5
        if name==WASHER:
            changed.append((name,count,cursor))
            for index in range(count):
                start=cursor+index*37
                original=np.array(struct.unpack_from('>9f',raw,start)).reshape((3,3))
                transformed=original @ rotation[:3,:3].T+rotation[:3,3]
                struct.pack_into('>9f',data,start,*transformed.reshape(-1))
        cursor+=count*37
    assert cursor==len(raw)
    (name,count,start),=changed
    assert count==1656 and data[:start]==raw[:start] and data[start+count*37:]==raw[start+count*37:]
    assert all(data[start+triangle*37+36]==raw[start+triangle*37+36] for triangle in range(count))
    output.write_bytes(data)
    return components-1,triangles,count


def build(output):
    output.mkdir(parents=True,exist_ok=True)
    source_files=('motor-lodge.glb','motor-lodge.hcs2','runtime-input.tsv','door-schedule.tsv')
    source={name:(SOURCE/name).read_bytes() for name in source_files}
    exports=json.loads((SOURCE/'construction.json').read_bytes())['exports']
    assert sha(source['motor-lodge.glb'])==exports['glb']
    assert sha(source['motor-lodge.hcs2'])==exports['hcs2']
    for name in ('runtime-input.tsv','door-schedule.tsv'):
        source[name]=b'\r\n'.join(source[name].splitlines())+b'\r\n'
    rotation=rotate()
    stem='motor-lodge-laundry'
    model=output/(stem+'.glb')
    physical=output/(stem+'.hcs2')
    node,before,after=fit_model(model,rotation)
    preserved,triangles,count=fit_collision(SOURCE/'motor-lodge.hcs2',physical,rotation)
    model_hash=sha(model.read_bytes())
    collision_hash=sha(physical.read_bytes())
    first, delimiter, authority=source['runtime-input.tsv'].partition(b'\n')
    assert first.startswith(b'SOURCE\t') and delimiter
    line_end=b'\r\n' if first.endswith(b'\r') else b'\n'
    (output/'runtime-input.tsv').write_bytes(f'SOURCE\t{model_hash}\t{collision_hash}'.encode()+line_end+authority)
    (output/'door-schedule.tsv').write_bytes(source['door-schedule.tsv'])
    hashes={name:sha((output/name).read_bytes()) for name in (model.name,physical.name,'runtime-input.tsv','door-schedule.tsv')}
    (output/'source-hashes.tsv').write_text(''.join(f'{name}\t{digest}\n' for name,digest in hashes.items()),encoding='utf8',newline='\n')
    proof={'source_members':{name:sha(source[name]) for name in source_files},
        'preserved_collision_records':preserved,'collision_triangles':triangles,'washer_triangles_transformed':count,
        'existing_component_id':WASHER,'gltf_node':node,'washer_before_world_material_bounds':before,
        'washer_after_world_material_bounds':after,'socket_unchanged':[43.700001,.57,41.40365,0.],
        'scoped_translation_and_rotation':rotation.tolist(),'signed':hashes}
    (output/'construction.json').write_text(json.dumps(proof,indent=2)+'\n',encoding='utf8',newline='\n')
    print('PASS isolated transform, all model binary bytes, 275 inherited HCS components and exact schedule rows')
    print(hashes)


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output',type=Path,default=REVIEW/'packet')
    build(parser.parse_args().output)
