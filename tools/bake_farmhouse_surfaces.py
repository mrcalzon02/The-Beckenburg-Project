"""Bake and bind Hollowmere's occupied, working and weathered building finishes."""

import argparse
from hashlib import sha256
import json
from pathlib import Path
import shutil
import struct
import sys
import zlib

import numpy as np

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/'tools'))
from append_static_glb import read
from bind_site_finishes import Projection, accessor, active_nodes, bind


REBUILD = ROOT/'development/levels/rebuild'
SOURCE = REBUILD/'farmhouse-service-furnishing-pass'
DOMESTIC = REBUILD/'farmhouse-domestic-furnishing-pass'
SHARED = REBUILD/'farmhouse-runtime-review'
CONCEPT = ROOT/'assets/concept-art/v001/04-environments/farmhouse-environment-original.png'
OUTPUT = ROOT/'build/hollowmere-surface-review/candidate'
STEM = 'measured-architecture'
PREFIX = 'Beckenburg site finish / Hollowmere / '
ATLASES = {
    'house ground': ((11.7,9.7,26.3,28.3), (832,1056), 0),
    'house upper': ((11.7,9.7,26.3,28.3), (768,960), 3),
    'root cellar': ((11.7,9.7,26.3,28.3), (512,672), -3),
    'barn ground': ((30.7,8.7,43.3,24.3), (512,640), 0),
    'barn loft': ((30.7,8.7,43.3,24.3), (448,544), 3),
    'washhouse and workshop': ((26.7,25.7,39.3,33.3), (576,352), 0),
}
TRAFFIC = {
    'house ground': ((.63, ((23,28),(23,25),(20,25),(16,24),(16,20),(16,18),(16,15),(17,13),(17,10))),
                     (.49, ((17.4,11.5),(15,11.5),(13.45,11.5))),
                     (.44, ((19.2,14.6),(18.1,11.6))),(.46,((20,19.2),(18.4,19.2),(16,18)))),
    'house upper': ((.48,((21.5,27.3),(21.5,17),(21.5,11))),(.56,((21.5,17),(18,17),(14.85,17),(14.85,15.45))),
                    (.43,((21.5,23.8),(20,24),(16,24))),(.39,((18.6,17),(17.4,17),(17.4,15.6)))),
    'root cellar': ((.60,((23,24),(20,24),(16,21),(16,13))),),
    'barn ground': ((.90,((37,9),(37,24))),(.68,((41,17.5),(38.5,17.5),(36,17.5),(33,18.2))),
                    (.55,((37,13),(33.5,12))),(.47,((37,22.2),(32.6,22.2)))),
    'barn loft': ((.65,((41,23),(39,23),(37.2,23),(35,20),(32.5,20))),),
    'washhouse and workshop': ((.60,((29,33),(29,29.65),(29.28,30.90))),(.69,((34.63,33),(34,30),(33.6,27.5))),
                               (.45,((34,30),(37.7,28.5)))),
}
SURFACES = {
    'wheat lime plaster': ('plaster',(177,151,116)),
    'faded bedroom distemper': ('plaster',(167,150,148)),
    'milk paint and limewash': ('wash',(155,159,129)),
    'split pine ceiling lining': ('board',(130,104,76)),
    'silvered clapboards': ('siding',(117,103,87)),
    'barn sawn boards': ('board',(112,91,66)),
    'weathered service siding': ('siding',(111,94,70)),
    'root-cellar rubble': ('rubble',(121,105,84)),
    'house broken-coursed slate': ('slate',(77,78,84)),
    'barn and washhouse split shakes': ('shakes',(100,83,67)),
}


