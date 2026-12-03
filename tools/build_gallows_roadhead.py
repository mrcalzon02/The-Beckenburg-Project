"""Fit the Gallows maintenance-road closure to the signed site-finish terrain."""
import argparse
from hashlib import sha256
from pathlib import Path
from zipfile import ZipFile
import json, math, struct, sys

import bpy
from mathutils.bvhtree import BVHTree
from mathutils import Vector,noise

ROOT=Path(__file__).resolve().parents[1]
sys.path[:0]=[str(ROOT/"tools"),str(ROOT/"development/levels/blockouts")]
from append_static_glb import append,read
from build_circulation_construction import native_write
from build_mine_drainage import mesh_object,slab
from build_monastery_perimeter import profile_mesh,miter,left_normal
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from review_roster_macroterrain import records
from verify_college_services import match_geometry

PARENT=ROOT/"development/levels/rebuild/gallows-site-finish-pass"
DEFAULT_OUT=ROOT/"development/levels/rebuild/gallows-roadhead-pass"
EXPECTED="290c0f43cd6d351743e17c9e71db89c4e470629ca6c5d4e865c914f3c73d0cd6"
PREFIX="org/beckenburg/sites/wld-12/site-finishes/"
STEM="railway-arrival-closure"
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument("--output",type=Path,default=DEFAULT_OUT)
parser.add_argument("--source-jar",type=Path)
args=parser.parse_args(sys.argv[sys.argv.index("--")+1:] if "--" in sys.argv else [])
OUT=args.output.resolve()
OUT.mkdir(parents=True,exist_ok=True)
def hash_file(path):
    h=sha256()
    with path.open("rb") as stream:
        for block in iter(lambda:stream.read(1024*1024),b""):h.update(block)
    return h.hexdigest()

parent=PARENT
source=parent/"railway-site-finishes.glb"
collision=parent/"railway-site-finishes.hcs2"
source_hash=hash_file(source)
collision_hash=hash_file(collision)
assert source_hash=="e13a7b8d5b3eea1787a91d3c8ba517f5adde03e86bfe36fcb52258bc4baf4455"
assert collision_hash=="fb6b83fe7f1ca73f192f4926fe308243fdaa46224e6c43c159bfe98d42eaeb79"
assert hash_file(parent/"runtime-input.tsv")=="bd3d4a956223f13817805a073d489ebae7bbf7e9a91844bf5188f70e95d5ca3e"
assert hash_file(parent/"door-schedule.tsv")=="30a07bda149d1ad338cc43e82b03cbf0c3472e3f392ba3ad0ea49040a510445c"
if args.source_jar:
    assert hash_file(args.source_jar)==EXPECTED
    with ZipFile(args.source_jar) as jar:
        for name in (source.name,collision.name,"runtime-input.tsv","door-schedule.tsv","source-hashes.tsv"):
            assert jar.read(PREFIX+name)==(parent/name).read_bytes(),name

points=[]
faces=[]
rim=set()
for name,count,blob in split_native(collision):
    if not name.startswith("terrain-site"):continue
    size=struct.unpack_from(">H",blob,0)[0]
    for *coords,flags in struct.iter_unpack(">9fB",blob[7+size:]):
        if not flags&1:continue
        face=[tuple(coords[index:index+3]) for index in (0,3,6)]
        if all(abs(p[2]-108)<1e-7 for p in face):continue
        on_edge=[p for p in face if abs(p[2]-108)<1e-7]
        if len(on_edge)==2:
            rim.update(on_edge)
        faces.append(tuple(range(len(points),len(points)+3)))
        points.extend((x,-z,y) for x,y,z in face)
assert len(rim)>10, len(rim)
rim=sorted(rim)
assert rim[0][0]==23 and rim[-1][0]==48
terrain=BVHTree.FromPolygons(points,faces,all_triangles=True)

def survey(x,z):
    hit,_,_,_=terrain.ray_cast(Vector((x,-z,12)),Vector((0,0,-1)),25)
    return None if hit is None else hit.z

def grade(x,z):
    y=survey(x,z)
    if y is not None:return y
    # Wings stop beyond the narrow support rim; slope visibly into the cut toe.
    toward=1 if x<36 else -1
    for increment in range(1,19):
        y=survey(x+increment*.25*toward,z)
        if y is not None:return y-min(.8,increment*.06)
    raise ValueError((x,z))

bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.context.preferences.filepaths.save_version=0
bpy.ops.import_scene.gltf(filepath=str(source))
def original(prefix):
    return next(m for m in bpy.data.materials if m.name.startswith(prefix))
