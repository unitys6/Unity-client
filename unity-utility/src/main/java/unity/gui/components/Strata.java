package unity.gui.components;

import unity.UnityClient;
import unity.gui.themes.Theme;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.utils.Format;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.ChunkReport.Part;

/** What a chunk is made of from top to bottom: one bar for every 16 blocks of height. What's open stays empty. */
public final class Strata {
    private static final int FULL = 4096;
    private static final float ROW = 6;

    private Strata() {}

    /** The highest and lowest sections with anything in them, as {low, high}. */
    private static int[] span(ChunkReport r) {
        int low = 0, high = r.layers.length - 1;
        while (high > 0 && r.layers[high][Part.OPEN.ordinal()] == FULL) high--;
        while (low < high && r.layers[low][Part.OPEN.ordinal()] == FULL) low++;
        return new int[] {low, high};
    }

    /** Draws the bars of one chunk, or of two side by side on the same heights. Returns the height used. */
    public static float draw(Ui ui, float x, float y, float w, ChunkReport... reports) {
        Canvas c = ui.c;
        int low = Integer.MAX_VALUE, high = 0;
        for (ChunkReport r : reports) {
            int[] s = span(r);
            low = Math.min(low, s[0]);
            high = Math.max(high, s[1]);
        }
        int minY = reports[0].minY, me = UnityClient.mc().player == null ? Integer.MIN_VALUE : UnityClient.mc().player.getBlockY();
        float axis = 24, gap = 8, bw = (w - axis - gap * (reports.length - 1)) / reports.length;
        for (int s = high; s >= low; s--) {
            float ry = y + (high - s) * ROW;
            int from = minY + s * 16;
            if ((high - s) % 2 == 0) c.textRight(Face.MONO, 6.4f, String.valueOf(from), x + axis - 6, ry + ROW / 2, Theme.text2());
            if (me >= from && me < from + 16) c.rect(x + axis - 3, ry, 1.5f, ROW - 1, 0.75f, Theme.text());
            for (int k = 0; k < reports.length; k++) {
                if (s >= reports[k].layers.length) continue;
                short[] cells = reports[k].layers[s];
                float bx = x + axis + k * (bw + gap), at = bx;
                c.rect(bx, ry, bw, ROW - 1, 1, Theme.veil(0.045f));
                for (Part p : Part.ALL) {
                    int n = cells[p.ordinal()];
                    if (p == Part.OPEN || n == 0) continue;
                    // A handful of placed blocks still has to show.
                    float wide = Math.min(bx + bw - at, Math.max(p == Part.ROCK ? 0 : 1.2f, bw * n / FULL));
                    c.rect(at, ry, Math.max(c.pixel(), wide - c.pixel()), ROW - 1, 0, p.color);
                    at += wide;
                }
                if (ui.over(bx, ry, bw, ROW)) ui.tooltip(words(from, cells));
            }
        }
        float at = y + (high - low + 1) * ROW + 7, lx = x + axis;
        for (Part p : Part.ALL) {
            if (p == Part.OPEN) continue;
            float need = 9 + c.width(Face.REGULAR, 7, p.label) + 9;
            if (lx + need > x + w + 9) {
                lx = x + axis;
                at += 10;
            }
            c.rect(lx, at - 2.5f, 5, 5, 1.5f, p.color);
            c.textMid(Face.REGULAR, 7, p.label, lx + 8, at, Theme.text2());
            lx += need;
        }
        return at + 9 - y;
    }

    private static String words(int from, short[] cells) {
        StringBuilder text = new StringBuilder("Y " + from + " to " + (from + 15));
        for (Part p : Part.ALL) {
            int n = cells[p.ordinal()];
            if (n == 0) continue;
            text.append(", ").append(p.label.toLowerCase(java.util.Locale.ROOT)).append(' ').append(n * 100.0 / FULL >= 1 ? Math.round(n * 100.0 / FULL) + "%" : Format.count(n) + (n == 1 ? " block" : " blocks"));
        }
        return text.toString();
    }
}
