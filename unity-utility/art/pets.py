#!/usr/bin/env python3
"""The home-made pets: their boxes and what's painted on them.

Writes a shape (json) and a texture (png) for each into the resources, and with --look a picture of all of them:
    python3 unity-utility/art/pets.py [--look out.png]

Lengths are Minecraft's sixteenths of a block, y goes down, the ground is at 24 and the front looks to -z, as in the
game's own models. Two dots of paint to a sixteenth.
"""
import json, math, pathlib, sys
import numpy as np
from PIL import Image

OUT = pathlib.Path(__file__).resolve().parents[1] / "src/main/resources/assets/unityutility"
FACES = ("right", "front", "left", "back", "up", "down")
DOTS = 2


class Model:
    def __init__(self, name, wide=128, high=64, clear=False, dots=DOTS):
        self.clear, self.dots = clear, dots
        self.name, self.wide, self.high, self.parts, self.boxes = name, wide, high, {}, []

    def part(self, name, pivot, parent=None, turn=(0, 0, 0)):
        self.parts[name] = dict(name=name, parent=parent, pivot=list(pivot), turn=[round(math.radians(t), 4) for t in turn], boxes=[])
        return self

    def box(self, part, at, size, paint, glow=None):
        self.boxes.append(dict(part=part, at=at, size=size, paint=paint, glow=glow))
        return self

    def finish(self):
        """Finds room on the texture for every box and paints it."""
        rng = np.random.default_rng(sum(map(ord, self.name)))
        tex = np.zeros((self.high * self.dots, self.wide * self.dots, 4), np.float32)
        glow = np.zeros_like(tex)
        x = y = row = 0
        for b in sorted(self.boxes, key=lambda b: -(b["size"][1] + b["size"][2])):
            w, h, d = b["size"]
            need_w, need_h = math.ceil(2 * (w + d)), math.ceil(h + d)
            if x + need_w > self.wide:
                x, y, row = 0, y + row, 0
            if y + need_h > self.high:
                raise SystemExit(f"{self.name}: the texture is too small")
            b["uv"] = (x, y)
            for face, (u, v, fw, fh) in rects(w, h, d).items():
                u0, v0, pw, ph = [round(n * self.dots) for n in (x + u, y + v, fw, fh)]
                if pw == 0 or ph == 0:
                    continue
                tex[v0:v0 + ph, u0:u0 + pw] = b["paint"](face, pw, ph, rng)
                if b["glow"]:
                    glow[v0:v0 + ph, u0:u0 + pw] = b["glow"](face, pw, ph, rng)
            x += need_w
            row = max(row, need_h)
        for b in self.boxes:
            self.parts[b["part"]]["boxes"].append([*b["at"], *b["size"], *b["uv"]])
        self.tex, self.glow = tex, glow if glow.any() else None
        return self

    def write(self):
        (OUT / "pets").mkdir(parents=True, exist_ok=True)
        (OUT / "textures/pet").mkdir(parents=True, exist_ok=True)
        lines = ",\n".join("    " + json.dumps({k: v for k, v in p.items() if v is not None and v != [0, 0, 0] or k == "pivot"}) for p in self.parts.values())
        (OUT / f"pets/{self.name}.json").write_text(f'{{\n  "wide": {self.wide}, "high": {self.high}, "clear": {json.dumps(self.clear)},\n  "parts": [\n{lines}\n  ]\n}}\n')
        image(self.tex).save(OUT / f"textures/pet/{self.name}.png", optimize=True)
        if self.glow is not None:
            image(self.glow).save(OUT / f"textures/pet/{self.name}_glow.png", optimize=True)


def rects(w, h, d):
    return dict(right=(0, d, d, h), front=(d, d, w, h), left=(d + w, d, d, h), back=(2 * d + w, d, w, h), up=(d, 0, w, d), down=(d + w, 0, w, d))


def image(a):
    return Image.fromarray(np.clip(a, 0, 255).astype(np.uint8), "RGBA")


# ---------------------------------------------------------------- paint

