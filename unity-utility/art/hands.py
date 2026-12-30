#!/usr/bin/env python3
"""The gloved hand that holds things in your own view, and what the gloves look like.

One shape for the right hand; the left one is its mirror image. Lengths are sixteenths of a block in the arm's own space:
the shoulder at 0, y leads to the fist, x to the body, -z to the front. A handle goes through at x -1, y 10, along z.
    python3 unity-utility/art/hands.py [--look out.png]
"""
import sys
import numpy as np
from PIL import Image
import pets
from pets import Model, image, over, plain, rgba, shade

DOTS = 4
# Front to back: how far the knuckle is up the hand, and how long the finger is.
FINGERS = ((-1.65, 8.75, 0.0), (-0.55, 9.0, 0.25), (0.55, 8.9, 0.0), (1.65, 8.5, -0.25))


def leather(c, seam=None, rough=0.05):
    """Fine grain, darker toward the edges, and a line of stitches if asked for."""
    def paint(face, w, h, rng):
        k = 1 + rng.normal(0, rough, (h, w))
        k[0] *= 0.82; k[-1] *= 0.80; k[:, 0] *= 0.84; k[:, -1] *= 0.84
        a = shade(rgba(c, w, h), k)
        if seam and w > 5 and h > 5:
            for i in range(1, w - 1, 2):
                a[1, i, :3] = a[h - 2, i, :3] = seam
        return a
    return paint


def patched(base, on, c, x0, y0, x1, y1, bevel=True):
    """A plate on some of the sides, from one corner to another, both as shares of the side."""
    def paint(face, w, h, rng):
        a = base(face, w, h, rng)
        if face in on:
            l, t, r, b = round(x0 * w), round(y0 * h), round(x1 * w), round(y1 * h)
            a[t:b, l:r, :3] = np.array(c) * (1 + rng.normal(0, 0.02, (b - t, r - l, 1)))
            if bevel and b - t > 2 and r - l > 2:
                a[t, l:r, :3] = np.minimum(np.array(c) * 1.35 + 14, 255); a[b - 1, l:r, :3] = np.array(c) * 0.6
        return a
    return paint


def web(base, c, step=5):
    def paint(face, w, h, rng):
        a = base(face, w, h, rng)
        yy, xx = np.mgrid[0:h, 0:w]
        r = np.hypot(xx + 2, yy + 2)
        line = (np.abs(r % step - step / 2) < 0.55) | (np.abs((np.arctan2(yy + 2, xx + 2) * 9 / np.pi) % 1 - 0.5) < 0.09)
        a[line, :3] = c
        return a
    return paint


