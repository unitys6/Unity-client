package unity.rendering.pictures;

/** Makes pictures smaller by averaging, so that fine lines don't break up. */
final class Shrink {
    private Shrink() {}

    /** @param from 0xAARRGGBB */
    static int[] to(int[] from, int w, int h, int nw, int nh) {
        if (nw == w && nh == h) return from.clone();
        int[] out = new int[nw * nh];
        double sx = w / (double) nw, sy = h / (double) nh;
        for (int y = 0; y < nh; y++) {
            double y0 = y * sy, y1 = y0 + sy;
            for (int x = 0; x < nw; x++) {
                double x0 = x * sx, x1 = x0 + sx, a = 0, r = 0, g = 0, b = 0, all = 0;
                for (int py = (int) y0; py < y1 && py < h; py++) {
                    double wy = Math.min(y1, py + 1) - Math.max(y0, py);
                    for (int px = (int) x0; px < x1 && px < w; px++) {
                        double part = wy * (Math.min(x1, px + 1) - Math.max(x0, px));
                        int c = from[py * w + px], alpha = c >>> 24;
                        all += part;
                        // Colours count as much as they can be seen, or clear pixels would darken the edges.
                        a += part * alpha;
                        r += part * alpha * (c >> 16 & 255);
                        g += part * alpha * (c >> 8 & 255);
                        b += part * alpha * (c & 255);
                    }
                }
                if (a > 0) out[y * nw + x] = (int) Math.round(a / all) << 24 | (int) Math.round(r / a) << 16 | (int) Math.round(g / a) << 8 | (int) Math.round(b / a);
            }
        }
        return out;
    }
}
