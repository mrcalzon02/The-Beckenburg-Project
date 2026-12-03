"""Fit measured replacements for Blackwater's valve manifold, rack and chest."""

import argparse
import json
from math import cos, pi, sin
from pathlib import Path
import sys

import bpy
from mathutils import Vector
import numpy as np

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
from append_static_glb import append, read
from bake_farmhouse_surfaces import coords, field, png, texture_pair
from build_circulation_construction import native_write
from build_college_electrical import bounds, point, world
from build_parish_vestry_fit import collision_records
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from review_roster_macroterrain import sha


OUTPUT = ROOT / 'build/blackwater-prop-polish/packet'
STAGE = ROOT / 'development/levels/rebuild/blackwater-site-finish-pass'
STEM = 'blackwater-site-finishes'
POLISH = 'blackwater-prop-polish'
SHARED = ROOT / 'development/levels/rebuild/dam-ventilation-pass/wld-09'
FURNISHINGS = ROOT / 'development/levels/rebuild/blackwater-functional-furnishing-pass/construction.json'
LIBRARY = ROOT / 'development/assets/asset-library-index.json'
ROUGH_NAMES = ('level_blockout_dam_valve_manifold','level_blockout_storage_shelf','level_blockout_rail_trackside_toolbox')
TARGETS = {
    'level_blockout_dam_valve_manifold.001': ((38.392, -10.0, 32.079), (40.912, -8.11, 32.86)),
    'Blackwater workshop spare shelving 01': ((36.625, -6.0, 56.775), (37.375, -4.2, 58.425)),
    'Blackwater workshop repair toolbox 01': ((36.825, -6.0, 58.835), (37.510, -5.1575, 60.165)),
}
WALL_TAPS = ((38.66,-9.39,32.08),(40.67,-9.39,32.08))
SWATCHES = (
    ('chipped petrol enamel', (37, 73, 70), (87, 82, 70)),
    ('oiled cast ferrous body', (49, 55, 54), (84, 67, 56)),
    ('worn bronze hardware', (113, 86, 54), (66, 84, 72)),
    ('glazed instrument ivory', (174, 161, 124), (109, 98, 79)),
    ('oiled ash decking', (123, 98, 67), (72, 60, 46)),
    ('dark repaired chest oak', (93, 67, 48), (116, 86, 62)),
    ('filed steel and zinc', (98, 109, 109), (60, 70, 69)),
    ('maroon chipped wheel', (111, 51, 41), (71, 57, 48)),
)
PARTS = []


def texture_material(output):
    size = 192
    atlas = np.zeros((2 * size, 4 * size, 3), dtype=np.uint8)
    relief = atlas.copy()
    for index, (name, base, exposed) in enumerate(SWATCHES):
        (u, v), du, dv = coords((0, 0, 1, 1), (size, size))
        patch = field(u, v, .09, 21 + index) - .5
        grain = field(u * (10 if 'ash' in name or 'oak' in name else 1), v, .09, index + 77) - .5
        grit = field(u, v, .016, 65 + index) - .5
        chip = np.clip((patch + grain*.31 + grit*.45 - .37) * 2.2, 0, .65)
        wear = 19*patch + 10*grit + (40 if 'ash' in name or 'oak' in name else 9)*grain
        rgb = np.asarray(base) + wear[:, :, None] + chip[:, :, None] * (np.asarray(exposed) - np.asarray(base))
        height = .0008*grit + .0012*grain + .0009*patch - .0023*chip
        if 'ivory' in name:
            dx, dy = u-.5, v-.5
            angle, radius = np.arctan2(dy, dx), np.hypot(dx, dy)
            ticks = (np.abs(angle) < 2.5) & (np.cos(angle*8)>.93) & (radius>.28) & (radius<.37)
            rgb[ticks] = (43, 45, 38)
        colour, normal = texture_pair(rgb, height, du, dv)
        col, row = index % 4, index // 4
        atlas[row*size:(row+1)*size, col*size:(col+1)*size] = colour
        relief[row*size:(row+1)*size, col*size:(col+1)*size] = normal
    material = bpy.data.materials.new('Beckenburg site finish / Blackwater / industrial fittings')
    material.use_nodes = True
    nodes, links = material.node_tree.nodes, material.node_tree.links
    shader = nodes.get('Principled BSDF')
    shader.inputs['Roughness'].default_value = .79
    for data, name in ((atlas, 'tinted alloy and wood albedo'), (relief, 'cast metal and wood tangent normal')):
        filename = output / (name + '.png')
        filename.write_bytes(png(data))
        node = nodes.new('ShaderNodeTexImage')
        node.image = bpy.data.images.load(str(filename))
        node.extension = 'EXTEND'
        if 'normal' in name:
            node.image.colorspace_settings.name = 'Non-Color'
            normal = nodes.new('ShaderNodeNormalMap')
            links.new(node.outputs['Color'], normal.inputs['Color'])
            links.new(normal.outputs['Normal'], shader.inputs['Normal'])
        else:
            links.new(node.outputs['Color'], shader.inputs['Base Color'])
    return material


