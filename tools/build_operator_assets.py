#!/usr/bin/env python3
"""Original classic-arm 64x64 Minecraft skin UVs and matching pixel-art previews.
Requires Pillow only. No external skin downloads or copied game assets.
"""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
import random, base64, html
ROOT=Path(__file__).resolve().parents[1]
BASE=ROOT/'src/main/resources/assets/reapxr/textures'
SKINS=BASE/'entity/military'; PORTRAITS=BASE/'gui/military/operator'
for p in (SKINS,PORTRAITS): p.mkdir(parents=True,exist_ok=True)
# Name, uniform, armour, accent, skin tone, eyewear style (0 bare,1 goggles,2 visor,3 mask)
OPS=[
('Forestier','#536449','#303e2b','#a5b281','#c68f6b',0),('Désertique','#a78b63','#726044','#e1bf85','#a97150',1),('Urbain','#646c73','#363c43','#9baab8','#c18b71',2),('Arctique','#c0c9cd','#748b9a','#e4eef0','#d3a38b',1),('Sentinelle','#46534c','#232e2a','#bb9a5c','#885c43',2),('Éclaireur','#7a8255','#444e37','#b6c574','#d3a37d',0),('Spectre','#494954','#25262f','#8bb7bc','#b17c5c',3),('Vigie','#455c71','#273a4c','#8ec2df','#b77f5f',1),('Tempête','#54677a','#333c58','#c3cbdf','#d4a687',2),('Bastion','#7b6e59','#423d34','#b99a61','#916249',3),('Nomade','#876b50','#544035','#d1a878','#bc8666',0),('Ombre','#393d40','#202629','#788a83','#a46c52',3),('Saphir','#3b6383','#243b56','#79cced','#d5a182',2),('Cendre','#77736b','#494541','#d08a54','#9d694f',1),('Aurore','#52766c','#324d4a','#a7e0bb','#d8a884',2),('Obsidienne','#33333d','#1b2029','#a58ac1','#a36b54',3),('Titan','#575a50','#313931','#d6ba73','#c48c6a',2),('Phénix','#80524b','#492e32','#e9a365','#a87357',1),('Élite','#4b5b67','#292f39','#e1c98b','#c99170',3),('Légende','#49483e','#252927','#f3d37e','#b67d5e',2)]
def rgb(s):return tuple(bytes.fromhex(s.lstrip('#')))
def shade(c,v):return tuple(max(0,min(255,x+v)) for x in c)+(255,)
def uv(x,y,w,h,d):
    return {'top':(x+d,y,w,d),'bottom':(x+d+w,y,w,d),'right':(x,y+d,d,h),'front':(x+d,y+d,w,h),'left':(x+d+w,y+d,d,h),'back':(x+2*d+w,y+d,w,h)}
