#!/usr/bin/env python3
"""Rasterise the existing design-study SVGs and build lightweight UI card backgrounds.
Requires node and cairosvg. No network. Generated PNGs are committed resources.
"""
from pathlib import Path
import subprocess, json, cairosvg
root=Path(__file__).resolve().parents[1]
out=root/'src/main/resources/assets/reapxr/textures/gui/military'
html=(root/'ui-preview/identite.html').read_text()
scenes=html.split('const scenes=',1)[1].split('const modes=',1)[0]
fn=html.split('function emblem(',1)[1].split('for(let l=1;',1)[0]
js='const scenes='+scenes+'\nfunction emblem('+fn+'\nconsole.log(JSON.stringify({scenes,rank:Array.from({length:55},(_,i)=>emblem(i+1)),prestige:Array.from({length:11},(_,i)=>emblem(1,i+1))}));'
data=json.loads(subprocess.check_output(['node','-e',js],text=True))
def raster(name,svg,w,h):
    path=out/(name+'.png');path.parent.mkdir(parents=True,exist_ok=True)
    if 'xmlns=' not in svg:svg=svg.replace('<svg','<svg xmlns="http://www.w3.org/2000/svg"',1)
    cairosvg.svg2png(bytestring=svg.encode(),write_to=str(path),output_width=w,output_height=h)
# Mode panoramas are now generated separately by build_mode_assets.py.
for i,svg in enumerate(data['rank'],1):raster(f'rank/grade_{i:02}',svg,100,114)
for i,svg in enumerate(data['prestige'],1):raster('rank/master' if i==11 else f'rank/prestige_{i:02}',svg,100,114)
# Text-free geometric card background, 10 themes x 5 metal finishes. Not operator skins.
colors=['#8c5449','#557f9d','#77907a','#9a8265','#5c8c88','#8a7353','#a28e4b','#8b668a','#677d95','#935e61']
metals=['#a77852','#b9c3cf','#d5b879','#c0d8d8','#e6d3ff']
icons=['M-20 0H20M0 -20V20','M-18 17V-18H16L8 -6H-18','M0 -22L19 -13V8L0 23L-19 8V-13Z','M-19 0H19M0 -19V19M-13 -13L13 13M13 -13L-13 13','M-20 0H20M0 -20V20M-9 -9H9V9H-9Z','M-19 -13H19V15H-19Z M-19 -13L0 0L19 -13','M-18 -14H18L10 6H-10Z M0 6V20M-12 20H12','M-21 17L-8 -3L0 8L16 -19L21 17Z','M-18 -18H18V18H-18Z M-12 0L-3 10L13 -12','M0 -22L6 -6L22 0L6 6L0 22L-6 6L-22 0L-6 -6Z']
for i in range(50):
    t=i%10;k=i//10;c=colors[t];m=metals[k]
    lines=''.join(f'<path d="M{x} 0l-95 96" stroke="{c}" stroke-width="2" opacity=".22"/>' for x in range(100,480,22))
    marks=''.join(f'<rect x="{24+j*12}" y="74" width="8" height="5" rx="1" fill="{m}"/>' for j in range(k+1))
    svg=f'''<svg viewBox="0 0 384 96"><defs><linearGradient id="bg"><stop stop-color="#17191b"/><stop offset="1" stop-color="{c}"/></linearGradient></defs><rect width="384" height="96" rx="9" fill="url(#bg)"/>{lines}<path d="M214 0H384V96H145Z" fill="#17191b" opacity=".58"/><rect x="2" y="2" width="380" height="92" rx="8" fill="none" stroke="{m}" stroke-width="2"/><circle cx="315" cy="48" r="32" fill="#24272b" stroke="{m}" stroke-width="2"/><g transform="translate(315 48)" fill="none" stroke="{m}" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><path d="{icons[t]}"/></g><path d="M24 24H150M24 29H100" stroke="{m}" opacity=".8"/>{marks}</svg>'''
    raster(f'card/calling_card_{i+1:03}',svg,384,96)
print(f'{len(list(out.rglob("*.png")))} PNGs, {sum(p.stat().st_size for p in out.rglob("*.png"))} bytes')