def rgba(c, w, h):
    a = np.empty((h, w, 4), np.float32)
    a[:] = (*c, 255) if len(c) == 3 else c
    return a


def shade(a, k):
    a[..., :3] *= k[..., None] if isinstance(k, np.ndarray) else k
    return a


LIGHT = dict(up=1.08, down=0.72, front=1.0, back=0.96, right=0.93, left=0.93)


def plain(c, rough=0.04, edge=0.90):
    """One colour with a little life in it, darker toward the edges."""
    def paint(face, w, h, rng):
        k = LIGHT[face] * (1 + rng.normal(0, rough, (h, w)))
        if edge < 1 and w > 3 and h > 3:
            k[0] *= edge; k[-1] *= edge; k[:, 0] *= edge; k[:, -1] *= edge
        return shade(rgba(c, w, h), k)
    return paint


def wood(c, rings=True):
    """Bark-less wood: grain from top to bottom, a few knots, and rings where it's cut."""
    def paint(face, w, h, rng):
        a = rgba(c, w, h)
        yy, xx = np.mgrid[0:h, 0:w]
        if face in ("up", "down") and rings:
            r = np.hypot(xx - (w - 1) / 2, yy - (h - 1) / 2)
            return shade(a, LIGHT[face] * (1.10 + 0.13 * np.cos(r * 1.9) + rng.normal(0, 0.02, (h, w))) * np.where(r > min(w, h) / 2 + 0.6, 0.82, 1))
        grain = np.repeat(rng.normal(0, 0.075, (1, w)), h, 0) + np.repeat(rng.normal(0, 0.05, (h // 5 + 1, w)), 5, 0)[:h] + rng.normal(0, 0.02, (h, w))
        k = LIGHT[face] * (1 + grain)
        for _ in range(w * h // 160):
            kx, ky = rng.integers(1, max(2, w - 1)), rng.integers(2, max(3, h - 2))
            r = np.hypot((xx - kx) * 1.2, (yy - ky) * 0.7)
            k *= np.where(r < 0.9, 0.66, np.where(r < 1.9, 0.86, 1))
        return shade(a, k)
    return paint


def over(base, *drawings):
    """Drawings on top of a paint: (face, rows of letters, colours, x, y); x and y in dots, None for the middle."""
    def paint(face, w, h, rng):
        a = base(face, w, h, rng)
        for on, rows, colours, x, y in drawings:
            if face not in (on if isinstance(on, tuple) else (on,)):
                continue
            x0 = (w - len(rows[0])) // 2 if x is None else x if x >= 0 else w + x
            y0 = (h - len(rows)) // 2 if y is None else y if y >= 0 else h + y
            for j, r in enumerate(rows):
                for i, ch in enumerate(r):
                    if ch in colours and 0 <= y0 + j < h and 0 <= x0 + i < w:
                        c = colours[ch]
                        a[y0 + j, x0 + i] = (*c, 255) if len(c) == 3 else c
        return a
    return paint


def halves(top, bottom, at, soft=2):
    """One colour above and another below, as on a shark."""
    def paint(face, w, h, rng):
        if face == "up":
            return top(face, w, h, rng)
        if face == "down":
            return bottom(face, w, h, rng)
        a, b = top(face, w, h, rng), bottom(face, w, h, rng)
        line = at * h + rng.integers(0, soft, w)
        return np.where((np.arange(h)[:, None] < line[None])[..., None], a, b)
    return paint


def only(face_wanted, *drawings):
    return over(lambda face, w, h, rng: rgba((0, 0, 0, 0), w, h), *[(face_wanted, *d) for d in drawings])


WHITE, BLACK = (250, 250, 248), (22, 20, 24)

# ---------------------------------------------------------------- who they are


def tung():
    m = Model("tung_tung_tung_sahur")
    tan, dark, bat = (186, 132, 78), (104, 66, 36), (150, 96, 50)
    w = wood(tan)
    m.part("body", (0, 17, 0)).part("right_leg", (-2.2, 17, 0)).part("left_leg", (2.2, 17, 0))
    m.part("right_arm", (-5, -10.5, 0), "body", (-14, 0, 12)).part("left_arm", (5, -10.5, 0), "body", (0, 0, -6))
    m.part("right_brow", (-1.9, -17.2, -4.6), "body", (0, 0, 14)).part("left_brow", (1.9, -17.2, -4.6), "body", (0, 0, -14))
    m.part("bat", (-0.2, 9.2, -0.4), "right_arm", (96, 0, 0))
    smile = ["d..............d", ".dd..........dd.", "..rrddddddddrr..", "...rrrrrrrrrr...", ".....llllll....."]
    lips = dict(d=(70, 36, 22), r=(150, 74, 54), l=(120, 80, 48))
    m.box("body", (-4.5, -20, -3.5), (9, 20, 7), w)
    m.box("body", (-3.5, -20, -4.5), (7, 20, 9), over(w, ("front", [r[1:15] for r in smile], lips, None, 24)))
    eye = ["dwwwwd", "wwwwww", "wbbbww", "wbhbww", "wbbbww", "dwwwwd"]
    ink = dict(w=WHITE, b=BLACK, h=(255, 255, 255), d=(214, 206, 196))
    white = plain(WHITE, 0.01, 0.93)
    m.box("body", (-3.3, -16.4, -5.4), (3, 3, 1), over(white, ("front", [r[::-1] for r in eye], ink, 0, 0)))
    m.box("body", (0.3, -16.4, -5.4), (3, 3, 1), over(white, ("front", eye, ink, 0, 0)))
    m.box("right_brow", (-1.5, -0.5, -0.8), (3, 1, 1), plain(dark))
    m.box("left_brow", (-1.5, -0.5, -0.8), (3, 1, 1), plain(dark))
    m.box("body", (-0.75, -14.5, -6.5), (1.5, 5, 2), wood((172, 118, 68), False))
    limb = wood((172, 120, 70), False)
    for side, x in (("right", -1), ("left", 1)):
        m.box(side + "_leg", (-1, 0, -1), (2, 6, 2), limb).box(side + "_leg", (-1.5, 5.5, -3), (3, 1.5, 4.5), limb)
        m.box(side + "_arm", (-0.75, 0, -0.75), (1.5, 8, 1.5), limb).box(side + "_arm", (-1.25, 7.5, -1.25), (2.5, 2.5, 2.5), limb)
    m.box("bat", (-0.5, -3, -0.5), (1, 6, 1), wood((96, 60, 34), False)).box("bat", (-1, -9, -1), (2, 6, 2), wood(bat)).box("bat", (-1.5, -14, -1.5), (3, 6, 3), wood(bat))
    m.box("bat", (-1, 2.5, -1), (2, 1, 2), plain((70, 42, 24)))
    return m


def tralalero():
    m = Model("tralalero_tralala")
    back, belly = plain((92, 112, 138), 0.05), plain((226, 230, 232), 0.03)
    skin = halves(back, belly, 0.58)
    m.part("body", (0, 14, 0)).part("head", (0, -1, -7), "body").part("jaw", (0, 1.6, 0.5), "head", (8, 0, 0)).part("tail", (0, -1, 6), "body", (8, 0, 0)).part("fin", (0, -5, 0), "body", (-28, 0, 0))
    m.part("tail_end", (0, 0, 6), "tail")
    m.part("right_fin", (-4, 1, -3), "body", (0, 20, 28)).part("left_fin", (4, 1, -3), "body", (0, -20, -28))
    m.part("right_leg", (-2.3, 16, -3)).part("left_leg", (2.3, 16, -3)).part("back_leg", (0, 16, 5))
    gills = ["g.g.g", "g.g.g", "g.g.g", ".g.g."]
    m.box("body", (-4, -5, -7), (8, 9, 13), over(skin, (("right",), gills, dict(g=(52, 64, 82)), 19, 6), (("left",), gills, dict(g=(52, 64, 82)), 2, 6)))
    m.box("body", (-3, -6, -6), (6, 11, 11), skin)
    eye = ["dbbd", "bbhb", "bbbb", "dbbd"]
    ink = dict(b=BLACK, h=WHITE, d=(60, 74, 94))
    m.box("head", (-3.5, -3.5, -5), (7, 5, 5), over(halves(back, belly, 0.72), ("right", eye, ink, 3, 2), ("left", eye, ink, 3, 2)))
    m.box("head", (-2.5, -3, -9), (5, 4, 4), over(halves(back, belly, 0.72), ("front", ["n....n"], dict(n=(40, 50, 64)), None, 3)))
    teeth = ["wwwwwwwwwwwwwwww", "w.w.w.w.w.w.w.w."]
    white = dict(w=(255, 255, 255))
    m.box("head", (-2.5, 1, -8.8), (5, 1, 8), only(("front", "right", "left"), (teeth, white, 0, 0)))
    m.box("jaw", (-2.5, 0, -8), (5, 1.5, 8), over(belly, ("up", ["r" * 10] * 16, dict(r=(176, 72, 78)), 0, 0)))
    m.box("tail", (-2.5, -3, -0.5), (5, 6, 7), skin).box("tail_end", (-1.5, -2, 0), (3, 4, 4), skin)
    m.box("tail_end", (-0.5, -8, 2), (1, 7, 4), back).box("tail_end", (-0.5, 1, 2), (1, 5, 3), back)
    m.box("fin", (-0.5, -6, -2), (1, 6, 4), back)
    m.box("right_fin", (-6, -0.5, -1.5), (6, 1, 3.5), back).box("left_fin", (0, -0.5, -1.5), (6, 1, 3.5), back)
    blue = plain((38, 104, 214), 0.03)
    side = ["....ww....", "..wwww....", "wwww......"]
    shoe = over(blue, (("right", "left"), side, dict(w=(238, 244, 252)), 1, 1), ("up", ["....ww....", "....ww....", "....ww...."], dict(w=WHITE), None, 3))
    for leg in ("right_leg", "left_leg", "back_leg"):
        m.box(leg, (-1, 0, -1), (2, 5, 2), plain((112, 132, 156))).box(leg, (-1.5, 3.5, -1.5), (3, 1.5, 3), plain((30, 84, 180)))
        m.box(leg, (-1.5, 5, -3.5), (3, 2, 5), shoe).box(leg, (-1.75, 7, -3.75), (3.5, 1, 5.5), plain((244, 246, 248), 0.01))
    return m


def cappuccina():
    m = Model("ballerina_cappuccina")
    skin, pink, cup = plain((238, 196, 170), 0.02), (244, 158, 190), plain((246, 242, 236), 0.015)
    m.part("body", (0, 14, 0)).part("head", (0, -6.5, 0), "body").part("tutu", (0, -0.6, 0), "body")
    m.part("right_arm", (-2.4, -5.4, 0), "body", (0, 0, 122)).part("left_arm", (2.4, -5.4, 0), "body", (0, 0, -122))
    m.part("right_leg", (-1, 14, 0)).part("left_leg", (1, 14, 0))
    bodice = over(plain(pink, 0.02), ("front", ["w......w", ".w....w.", "..wwww..", "...ww..."], dict(w=(255, 214, 230)), None, 1))
    m.box("body", (-2, -6, -1.25), (4, 6, 2.5), bodice).box("body", (-1, -7, -1), (2, 1, 2), skin)
    frill = lambda c: over(plain(c, 0.05, 0.86), (("up", "down"), [".".join("w" * 8)] * 1, dict(w=(255, 226, 238)), None, None))
    m.box("tutu", (-5, -0.5, -3), (10, 1, 6), frill(pink)).box("tutu", (-3, -0.45, -5), (6, 0.9, 10), frill(pink)).box("tutu", (-4, 0.4, -4), (8, 0.8, 8), frill((250, 184, 208)))
    eyes = ["bbb....bbb", "bhb....bhb", "bbb....bbb", "bbb....bbb", ".b......b.", "pp......pp", "...m..m...", "....mm...."]
    ink = dict(b=(46, 30, 30), h=WHITE, p=(246, 170, 176), m=(190, 74, 84))
    m.box("head", (-4, -7, -3.5), (8, 7, 7), over(cup, ("front", eyes, ink, None, 4)))
    m.box("head", (-3.5, -7, -4), (7, 7, 8), over(cup, ("front", eyes, ink, None, 4), ("up", ["c" * 14] * 16, dict(c=(150, 96, 58)), 0, 0)))
    latte = ["cccccccccccccc", "ccbbbbbbbbbbcc", "cbbwwbbbbwwbbc", "cbwwwwbbwwwwbc", "cbwwwwwwwwwwbc", "cbbwwwwwwwwbbc", "cbbbwwwwwwbbbc", "ccbbbwwwwbbbcc", "ccbbbbwwbbbbcc", "cccccccccccccc"]
    foam = over(plain((150, 96, 58), 0.03), ("up", latte, dict(c=(118, 70, 40), b=(176, 118, 72), w=(250, 238, 220)), None, None))
    m.box("head", (-4.5, -8, -4.5), (9, 1, 9), cup).box("head", (-3.5, -8.3, -3.5), (7, 0.5, 7), foam)
    m.box("head", (-6.5, -6, -0.75), (2.5, 1, 1.5), cup).box("head", (-7, -5.5, -0.75), (1, 3.5, 1.5), cup).box("head", (-6.5, -2.5, -0.75), (2.5, 1, 1.5), cup)
    m.box("right_arm", (-0.6, 0, -0.6), (1.2, 7, 1.2), skin).box("left_arm", (-0.6, 0, -0.6), (1.2, 7, 1.2), skin)
    for leg in ("right_leg", "left_leg"):
        ribbon = over(plain((250, 226, 226), 0.02), (("front", "back", "left", "right"), ["pp", "..", "pp"], dict(p=pink), None, 12))
        m.box(leg, (-0.75, 0, -0.75), (1.5, 9, 1.5), ribbon).box(leg, (-0.9, 8.5, -1.9), (1.8, 1.5, 3), plain((236, 120, 162)))
    return m


def capybara():
    m = Model("capybara")
    fur = lambda c: plain(c, 0.09, 0.93)
    brown = fur((146, 100, 62))
    m.part("body", (0, 15, 0)).part("head", (0, -3.5, -6), "body").part("orange", (0, -3.2, -1.6), "head")
    for n, x, z in (("right_leg", -2.6, -4.5), ("left_leg", 2.6, -4.5), ("right_back_leg", -2.6, 4.5), ("left_back_leg", 2.6, 4.5)):
        m.part(n, (x, 18, z)).box(n, (-1.25, 0, -1.25), (2.5, 5, 2.5), fur((112, 76, 48))).box(n, (-1.25, 5, -1.75), (2.5, 1, 3), fur((78, 54, 38)))
    m.box("body", (-4, -5, -6.5), (8, 9, 13), brown).box("body", (-3.5, -5.6, -5.5), (7, 10.2, 11.5), brown)
    lid = ["dddd", "bbbb", "bhbb"]
    m.box("head", (-2.5, -3.2, -6.5), (5, 6, 7.5), over(brown, ("right", lid, dict(d=(88, 58, 36), b=BLACK, h=WHITE), 7, 2), ("left", lid, dict(d=(88, 58, 36), b=BLACK, h=WHITE), 4, 2)))
    snout = ["..........", ".nn....nn.", "..........", "....dd....", "..dd..dd..", ".........."]
    m.box("head", (-2.25, -2.2, -8.5), (4.5, 4.8, 2.5), over(fur((104, 70, 46)), ("front", snout, dict(n=(30, 22, 20), d=(56, 38, 28)), None, 1)))
    m.box("head", (-2.9, -4.2, -0.8), (1.5, 1.5, 1), fur((96, 64, 42))).box("head", (1.4, -4.2, -0.8), (1.5, 1.5, 1), fur((96, 64, 42)))
    peel = plain((250, 146, 28), 0.05, 0.92)
    m.box("orange", (-1.5, -3, -1.5), (3, 3, 3), peel).box("orange", (-1, -3.3, -1), (2, 0.5, 2), peel)
    m.box("orange", (-0.25, -4, -0.25), (0.5, 1, 0.5), plain((92, 66, 34))).box("orange", (0.1, -4.2, -0.9), (2, 0.5, 1.5), plain((84, 168, 60)))
    return m


def robot():
    m = Model("robot")
    shell, trim, dark = plain((228, 233, 240), 0.012, 0.88), plain((74, 116, 255), 0.02), plain((52, 58, 74), 0.03)
    m.part("body", (0, 18, 0)).part("head", (0, -6.6, 0), "body").part("aerial", (0, -7, 0), "head")
    m.part("right_arm", (-4.4, -5, 0), "body", (0, 0, 8)).part("left_arm", (4.4, -5, 0), "body", (0, 0, -8)).part("right_leg", (-2, 18, 0)).part("left_leg", (2, 18, 0))
    lamp = ["tt.tt", "tt.tt"]
    m.box("body", (-3.5, -6, -2.5), (7, 6, 5), over(shell, ("front", ["dddddddd", "d.d.d.dd", "dddddddd"], dict(d=(52, 58, 74)), None, 5)), only("front", (["g.r.y"], dict(g=(90, 255, 160), r=(255, 96, 110), y=(255, 214, 90)), 5, 6)))
    m.box("body", (-1, -7, -1), (2, 1, 2), dark)
    m.box("head", (-4.5, -6.5, -3.5), (9, 6.5, 7), shell)
    screen = ["cc......cc", "cc......cc", "cc......cc", "..........", "..c....c..", "...cccc..."]
    ink = dict(c=(96, 236, 255))
    m.box("head", (-3.75, -5.75, -4), (7.5, 5, 1), over(plain((16, 20, 34), 0.02, 1), ("front", screen, ink, None, 2)), only("front", (screen, ink, None, 2)))
    m.box("head", (-5.25, -4.5, -1.25), (1, 2.5, 2.5), trim).box("head", (4.25, -4.5, -1.25), (1, 2.5, 2.5), trim)
    red = lambda face, w, h, rng: rgba((255, 86, 104), w, h)
    m.box("aerial", (-0.25, -2.5, -0.25), (0.5, 3, 0.5), dark).box("aerial", (-0.75, -4, -0.75), (1.5, 1.5, 1.5), red, red)
    for s in ("right", "left"):
        m.box(s + "_arm", (-0.75, 0, -0.75), (1.5, 4, 1.5), dark).box(s + "_arm", (-1.1, 3.5, -1.1), (2.2, 2, 2.2), trim)
        m.box(s + "_leg", (-0.9, 0, -0.9), (1.8, 4, 1.8), dark).box(s + "_leg", (-1.5, 4, -2.25), (3, 2, 4), trim)
    return m


def ghost():
    m = Model("ghost", clear=True)
    def sheet(face, w, h, rng):
        a = rgba((236, 242, 255, 205), w, h)
        fall = np.linspace(1.0, 0.86, h)[:, None, None] if face not in ("up", "down") else 1
        a[..., :3] *= (LIGHT[face] * 0.5 + 0.5) * fall
        if face not in ("up", "down"):
            a[..., 3] = np.linspace(225, 170, h)[:, None]
        return a
    face = ["bbb....bbb", "bhb....bhb", "bbb....bbb", "bbb....bbb", ".b......b.", "pp..mm..pp", "pp..mm..pp"]
    ink = dict(b=(14, 16, 36), h=WHITE, p=(255, 150, 184), m=(14, 16, 36))
    # It shines a little, so that it's a ghost at night and no grey sheet by day.
    shine = lambda face, w, h, rng: rgba((226, 236, 255, 150), w, h)
    m.part("body", (0, 17, 0)).part("right_arm", (-4.6, -5, -1), "body", (-20, 0, 30)).part("left_arm", (4.6, -5, -1), "body", (-20, 0, -30))
    m.box("body", (-4.5, -11, -3.5), (9, 11, 7), sheet, shine).box("body", (-3.5, -11.5, -4.5), (7, 11.5, 9), over(sheet, ("front", face, ink, None, 6)), over(shine, ("front", face, {c: (0, 0, 0, 0) for c in "bhpm"}, None, 6)))
    m.box("body", (-3.5, -12.5, -3.5), (7, 1.5, 7), sheet, shine)
    for i, (x, z) in enumerate(((-3, -3), (0, -3.4), (3, -3), (-3.2, 0), (3.2, 0), (-3, 3), (0, 3.4), (3, 3))):
        m.part(f"rag_{i}", (x, -0.3, z), "body").box(f"rag_{i}", (-1.25, 0, -1), (2.5, 3 + i % 3, 2), sheet, shine)
    m.box("right_arm", (-1, 0, -1), (2, 4.5, 2), sheet, shine).box("left_arm", (-1, 0, -1), (2, 4.5, 2), sheet, shine)
    return m


def ufo():
    m = Model("ufo", clear=True)
    steel, rim = plain((158, 170, 190), 0.025, 0.86), plain((104, 114, 136), 0.03)
    m.part("body", (0, 16, 0)).part("saucer", (0, 0, 0), "body").part("alien", (0, -2, 0), "body").part("dome", (0, -1.8, 0), "body")
    for i, (w, d) in enumerate(((18, 8), (8, 18), (14, 14))):
        m.box("saucer", (-w / 2, -1 - i * 0.02, -d / 2), (w, 2, d), rim)
    for i, (w, d) in enumerate(((12, 6), (6, 12), (10, 10))):
        m.box("saucer", (-w / 2, -2 - i * 0.02, -d / 2), (w, 1.5, d), steel).box("saucer", (-w / 2, 0.8 + i * 0.02, -d / 2), (w, 1.5, d), steel)
    beam = lambda face, w, h, rng: rgba((120, 255, 200), w, h)
    m.box("saucer", (-2, 2, -2), (4, 1, 4), beam, beam)
    for i in range(8):
        a, c = math.radians(i * 45), ((255, 92, 120), (110, 220, 255), (255, 214, 90), (140, 255, 150))[i % 4]
        lamp = (lambda c: lambda face, w, h, rng: rgba(c, w, h))(c)
        r = 9 if i % 2 == 0 else 9.6
        m.part(f"lamp_{i}", (round(math.sin(a) * r, 2), 0, round(math.cos(a) * r, 2)), "saucer").box(f"lamp_{i}", (-0.75, -0.75, -0.75), (1.5, 1.5, 1.5), lamp, lamp)
    green = plain((126, 214, 104), 0.03)
    eyes = ["bb....bb", "bhb..bhb", ".bb..bb.", "........", "...mm..."]
    m.box("alien", (-1, -1.5, -0.75), (2, 2.5, 1.5), green).box("alien", (-2.25, -5, -1.75), (4.5, 3.5, 3.5), over(green, ("front", eyes, dict(b=BLACK, h=WHITE, m=(60, 120, 54)), None, 2)))
    glass = lambda face, w, h, rng: over(lambda f, w, h, r: rgba((150, 214, 255, 70), w, h), (("front", "right", "left", "back"), ["ww...", "w....", "w...."], dict(w=(255, 255, 255, 150)), 1, 1))(face, w, h, rng)
    m.box("dome", (-3.5, -5, -3.5), (7, 5, 7), glass).box("dome", (-2.5, -6, -2.5), (5, 1, 5), glass)
    return m


ALL = [tung, tralalero, cappuccina, capybara, robot, ghost, ufo]


# ---------------------------------------------------------------- a look at them without the game

def look(models, out, size=420):
    sheet = Image.new("RGBA", (size * len(models), size * 2), (96, 118, 146, 255))
    for i, m in enumerate(models):
        for j, (yaw, pitch) in enumerate(((-28, 14), (150, 20))):
            sheet.paste(render(m, yaw, pitch, size), (i * size, j * size))
    sheet.save(out)


def rotation(x, y, z):
    cx, sx, cy, sy, cz, sz = math.cos(x), math.sin(x), math.cos(y), math.sin(y), math.cos(z), math.sin(z)
    return np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]]) @ np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]]) @ np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]])


