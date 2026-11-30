"""Exact Greywater conveyor and seamer refinement preview."""
import argparse
from hashlib import sha256
from pathlib import Path
import json, math, sys

import bpy
from mathutils import Vector

root=Path(__file__).resolve().parents[1]
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument("--output",type=Path,required=True)
out=parser.parse_args(sys.argv[sys.argv.index("--")+1:]).output.resolve()
out.mkdir(parents=True,exist_ok=True)
base=root/"development/levels/rebuild/greywater-site-finish-pass"
sys.path.insert(0,str(root/"tools"))
from append_static_glb import append
from build_academy_lecture_furnishings import contact_triangles
from build_circulation_construction import native_write
from build_college_grounds import import_scene
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from verify_college_services import bvh,match_geometry

sources={"conveyor":"level_blockout_cannery_conveyor","can seamer":"level_blockout_cannery_can_seamer"}
removed={f"Greywater {g} 01" for g in sources}
models=root/"development/levels/primitive-props-v1/models"
p=lambda x,y,z: Vector((x,-z,y))
digest=lambda path: sha256(path.read_bytes()).hexdigest()
parts={group:[] for group in sources}
mats={}
group="conveyor"
atlas=json.loads((out/"textures/atlas-layout.json").read_bytes())

def material(name,metal,rough,texture):
    m=bpy.data.materials.new("Greywater production / "+name)
    m.use_nodes=True
    bsdf=m.node_tree.nodes.get("Principled BSDF")
    bsdf.inputs["Metallic"].default_value=metal
    bsdf.inputs["Roughness"].default_value=rough
    if isinstance(texture,tuple):
        bsdf.inputs["Base Color"].default_value=(*texture,1)
    else:
        im=m.node_tree.nodes.new("ShaderNodeTexImage")
        im.image=bpy.data.images.load(str(out/"textures"/(texture+".png")),check_existing=True)
        m.node_tree.links.new(im.outputs["Color"],bsdf.inputs["Base Color"])
    return m

def finish(name,key,detail=3.8):
    o=bpy.context.object
    o.name=f"Greywater {group} / {name}"
    o["source_asset"]=sources[group]
    o.data.materials.append(mats[key])
    if detail:
        for layer in list(o.data.uv_layers):
            o.data.uv_layers.remove(layer)
        uv=o.data.uv_layers.new(name="Equipment surface in metres")
        basis=o.matrix_world.to_3x3()
        for face in o.data.polygons:
            n=basis@face.normal
            a,b=[i for i in range(3) if i!=max(range(3),key=lambda j:abs(n[j]))]
            for index in face.loop_indices:
                v=basis@o.data.vertices[o.data.loops[index].vertex_index].co
                uv.data[index].uv=(v[a]*detail+.47,v[b]*detail+.29)
    parts[group].append(o)
    return o

def box(name,b,mat,bevel=0):
    x,y,z,X,Y,Z=b
    bpy.ops.mesh.primitive_cube_add(size=1,location=p((x+X)/2,(y+Y)/2,(z+Z)/2))
    o=bpy.context.object
    o.dimensions=(X-x,Z-z,Y-y)
    bpy.ops.object.transform_apply(location=False,rotation=False,scale=True)
    if bevel>.005:
        mod=o.modifiers.new("Rounded fabrication edge","BEVEL")
        mod.width=bevel
        mod.segments=1
        bpy.ops.object.modifier_apply(modifier=mod.name)
    return finish(name,mat)

def cylinder(name,a,b,r,mat,n=16,detail=6):
    a,b=p(*a),p(*b)
    axis=b-a
    sides=min(n,8 if r<.054 else 12 if r<.10 else 16)
    bpy.ops.mesh.primitive_cylinder_add(vertices=sides,radius=r,depth=axis.length,location=(a+b)/2)
    o=bpy.context.object
    o.rotation_euler=axis.to_track_quat("Z","Y").to_euler()
    bpy.context.view_layer.update()
    for face in o.data.polygons:
        face.use_smooth=len(face.vertices)==4
    return finish(name,mat,detail)

