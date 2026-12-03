from pathlib import Path
import json
import bpy
import numpy as np

root=Path(__file__).resolve().parents[1]
model=root/'development/levels/rebuild/gallows-site-finish-pass/railway-site-finishes.glb'
bpy.ops.import_scene.gltf(filepath=str(model))
prefix='Beckenburg site finish / Gallows / '
materials={}
for material in bpy.data.materials:
    if not material.name.startswith(prefix) or material.name==prefix+'railway stores fittings':
        continue
    shader,=[n for n in material.node_tree.nodes if n.type=='BSDF_PRINCIPLED']
    color,=shader.inputs['Base Color'].links
    normal,=shader.inputs['Normal'].links
    normal_image,=normal.from_node.inputs['Color'].links
    albedo=color.from_node.image
    normals=normal_image.from_node.image
    assert normal.from_node.type=='NORMAL_MAP'
    assert albedo.colorspace_settings.name=='sRGB'
    assert normals.colorspace_settings.name=='Non-Color'
    assert albedo.packed_file is not None and normals.packed_file is not None
    assert tuple(albedo.size)==tuple(normals.size)
    buf=np.fromiter(normals.pixels,dtype=np.float32).reshape((-1,4))
    assert len(buf)==normals.size[0]*normals.size[1]
    assert np.all(buf[:,2]>.8) and np.std(buf[:,0])>.005 and np.std(buf[:,1])>.005
    materials[material.name.removeprefix(prefix)]={'texture_size':list(albedo.size),
        'albedo_color_space':albedo.colorspace_settings.name,'normal_color_space':normals.colorspace_settings.name,
        'normal_x_sd':float(np.std(buf[:,0])),'normal_y_sd':float(np.std(buf[:,1]))}
assert len(materials)==4,materials
output=root/'build/gallows-site-finish-review'
output.mkdir(parents=True,exist_ok=True)
(output/'reimported-surface-materials.json').write_text(json.dumps(materials,indent=2)+'\n',encoding='utf8')
print('PASS four packed diffuse and non-flat tangent normal pairs on actual reimported hut materials')
