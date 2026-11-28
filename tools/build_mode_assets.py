#!/usr/bin/env python3
"""Crop the original AI-generated four-panel artwork into the existing Minecraft GUI assets.
Pillow required only for rebuilding resources. Keep 840x200 and stable IDs.
"""
from pathlib import Path
from PIL import Image, ImageOps
root = Path(__file__).resolve().parents[1]
source = Image.open(root/'tools/art/mode-atlas.png').convert('RGB')
if source.size != (1254, 1254):
    raise ValueError('Unexpected atlas geometry')
# Measured panel bounds, inset to avoid the dark dividing lines.
rows = [('zombies', 3, 310), ('royale', 314, 621), ('domination', 625, 932), ('deathmatch', 936, 1251)]
out = root/'src/main/resources/assets/reapxr/textures/gui/military/mode'
for name, y0, y1 in rows:
    crop = source.crop((3, y0, 1251, y1))
    image = ImageOps.fit(crop, (840, 200), method=Image.Resampling.LANCZOS)
    # Indexed PNG saves considerable space while retaining the illustration detail.
    image.quantize(colors=256, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.FLOYDSTEINBERG).save(out/(name+'.png'), optimize=True)
    print(name, (out/(name+'.png')).stat().st_size)
