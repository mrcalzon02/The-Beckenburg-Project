"""Bind baked textures to selected static GLB faces without replacing source geometry."""

from collections import Counter, defaultdict
from copy import deepcopy
from dataclasses import dataclass
from hashlib import sha256
import json
import struct

import numpy as np

from append_static_glb import read


@dataclass(frozen=True)
class Projection:
    material: str
    u: tuple
    v: tuple
    offset: tuple = (0,0)


def transform(node):
    if 'matrix' in node:
        return np.asarray(node['matrix'],dtype=np.float64).reshape(4,4).T
    x,y,z,w = node.get('rotation',(0,0,0,1))
    pose = np.eye(4)
    pose[:3,:3] = np.asarray(((1-2*(y*y+z*z),2*(x*y-z*w),2*(x*z+y*w)),
                              (2*(x*y+z*w),1-2*(x*x+z*z),2*(y*z-x*w)),
                              (2*(x*z-y*w),2*(y*z+x*w),1-2*(x*x+y*y)))) * np.asarray(node.get('scale',(1,1,1)))
    pose[:3,3] = node.get('translation',(0,0,0))
    return pose


def active_nodes(document):
    def walk(index,parent):
        node = document['nodes'][index]
        pose = parent @ transform(node)
        yield index,node,pose
        for child in node.get('children',()):
            yield from walk(child,pose)
    for node in document['scenes'][document.get('scene',0)]['nodes']:
        yield from walk(node,np.eye(4))


def accessor(document,binary,index):
    acc = document['accessors'][index]
    assert 'sparse' not in acc and not acc.get('normalized',False),acc
    view = document['bufferViews'][acc['bufferView']]
    wire_type = np.dtype({5121:'u1',5123:'<u2',5125:'<u4',5126:'<f4'}[acc['componentType']])
    width = {'SCALAR':1,'VEC2':2,'VEC3':3,'VEC4':4}[acc['type']]
    offset = view.get('byteOffset',0)+acc.get('byteOffset',0)
    return np.ndarray((acc['count'],width),dtype=wire_type,buffer=binary,offset=offset,
                      strides=(view.get('byteStride',wire_type.itemsize*width),wire_type.itemsize))


def tangents(normals, u, v):
    tangent = u - normals * (normals @ u)[:,None]
    lengths = np.linalg.norm(tangent,axis=1)
    # An unused vertex can belong to a source face on the other projection.
    # Such vertices are outside the retained index set for this material group.
    tangent[lengths<1e-8] = (1,0,0)
    tangent /= np.maximum(np.linalg.norm(tangent,axis=1),1e-8)[:,None]
    handedness = np.where(np.cross(normals,tangent) @ v < 0,-1,1)
    return np.column_stack((tangent,handedness)).astype('<f4')


