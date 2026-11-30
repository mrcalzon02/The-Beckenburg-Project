"""Bind the Academy material atlases without moving any signed scene geometry."""

import argparse
from collections import Counter, defaultdict
from copy import deepcopy
from hashlib import sha256
import json
import math
from pathlib import Path
import re
import struct
import sys

import numpy as np

ROOT = Path(__file__).resolve().parents[1]
sys.path[:0] = [str(Path(__file__).resolve().parent), str(ROOT / 'tools')]
from append_static_glb import read
from build_academy_runtime import REBUILD, SOURCE, STEM, table
from academy_finish_textures import PALETTE, WET_ROOMS, WORN_ROOMS, bake_all

BASE = REBUILD / 'academy-residential-furnishing-pass'
OUTPUT = ROOT / 'build/academy-site-finish'
PREFIX = 'Beckenburg site finish / Academy / '
COMPONENTS = {5120:'i1',5121:'u1',5122:'<i2',5123:'<u2',5125:'<u4',5126:'<f4'}
DIMENSIONS = {'SCALAR':1,'VEC2':2,'VEC3':3,'VEC4':4}
FACADE = re.compile(r'wall|partition|header|lintel|gable|eave closure|masonry|facade|envelope|parapet|pier region')
HARD_FLOOR = re.compile(r'cloister|cellar|stair|deck|landing|pavement|porch|quadrangle|foundation')
CLOISTERS = {'west','east','north','south','upper-west','upper-east','upper-north'}
PLASTER_PAINT = {'study','dorm-1','dorm-2','dorm-3','dorm-4','student-change','reception','office','reading'}


def digest(path):
    return sha256(path.read_bytes()).hexdigest()


def accessor(document,binary,index):
    descriptor = document['accessors'][index]
    view = document['bufferViews'][descriptor['bufferView']]
    assert not descriptor.get('sparse') and view.get('buffer',0) == 0
    dtype = np.dtype(COMPONENTS[descriptor['componentType']])
    size = DIMENSIONS[descriptor['type']]
    start = view.get('byteOffset',0) + descriptor.get('byteOffset',0)
    stride = view.get('byteStride',dtype.itemsize*size)
    return np.ndarray((descriptor['count'],size),dtype=dtype,buffer=binary,offset=start,strides=(stride,dtype.itemsize))


def matrices(document):
    worlds = {}
    def visit(index,parent):
        node = document['nodes'][index]
        if 'matrix' in node:
            local = np.reshape(node['matrix'],(4,4),order='F')
        else:
            x,y,z,w = node.get('rotation',(0,0,0,1))
            assert abs(x*x+y*y+z*z+w*w - 1) < .00002
            rotation = np.asarray([
                [1-2*y*y-2*z*z,2*x*y-2*z*w,2*x*z+2*y*w],
                [2*x*y+2*z*w,1-2*x*x-2*z*z,2*y*z-2*x*w],
                [2*x*z-2*y*w,2*y*z+2*x*w,1-2*x*x-2*y*y],
            ])
            local = np.eye(4)
            local[:3,:3] = rotation @ np.diag(node.get('scale',(1,1,1)))
            local[:3,3] = node.get('translation',(0,0,0))
        assert index not in worlds, 'Expected a single parent for each active academy node'
        current = parent @ local
        worlds[index] = current
        for child in node.get('children',[]):
            visit(child,current)
    for index in document['scenes'][document.get('scene',0)]['nodes']:
        visit(index,np.eye(4))
    return worlds


def append_view(document,binary,payload,target=None):
    binary.extend(b'\0' * (-len(binary)%4))
    offset = len(binary)
    binary.extend(payload)
    view = dict(buffer=0,byteOffset=offset,byteLength=len(payload))
    if target is not None:
        view['target'] = target
    result = len(document['bufferViews'])
    document['bufferViews'].append(view)
    return result


def append_accessor(document,binary,array,component,kind,target):
    array = np.asarray(array,dtype=COMPONENTS[component])
    view = append_view(document,binary,array.tobytes(),target)
    row = dict(bufferView=view,componentType=component,count=len(array),type=kind)
    result = len(document['accessors'])
    document['accessors'].append(row)
    return result


