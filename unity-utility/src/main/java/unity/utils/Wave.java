package unity.utils;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * The sound in a .wav file, made into what OpenAL plays: 16 bits, one or two channels.
 *
 * @param samples both channels in turn
 */
public record Wave(int rate, int channels, short[] samples) {
    private static final int PCM = 1, FLOAT = 3, EXTENDED = 0xFFFE;

    public static Wave read(byte[] file) throws IOException {
        ByteBuffer in = ByteBuffer.wrap(file).order(ByteOrder.LITTLE_ENDIAN);
        if (file.length < 12 || in.getInt(0) != 0x46464952 || in.getInt(8) != 0x45564157) throw new IOException("not a .wav file");
        int kind = 0, channels = 0, rate = 0, bits = 0;
        for (int at = 12; at + 8 <= file.length; ) {
            int id = in.getInt(at), size = in.getInt(at + 4), from = at + 8;
            // Files made on the fly don't say how long they are.
            if (size < 0 || from + (long) size > file.length) size = file.length - from;
            if (id == 0x20746D66 && size >= 16) {
                kind = in.getShort(from) & 0xFFFF;
                channels = in.getShort(from + 2) & 0xFFFF;
                rate = in.getInt(from + 4);
                bits = in.getShort(from + 14) & 0xFFFF;
                if (kind == EXTENDED && size >= 26) kind = in.getShort(from + 24) & 0xFFFF;
            } else if (id == 0x61746164) return data(in, from, size, kind, channels, rate, bits);
            // Each part begins at an even place.
            at = from + size + (size & 1);
        }
        throw new IOException("there's no sound in it");
    }

    private static Wave data(ByteBuffer in, int from, int size, int kind, int channels, int rate, int bits) throws IOException {
        int each = bits / 8;
        boolean known = kind == PCM && (bits == 8 || bits == 16 || bits == 24 || bits == 32) || kind == FLOAT && bits == 32;
        if (!known) throw new IOException("this kind of .wav isn't known: save it as 16 bit PCM or as .ogg");
        if (channels < 1 || rate < 1000 || rate > 192_000) throw new IOException("it says " + channels + " channels at " + rate + " Hz");
        int frames = size / (each * channels), out = Math.min(channels, 2);
        short[] samples = new short[frames * out];
        for (int f = 0; f < frames; f++) for (int c = 0; c < out; c++) {
            int at = from + (f * channels + c) * each;
            samples[f * out + c] = (short) switch (bits) {
                case 8 -> (in.get(at) & 0xFF) - 128 << 8;
                case 16 -> in.getShort(at);
                case 24 -> in.getShort(at + 1);
                default -> kind == FLOAT ? (int) (Math.max(-1, Math.min(1, in.getFloat(at))) * 32767) : in.getInt(at) >> 16;
            };
        }
        return new Wave(rate, out, samples);
    }

    public double seconds() {
        return samples.length / (double) channels / rate;
    }
}