def turned_profile(name,x,z,profile,mat,segments=16):
    """Closed surface traced around a vertical axis, with actual recesses."""
    vertices=[p(x+r*math.cos(i*2*math.pi/segments),y,z+r*math.sin(i*2*math.pi/segments))
              for r,y in profile for i in range(segments)]
    rows=len(profile)
    polygons=[(a*segments+i,b*segments+i,b*segments+(i+1)%segments,a*segments+(i+1)%segments)
              for a in range(rows) for b in [(a+1)%rows] for i in range(segments)]
    mesh=bpy.data.meshes.new(name)
    mesh.from_pydata(vertices,[],polygons)
    mesh.update()
    if mesh.validate():
        raise ValueError(name)
    o=bpy.data.objects.new(name,mesh)
    bpy.context.collection.objects.link(o)
    bpy.context.view_layer.objects.active=o
    for face in mesh.polygons:
        face.use_smooth=abs(face.normal.z)<.65
    return finish(name,mat,6)

def atlas_uv(key,u,v):
    x,y,w,h=atlas["regions"][key]
    width,height=atlas["size"]
    return (x+.5+u*(w-1))/width,1-(y+.5+(1-v)*(h-1))/height

def west_face_atlas(obj,key,z0,z1,y0,y1):
    obj.data.materials.append(mats[key])
    uv=obj.data.uv_layers.active
    faces=[face for face in obj.data.polygons if face.normal.x<-.99]
    assert len(faces)==1,obj.name
    for index in faces[0].loop_indices:
        world=obj.matrix_world@obj.data.vertices[obj.data.loops[index].vertex_index].co
        u=min(1,max(0,(-world.y-z0)/(z1-z0)))
        v=min(1,max(0,(world.z-y0)/(y1-y0)))
        uv.data[index].uv=atlas_uv(key,u,v)
    faces[0].material_index=len(obj.data.materials)-1

def badge(name,x,y,z,w,h,key):
    # West-facing vertical plane, UVs point outward from the operating side.
    mesh=bpy.data.meshes.new(name)
    mesh.from_pydata([p(x,y,z),p(x,y,z+w),p(x,y+h,z+w),p(x,y+h,z)],[],[(0,1,2,3)])
    mesh.update()
    o=bpy.data.objects.new(name,mesh)
    bpy.context.collection.objects.link(o)
    bpy.context.view_layer.objects.active=o
    uv=mesh.uv_layers.new(name="Equipment surface in metres")
    for loop,(u,v) in zip(uv.data,[(0,0),(1,0),(1,1),(0,1)]):
        loop.uv=atlas_uv(key,u,v)
    finish(name,key,0)

def rollers():
    for x in (41.79,42.61):
        box(f"brushed side channel {x}",(x-.052,.794,40.82,x+.052,.95,43.98),"steel",.008)
        panel=box(f"enamel channel web {x}",(x-.055,.805,40.84,x-.051,.893,43.96),"paint")
        if x<42:
            west_face_atlas(panel,"rail_web",40.84,43.96,.805,.893)
        for z in (40.98,42.40,43.82):
            box(f"floor plate {x} {z}",(x-.086,0,z-.092,x+.086,.041,z+.092),"iron")
            box(f"folded steel leg {x} {z}",(x-.041,.037,z-.045,x+.041,.803,z+.045),"paint")
            direction=-1 if x<42 else 1
            cylinder(f"anchor {x} {z}",(x+.055*direction,.04,z),(x+.055*direction,.056,z),.017,"iron",6)
        box(f"underframe member {x}",(x-.023,.36,41.02,x+.023,.42,43.82),"paint",.004)
    for z in (41.02,42.40,43.80):
        box(f"cross stretcher {z}",(41.81,.29,z-.025,42.59,.35,z+.025),"paint",.004)
    for i in range(23):
        z=40.913+.134*i
        cylinder(f"turned roller {i:02}",(41.835,.885,z),(42.563,.885,z),.045,"roller",8)
    box("closed chain tunnel",(42.616,.738,41.14,42.72,.925,43.82),"iron",.018)
    cylinder("reduction motor",(42.34,.671,43.65),(42.618,.671,43.65),.109,"paint",20)
    for i in range(4):
        x=42.38+i*.055
        cylinder(f"motor cooling fin {i}",(x,.671,43.65),(x+.012,.671,43.65),.113,"paint",10)
    for z in (40.87,43.93):
        box(f"folded end tie {z}",(41.744,.799,z-.029,42.657,.843,z+.029),"steel")
    box("discharge catch plate",(41.841,.931,43.75,42.55,.971,43.965),"steel")
    for i,x in enumerate((42.00,42.15,42.30)):
        cylinder(f"filled tin {i}",(x,.971,43.86),(x,1.06,43.86),.044,"tin",24)
        cylinder(f"rolled top seam {i}",(x,1.053,43.86),(x,1.065,43.86),.047,"steel",24)
    badge("line plate",41.716,.828,43.09,.42,.086,"conv_badge")