def bind(source,target,assets,select,emit_tangents=False):
    original,unchanged = read(source)
    document = deepcopy(original)
    binary = bytearray(unchanged)
    for key in ('images','samplers','textures','materials'):
        document.setdefault(key,[])

    def view(data,target=None):
        binary.extend(b'\0'*(-len(binary)%4))
        spec = {'buffer':0,'byteOffset':len(binary),'byteLength':len(data)}
        if target is not None:
            spec['target'] = target
        document['bufferViews'].append(spec)
        binary.extend(data)
        return len(document['bufferViews'])-1

    def values(data,dimension,index_data=False):
        index = view(data.tobytes(),34963 if index_data else 34962)
        record = {'bufferView':index,'componentType':5123 if data.dtype==np.dtype('<u2') else 5125 if index_data else 5126,
                  'count':len(data),'type':dimension}
        document['accessors'].append(record)
        return len(document['accessors'])-1

    material_ids = {}
    sampler = {}
    image_ids = {}
    texture_ids = {}

    def texture(name,png,repeat):
        if repeat not in sampler:
            wrap = 10497 if repeat else 33071
            sampler[repeat] = len(document['samplers'])
            document['samplers'].append({'minFilter':9987,'magFilter':9729,'wrapS':wrap,'wrapT':wrap})
        signature = sha256(png).digest()
        if signature not in image_ids:
            image_ids[signature] = len(document['images'])
            document['images'].append({'mimeType':'image/png','name':name,'bufferView':view(png)})
        key = (image_ids[signature],sampler[repeat])
        if key not in texture_ids:
            texture_ids[key] = len(document['textures'])
            document['textures'].append({'source':key[0],'sampler':key[1]})
        return texture_ids[key]

    def material(name):
        if name not in material_ids:
            albedo,normal,repeat = assets[name]
            result = {'name':name,'pbrMetallicRoughness':{'baseColorTexture':{'index':texture(name+' albedo',albedo,repeat)},
                'metallicFactor':0,'roughnessFactor':.86},'normalTexture':{'index':texture(name+' tangent normal',normal,repeat)}}
            material_ids[name] = len(document['materials'])
            document['materials'].append(result)
        return material_ids[name]

    modified = []
    by_material = Counter()
    for node_index,node,pose in active_nodes(original):
        if 'mesh' not in node:
            continue
        name = node.get('name','')
        mesh = original['meshes'][node['mesh']]
        parts = []
        affected = False
        for primitive in mesh['primitives']:
            attrs = primitive['attributes']
            spec = original['materials'][primitive['material']]
            pbr = spec.get('pbrMetallicRoughness',{})
            if pbr.get('baseColorTexture') or spec.get('alphaMode','OPAQUE')!='OPAQUE':
                parts.append(primitive)
                continue
            assert primitive.get('mode',4)==4 and 'indices' in primitive, name
            indices = accessor(original,unchanged,primitive['indices']).reshape(-1,3)
            local = accessor(original,unchanged,attrs['POSITION']).astype(np.float64)
            world = local @ pose[:3,:3].T + pose[:3,3]
            groups = defaultdict(list)
            for ids in indices:
                points = world[ids]
                a,b,c = points
                n = np.cross(b-a,c-a)
                length = np.linalg.norm(n)
                selected = select(name,spec.get('name',''),points.mean(axis=0),n/length) if length>1e-8 else None
                groups[selected].append(ids)
            if len(groups)==1 and None in groups:
                parts.append(primitive)
                continue
            affected = True
            assert sum(len(group) for group in groups.values())==len(indices)
            for projection,items in groups.items():
                group = deepcopy(primitive)
                if len(items)!=len(indices):
                    short = len(local)<=65536
                    group['indices'] = values(np.asarray(items,dtype='<u2' if short else '<u4').reshape(-1),'SCALAR',True)
                if projection is not None:
                    u = np.asarray(projection.u)
                    v = np.asarray(projection.v)
                    uv = np.column_stack((world @ u,world @ v)) + np.asarray(projection.offset)
                    used = np.unique(np.asarray(items))
                    assert np.isfinite(uv[used]).all() and (assets[projection.material][2] or (
                        uv[used].min()>-.00001 and uv[used].max()<1.00001)), (name,projection,uv[used].min(),uv[used].max())
                    group['attributes']['TEXCOORD_0'] = values(uv.astype('<f4'),'VEC2')
                    group['attributes'].pop('TANGENT',None)
                    if emit_tangents:
                        normals = accessor(original,unchanged,attrs['NORMAL']).astype(np.float64)
                        group['attributes']['TANGENT'] = values(tangents(normals,pose[:3,:3].T @ u,pose[:3,:3].T @ v),'VEC4')
                    group['material'] = material(projection.material)
                    by_material[projection.material] += len(items)
                parts.append(group)
        if affected:
            changed = deepcopy(mesh)
            changed['primitives'] = parts
            document['nodes'][node_index]['mesh'] = len(document['meshes'])
            document['meshes'].append(changed)
            modified.append(name)
    assert binary[:len(unchanged)]==unchanged
    binary.extend(b'\0'*(-len(binary)%4))
    document['buffers'][0]['byteLength'] = len(binary)
    header = json.dumps(document,separators=(',',':'),ensure_ascii=False).encode()
    header += b' '*(-len(header)%4)
    total = 12+8+len(header)+8+len(binary)
    target.write_bytes(struct.pack('<III',0x46546c67,2,total)+struct.pack('<II',len(header),0x4e4f534a)+header
                       +struct.pack('<II',len(binary),0x004e4942)+binary)
    return {'source_binary_bytes_retained':len(unchanged),'retained_node_transforms':len(original['nodes']),
            'modified_architecture_nodes':modified,'rebound_triangles_by_material':dict(sorted(by_material.items()))}