soil=original("Weathered soil / terrain massing")
stone=original("Gallows Pass Railway foundation stone")
gravel=original("Gallows Pass Railway compacted gravel")
steel=original("Fine weathered Rebuild Original iron")
rust=original("Fine weathered Rebuild Original rust")
paint=original("Fine weathered Rebuild Original green")

# Baked weathered shale/till texture in one colour slot. Periodic samples
# keep the mapped surface continuous at meter-scale repeats.
rock=bpy.data.materials.new("Gallows roadhead / exposed shale and compacted till")
rock.use_nodes=True
surface=rock.node_tree.nodes.get("Principled BSDF")
surface.inputs["Roughness"].default_value=.94
sample=bpy.data.images.new("Gallows roadhead weathered shale",width=256,height=256,alpha=False)
pixels=[]
for y in range(256):
    v=2*math.pi*y/256
    for x in range(256):
        u=2*math.pi*x/256
        broad=noise.noise(Vector((math.cos(u)*2.2+math.cos(v)*1.6,
                                   math.sin(u)*2.2+math.sin(v)*1.6,math.cos(v+u)*1.7)))
        chip=noise.noise(Vector((math.cos(u)*11+math.cos(v)*5,
                                  math.sin(u)*11+math.sin(v)*5,math.cos(v+u)*9)))
        strata=.5+.5*math.sin(v*8+u+1.45*broad+.17*math.sin(u*7+v*4))
        seam=max(0,strata-.77)*.30
        value=max(.27,min(.73,.51+.145*broad+.090*chip-seam))
        warm=.024*math.sin(2*v+u)+.021*broad
        pixels.extend((value+warm,value*.92,value*.78-warm*.45,1))
sample.pixels.foreach_set(pixels)
sample.filepath_raw=str(OUT/"gallows-weathered-shale.png")
sample.file_format="PNG"
sample.save()
sample.pack()
binding=rock.node_tree.nodes.new("ShaderNodeTexImage")
binding.image=sample
rock.node_tree.links.new(binding.outputs["Color"],surface.inputs["Base Color"])

def uv_world(obj):
    uv=obj.data.uv_layers.new(name="Surveyed world scale UV")
    for face in obj.data.polygons:
        n=face.normal
        for i in face.loop_indices:
            v=obj.data.vertices[obj.data.loops[i].vertex_index].co
            uv.data[i].uv=((v.x if abs(n.y)>=abs(n.x) else -v.y)/2.4,
                           (-v.y if abs(n.z)>=.7 else v.z)/2.4)

def panel(name,x0,x1,z0,z1,y0,y1,mat,role):
    obj=slab(name,(x0,z0,x1,z1),lambda *_:y0,lambda *_:y1,mat,role)
    uv_world(obj)
    return obj

ROAD_Z=99.65
ROAD_LEVEL=survey(36,ROAD_Z)
assert ROAD_LEVEL is not None
LEFT=[(19.9,95.95),(21.64,97.4),(24.2,98.24),(27.6,99.48),(31.0,99.83),(32.5,ROAD_Z)]
RIGHT=[(39.5,ROAD_Z),(41.45,99.83),(44.9,99.54),(47.5,98.9),(50.12,96.8)]
def wing(label,trace):
    sections=[]
    for i,p in enumerate(trace):
        n=left_normal(trace[i-1],p) if i==len(trace)-1 else left_normal(p,trace[i+1]) if i==0 else miter(trace[i-1],p,trace[i+1])
        x,z=p
        base=grade(x,z)
        top=base+(2.27,2.42,2.04,2.13,1.98,2.08)[i]
        # Battered face, broken rock crest and back slope into the cut.
        cross=[(-1.50,base-.47),(.94,base-.47),(.88,base+.68),(.53,top-.23),
               (.19,top),(-.44,top-.12),(-.85,top-.34),(-1.26,base+.47)]
        sections.append([(x+dx*n[0],z+dx*n[1],y) for dx,y in cross])
    obj=profile_mesh("Gallows founded "+label+" cut return",sections,rock,
        "Closed battered railway rock cut retaining wing tied to original ground")
    uv_world(obj)
    return obj

west,east=wing("west",LEFT),wing("east",RIGHT)
parts=[west,east]
for label,x in (("west",32.5),("east",39.5)):
    footing=grade(x,ROAD_Z)
    parts.append(panel("Gallows "+label+" founded gate abutment",x-.48,x+.48,ROAD_Z-.48,ROAD_Z+.48,
        min(footing,ROAD_LEVEL)-.45,ROAD_LEVEL+2.26,stone,"Foundations tie cut end to leaf"))
    parts.append(panel("Gallows "+label+" cast pier coping",x-.52,x+.52,ROAD_Z-.53,ROAD_Z+.53,
        ROAD_LEVEL+2.23,ROAD_LEVEL+2.40,stone,"Shaped pier cap"))
    parts.append(panel("Gallows "+label+" hinge anchorage",x-.185,x+.185,ROAD_Z-.245,ROAD_Z+.245,
        ROAD_LEVEL-.14,ROAD_LEVEL+2.29,steel,"Post anchors into abutment without daylight seam"))
