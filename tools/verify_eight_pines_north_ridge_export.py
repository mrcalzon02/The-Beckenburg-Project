"""Reimport the signed Eight Pines north ridge and measure terrain and plant contact."""
import argparse
from hashlib import sha256
import json
from pathlib import Path
import struct
import sys

import bpy
from mathutils import Vector

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_eight_pines import collision_records
from native_collision_packet import split_native
from verify_college_services import bvh, match_geometry


STEM = 'motor-lodge-north-ridge'
TERRAIN = 'Saved editor geographic earthworks WLD-16'
TERRAIN_COMPONENT = 'terrain-site:surface'
PLANT_PREFIX = 'Eight Pines north ridge'
MATERIAL_SUFFIX = 'north ridge turf and pale scree'


def verify_signatures(packet, construction):
    names = (f'{STEM}.glb', f'{STEM}.hcs2', 'runtime-input.tsv', 'door-schedule.tsv')
    expected = dict(line.split('\t') for line in (packet / 'source-hashes.tsv').read_text(encoding='utf-8').splitlines())
    actual = {name: sha256((packet / name).read_bytes()).hexdigest() for name in names}
    assert actual == expected == construction['signed'], 'North ridge packet signature mismatch'
    with (packet / 'runtime-input.tsv').open(encoding='utf-8') as layout:
        source = layout.readline().strip().split('\t')
    assert source == ['SOURCE', actual[names[0]], actual[names[1]]], 'Layout signed for different geometry'
    return actual


def verify_terrain(terrain, packet, construction):
    components = {label: (count, raw) for label, count, raw in split_native(packet / f'{STEM}.hcs2')}
    count, raw = components[TERRAIN_COMPONENT]
    offset = 2 + len(TERRAIN_COMPONENT.encode('utf-8')) + 5
    signed = [struct.unpack_from('>9f', raw, offset + 37 * index) for index in range(count)]
    imported = [face for face, _ in collision_records(terrain)]
    assert count == construction['triangles']['total_terrain_triangles'] == len(imported)
    assert match_geometry(signed, imported), 'Blender terrain triangles differ from signed HCS2'

    (slot, material), = [(index, item) for index, item in enumerate(terrain.data.materials)
                         if item.name.endswith(MATERIAL_SUFFIX)]
    (base_color,) = material.node_tree.nodes.get('Principled BSDF').inputs['Base Color'].links
    image = base_color.from_node.image
    assert image.packed_file is not None and list(image.size) == construction['texture_size']
    terrain.data.calc_loop_triangles()
    north_triangles = sum(terrain.data.polygons[face.polygon_index].material_index == slot
                          for face in terrain.data.loop_triangles)
    assert north_triangles > 0
    if 'north_triangles' in construction['triangles']:
        assert north_triangles == construction['triangles']['north_triangles']
    return components, count, north_triangles, material.name, list(image.size)


def verify_roots(terrain, components, placements, *, plant_prefix=PLANT_PREFIX, excluded_nodes=()):
    scene = bpy.context.scene
    expected_names = {seat['node'] for seat in placements}
    visible = {obj.name for obj in scene.objects
               if obj.type == 'MESH' and obj.name.startswith(plant_prefix) and obj.name not in excluded_nodes}
    assert expected_names and len(expected_names) == len(placements) and expected_names == visible
    assert expected_names.isdisjoint(components), 'Visual plants must not add native obstructions'

    soil = bvh([terrain])

    def ground_at(x, z):
        anchor = Vector((x, -z, 100.0))
        point, _, _, _ = soil.ray_cast(anchor, Vector((0.0, 0.0, -1.0)))
        return point.z if point is not None else None

    roots = []
    for seat in placements:
        name = seat['node']
        plant = scene.objects[name]
        x, _, z = seat['center']
        surface = ground_at(x, z)
        assert surface is not None and abs(surface - seat['sampled_ground_y']) < .001, (name, surface, seat)

        points = [plant.matrix_world @ vertex.co for vertex in plant.data.vertices]
        bottom = min(point.z for point in points)
        top = max(point.z for point in points)
        assert abs(bottom - seat['buried_vertex_y']) < .001, (name, bottom, seat)
        assert bottom <= surface + .005 and top > surface + .1, (name, bottom, top, surface)

        # Use imported coordinates for actual low mesh vertices as well as the declared root pivot.
        # A sloped bank can pass the pivot sample while the visible stem or plant crown floats.
        contacts = 0
        for point in points:
            if point.z <= bottom + .08:
                bearing = ground_at(point.x, -point.y)
                if bearing is not None and point.z <= bearing + .005:
                    contacts += 1
        assert contacts, f'{name} has no low mesh vertex touching imported terrain'
        roots.append(dict(node=name, asset=seat['asset'], ground_y=round(surface, 6),
                          bottom_y=round(bottom, 6), low_contact_vertices=contacts))
    return roots


def inspect(packet, output):
    construction = json.loads((packet / 'construction.json').read_text(encoding='utf-8'))
    signed = verify_signatures(packet, construction)
    output.mkdir(parents=True, exist_ok=True)
    bpy.ops.wm.read_factory_settings(use_empty=True)
    model = packet / f'{STEM}.glb'
    bpy.ops.import_scene.gltf(filepath=str(model.resolve()))
    terrain = bpy.context.scene.objects[TERRAIN]

    components, count, north_count, material, texture_size = verify_terrain(terrain, packet, construction)
    roots = verify_roots(terrain, components, construction['crest_placements'])
    bpy.ops.file.pack_all()
    bpy.context.preferences.filepaths.save_version = 0
    bpy.ops.wm.save_as_mainfile(filepath=str((output / f'{STEM}-editable.blend').resolve()), compress=True)

    results = dict(native_terrain_triangle_agreement=count, north_ridge_textured_triangles=north_count,
                   terrain_material=material, north_ridge_albedo_dimensions=texture_size,
                   rooted_plant_count=len(roots), plant_contacts=roots, signed=signed)
    (output / 'reimport.json').write_text(json.dumps(results, indent=2) + '\n', encoding='utf-8', newline='\n')
    print(f'PASS {count} matching signed terrain triangles, {north_count} north ridge faces, '
          f'{len(roots)} measured plant contacts and packed editable scene')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('packet', type=Path)
    parser.add_argument('output', type=Path)
    args = parser.parse_args(sys.argv[sys.argv.index('--') + 1:])
    inspect(args.packet, args.output)