def embed_material(document,binary,atlas):
    name = atlas['name']
    texture_indices = []
    sampler = len(document.setdefault('samplers',[]))
    repeat_u,repeat_v = atlas['texture_period']
    document['samplers'].append(dict(wrapS=10497 if repeat_u else 33071,wrapT=10497 if repeat_v else 33071,
                                     magFilter=9729,minFilter=9987))
    for label,image in [('albedo',atlas['albedo']),('tangent normal',atlas['normals'])]:
        view = append_view(document,binary,image)
        texture = len(document['textures'])
        source = len(document['images'])
        document['images'].append(dict(bufferView=view,mimeType='image/png',name=f'Academy {name} {label}'))
        document['textures'].append(dict(sampler=sampler,source=source,name=f'Academy {name} {label}'))
        texture_indices.append(texture)
    albedo,normals = texture_indices
    material = dict(name=PREFIX + name,alphaMode='OPAQUE',pbrMetallicRoughness=dict(
        baseColorFactor=[1,1,1,1],baseColorTexture=dict(index=albedo),metallicFactor=0,
        roughnessFactor=.67 if name in ('wash glazed tile','residential ceramic',*WET_ROOMS) else .91),
        normalTexture=dict(index=normals),extras=dict(beckenburgUvOrigin='TOP_LEFT'))
    index = len(document['materials'])
    document['materials'].append(material)
    return index


def interior(rooms, p):
    x,y,z = p
    for room in rooms:
        x0,z0,x1,z1 = room['bounds']
        if x0 + .004 <= x <= x1 - .004 and z0 + .004 <= z <= z1 - .004 and room['y'] - .03 <= y <= room['y'] + room['height'] + .03:
            return room
    return None


def wall_projection(normal, center, room, roof_section):
    axis = 0 if abs(normal[2]) >= abs(normal[0]) else 2
    if room is None or roof_section:
        return ('ashlar',axis,1,0,0.0,0.0,-1.0)
    name = room['id']
    if name in WET_ROOMS:
        return ('wash glazed tile',axis,1,0,0.0,room['y'] + 3.60,-1.0)
    if name in PLASTER_PAINT:
        return ('sage wainscot',axis,1,0,0.0,room['y'] + 3.60,-1.0)
    if room['y'] < 0:
        return ('ashlar',axis,1,0,0.0,0.0,-1.0)
    return ('lime plaster',axis,1,0,0.0,0.0,-1.0)


def projection(label, role, zone, normal, center, zones, rooms):
    floor = 'ceiling-cap' in role or 'floor' in role or 'deck' in role or HARD_FLOOR.search(label)
    roof = 'enclosed pitched roof' in role
    if roof:
        if normal[1] > .42 and ' roof ' in label:
            downslope = math.copysign(1,normal[0]) / normal[1]
            return ('slate',2,0,0,0.0,0.0,downslope)
        if abs(normal[1]) < .31:
            return wall_projection(normal, center,None,True)
        return ('ceiling limewash',0,2,0,0.0,0.0,1.0)
    if floor and not FACADE.search(label) and not ('frame' in role or 'bearing' in role or 'stair side' in role):
        if normal[1] > .75 and 'ceiling' not in label:
            if zone in WORN_ROOMS and abs(center[1]-zones[zone]['y']) < .035:
                x,z,*_ = zones[zone]['bounds']
                return (zone,0,2,0,x,z,1.0)
            family = 'stone flags' if HARD_FLOOR.search(label) or zone in CLOISTERS or zone not in zones else 'worn oak'
            if zone in WET_ROOMS:
                family = 'residential ceramic'
            return (family,0,2,0,0.0,0.0,1.0)
        if normal[1] < -.56:
            return ('ceiling limewash',0,2,0,0.0,0.0,1.0)
        if abs(normal[1]) < .3:
            facing_room = interior(rooms, center + normal * .145)
            return wall_projection(normal, center, facing_room, False)
        return None
    if abs(normal[1]) <= .31 and (FACADE.search(label) or FACADE.search(role)):
        if (
            normal[2] > .99 and abs(center[2] - 45.08) < .001 and -.01 <= center[1] <= 3.60
            and (label.startswith('flat route shell wall south s') or label == 'wall visitor-wc n'
                 or label == 'wall reception n')
        ):
            return ('visitor-cloister wall datum',0,1,0,22.0,3.60,-1.0)
        if (
            normal[0] > .99 and abs(center[0] - 45.08) < .001 and 3.59 <= center[1] <= 7.21
            and (label.startswith('flat route shell wall upper-east e') or label.startswith('flat route shell wall study w'))
        ):
            return ('sage wainscot',2,1,0,0.0,7.20,-1.0)
        facing_room = interior(rooms, center + normal * .145)
        return wall_projection(normal, center, facing_room, False)
    return None