def seamer():
    for z in (45.02,46.58):
        for x in (41.75,42.68):
            box(f"base pad {x} {z}",(x-.081,0,z-.081,x+.081,.056,z+.081),"iron")
    box("cast base",(41.61,.052,44.934,42.824,.147,46.663),"paint",.035)
    box("pedestal enclosure",(41.713,.132,45.041,42.78,.816,46.557),"paint",.039)
    for z,detail in ((45.37,"hatch_left"),(46.22,"hatch_right")):
        hatch=box(f"formed hatch {z}",(41.691,.242,z-.268,41.718,.738,z+.268),"cast",.011)
        west_face_atlas(hatch,detail,z-.255,z+.255,.255,.725)
        box(f"hatch latch {z}",(41.67,.668,z-.034,41.709,.708,z+.034),"steel",.006)
    box("rolled top and fold",(41.509,.809,44.86,42.893,.894,46.735),"steel",.018)
    box("retaining back lip",(42.836,.892,44.90,42.877,.96,46.698),"steel",.006)
    box("rear rising column",(42.487,.891,45.478,42.787,1.78,46.116),"paint",.041)
    box("cast shoulder",(42.36,1.532,45.451,42.776,1.771,46.148),"paint",.028)
    box("front forming head",(41.663,1.437,45.512,42.536,1.739,46.09),"cast",.036)
    box("lift-off belt cover",(41.76,1.729,45.55,42.739,1.904,46.065),"paint",.031)
    box("recessed badge mount",(41.647,1.513,45.626,41.674,1.657,45.971),"iron",.008)
    badge("serial plate",41.641,1.538,45.644,.305,.086,"badge")
    cylinder("forming chuck",(41.963,1.267,45.8),(41.963,1.484,45.8),.103,"steel",24)
    cylinder("forming chuck edge",(41.963,1.264,45.8),(41.963,1.303,45.8),.127,"roller",24)
    cylinder("lift ram",(41.963,.893,45.8),(41.963,1.045,45.8),.054,"steel",24)
    cylinder("lift nest",(41.963,1.035,45.8),(41.963,1.081,45.8),.113,"steel",24)
    cylinder("tin in nest",(41.963,1.081,45.8),(41.963,1.247,45.8),.087,"tin",24)
    cylinder("tin developed seam",(41.963,1.23,45.8),(41.963,1.252,45.8),.092,"steel",24)
    for z in (45.635,45.965):
        cylinder(f"seam roller {z}",(41.989,1.197,z),(41.989,1.301,z),.059,"roller",20)
        cylinder(f"seam roller carrier {z}",(41.994,1.319,z),(42.448,1.319,z),.042,"cast")
    for i in range(4):
        y=1.919+i*.044
        cylinder(f"motor cooling fin {i}",(42.482,y,45.786),(42.482,y+.015,45.786),.148,"paint",12)
    cylinder("sealed motor",(42.482,1.89,45.786),(42.482,2.114,45.786),.113,"paint",24)
    box("motor terminal box",(42.565,1.927,45.632,42.733,2.064,45.743),"iron")
    box("bolted switch pedestal foot",(41.718,.894,45.431,41.846,.918,45.529),"steel",.006)
    cylinder("switch pedestal conduit",(41.763,.916,45.479),(41.763,1.120,45.479),.028,"iron",12)
    for z in (45.45,45.509):
        cylinder(f"switch pedestal bolt {z}",(41.803,.918,z),(41.803,.929,z),.011,"iron",6)
    box("operator switch cast surround",(41.673,1.096,45.442,41.798,1.318,45.514),"cast")
    for y,mat in [(1.151,"green"),(1.238,"red")]:
        cylinder(f"{mat} capped button",(41.635,y,45.478),(41.679,y,45.478),.024,mat)
    box("treadle hinge support",(41.507,0,45.583,41.737,.055,45.985),"iron")
    box("foot treadle",(41.516,.05,45.607,41.726,.088,45.954),"steel")
    for i in range(8):
        z=45.63+i*.043
        box(f"tread bar {i}",(41.54,.086,z-.006,41.699,.096,z+.006),"iron",.002)
    for label,z in (("feed",45.096),("finished",46.386)):
        box(f"{label} tray deck",(41.64,.894,z-.148,42.293,.919,z+.148),"steel")
        for edge in (-1,1):
            e=z+edge*.137
            box(f"{label} turned rim {edge}",(41.639,.914,e-.008,42.298,.981,e+.008),"steel",.002)
        for i,x in enumerate((41.765,41.938,42.112)):
            y=.919+(.079 if i%2 else .107)
            if label=="feed":
                turned_profile(f"open unseamed tin {i}",x,z,[(.003,.919),(.056,.919),
                    (.058,y-.009),(.062,y-.006),(.059,y),(.052,y),(.052,.924),(.003,.924)],"roller",12)
                cylinder(f"unseamed tin inner floor plug {i}",(x,.921,z),(x,.924,z),.006,"roller",8)
            else:
                cylinder(f"finished tin {i}",(x,.919,z),(x,y,z),.058,"tin",20)
                cylinder(f"finished rolled rim {i}",(x,y-.009,z),(x,y+.001,z),.061,"steel",20)
    box("adjustment wrench shaft",(41.674,.894,46.112,41.98,.914,46.148),"steel",.006)
    turned_profile("open ring adjustment wrench",41.67,46.13,[(.022,.894),(.037,.894),
                   (.037,.914),(.022,.914)],"steel",12)
    for z in (46.102,46.157):
        box(f"adjustment wrench open jaw {z}",(41.959,.894,z-.014,42.034,.916,z+.014),"steel",.005)

