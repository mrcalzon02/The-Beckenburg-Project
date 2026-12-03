"""Build the Greywater refuse pilot on the exact signed equipment scene."""
import argparse
from hashlib import sha256
from pathlib import Path
from math import cos, hypot, pi, sin
import json
import sys

import bpy
from mathutils import Vector

root=Path(__file__).resolve().parents[1]
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument("--output",type=Path,required=True)
out=parser.parse_args(sys.argv[sys.argv.index("--")+1:]).output.resolve()
out.mkdir(parents=True,exist_ok=True)
base=root/"development/levels/rebuild/greywater-production-equipment-pass"
sys.path.insert(0,str(root/"tools"))
from append_static_glb import append, read
from build_academy_lecture_furnishings import contact_triangles, route_points
from build_circulation_construction import native_write
from build_college_grounds import import_scene
from build_prison_sally_gate import export
from compose_room_terrain import split_native
from verify_college_services import bvh, match_geometry

atlas=json.loads((out/"atlas-layout.json").read_bytes())
digest=lambda path: sha256(path.read_bytes()).hexdigest()

def p(x,y,z):
    return Vector((x,-z,y))

def world(v):
    return v.x,v.z,-v.y

def uv(role,u,v,layout):
    x,y,w,h=layout["regions"][role]
    W,H=layout["size"]
    return (x+.5+u*(w-1))/W,1-(y+.5+(1-v)*(h-1))/H

def material(loose=False):
    name="Greywater loose reject tin / compact albedo" if loose else "Greywater refuse and wash return / shared albedo"
    image="greywater-loose-tin-albedo.png" if loose else "greywater-refuse-albedo.png"
    m=bpy.data.materials.new(name)
    m.use_nodes=True
    s=m.node_tree.nodes.get("Principled BSDF")
    s.inputs["Metallic"].default_value=.24
    s.inputs["Roughness"].default_value=.68
    t=m.node_tree.nodes.new("ShaderNodeTexImage")
    t.image=bpy.data.images.load(str(out/image),check_existing=True)
    t.extension="EXTEND"
    m.node_tree.links.new(t.outputs["Color"],s.inputs["Base Color"])
    return m

def mesh(name,vertices,patches,mat,layout=atlas):
    """Each patch carries its atlas region and local footprint UVs."""
    m=bpy.data.meshes.new(name)
    m.from_pydata(vertices,[],[patch[0] for patch in patches])
    m.update()
    assert not m.validate(),name
    o=bpy.data.objects.new(name,m)
    bpy.context.collection.objects.link(o)
    o.data.materials.append(mat)
    layer=m.uv_layers.new(name="Refuse atlas")
    for face,(_,role,st,smooth) in zip(m.polygons,patches,strict=True):
        face.use_smooth=smooth
        for index,(u,v) in zip(face.loop_indices,st,strict=True):
            layer.data[index].uv=uv(role,u,v,layout)
    return o

def circular(name,pos,profile,roles,mat,segments=12,sideways=False,layout=atlas):
    x,y,z=pos
    vertices=[]
    for radius,height in profile:
        for i in range(segments):
            angle=2*pi*i/segments
            a,b=radius*cos(angle),radius*sin(angle)
            vertices.append(p(x+height,y+.05+b,z+a) if sideways else p(x+a,y+height,z+b))
    n=segments
    patches=[]
    for j,role in enumerate(roles):
        for i in range(n):
            k=(i+1)%n
            a,b=j*n,(j+1)*n
            indices=(a+i,b+i,b+k,a+k)
            if role=="tin":
                local=[(i/n,0),(i/n,1),((i+1)/n,1),((i+1)/n,0)]
            elif role in {"pail","inside"}:
                local=[(i/n,0),(i/n,1),((i+1)/n,1),((i+1)/n,0)]
            else:
                local=[((cos(2*pi*k/n)+1)/2,(sin(2*pi*k/n)+1)/2) for k in (i,i,k,k)]
            patches.append((indices,role,local,role in {"tin","pail","inside"}))
    for j,role,reverse in [(0,"lid",False),(len(profile)-1,"tub floor",True)]:
        ids=[j*n+i for i in range(n)]
        if reverse:
            ids.reverse()
        st=[((cos(2*pi*(i%n)/n)+1)/2,(sin(2*pi*(i%n)/n)+1)/2) for i in ids]
        patches.append((ids,role,st,False))
    return mesh(name,vertices,patches,mat,layout)

