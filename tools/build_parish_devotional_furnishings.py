"""Fit Parish devotional contents to the signed native site finish source."""

import argparse
import json
import math
from pathlib import Path
import sys
from tempfile import TemporaryDirectory

import bpy
from mathutils import Vector

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
from append_static_glb import append, read
from build_circulation_construction import native_write
from build_college_electrical import bounds, point, world
from build_college_grounds import import_scene
from build_parish_candles import flame_mesh
from build_parish_chancel_arch import mesh, swatch, table
from build_parish_vestry_fit import collision_records, digest
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from trim_parish_shared_wall_faces import trim
from verify_college_services import bvh

REBUILD = ROOT / 'development/levels/rebuild'
STEM = 'parish-devotional-furnishings'
PARENT = 'parish-site-finishes'
OLD_BOOTH = 'level_blockout_confessional_screen.001'
ASSET = 'level_blockout_confessional_screen'
PLACEMENT = 'CHURCH:confessional:3:0'
COVER = ('COVER', 'parish-confessional-booth', 3, 11.65, 0, 19.04, 0, 'confessional')
MOUNTS = (
    ('nave-west', 0, 18.08, 1, 2.38, (14.42, 19.02, 23.48)),
    ('nave-east', 0, 25.92, -1, 2.38, (14.42, 19.02, 23.48)),
    ('chapel-west', 5, 26.08, 1, 2.25, (15.70, 23.70)),
)


def textured_finish(name, rgb, roughness, metallic, kind, scratch):
    mat = swatch('Beckenburg site finish / Parish / ' + name, (*rgb, 1))
    shader = mat.node_tree.nodes.get('Principled BSDF')
    shader.inputs['Roughness'].default_value = roughness
    shader.inputs['Metallic'].default_value = metallic
    size = 192
    pixels = []
    for y in range(size):
        v = y / size
        for x in range(size):
            u = x / size
            if kind == 'oak':
                flow = .018 * math.sin(math.tau * v) + .006 * math.sin(3*math.tau*v)
                grain = .11 * math.sin(13*math.tau*(u+flow)) + .06*math.sin(33*math.tau*(u-flow))
                detail = grain + .035*math.cos(math.tau*(2*u+v)) + .052*math.cos(7*math.tau*u)
            elif kind == 'cloth':
                detail = .11*math.cos(math.tau*48*u) * math.cos(math.tau*64*v)
                detail += .045*math.cos(math.tau*(3*u-v))
            else:
                detail = .045*math.cos(math.tau*(71*u+53*v))+.066*math.sin(math.tau*(19*v-13*u))
            pixels.extend(max(0.0, min(1.0, channel*(1.0+detail))) for channel in rgb)
            pixels.append(1)
    image = bpy.data.images.new(name, width=size, height=size, alpha=False)
    image.pixels.foreach_set(pixels)
    image.filepath_raw = str(scratch / (kind + '.png'))
    image.file_format = 'PNG'
    image.save()
    image.pack()
    texture = mat.node_tree.nodes.new('ShaderNodeTexImage')
    texture.image = image
    mat.node_tree.links.new(texture.outputs['Color'], shader.inputs['Base Color'])
    return mat


def apply_uv(obj):
    uv = obj.data.uv_layers.new(name='Measured surface UV')
    obj.data.update()
    for face in obj.data.polygons:
        n = face.normal
        for index in face.loop_indices:
            p = obj.data.vertices[obj.data.loops[index].vertex_index].co
            if abs(n.z) > .65:
                u, v = -p.y, p.x
            elif abs(n.x) >= abs(n.y):
                u, v = -p.y, p.z
            else:
                u, v = p.x, p.z
            uv.data[index].uv = (u*1.45, v*.81)


def box(x0, y0, z0, x1, y1, z1):
    return ([(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0)], (0, 0, z1-z0))


def pointed_trim(cx, spring, half_width, rise, width, z, depth):
    points = [(cx+half_width*math.sin(t), spring+rise*(.56*math.cos(t)+.44*(1-abs(math.sin(t)))))
              for t in (i*math.pi/20 for i in range(-10, 11))]
    result = []
    for (x0, y0), (x1, y1) in zip(points, points[1:]):
        length = math.hypot(x1-x0, y1-y0)
        dx, dy = (y1-y0)*width/length, (x0-x1)*width/length
        result.append(([(x0, y0, z), (x1, y1, z), (x1+dx, y1+dy, z), (x0+dx, y0+dy, z)],
                       (0, 0, depth)))
    return result