def prove_supported_dressing():
    supports={
        "filled tin":"discharge catch plate",
        "open unseamed tin":"feed tray deck",
        "finished tin":"finished tray deck",
        "adjustment wrench":"rolled top and fold",
        "open ring adjustment wrench":"rolled top and fold",
    }
    result={}
    bpy.context.view_layer.update()
    for objects in parts.values():
        indexed={o.name.split(" / ",1)[1]:o for o in objects}
        for label,obj in indexed.items():
            substrate=next((support for prefix,support in supports.items() if label.startswith(prefix)),None)
            if substrate is None:
                continue
            surface=bvh([indexed[substrate]])
            vertices=[obj.matrix_world@v.co for v in obj.data.vertices]
            bottom=min(v.z for v in vertices)
            contacts=[v for v in vertices if abs(v.z-bottom)<.0001]
            for xy in contacts:
                hit,*_=surface.ray_cast(Vector((xy.x,xy.y,bottom+.001)),Vector((0,0,-1)),.002)
                assert hit is not None and abs(hit.z-bottom)<.0002,(label,substrate,xy,hit)
            result[label]=dict(substrate=substrate,bottom_m=round(bottom,4),verified_bottom_vertices=len(contacts))
    assert len(result)==13,len(result)
    return result

def build():
    global group
    signatures=dict(line.split("\t") for line in (base/"source-hashes.tsv").read_text(encoding="utf-8").splitlines())
    for name in ("greywater-review.glb","greywater-review.hcs2","runtime-input.tsv","door-schedule.tsv","routes.tsv"):
        if digest(base/name)!=signatures[name]:
            raise ValueError(f"Greywater finish source differs: {name}")
    import_scene(base/"greywater-review.glb")
    pivots={g:bpy.data.objects[f"Greywater {g} 01"].matrix_world.translation.copy() for g in sources}
    for name in removed:
        bpy.data.objects.remove(bpy.data.objects[name],do_unlink=True)
    for key,name,metal,rough,tex in [
        ("paint","salt-worn petrol enamel",.43,.46,"enamel"),
        ("cast","blue-grey accent casting",.42,.55,"casting"),
        ("steel","directional brushed metal",.66,.43,"steel"),
        ("roller","turned roller metal",.62,.37,"steel"),
        ("iron","seasoned cast iron",.34,.58,"iron"),
        ("tin","warm tinned sheet",.69,.44,"tin"),
        ("green","green operator cap",.18,.43,(.04,.21,.062)),
        ("red","red operator cap",.18,.43,(.34,.029,.019)),
        ("badge","name plate",.28,.6,"equipment-detail-atlas"),
        ("conv_badge","line plate",.33,.6,"equipment-detail-atlas"),
        ("hatch_left","left louvred hatch",.42,.55,"equipment-detail-atlas"),
        ("hatch_right","right louvred hatch",.42,.55,"equipment-detail-atlas"),
        ("rail_web","painted bearing web",.43,.46,"equipment-detail-atlas")]:
        mats[key]=material(name,metal,rough,tex)
    rollers()
    group="can seamer"
    seamer()
    dressing=prove_supported_dressing()
    bpy.context.preferences.filepaths.save_version=0
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(out/"greywater-equipment-editable.blend"),compress=True)
    chosen=[]
    for g,mesh_parts in parts.items():
        bpy.ops.object.select_all(action="DESELECT")
        for obj in mesh_parts:
            obj.select_set(True)
        o=mesh_parts[0]
        bpy.context.view_layer.objects.active=o
        bpy.ops.object.join()
        bpy.context.scene.cursor.location=pivots[g]
        bpy.ops.object.origin_set(type="ORIGIN_CURSOR")
        o.name=f"Greywater {g} refined 01"
        o["inherited_pivot_blender"]=list(pivots[g])
        chosen.append(o)
    payload=out/"refinement-only.glb"
    export(payload,chosen)
    candidate=out/"candidate"
    candidate.mkdir(exist_ok=True)
    glb=candidate/"greywater-review.glb"
    hcs=candidate/"greywater-review.hcs2"
    retained=append(base/glb.name,payload,glb,remove_mesh_names=tuple(sorted(removed)))
    old=split_native(base/hcs.name)
    filtered=[row for row in old if row[0].split(":",1)[-1] not in removed]
    assert len(old)-len(filtered)==2
    written=native_write(base/hcs.name,hcs,removed,chosen,open_components={o.name for o in chosen},mesh_records=contact_triangles)
    assert split_native(hcs)[:len(filtered)]==filtered
    _,_,runtime=(base/"runtime-input.tsv").read_bytes().partition(b"\n")
    (candidate/"runtime-input.tsv").write_bytes(f"SOURCE\t{digest(glb)}\t{digest(hcs)}\n".encode()+runtime)
    for name in ("routes.tsv","door-schedule.tsv"):
        (candidate/name).write_bytes((base/name).read_bytes())
    names={o.name for o in chosen}
    artifact=import_scene(glb)
    slab_names={"Floor processing","Bayed shell Floor processing","Cannery continuous processing ground floor"}
    stage_meshes=[obj for obj in artifact.values() if obj.name not in names and obj.name not in slab_names]
    stage=bvh(stage_meshes)
    floor=bvh([obj for obj in artifact.values() if obj.name in slab_names])
    proof={}
    for name,faces in written:
        current=artifact[name]
        probe=bvh([current])
        assert match_geometry([f for f,_ in faces],[f for f,_ in contact_triangles(current)]),name
        assert not stage.overlap(probe),name
        is_line="conveyor" in name
        feet=[(x,z) for x in ((41.79,42.61) if is_line else (41.75,42.68))
              for z in ((40.98,42.40,43.82) if is_line else (45.02,46.58))]
        for x,z in feet:
            support,*_=floor.ray_cast(p(x,.05,z),p(0,-1,0),.08)
            pad,*_=probe.ray_cast(p(x,-.03,z),p(0,1,0),.06)
            assert support is not None and pad is not None and abs(support.z-pad.z)<.0001,(name,x,z)
        x,y,z=(40.72,.92,42.4) if is_line else (40.3,1.50,45.8)
        hit,normal,_,distance=probe.ray_cast(p(x,y,z),p(1,0,0),2)
        assert hit is not None and normal.x<-.65,(name,hit,normal)
        lo,depth,hi=zip(*(obj for obj in (tuple(current.matrix_world@Vector(v)) for v in current.bound_box)))
        proof[name]=dict(bounds_game=[[min(lo),min(hi),-max(depth)],[max(lo),max(hi),-min(depth)]],
                         floor_contacts=feet,front_distance_m=distance,west_facing=-normal.x,triangles=len(faces))
    (out/"proof.json").write_text(json.dumps(dict(parent_glb=digest(base/glb.name),parent_hcs2=digest(base/hcs.name),
        retained_glb=retained,retained_hcs2_components=len(filtered),assets={g:dict(id=id,source_sha256=digest(models/(id+".glb")),
            pivot_blender=list(pivots[g])) for g,id in sources.items()},fitted=proof,supported_dressing=dressing,
        payload_sha256={f.name:digest(f) for f in candidate.iterdir()}),indent=2)+"\n",encoding="utf-8")
    print("PASS both machine meshes, collider parity and working fronts",flush=True)

build()