def tin(name,pos,mat,sideways=False,layout=atlas):
    shape=[(.012,0),(.046,0),(.05,.004),(.046,.010),(.045,.079),(.05,.083),
           (.050,.088),(.046,.090),(.041,.087),(.041,.014),(.012,.012)]
    o=circular(name,pos,shape,["lid","lid","lid","tin","lid","lid","lid","lid","inside","tub floor"],
               mat,segments=12,sideways=sideways,layout=layout)
    o["source_asset"]="level_blockout_cannery_can_seamer"
    return o

def rectangle(w,d):
    a,b=w/2,d/2
    c=.052
    return [(-a+c,-b),(a-c,-b),(a,-b+c),(a,b-c),(a-c,b),(-a+c,b),(-a,b-c),(-a,-b+c)]

def tub(name,x,y,z,mat,label=None,height=.27,w=.84,d=.63):
    rings=[(w-.13,d-.12,0),(w-.12,d-.11,.027),(w,d,height-.036),
           (w+.04,d+.04,height-.026),(w+.04,d+.04,height),(w-.025,d-.025,height),
           (w-.041,d-.041,height-.035),(w-.17,d-.15,.038)]
    verts=[p(x+a,y+t,z+b) for width,depth,t in rings for a,b in rectangle(width,depth)]
    faces=[]
    for j in range(len(rings)-1):
        for i in range(8):
            a=i; b=(i+1)%8
            region=("painted tub" if j<=3 else "inside")
            color=[(0,0),(0,1),(1,1),(1,0)]
            if j==1 and i==4 and label:
                region=label
                color=[(1,0),(1,1),(0,1),(0,0)]
            faces.append(((8*j+a,8*(j+1)+a,8*(j+1)+b,8*j+b),region,color,False))
    for index,reverse in [(0,False),(len(rings)-1,True)]:
        ids=[8*index+i for i in range(8)]
        if reverse:
            ids.reverse()
        corners=rectangle(rings[index][0],rings[index][1])
        st=[(.5+corners[i%8][0]/w,.5+corners[i%8][1]/d) for i in ids]
        faces.append((ids,"tub floor",st,False))
    o=mesh(name,verts,faces,mat)
    o["source_family"]="level_blockout_wharf_open_fish_crates / wet handling"
    return o

def foot(name,x,y,z,w,d,height,mat):
    # Flat load-bearing shim between a tub's basal flange and the lower rim.
    verts=[p(x+a,y+t,z+b) for t in (0,height)
           for a,b in [(-w/2,-d/2),(w/2,-d/2),(w/2,d/2),(-w/2,d/2)]]
    faces=[(0,1,2,3),(4,7,6,5),(0,4,5,1),(1,5,6,2),(2,6,7,3),(3,7,4,0)]
    return mesh(name,verts,[(face,"painted tub",[(0,0),(0,1),(1,1),(1,0)],False) for face in faces],mat)

def residue(name,x,y,z,w,d,mat,phase):
    from math import tau
    pts=[p(x,y+.019,z)]
    for i in range(15):
        angle=tau*i/15
        radius=.94+.06*sin(phase+angle*5)
        pts.append(p(x+w*.5*cos(angle)*radius,y,z+d*.5*sin(angle)*radius))
    patches=[]
    for i in range(15):
        ids=(0,1+(i+1)%15,1+i)
        local=[((pts[k].x-x)/w,(-pts[k].y-z)/d) for k in ids]
        coords=[(.5+a,.5+b) if phase<1 else (.57+.76*b,.45-.73*a) for a,b in local]
        patches.append((ids,"residue",coords,True))
    return mesh(name,pts,patches,mat)

def aabb(o):
    a=[world(o.matrix_world@v.co) for v in o.data.vertices]
    vals=list(zip(*a))
    return tuple(min(v) for v in vals),tuple(max(v) for v in vals)

def sole_points(o):
    coords=[o.matrix_world@v.co for v in o.data.vertices]
    base_y=min(v.z for v in coords)
    return [v for v in coords if abs(v.z-base_y)<.0001]

def assure_support(o,under,tol=.0006):
    mesh=bvh(under)
    points=sole_points(o)
    for q in points:
        hit,*_=mesh.ray_cast(q+Vector((0,0,.006)),Vector((0,0,-1)),.014)
        assert hit is not None and abs(hit.z-q.z)<tol,(o.name,world(q),None if hit is None else world(hit))
    return len(points)

def join(name,parts,origin):
    bpy.ops.object.select_all(action="DESELECT")
    for obj in parts:
        obj.select_set(True)
    bpy.context.view_layer.objects.active=parts[0]
    bpy.ops.object.join()
    bpy.context.scene.cursor.location=p(*origin)
    bpy.ops.object.origin_set(type="ORIGIN_CURSOR")
    o=bpy.context.object
    o.name=name
    o["authoring_role"]="Greywater refuse and work staging"
    return o

