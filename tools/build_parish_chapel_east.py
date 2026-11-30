"""Fit the two east chapel window bays while preserving the garden doorway."""

import argparse
import json
from pathlib import Path
import sys
from tempfile import TemporaryDirectory

import bpy

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT/'tools'))
import build_parish_chancel_arch as arch
from append_static_glb import append, read
from build_circulation_construction import native_write
from build_college_electrical import point
from build_college_grounds import import_scene
from build_deliberate_entrances import solid
from build_parish_vestry_fit import collision_records, digest
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from verify_college_services import match_geometry


STEM = 'parish-chapel-east'
BASE = ROOT/'development/levels/rebuild/parish-architecture-pass'
WALL_IN, WALL_OUT = 33.88, 34.12
SILL, APEX = 1.46, 3.56
HEIGHT_SCALE = (APEX-SILL)/(arch.APEX-arch.SILL)
BAYS = (
    ('north',14,19.132,16.65,'St. Brigid Parish chapel E facade chapel e exterior doorway preceding pier region0'),
    ('south',20.868,26,23.35,'St. Brigid Parish chapel E facade end pier region0'),
)
PIERS = (14.29,18.42,21.58,25.71)


def height(y):
    return SILL+(y-arch.SILL)*HEIGHT_SCALE


def to_east(x, y, z, centre):
    return 34-1.5*(z-6), height(y), centre+.625*(x-22)


def bay(side, start, end, centre, authority):
    old = bpy.data.objects[authority]
    stone = old.data.materials[0]
    bpy.data.objects.remove(old,do_unlink=True)
    name = 'Chapel east '+side
    role = 'side chapel bay masonry'
    edges = centre-1,centre+1
    masonry = [solid(name+' '+label, bounds, low, high, stone, role, 'chapel') for label,bounds,low,high in (
        ('base slab',(WALL_IN,start,WALL_OUT,end),0,SILL),
        ('near jamb',(WALL_IN,start,WALL_OUT,edges[0]),SILL,4),
        ('far jamb',(WALL_IN,edges[1],WALL_OUT,end),SILL,4),
    )]
    reference = arch.pointed_arch()
    head = [(centre+(x-22)*.625,height(y)) for x,y in reference]
    courses = [((z,y),(zz,yy),(zz,4),(z,4)) for (z,y),(zz,yy) in zip(head,head[1:])]
    masonry.append(arch.mesh(name+' pointed head',
        [([(WALL_IN,y,z) for z,y in course],(WALL_OUT-WALL_IN,0,0)) for course in courses],stone,role))

    outline = [(arch.CENTRE-arch.HALF_WIDTH,arch.SILL),(arch.CENTRE+arch.HALF_WIDTH,arch.SILL),*reversed(reference)]
    fittings, samples, cells, leads = arch.glazing(outline,stone)
    for obj in fittings:
        obj.name = name+' '+obj.name.split('.')[0].removeprefix('North chancel ')
        obj['zone'] = 'chapel'
        for vertex in obj.data.vertices:
            before = obj.matrix_world@vertex.co
            vertex.co = point(*to_east(before.x,before.z,-before.y,centre))
        obj.data.update()
    measured = [(side,colour,*to_east(x,y,6,centre)) for colour,x,y in samples]
    return masonry, fittings, measured, dict(side=side,centre=centre,clear_z=edges,cells=cells,leads=leads)


def buttress(stone, centre, number):
    profile = [(34.065,-.16),(34.84,-.16),(34.84,.22),(34.73,.39),(34.73,1.48),
        (34.56,1.65),(34.56,2.62),(34.39,2.82),(34.39,3.58),(34.065,3.58)]
    obj = arch.mesh(f'Chapel east bonded pier {number:02d}',
        [([(x,y,centre-.29) for x,y in profile],(0,0,.58))],stone,'grade-founded chapel buttress')
    obj['zone'] = 'chapel'
    return obj


def build(base, output):
    predecessor, editable, identities = arch.verified_base(base)
    assert base.resolve()!=output.resolve(),'Choose a separate chapel bay output directory'
    output.mkdir(parents=True,exist_ok=True)
    bpy.ops.wm.open_mainfile(filepath=str(editable))
    bpy.context.preferences.filepaths.save_version = 0
    walls, glazing, probes, bays = [], [], [], []
    removed = {row[-1] for row in BAYS}
    for command in BAYS:
        masonry, fittings, locations, data = bay(*command)
        walls.extend(masonry)
        glazing.extend(fittings)
        probes.extend(locations)
        bays.append(data)
    stone = walls[0].data.materials[0]
    walls.extend(buttress(stone,centre,i) for i,centre in enumerate(PIERS,1))
    parts = walls+glazing

    blend, model, collision = [output/(STEM+extension) for extension in ('.blend','.glb','.hcs2')]
    with TemporaryDirectory(dir=ROOT/'build',prefix='parish-chapel-east-') as temporary:
        fragment = Path(temporary)/'chapel-bays.glb'
        export(fragment,parts)
        document,_ = read(fragment)
        assert sum(m.get('alphaMode')=='BLEND' for m in document['materials'])==10
        visual = append(base/(predecessor+'.glb'),fragment,model,remove_mesh_names=tuple(sorted(removed)))
    original = split_native(base/(predecessor+'.hcs2'))
    retained = [part for part in original if part[0].split(':',1)[-1] not in removed]
    assert len(original)-len(retained)==2
    added = native_write(base/(predecessor+'.hcs2'),collision,removed,parts,
        open_components={obj.name for obj in glazing},mesh_records=arch.physical_faces)
    after = split_native(collision)
    assert after[:len(retained)]==retained and len(after)==len(retained)+len(added)
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(blend),compress=True)
    imported = import_scene(model)
    for name, triangles in added:
        assert match_geometry([v for v,_ in triangles],[v for v,_ in collision_records(imported[name])]),name

    runtime = output/'runtime-input.tsv'
    runtime.write_bytes((base/runtime.name).read_bytes())
    assert digest(runtime)==identities[runtime.name]
    updated = {p.name:digest(p) for p in (model,collision,runtime)} | {key:identities[key] for key in ('door-schedule.tsv','electrical-schedule.tsv')}
    arch.table(output/'source-hashes.tsv',updated.items())
    arch.table(output/'pane-probes.tsv',probes)
    receipt = dict(source=identities,fitted=updated,editable_sha256=digest(blend),removed_panels=sorted(removed),
        retained_physics=len(retained),new_parts=[name for name,_ in added],original_glb=visual,
        wall_x=[WALL_IN,WALL_OUT],wall_to_apex_y=[SILL,height(arch.SPRING),APEX],bays=bays,
        buttress_centres=PIERS,buttress_width=.58,buttress_x=[34.065,34.84],buttress_foot_y=-.16,
        pane_probes_sha256=digest(output/'pane-probes.tsv'))
    (output/'construction.json').write_text(json.dumps(receipt,indent=2)+'\n',encoding='utf-8',newline='\n')
    print(f'PASS {len(bays)} east lancets and {len(PIERS)} founded buttresses; retained {len(retained)} native records')


if __name__=='__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base',type=Path,default=BASE)
    parser.add_argument('--output',type=Path,required=True)
    args = parser.parse_args(sys.argv[sys.argv.index('--')+1:] if '--' in sys.argv else [])
    build(args.base.resolve(),args.output.resolve())
