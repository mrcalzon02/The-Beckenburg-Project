"""Install the Eight Pines boiler, wall-supported branches and sealed roof flue."""

import argparse
from collections import Counter
from hashlib import file_digest
import json
import math
from pathlib import Path
import struct
from tempfile import TemporaryDirectory
from zipfile import ZipFile

import numpy as np

from append_static_glb import append, read
from bind_site_finishes import accessor, active_nodes
from build_eight_pines_guest_bath import ROOT, component, shape_triangles
from build_eight_pines_housekeeping import registered_faces
from build_eight_pines_manager_bath import encode
from build_eight_pines_manager_living import compact, prepare
from build_eight_pines_north_ridge import digest, save_glb
from native_collision_packet import split_native


PARENT = ROOT / 'development/levels/rebuild/eight-pines-manager-living-pass'
PARENT_STEM = 'motor-lodge-manager-living'
PARENT_ARCHIVE = 'a476d14b74ee5aebc7ac1a704362c58a4b3577302532a312af1796077c59e7c0'
PARENT_MANIFEST = {
    f'{PARENT_STEM}.glb': 'f3e00f91b692ca2235cf01f0bb9c52f2cc36b3232039d8274a85f16881a537ad',
    f'{PARENT_STEM}.hcs2': '9e1695a700e64414eddb930509b29790e2c14586144adfe68b974d2462d70a8e',
    'runtime-input.tsv': '23fa30728a98f15c1d549642f791cf3ab1affd13bd292869238b514e09b8134b',
    'door-schedule.tsv': '1dbc037e6eee77a5f1829d92a5e8a7c97eba288706daa56eb131cbe5cec2648c',
}
STEM = 'motor-lodge-heating-plant'
CAP_NAME = 'Ceiling cap plant'
CAP_PHYSICAL = '30:Ceiling cap plant'
BOILER_NAME = 'Eight Pines plant worn modern boiler 01'
BOILER_ASSET = ROOT / 'assets/runtime/models/level_boiler_modern_worn.glb'
BOILER_SHA = '20ee5d6959c9940f9ede3206189534ef905581f262655cba85dddfed16197d7a'
BOILER_PIVOT, BOILER_YAW = (39.91, 0, 48.90), 90
X, Z = 39.74, 48.90
ROOF_CUT = (X - .17, X + .17, Z - .17, Z + .17)
MATERIALS = {'red': 'Rebuild Original red worn', 'blue': 'Rebuild Original blue worn',
             'steel': 'Rebuild Original steel worn'}
HCS_LIMIT = 1e-24
N = 16
REVIEWED_GLTF = '02b192c8975c19f736ca17880635a74cbd01bc5e34af2163f538bef1052563de'
REVIEWED_HCS = '12e0452c521aa4f9b7341c8d0cd01596c81bddd2a971f4e753e0a09817f863bb'


def normalized(direction):
    direction=np.asarray(direction,dtype=float)
    return direction/np.linalg.norm(direction)


def tri(vertices):
    vertices=np.asarray(vertices,dtype=float)
    return np.asarray([(vertices[0],vertices[k],vertices[k+1]) for k in range(1,len(vertices)-1)])


def clipping(vertices, axis, level, keep_above):
    """Clip a polygon with interpolated local normal/UV data against one shell boundary."""
    if len(vertices)==0:
        return vertices
    out=[]
    previous=vertices[-1]
    previous_in=(previous[axis]>=level) if keep_above else (previous[axis]<=level)
    for current in vertices:
        current_in=(current[axis]>=level) if keep_above else (current[axis]<=level)
        if current_in!=previous_in:
            ratio=(level-previous[axis])/(current[axis]-previous[axis])
            out.append(previous+ratio*(current-previous))
        if current_in:
            out.append(current)
        previous,previous_in=current,current_in
    return np.asarray(out)


