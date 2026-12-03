"""Inspect and save the actual signed Eight Pines laundry geometry."""
import argparse
from pathlib import Path
import struct
import sys

import bpy

ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/'tools'))
from build_eight_pines import collision_records
from compose_room_terrain import split_native
from verify_college_services import match_geometry

parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--packet',type=Path,default=ROOT/'development/levels/rebuild/eight-pines-laundry-pass')
parser.add_argument('--output',type=Path,default=ROOT/'build/eight-pines-laundry-review/motor-lodge-laundry-verified.blend')
args=parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
packet=args.packet
bpy.ops.import_scene.gltf(filepath=str(packet/'motor-lodge-laundry.glb'))
parts={name:(size,raw) for name,size,raw in split_native(packet/'motor-lodge-laundry.hcs2')}
changed=('Eight Pines laundry washer 01','Eight Pines linen folding table 01','Eight Pines stacked folding towels 01')
triangles=0
for name in changed:
    view=bpy.context.scene.objects[name]
    size,bytes_=parts[name]
    payload=2+len(name.encode())+5
    collision=[struct.unpack_from('>9f',bytes_,payload+37*index) for index in range(size)]
    rendered=[face for face,_ in collision_records(view)]
    assert match_geometry(collision,rendered),(name,size,len(rendered))
    triangles+=size
    print(name, size, 'HCS triangles matched against independent reimport')
assert triangles==1880
bpy.ops.file.pack_all()
args.output.parent.mkdir(parents=True,exist_ok=True)
bpy.context.preferences.filepaths.save_version=0
bpy.ops.wm.save_as_mainfile(filepath=str(args.output),compress=True)
print('PASS three changed native geometry components, 1880 reimported triangles, packed editable source saved')
