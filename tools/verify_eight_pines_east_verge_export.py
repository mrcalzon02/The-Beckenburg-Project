"""Reimport the signed terrain and fitted rock payload without using generator geometry."""
import json
from pathlib import Path
import struct
import sys
import bpy

repo=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(repo/'tools'))
from build_eight_pines import collision_records
from compose_room_terrain import split_native
from verify_college_services import match_geometry

packet,out=map(Path,sys.argv[sys.argv.index('--')+1:])
out.mkdir(parents=True,exist_ok=True)
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.import_scene.gltf(filepath=str((packet/'motor-lodge-east-verge.glb').resolve()))
receipt=json.loads((packet/'construction.json').read_text(encoding='utf8'))
components={name:(count,raw) for name,count,raw in split_native(packet/'motor-lodge-east-verge.hcs2')}

def validate(entity,record):
    count,raw=components[record]
    first=2+len(record.encode())+5
    signed=[struct.unpack_from('>9f',raw,first+37*i) for i in range(count)]
    triangles=[face for face,_ in collision_records(bpy.context.scene.objects[entity])]
    assert len(triangles)==count and match_geometry(signed,triangles),(entity,count,len(triangles))
    return count

bank='Saved editor geographic earthworks WLD-16'
terrain=validate(bank,'terrain-site:surface')
rocks,ferns=0,0
for item in receipt.get('crest_placements',[]):
    assert bpy.context.scene.objects.get(item['node']) is not None,item
    if item['asset']=='level_woodland_boulder':rocks+=validate(item['node'],item['node'])
    else:ferns+=1
material=next(mat for mat in bpy.context.scene.objects[bank].data.materials if mat.name.endswith('service-cut red shale and gravel'))
texture,=material.node_tree.nodes.get('Principled BSDF').inputs['Base Color'].links
image=texture.from_node.image
assert image.packed_file is not None and list(image.size)==receipt['texture_size']
bpy.ops.file.pack_all()
bpy.context.preferences.filepaths.save_version=0
bpy.ops.wm.save_as_mainfile(filepath=str((out/'motor-lodge-east-verge-editable.blend').resolve()),compress=True)
results=dict(native_terrain_triangle_agreement=terrain,native_grounded_rock_triangle_agreement=rocks,
             rooted_fern_count=ferns,scarp_albedo_dimensions=list(image.size),terrain_material=material.name)
(out/'reimport.json').write_text(json.dumps(results,indent=2)+'\n',encoding='utf8')
print(results)
