"""Measured world-space finishing atlas for four occupied Blackpine buildings."""

import argparse
import json
from hashlib import sha256
from pathlib import Path
import struct
import sys

import numpy as np

ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'build/blackpine-palette-review'
sys.path.insert(0,str(ROOT/'tools'))
from bake_farmhouse_surfaces import coords,distance,field,hash_noise,mip_review,png,texture_pair
from bake_blackwater_surfaces import save


PREFIX='Beckenburg site finish / Blackpine / '
ROOMS={
    2: ('mess hall',(14,36,22,46),'scrubbed fir mess planks','smoke-marked ochre lining',(111,89,69),(142,119,85),
        ((.72,((18,36),(18,39.6),(18,46))),(.87,((14,40),(17.8,40.6),(18,41))),
         (.45,((18,39.1),(19.05,38.9),(19.4,38.65))),(.54,((18,43.8),(19.07,44),(19.43,44.6)))),
        ((19.7,36.74,.88,.34),(19.7,37.7,.85,.55),(19.7,38.65,.88,.34),(20.42,43.06,.88,.34),
         (20.42,44.22,.85,.55),(20.42,45.38,.88,.34)),((15.72,44.10,.81,.54),)),
    3: ('mess kitchen',(14,30,22,36),'red kiln tiles','scoured sage washboards',(112,77,59),(106,120,99),
        ((.65,((18,30),(18,33),(18,36))),(.53,((18,33),(17.3,32.25),(16.25,32.28))),
         (.58,((18,32.0),(20.30,31.44),(21.0,31.35))),(.46,((18,33.8),(20.65,34.14),(21.01,34.15)))),
        ((15.7,31.7,.85,.55),(15.7,32.9,.32,.34),(20.5,30.5,1.2,.35),(21.05,34.8,.48,.52)),
        ((20.00,30.91,.74,.62),(20.94,34.65,.65,.57))),
    6: ('foreman cabin',(24,8,30,16),'waxed cabin boards','aged limewashed cabin lining',(126,99,70),(165,150,115),
        ((.48,((27,16),(27.05,14.75),(27.05,12.5),(30,12))),(.42,((27.1,12.1),(27.55,10.4),(28.3,9.8))),
         (.48,((26.9,12.2),(26.11,11.27),(25.81,9.62))),(.42,((27,14.7),(26.1,14.7)))),
        ((24.95,9.5,.72,.98),(28.95,9.6,.47,1.025),(26.1,13.5,.85,.55),(26.1,14.7,.32,.34)),
        ((25.53,9.50,.66,.56),)),
    7: ('logging cabin',(34,4,40,12),'grey saw-cut service boards','resin-dark log cabin lining',(94,87,72),(103,87,67),
        ((.54,((37,12),(37.27,10.21),(37.05,8.05),(40,8))),(.37,((37.0,8.06),(36.07,7.18),(35.7,6.9))),
         (.43,((37.4,8),(38.12,6.65),(38.35,5.95))),(.49,((36.87,9.5),(35.57,9.85),(35.45,10.56)))),
        ((35.7,5.7,.85,.55),(35.7,6.9,.32,.34),(38.9,5.8,.47,1.025),(38.65,10.2,.37,.95),(34.9,10.75,.48,.52)),
        ((35.02,10.6,.76,.63),(34.24,8.0,.40,.63))),
}


