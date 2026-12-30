package unity.world.chunks;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/** Chunk snapshots as compact binary: the palette, then the cells' low and high bytes, deflated. */
public final class SnapshotCodec {
    private static final int MAGIC = 0x554E5331; // UNS1
    private static final int MAX_HEIGHT = 4096, MAX_PALETTE = 32767;

    public record Snapshot(long time, BlockVolume volume) {}

    private SnapshotCodec() {}

    public static byte[] encode(Snapshot snapshot) throws IOException {
        BlockVolume v = snapshot.volume();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(16 * 1024);
        DataOutputStream head = new DataOutputStream(bytes);
        head.writeInt(MAGIC);
        head.writeLong(snapshot.time());
        head.writeInt(v.minY);
        head.writeInt(v.height);
        Deflater deflater = new Deflater(4);
        try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(head, deflater, 8192))) {
            out.writeShort(v.palette().length);
            for (String block : v.palette()) out.writeUTF(block);
            short[] cells = v.cells();
            byte[] plane = new byte[cells.length];
            for (int i = 0; i < cells.length; i++) plane[i] = (byte) cells[i];
            out.write(plane);
            for (int i = 0; i < cells.length; i++) plane[i] = (byte) (cells[i] >> 8);
            out.write(plane);
        } finally {
            deflater.end();
        }
        return bytes.toByteArray();
    }

    /** Reads a snapshot, refusing anything inconsistent rather than trusting the file. */
    public static Snapshot decode(byte[] data) throws IOException {
        DataInputStream head = new DataInputStream(new ByteArrayInputStream(data));
        if (head.readInt() != MAGIC) throw new IOException("Not a chunk snapshot");
        long time = head.readLong();
        int minY = head.readInt(), height = head.readInt();
        if (height <= 0 || height > MAX_HEIGHT || height % 16 != 0) throw new IOException("Impossible height " + height);
        try (DataInputStream in = new DataInputStream(new InflaterInputStream(head))) {
            int size = in.readShort();
            if (size <= 0 || size > MAX_PALETTE) throw new IOException("Impossible palette size " + size);
            String[] palette = new String[size];
            for (int i = 0; i < size; i++) palette[i] = in.readUTF();
            short[] cells = new short[height * 256];
            byte[] low = in.readNBytes(cells.length), high = in.readNBytes(cells.length);
            if (high.length != cells.length) throw new IOException("Snapshot is cut short");
            for (int i = 0; i < cells.length; i++) {
                int id = low[i] & 255 | (high[i] & 255) << 8;
                if (id >= size) throw new IOException("Cell outside the palette");
                cells[i] = (short) id;
            }
            return new Snapshot(time, new BlockVolume(minY, height, cells, palette));
        }
    }
}