def cylinder(start, stop, radius, sides=10):
    p, q = Vector(start), Vector(stop)
    axis = (q-p).normalized()
    guide = Vector((0, 1, 0)) if abs(axis.y) < .92 else Vector((1, 0, 0))
    a = axis.cross(guide).normalized()*radius
    b = axis.cross(a)
    polygon = [tuple(p+a*math.cos(t)+b*math.sin(t)) for t in (math.tau*i/sides for i in range(sides))]
    return polygon, tuple(q-p)


def make(name, volumes, mat, zone, role, transform=None):
    if transform:
        volumes = [(list(map(transform, poly)), tuple(Vector(transform(extrusion))-Vector(transform((0, 0, 0)))))
                   for poly, extrusion in volumes]
    obj = mesh('Parish '+name, volumes, mat, role)
    obj['zone'] = zone
    if any(node.type == 'TEX_IMAGE' for node in mat.node_tree.nodes):
        apply_uv(obj)
    return obj


def fit_indexed_screen(library, oak, objects):
    prior = set(bpy.context.scene.objects)
    bpy.ops.import_scene.gltf(filepath=str(library))
    added = set(bpy.context.scene.objects)-prior
    template, = [obj for obj in added if obj.type == 'MESH']
    faces, vertices, indices = [], [], {}
    for face in template.data.polygons:
        material = template.data.materials[face.material_index].name
        if not material.startswith('blockout_dark'):
            continue
        row = []
        for i in face.vertices:
            x, y, z = world(template.matrix_world @ template.data.vertices[i].co)
            location = (11.18+(x+.405)*1.065/.81, .055+(y-.39)*2.020/1.90, 19.587+(z+.695)*.04/.11)
            key = tuple(round(value, 5) for value in location)
            if key not in indices:
                indices[key] = len(vertices)
                vertices.append(point(*location))
            row.append(indices[key])
        faces.append(row)
    assert len(faces) == 12 and len(vertices) == 8, (len(faces), len(vertices))
    for obj in added:
        bpy.data.objects.remove(obj, do_unlink=True)
    data = bpy.data.meshes.new('Refitted indexed screen leaf')
    data.from_pydata(vertices, [], faces)
    data.update()
    screen = bpy.data.objects.new('Parish confessional original screen leaf refitted', data)
    bpy.context.scene.collection.objects.link(screen)
    data.materials.append(oak)
    screen['zone'], screen['role'] = 'confessional', 'privacy screen retaining indexed geometry'
    screen['asset'], screen['placement_id'] = ASSET, PLACEMENT
    apply_uv(screen)
    assert objects[OLD_BOOTH].get('placement_id') == PLACEMENT
    return screen