def hall_floor(room):
    label,bounds,name,_wall,base,_wall_base,paths,fixtures,local=ROOMS[room]
    x0,z0,x1,z1=bounds
    (x,z),dx,dz=coords(bounds,(int(96*(x1-x0)),int(96*(z1-z0))))
    traffic=np.maximum.reduce([np.exp(-(distance(x,z,points)/width)**2) for width,points in paths])
    fixture=np.zeros_like(x)
    for px,pz,hx,hz in fixtures:
        bx=np.maximum(0,np.abs(x-px)-hx); bz=np.maximum(0,np.abs(z-pz)-hz)
        fixture=np.maximum(fixture,np.exp(-np.hypot(bx,bz)*11)*(1-.55*traffic))
    dirt=np.maximum.reduce([np.exp(-((x-px)/hx)**2-((z-pz)/hz)**2) for px,pz,hx,hz in local])
    edge=np.exp(-np.minimum.reduce([x-x0,x1-x,z-z0,z1-z])*4.8)
    broad=field(x,z,.461,3+room)-.5
    pores=field(x,z,.023,27)-.5
    if room==3:
        cellx=(x-x0)/.28; cellz=(z-z0)/.245
        gap=np.minimum(np.abs(cellx-np.round(cellx))*.28,np.abs(cellz-np.round(cellz))*.245)
        grout=np.clip(1-gap/.022,0,1)
        headers=hash_noise(np.floor(cellx),np.floor(cellz),43)-.5
        under_sink=np.exp(-((x-20.05)/1.08)**2-((z-31.06)/.78)**2)
        char=np.exp(-((x-21.07)/.62)**2-((z-34.86)/.67)**2)
        puddle_dirt=np.clip(field(x,z,.12,71)*1.4-.37,0,1)*under_sink
        value=26*broad+11*pores+28*headers+20*traffic-18*fixture-18*edge-34*char-22*under_sink-13*puddle_dirt
        rgb=np.asarray(base)+value[:,:,None]*np.array((1,.85,.65))
        rgb=(1-grout[:,:,None])*rgb+grout[:,:,None]*np.array((66,62,54))
        relief=.0016*pores-.0031*grout+.0009*headers
    else:
        board_width={2:.21,6:.165,7:.245}[room]
        across,along=(x,z) if room!=6 else (z,x)
        board=np.floor(across/board_width)
        seam=np.abs(across/board_width-np.round(across/board_width))*board_width
        joint=np.abs((along+hash_noise(board,board,8)*2.24)/2.24-np.round((along+hash_noise(board,board,8)*2.24)/2.24))*2.24
        kerf=np.clip(1-np.minimum(seam,joint)/.023,0,1)
        grain=field(across*7+.058*field(x,z,.25,8),along*.30,.084,15)-.5
        boards=hash_noise(board,np.floor((along+hash_noise(board,board,8)*2.24)/2.24),58)-.5
        dragged=np.maximum(0,field(across*13,along*.29,.12,41)-.62)*traffic
        flecks=field(across*2.1,along*.8,.08,63)-.5
        value=24*broad+24*grain+27*boards+13*traffic+8*dragged+13*flecks-22*kerf-18*fixture-18*edge-29*dirt
        if room==7:
            dust=np.clip(field(x,z,.12,51)+pores*.45-.73,0,.52)*(1-traffic)
            value+=35*dust
        rgb=np.asarray(base)+value[:,:,None]*np.array((1,.93,.83))
        relief=.0013*grain-.0031*kerf+.0012*pores
    return texture_pair(rgb,relief,dx,dz)


def room_wall(room):
    label,bounds,_floor,name,_base,base,_traffic,_props,_local=ROOMS[room]
    x0,z0,x1,z1=bounds
    width,depth=x1-x0,z1-z0
    end=2*(width+depth)
    (u,v),dx,dy=coords((0,0,end,3),(1280,256))
    y=3-v
    broad=field(u,y,.38,11+room)-.5
    fine=field(u*2.7,y*3.6,.068,36)-.5
    grain=field(u*.32,y*6.4,.087,80+room)-.5
    lower=np.clip((.75-y)/.75,0,1)
    damp=lower*np.clip(field(u,y,.22,91)*1.35-.37,0,1)
    sink=np.exp(-((u-6.1)/1.35)**2)*np.exp(-((y-.78)/.61)**2) if room==3 else 0
    hearth=(2*width+depth+(z1-(44.1 if room==2 else 9.50 if room==6 else 10.75)))
    smoke=np.exp(-((u-hearth)/.84)**2)*np.clip((y-.92)/2,0,1) if room!=3 else np.exp(-((u-(width+4.8))/.71)**2)*np.clip((y-1.04)/1.4,0,1)
    board_height={2:.235,3:.185,6:.202,7:.265}[room]
    courses=np.abs(y/board_height-np.round(y/board_height))*board_height
    seam=np.clip(1-courses/.014,0,1)
    run=np.floor(y/board_height)
    year=hash_noise(run,np.floor((u+hash_noise(run,run,81)*2.31)/2.31),89)-.5
    wood=grain*(11 if room==6 else 24)
    value=18*broad+10*fine+wood+16*year-27*seam-21*damp-49*smoke-23*sink
    rgb=np.asarray(base)+value[:,:,None]*np.array((1,.92,.81))
    if room==3:
        upper=np.clip((y-1.15)*15,0,1)
        rgb=rgb+upper[:,:,None]*np.array((25,23,17))
    if room==6:
        pale=np.clip((y-.78)*3,0,1)
        rgb=rgb+pale[:,:,None]*np.array((13,13,14))
    relief=.0017*grain+.0006*fine-.0026*seam
    return texture_pair(rgb,relief,dx,dy)