def texture_uv(obj, swatch):
    mesh = obj.data
    for existing in list(mesh.uv_layers):
        mesh.uv_layers.remove(existing)
    uv = mesh.uv_layers.new(name='Fitting atlas')
    lo, hi = [Vector(p) for p in bounds([obj])]
    for polygon in mesh.polygons:
        normal = obj.matrix_world.to_3x3() @ polygon.normal
        normal = (normal.x, normal.z, -normal.y)
        vertical = max(range(3), key=lambda axis: abs(normal[axis]))
        axes = {0: (2, 1), 1: (0, 2), 2: (0, 1)}[vertical]
        if swatch in (4, 5) and vertical == 1:
            axes = (0, 2)
        for loop in polygon.loop_indices:
            p = world(obj.matrix_world @ mesh.vertices[mesh.loops[loop].vertex_index].co)
            u, v = (min(1, max(0, (p[a] - lo[a]) / max(1e-6, hi[a] - lo[a]))) for a in axes)
            col, row = swatch % 4, swatch // 4
            uv.data[loop].uv = ((col+.055+.89*u) / 4, 1-(row+.055+.89*(1-v)) / 2)


def finish(obj, name, material, swatch):
    obj.name = name
    obj.data.materials.append(material)
    texture_uv(obj, swatch)
    PARTS.append(obj)
    return obj


def box(material, name, centre, dims, swatch, bevel=.011):
    bpy.ops.mesh.primitive_cube_add(size=1, location=point(*centre))
    obj = bpy.context.object
    obj.dimensions = (dims[0], dims[2], dims[1])
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    mod = obj.modifiers.new('Machined arris', 'BEVEL')
    mod.width, mod.segments = bevel, 1
    bpy.ops.object.modifier_apply(modifier=mod.name)
    return finish(obj, name, material, swatch)


def tube(material, name, start, end, radius, swatch, sides=12):
    a, b = point(*start), point(*end)
    bpy.ops.mesh.primitive_cylinder_add(vertices=sides, radius=radius, depth=(b-a).length, location=(a+b)/2)
    obj = bpy.context.object
    obj.rotation_euler = (b-a).to_track_quat('Z', 'Y').to_euler()
    bpy.context.view_layer.update()
    return finish(obj, name, material, swatch)


def pipe_socket(material, name, centre, length, outer, inner, swatch, sides=16):
    x, y, z = centre
    vertices = [point(x+sign*length/2,y+radius*cos(2*pi*i/sides),z+radius*sin(2*pi*i/sides))
                for sign,radius in ((-1,outer),(1,outer),(-1,inner),(1,inner)) for i in range(sides)]
    faces = []
    for a in range(sides):
        b = (a+1)%sides
        faces.extend(((a,b,sides+b,sides+a),(2*sides+b,2*sides+a,3*sides+a,3*sides+b),
                      (a,2*sides+a,2*sides+b,b),(sides+b,3*sides+b,3*sides+a,sides+a)))
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata(vertices,[],faces)
    mesh.update()
    obj = bpy.data.objects.new(name,mesh)
    bpy.context.collection.objects.link(obj)
    bpy.context.view_layer.update()
    return finish(obj,name,material,swatch)


def join(name):
    bpy.ops.object.select_all(action='DESELECT')
    for part in PARTS:
        part.select_set(True)
    bpy.context.view_layer.objects.active = PARTS[0]
    bpy.ops.object.join()
    group = bpy.context.object
    group.name = name
    PARTS.clear()
    return group