def place(m, name):
    p = m.parts[name]
    r, t = rotation(*p["turn"]), np.array(p["pivot"], float)
    if p["parent"]:
        pr, pt = place(m, p["parent"])
        return pr @ r, pr @ t + pt
    return r, t


def render(m, yaw, pitch, size, middle=(0, 13, 0), wide=34):
    view = rotation(math.radians(pitch), 0, 0) @ rotation(0, math.radians(yaw), 0)
    img = np.zeros((size, size, 3), np.float32); img[:] = (96, 118, 146)
    depth = np.full((size, size), 1e9)
    k = size / wide
    quads = []
    for b in m.boxes:
        r, t = place(m, b["part"])
        x0, y0, z0 = b["at"]; w, h, d = b["size"]; x1, y1, z1 = x0 + w, y0 + h, z0 + d
        corners = dict(front=((x0, y0, z0), (x1, y0, z0), (x0, y1, z0)), back=((x1, y0, z1), (x0, y0, z1), (x1, y1, z1)), right=((x0, y0, z1), (x0, y0, z0), (x0, y1, z1)),
                       left=((x1, y0, z0), (x1, y0, z1), (x1, y1, z0)), up=((x0, y0, z1), (x1, y0, z1), (x0, y0, z0)), down=((x0, y1, z0), (x1, y1, z0), (x0, y1, z1)))
        for face, (u, v, fw, fh) in rects(w, h, d).items():
            a, bb, c = [view @ (r @ np.array(q, float) + t - np.array(middle)) for q in corners[face]]
            if np.cross(bb - a, c - a)[2] <= 0:
                continue
            u0, v0, pw, ph = [round(n * m.dots) for n in (b["uv"][0] + u, b["uv"][1] + v, fw, fh)]
            if pw and ph:
                quads.append((a, bb - a, c - a, m.tex[v0:v0 + ph, u0:u0 + pw]))
    quads.sort(key=lambda q: q[3][..., 3].min() < 255)
    for a, du, dv, tex in quads:
        p = np.array([a, a + du, a + dv, a + du + dv])[:, :2] * k + size / 2
        lo, hi = np.maximum(np.floor(p.min(0)).astype(int), 0), np.minimum(np.ceil(p.max(0)).astype(int) + 1, size)
        if (hi <= lo).any():
            continue
        yy, xx = np.mgrid[lo[1]:hi[1], lo[0]:hi[0]]
        q = np.stack([(xx + 0.5 - size / 2) / k - a[0], (yy + 0.5 - size / 2) / k - a[1]], -1)
        det = du[0] * dv[1] - du[1] * dv[0]
        if abs(det) < 1e-6:
            continue
        s, t = (q[..., 0] * dv[1] - q[..., 1] * dv[0]) / det, (q[..., 1] * du[0] - q[..., 0] * du[1]) / det
        z = a[2] + s * du[2] + t * dv[2]
        inside = (s >= 0) & (s < 1) & (t >= 0) & (t < 1)
        h, w = tex.shape[:2]
        c = tex[np.clip((t * h).astype(int), 0, h - 1), np.clip((s * w).astype(int), 0, w - 1)]
        hit = inside & (z < depth[lo[1]:hi[1], lo[0]:hi[0]]) & (c[..., 3] > 25)
        part = img[lo[1]:hi[1], lo[0]:hi[0]]
        f = c[..., 3:] / 255
        part[hit] = (part * (1 - f) + c[..., :3] * f)[hit]
        near = depth[lo[1]:hi[1], lo[0]:hi[0]]
        near[hit & (c[..., 3] > 200)] = z[hit & (c[..., 3] > 200)]
    return Image.fromarray(np.clip(img, 0, 255).astype(np.uint8)).convert("RGBA")


if __name__ == "__main__":
    models = [make().finish() for make in ALL]
    if "--look" in sys.argv:
        look(models, sys.argv[sys.argv.index("--look") + 1])
    else:
        for m in models:
            m.write()