def carrier(maps,target):
    doc={'asset':{'version':'2.0','generator':'Blackpine room finishes'},'scene':0,'scenes':[{'nodes':[0]}],
         'nodes':[{'name':'Blackpine room finish material library','mesh':0}],'meshes':[{'primitives':[]}],
         'buffers':[{}],'bufferViews':[],'accessors':[],'materials':[],'images':[],'textures':[],
         'samplers':[{'wrapS':33071,'wrapT':33071,'minFilter':9987,'magFilter':9729}]}
    binary=bytearray()

    def view(raw):
        binary.extend(b'\0'*(-len(binary)%4))
        doc['bufferViews'].append({'buffer':0,'byteOffset':len(binary),'byteLength':len(raw)})
        binary.extend(raw)
        return len(doc['bufferViews'])-1

    def lookup(raw,kind,wire):
        blob=view(struct.pack('<'+wire*len(raw),*raw))
        doc['accessors'].append(dict(bufferView=blob,componentType=5126 if wire=='f' else 5123,count=3,type=kind))
        return len(doc['accessors'])-1

    attrs={'POSITION':lookup((0,0,0,0,0,1,1,0,0),'VEC3','f'),
           'NORMAL':lookup((0,1,0,0,1,0,0,1,0),'VEC3','f'),
           'TEXCOORD_0':lookup((0,0,0,1,1,0),'VEC2','f')}
    doc['accessors'][attrs['POSITION']].update(min=[0,0,0],max=[1,0,1])
    indices=lookup((0,1,2),'SCALAR','H')
    receipt={}
    for name,diffuse,normal in maps:
        images=[]
        checks={'offline_mips':mip_review(diffuse,normal)}
        for channel,pixels in (('albedo',diffuse),('normal',normal)):
            output=png(pixels)
            doc['images'].append({'name':name+' '+channel,'mimeType':'image/png','bufferView':view(output)})
            doc['textures'].append({'source':len(doc['images'])-1,'sampler':0})
            images.append(len(doc['textures'])-1)
            checks[channel+'_sha256']=sha256(output).hexdigest()
            (OUT/(name.replace(' ','-')+'-'+channel+'.png')).write_bytes(output)
        mat=dict(name=PREFIX+name,pbrMetallicRoughness={'baseColorTexture':{'index':images[0]},'metallicFactor':0,'roughnessFactor':.86},
                 normalTexture={'index':images[1]},extras={'beckenburgUvOrigin':'TOP_LEFT'})
        doc['materials'].append(mat)
        doc['meshes'][0]['primitives'].append({'attributes':attrs,'indices':indices,'material':len(doc['materials'])-1})
        receipt[name]=checks
    binary.extend(b'\0'*(-len(binary)%4))
    doc['buffers'][0]['byteLength']=len(binary)
    save(doc,binary,target)
    return receipt


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output',type=Path,default=OUT)
    OUT=parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else []).output.resolve()
    OUT.mkdir(parents=True,exist_ok=True)
    packet=[(entry[2],*hall_floor(room)) for room,entry in ROOMS.items()]
    packet+=[(entry[3],*room_wall(room)) for room,entry in ROOMS.items()]
    target=OUT/'blackpine-room-finishes.glb'
    surfaces=carrier(packet,target)
    sources={name:sha256((ROOT/name).read_bytes()).hexdigest() for name in (
      'assets/runtime/mission-board/wld-01.png','development/levels/model-requirements/wld-01.md',
      'development/levels/rebuild/blackpine-functional-furnishing-pass/placements.tsv')}
    data=dict(source_archive_sha256='3da15f36590ae26aba6f2849871e20e5f211d54ab1ff70c8895ed2b2a0551e69',
      source_revision='blackpine-camp-furnishings-v1-305b1ad2437e78f0',references=sources,rooms=ROOMS,
      output_sha256=sha256(target.read_bytes()).hexdigest(),material_carrier_bytes=target.stat().st_size,surfaces=surfaces)
    (OUT/'surface-receipt.json').write_text(json.dumps(data,indent=2)+'\n',encoding='utf-8')
    print('PASS',len(surfaces),'room material atlases',target.stat().st_size,'bytes',data['output_sha256'])
