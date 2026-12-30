package unity.test;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.metadata.IIOMetadataNode;

/** Picture files for tests. */
final class Pics {
    interface Dot {
        int at(int x, int y);
    }

    interface MovingDot {
        int at(int frame, int x, int y);
    }

    private Pics() {}

    static void png(Path file, int w, int h, Dot dot) {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) image.setRGB(x, y, dot.at(x, y));
        try {
            Files.createDirectories(file.getParent());
            ImageIO.write(image, "png", file.toFile());
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    static void gif(Path file, int w, int h, int frames, int millis, MovingDot dot) {
        try {
            Files.createDirectories(file.getParent());
            Files.deleteIfExists(file);
            var writer = ImageIO.getImageWritersByFormatName("gif").next();
            try (var out = ImageIO.createImageOutputStream(file.toFile())) {
                writer.setOutput(out);
                writer.prepareWriteSequence(null);
                for (int f = 0; f < frames; f++) {
                    BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                    for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) image.setRGB(x, y, dot.at(f, x, y));
                    var meta = writer.getDefaultImageMetadata(new ImageTypeSpecifier(image), null);
                    var root = (IIOMetadataNode) meta.getAsTree(meta.getNativeMetadataFormatName());
                    for (int i = 0; i < root.getLength(); i++) if (root.item(i).getNodeName().equals("GraphicControlExtension")) ((IIOMetadataNode) root.item(i)).setAttribute("delayTime", "" + millis / 10);
                    meta.setFromTree(meta.getNativeMetadataFormatName(), root);
                    writer.writeToSequence(new IIOImage(image, null, meta), null);
                }
                writer.endWriteSequence();
            }
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }
}