def png(pixels):
    height,width,_ = pixels.shape
    raw = np.empty((height,width*3+1),dtype=np.uint8)
    raw[:,0] = 1
    raw[:,1:] = pixels.reshape(height,-1)
    raw[:,4:] -= raw[:,1:-3].copy()

    def chunk(tag,data):
        return struct.pack('>I',len(data))+tag+data+struct.pack('>I',zlib.crc32(tag+data))
    return b'\x89PNG\r\n\x1a\n'+chunk(b'IHDR',struct.pack('>2IBBBBB',width,height,8,2,0,0,0)) \
        +chunk(b'IDAT',zlib.compress(raw.tobytes(),9))+chunk(b'IEND',b'')


def texture_pair(rgb,height,dx,dy):
    albedo = (np.round(np.clip(rgb,0,254)/2)*2).astype(np.uint8)
    dv,du = np.gradient(height,dy,dx)
    normals = np.dstack((-du,-dv,np.ones_like(du)))
    normals /= np.linalg.norm(normals,axis=2)[:,:,None]
    baked = np.round((normals*.5+.5)*255).astype(np.uint8)
    return albedo,baked


def coords(bounds,size):
    x0,y0,x1,y1 = bounds
    width,height = size
    dx,dy = (x1-x0)/width,(y1-y0)/height
    return (np.meshgrid(x0+(np.arange(width)+.5)*dx,y0+(np.arange(height)+.5)*dy),dx,dy)


def hash_noise(x,y,seed):
    value = np.sin(x*93.261+y*55.423+seed*27.383)*49297.114
    return value-np.floor(value)


def field(x,y,scale,seed):
    x,y = x/scale,y/scale
    a,b = np.floor(x),np.floor(y)
    u,v = x-a,y-b
    u,v = u*u*(3-2*u),v*v*(3-2*v)
    return ((1-u)*hash_noise(a,b,seed)+u*hash_noise(a+1,b,seed))*(1-v) \
        + ((1-u)*hash_noise(a,b+1,seed)+u*hash_noise(a+1,b+1,seed))*v


def distance(x,z,route):
    best = np.full_like(x,100.)
    for (a,b),(c,d) in zip(route,route[1:]):
        weight = np.clip(((x-a)*(c-a)+(z-b)*(d-b))/((c-a)**2+(d-b)**2),0,1)
        best = np.minimum(best,np.hypot(x-a-(c-a)*weight,z-b-(d-b)*weight))
    return best


