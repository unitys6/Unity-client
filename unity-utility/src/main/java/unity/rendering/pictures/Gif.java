package unity.rendering.pictures;

import java.io.IOException;
import java.util.Arrays;

/** Reads .gif files: every picture of the animation is put together with what stays from the ones before. */
public final class Gif {
    /** Takes each finished picture. False stops the reading. */
    public interface Frames {
        /** @param pixels the whole picture as 0xAARRGGBB, used again for the next one
         *  @param millis how long it's shown */
        boolean next(int[] pixels, int millis);
    }

    private static final int LARGEST = 4096;
    private final byte[] in;
    private int at;
    public final int width, height;
    private final int[] shared;

    public Gif(byte[] file) throws IOException {
        in = file;
        if (file.length < 13 || file[0] != 'G' || file[1] != 'I' || file[2] != 'F') throw new IOException("not a .gif file");
        at = 6;
        width = two();
        height = two();
        int flags = one();
        at += 2;
        if (width < 1 || height < 1 || width > LARGEST || height > LARGEST) throw new IOException("it's " + width + " by " + height + " pixels");
        shared = (flags & 0x80) != 0 ? colours(2 << (flags & 7)) : null;
    }

    private int one() throws IOException {
        if (at >= in.length) throw new IOException("the file ends too early");
        return in[at++] & 0xFF;
    }

    private int two() throws IOException {
        return one() | one() << 8;
    }

    private int[] colours(int count) throws IOException {
        int[] out = new int[256];
        Arrays.fill(out, 0xFF000000);
        for (int i = 0; i < count; i++) out[i] = 0xFF000000 | one() << 16 | one() << 8 | one();
        return out;
    }

    /** How many pictures there are, without unpacking them. */
    public int count() {
        int from = at, n = 0;
        try {
            for (int kind = one(); kind != 0x3B; kind = one()) {
                if (kind == 0x21) {
                    one();
                    skip();
                } else if (kind == 0x2C) {
                    at += 8;
                    int flags = one();
                    if ((flags & 0x80) != 0) at += 3 * (2 << (flags & 7));
                    one();
                    skip();
                    n++;
                } else break;
            }
        } catch (IOException cut) {
            // Then there are as many as there are.
        }
        at = from;
        return n;
    }

    private void skip() throws IOException {
        for (int size = one(); size > 0; size = one()) at += size;
    }

    public void read(Frames out) throws IOException {
        int[] canvas = new int[width * height], before = null;
        int delay = 100, clear = -1, after = 0, shown = 0;
        while (at < in.length) {
            int kind = one();
            if (kind == 0x3B) break;
            if (kind == 0x21) {
                if (one() == 0xF9) {
                    int size = one(), next = at + size, flags = one();
                    after = flags >> 2 & 7;
                    delay = two() * 10;
                    clear = (flags & 1) != 0 ? one() : -1;
                    at = next;
                }
                skip();
                continue;
            }
            if (kind != 0x2C) break;
            int left = two(), top = two(), w = two(), h = two(), flags = one();
            int[] own = (flags & 0x80) != 0 ? colours(2 << (flags & 7)) : shared;
            if (own == null) throw new IOException("it has no colours");
            if (w < 1 || h < 1 || w > LARGEST || h > LARGEST) throw new IOException("one of its pictures is " + w + " by " + h + " pixels");
            if (after == 3) before = canvas.clone();
            byte[] dots = new byte[w * h];
            int got;
            try {
                got = unpack(dots);
            } catch (IOException cut) {
                // A download that broke off: what's there is still shown.
                if (shown > 0) break;
                throw cut;
            }
            boolean laced = (flags & 0x40) != 0;
            for (int row = 0, line = 0, pass = 0; row < h; row++) {
                int y = top + (laced ? line : row);
                for (int x = 0, i = row * w; x < w && i < got; x++, i++) {
                    int dot = dots[i] & 0xFF;
                    if (dot != clear && y < height && left + x < width) canvas[y * width + left + x] = own[dot];
                }
                if (laced) {
                    line += pass < 2 ? 8 : pass == 2 ? 4 : 2;
                    while (line >= h && pass < 3) {
                        pass++;
                        line = pass == 1 ? 4 : pass == 2 ? 2 : 1;
                    }
                }
            }
            shown++;
            // As browsers do: next to no time means it was never set.
            if (!out.next(canvas, delay < 20 ? 100 : delay)) return;
            if (after == 2) {
                for (int y = top; y < Math.min(height, top + h); y++) if (left < width) Arrays.fill(canvas, y * width + left, y * width + Math.min(width, left + w), 0);
            } else if (after == 3) canvas = before;
            delay = 100;
            clear = -1;
            after = 0;
        }
        if (shown == 0) throw new IOException("there's no picture in it");
    }

    /** The packed dots of one picture (LZW). @return how many there were */
    private int unpack(byte[] out) throws IOException {
        int least = one();
        if (least < 1 || least > 11) throw new IOException("the picture is broken");
        int clear = 1 << least, end = clear + 1, next = end + 1, bits = least + 1, last = -1, n = 0, held = 0, have = 0, block = 0;
        short[] prefix = new short[4096];
        byte[] suffix = new byte[4096], first = new byte[4096], stack = new byte[4097];
        for (int i = 0; i < clear; i++) suffix[i] = first[i] = (byte) i;
        while (true) {
            while (have < bits) {
                if (block == 0) {
                    block = one();
                    // The end of the picture without its mark.
                    if (block == 0) return n;
                }
                held |= one() << have;
                have += 8;
                block--;
            }
            int code = held & (1 << bits) - 1;
            held >>>= bits;
            have -= bits;
            if (code == end) break;
            if (code == clear) {
                next = end + 1;
                bits = least + 1;
                last = -1;
                continue;
            }
            if (last < 0) {
                if (code >= clear) throw new IOException("the picture is broken");
                if (n < out.length) out[n++] = (byte) code;
                last = code;
                continue;
            }
            if (code > next || code == next && next >= 4096) throw new IOException("the picture is broken");
            int deep = 0, c = code;
            if (code == next) {
                stack[deep++] = first[last];
                c = last;
            }
            while (c >= clear) {
                stack[deep++] = suffix[c];
                c = prefix[c] & 0xFFFF;
            }
            byte head = (byte) c;
            stack[deep++] = head;
            while (deep > 0 && n < out.length) out[n++] = stack[--deep];
            if (next < 4096) {
                prefix[next] = (short) last;
                suffix[next] = head;
                first[next] = first[last];
                next++;
                if (next == 1 << bits && bits < 12) bits++;
            }
            last = code;
        }
        at += block;
        skip();
        return n;
    }
}