def projected_uv(points, rule, atlas):
    _,u,v,_,ou,ov,orientation = rule
    span_u,span_v = atlas['metres']
    v_positions = (points[:,v] - ov) * orientation / span_v
    if not atlas['texture_period'][1]:
        v_positions = np.clip(v_positions,0,1)
    u_positions = (points[:,u] - ou) / span_u
    if not atlas['texture_period'][0]:
        u_positions = np.clip(u_positions,0,1)
    return np.column_stack((u_positions,v_positions))


def image_buffers(document,binary,source_binary,node,world,zones,rooms,palette,material_ids,mesh):
    label = node.get('name','').lower()
    metadata = node.get('extras',{})
    role = metadata.get('role','').lower()
    zone = metadata.get('zone','')
    if 'terrain' in label or 'supported route' in role or 'placement_id' in metadata:
        return mesh['primitives'],Counter(),0
    modified = []
    counts = Counter()
    mapped = 0
    for primitive in mesh['primitives']:
        source_material = document['materials'][primitive['material']]
        if source_material.get('alphaMode','OPAQUE') != 'OPAQUE' or 'baseColorTexture' in source_material.get('pbrMetallicRoughness',{}):
            modified.append(primitive)
            continue
        positions = accessor(document,source_binary,primitive['attributes']['POSITION'])
        transformed = positions @ world[:3,:3].T + world[:3,3]
        indices = accessor(document,source_binary,primitive['indices']).reshape(-1,3)
        faces = transformed[indices]
        normals = np.cross(faces[:,1] - faces[:,0],faces[:,2] - faces[:,0])
        lengths = np.linalg.norm(normals,axis=1)
        groups = defaultdict(list)
        for index,(tri,normal,length) in enumerate(zip(faces,normals,lengths)):
            rule = projection(label,role,zone,normal/length,np.mean(tri,axis=0),zones,rooms) if length > 1e-10 else None
            groups[rule].append(index)
        if set(groups) == {None}:
            modified.append(primitive)
            continue
        generated_indices = []
        for rule,rows in groups.items():
            output = deepcopy(primitive)
            face_indices = indices[rows]
            if len(groups) > 1:
                basis = document['accessors'][primitive['indices']]['componentType']
                output['indices'] = append_accessor(document,binary,face_indices.reshape(-1),basis,'SCALAR',34963)
            if rule is not None:
                key = rule[0]
                uv = projected_uv(transformed,rule,palette[key])
                assert np.isfinite(uv).all()
                # The glTF normal payload uses the tangent basis derived from
                # these coordinates. Preserve current editor vertex attributes.
                face_uv = uv[face_indices]
                duv, dv = face_uv[:,1] - face_uv[:,0], face_uv[:,2] - face_uv[:,0]
                cross_uv = duv[:,0] * dv[:,1] - duv[:,1] * dv[:,0]
                assert np.all(np.abs(cross_uv) > 1e-7), (label,key,cross_uv)
                projected = faces[rows]
                e1, e2 = projected[:,1] - projected[:,0], projected[:,2] - projected[:,0]
                tangent = (e1 * dv[:,1,None] - e2 * duv[:,1,None]) / cross_uv[:,None]
                tangent /= np.linalg.norm(tangent,axis=1)[:,None]
                reference = normals[rows] / lengths[rows,None]
                assert np.max(np.abs(np.sum(tangent * reference, axis=1))) < 1e-8
                assert 'NORMAL' in output['attributes']
                output['attributes']['TEXCOORD_0'] = append_accessor(document,binary,uv,5126,'VEC2',34962)
                output['material'] = material_ids[key]
                counts[key] += len(face_indices)
                mapped += len(face_indices)
            generated_indices.extend(map(tuple,face_indices))
            modified.append(output)
        assert Counter(generated_indices) == Counter(map(tuple,indices)), label
    return modified, counts, mapped


def save(path,document,binary):
    binary.extend(b'\0' * (-len(binary)%4))
    document['buffers'][0]['byteLength'] = len(binary)
    text = json.dumps(document,separators=(',',':'),ensure_ascii=False).encode('utf-8')
    text += b' ' * (-len(text)%4)
    size = 12 + 8 + len(text) + 8 + len(binary)
    assert size < 16_000_000, ('Native GLB budget',size)
    path.write_bytes(struct.pack('<III',0x46546c67,2,size) + struct.pack('<II',len(text),0x4e4f534a) + text
                     + struct.pack('<II',len(binary),0x004e4942) + binary)


