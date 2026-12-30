package unity.rendering.pictures;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.image.BufferedImage;
import java.awt.image.IndexColorModel;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;
import org.junit.jupiter.api.Test;

class GifTest {
    record Part(BufferedImage image, int left, int top, String after, int clear, int delay) {}

    private static IndexColorModel model(int clear) {
        byte[] r = new byte[256], g = new byte[256], b = new byte[256];
        for (int i = 0; i < 256; i++) {
            r[i] = (byte) i;
            g[i] = (byte) (255 - i);
            b[i] = (byte) (i * 7);
        }
        return new IndexColorModel(8, 256, r, g, b, clear);
    }

    private static BufferedImage dots(int w, int h, int clear, java.util.function.IntBinaryOperator dot) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_BYTE_INDEXED, model(clear));
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) out.getRaster().setSample(x, y, 0, dot.applyAsInt(x, y));
        return out;
    }

    /** Written by Java's own writer. */
    private static byte[] file(int w, int h, List<Part> parts) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("gif").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ImageOutputStream out = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(out);
            IIOMetadata whole = writer.getDefaultStreamMetadata(null);
            IIOMetadataNode screen = new IIOMetadataNode("javax_imageio_gif_stream_1.0"), size = new IIOMetadataNode("LogicalScreenDescriptor");
            size.setAttribute("logicalScreenWidth", "" + w);
            size.setAttribute("logicalScreenHeight", "" + h);
            size.setAttribute("colorResolution", "8");
            size.setAttribute("pixelAspectRatio", "0");
            screen.appendChild(size);
            whole.mergeTree("javax_imageio_gif_stream_1.0", screen);
            writer.prepareWriteSequence(whole);
            for (Part p : parts) {
                IIOMetadata meta = writer.getDefaultImageMetadata(new ImageTypeSpecifier(p.image), null);
                String format = meta.getNativeMetadataFormatName();
                IIOMetadataNode root = (IIOMetadataNode) meta.getAsTree(format), at = child(root, "ImageDescriptor"), control = child(root, "GraphicControlExtension");
                at.setAttribute("imageLeftPosition", "" + p.left);
                at.setAttribute("imageTopPosition", "" + p.top);
                control.setAttribute("disposalMethod", p.after);
                control.setAttribute("userInputFlag", "FALSE");
                control.setAttribute("transparentColorFlag", p.clear >= 0 ? "TRUE" : "FALSE");
                control.setAttribute("transparentColorIndex", "" + Math.max(0, p.clear));
                control.setAttribute("delayTime", "" + p.delay);
                meta.setFromTree(format, root);
                writer.writeToSequence(new IIOImage(p.image, null, meta), null);
            }
            writer.endWriteSequence();
        }
        return bytes.toByteArray();
    }

    private static IIOMetadataNode child(IIOMetadataNode root, String name) {
        for (int i = 0; i < root.getLength(); i++) if (root.item(i).getNodeName().equals(name)) return (IIOMetadataNode) root.item(i);
        IIOMetadataNode made = new IIOMetadataNode(name);
        root.appendChild(made);
        return made;
    }

    private static int colour(int i) {
        return 0xFF000000 | i << 16 | 255 - i << 8 | i * 7 & 255;
    }

    private static List<int[]> frames(byte[] file, List<Integer> delays) throws IOException {
        List<int[]> out = new ArrayList<>();
        Gif gif = new Gif(file);
        gif.read((p, ms) -> {
            out.add(p.clone());
            delays.add(ms);
            return true;
        });
        return out;
    }

    @Test
    void aLargePictureWithEveryColour() throws IOException {
        // Noise fills the table of codes again and again; the flat part makes the longest codes.
        Random r = new Random(5);
        int[] noise = new int[400 * 300];
        for (int i = 0; i < noise.length; i++) noise[i] = i % 400 < 200 ? r.nextInt(256) : i / 400 / 60;
        byte[] file = file(400, 300, List.of(new Part(dots(400, 300, -1, (x, y) -> noise[y * 400 + x]), 0, 0, "none", -1, 5)));
        List<Integer> delays = new ArrayList<>();
        int[] got = frames(file, delays).getFirst();
        for (int i = 0; i < noise.length; i++) assertEquals(colour(noise[i]), got[i], "pixel " + i);
        assertEquals(List.of(50), delays);
        assertEquals(1, new Gif(file).count());
    }

    @Test
    void whatStaysAndWhatGoes() throws IOException {
        Part base = new Part(dots(20, 10, -1, (x, y) -> 9), 0, 0, "doNotDispose", -1, 10);
        Part once = new Part(dots(4, 4, 0, (x, y) -> x == 0 ? 0 : 50), 2, 3, "restoreToPrevious", 0, 0);
        Part hole = new Part(dots(4, 4, -1, (x, y) -> 80), 10, 3, "restoreToBackgroundColor", -1, 3);
        Part end = new Part(dots(1, 1, -1, (x, y) -> 200), 0, 0, "none", -1, 3);
        List<Integer> delays = new ArrayList<>();
        List<int[]> f = frames(file(20, 10, List.of(base, once, hole, end)), delays);
        assertEquals(4, f.size());
        assertEquals(colour(9), f.get(0)[3 * 20 + 3]);
        assertEquals(colour(50), f.get(1)[3 * 20 + 3]);
        // The clear dots let the picture before show through.
        assertEquals(colour(9), f.get(1)[3 * 20 + 2]);
        assertEquals(colour(9), f.get(2)[3 * 20 + 3]);
        assertEquals(colour(80), f.get(2)[3 * 20 + 11]);
        assertEquals(0, f.get(3)[3 * 20 + 11]);
        assertEquals(colour(200), f.get(3)[0]);
        assertEquals(List.of(100, 100, 30, 30), delays);
    }

    @Test
    void brokenFiles() throws IOException {
        assertThrows(IOException.class, () -> new Gif("hello there, nothing".getBytes()));
        byte[] file = file(60, 60, List.of(new Part(dots(60, 60, -1, (x, y) -> x * y & 255), 0, 0, "none", -1, 5), new Part(dots(60, 60, -1, (x, y) -> x + y), 0, 0, "none", -1, 5)));
        // Cut in the second picture, the first is still shown.
        List<Integer> delays = new ArrayList<>();
        assertEquals(1, frames(java.util.Arrays.copyOf(file, file.length - 900), delays).size());
        // Whatever is in the file, it ends, and with nothing worse than an IOException.
        Random r = new Random(1);
        for (int i = 0; i < 4000; i++) {
            byte[] bad = file.clone();
            for (int n = 0; n < 4; n++) bad[6 + r.nextInt(bad.length - 6)] = (byte) r.nextInt();
            try {
                Gif gif = new Gif(bad);
                gif.count();
                if (gif.width * (long) gif.height < 1_000_000) gif.read((p, ms) -> true);
            } catch (IOException expected) {
                // That's what the player is told.
            }
        }
    }

    @Test
    void smallerWithoutDarkEdges() {
        int red = 0xFFFF0000;
        assertArrayEquals(new int[] {0x80FF0000}, Shrink.to(new int[] {red, 0, 0, red}, 2, 2, 1, 1));
        assertArrayEquals(new int[] {red, 0}, Shrink.to(new int[] {red, red, 0, 0}, 4, 1, 2, 1));
    }
}
