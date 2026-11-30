"""Original worn shift card art on the two measured source-book pages."""
import argparse
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont, ImageFilter
import numpy as np

parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument("--output",type=Path,required=True)
parser.add_argument("--fonts",type=Path,default=Path("C:/Windows/Fonts"))
args=parser.parse_args()
out=args.output.resolve()
out.mkdir(parents=True,exist_ok=True)
font_root=args.fonts
rng=np.random.default_rng(901091)
w,h=512,256
a=rng.normal(128,27,(8,16)).clip(0,255).astype(np.uint8)
patch=np.asarray(Image.fromarray(a).resize((w,h),Image.Resampling.BICUBIC).filter(ImageFilter.GaussianBlur(3)),
                 dtype=float)-128
edge=np.clip(np.abs(np.arange(w)-w/2)-185,0,65)
shade=.52*patch-.18*edge[None,:]+rng.normal(0,2.3,(h,w))
im=Image.fromarray((np.clip(np.array([150,137,101])[None,None,:]+shade[:,:,None],0,255)).astype(np.uint8))
d=ImageDraw.Draw(im)
serif=ImageFont.truetype(str(font_root/"times.ttf"),15)
bold=ImageFont.truetype(str(font_root/"timesbd.ttf"),23)
notes=ImageFont.truetype(str(font_root/"segoeuii.ttf"),15)
blue=(53,72,74)
line=(114,118,89)
for left,title,subtitle in ((0,"BLACKWATER","TURBINE LOAD REGISTER"),(256,"WATCH LOG","3 NOV / NIGHT SHIFT")):
    d.rectangle((left+12,13,left+244,241),outline=(125,119,88))
    d.text((left+128,31),title,font=bold,fill=blue,anchor="mm")
    d.text((left+128,58),subtitle,font=serif,fill=blue,anchor="mm")
    for y in range(81,231,22):
        d.line((left+22,y,left+233,y),fill=line)
for x in (66,122,180):
    d.line((x,81,x,227),fill=line)
for x,text in ((28,"HOUR"),(74,"GATE"),(131,"kW"),(185,"SIGN")):
    d.text((x,83),text,font=serif,fill=blue)
for y,values in ((110,("21:00","42","1,940","HK")),(132,("22:00","42","1,930","HK")),
                 (154,("23:00","39","1,810","RS")),(176,("00:00","44","2,015","RS")),
                 (198,("01:00","41","1,940","RS"))):
    for x,value in zip((28,74,131,187),values):
        d.text((x,y-5),value,font=notes,fill=(59,75,83))
for y,note in ((107,"Gate No. 2 travels freely"),(129,"Check west return gauge"),
               (151,"Slight rattle after 23:00"),(173,"Duty lamp oil topped up"),(195,"R.S. / south watch")):
    d.text((282,y),note,font=notes,fill=(59,75,83))
im.save(out/"blackwater-shift-register.png",optimize=True)
