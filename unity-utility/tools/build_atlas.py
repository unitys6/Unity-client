#!/usr/bin/env python3
"""Builds Unity Utility's signed-distance-field font atlas.

    python3 build_atlas.py <geist-sans dir> <geist-mono dir> <lucide font dir> <resources dir>

The first two are the `files` folders of the npm packages @fontsource/geist-sans and
@fontsource/geist-mono (SIL OFL 1.1), the third is the `font` folder of lucide-static (ISC).
Needs pillow, numpy, scipy, fonttools and brotli. Only run it to change glyphs: the result is committed.
"""
import json, sys, io, glob, os
import numpy as np
from PIL import Image, ImageDraw, ImageFont
from scipy.ndimage import distance_transform_edt
from fontTools.ttLib import TTFont

EM, SPREAD, SS, WIDTH = 44, 6, 6, 2048
TEXT = [chr(c) for c in [*range(32, 127), *range(160, 256)]] + list("–—‘’“”•…→←↑↓×·−≈≤≥ŁłŃńŚśŹźŻżĄąĆćĘęŠšŽžČčĞğİıŞş")
ICONS = """swords footprints eye globe user wrench compass activity settings search star moon x check chevron-right
chevron-down chevron-left keyboard rotate-ccw map radar flask-conical layout-dashboard image map-pin bell info
triangle-alert circle-check circle-x play pause square trash-2 copy pencil plus minus download upload save folder
palette layers gem mountain pickaxe users user-search shield shield-check clock history crosshair target gauge box
move maximize-2 sliders-horizontal refresh-cw zap wifi heart package camera lock lock-open file-text grid-3x3 skull
navigation route scan-search volume-2 type arrow-up-right git-compare list cpu eye-off tag house chart-column
aperture arrow-down arrow-up arrow-down-up arrow-left-right backpack beaker binoculars blocks bomb boxes calendar-clock chart-line
chart-spline circle-dot circle-gauge clipboard-list clock-3 cloud cloud-moon cloud-rain cloud-snow coins door-open droplet droplets
drumstick expand feather file-clock file-json flag flame focus frame ghost grip-vertical hammer hand hard-drive hourglass
hexagon id-card joystick key-round land-plot lightbulb link list-checks list-filter list-ordered loader locate-fixed magnet mail
map-pinned megaphone memory-stick message-square monitor mouse mouse-pointer-click move-3d network orbit panel-left panel-top
party-popper percent person-standing pin power radio radio-tower ratio ruler satellite-dish scan scan-eye scan-line send server
shapes shield-half shirt shovel signal sparkle sparkles sprout square-dashed square-stack sun sun-medium sunrise sword table tent
terminal timer timer-reset tornado tree-pine umbrella unplug user-round users-round vibrate wand-sparkles waves waypoints wind
worm zoom-in heart-pulse move-diagonal scaling pentagon triangle ellipsis arrow-left arrow-right snowflake cookie telescope glasses
circle-plus circle-minus circle-dashed audio-lines disc-3 bug snail rabbit turtle egg stethoscope ear anchor atom git-branch
paw-print leaf video rotate-3d volume-x bell-off copy-plus arrow-down-left arrow-up-down bed shrub file-down file-up scan-text contrast badge-info sunset
sun-moon grid-2x2 rotate-cw music armchair repeat circle-help frown crown cat bird drama
rocket tractor brick-wall box-select warehouse factory""".split()


def ttf(path):
    font = TTFont(path)
    font.flavor = None
    out = io.BytesIO()
    font.save(out)
    return out.getvalue(), font


def pick(folder, weight):
    return sorted(glob.glob(os.path.join(folder, f"*latin-{weight}-normal.woff2")), key=len)[0]


def sdf(font, ch):
    """The glyph's distance field at EM pixels per em, and its box relative to the pen (em units, y down from the baseline)."""
    x0, y0, x1, y1 = font.getbbox(ch, anchor="ls")
    if x1 <= x0 or y1 <= y0:
        return None
    pad = SPREAD * SS
    x0, y0 = (x0 // SS) * SS - pad, (y0 // SS) * SS - pad
    w, h = -(-(x1 + pad - x0) // SS) * SS, -(-(y1 + pad - y0) // SS) * SS
    big = Image.new("L", (w, h))
    ImageDraw.Draw(big).text((-x0, -y0), ch, font=font, fill=255, anchor="ls")
    ink = np.asarray(big) > 127
    distance = distance_transform_edt(ink) - distance_transform_edt(~ink)
    small = distance.reshape(h // SS, SS, w // SS, SS).mean(axis=(1, 3)) / SS
    field = np.clip(small / SPREAD * 0.5 + 0.5, 0, 1)
    scale = 1.0 / (EM * SS)
    return Image.fromarray((field * 255).round().astype("uint8")), (x0 * scale, y0 * scale, (x0 + w) * scale, (y0 + h) * scale)


def main():
    sans, mono, lucide, out = sys.argv[1:5]
    faces = {"regular": (pick(sans, 400), TEXT), "semibold": (pick(sans, 600), TEXT), "mono": (pick(mono, 500), TEXT)}
    info = json.load(open(os.path.join(lucide, "info.json")))
    icon_chars = {name: chr(int(info[name]["encodedCode"].lstrip("\\"), 16)) for name in ICONS}
    faces["icons"] = (os.path.join(lucide, "lucide.ttf"), list(icon_chars.values()))
    tiles, meta = [], {"em": EM, "spread": SPREAD, "faces": {}, "icons": {n: ord(c) for n, c in icon_chars.items()}}
    for face, (path, chars) in faces.items():
        data, tt = ttf(path)
        cmap, font = tt.getBestCmap(), ImageFont.truetype(io.BytesIO(data), EM * SS)
        glyphs = {}
        for ch in chars:
            if ord(ch) not in cmap:
                continue
            advance = tt["hmtx"][cmap[ord(ch)]][0] / tt["head"].unitsPerEm
            glyphs[str(ord(ch))] = entry = [round(advance, 5)]
            drawn = sdf(font, ch)
            if drawn:
                entry += [round(v, 5) for v in drawn[1]]
                tiles.append((drawn[0], entry))
        cap = getattr(tt["OS/2"], "sCapHeight", 0) / tt["head"].unitsPerEm
        meta["faces"][face] = {"cap": round(cap, 4), "glyphs": glyphs}
    tiles.sort(key=lambda t: -t[0].height)
    x = y = row = 0
    places = []
    for image, entry in tiles:
        if x + image.width > WIDTH:
            x, y, row = 0, y + row + 1, 0
        places.append((image, entry, x, y))
        x, row = x + image.width + 1, max(row, image.height)
    height = -(-(y + row) // 64) * 64
    # Red carries the field; the rest is opaque so the PNG loads the same everywhere.
    atlas = Image.new("L", (WIDTH, height))
    for image, entry, px, py in places:
        atlas.paste(image, (px, py))
        entry += [round(px / WIDTH, 6), round(py / height, 6), round((px + image.width) / WIDTH, 6), round((py + image.height) / height, 6)]
    atlas.save(os.path.join(out, "textures/font/atlas.png"), optimize=True)
    json.dump(meta, open(os.path.join(out, "atlas/glyphs.json"), "w"), separators=(",", ":"))
    print("atlas", atlas.size, "glyphs", len(tiles))


main()
