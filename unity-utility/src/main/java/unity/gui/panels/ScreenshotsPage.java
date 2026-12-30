package unity.gui.panels;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import unity.UnityClient;
import unity.core.NotificationManager;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.modules.utility.ScreenshotManager;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.utils.Format;

/** The screenshot gallery. Pictures are read and shrunk off the client thread, and dropped when the window closes. */
public final class ScreenshotsPage extends Page {
    private static final int THUMB = 480;
    private static int serial;

    private record Shot(Path path, String name, long time, long bytes) {}

    private static final class Thumb {
        Identifier id;
        int width, height;
        boolean failed;
    }

    private List<Shot> shots;
    private boolean listing;
    /** Goes up when the window closes, so pictures still being read are thrown away. */
    private int session;
    private final Map<Path, Thumb> thumbs = new HashMap<>();
    private Shot chosen;

    public ScreenshotsPage() {
        super("Screenshots", "image", "screenshots");
    }

    @Override
    public String about() {
        int count = shots == null ? 0 : shots.size();
        return count == 1 ? "1 picture" : count + " pictures";
    }

    @Override
    public void show(String id) {
        refresh();
    }

    private void refresh() {
        if (listing) return;
        listing = true;
        client().workers.io(() -> {
            List<Shot> found = new ArrayList<>();
            if (Files.isDirectory(ScreenshotManager.folder())) {
                try (Stream<Path> files = Files.list(ScreenshotManager.folder())) {
                    for (Path p : files.filter(f -> f.getFileName().toString().endsWith(".png")).toList()) found.add(new Shot(p, p.getFileName().toString(), Files.getLastModifiedTime(p).toMillis(), Files.size(p)));
                } catch (IOException e) {
                    UnityClient.LOG.warn("Couldn't list screenshots", e);
                }
            }
            found.sort(Comparator.comparingLong(s -> -s.time));
            UnityClient.mc().execute(() -> {
                shots = found;
                listing = false;
                if (chosen != null) chosen = found.stream().filter(s -> s.path.equals(chosen.path)).findFirst().orElse(null);
            });
        });
    }

    @Override
    public void closed() {
        session++;
        thumbs.values().forEach(t -> {
            if (t.id != null) UnityClient.mc().getTextureManager().release(t.id);
        });
        thumbs.clear();
        shots = null;
    }