def booth(mats, library, originals):
    oak, trim, cloth, iron, brass, wax = mats
    zone = 'confessional'
    shell = [box(10.28, .0, 18.13, 13.72, 2.15, 18.28),
             box(10.28, .0, 18.28, 10.38, 2.15, 19.57),
             box(13.62, .0, 18.28, 13.72, 2.15, 19.57),
             box(10.30, 2.11, 18.18, 13.70, 2.22, 19.60),
             box(10.36, 2.22, 18.23, 13.64, 2.28, 19.55),
             box(10.31, 2.28, 18.20, 13.69, 2.36, 19.63),
             box(10.39, 2.36, 18.28, 13.61, 2.41, 19.56)]
    dressed = [box(x-.048, .02, 19.51, x+.048, 2.26, 19.64) for x in (10.35, 11.14, 12.94, 13.65)]
    for x in (10.73, 12.02, 13.29):
        dressed.extend(pointed_trim(x, 1.81 if x != 12.02 else 1.98, .32 if x != 12.02 else .76,
                                    .28 if x != 12.02 else .14, .039, 19.60, .038))
    for x in (10.35, 11.14, 12.94, 13.65):
        dressed.extend((box(x-.073, .015, 19.51, x+.073, .19, 19.64),
                        box(x-.063, 1.79, 19.51, x+.063, 1.866, 19.642)))
    planks, upholstery, fasteners = [], [], []
    for left, right in ((11.00,11.12),(12.88,13.00)):
        # Framed speaking grille between each kneeler and the central seat.
        shell.extend((box(left,.0,18.28,right,1.09,19.60),
                      box(left,1.58,18.28,right,2.15,19.60),
                      box(left,1.09,18.28,right,1.58,18.52),
                      box(left,1.09,18.84,right,1.58,19.60)))
        for level in (1.14,1.23,1.32,1.41,1.50):
            fasteners.append(cylinder(((left+right)/2,level-.036,18.504),
                                      ((left+right)/2,level+.036,18.856),.012))
    for left, right in ((10.40, 11.03), (13.01, 13.60)):
        planks.extend((box(left+.02, .07, 19.15, right-.02, .16, 19.54),
                       box(left+.07, .0, 19.20, left+.13, .08, 19.50),
                       box(right-.13, .0, 19.20, right-.07, .08, 19.50),
                       box(left, .77, 18.54, right, .85, 18.88),
                       box(left+.044, .09, 18.69, left+.098, .77, 18.77),
                       box(right-.098, .09, 18.69, right-.044, .77, 18.77)))
        upholstery.append(box(left+.046, .16, 19.20, right-.046, .229, 19.52))
    # Rear bench gives the central occupant a seat against the wall. The front
    # edge stops behind the crouched entry turn and the measured cover stance.
    planks.extend((box(11.26, .43, 18.29, 12.78, .515, 18.47),
                   box(11.33, .00, 18.33, 11.39, .43, 18.41),
                   box(12.65, .00, 18.33, 12.71, .43, 18.41)))
    # This folded wool reaches the wood leaf edges and stops before the clear
    # offset entrance. Its folds can be seen from the room without a fake door.
    for i in range(28):
        x0, x1 = 11.20+.036*i, 11.20+.036*(i+1)
        z0, z1 = (19.628 + .010 * (1+math.cos(j*math.pi/2)) for j in (i, i+1))
        lower = .17+.013*math.sin(i*.67)
        upholstery.append(([(x0, lower, z0), (x1, lower, z1), (x1, 1.98, z1), (x0, 1.98, z0)],
                           (0, 0, .003)))
    fasteners.extend((cylinder((11.17, 2.008, 19.63), (12.26, 2.008, 19.63), .014),
                      cylinder((12.195, 1.17, 19.627), (12.195, 1.17, 19.666), .024)))
    for i in range(5):
        y = 1.12+.105*i
        for x in (10.74, 13.29):
            fasteners.extend((cylinder((x-.21, y-.09, 18.60), (x+.21, y+.09, 18.60), .012),
                              cylinder((x-.21, y+.09, 18.62), (x+.21, y-.09, 18.62), .011)))
    for x in (10.74,13.29):
        for side in (-1,1):
            planks.append(box(x+side*.21-.025,1.009,18.275,x+side*.21+.025,1.639,18.638))
    structural = [make('confessional three bay carcase and canopy', shell, oak, zone, 'confessional shell'),
                  fit_indexed_screen(library, oak, originals),
                  make('confessional kneelers and rear bench', planks, oak, zone, 'working furniture'),
                  make('confessional moulded pilasters and pointed heads', dressed, trim, zone, 'physical trim')]
    decorative = [make('confessional folded wool and kneeler pads', upholstery, cloth, zone, 'wool panel and pads'),
                  make('confessional forged lattice and curtain hardware', fasteners, iron, zone, 'visible fitting')]
    return structural, decorative


def prayer_station(z, mats, label):
    oak, trim, cloth, iron, brass, wax = mats
    # Work in a small frontage facing +Z, then turn it toward the chapel aisle.
    def to_room(p):
        u, y, v = p
        return (26.10+v, y, z-u)

    name = 'chapel '+label+' prayer alcove '
    shell = [box(-.51, .91, .003, .51, 1.935, .075),
             box(-.54, 1.83, .045, -.465, 2.04, .15), box(.465, 1.83, .045, .54, 2.04, .15),
             box(-.52, .84, .045, .52, .925, .35),
             box(-.46, .02, .54, .46, .121, .89),
             box(-.43, .0, .55, -.34, .031, .85), box(.34, .0, .55, .43, .031, .85),
             box(-.40, .0, .37, -.335, .74, .45), box(.335, .0, .37, .40, .74, .45),
             box(-.42, .0, .37, -.32, .085, .72), box(.32, .0, .37, .42, .085, .72),
             ([(-.48, .73, .28), (-.48, .88, .28), (-.48, .785, .56), (-.48, .719, .56)], (.96, 0, 0))]
    trim_parts = pointed_trim(0, 1.80, .48, .37, .055, .076, .093)
    trim_parts.extend(box(x-.026, .93, .084, x+.026, 1.84, .157) for x in (-.485, .485))
    pad = [box(-.418, .121, .56, .418, .186, .86), box(-.205, 1.07, .079, .205, 1.727, .085)]
    emblem = [box(-.033, 1.277, .089, .033, 1.783, .133), box(-.145, 1.565, .089, .145, 1.623, .133)]
    arguments = ('chapel',)
    physical = [make(name+'kneeler and shrine', shell, oak, *arguments, 'working prayer furniture', to_room),
                make(name+'pointed surround', trim_parts, trim, *arguments, 'physical surround', to_room),
                make(name+'wool kneeler and backing', pad, cloth, *arguments, 'wool prayer fittings', to_room)]
    return physical, make(name+'cast brass cross', emblem, brass, *arguments, 'devotional fitting', to_room)