def roof_shell(document, source_binary):
    _, node, matrix = next(row for row in active_nodes(document) if row[1].get('name')==CAP_NAME)
    assert np.array_equal(matrix[:3,:3],np.eye(3))
    original, = document['meshes'][node['mesh']]['primitives']
    attrs=original['attributes']
    position=accessor(document,source_binary,attrs['POSITION'])+matrix[:3,3]
    normal=accessor(document,source_binary,attrs['NORMAL'])
    tex=accessor(document,source_binary,attrs['TEXCOORD_0'])
    indices=accessor(document,source_binary,original['indices']).reshape(-1,3)
    y0,y1=float(position[:,1].min()),float(position[:,1].max())
    x0,x1,z0,z1=ROOF_CUT
    regions=(((0,x0,False),),((0,x1,True),),
             ((0,x0,True),(0,x1,False),(2,z0,False)),
             ((0,x0,True),(0,x1,False),(2,z1,True)))
    vertices=np.concatenate((position,normal,tex),axis=1)
    faces=[]
    for face in vertices[indices]:
        if abs(face[0,4])<.99:
            faces.append(face)
            continue
        for region in regions:
            trimmed=face
            for boundary in region:
                trimmed=clipping(trimmed,*boundary)
            if len(trimmed)>=3:
                faces.extend(tri(trimmed))
    # Reveal faces keep the replacement cap itself a closed solid surrounding the shaft.
    reveals = (
        ([(x0,y0,z0),(x0,y1,z0),(x0,y1,z1),(x0,y0,z1)],(1,0,0)),
        ([(x1,y0,z1),(x1,y1,z1),(x1,y1,z0),(x1,y0,z0)],(-1,0,0)),
        ([(x1,y0,z0),(x1,y1,z0),(x0,y1,z0),(x0,y0,z0)],(0,0,1)),
        ([(x0,y0,z1),(x0,y1,z1),(x1,y1,z1),(x1,y0,z1)],(0,0,-1)),
    )
    for corners,normal in reveals:
        uv=((0,0),(0,1),(1,1),(1,0))
        faces.extend(tri([(*corner,*normal,*mapped) for corner,mapped in zip(corners,uv,strict=True)]))
    faces=np.asarray(faces)
    surface=np.cross(faces[:,1,:3]-faces[:,0,:3],faces[:,2,:3]-faces[:,0,:3])
    assert np.all(np.einsum('ij,ij->i',surface,faces[:,0,3:6])>0)
    return node,matrix,original['material'],faces


def put_accessor(document,binary,data,kind,component_type,target):
    binary.extend(b'\0'*(-len(binary)%4))
    view=dict(buffer=0,byteOffset=len(binary),byteLength=data.nbytes,target=target)
    binary.extend(data.tobytes())
    document['bufferViews'].append(view)
    info=dict(bufferView=len(document['bufferViews'])-1,componentType=component_type,count=len(data),type=kind)
    if kind=='VEC3' and target==34962:
        info.update(min=data.min(axis=0).tolist(),max=data.max(axis=0).tolist())
    document['accessors'].append(info)
    return len(document['accessors'])-1


def put_surface(document,binary,name,faces,material):
    flattened=faces.reshape(-1,8)
    attrs={name:put_accessor(document,binary,np.ascontiguousarray(flattened[:,begin:end],dtype='<f4'),kind,5126,34962)
           for name,begin,end,kind in (('POSITION',0,3,'VEC3'),('NORMAL',3,6,'VEC3'),('TEXCOORD_0',6,8,'VEC2'))}
    indices=put_accessor(document,binary,np.arange(len(flattened),dtype='<u2'),'SCALAR',5123,34963)
    document['meshes'].append({'name':name,'primitives':[dict(attributes=attrs,indices=indices,material=material)]})
    return len(document['meshes'])-1


def carton(x0,x1,y0,y1,z0,z1):
    a,b,c,d=(x0,y0,z0),(x1,y0,z0),(x1,y0,z1),(x0,y0,z1)
    e,f,g,h=(x0,y1,z0),(x1,y1,z0),(x1,y1,z1),(x0,y1,z1)
    return np.concatenate([tri(face) for face in ((a,b,c,d),(h,g,f,e),(b,a,e,f),(c,b,f,g),(d,c,g,h),(a,d,h,e))])