    private Thumb thumb(Shot shot) {
        Thumb known = thumbs.get(shot.path);
        if (known != null) return known;
        Thumb thumb = new Thumb();
        thumbs.put(shot.path, thumb);
        int asked = session;
        client().workers.io(() -> {
            NativeImage small = null;
            try (InputStream in = Files.newInputStream(shot.path); NativeImage full = NativeImage.read(in)) {
                float k = Math.min(1, THUMB / (float) full.getWidth());
                small = new NativeImage(Math.max(1, Math.round(full.getWidth() * k)), Math.max(1, Math.round(full.getHeight() * k)), false);
                full.resizeSubRectTo(0, 0, full.getWidth(), full.getHeight(), small);
            } catch (IOException | RuntimeException e) {
                UnityClient.LOG.warn("Couldn't read {}", shot.name, e);
            }
            NativeImage image = small;
            UnityClient.mc().execute(() -> {
                if (image == null) {
                    thumb.failed = true;
                } else if (asked != session) {
                    image.close();
                } else {
                    thumb.width = image.getWidth();
                    thumb.height = image.getHeight();
                    Identifier id = UnityClient.id("shot/" + serial++);
                    UnityClient.mc().getTextureManager().register(id, new DynamicTexture(id::toString, image));
                    thumb.id = id;
                }
            });
        });
        return thumb;
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        if (shots == null) refresh();
        Canvas c = ui.c;
        List<Shot> all = shots == null ? List.of() : shots;
        float side = Math.min(270, w * 0.46f), lw = w - side - 10, tools = all.isEmpty() ? w : side, tx = x + w - tools;
        if (ui.button("shots/folder", "Open folder", tx, y, tools - 26, 20)) {
            try {
                Files.createDirectories(ScreenshotManager.folder());
                Util.getPlatform().openPath(ScreenshotManager.folder());
            } catch (IOException e) {
                client().notifications.post(NotificationManager.Type.ERROR, "Couldn't open the folder", e.getMessage());
            }
        }
        if (ui.icon("shots/refresh", "refresh-cw", x + w - 11, y + 10, 10, "Look again")) refresh();
        if (all.isEmpty()) {
            empty(ui, shots == null ? "Looking..." : "No screenshots yet", "F2 takes one. New ones remember where they were taken.", x, y, w, h);
            return;
        }
        int columns = Math.max(2, (int) (lw / 120));
        float each = (lw - 9 - (columns - 1) * 6) / columns, tall = each * 9 / 16 + 15;
        float at = ui.beginScroll("shots", x, y, lw, h);
        for (int i = 0; i < all.size(); i++) {
            Shot s = all.get(i);
            float cx = x + i % columns * (each + 6), cy = at + i / columns * (tall + 6);
            if (!c.visible(cx, cy, each, tall)) continue;
            if (ui.click("shot/" + i, cx, cy, each, tall)) chosen = s;
            picture(ui, s, cx, cy, each, tall - 15);
            float hot = ui.ease("shot/" + i, s == chosen ? 1 : ui.hover("shot/" + i, cx, cy, each, tall) ? 0.5f : 0, 18);
            c.stroke(cx, cy, each, tall - 15, 3, 1, Theme.mix(Theme.veil(0.12f), Theme.accent2(), hot));
            c.textMid(Face.REGULAR, 7.5f, Format.ago(s.time), cx + 1, cy + tall - 7, Theme.mix(Theme.text2(), Theme.text(), hot));
        }
        ui.endScroll(x, y, lw, h, (float) Math.ceil(all.size() / (double) columns) * (tall + 6));
        float sx = x + lw + 10;
        y += 27;
        h -= 27;
        card(ui, sx, y, side, h);
        if (chosen == null) {
            empty(ui, "Choose a picture", "See it larger, rename it or delete it.", sx, y, side, h);
            return;
        }
        Shot s = chosen;
        float iw = side - 24, ih = Math.min(iw * 9 / 16, h - 110);
        picture(ui, s, sx + 12, y + 12, iw, ih);
        float ty = y + 22 + ih;
        c.textMid(Face.SEMIBOLD, 9, c.fit(Face.SEMIBOLD, 9, s.name, iw), sx + 12, ty, Theme.text());
        ty += 9;
        String place = client().modules.get(ScreenshotManager.class).place(s.name);
        ty += c.wrapped(Face.REGULAR, 7.5f, place == null ? "Place not recorded" : place, sx + 12, ty, iw, 9.5f, Theme.text2()) + 2;
        ty += row(ui, "Taken", Format.ago(s.time), sx + 12, ty, iw);
        row(ui, "Size", Format.number(s.bytes / 1e6, 1) + " MB", sx + 12, ty, iw);
        float third = (iw - 12) / 3, by = y + h - 25;
        if (ui.button("shot/open", "Open", sx + 12, by, third, 17)) Util.getPlatform().openPath(s.path);
        if (ui.button("shot/rename", "Rename", sx + 18 + third, by, third, 17)) {
            ui.prompt("Rename picture", s.name.substring(0, s.name.length() - 4), "Name", "Rename", name -> rename(s, name));
        }
        if (ui.button("shot/delete", "Delete", sx + 24 + third * 2, by, third, 17)) ui.confirm("Delete this picture?", s.name + " is removed from your computer.", "Delete", true, () -> {
            try {
                Files.deleteIfExists(s.path);
            } catch (IOException e) {
                client().notifications.post(NotificationManager.Type.ERROR, "Couldn't delete it", e.getMessage());
            }
            chosen = null;
            refresh();
        });
    }

    private String rename(Shot s, String name) {
        if (!name.matches("[\\p{L}\\p{N} ._()-]{1,60}") || name.startsWith(".")) return "Use letters, numbers, spaces and - _ . ( )";
        Path to = s.path.resolveSibling(name + ".png");
        if (Files.exists(to)) return "There's already a picture called that";
        try {
            Files.move(s.path, to);
        } catch (IOException e) {
            return "Couldn't rename it";
        }
        client().modules.get(ScreenshotManager.class).renamed(s.name, name + ".png");
        chosen = null;
        refresh();
        return null;
    }

    /** The whole picture, as large as fits, or a moon while it loads. */
    private void picture(Ui ui, Shot s, float x, float y, float w, float h) {
        Thumb t = thumb(s);
        ui.c.rect(x, y, w, h, 3, Theme.alpha(Theme.background(), 0xC0));
        if (t.id == null) {
            if (t.failed) ui.c.textCentered(Face.REGULAR, 7.5f, "Can't be read", x + w / 2, y + h / 2, Theme.text2());
            else ui.waiting(x + w / 2, y + h / 2, 6);
            return;
        }
        float k = Math.min(w / t.width, h / t.height), pw = t.width * k, ph = t.height * k;
        ui.c.image(t.id, x + (w - pw) / 2, y + (h - ph) / 2, pw, ph, 0, 0, t.width, t.height, t.width, t.height, -1);
    }
}
