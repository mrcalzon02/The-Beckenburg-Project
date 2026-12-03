"""Scratch shift register and archived ledger on Blackwater's existing records desk."""
import argparse
from hashlib import sha256
from pathlib import Path
import json,sys

import bpy
from mathutils import Vector

repo=Path.cwd()
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument("--output",type=Path,required=True)
args=parser.parse_args(sys.argv[sys.argv.index("--")+1:])
out=args.output.resolve()
out.mkdir(parents=True,exist_ok=True)
base=repo/"development/levels/rebuild/blackwater-prop-polish-pass"
sys.path.insert(0,str(repo/"tools"))
from append_static_glb import append,read
from build_academy_lecture_furnishings import contact_triangles
from build_circulation_construction import native_write
from build_college_grounds import import_scene
from build_mine_case import Case
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from verify_college_services import bvh,match_geometry

def p(x,y,z):
    return Vector((x,-z,y))

def game(v):
    return v.x,v.z,-v.y

def digest(f):
    return sha256(f.read_bytes()).hexdigest()

def check_surface(mesh,positions,height):
    rows=[]
    for x,z in positions:
        hit,norm,_,_=mesh.ray_cast(p(x,height+.31,z),p(0,-1,0),.36)
        assert hit is not None and norm.z>.97 and abs(hit.z-height)<.00015,(x,z,hit,norm)
        rows.append(game(hit))
    return rows

def map_ink(book,center,scale):
    """Conform two label islands to the original open-book upper faces."""
    solver=bvh([book])
    x,z=center
    coordinates=[]
    faces=[]
    loops=[]
    rows,cols=6,7
    uvs=[]
    for page,(left,right) in enumerate(((-.183,-.024),(.024,.183))):
        offset=len(coordinates)
        for j in range(rows+1):
            for i in range(cols+1):
                u,v=i/cols,j/rows
                x0,z0=x+(left+(right-left)*u)*scale,z+(-.104+.208*v)*scale
                hit,norm,_,_=solver.ray_cast(p(x0,1.11,z0),p(0,-1,0),.23)
                assert hit is not None and norm.z>.8,(x0,z0,hit,norm)
                coordinates.append(hit+Vector((0,0,.0024)))
                uvs.append(((page*256+2+252*u)/512,1-(2+252*v)/256))
        for j in range(rows):
            for i in range(cols):
                a=offset+j*(cols+1)+i
                b=a+cols+1
                faces.append((a,b,b+1,a+1))
    data=bpy.data.meshes.new("Conformed authored log pages")
    data.from_pydata(coordinates,[],faces)
    data.update()
    item=bpy.data.objects.new("Blackwater turbine load register printed pages",data)
    bpy.context.collection.objects.link(item)
    uv=data.uv_layers.new(name="Printed page layout")
    for loop in data.loops:
        uv.data[loop.index].uv=uvs[loop.vertex_index]
    mat=bpy.data.materials.new("Blackwater worn paper and pen")
    mat.use_nodes=True
    nodes=mat.node_tree.nodes
    bsdf=nodes.get("Principled BSDF")
    bsdf.inputs["Roughness"].default_value=.95
    art=nodes.new("ShaderNodeTexImage")
    art.image=bpy.data.images.load(str(out/"blackwater-shift-register.png"),check_existing=True)
    art.extension="EXTEND"
    mat.node_tree.links.new(art.outputs["Color"],bsdf.inputs["Base Color"])
    item.data.materials.append(mat)
    item["authoring_role"]="Site-specific print on the existing open book"
    return item

def main():
    model=base/"blackwater-prop-polish.glb"
    physics=base/"blackwater-prop-polish.hcs2"
    identities=dict(row.split("\t") for row in (base/"source-hashes.tsv").read_text().splitlines())
    assert digest(model)==identities[model.name] and digest(physics)==identities[physics.name]
    parent=import_scene(model)
    table=parent["Blackwater shift records desk 01"]
    support=bvh([table])
    obstacles=bvh(list(parent.values()))
    case=Case()
    bases=[]
    props=[]
    heights={}
    table_y=.945
    for name,key,x,z,yaw,scale in (("night load register","open_book_mp_1",13.19,25.59,0,.76),
                                   ("closed past watch ledger","book_mp_3",12.43,25.632,-.14,.85)):
        items,spec=case.fit(key,name,"office",x,table_y+.0005,z,yaw=yaw,scale=scale,support=[table])
        low,high=spec["bounds"]
        checks=[(a,b) for a in (low[0]+.004,x,high[0]-.004) for b in (low[2]+.004,z,high[2]-.004)]
        support_result=check_surface(support,checks,table_y)
        for ob in items:
            ob.name="Blackwater "+name
            ob["zone"]="office"
            ob["role"]="Supported shift records"
        assert not obstacles.overlap(bvh(items)),(name,"intersected the parent scene")
        assert not bases or not bvh(bases).overlap(bvh(items)),(name,"intersected the other ledger")
        stance=p(x,1.62,26.50)
        destination=p(x,high[1],z)
        direction=destination-stance
        hit,*_=obstacles.ray_cast(stance,direction.normalized(),direction.length-.009)
        assert hit is None,(name,game(hit))
        props.extend(items)
        bases.extend(items)
        spec.update(name=name,bearing=table.name,support_probes=[list(row) for row in support_result],
                    facing_from=game(stance),center=(x,table_y+.0005,z))
        heights[name]=spec
    ink=map_ink(bases[0],(13.19,25.59),.76)
    bpy.context.preferences.filepaths.save_version=0
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(out/"blackwater-shift-register-editable.blend"),compress=True)
    patch=out/"authored-register.glb"
    export(patch,[*props,ink])
    target=out/"candidate"
    target.mkdir(parents=True,exist_ok=True)
    glb=target/"blackwater-shift-register.glb"
    hcs=target/"blackwater-shift-register.hcs2"
    append(model,patch,glb,reuse_embedded_images=True)
    native=native_write(physics,hcs,set(),props,
                        open_components={o.name for o in props},mesh_records=contact_triangles)
    old=split_native(physics)
    assert split_native(hcs)[:len(old)]==old
    del identities[model.name],identities[physics.name]
    identities={glb.name:digest(glb),hcs.name:digest(hcs),**identities}
    (target/"source-hashes.tsv").write_text("".join(f"{name}\t{value}\n" for name,value in identities.items()),
                                           newline="\n",encoding="utf-8")
    combined,_=read(glb)
    assert len(combined["images"])<=64
    artifact=import_scene(glb)
    for name,faces in native:
        assert match_geometry([f for f,_ in faces],[f for f,_ in contact_triangles(artifact[name])]),name
    assert "Blackwater turbine load register printed pages" in artifact
    (out/"placements.json").write_text(json.dumps(dict(parent_glb=digest(model),parent_hcs2=digest(physics),
        original_collision_components=len(old),new_collision_triangles=sum(len(faces) for _,faces in native),
        total_embedded_images=len(combined["images"]),dressing=heights,overlay=identities),indent=2)+"\n",encoding="utf-8")
    print("PASS shift register and archive ledger, eighteen bearing rays and preserved native scene",flush=True)

main()