def tube(points,radius,count=12):
    points=np.asarray(points,dtype=float)
    axis=[normalized(delta) for delta in np.diff(points,axis=0)]
    tangent=[axis[0],*(normalized(a+b) for a,b in zip(axis,axis[1:])),axis[-1]]
    u=np.array([0.,1.,0.]) if abs(tangent[0][1])<.9 else np.array([1.,0.,0.])
    rings=[]
    for point,direction in zip(points,tangent,strict=True):
        u=normalized(u-direction*np.dot(u,direction))
        v=np.cross(direction,u)
        rings.append([point+radius*(math.cos(angle)*u+math.sin(angle)*v)
                      for angle in np.arange(count)*math.tau/count])
    faces=[*tri(rings[0][::-1]),*tri(rings[-1])]
    for start,end in zip(rings,rings[1:]):
        for i in range(count):
            j=(i+1)%count
            faces.extend(tri((start[i],start[j],end[j],end[i])))
    return np.asarray(faces)


def collar(y0,y1,outer,inner,square=False):
    def ring(height,radius,angular_square):
        radial=np.array([(math.cos(a),0,math.sin(a)) for a in np.arange(N)*math.tau/N])
        scale = (1/np.abs(radial).max(axis=1))[:,None] if angular_square else 1
        return radial*scale*radius+(X,height,Z)
    b,t=ring(y0,outer,square),ring(y1,outer,square)
    ib,it=ring(y0,inner,False),ring(y1,inner,False)
    faces=[]
    for i in range(N):
        j=(i+1)%N
        for quad in ((b[j],b[i],t[i],t[j]),(ib[i],ib[j],it[j],it[i]),
                     (t[j],t[i],it[i],it[j]),(b[i],b[j],ib[j],ib[i])):
            faces.extend(tri(quad))
    return np.asarray(faces)


def manufactured_surface(positions):
    normals=np.cross(positions[:,1]-positions[:,0],positions[:,2]-positions[:,0])
    normals/=np.linalg.norm(normals,axis=1)[:,None]
    packet=[]
    for face,normal in zip(positions,normals,strict=True):
        u_axis=np.zeros(3)
        u_axis[int(np.argmin(abs(normal)))]=1
        u=normalized(u_axis-normal*np.dot(u_axis,normal))
        v=np.cross(normal,u)
        packet.append([(*point,*normal,float(np.dot(point,u))/.42,float(np.dot(point,v))/.42) for point in face])
    return np.asarray(packet)


def fittings():
    parts={}
    for name,z,target in (('red',49.19,49.80),('blue',48.61,47.98)):
        direction=math.copysign(1,target-z)
        route=((39.424,2.3,z),(39.356,2.3,z),(39.323,2.3,z+direction*.035),
               (39.32,2.3,target-direction*.068),(39.32,2.28,target-direction*.025),
               (39.32,2.234,target),(39.32,-.013,target))
        parts[f'Eight Pines plant {name} riser and drop']=(name,tube(route,.047))
        bracket=np.concatenate([carton(39.236,39.344,level-.032,level+.032,target-.057,target+.057)
                                for level in (.65,1.64)])
        flange=tube(((39.32,-.004,target),(39.32,.025,target)),.073,16)
        parts[f'Eight Pines plant {name} wall anchors and floor flange']=('steel',np.concatenate((bracket,flange)))
    parts['Eight Pines plant steel flue duct']=('steel',collar(2.076,3.54,.14,.112))
    parts['Eight Pines plant sealed roof flashing']=('steel',np.concatenate((
        collar(2.836,3.004,.174,.134,True),
        collar(2.826,2.845,.212,.134,True),
        collar(2.996,3.025,.224,.134,True))))
    posts=[]
    for angle in np.arange(3)*math.tau/3:
        x,z=X+.121*math.cos(angle),Z+.121*math.sin(angle)
        posts.append(tube(((x,3.531,z),(x,3.64,z)),.018,8))
    hood=tube(((X,3.622,Z),(X,3.672,Z)),.207,16)
    parts['Eight Pines plant rain hood and stays']=('steel',np.concatenate((hood,*posts)))
    return parts