def sconces(shape, mats, source_materials):
    oak, trim, cloth, iron, brass, wax = mats
    physical, visual, lights, centres, mounts = [], [], [], [], []
    for name, owner, wall, inward, y, stations in MOUNTS:
        zone = 'nave' if owner == 0 else 'chapel'
        for index, z in enumerate(stations, 1):
            prefix = f'{name.replace("-", " ")} wall candle {index}'

            def position(p):
                offset, height, run = p
                return (wall+inward*offset, y+height, z+run)

            contact, normal, _, _ = shape.ray_cast(point(*position((.21, 0, 0))), point(-inward, 0, 0), .26)
            assert contact is not None and abs(world(contact)[0]-wall)<.002 and normal.x*inward > .96, prefix
            iron_parts = [box(.001, -.215, -.097, .039, .182, .097),
                          cylinder((.036, -.132, 0), (.128, -.145, 0), .022),
                          cylinder((.112, -.145, 0), (.216, -.104, 0), .022),
                          cylinder((.209, -.110, 0), (.302, -.010, 0), .022),
                          cylinder((.031, .050, 0), (.155, -.095, 0), .014)]
            fittings = [cylinder((.302, -.022, 0), (.302, .024, 0), .062),
                        cylinder((.302, .024, 0), (.302, .038, 0), .076),
                        cylinder((.037, -.15, 0), (.052, -.15, 0), .023),
                        cylinder((.037, .128, 0), (.052, .128, 0), .023)]
            wax_rise = .187 + (index % 3) * .015
            candle = [cylinder((.302, .038, 0), (.302, wax_rise, 0), .042, 13),
                      cylinder((.327, .056, .018), (.329, .130, .02), .012, 7)]
            hardware = make(prefix+' forged wall bracket', iron_parts, iron, zone, 'wall candle mount', position)
            saucer = make(prefix+' brass drip cup', fittings, brass, zone, 'supported candle cup', position)
            stick = make(prefix+' wax body', candle, wax, zone, 'wall candle wax', position)
            physical.extend((hardware, saucer, stick))
            center = position((.302, wax_rise, 0))
            hit, normal, _, _ = bvh([stick]).ray_cast(point(center[0], center[1]+.09, z), point(0,-1,0), .12)
            assert hit is not None and abs(world(hit)[1]-center[1])<.002 and normal.z > .96, prefix
            centres.append(center)
            lights.append(('CANDLE', 'parish-'+name+'-wall-'+str(index), owner,
                           round(center[0], 4), round(center[1]+.059, 4), round(z, 4)))
            mounts.append(dict(group=lights[-1][1], measured_wall=world(contact), actual_wax_top=center,
                               minimum_fixture_height=bounds([hardware, saucer, stick])[0][1]))
    for kind, rings, colour in (
        ('core', ((.007,.006), (.023,.014), (.047,.012), (.085,.001)), (1,.79,.38,1)),
        ('outer', ((.012,.007), (.032,.022), (.069,.018), (.128,.001)), (1,.42,.08,.62)),
    ):
        name = 'Parish wall candle flame '+kind
        flame = flame_mesh(name, centres, rings, colour, translucent=kind == 'outer')
        flame.data.materials[0] = source_materials[kind]
        flame['zone'], flame['role'] = 'nave and chapel', 'wall candle flame'
        visual.append(flame)
    return physical, visual, lights, mounts


