"""Paint differentiable, model-specific production finishes for both test machines."""
import argparse
from pathlib import Path
import json
from PIL import Image, ImageDraw, ImageFilter, ImageFont
import numpy as np

parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument("--output",type=Path,required=True)
parser.add_argument("--fonts",type=Path,default=Path("C:/Windows/Fonts"))
args=parser.parse_args()
out=args.output.resolve()
out.mkdir(parents=True,exist_ok=True)
size=256
rng=np.random.default_rng(17004)
y,x=np.indices((size,size))
base_noise=rng.normal(0,1,(size,size))
long_wear=4*np.sin((y/size)*np.pi*12+.5*np.sin(x/size*np.pi*8))
brushing=rng.normal(0,1,(size,1))*1.8
pitting=(base_noise<-2.15)*21
cones=np.maximum(0,.58+.3*np.sin(x/size*np.pi*4+long_wear*.12)
                  +.3*np.sin(y/size*np.pi*4))**3
def tile(name,color,detail):
    b=np.clip(np.asarray(color)[None,None,:]+detail[...,None],0,255).astype(np.uint8)
    Image.fromarray(b,mode="RGB").save(out/(name+".png"), optimize=True)
cells=rng.uniform(32,220,(24,24)).astype(np.uint8)
oxidation=np.asarray(Image.fromarray(cells).resize((size,size),Image.Resampling.BICUBIC)
                     .filter(ImageFilter.GaussianBlur(5)),dtype=float)-126
tile("enamel",(64,93,97),1.3*base_noise+.08*oxidation-pitting*.38)
tile("casting",(89,101,105),2.6*base_noise-pitting*.50+.075*oxidation)
tile("steel",(130,139,144),1.4*base_noise+brushing*1.8+.08*oxidation-pitting*.36)
tile("iron",(55,61,58),3.6*base_noise-11*cones)
tile("tin",(179,153,102),2*base_noise+brushing*2+long_wear*.62-12*cones)
font_dir=args.fonts
def marker(subtitle):
    image=Image.new("RGB",(512,150),(195,177,133))
    d=ImageDraw.Draw(image)
    d.rounded_rectangle((2,2,509,146),radius=18,outline=(77,68,58),width=6)
    d.rounded_rectangle((13,13,498,137),radius=10,outline=(120,105,79),width=2)
    d.text((256,48),"GREYWATER",font=ImageFont.truetype(str(font_dir/"arialbd.ttf"),58),
        fill=(37,51,48),anchor="mm")
    d.text((256,111),subtitle,font=ImageFont.truetype(str(font_dir/"arial.ttf"),34),
        fill=(68,68,55),anchor="mm")
    for u in (28,484):
        d.ellipse((u-6,67,u+6,79),fill=(71,79,76))
        d.line((u-4,73,u+4,73),fill=(131,134,111),width=1)
    return image

regions={
    "badge":(6,6,294,90),
    "conv_badge":(312,6,294,90),
    "hatch_left":(615,6,66,90),
    "hatch_right":(690,6,72,90),
    "rail_web":(6,112,756,74),
}
atlas=Image.new("RGB",(768,192),(54,76,77))

def material_region(name,substrate):
    _,_,w,h=regions[name]
    with Image.open(out/(substrate+".png")) as image:
        return image.resize((w,h),Image.Resampling.BICUBIC).convert("RGB")

def pack(name,image):
    x,y,w,h=regions[name]
    image=image.resize((w,h),Image.Resampling.LANCZOS)
    pixels=np.asarray(image)
    # Extend actual edge colors into gutters so bilinear filtering stays in the island.
    extended=np.pad(pixels,((4,4),(4,4),(0,0)),mode="edge")
    atlas.paste(Image.fromarray(extended),(x-4,y-4))

pack("badge",marker("NO. 02   DOUBLE SEAM"))
pack("conv_badge",marker("PACK LINE   DISCHARGE"))
rail=material_region("rail_web","enamel")
d=ImageDraw.Draw(rail)
for i in range(23):
    u=round((40.913+.134*i-40.84)/(43.96-40.84)*(rail.width-1))
    v=round((.893-.856)/(.893-.805)*(rail.height-1))
    # Turned dark cap with a slight oxidized seat and edge pick-up.
    d.ellipse((u-6,v-19,u+6,v+19),fill=(64,76,72))
    d.ellipse((u-5,v-15,u+5,v+15),fill=(39,48,50))
    d.arc((u-4,v-13,u+4,v+13),190,320,fill=(118,141,144),width=2)
    d.line((u-1,v-9,u+2,v+7),fill=(54,66,68),width=2)
pack("rail_web",rail)

for index,name in enumerate(("hatch_left","hatch_right")):
    hatch=material_region(name,"casting")
    d=ImageDraw.Draw(hatch)
    for i in range(3):
        y=72-i*22
        x=13+index
        end=hatch.width-13
        d.rounded_rectangle((x,y-3,end,y+4),radius=3,fill=(47,62,64))
        d.line((x+3,y-4,end-2,y-4),fill=(124,150,150),width=2)
        d.line((x+2,y-1,end-1,y-1),fill=(70,106,110),width=2)
    pack(name,hatch)
atlas.save(out/"equipment-detail-atlas.png",optimize=True)
(out/"atlas-layout.json").write_text(json.dumps({"size":atlas.size,"regions":regions})+"\n",encoding="utf-8")