def main():
    signatures=dict(row.split("\t") for row in (base/"source-hashes.tsv").read_text(encoding="utf-8").splitlines())
    for name in ("greywater-review.glb","greywater-review.hcs2","runtime-input.tsv","door-schedule.tsv","routes.tsv"):
        if digest(base/name)!=signatures[name]:
            raise ValueError(f"Greywater equipment source differs: {name}")
    objects=import_scene(base/"greywater-review.glb")
    orig,old_binary=read(base/"greywater-review.glb")
    assert len(orig["images"])==63
    previous=split_native(base/"greywater-review.hcs2")
    assert any(name=="Greywater can seamer refined 01" for name,_,_ in previous)
    parent=bvh(list(objects.values()))
    mat=material()
    supports={}
    roots=[]

    x,z=41.82,47.27
    bucket=circular("Reject bucket", (x,0,z),[(.023,0),(.17,0),(.181,.015),(.247,.327),(.255,.345),
        (.253,.365),(.226,.365),(.221,.346),(.158,.042),(.023,.042)],
        ["lid","pail","pail","pail","pail","lid","inside","inside","tub floor"],mat,segments=16)
    bucket["source_family"]="level_trace_leak_bucket"
    scraps=[tin(f"Contained rusty tin {i}",(x+u,.042,z+v),mat)
        for i,(u,v) in enumerate(((-.076,-.056),(.064,-.044),(.014,.08)))]
    floor_cans=[tin("Sideways reject tin",(41.37,0,47.44),mat,sideways=True),
                tin("Bent-shoulder floor reject tin",(41.63,0,47.71),mat)]
    for o in scraps:
        supports[o.name]=assure_support(o,[bucket])
    roots.append(("Greywater dry reject bucket and tins",[bucket,*scraps,*floor_cans],(x,0,z),[bucket,*floor_cans]))

    x,z=22.285,45.43
    pans=[]
    for i in range(3):
        y=.31*i
        o=tub(f"Rinsed return tub {i+1}",x,y,z,mat,"wash label" if i==2 else None,height=.27,w=.84,d=.63)
        if i:
            feet=[foot(f"Load-bearing stack cleat {i}-{side}",x+a,y-.04,z+.320,.23,.023,.043,mat)
                for side,a in enumerate((-.215,.215))]
            feet += [foot(f"Load-bearing stack rear cleat {i}-{side}",x+a,y-.04,z-.320,.23,.023,.043,mat)
                for side,a in enumerate((-.215,.215))]
            for support in feet:
                supports[support.name]=assure_support(support,[pans[0]])
            # Foot edges are tied into the tapered lower shell with horizontal ties.
            bridges=[foot(f"Stack tie {i}-{side}",x,y-.002,z+zz,.53,.24,.026,mat)
                for side,zz in enumerate((-.203,.203))]
            pans=[o,*feet,*bridges,*pans]
        else:
            pans=[o]
    roots.append(("Greywater stacked rinsed return tubs",pans,(x,0,z),[pans[-1]]))

    cold=[]
    for i,(x,z,w,d,h) in enumerate(((59.90,29.20,.88,.65,.35),(61.06,29.23,.83,.61,.28))):
        box=tub(f"Contained fish scrap pan {i+1}",x,0,z,mat,"receiving label" if i==0 else None,height=h,w=w,d=d)
        layer=residue(f"Old scaled scrap and salt crust {i+1}",x,.038,z,w-.235,d-.204,mat,.5+i*2)
        supports[layer.name]=assure_support(layer,[box])
        cold.extend([box,layer])
    roots.append(("Greywater receiving residue pans",cold,(60.5,0,29.2),cold[::2]))

    selected=[]
    fitted={}
    for name,parts,origin,ground in roots:
        for obj in ground:
            points=sole_points(obj)
            for q in points:
                hit,*_=parent.ray_cast(q+Vector((0,0,.006)),Vector((0,0,-1)),.014)
                assert hit is not None and abs(hit.z-q.z)<.0004,(obj.name,world(q),hit)
            supports[obj.name]=len(points)
        footprint=[supports[o.name] for o in ground]
        group=join(name,parts,origin)
        selected.append(group)
        fitted[name]={"boundaries":aabb(group),"ground_supports":footprint}

    ports=[(41.79,.894,45.335,0),(41.85,.894,46.63,1.14)]
    stage_names={o.name for o in selected}
    extras=bvh(selected)
    backing=objects["Greywater can seamer refined 01"]
    seamer=bvh([backing])
    loose=[]
    for i,(x,y,z,yaw) in enumerate(ports):
        radius=.05
        for a,b in ((0,0),(.042,0),(-.042,0),(0,.042),(0,-.042)):
            support,*_=seamer.ray_cast(p(x+a,y+.045,z+b),p(0,-1,0),.07)
            assert support is not None and abs(support.z-y)<.0001,(x,y,z,world(support))
        stance=p(40.3,1.62,z)
        direction=p(x,y+.054,z)-stance
        impact,*_=parent.ray_cast(stance,direction.normalized(),direction.length-.025)
        assert impact is None,(x,y,z,impact)
        new_hit,*_=extras.ray_cast(stance,direction.normalized(),direction.length-.025)
        assert new_hit is None,(x,y,z,new_hit)
        loose.append(dict(socket=f"GREYWATER_SEAMER_REJECT_TIN_{'AB'[i]}",owner=4,support=backing.name,
            pose=(x,y,z,yaw),west_player_feet=(40.3,0,z),probe_count=5))
    route_lines=(base/"routes.tsv").read_text(encoding="utf-8").splitlines()
    paths={r.split("\t")[0]:[tuple(map(float,s.split(",")))[::2] for s in r.split("\t")[1:]] for r in route_lines}
    paths["washbasin approach"]=[(16,50),(19.4,47.8),(20.6,46.24)]
    for name,receipt in fitted.items():
        low,high=receipt["boundaries"]
        gap,route=min((hypot(max(low[0]-x,0,x-high[0]),max(low[2]-z,0,z-high[2])),key)
                     for key,x,z in route_points(paths))
        assert gap>.5,(name,gap,route)
        receipt.update(route=route,route_clearance_m=gap)

    bpy.context.preferences.filepaths.save_version=0
    bpy.ops.file.pack_all()
    bpy.ops.wm.save_as_mainfile(filepath=str(out/"greywater-refuse-editable.blend"),compress=True)
    packet=out/"candidate"
    packet.mkdir(exist_ok=True)
    payload=out/"refuse-static.glb"
    export(payload,selected)
    standalone=tin("Greywater loose rusted reject tin",(0,0,0),material(loose=True),layout=atlas["loose_tin"])
    export(packet/"level_loose_fish_tin_worn.glb",[standalone])
    bpy.data.objects.remove(standalone,do_unlink=True)
    static=packet/"greywater-review.glb"
    hcs=packet/"greywater-review.hcs2"
    append(base/static.name,payload,static)
    written=native_write(base/hcs.name,hcs,set(),selected,open_components=stage_names,mesh_records=contact_triangles)
    assert split_native(hcs)[:len(previous)]==previous
    _,_,runtime=(base/"runtime-input.tsv").read_bytes().partition(b"\n")
    rows=[f"LOOSE\t{item['socket']}\t4\tFISH_TIN\t{item['support']}\t"+"\t".join(map(str,item["pose"])) for item in loose]
    (packet/"runtime-input.tsv").write_bytes(f"SOURCE\t{digest(static)}\t{digest(hcs)}\n".encode()+runtime
        +("\n".join(rows)+"\n").encode())
    for name in ("door-schedule.tsv","routes.tsv"):
        (packet/name).write_bytes((base/name).read_bytes())

    d,b=read(static)
    assert len(d["images"])==64 and b[:len(old_binary)]==old_binary
    artifact=import_scene(static)
    for name,faces in written:
        current=artifact[name]
        assert match_geometry([f for f,_ in faces],[f for f,_ in contact_triangles(current)]),name
        fitted[name]["triangles"]=len(faces)
        others=[o for k,o in artifact.items() if k not in stage_names and k not in objects_excluded
                and max((o.matrix_world@Vector(v)).z for v in o.bound_box)>.00002]
        assert not bvh(others).overlap(bvh([current])),name
    single=next(iter(import_scene(packet/"level_loose_fish_tin_worn.glb").values()))
    minimum,maximum=aabb(single)
    assert all(abs(a-b)<1e-6 for a,b in zip((*minimum,*maximum),(-.05,0,-.05,.05,.09,.05),strict=True))
    (out/"proof.json").write_text(json.dumps(dict(support_vertex_counts=supports,fitted=fitted,loose=loose,
        inherited_collision_components=len(previous),embedded_images=len(d["images"]),loose_bounds=(minimum,maximum),
        parent_glb=digest(base/static.name),parent_hcs2=digest(base/hcs.name),
        sha256={f.name:digest(f) for f in packet.iterdir() if f.is_file()}),indent=2)+"\n",encoding="utf-8")
    print("PASS refuse fit, standalone dimensions, footprint supports and exact native collider readback",flush=True)

objects_excluded={"WLD-13 saved ground","Bayed shell Floor wash","Bayed shell Floor processing",
    "Cannery continuous processing ground floor","Bayed shell Floor cold","Floor wash","Floor processing","Floor cold"}
main()