def floor_texture(name,bounds,size,level,rooms,furnishings):
    (x,z),dx,dz = coords(bounds,size)
    room_map = np.zeros(x.shape,dtype=np.int16)
    perimeter = np.full_like(x,3.)
    for index,(room,(xmin,zmin,xmax,zmax,y)) in enumerate(rooms.items(),1):
        if y==level:
            region = (x>=xmin)&(x<=xmax)&(z>=zmin)&(z<=zmax)
            room_map[region] = index
            perimeter[region] = np.minimum.reduce([x[region]-xmin,xmax-x[region],z[region]-zmin,zmax-z[region]])
    traffic = np.maximum.reduce([np.exp(-(distance(x,z,route)/width)**2) for width,route in TRAFFIC[name]])
    contact = np.zeros_like(x)
    for low,high in furnishings:
        if abs(low[1]-level)>.009:
            continue
        gap = np.hypot(np.maximum.reduce([low[0]-x,x-high[0],np.zeros_like(x)]),
                       np.maximum.reduce([low[2]-z,z-high[2],np.zeros_like(x)]))
        contact = np.maximum(contact,np.exp(-gap*8))
    edge = np.exp(-perimeter*6)
    dust = np.clip((edge*.60+contact*.34)*(1-.80*traffic),0,.88)
    shade = field(x,z,.37,17)-.5
    grain = field(x,z,.067,13)-.5
    saw = np.sin((x+field(x,z,.39,7)*.011)*167 + .75*np.sin(z*4))
    plank = np.floor(x/.245)
    end = (z+hash_noise(plank,0,1)*3.55)%3.55
    margin = np.minimum(x%.245,.245-x%.245)
    joint = np.maximum(np.maximum(1-margin/.010,0),np.maximum(1-np.minimum(end,3.55-end)/.015,0))
    knots = np.hypot((x%.245-.14)*5,(z+hash_noise(plank,1,4)*2.15)%2.15-1.075)
    wood = 16*(hash_noise(plank,np.floor(z/3.55),3)-.5) + 15*shade+4*saw+7*grain
    wood += np.sin(knots*85)*np.exp(-knots*6)*10 - 35*joint + 14*traffic - 26*dust
    relief = -.0016*joint + .00045*saw + .0017*grain
    base = (145,111,75) if name=='house ground' else (153,120,89) if name=='house upper' else (123,99,68)
    rgb = np.asarray(base)+wood[:,:,None]*np.asarray((1,.90,.76))

    def choose(ids):
        return np.isin(room_map,[room for room,name in enumerate(rooms,1) if name in ids])
    hard = choose({'mudroom','kitchen','prep','pantry','cleaner','wc','wash','laundry','repair','parts','work-store'})
    if name=='root cellar':
        hard = np.ones_like(hard)
    if name=='washhouse and workshop':
        hard = np.ones_like(hard)
    z_width = .43 if name=='root cellar' else .285
    x_width = .58 if name=='root cellar' else .355
    row = np.floor(z/z_width)
    p = (x+np.mod(row,2)*x_width*.5)/x_width
    q = z/z_width
    grout = np.maximum(1-np.minimum(np.abs(p-np.round(p))*x_width,np.abs(q-np.round(q))*z_width)/.014,0)
    tile = hash_noise(np.floor(p),np.floor(q),8)-.5
    age = 17*tile+21*shade+grain*9 - 42*grout + 9*traffic - 24*dust
    mineral = (128,105,86) if name=='root cellar' else (151,106,76)
    laundry = choose({'laundry','wash','wc'})
    flags = np.where(laundry[:,:,None],(142,132,111),mineral)+age[:,:,None]*np.asarray((1,.84,.70))
    rgb[hard] = flags[hard]
    relief[hard] = (-.0026*grout+.0015*grain)[hard]

    if name=='barn ground':
        clods = field(x,z,.045,83)-.5
        straw = (np.sin(x*111-z*32+71*grain)>.87)*np.maximum(edge,1-traffic)*np.maximum(0,shade+.32)
        ruts = np.exp(-((x-36.12)/.26)**2)*(z<22)+np.exp(-((x-37.86)/.31)**2)*(z>10)
        aged = 20*shade+21*clods+34*straw-24*ruts-10*traffic-13*dust
        rgb = np.asarray((108,85,62))+aged[:,:,None]*np.asarray((1,.83,.65))
        relief = clods*.008-ruts*.006+straw*.0014
    # The worn material at the garden, house and laundry returns loses finish
    # along actual receiving routes, with concentrated damp in the first metre.
    if name in ('house ground','washhouse and workshop'):
        doors = [(17,10),(23,28)] if name=='house ground' else [(29,33),(34.63,33)]
        damp = np.maximum.reduce([np.exp(-((x-a)/.73)**2-((z-b)/1.1)**2) for a,b in doors])*np.clip(.45+shade,0,1)
        rgb -= damp[:,:,None]*np.asarray((31,22,12))
    return texture_pair(rgb,relief,dx,dz)


