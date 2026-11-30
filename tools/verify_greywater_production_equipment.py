"""Independent readback of signatures, material UVs and package/capture budgets."""
import argparse
import json, struct, sys
from hashlib import sha256
from pathlib import Path
import numpy as np
from PIL import Image

repo=Path(__file__).resolve().parents[1]
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument("--packet",type=Path,required=True)
parser.add_argument("--pilot",type=Path,help="Optional first signed GLB")
parser.add_argument("--captures",type=Path,help="Optional directory with parent, pilot and after folders")
args=parser.parse_args()
stage=args.captures
sys.path.insert(0,str(repo/"tools"))
from append_static_glb import read

base=repo/"development/levels/rebuild/greywater-site-finish-pass"
A=base/"greywater-review.glb"
B=args.packet/"greywater-review.glb"
ad,ab=read(A)
bd,bb=read(B)
assert bb[:len(ab)]==ab
old={"Greywater conveyor 01","Greywater can seamer 01"}
new={"Greywater conveyor refined 01","Greywater can seamer refined 01"}
texture_count=len(bd["images"])
assert texture_count<=64 and texture_count-len(ad["images"])==6
assert "extensionsRequired" not in bd

detail_materials={"name plate","line plate","left louvred hatch","right louvred hatch","painted bearing web"}
detail_bindings={}
for m in bd["materials"]:
    name=m.get("name","").removeprefix("Greywater production / ")
    if name in detail_materials:
        tex=m["pbrMetallicRoughness"]["baseColorTexture"]["index"]
        detail_bindings[name]=bd["textures"][tex]["source"]
assert detail_bindings.keys()==detail_materials and len(set(detail_bindings.values()))==1

def decoded_rgba(d,b,start):
    total=0
    for image in d["images"][start:]:
        view=d["bufferViews"][image["bufferView"]]
        offset=view.get("byteOffset",0)
        assert b[offset:offset+8]==b"\x89PNG\r\n\x1a\n",image
        w,h=struct.unpack_from(">II",b,offset+16)
        total+=w*h*4
    return total

def extract(d,b,i):
    a=d["accessors"][i]
    v=d["bufferViews"][a["bufferView"]]
    stride={"SCALAR":1,"VEC2":2,"VEC3":3}[a["type"]]
    fmt={5126:"<f4",5121:"u1",5123:"<u2",5125:"<u4"}[a["componentType"]]
    local_ofs=v.get("byteOffset",0)+a.get("byteOffset",0)
    return np.frombuffer(b,dtype=fmt,count=a["count"]*stride,offset=local_ofs).reshape((-1,stride))

def inspect(d,b,wanted,refined):
    found={}
    for n in d["nodes"]:
        if n.get("name") not in wanted:
            continue
        tris=0
        for q in d["meshes"][n["mesh"]]["primitives"]:
            i=extract(d,b,q["indices"]).reshape(-1,3)
            tris+=len(i)
            if not refined:
                continue
            v=extract(d,b,q["attributes"]["POSITION"])
            norm=extract(d,b,q["attributes"]["NORMAL"])
            uv=extract(d,b,q["attributes"]["TEXCOORD_0"])
            assert np.isfinite(v).all() and np.isfinite(norm).all() and np.isfinite(uv).all()
            assert (np.linalg.norm(norm,axis=1)>.98).all()
            area_twice=np.linalg.norm(np.cross(v[i[:,1]]-v[i[:,0]],v[i[:,2]]-v[i[:,0]]),axis=1)
            assert (area_twice>1e-12).all()
            material=d["materials"][q["material"]]
            if material["name"].endswith(("name plate","line plate")):
                world=v+np.asarray(n["translation"])
                first=uv[np.argmax(world[:,2])]
                last=uv[np.argmin(world[:,2])]
                assert abs(float(last[0]-first[0])+293/768)<.00001,(material["name"],first,last)
        found[n["name"]]=tris
    assert set(found)==wanted,(found,wanted)
    return found

def capture_table():
    rows=["view\tlocked_png_sha256\tpilot_png_sha256\tlight_png_sha256\tlocked_to_light_rgb_pixels\tpilot_to_light_rgb_pixels\tpilot_to_light_mean_abs_rgb"]
    for before in sorted((stage/"parent").glob("*.png")):
        after=stage/"after"/before.name
        pilot=stage/"pilot"/before.name
        aa=np.array(Image.open(before).convert("RGB"))
        bb=np.array(Image.open(after).convert("RGB"))
        cc=np.array(Image.open(pilot).convert("RGB"))
        changed=int(np.count_nonzero(np.any(aa!=bb,axis=2)))
        assert changed>0,before
        rows.append("\t".join([before.stem, sha256(before.read_bytes()).hexdigest(),
            sha256(pilot.read_bytes()).hexdigest(),sha256(after.read_bytes()).hexdigest(),str(changed),
            str(int(np.count_nonzero(np.any(cc!=bb,axis=2)))),
            f"{np.mean(np.abs(cc.astype(np.int16)-bb)):.4f}"]))
    return "\n".join(rows)+"\n"

summary={"before_machine_faces":inspect(ad,ab,old,False),"candidate_machine_faces":inspect(bd,bb,new,True),
    "before_glb_bytes":A.stat().st_size,"candidate_glb_bytes":B.stat().st_size,
    "before_embedded_images":len(ad["images"]),"candidate_embedded_images":texture_count,
    "detail_atlas_shared_materials":detail_bindings,
    "candidate_equipment_decoded_rgb_bytes_if_rgba":decoded_rgba(bd,bb,len(ad["images"]))}
if args.pilot:
    pd,pb=read(args.pilot)
    summary.update(pilot_machine_faces=inspect(pd,pb,new,False),pilot_glb_bytes=args.pilot.stat().st_size,
        pilot_embedded_images=len(pd["images"]),
        pilot_equipment_decoded_rgb_bytes_if_rgba=decoded_rgba(pd,pb,len(ad["images"])))
if stage:
    (stage/"gameplay-captures.tsv").write_text(capture_table(),encoding="utf-8",newline="\n")
print(json.dumps(summary),flush=True)