def camo(cs):
    def paint(face, w, h, rng):
        a = rgba(cs[0], w, h)
        yy, xx = np.mgrid[0:h, 0:w]
        for c in cs[1:]:
            for _ in range(max(2, w * h // 45)):
                x, y = rng.integers(0, w), rng.integers(0, h)
                a[(np.abs(xx - x) * rng.uniform(0.4, 1) + np.abs(yy - y) * rng.uniform(0.6, 1.4)) < rng.uniform(1.2, 2.8), :3] = c
        return shade(a, 1 + rng.normal(0, 0.03, (h, w)))
    return paint


def glove(name, back, palm, plate, tip, strap, seam=None):
    """@param back, palm: paints; plate, tip, strap: colours"""
    m = Model(name, 64, 32, dots=DOTS)
    m.part("hand", (0, 0, 0))
    both = lambda face, w, h, rng: (palm if face == "left" else back)(face, w, h, rng)
    # The cuff over the sleeve, with a strap around the wrist.
    m.box("hand", (-3.25, 5, -2.25), (4.5, 1.25, 4.5), patched(leather(tuple(v * 0.8 for v in strap)), ("right", "front", "back", "left"), strap, 0, 0.3, 1, 0.8))
    m.box("hand", (-3, 6, -2), (3.5, 1.25, 4), both)
    m.box("hand", (-3.5, 5.25, -1), (0.5, 1, 2), leather(tip))
    # The flat of the hand lies on the outside, and the ball of the thumb inside.
    m.box("hand", (-3.25, 7, -2.25), (1.75, 2.5, 4.5), patched(both, ("right",), plate, 0.12, 0.42, 0.88, 0.95))
    m.box("hand", (-1.75, 6.75, -2), (1.75, 1.75, 2.5), both)
    m.box("hand", (-1.75, 6.75, 0.5), (1.25, 2, 1.5), palm)
    for i, (z, y, more) in enumerate(FINGERS):
        a, b, c = f"finger_{i}", f"finger_{i}_b", f"finger_{i}_c"
        m.part(a, (-2.4, y, z), "hand", (0, 0, -10)).part(b, (0.1, 2.35 + more, 0), a, (0, 0, -82)).part(c, (0.05, 2.1, 0), b, (0, 0, -78))
        m.box(a, (-0.75, 0, -0.5), (1.25, 2.5 + more, 1), patched(both, ("right",), plate, 0.1, 0.25, 0.9, 0.8))
        m.box(b, (-0.6, -0.5, -0.5), (1.25, 2.5, 1), patched(both, ("right", "left", "front", "back"), tip, 0, 0.62, 1, 0.8, False))
        m.box(c, (-0.55, -0.4, -0.5), (1, 1.75, 1), leather(tip))
    m.part("thumb", (-0.4, 7.4, -1.9), "hand", (-14, 0, -8)).part("thumb_b", (0, 2.0, 0), "thumb", (0, 0, 26))
    m.box("thumb", (-0.6, -0.4, -0.6), (1.25, 2.5, 1.25), both).box("thumb_b", (-0.55, -0.2, -0.55), (1, 2, 1), leather(tip))
    return m


BLACK, GREY = (34, 35, 40), (74, 77, 86)
ALL = {
    "midnight": lambda n: glove(n, leather((34, 48, 92), (110, 165, 255)), leather((30, 38, 66)), (64, 122, 255), (58, 108, 226), (46, 92, 220)),
    "black": lambda n: glove(n, leather(BLACK, GREY), leather((30, 30, 34)), (92, 96, 106), (70, 72, 80), (58, 60, 68)),
    "crimson": lambda n: glove(n, web(leather((158, 26, 34)), (30, 12, 16)), leather((96, 20, 28)), (28, 14, 18), (34, 18, 22), (44, 18, 22)),
    "gold": lambda n: glove(n, leather((40, 35, 30), (222, 176, 74)), leather((34, 30, 26)), (232, 184, 72), (214, 164, 58), (190, 144, 48)),
    "snow": lambda n: glove(n, leather((226, 230, 236), (120, 170, 220)), leather((186, 194, 206)), (96, 176, 232), (104, 172, 224), (92, 104, 122)),
    "jungle": lambda n: glove(n, camo(((82, 100, 54), (52, 66, 38), (122, 118, 74), (34, 38, 28))), leather((58, 64, 42)), (60, 62, 48), (128, 116, 78), (92, 84, 56)),
    "amethyst": lambda n: glove(n, leather((78, 46, 124), (206, 150, 255)), leather((52, 34, 80)), (186, 122, 255), (172, 112, 240), (120, 72, 190)),
}


def bare():
    """In greys: the colour of your skin is added in the game."""
    skin = leather((236, 236, 236), None, 0.02)
    return glove("bare", skin, leather((228, 224, 222), None, 0.02), (236, 236, 236), (240, 232, 230), (222, 222, 222))


def main():
    models = {n: make("hand").finish() for n, make in ALL.items()}
    models["bare"] = bare().finish()
    if "--look" in sys.argv:
        size, views = 300, ((-60, 20), (60, 20), (180, -30), (0, 70))
        sheet = Image.new("RGBA", (size * len(models), size * len(views)))
        for i, (n, make) in enumerate(list(ALL.items()) + [("bare", lambda n: bare())]):
            m = make("hand")
            m.part("stick", (-1, 10, 0)).box("stick", (-0.75, -0.75, -9), (1.5, 1.5, 12), plain((120, 84, 48)))
            m.high = 48
            m.finish()
            for j, (yaw, pitch) in enumerate(views):
                sheet.paste(pets.render(m, yaw, pitch, size, (-1, 8.5, -1), 14), (i * size, j * size))
        sheet.save(sys.argv[sys.argv.index("--look") + 1])
        return
    first = models["midnight"]
    first.name = "hand"
    first.write()
    (pets.OUT / "textures/pet/hand.png").unlink()
    out = pets.OUT / "textures/glove"
    out.mkdir(parents=True, exist_ok=True)
    for n, m in models.items():
        image(m.tex).save(out / f"{n}.png", optimize=True)


if __name__ == "__main__":
    main()
