"""Compare the authored Eight Pines mesh and signed native collision in Blender."""
import argparse
import json
from pathlib import Path
import struct
import sys

import bpy

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_eight_pines import collision_records
from compose_room_terrain import split_native
from verify_college_services import match_geometry


def inspect(packet, output):
    output.mkdir(parents=True, exist_ok=True)
    bpy.ops.wm.read_factory_settings(use_empty=True)
    model = packet / 'motor-lodge-south-bank.glb'
    hierarchy = packet / 'motor-lodge-south-bank.hcs2'
    bpy.ops.import_scene.gltf(filepath=str(model.resolve()))
    terrain = bpy.context.scene.objects['Saved editor geographic earthworks WLD-16']
    name, count, raw = next(part for part in split_native(hierarchy) if part[0] == 'terrain-site:surface')
    start = 2 + len(name.encode()) + 5
    signed = [struct.unpack_from('>9f', raw, start + 37*i) for i in range(count)]
    visible = [face for face, _ in collision_records(terrain)]
    construction = json.loads((packet / 'construction.json').read_text(encoding='utf8'))
    assert len(visible) == count == construction['retained_and_clipped']['terrain_candidate_triangles']
    assert match_geometry(signed, visible)
    material = next(m for m in terrain.data.materials if m.name.startswith('Beckenburg site finish / Eight Pines /'))
    shader = material.node_tree.nodes.get('Principled BSDF')
    texture, = shader.inputs['Base Color'].links
    image = texture.from_node.image
    assert image.packed_file is not None and list(image.size) == construction['atlas_dimensions']
    bpy.ops.file.pack_all()
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str((output / 'motor-lodge-south-bank-editable.blend').resolve()), compress=True)
    details = dict(matching_visible_and_native_terrain_triangles=count,
                   texture_size_px=list(image.size), packed_material=material.name)
    (output / 'reimport.json').write_text(json.dumps(details, indent=2) + '\n', encoding='utf8')
    print('PASS reimported visible/native terrain agreement and packed site finish')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('packet', type=Path)
    parser.add_argument('output', type=Path)
    parameters = parser.parse_args(sys.argv[sys.argv.index('--') + 1:])
    inspect(parameters.packet, parameters.output)