def valve(m):
    for x in (38.62, 40.68):
        box(m, 'Floor anchor shoe', (x, -9.956, 32.48), (.34, .088, .55), 1)
        box(m, 'Riveted floor riser', (x, -9.50, 32.43), (.20, .89, .24), 0)
        for z in (32.27, 32.69):
            tube(m, 'Saddle anchor hex', (x,-9.912,z), (x,-9.861,z), .038, 6, 6)
    tube(m, 'Horizontal distribution header', (38.51,-9.16,32.44), (40.80,-9.16,32.44), .185, 0, 24)
    for x,y,z in WALL_TAPS:
        tube(m, 'Seated concrete wall flange',(x,y,z-.001),(x,y,z+.064),.151,1,24)
        through = (x,y+.008,z+.047)
        union = (x,-9.225,32.4)
        tube(m, 'Wall-feed swivel neck',through,union,.091,0,18)
        band = [tuple(a+(b-a)*t for a,b in zip(through,union)) for t in (.48,.71)]
        tube(m, 'Forged wall-feed union',*band,.122,1,14)
        for a in range(4):
            a = pi/4 + a*pi/2
            bx,by=x+.118*cos(a),y+.118*sin(a)
            tube(m, 'Wall flange anchor stud',(bx,by,z+.058),(bx,by,z+.082),.019,6,6)
    for x in (38.50,40.79):
        tube(m, 'Blind end flange', (x-.041,-9.16,32.44), (x+.041,-9.16,32.44), .244, 1, 20)
    for i,x in enumerate((38.93,39.65,40.37)):
        tube(m, 'Isolation branch', (x,-9.13,32.44), (x,-8.52,32.44), .104, 1, 16)
        tube(m, 'Bolted service bonnet', (x,-8.87,32.44), (x,-8.77,32.44), .181, 0, 18)
        for a in range(6):
            a = a*pi/3
            bx, bz = x+.143*cos(a), 32.44+.143*sin(a)
            tube(m, 'Bonnet bolt', (bx,-8.78,bz), (bx,-8.747,bz), .024, 6, 6)
        y,z = -8.505,32.792
        tube(m, 'Handwheel spindle', (x,y,32.41), (x,y,z+.030), .048, 2, 12)
        bpy.ops.mesh.primitive_torus_add(major_segments=20, minor_segments=6, location=point(x,y,z),
                                         rotation=(pi/2,0,0), major_radius=.248, minor_radius=.029)
        finish(bpy.context.object, 'Forged handwheel rim', m, 7 if i!=1 else 0)
        for a in (pi/6,5*pi/6,3*pi/2):
            tube(m, 'Handwheel spoke', (x,y,z), (x+.238*cos(a),y+.238*sin(a),z), .026, 7 if i!=1 else 0, 8)
        tube(m, 'Pin-retained centre nut', (x,y,z), (x,y,z+.048), .053, 2, 6)
    tube(m, 'Pressure gauge standpipe', (39.28,-9.10,32.43), (39.28,-8.30,32.43), .036, 2)
    for r, a, b, swatch in ((.129,32.43,32.558,1),(.124,32.55,32.579,2),(.103,32.579,32.582,3)):
        tube(m, 'Mounted pressure gauge', (39.28,-8.275,a), (39.28,-8.275,b), r, swatch, 24)
    tube(m, 'Gauge needle', (39.28,-8.275,32.585), (39.31,-8.209,32.585), .0065, 7, 8)
    return join('Blackwater formed three-branch isolation manifold')


def rack(m):
    heights = (-5.848, -5.235, -4.622)
    for x in (36.686,37.314):
        for z in (56.823,58.377):
            box(m, 'Rolled rack upright', (x,-5.105,z), (.086,1.790,.080), 0)
            box(m, 'Rack footing', (x,-5.97,z), (.12,.06,.096), 1)
    for y in heights:
        for x in (36.74,37.00,37.26):
            box(m,'Replaceable ash shelf board',(x,y,57.60),(.228,.053,1.542),4,.005)
        for x in (36.703,37.297):
            box(m,'Angle support rail',(x,y-.044,57.60),(.072,.064,1.552),0,.006)
            for z in (56.823,58.377):
                tube(m,'Support carriage bolt',(x+.033,y-.044,z),(x+.041,y-.044,z),.016,6,6)
    for a,b in ((56.85,58.35),(58.35,56.85)):
        tube(m,'Set-back rack cross brace',(36.679,-5.824,a),(36.679,-4.624,b),.018,1,8)
    for z in (57.96,58.06,58.16):
        pipe_socket(m,'Bored spare pipe coupling',(37.171,-5.165,z),.14,.043,.028,6)
    box(m,'Bolted spares sorting tray',(37.01,-4.568,57.10),(.41,.055,.38),1)
    for z in (56.94,57.26):
        box(m,'Tray rolled lip',(37.01,-4.531,z),(.41,.045,.037),0,.005)
    for x in (36.825,37.195):
        box(m,'Tray return lip',(x,-4.531,57.10),(.038,.045,.294),0,.005)
    box(m,'Fitter hand file',(37.121,-4.533,57.10),(.046,.015,.234),6,.003)
    box(m,'Fitter file ash grip',(37.121,-4.521,57.196),(.049,.040,.084),4,.008)
    box(m,'Feeler gauge leather case',(36.94,-4.524,57.09),(.087,.031,.166),5,.006)
    tube(m,'Gasket tin',(37.02,-5.2085,57.42),(37.02,-5.1435,57.42),.088,1,20)
    tube(m,'Gasket tin removable lid',(37.02,-5.1495,57.42),(37.02,-5.1385,57.42),.095,0,20)
    return join('Blackwater open steel and ash service rack')