def wall_or_roof_texture(kind,base):
    (u,v),dx,dv = coords((0,0,4,3.2),(512,416))
    broad = field(u,v,.63,18)-.5
    chips = field(u,v,.075,33)-.5
    fine = field(u,v,.032,27)-.5
    rising = v/3.2
    if kind in ('plaster','wash'):
        flakes = np.maximum(0,field(u,v,.22,42)-.67)*broad*np.exp(-((v-2.85)/.46)**2)*130
        tint = 20*broad+7*chips+fine*5-16*rising**5+flakes
        rgb = np.asarray(base)+tint[:,:,None]*np.asarray((1,.85,.72))
        if kind=='wash':
            band = np.clip((v-1.91)/.045,0,1)
            rgb -= band[:,:,None]*np.asarray((28,16,7))
        height = broad*.0015+fine*.0006+flakes*.00002
    elif kind in ('board','siding'):
        across,along = (v,u) if kind=='siding' else (u,v)
        width = .205 if kind=='siding' else .255
        index = np.floor(across/width)
        lane = across/width-index
        joint = np.maximum(1-np.minimum(lane,1-lane)*width/.016,0)
        overlaps = np.maximum(0,1-lane*8)*(kind=='siding')
        flux = 16*hash_noise(index,0,5)-8+17*broad+10*chips+fine*4-43*joint-16*rising**4
        flux += 7*np.sin((across+.010*broad)*181+along*.8)+15*overlaps
        rgb = np.asarray(base)+flux[:,:,None]*np.asarray((1,.89,.77))
        height = -.0024*joint+.0021*overlaps+chips*.0012
    else:
        width,course = (.49,.23) if kind=='rubble' else (.31,.24)
        if kind=='shakes': width,course=.24,.275
        row = np.floor(v/course)
        a = (u+(row%2)*width*.5+field(u,v,.42,5)*.025)/width
        b = v/course
        edge = np.minimum(np.abs(np.round(a)-a)*width,np.abs(np.round(b)-b)*course)
        mortar = np.maximum(0,1-edge/(.023 if kind=='rubble' else .013))
        chips += np.sin(u*191)*.11 if kind=='shakes' else fine*.23
        tint = 30*(hash_noise(np.floor(a),row,3)-.5)+23*broad+13*chips-43*mortar
        if kind=='rubble': tint-=14*rising**4
        rgb = np.asarray(base)+tint[:,:,None]*np.asarray((1,.91,.86))
        height = -.003*mortar+chips*.0018
    return texture_pair(rgb,height,dx,dv)


def signed_inputs():
    signature = dict(line.split('\t') for line in (SOURCE/'source-hashes.tsv').read_text().splitlines())
    for name,digest in signature.items():
        assert sha256(((SOURCE if name.startswith(STEM) else SHARED)/name).read_bytes()).hexdigest()==digest,name
    rooms = {p[1]:tuple(map(float,p[3:8])) for line in (SHARED/'runtime-input.tsv').read_text().splitlines()
             if (p:=line.split('\t'))[0] in ('ROOM','SPACE') and p[1] not in ('stage','entry','grounds')}
    furniture = [row['bounds'] for row in json.loads((SOURCE/'placements.json').read_bytes())['placements'].values() if 'bounds' in row]
    furniture += [row['bounds'] for row in json.loads((DOMESTIC/'placements.json').read_bytes())['placements']]
    return signature,rooms,furniture