def qualify(positions):
    wire=positions.astype(np.float32).astype(np.float64)
    area=np.cross(wire[:,1]-wire[:,0],wire[:,2]-wire[:,0])
    return wire[np.einsum('ij,ij->i',area,area)>=HCS_LIMIT]


def as_geometry(document,binary,group):
    group_id,group_node,_=next(row for row in active_nodes(document) if row[1].get('name')==group)
    node_ids={group_id,*group_node.get('children',[])}
    return np.asarray([face for index,node,matrix in active_nodes(document) if index in node_ids and 'mesh' in node
                       for face,_ in shape_triangles(document,binary,node,matrix)])


def verify_predecessor(archive):
    files = {name: (PARENT / name).read_bytes() for name in PARENT_MANIFEST}
    manifest = (PARENT / 'source-hashes.tsv').read_bytes()
    if (dict(row.split('\t') for row in manifest.decode().splitlines()) != PARENT_MANIFEST
            or {name: digest(data) for name, data in files.items()} != PARENT_MANIFEST
            or digest(BOILER_ASSET.read_bytes()) != BOILER_SHA):
        raise ValueError('Heating plant input differs from the signed Living packet or stock boiler')
    if archive is not None:
        with archive.open('rb') as stream:
            if file_digest(stream, 'sha256').hexdigest() != PARENT_ARCHIVE:
                raise ValueError('Heating plant input archive differs from signed Manager Living')
            with ZipFile(stream) as package:
                prefix = 'org/beckenburg/sites/wld-16/manager-living/'
                for name, data in {**files, 'source-hashes.tsv': manifest}.items():
                    if package.read(prefix + name) != data:
                        raise ValueError(f'Manager Living archive mismatch for {name}')
                if digest(package.read(f'org/beckenburg/models/{BOILER_ASSET.name}')) != BOILER_SHA:
                    raise ValueError('Manager Living archive stock boiler mismatch')
    return files


def fit_render(work, target):
    stock_placement = work / 'stock-boiler-placed.glb'
    prepare(BOILER_ASSET, BOILER_NAME, BOILER_PIVOT, BOILER_YAW, stock_placement)
    assembled = work / 'living-stock-boiler.glb'
    append(PARENT / f'{PARENT_STEM}.glb', stock_placement, assembled, reuse_embedded_images=True)
    document, binary = read(assembled)
    raw = bytearray(binary)
    node, pose, roof_material, cut_roof = roof_shell(document, binary)
    cap_local = cut_roof.copy()
    cap_local[..., :3] -= pose[:3, 3]
    node['mesh'] = put_surface(document, raw, CAP_NAME, cap_local, roof_material)
    roof_world = as_geometry(document, raw, CAP_NAME)
    boiler_world = as_geometry(document, raw, BOILER_NAME)
    roof_flags = [7 if normal[1] > .99 else 6 for normal in cut_roof[:, 0, 3:6]]
    assert np.array_equal(qualify(roof_world), roof_world)
    stock = next(node for _, node, _ in active_nodes(document) if node.get('name') == BOILER_NAME)
    child, = stock['children']
    stock_primitives = document['meshes'][document['nodes'][child]['mesh']]['primitives']
    bindings = {document['materials'][ref['material']]['name']: ref['material'] for ref in stock_primitives}
    roots = document['scenes'][document.get('scene', 0)]['nodes']
    geometry = {}
    for name, (surface, faces) in fittings().items():
        packet = manufactured_surface(faces)
        mesh = put_surface(document, raw, name, packet, bindings[MATERIALS[surface]])
        roots.append(len(document['nodes']))
        document['nodes'].append(dict(name=name, mesh=mesh))
        registered = as_geometry(document, raw, name)
        assert len(qualify(registered)) == len(registered)
        geometry[name] = registered
    intermediate = work / 'plant-fitted-staging.glb'
    save_glb(document, raw, intermediate)
    stats = compact(intermediate, target)
    if target.stat().st_size > 16_000_000 or stats['retained_counts']['images'] != 64:
        raise ValueError('Eight Pines plant GLB exceeds the approved native resource dimensions')
    if digest(target.read_bytes()) != REVIEWED_GLTF:
        raise ValueError('Installed render geometry differs from the reviewed plant fit')
    return roof_world, roof_flags, boiler_world, geometry, stats