def build(base, output):
    assert base != output, 'Choose a separate output directory'
    inputs = dict(row.split('\t') for row in (base/'source-hashes.tsv').read_text(encoding='utf-8').splitlines())
    source = base/(PARENT+'.glb')
    physics = source.with_suffix('.hcs2')
    layout = base/'runtime-input.tsv'
    for path in (source, physics, layout):
        assert digest(path) == inputs[path.name], path
    library = ROOT/'development/levels/primitive-props-v1/models'/(ASSET+'.glb')
    originals = import_scene(source)
    retained = [obj for name, obj in originals.items() if name != OLD_BOOTH]
    source_materials = {kind: bpy.data.materials['Parish candle flame '+kind] for kind in ('core','outer')}
    output.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(dir=ROOT/'build', prefix='parish-devotional-') as scratch_name:
        scratch = Path(scratch_name)
        mats = (textured_finish('confessional dark oak', (.137,.069,.036), .65, .05, 'oak', scratch),
                swatch('Parish burnished oak profile', (.192,.092,.035,1)),
                textured_finish('Oxblood devotional wool', (.164,.023,.029), .85, .0, 'cloth', scratch),
                textured_finish('Forged wall iron', (.067,.055,.045), .51, .58, 'iron', scratch),
                swatch('Parish aged brass candlework', (.33,.173,.044,1)),
                swatch('Parish beeswax body', (.71,.52,.276,1)))
        physical, visible = booth(mats, library, originals)
        for name, z in (('north',15.70),('south',23.70)):
            shrine, cross = prayer_station(z, mats, name)
            physical.extend(shrine)
            visible.append(cross)
        mounts, flames, lights, contacts = sconces(bvh(retained), mats, source_materials)
        physical.extend(mounts)
        visible.extend(flames)
        before = split_native(physics)
        original_part, = [part for part in before if part[0].split(':',1)[-1] == OLD_BOOTH]
        assert original_part[1] == 96
        model, collision = [output/(STEM+ext) for ext in ('.glb','.hcs2')]
        bpy.data.objects.remove(originals[OLD_BOOTH], do_unlink=True)
        fragment = scratch/'fitted.glb'
        export(fragment, physical+visible)
        doc, _ = read(fragment)
        embedded = [mat['name'] for mat in doc['materials'] if 'baseColorTexture' in mat.get('pbrMetallicRoughness',{})]
        assert len(embedded) == 3, embedded
        untrimmed = scratch/'untrimmed.glb'
        visual = append(source, fragment, untrimmed, (OLD_BOOTH,), reuse_embedded_images=True)
        wall_repairs = trim(untrimmed, model)
        # The joined carcase has overlapping wall and cabinet parts. Its
        # surfaces stop bodies, sight and equipment without global shell parity.
        added = native_write(physics, collision, (OLD_BOOTH,), physical, open_components=(physical[0].name,),
                             mesh_records=lambda obj: [(tri,6) for tri,_ in collision_records(obj)])
        after = split_native(collision)
        assert [raw for name,_,raw in before if name != original_part[0]] == [raw for _,_,raw in after[:len(before)-1]]
        runtime = output/'runtime-input.tsv'
        old_layout = layout.read_bytes()
        assert old_layout.endswith(b'\n') and b'\r' not in old_layout
        assert len([line for line in old_layout.splitlines() if line.startswith(b'CANDLE\t')]) == 2
        new_rows = (COVER, *lights)
        runtime.write_bytes(old_layout + ''.join('\t'.join(map(str,row))+'\n' for row in new_rows).encode())
        results = {path.name:digest(path) for path in (model, collision, runtime)} | {
            name:inputs[name] for name in ('door-schedule.tsv','electrical-schedule.tsv')}
        table(output/'source-hashes.tsv', results.items())
        source_file = output/(STEM+'.blend')
        import_scene(model)
        bpy.ops.file.pack_all()
        bpy.ops.wm.save_as_mainfile(filepath=str(source_file), compress=True)
    proof = dict(source=inputs, fitted=results, editable_sha256=digest(source_file), original_glb=visual,
                 refinement=dict(asset=ASSET, placement=PLACEMENT, indexed_sha256=digest(library),
                     removed_native_part=original_part[0], retained_screen_triangles=12,
                     opening_x=[12.245,12.88], cover_stance=[11.65,0,19.04], cover_forward='+Z'),
                 retained_native_parts=len(before)-1, fitted_native_parts={name:len(rows) for name,rows in added},
                 added_room_functions=['confession and aisle-shielded privacy pocket',
                                       'north and south chapel prayer stations'],
                 new_runtime_rows=new_rows, measured_sconce_contacts=contacts, embedded_finishes=embedded,
                 duplicate_render_wall_faces=wall_repairs)
    (output/'construction.json').write_text(json.dumps(proof, indent=2)+'\n', encoding='utf-8', newline='\n')
    print(f'PASS {len(before)-1} retained physical parts, {len(added)} fitted parts, {len(lights)} measured wall candles')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base', type=Path, default=REBUILD/'parish-site-finish-pass')
    parser.add_argument('--output', type=Path, default=ROOT/'build/parish-devotional-audit/fitted')
    args = parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
    build(args.base.resolve(), args.output.resolve())