def selector(rooms):
    def floor(name):
        (x0,z0,x1,z1),_,_ = ATLASES[name]
        dx,dz = x1-x0,z1-z0
        return Projection(PREFIX+name,(1/dx,0,0),(0,0,1/dz),(-x0/dx,-z0/dz))

    def tile(name,n,roof=False,level=0):
        if roof:
            down = -1 if n[0]<-.02 else 1
            return Projection(PREFIX+name,(0,0,.25),(down/(3.2*max(abs(n[1]),.50)),0,0))
        axis = (0,0,.25) if abs(n[0])>abs(n[2]) else (.25,0,0)
        return Projection(PREFIX+name,axis,(0,-.3125,0),(0,level*.3125+1))

    def choose(name,material,p,n):
        x,y,z = p
        key = name.lower()
        if ' roof ' in key and 'roof blocking' in material:
            if n[1]>.3:
                return tile('house broken-coursed slate' if key.startswith('house ') else 'barn and washhouse split shakes',n,roof=True)
            if n[1]<-.3:
                return tile('split pine ceiling lining',n,roof=True)
        if key.startswith('ceiling cap') and n[1]<-.80:
            return tile('split pine ceiling lining',n,roof=True)
        floor_plate = key.startswith('floor ') or (key.startswith('farmhouse bay') and 'complete plate' in key)
        if floor_plate and n[1]<-.97 and 2.65<y<5.94:
            return tile('split pine ceiling lining',n,roof=True)
        if n[1]>.97 and floor_plate:
            if y<-2.92:
                return floor('root cellar')
            if 11.8<x<26.2 and 9.8<z<28.2:
                return floor('house upper' if y>2.94 else 'house ground')
            if 30.8<x<43.2 and 8.8<z<24.2:
                return floor('barn loft' if y>2.94 else 'barn ground')
            if 26.8<x<39.2 and 25.8<z<33.2:
                return floor('washhouse and workshop')
        wall = material.lower().startswith(('neutral shell','hollowmere farm exterior masonry')) or 'roof blocking' in material
        if not wall or abs(n[1])>.3:
            return None
        # The long west stair spine spans several rooms in one unsplit face.
        # Keep its ground-house side continuous across the prep room corner.
        if key.startswith("farmhouse bay wall ('x', 20, 12, 22, 0, 3)") and n[0]<-.9:
            return tile('milk paint and limewash',n)
        room = next((name for name,(x0,z0,x1,z1,floor_y) in rooms.items() if x0<x+n[0]*.23<x1
                     and z0<z+n[2]*.23<z1 and floor_y-.08<y<floor_y+3.15),None)
        if y<-.04:
            return tile('root-cellar rubble',n,level=-3)
        if x>30.70 and z<24.3 or room in ('barn-aisle','stall-a','stall-b','feed','equipment','loft-stair','hayloft','loft-landing'):
            return tile('barn sawn boards',n,level=3 if y>3 else 0)
        if room in ('kitchen','prep','pantry','wash','wc','laundry','cleaner'):
            return tile('milk paint and limewash',n,level=3 if y>3 else 0)
        if room in ('children','parents','linen','upper-hall','upper-stair'):
            return tile('faded bedroom distemper',n,level=3)
        if room in ('parlour','dining','mudroom','stairs'):
            return tile('wheat lime plaster',n)
        if x>26.4 and z>25.6:
            return tile('weathered service siding',n)
        if 11.80<x<26.20 and 9.80<z<28.20 and any(label in key for label in ('wall','facade','gable','eave','header')):
            return tile('silvered clapboards',n,level=3 if y>3 else 0)
        return None
    return choose


def mip_review(albedo,normal):
    levels = []
    value = albedo.astype(np.float32)/255
    directions = normal.astype(np.float32)/127.5-1
    while True:
        levels.append(dict(width=value.shape[1],height=value.shape[0],albedo_mean=float(value.mean()),
                           diffuse_rms=float(value.std()),minimum_normal_z=float(directions[:,:,2].min()),
                           mean_normal_length=float(np.linalg.norm(directions,axis=2).mean())))
        if value.shape[:2]==(1,1):
            return levels
        for axis in (0,1):
            if value.shape[axis]>1:
                size = value.shape[axis]//2*2
                left,right = np.arange(0,size,2),np.arange(1,size,2)
                value = (value.take(left,axis=axis)+value.take(right,axis=axis))*.5
                directions = (directions.take(left,axis=axis)+directions.take(right,axis=axis))*.5
        directions /= np.maximum(np.linalg.norm(directions,axis=2),.00001)[:,:,None]