parts.append(panel("Gallows buried road bearing sill",32.1,39.9,ROAD_Z-.075,ROAD_Z+.075,
    ROAD_LEVEL-.21,ROAD_LEVEL+.075,stone,"Sill fills the underleaf join on the measured crown"))

for label,x0,x1 in (("west",32.65,35.985),("east",36.015,39.35)):
    base=ROAD_LEVEL+.045
    top=ROAD_LEVEL+2.10
    parts.append(panel("Gallows closed "+label+" maintenance leaf",x0,x1,ROAD_Z-.075,ROAD_Z+.075,
        base,base+1.26,paint,"Worn sheet steel lower panel")
    )
    for i in range(14):
        x=x0+.08+(x1-x0-.16)*i/13
        parts.append(panel(f"Gallows {label} upper grille bar {i+1}",x-.042,x+.042,ROAD_Z-.148,ROAD_Z+.148,
            base+1.20,top,steel,"Welded vertical bars with true sight gaps too narrow for a body"))
    for i in range(7):
        x=x0+.15+(x1-x0-.30)*i/6
        parts.append(panel(f"Gallows {label} leaf pressing {i+1}",x-.035,x+.035,ROAD_Z-.105,ROAD_Z-.065,
            base+.10,base+1.24,steel,"Shallow formed steel vertical stiffener"))
    for kind,y in (("lower",base+.08),("middle",base+1.22),("top",top-.045)):
        parts.append(panel(f"Gallows {label} {kind} leaf frame",x0-.015,x1+.015,ROAD_Z-.125,ROAD_Z-.06,
            y-.035,y+.035,rust if kind=="lower" else steel,"Welded leaf framing"))
parts.append(panel("Gallows fixed lock overlap plate",35.91,36.09,ROAD_Z-.145,ROAD_Z+.115,
    ROAD_LEVEL+.042,ROAD_LEVEL+2.14,steel,"Eliminates optical and physical meeting seam"))
parts.append(panel("Gallows service gate lock hasp",35.86,36.14,ROAD_Z-.220,ROAD_Z-.135,
    ROAD_LEVEL+1.06,ROAD_LEVEL+1.17,steel,"Fixed metal latch on working approach"))

# Exact first row at the saved Z108 rim. The road curves towards a cut in the
# secondary distance. This is scenery beyond the verified stop and stays out
# of HCS2/room/protocol bounds.
verts=[]
rows=[(108,23,48,36),(110.5,20.8,50,36),(114,19,54,36.8),(119,17,56,38.7),
      (126,17,57.5,42.8),(135,19.2,60,47.3),(147,22.5,63.2,51.9)]
for row,(z,lo,hi,center) in enumerate(rows):
    for x,y,_ in rim:
        t=(x-23)/25
        new_x=lo+(hi-lo)*t
        side=max(0,(abs(new_x-center)-3)/10)
        lift=min(4.8,side*(1.7+.19*(z-108)))*min(1,(z-108)/7)
        detail=math.sin(new_x*1.7+z*.47)*.24*min(1,(z-108)/8)*min(1,side)
        verts.append((new_x,-z,y-.035*(z-108)+lift+detail))
mesh=bpy.data.meshes.new("Gallows outward gravel elbow with exposed rail-cut shoulders")
stride=len(rim)
quads=[(i*stride+j,i*stride+j+1,(i+1)*stride+j+1,(i+1)*stride+j)
       for i in range(len(rows)-1) for j in range(stride-1)]