PARTS={'head':uv(0,0,8,8,8),'body':uv(16,16,8,12,4),'right_leg':uv(0,16,4,12,4),'right_arm':uv(40,16,4,12,4),'left_leg':uv(16,48,4,12,4),'left_arm':uv(32,48,4,12,4)}
def create(i,op):
    name,uniform,armor,accent,skin,style=op;u,a,k,s=map(rgb,(uniform,armor,accent,skin));rng=random.Random(74119+i)
    im=Image.new('RGBA',(64,64));d=ImageDraw.Draw(im)
    for part,faces in PARTS.items():
        for face,(x,y,w,h) in faces.items():
            c=(a if face!='front' else s) if part=='head' else u
            light={'top':16,'bottom':-21,'right':-10,'left':-3,'front':4,'back':-12}[face]
            for yy in range(h):
                for xx in range(w):
                    val=light+rng.choice((-8,-4,0,0,0,5,9));d.point((x+xx,y+yy),fill=shade(c,val))
            def rect(x0,y0,x1,y1,col):d.rectangle((x+x0,y+y0,x+x1,y+y1),fill=shade(col,light//2))
            if part=='head':
                if face=='front':
                    rect(0,0,7,1,a);rect(0,2,0,6,a);rect(7,2,7,6,a);rect(1,2,6,2,u)
                    if style==2:rect(1,3,6,4,(28,40,47));rect(2,3,5,3,k)
                    elif style in (1,3):
                        rect(1,3,6,4,a);rect(1,3,3,3,k);rect(5,3,6,3,k)
                    else:rect(2,4,2,4,(41,44,41));rect(5,4,5,4,(41,44,41))
                    if style==3:rect(1,5,6,7,a);rect(2,6,5,6,u)
                    else:rect(3,6,4,6,tuple(max(0,v-33) for v in s));rect(0,7,7,7,a)
                elif face in ('left','right'):
                    rect(0,0,w-1,2,u);rect(3,3,5,6,a);rect(4,4,4,4,k)
                elif face=='top':rect(2,1,5,6,u);rect(3,1,4,1,k)
                elif face=='back':rect(2,1,5,5,u);rect(3,6,4,6,k)
            elif face not in ('top','bottom'):
                if part=='body':
                    rect(0,0,w-1,8,a);rect(1,1,2,7,u);rect(5,1,6,7,u);rect(0,8,7,9,(39,40,36));rect(3,8,4,9,k)
                    if face=='front':
                        rect(1,4,2,6,a);rect(3,4,4,6,u);rect(5,4,6,6,a);rect(3,1,4,2,k)
                    if face=='back':rect(2,2,5,7,u);rect(3,3,4,3,k)
                elif 'arm' in part:
                    rect(0,0,3,2,a);rect(0,4,3,4,k);rect(1,5,2,7,a);rect(0,10,3,11,a)
                else:
                    rect(0,5,3,7,a);rect(0,9,3,11,(40,43,41));rect(1,5,2,5,u)
    return im
# Pixel-art front view assembled from exact skin faces; not a simulated 3D render.
# For consistent full-body proportions use 2x scale throughout instead of altering legs.
def preview(im,op):
    k=rgb(op[3]);out=Image.new('RGBA',(96,96));d=ImageDraw.Draw(out)
    for y in range(96):
        for x in range(96):
            glow=max(0,28-(abs(x-48)+abs(y-38))//3)
            d.point((x,y),fill=shade((19,22,25),glow))
    d.rounded_rectangle((1,1,94,94),radius=8,outline=shade(k,-20),width=2)
    d.ellipse((25,76,71,86),fill=(14,16,17,255));d.line((8,10,20,10),fill=shade(k,0),width=2);d.line((76,10,88,10),fill=shade(k,0),width=2)
    for part,(x,y) in {'head':(40,14),'body':(40,30),'right_arm':(32,30),'left_arm':(56,30),'right_leg':(40,54),'left_leg':(48,54)}.items():
        fx,fy,w,h=PARTS[part]['front'];out.alpha_composite(im.crop((fx,fy,fx+w,fy+h)).resize((w*2,h*2),Image.Resampling.NEAREST),(x,y))
    return out
cards=[]
for i,op in enumerate(OPS,1):
    key=f'operator_{i:03d}';skin=create(i,op);skin.save(SKINS/(key+'.png'),optimize=True);p=preview(skin,op);p.save(PORTRAITS/(key+'.png'),optimize=True)
    enc=base64.b64encode((PORTRAITS/(key+'.png')).read_bytes()).decode();cards.append(f'<article><img src="data:image/png;base64,{enc}" alt=""><strong>{html.escape(op[0])}</strong><small>{key}</small></article>')
page='''<!doctype html><html lang="fr"><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><title>REAPXR — Opérateurs</title><style>*{box-sizing:border-box}body{margin:0;background:#17191b;color:#eee;font:16px system-ui;padding:32px}main{max-width:1100px;margin:auto}h1{color:#d5b879;font-size:30px}p,small{color:#aab0b5}section{display:grid;grid-template-columns:repeat(auto-fit,minmax(150px,1fr));gap:12px}article{display:grid;justify-items:center;gap:8px;padding:12px;background:#24272b;border:1px solid #45484d;border-radius:12px}img{width:128px;height:128px;image-rendering:pixelated}small{font-size:11px}</style><main><h1>REAPXR / OPÉRATEURS</h1><p>20 textures originales 64×64, modèle classique. Aperçus 2D issus des skins ; pas une capture Minecraft.</p><section>'''+''.join(cards)+'</section></main></html>'
(ROOT/'ui-preview/operators.html').write_text(page,encoding='utf-8')
# Control sheet for actual visual inspection.
board=Image.new('RGB',(800,480),'#17191b');draw=ImageDraw.Draw(board)
for i,op in enumerate(OPS):
    x=(i%5)*160;y=(i//5)*120;im=Image.open(PORTRAITS/f'operator_{i+1:03d}.png');board.paste(im,(x+32,y),im);draw.text((x+12,y+98),f'{i+1:02d} {op[0]}',fill='#d5b879')
board.save(ROOT/'ui-preview/operator-sheet.png')
print('20 skins and 20 portraits generated')