def check_tangent_frames(document,binary):
    triangles = 0
    minimum_uv_area = 1.
    minimum_handedness = 1.
    for _,node,pose in active_nodes(document):
        if 'mesh' not in node:
            continue
        for primitive in document['meshes'][node['mesh']]['primitives']:
            if not document['materials'][primitive['material']]['name'].startswith(PREFIX):
                continue
            attributes = primitive['attributes']
            position = accessor(document,binary,attributes['POSITION']).astype(np.float64)
            world = position @ pose[:3,:3].T + pose[:3,3]
            uv = accessor(document,binary,attributes['TEXCOORD_0']).astype(np.float64)
            order = accessor(document,binary,primitive['indices']).reshape(-1,3)
            points,coords = world[order],uv[order]
            a,b = points[:,1]-points[:,0],points[:,2]-points[:,0]
            u,v = coords[:,1]-coords[:,0],coords[:,2]-coords[:,0]
            determinant = u[:,0]*v[:,1]-u[:,1]*v[:,0]
            smallest = float(np.min(np.abs(determinant)))
            assert smallest>1e-10,node.get('name')
            normal = np.cross(a,b)
            tangent = a*v[:,1,None]-b*u[:,1,None]
            bitangent = b*u[:,0,None]-a*v[:,0,None]
            for direction in (normal,tangent,bitangent):
                direction /= np.linalg.norm(direction,axis=1)[:,None]
            handedness = np.abs(np.sum(np.cross(tangent,bitangent)*normal,axis=1))
            limit = float(np.min(handedness))
            assert limit>.97,node.get('name')
            minimum_handedness = min(minimum_handedness,limit)
            minimum_uv_area = min(minimum_uv_area,smallest/2)
            triangles += len(order)
    return dict(triangles=triangles,minimum_uv_area=minimum_uv_area,minimum_absolute_handedness=minimum_handedness)


def build(output):
    output.mkdir(parents=True,exist_ok=True)
    textures = output/'textures'
    textures.mkdir(exist_ok=True)
    signed,rooms,props = signed_inputs()
    assets,proof = {},{}
    for name in (*ATLASES,*SURFACES):
        baked_floor = name in ATLASES
        if baked_floor:
            bounds,size,level = ATLASES[name]
            albedo,normal = floor_texture(name,bounds,size,level,rooms,props)
        else:
            albedo,normal = wall_or_roof_texture(*SURFACES[name])
        filename = name.replace(' ','-')
        colour,relief = png(albedo),png(normal)
        (textures/(filename+'-albedo.png')).write_bytes(colour)
        (textures/(filename+'-normal.png')).write_bytes(relief)
        assets[PREFIX+name] = colour,relief,not baked_floor
        proof[name] = dict(albedo_sha256=sha256(colour).hexdigest(),normal_sha256=sha256(relief).hexdigest(),
                           mip_reference=mip_review(albedo,normal))
    source = SOURCE/(STEM+'.glb')
    target = output/source.name
    binding = bind(source,target,assets,selector(rooms))
    assert target.stat().st_size<16_000_000, target.stat().st_size
    document,binary = read(target)
    assert len(document['images'])<=64 and len(binding['rebound_triangles_by_material'])==len(assets)
    tangent_frames = check_tangent_frames(document,binary)
    assert tangent_frames['triangles']==sum(binding['rebound_triangles_by_material'].values())
    shutil.copyfile(SOURCE/(STEM+'.hcs2'),output/(STEM+'.hcs2'))
    fitted = signed | {target.name:sha256(target.read_bytes()).hexdigest()}
    (output/'source-hashes.tsv').write_text(''.join(f'{name}\t{digest}\n' for name,digest in fitted.items()),encoding='utf-8',newline='\n')
    result = dict(source=signed,fitted=fitted,concept_sha256=sha256(CONCEPT.read_bytes()).hexdigest(),
                  fit_from_furniture_footprints=len(props),floor_bounds=ATLASES,measurements=binding,
                  glb_bytes=target.stat().st_size,embedded_images=len(document['images']),tangent_frames=tangent_frames,
                  texture_bakes=proof)
    (output/'surface-receipt.json').write_text(json.dumps(result,indent=2)+'\n',encoding='utf-8',newline='\n')
    print(f'PASS Hollowmere surface bake, {len(binding["modified_architecture_nodes"])} scoped GLB nodes, {target.stat().st_size} GLB bytes')


if __name__=='__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output',type=Path,default=OUTPUT)
    args = parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else []).output
    build(args.resolve())