# World (x,-z,y) orientation requires upward faces with reverse x-z winding.
mesh.from_pydata(verts,[],[face[::-1] for face in quads]);mesh.update()
assert all(face.normal.z>0 for face in mesh.polygons)
mesh.materials.append(soil);mesh.materials.append(gravel);mesh.materials.append(rock)
for face in mesh.polygons:
    x,z=face.center.x,-face.center.y
    j=min(len(rows)-2, int(face.index//(stride-1)))
    a,b=rows[j],rows[j+1]
    road=a[3]+(b[3]-a[3])*(z-a[0])/(b[0]-a[0])
    face.material_index=1 if abs(x-road)<3 else 2 if face.normal.z<.91 else 0
apron=bpy.data.objects.new(mesh.name,mesh)
bpy.context.scene.collection.objects.link(apron)
apron["role"]="Midground only, exact rim seam and continuous access-road finish"
uv_world(apron)

# From the barred roadhead, the next low rail-service shed reads beyond the
# bend. Its foundation bears on the same new landform and remains scenery.
apron_tree=BVHTree.FromPolygons([v.co.copy() for v in mesh.vertices],[tuple(f.vertices) for f in mesh.polygons])
def outer_grade(x,z):
    hit,_,_,_=apron_tree.ray_cast(Vector((x,-z,12)),Vector((0,0,-1)),25)
    assert hit is not None,(x,z)
    return hit.z
base_height=min(outer_grade(x,z) for x in (43.65,49.05) for z in (119.7,124.7))-.22
floor_height=max(outer_grade(x,z) for x in (43.65,49.05) for z in (119.7,124.7))+.20
shed=[panel("Gallows distant depot stepped foundation",43.65,49.05,119.7,124.7,base_height,
    floor_height,stone,"Grounded backdrop facing the maintenance lane"),
    panel("Gallows distant depot siding",43.79,48.91,119.84,124.56,floor_height-.04,
    floor_height+2.05,paint,"Weathered railroad maintenance shed")]
pitches=[(43.53,floor_height+2.00),(49.17,floor_height+2.00),(46.35,floor_height+2.93)]
verts=[(x,-z,y) for z in (119.60,124.80) for x,y in pitches]
roof=mesh_object("Gallows distant depot pitched steel roof",verts,
    [(0,1,2),(3,5,4),(0,3,4,1),(1,4,5,2),(2,5,3,0)],steel,"Sightline beyond real roadhead")
uv_world(roof)
shed.append(roof)
shed.append(panel("Gallows distant depot maintenance doors",44.93,47.77,119.73,119.87,
    floor_height+.02,floor_height+1.92,rust,"Opposite road approach"))

from tempfile import TemporaryDirectory

fragment_dir=ROOT/"build"
fragment_dir.mkdir(exist_ok=True)
model=OUT/(STEM+".glb")
body=OUT/(STEM+".hcs2")
art=parts+[apron]+shed
with TemporaryDirectory(prefix="gallows-roadhead-",dir=fragment_dir) as fragment:
    addition=Path(fragment)/"arrival-fragment.glb"
    export(addition,art)
    merged=append(source,addition,model,reuse_embedded_images=True)
native_parts=[obj for obj in parts if obj.name != "Gallows service gate lock hasp"]
native=native_write(collision,body,set(),native_parts)
old=split_native(collision)
new=split_native(body)
assert old==new[:len(old)] and len(new)==len(old)+len(native_parts)
doc,_=read(model)
assert len(doc.get("images",[]))<=64, len(doc.get("images",[]))
header,eol,rest=(parent/"runtime-input.tsv").read_bytes().partition(b"\n")
new_source=("SOURCE\t"+hash_file(model)+"\t"+hash_file(body)).encode()
(OUT/"runtime-input.tsv").write_bytes(new_source+(b"\r" if header.endswith(b"\r") else b"")+eol+rest)
(OUT/"door-schedule.tsv").write_bytes((parent/"door-schedule.tsv").read_bytes())
(OUT/"source-hashes.tsv").write_text("".join(f"{name}\t{hash_file(OUT/name)}\n" for name in
    (model.name,body.name,"runtime-input.tsv","door-schedule.tsv")),encoding="utf-8",newline="\n")
bpy.ops.file.pack_all()
bpy.ops.wm.save_as_mainfile(filepath=str(OUT/(STEM+".blend")),compress=True)
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.import_scene.gltf(filepath=str(model))
for name,rows0 in native:
    target=bpy.data.objects[name]
    assert match_geometry([coords for coords,_ in rows0],[coords for coords,_ in records(target)]), name
report={"baseline_standard":EXPECTED,"source":hash_file(source),"source_collision":hash_file(collision),
    "candidate":hash_file(model),"candidate_collision":hash_file(body),"unchanged_collision_components":len(old),
    "new_components":len(native_parts),"backdrop_shared_rim_points":len(rim),"image_count":len(doc.get("images",[])),
    "gate_z":ROAD_Z,"road_grade":ROAD_LEVEL,"returns":{"west":LEFT,"east":RIGHT},
    "new_native_faces":sum(len(r) for _,r in native),"geometry_in_export_matches_native":True,**merged}
(OUT/"construction.json").write_text(json.dumps(report,indent=2)+"\n",encoding="utf-8")
print("PASS",json.dumps(report),flush=True)
