package unity.utils;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;

class WaveTest {
    /** A .wav file, with a part in between that nobody needs. */
    static byte[] file(int kind, int channels, int rate, int bits, byte[] data) {
        ByteBuffer b = ByteBuffer.allocate(12 + 24 + 12 + 8 + data.length).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(b.capacity() - 8).put("WAVE".getBytes());
        b.put("fmt ".getBytes()).putInt(16).putShort((short) kind).putShort((short) channels).putInt(rate).putInt(rate * channels * bits / 8).putShort((short) (channels * bits / 8)).putShort((short) bits);
        b.put("LIST".getBytes()).putInt(3).put(new byte[] {1, 2, 3, 0});
        b.put("data".getBytes()).putInt(data.length).put(data);
        return b.array();
    }

    @Test
    void everyKindSoundsTheSame() throws IOException {
        // Half as loud as possible up, then down.
        byte[] eight = {(byte) 192, 64}, sixteen = {0, 64, 0, -64}, more = {0, 0, 64, 0, 0, -64};
        byte[] floats = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putFloat(0.5f).putFloat(-0.5f).array();
        for (Wave w : new Wave[] {Wave.read(file(1, 1, 8000, 8, eight)), Wave.read(file(1, 1, 8000, 16, sixteen)), Wave.read(file(1, 1, 8000, 24, more)), Wave.read(file(3, 1, 8000, 32, floats))}) {
            assertEquals(2, w.samples().length);
            assertEquals(16384, w.samples()[0], 2);
            assertEquals(-16384, w.samples()[1], 2);
            assertEquals(8000, w.rate());
        }
    }

    @Test
    void sixChannelsBecomeTwo() throws IOException {
        byte[] data = new byte[24];
        data[0] = 1;
        data[2] = 2;
        data[12] = 3;
        Wave w = Wave.read(file(1, 6, 48000, 16, data));
        assertEquals(2, w.channels());
        assertArrayEquals(new short[] {1, 2, 3, 0}, w.samples());
    }

    @Test
    void brokenFiles() {
        assertThrows(IOException.class, () -> Wave.read(new byte[3]));
        assertThrows(IOException.class, () -> Wave.read("this is just some text, really".getBytes()));
        assertThrows(IOException.class, () -> Wave.read(file(85, 2, 44100, 16, new byte[40])));
        assertThrows(IOException.class, () -> Wave.read(file(1, 0, 44100, 16, new byte[40])));
        byte[] cut = java.util.Arrays.copyOf(file(1, 1, 8000, 16, new byte[100]), 80);
        assertDoesNotThrow(() -> Wave.read(cut));
    }
}
