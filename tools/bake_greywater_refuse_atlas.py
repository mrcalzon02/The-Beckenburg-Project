"""Bake the shared Greywater rust, enamel, labels and contained residue atlas."""
import argparse
from pathlib import Path
import json
from PIL import Image, ImageDraw, ImageFont, ImageFilter
import numpy as np

parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument("--output",type=Path,required=True)
parser.add_argument("--fonts",type=Path,default=Path("C:/Windows/Fonts"))
args=parser.parse_args()
out=args.output.resolve()
out.mkdir(parents=True,exist_ok=True)
rng=np.random.default_rng(51190)
regions={
    "tin":(8,8,238,124),"lid":(262,8,126,124),"pail":(404,8,172,124),"painted tub":(592,8,168,124),
    "wash label":(8,150,208,86),"receiving label":(232,150,226,86),
    "inside":(474,150,286,86),"residue":(8,254,464,250),"tub floor":(488,254,272,250)
}
atlas=Image.new("RGB",(768,512),(62,71,66))
FONT=args.fonts

def grain(w,h,color,contrast,pits=0):
    broad=rng.normal(127,40,(max(3,h//17),max(3,w//17))).clip(0,255).astype("uint8")
    tone=np.asarray(Image.fromarray(broad).resize((w,h),Image.Resampling.BICUBIC).filter(ImageFilter.GaussianBlur(2)),
        dtype=float)-127
    fine=rng.normal(0,1,(h,w))
    level=contrast*tone+3*fine-pits*(fine<-1.86)
    return Image.fromarray(np.clip(np.asarray(color)[None,None,:]+level[:,:,None],0,255).astype("uint8"))

def tile(name,color,contrast=.34,pits=4):
    _,_,w,h=regions[name]
    return grain(w,h,color,contrast,pits)

def place(name,im):
    x,y,w,h=regions[name]
    assert im.size==(w,h)
    patch=np.pad(np.asarray(im),((4,4),(4,4),(0,0)),mode="edge")
    atlas.paste(Image.fromarray(patch),(x-4,y-4))

def blend_rust(im,base=(120,61,35),value=.59):
    w,h=im.size
    ox=grain(w,h,base,.51,11)
    grid=rng.normal(126,27,(8,15)).clip(0,255).astype("uint8")
    mask=np.asarray(Image.fromarray(grid).resize((w,h),Image.Resampling.BICUBIC),dtype=float)
    edge=np.maximum(0,.27-np.minimum(np.arange(h),np.arange(h)[::-1])/h)[:,None]
    alpha=np.clip((mask-103)*.85+edge*160,0,96)*value/96
    result=np.asarray(im,dtype=float)*(1-alpha[:,:,None])+np.asarray(ox,dtype=float)*alpha[:,:,None]
    return Image.fromarray(result.astype("uint8"))

im=blend_rust(tile("tin",(121,101,76),.39,9),value=.91)
d=ImageDraw.Draw(im)
d.rectangle((0,28,237,96),fill=(111,79,47))
d.rectangle((0,34,237,90),fill=(125,94,57))
for x in (0,120,237):
    d.line((x,1,x,122),fill=(124,96,64),width=1)
font=ImageFont.truetype(str(FONT/"arialbd.ttf"),23)
d.text((119,54),"GREYWATER",font=font,fill=(161,145,105),anchor="mm")
d.text((119,78),"PACKING   04",font=ImageFont.truetype(str(FONT/"arial.ttf"),14),fill=(88,71,47),anchor="mm")
im=blend_rust(im,base=(106,47,26),value=.67)
place("tin",im)
place("lid",blend_rust(tile("lid",(107,102,84),.31,12),value=.83))
place("pail",blend_rust(tile("pail",(98,105,89),.37,7),value=.53))
im=tile("painted tub",(98,122,112),.24,10)
d=ImageDraw.Draw(im)
for y in (12,106):
    d.line((0,y,167,y),fill=(120,140,123),width=2)
for i in range(44):
    x=int(rng.integers(2,166))
    y=int(rng.integers(3,119))
    d.line((x,y,x+int(rng.integers(1,10)),y+int(rng.integers(-2,3))),fill=(93,97,80),width=1)
place("painted tub",blend_rust(im,base=(84,70,47),value=.37))
place("inside",blend_rust(tile("inside",(82,89,69),.34,8),base=(96,74,44),value=.49))
place("tub floor",blend_rust(tile("tub floor",(69,77,57),.47,9),base=(78,63,37),value=.58))

for key,line,serial in (("wash label","WASH RETURN","BAY 02"),
                        ("receiving label","FISH SCRAP","HOLD / 03")):
    im=blend_rust(tile(key,(94,112,91),.29,8),base=(99,83,49),value=.47)
    d=ImageDraw.Draw(im)
    w,h=im.size
    d.rounded_rectangle((7,8,w-7,h-8),radius=10,outline=(145,143,102),width=1)
    d.text((w/2,33),line,font=ImageFont.truetype(str(FONT/"arialbd.ttf"),26),fill=(167,161,116),anchor="mm")
    d.text((w/2,63),serial,font=ImageFont.truetype(str(FONT/"arial.ttf"),17),fill=(130,132,94),anchor="mm")
    im=blend_rust(im,base=(92,79,61),value=.38)
    place(key,im)

# Salt crust and flaky, silvery scraps sit inside the receiving pans.
im=tile("residue",(74,71,49),.49,8)
d=ImageDraw.Draw(im)
w,h=im.size
for k in range(390):
    a=int(rng.integers(4,w-7))
    b=int(rng.integers(3,h-6))
    width=int(rng.integers(2,9))
    height=int(rng.integers(1,5))
    v=int(rng.integers(40,133))
    d.polygon([(a,b),(a+width,b-2),(a+width//2+1,b+height+1),(a+2,b+height)],
        fill=(v,min(148,v+5),max(26,v-11)))
for k in range(12):
    a=int(rng.integers(30,w-60))
    b=int(rng.integers(21,h-25))
    side=int(rng.choice((-1,1)))
    l=int(rng.integers(20,51))
    d.polygon([(a,b),(a+side*(l-4),b-5),(a+side*l,b),(a+side*(l-2),b+3),(a+side*12,b+5)],
        fill=(110,117,102),outline=(88,97,83))
    d.line((a+side*3,b+1,a+side*(l-3),b),fill=(139,147,129),width=1)
place("residue",im)

atlas.save(out/"greywater-refuse-albedo.png",optimize=True)

# Keep the four original tin patches and their edge padding at source resolution.
# The moveable tin does not need to upload the surfaces used by the fixed bins.
tin_atlas=Image.new("RGB",(660,258),(62,71,66))
tin_regions={}
for name,tx,ty in (("tub floor",4,4),("tin",284,4),("lid",530,4),("inside",284,136)):
    x,y,w,h=regions[name]
    tin_regions[name]=(tx,ty,w,h)
    assert tx+w+4<=tin_atlas.width and ty+h+4<=tin_atlas.height
    tin_atlas.paste(atlas.crop((x-4,y-4,x+w+4,y+h+4)),(tx-4,ty-4))
tin_atlas.save(out/"greywater-loose-tin-albedo.png",optimize=True)
(out/"atlas-layout.json").write_text(json.dumps({"size":atlas.size,"regions":regions,
    "loose_tin":{"size":tin_atlas.size,"regions":tin_regions}})+"\n",encoding="utf-8")
