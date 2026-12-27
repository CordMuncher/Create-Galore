#!/usr/bin/env python3
"""One picture out of several folders of rig pictures: a row per scene, a column per folder, names on them.

    python3 daylite/tools/sheet.py OUT.jpg WIDTH DIR[,DIR...] [SCENE ...]"""
import pathlib, sys
from PIL import Image, ImageDraw, ImageFont

out, width, dirs, scenes = sys.argv[1], int(sys.argv[2]), [pathlib.Path(d) for d in sys.argv[3].split(",")], sys.argv[4:]
scenes = scenes or sorted({p.stem for d in dirs for p in d.glob("*.png")})
high = width * 9 // 16
sheet = Image.new("RGB", (width * len(dirs), high * len(scenes)))
draw = ImageDraw.Draw(sheet)
font = ImageFont.load_default(16)
for y, scene in enumerate(scenes):
    for x, d in enumerate(dirs):
        path = d / (scene + ".png")
        if path.exists():
            sheet.paste(Image.open(path).convert("RGB").resize((width, high), Image.LANCZOS), (x * width, y * high))
        draw.text((x * width + 6, y * high + 4), f"{d.name} {scene}", fill="white", stroke_width=2, stroke_fill="black", font=font)
sheet.save(out, quality=88)
