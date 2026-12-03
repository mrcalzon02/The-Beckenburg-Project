"""Add the measured chancel north arch and founded buttresses to a signed Parish packet."""

import argparse
import json
import math
from pathlib import Path
import sys
from tempfile import TemporaryDirectory

import bpy
from mathutils.geometry import tessellate_polygon

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'tools'))
from append_static_glb import append, read
from build_circulation_construction import native_write
from build_college_electrical import point
from build_college_grounds import import_scene
from build_deliberate_entrances import solid
from build_parish_vestry_fit import collision_records, digest
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from verify_college_services import match_geometry


COMMON = ROOT / 'development/levels/rebuild/parish-runtime-review'
STEM = 'parish-architecture'
OLD_WALL = 'Wall chancel N'
CENTRE, HALF_WIDTH = 22.0, 1.60
SILL, SPRING, APEX = 1.95, 2.64, 4.58
GLASS = 'sealed transparent glass'
COLOURS = (
    ('blue', (.08, .22, .48, .76)), ('teal', (.08, .39, .33, .73)),
    ('amber', (.62, .31, .07, .79)), ('ruby', (.35, .065, .11, .77)),
    ('cream', (.67, .54, .35, .72)),
)


def table(path, rows):
    path.write_text(''.join('\t'.join(map(str, row))+'\n' for row in rows), encoding='utf-8', newline='\n')


def verified_base(base):
    identity = dict(line.split('\t') for line in (base/'source-hashes.tsv').read_text().splitlines())
    model, = [name for name in identity if name.endswith('.glb')]
    stem = Path(model).stem
    files = set(identity)
    assert files == {model, stem+'.hcs2', 'runtime-input.tsv', 'door-schedule.tsv', 'electrical-schedule.tsv'}
    for name, expected in identity.items():
        folder = COMMON if name in ('door-schedule.tsv', 'electrical-schedule.tsv') else base
        assert digest(folder/name) == expected, name
    blend = base/(stem+'.blend')
    contract = json.loads((base/'construction.json').read_bytes())
    assert digest(blend) == contract['editable_sha256'], 'Base editable source differs from its measured packet'
    return stem, blend, identity


def swatch(name, colour, glass=False):
    material = bpy.data.materials.new(name)
    material.diffuse_color = colour
    material.use_nodes = True
    inputs = material.node_tree.nodes.get('Principled BSDF').inputs
    inputs['Base Color'].default_value = colour
    inputs['Roughness'].default_value = .38 if glass else .79
    inputs['Metallic'].default_value = .05 if glass else .2
    inputs['Alpha'].default_value = colour[-1]
    if glass:
        material.surface_render_method = 'BLENDED'
        inputs['Emission Color'].default_value = (*colour[:3], 1)
        inputs['Emission Strength'].default_value = .10
    return material


def pairs(points):
    return zip(points, points[1:]+points[:1])


def area(points):
    return sum(a[0]*b[1]-b[0]*a[1] for a,b in pairs(points))/2


def clip(subject, outline):
    def cross(a, b, c):
        return (b[0]-a[0])*(c[1]-a[1])-(b[1]-a[1])*(c[0]-a[0])

    for a, b in pairs(outline):
        if not subject:
            return []
        cut = []
        for start, end in pairs(subject):
            first, last = cross(a,b,start), cross(a,b,end)
            if (first >= -1e-8) != (last >= -1e-8):
                t = first/(first-last)
                cut.append(tuple(u+(v-u)*t for u,v in zip(start,end)))
            if last >= -1e-8:
                cut.append(end)
        subject = []
        for p in cut:
            if not subject or math.dist(subject[-1],p)>1e-7:
                subject.append(p)
        if len(subject)>1 and math.dist(subject[0],subject[-1])<=1e-7:
            subject.pop()
    return subject if len(subject)>=3 and abs(area(subject))>1e-7 else []


def pointed_arch():
    rise = APEX-SPRING
    origin = (HALF_WIDTH**2-rise**2)/(2*HALF_WIDTH)
    radius = HALF_WIDTH-origin
    arc = []
    for i in range(25):
        x = HALF_WIDTH*i/24
        arc.append((x,SPRING+math.sqrt(max(0,radius**2-(x-origin)**2))))
    return [(CENTRE-x,y) for x,y in reversed(arc[1:])] + [(CENTRE+x,y) for x,y in arc]


