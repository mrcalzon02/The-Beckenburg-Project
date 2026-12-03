"""Remove redundant vertical faces from the signed Parish partition returns."""

from argparse import ArgumentParser
from collections import Counter
from copy import deepcopy
from pathlib import Path
import json
import struct
import sys

import numpy as np

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT/'tools'))
from bind_site_finishes import accessor, active_nodes, read

X_RECEIVERS = {
    'Wall conversation-entry E': ('Wall nave W',),
    'Wall conversation-entry E.001': ('Wall nave W.001',),
    'Header conversation-entry E': ('Header nave W',),
    'Wall chapel W': ('Wall nave E',),
    'Wall chapel W.001': ('Wall nave E.001',),
    'Header chapel W': ('Header nave E',),
    'Header chapel W.002': ('Wall nave E','Header nave E'),
}
Z_RECEIVERS = {
    'Wall vestry S': ('Wall chapel N',),
    'Wall vestry S.001': ('Wall chapel N.001',),
    'Header vestry S': ('Header chapel N',),
}


def faces_plane(triangle, axis):
    distance = np.ptp(triangle,axis=0)
    return distance[axis] < 1e-5 and min(np.delete(distance,axis)) > .1


def cross(a,b):
    return a[0]*b[1]-a[1]*b[0]


def covers(receiver, point, axis):
    if abs(point[axis]-receiver[0,axis]) > .000008:
        return False
    a,b,c = np.delete(receiver,axis,axis=1)
    p = np.delete(point,axis)
    edges = (cross(b-a,p-a),cross(c-b,p-b),cross(a-c,p-c))
    return min(edges)>-1e-5 or max(edges)<1e-5


def trim(source, target):
    old, source_bin = read(source)
    document = deepcopy(old)
    binary = bytearray(source_bin)
    by_name = {n['name']:(i,n,pose) for i,n,pose in active_nodes(old) if 'mesh' in n and n.get('name')}

    def rows(entry):
        _,node,pose = entry
        for spec in old['meshes'][node['mesh']]['primitives']:
            indices = accessor(old,source_bin,spec['indices']).reshape(-1,3)
            local = accessor(old,source_bin,spec['attributes']['POSITION']).astype(np.float64)
            world = local@pose[:3,:3].T+pose[:3,3]
            yield spec,indices,world[indices]

    def reindex(spec, indices):
        binary.extend(b'\0'*(-len(binary)%4))
        encoded = indices.tobytes()
        document['bufferViews'].append({'buffer':0,'byteOffset':len(binary),'byteLength':len(encoded),'target':34963})
        binary.extend(encoded)
        acc = dict(old['accessors'][spec['indices']], bufferView=len(document['bufferViews'])-1,
                   byteOffset=0, count=indices.size)
        acc.pop('min',None)
        acc.pop('max',None)
        document['accessors'].append(acc)
        return dict(spec, indices=len(document['accessors'])-1)

    proof = {}
    for name, receivers in (X_RECEIVERS | Z_RECEIVERS).items():
        axis = 0 if name in X_RECEIVERS else 2
        entry = by_name[name]
        receiver_faces = [face for other in receivers for _,_,faces in rows(by_name[other])
                          for face in faces if faces_plane(face,axis)]
        mesh = deepcopy(old['meshes'][entry[1]['mesh']])
        mesh['primitives'] = []
        faces_removed = 0
        sampled_points = 0
        ranges = Counter()
        for spec,indices,faces in rows(entry):
            keep = []
            for ids,face in zip(indices,faces):
                if not faces_plane(face,axis):
                    keep.append(ids)
                    continue
                a,b,c = face
                for i in range(11):
                    for j in range(11-i):
                        p = a+(b-a)*i/10+(c-a)*j/10
                        assert any(covers(receiver,p,axis) for receiver in receiver_faces), (name,tuple(p))
                        sampled_points += 1
                faces_removed += 1
                ranges[round(float(a[axis]),4)] += 1
            if len(keep)==len(indices):
                mesh['primitives'].append(spec)
            elif keep:
                mesh['primitives'].append(reindex(spec,np.asarray(keep,dtype=indices.dtype)))
        assert faces_removed==4 and len(ranges)==2, (name,faces_removed,ranges)
        document['nodes'][entry[0]]['mesh'] = len(document['meshes'])
        document['meshes'].append(mesh)
        proof[name] = dict(retained_receivers=receivers, world_axis='X' if axis==0 else 'Z',
                           trimmed_plane_triangle_counts=dict(ranges),
                           measured_coverage_points=sampled_points)
    assert document['materials']==old['materials'] and document['textures']==old['textures'] and document['images']==old['images']
    assert binary[:len(source_bin)]==source_bin
    binary.extend(b'\0'*(-len(binary)%4))
    document['buffers'][0]['byteLength'] = len(binary)
    header = json.dumps(document,separators=(',',':'),ensure_ascii=False).encode()
    header += b' '*(-len(header)%4)
    total = 12+8+len(header)+8+len(binary)
    target.write_bytes(struct.pack('<III',0x46546c67,2,total)+struct.pack('<II',len(header),0x4e4f534a)+header
                       +struct.pack('<II',len(binary),0x004e4942)+binary)
    print(f'Exact planar coverage verified and trimmed on both faces of {len(proof)} original wall pieces')
    return proof


if __name__ == '__main__':
    cli = ArgumentParser(description=__doc__)
    cli.add_argument('source',type=Path)
    cli.add_argument('target',type=Path)
    cli.add_argument('receipt',type=Path)
    args = cli.parse_args(sys.argv[sys.argv.index('--')+1:])
    args.receipt.write_text(json.dumps(trim(args.source,args.target),indent=2)+'\n',encoding='utf-8',newline='\n')