def main(base,output):
    assert base.resolve() != output.resolve()
    output.mkdir(parents=True,exist_ok=True)
    signed = dict(row.split('\t') for row in (base/'source-hashes.tsv').read_text(encoding='utf-8').splitlines())
    for name in (STEM+'.glb',STEM+'.hcs2'):
        assert digest(base/name) == signed[name], name
    for name in ('runtime-input.tsv','door-schedule.tsv','electrical-schedule.tsv'):
        assert digest(REBUILD/'academy-runtime-review'/name) == signed[name], name
    layout = json.loads((SOURCE/'authored-layout.json').read_bytes())
    zones = {zone['id']:zone for zone in layout['zones']}
    rooms = [room for room in zones.values() if room['kind'] not in ('outside','outdoor','staging','yard','terrain')]
    rooms.sort(key=lambda z:(z['bounds'][2]-z['bounds'][0])*(z['bounds'][3]-z['bounds'][1]))
    placements = json.loads((base/'placements.json').read_bytes())
    palette = bake_all(output/'textures',zones,placements)
    model = base/(STEM+'.glb')
    document, original_data = read(model)
    original = deepcopy(document)
    world = matrices(document)
    binary = bytearray(original_data)
    material_ids = {key:embed_material(document,binary,atlas) for key,atlas in palette.items()}
    counts = Counter()
    authorship = []
    for index,matrix in sorted(world.items()):
        node = document['nodes'][index]
        if 'mesh' not in node:
            continue
        mesh_index = node['mesh']
        mesh = original['meshes'][mesh_index]
        primitives,material_count,mapped = image_buffers(document,binary,original_data,node,matrix,zones,rooms,palette,material_ids,mesh)
        if mapped:
            replacement = deepcopy(mesh)
            replacement['primitives'] = primitives
            document['meshes'].append(replacement)
            node['mesh'] = len(document['meshes'])-1
            counts.update(material_count)
            authorship.append(dict(node=node['name'],faces=dict(material_count)))
    finished = output/(STEM+'.glb')
    save(finished,document,binary)
    loaded,bits = read(finished)
    assert bits[:len(original_data)] == original_data
    assert loaded['accessors'][:len(original['accessors'])] == original['accessors']
    assert loaded['materials'][:len(original['materials'])] == original['materials']
    assert loaded['scenes'] == original['scenes']
    assert all({k:v for k,v in a.items() if k!='mesh'} == {k:v for k,v in b.items() if k!='mesh'}
               for a,b in zip(loaded['nodes'],original['nodes']))
    assert all(counts[name] == 2 for name in WORN_ROOMS), counts
    assert all(counts[name] > 0 for name in ('ashlar','slate','lime plaster','sage wainscot','wash glazed tile','ceiling limewash'))
    hcs = output/(STEM+'.hcs2')
    hcs.write_bytes((base/hcs.name).read_bytes())
    assert digest(hcs) == signed[hcs.name]
    table(output/'source-hashes.tsv',[(name,digest(finished) if name==finished.name else expected) for name,expected in signed.items()])
    texturing = {key:{k:v for k,v in atlas.items() if not isinstance(v,bytes)} for key,atlas in palette.items() if counts[key] > 0}
    proof = dict(source=signed,base_glb_bytes=model.stat().st_size,fitted_glb_sha256=digest(finished),
                 fitted_glb_bytes=finished.stat().st_size,unchanged_original_binary_bytes=len(original_data),
                 base_blend_sha256=digest(base/(STEM+'.blend')),unchanged_hcs2_sha256=signed[hcs.name],
                 painted_nodes=len(authorship),faces=dict(counts),materials=texturing,authorship=authorship,
                 tangent_bases_verified=sum(counts.values()),
                 estimated_albedo_rgba_bytes=sum(a['width']*a['height']*4 for a in texturing.values()),
                 estimated_albedo_mip_rgba_bytes=sum(a['width']*a['height']*4/3 for a in texturing.values()))
    (output/'surface-receipt.json').write_text(json.dumps(proof,indent=2)+'\n',encoding='utf-8',newline='\n')
    print(f'PASS {len(authorship)} measured architecture nodes, {sum(counts.values())} textured faces, {finished.stat().st_size} bytes')
    print(dict(counts))


if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('--base',type=Path,default=BASE)
    cli.add_argument('--output',type=Path,default=OUTPUT)
    options = cli.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
    main(options.base,options.output)