def fit_collision(path, signed, roof, roof_flags, boiler, fixtures):
    _, old_flags, closed = registered_faces(next(raw for name, _, raw in signed if name == CAP_PHYSICAL))
    assert len(signed) == 476 and closed == 1 and Counter(old_flags) == {6: 10, 7: 2}
    replacement = component(CAP_PHYSICAL, roof, roof_flags, True)
    inherited = [replacement if name == CAP_PHYSICAL else (name, count, raw) for name, count, raw in signed]
    boiler_body = qualify(boiler)
    additions = [component(BOILER_NAME, boiler_body, [6] * len(boiler_body), False)]
    for name, positions in fixtures.items():
        # The flue has open ends. Level roof support transfers to the top flashing.
        direction = np.cross(positions[:, 1] - positions[:, 0], positions[:, 2] - positions[:, 0])
        flags = [7 if 'flashing' in name and normal[1] > 0 and np.all(face[:, 1] >= 2.99) else 6
                 for face, normal in zip(positions, direction, strict=True)]
        additions.append(component(name, positions, flags, False))
    combined = inherited + additions
    data = struct.pack('>III', 0x48435332, len(combined), sum(count for _, count, _ in combined))
    data += b''.join(raw for _, _, raw in combined)
    if digest(data) != REVIEWED_HCS:
        raise ValueError('Installed native geometry differs from the reviewed plant fit')
    path.write_bytes(data)
    return additions


def build(output, archive):
    source = verify_predecessor(archive)
    output.mkdir(parents=True, exist_ok=True)
    model = output / f'{STEM}.glb'
    physical = output / f'{STEM}.hcs2'
    inherited = split_native(PARENT / f'{PARENT_STEM}.hcs2')
    with TemporaryDirectory(prefix='heating-plant-', dir=output.parent) as directory:
        roof, roof_flags, boiler, fixtures, compaction = fit_render(Path(directory), model)
    additions = fit_collision(physical, inherited, roof, roof_flags, boiler, fixtures)
    signed = {path.name: digest(path.read_bytes()) for path in (model, physical)}
    header, newline, authority = source['runtime-input.tsv'].partition(b'\n')
    assert newline and header.startswith(b'SOURCE\t')
    ending = b'\r\n' if header.endswith(b'\r') else b'\n'
    (output / 'runtime-input.tsv').write_bytes(encode(('SOURCE', *signed.values()), ending) + authority)
    (output / 'door-schedule.tsv').write_bytes(source['door-schedule.tsv'])
    for name in ('runtime-input.tsv', 'door-schedule.tsv'):
        signed[name] = digest((output / name).read_bytes())
    (output / 'source-hashes.tsv').write_text(''.join(f'{name}\t{sha}\n' for name, sha in signed.items()),
                                              encoding='utf8', newline='\n')
    report = dict(predecessor_archive_sha256=PARENT_ARCHIVE, predecessor_files=PARENT_MANIFEST,
                  boiler={'source': BOILER_ASSET.name, 'sha256': BOILER_SHA,
                          'pivot_m': BOILER_PIVOT, 'yaw_degrees': BOILER_YAW, 'render_triangles': len(boiler)},
                  retained_native_components=len(inherited) - 1,
                  replacement_cap={'component': CAP_PHYSICAL, 'opening_x0_x1_z0_z1': ROOF_CUT,
                                   'ceiling_underside_m': 2.84, 'roof_top_m': 3.0,
                                   'collision_flags': dict(sorted(Counter(roof_flags).items()))},
                  plant_collision_triangles={name: count for name, count, _ in additions},
                  render_glb_bytes=model.stat().st_size, active_images=compaction['retained_counts']['images'],
                  signed=signed)
    (output / 'construction.json').write_text(json.dumps(report, indent=2) + '\n', encoding='utf8', newline='\n')
    print(json.dumps(signed, indent=2))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--archive', type=Path, help='verify and bind the original signed Manager Living JAR')
    options = parser.parse_args()
    build(options.output, options.archive)