def prism(polygon, offset, vertices, faces):
    lower = [point(*p) for p in polygon]
    direction = point(*offset)
    if (lower[1]-lower[0]).cross(lower[2]-lower[0]).dot(direction)<0:
        lower.reverse()
    start, count = len(vertices), len(lower)
    vectors = {tuple(v):i for i,v in enumerate(lower)}
    vertices.extend([tuple(v) for v in lower] + [tuple(v+direction) for v in lower])
    for triangle in tessellate_polygon([lower]):
        ids = tuple(v if isinstance(v,int) else vectors[tuple(v)] for v in triangle)
        a,b,c = [lower[i] for i in ids]
        if (b-a).cross(c-a).dot(direction)<0:
            ids = tuple(reversed(ids))
        faces.append(tuple(start+i for i in reversed(ids)))
        faces.append(tuple(start+count+i for i in ids))
    for i in range(count):
        j = (i+1)%count
        faces.extend(((start+i,start+j,start+count+j),(start+i,start+count+j,start+count+i)))


def mesh(name, volumes, material, role):
    vertices, faces = [], []
    for polygon, extrusion in volumes:
        prism(polygon, extrusion, vertices, faces)
    data = bpy.data.meshes.new(name)
    data.from_pydata(vertices, [], faces)
    data.update()
    obj = bpy.data.objects.new(name, data)
    bpy.context.scene.collection.objects.link(obj)
    obj.data.materials.append(material)
    obj['role'], obj['zone'] = role, 'chancel'
    return obj


def through_wall(name, polygons, z0, z1, material, role):
    volumes = [([(x,y,z0) for x,y in polygon], (0,0,z1-z0)) for polygon in polygons]
    return mesh(name, volumes, material, role)


def structure(stone, arch):
    role = 'continuous chancel north masonry'
    parts = [solid(name,bounds,low,top,stone,role,'chancel') for name,bounds,low,top in (
        ('North chancel extended sill wall',(18,5.92,26,6.08),0,SILL),
        ('North chancel west jamb',(18,5.92,CENTRE-HALF_WIDTH,6.08),SILL,5),
        ('North chancel east jamb',(CENTRE+HALF_WIDTH,5.92,26,6.08),SILL,5),
    )]
    head = [((x,y),(a,b),(a,5),(x,5)) for (x,y),(a,b) in zip(arch,arch[1:])]
    parts.append(through_wall('North chancel pointed head masonry', head, 5.92, 6.08, stone, role))
    profile = [(-.16,5.98),(-.16,5.09),(.18,5.09),(.31,5.18),(1.69,5.18),(1.87,5.30),
        (3.00,5.30),(3.18,5.43),(4.34,5.43),(4.34,5.98)]
    for side, x in [('west',18.00),('east',25.24)]:
        parts.append(mesh('North chancel '+side+' founded buttress', [([(x,y,z) for y,z in profile],(.76,0,0))],
            stone, 'grounded chancel buttress'))
    return parts


def glazing(outline, stone):
    centre_y = (APEX+SILL)/2
    inner = [(CENTRE+(x-CENTRE)*.918,centre_y+(y-centre_y)*.913) for x,y in outline]
    reveal = [(a,outline[(i+1)%len(outline)],inner[(i+1)%len(inner)],inner[i]) for i,a in enumerate(outline)]
    parts = [through_wall('North chancel stone aperture reveal', reveal, 5.89, 6.11, stone, 'chancel window surround')]
    panes = {name: [] for name,_ in COLOURS}
    edges, samples = {}, []
    for row in range(6):
        y = 2.05 + row*.405
        for col in range(6):
            x = 20.48 + col*.505
            a,b,c,d = (x,y),(x+.505,y),(x+.505,y+.405),(x,y+.405)
            tiles = ((a,b,c),(a,c,d)) if (row+col)%2==0 else ((a,b,d),(b,c,d))
            for direction, tile in enumerate(tiles):
                window = clip(list(tile),inner)
                if not window:
                    continue
                colour = COLOURS[(row*3+col*2+direction)%len(COLOURS)][0]
                if 2<=col<=3 and 1<=row<=3 and (row+col+direction)%3==0:
                    colour = 'amber'
                panes[colour].append(window)
                for p,q in pairs(window):
                    if math.dist(p,q)>=.005:
                        key = tuple(sorted(tuple(round(v,6) for v in vertex) for vertex in (p,q)))
                        edges[key] = (p,q)
                if abs(area(window))>.05:
                    samples.append((colour,*(sum(p[k] for p in window)/len(window) for k in range(2))))

    bars = []
    for p,q in edges.values():
        dx,dy = q[0]-p[0],q[1]-p[1]
        span = math.hypot(dx,dy)
        ux,uy = -dy*.012/span,dx*.012/span
        bar = clip([(p[0]+ux,p[1]+uy),(q[0]+ux,q[1]+uy),(q[0]-ux,q[1]-uy),(p[0]-ux,p[1]-uy)],inner)
        if bar:
            bars.append(bar)
    lead = swatch('Chancel lead came', (.085,.075,.056,1))
    parts.append(through_wall('North chancel raised lead lattice', bars,5.963,6.037,lead,'metal glazing lattice'))
    for name,colour in COLOURS:
        material = swatch('Chancel translucent '+name,colour,glass=True)
        parts.append(through_wall('North chancel stained '+name+' panes', panes[name],5.985,6.015,material,GLASS))
    return parts, samples, sum(map(len,panes.values())), len(bars)