def chest(m):
    for x in (36.916,37.394):
        box(m,'Plinth skid',(x,-5.959,59.50),(.12,.082,1.235),1)
    box(m,'Oil-dark chest carcase',(37.126,-5.593,59.50),(.558,.655,1.285),5)
    box(m,'Perimeter-reinforced lid',(37.127,-5.231,59.50),(.588,.111,1.318),5)
    for z in (59.006,59.994):
        box(m,'Chest lid steel strap',(37.13,-5.166, z),(.59,.015,.068),6,.004)
        box(m,'Chest front corner angle',(37.419,-5.578,z),(.047,.620,.053),1,.006)
    for z in (59.13,59.87):
        box(m,'Chest hasp mount',(37.427,-5.393,z),(.040,.15,.102),2,.005)
        tube(m,'Chest catch pin',(37.45,-5.34,z-.039),(37.45,-5.34,z+.039),.012,6,10)
    for z in (59.38,59.62):
        tube(m,'Aisle pull terminals',(37.416,-5.53,z),(37.493,-5.53,z),.019,2,12)
    tube(m,'Aisle grip',(37.490,-5.53,59.38),(37.490,-5.53,59.62),.020,2,14)
    return join('Blackwater oak and strapped field chest')


def main(output):
    output.mkdir(parents=True,exist_ok=True)
    signed=dict(row.split('\t') for row in (STAGE/'source-hashes.tsv').read_text(encoding='utf-8').splitlines())
    assert all(sha((STAGE if n.startswith(STEM) else SHARED)/n)==digest for n,digest in signed.items())
    source_index=json.loads(LIBRARY.read_bytes())
    indexed={r['id']:r for records in source_index.values() if isinstance(records,list)
             for r in records if isinstance(r,dict) and r.get('path','').startswith('development/levels/primitive-props-v1/models/')}
    roughs={name:indexed[name] for name in ROUGH_NAMES}
    assert all(sha(ROOT/r['path'])==r['sha256'] for r in roughs.values())
    m = texture_material(output)
    assemblies = [valve(m),rack(m),chest(m)]
    for before, obj in zip(TARGETS.values(),assemblies,strict=True):
        after = bounds([obj])
        assert all(a>=b-.001 and c<=d+.001 for a,b,c,d in zip(after[0],before[0],after[1],before[1])), (obj.name,before,after)
        assert abs(after[0][1]-before[0][1])<.001,(obj.name,after)
    fragment, candidate = output/'authored-industrial-models.glb', output/(POLISH+'.glb')
    export(fragment, assemblies)
    exported,_ = read(fragment)
    assert all(set(p['attributes'])=={'POSITION','NORMAL','TEXCOORD_0'}
               for mesh in exported['meshes'] for p in mesh['primitives'])
    source, collision = STAGE/(STEM+'.hcs2'), candidate.with_suffix('.hcs2')
    result = append(STAGE/(STEM+'.glb'),fragment,candidate,remove_mesh_names=tuple(TARGETS),reuse_embedded_images=True)
    old = [p for p in split_native(source) if p[0].split(':',1)[-1] not in TARGETS]
    added = native_write(source,collision,set(TARGETS),assemblies,open_components={part.name for part in assemblies},mesh_records=collision_records)
    assert split_native(collision)[:len(old)]==old
    d,_ = read(candidate)
    assert len(d['images']) <= 64 and candidate.stat().st_size < 16_000_000
    bpy.ops.file.pack_all()
    bpy.context.preferences.filepaths.save_version=0
    editable=output/'industrial-fittings-editable.blend'
    bpy.ops.wm.save_as_mainfile(filepath=str(editable),compress=True)
    fitted={candidate.name:sha(candidate),collision.name:sha(collision),
            **{n:sha for n,sha in signed.items() if not n.startswith(STEM)}}
    (output/'source-hashes.tsv').write_text(''.join(f'{name}\t{digest}\n' for name,digest in fitted.items()),encoding='utf-8',newline='\n')
    record = dict(source=signed,fitted=fitted,source_furnishing_receipt_sha256=sha(FURNISHINGS),
                  initial_asset_library_roughs={name:{k:r[k] for k in ('path','sha256')} for name,r in roughs.items()},
                  visible_ops_wall_interface_metres=WALL_TAPS,preserved_collision_records=len(old),scene_construction=result,
                  glb_bytes=candidate.stat().st_size,embedded_images=len(d['images']),
                  geometry=[dict(name=obj.name,bounds=bounds([obj]),collision_triangles=len(faces))
                            for obj,(_,faces) in zip(assemblies,added,strict=True)])
    (output/'construction.json').write_text(json.dumps(record,indent=2)+'\n',encoding='utf-8',newline='\n')
    print('PASS',len(assemblies),'native replacement objects',len(old),'identical retained collision records',candidate.stat().st_size,'GLB bytes')


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output',type=Path,default=OUTPUT)
    args=parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
    bpy.ops.wm.read_factory_settings(use_empty=True)
    main(args.output.resolve())