def physical_faces(obj):
    faces = collision_records(obj)
    return [(vertices,4) for vertices,_ in faces] if obj.get('role') == GLASS else faces


def build(base, output):
    preceding, editable, identities = verified_base(base)
    assert base.resolve() != output.resolve(), 'Choose a separate architecture output directory'
    output.mkdir(parents=True, exist_ok=True)
    bpy.ops.wm.open_mainfile(filepath=str(editable))
    bpy.context.preferences.filepaths.save_version = 0
    old = bpy.data.objects[OLD_WALL]
    stone = old.data.materials[0]
    bpy.data.objects.remove(old, do_unlink=True)
    head = pointed_arch()
    wall = structure(stone,head)
    outline = [(CENTRE-HALF_WIDTH,SILL),(CENTRE+HALF_WIDTH,SILL),*reversed(head)]
    assert area(outline)>0
    window, samples, panes, bars = glazing(outline,stone)
    parts = wall+window
    blend, model, physics = [output/(STEM+ext) for ext in ('.blend','.glb','.hcs2')]

    with TemporaryDirectory(dir=ROOT/'build',prefix='parish-chancel-') as directory:
        fragment = Path(directory)/'window-and-piers.glb'
        export(fragment,parts)
        gltf,_ = read(fragment)
        glass = [m for m in gltf['materials'] if m.get('name','').startswith('Chancel translucent')]
        assert len(glass)==len(COLOURS) and all(m.get('alphaMode')=='BLEND' for m in glass)
        preserved = append(base/(preceding+'.glb'),fragment,model,remove_mesh_names=(OLD_WALL,))
    before = split_native(base/(preceding+'.hcs2'))
    retained = [part for part in before if part[0]!='82:'+OLD_WALL]
    assert len(before)-len(retained)==1
    added = native_write(base/(preceding+'.hcs2'),physics,{OLD_WALL},parts,
        open_components={obj.name for obj in window},mesh_records=physical_faces)
    after = split_native(physics)
    assert after[:len(retained)]==retained and len(after)==len(retained)+len(added)
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(blend),compress=True)
    reopened = import_scene(model)
    for name,faces in added:
        assert match_geometry([tri for tri,_ in faces],[tri for tri,_ in collision_records(reopened[name])]),name

    runtime = output/'runtime-input.tsv'
    runtime.write_bytes((base/runtime.name).read_bytes())
    assert digest(runtime)==identities[runtime.name]
    fitted = {part.name:digest(part) for part in (model,physics,runtime)} | {
        name:identities[name] for name in ('door-schedule.tsv','electrical-schedule.tsv')}
    table(output/'source-hashes.tsv',fitted.items())
    table(output/'pane-probes.tsv',samples)
    reference = ROOT/'development/levels/primitive-props-v1/models/level_blockout_monastery_stained_window.glb'
    proof = dict(source=identities,fitted=fitted,editable_sha256=digest(blend),
        arch=[20.40,23.60,SILL,SPRING,APEX,5.92,6.08],removed_wall=OLD_WALL,
        support_boxes=[[18,18.76,5.09,5.98],[25.24,26,5.09,5.98]],foundation_y=[-.16,0],
        retained_physics=len(retained),new_parts=[name for name,_ in added],original_glb=preserved,
        pane_cells=panes,leading_bars=bars,pane_probe_count=len(samples),
        pane_probes_sha256=digest(output/'pane-probes.tsv'),archival_reference_sha256=digest(reference))
    (output/'construction.json').write_text(json.dumps(proof,indent=2)+'\n',encoding='utf-8',newline='\n')
    print(f'PASS {panes} colored cells and {bars} lead spans, retaining {len(retained)} signed native records')


if __name__=='__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base',type=Path,required=True)
    parser.add_argument('--output',type=Path,required=True)
    args = parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
    build(args.base.resolve(),args.output.resolve())
