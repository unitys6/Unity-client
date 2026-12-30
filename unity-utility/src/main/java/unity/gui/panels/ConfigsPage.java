package unity.gui.panels;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import net.minecraft.util.Util;
import unity.UnityClient;
import unity.config.Configs;
import unity.config.ProfileKind;
import unity.config.Ready;
import unity.config.OnlinePreset;
import java.util.concurrent.CompletableFuture;
import unity.core.NotificationManager.Type;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;

/** Whole setups: those that come with Unity, and your own to save, load and share. */
public final class ConfigsPage extends Page {
    /** The longest message Discord takes without Nitro. */
    private static final int DISCORD = 2000;
    private static final float GAP = 7, CARD = 45, LINE = 33;
    /** What's taken from a config when it's loaded. */
    private final Set<ProfileKind> wanted = EnumSet.allOf(ProfileKind.class);
    private List<Configs.Entry> list = List.of();
    private long read;
    private CompletableFuture<List<OnlinePreset>> online;

    public ConfigsPage() {
        super("Configs", "save", "configs");
    }

    @Override
    public String about() {
        return "Your whole setup in one file: save it, load it, share it";
    }

    @Override
    public void show(String id) {
        read = 0;
    }

    private static Configs configs() {
        return client().config.configs;
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        // Files can change outside the game, so the list is read again now and then.
        if (System.currentTimeMillis() - read > 1000) {
            list = configs().all();
            read = System.currentTimeMillis();
        }
        float top = y;
        if (ui.button("configs/online", online == null ? "Online" : "Back", x + w - 62, top, 62, 16))
            online = online == null ? OnlinePreset.fetch() : null;
        top += caption(ui, online == null ? "Ready to go" : "Official HUD presets", x, top) + 3;
        int across = w > 420 ? 3 : 2;
        float cw = (w - GAP * (across - 1)) / across;
        if (online == null) {
            Ready[] ready = Ready.values();
            for (int i = 0; i < ready.length; i++) ready(ui, ready[i], x + i % across * (cw + GAP), top + i / across * (CARD + GAP), cw);
            top += (ready.length + across - 1) / across * (CARD + GAP) + 5;
        } else {
            boolean finished = online.isDone();
            boolean failed = finished && online.isCompletedExceptionally();
            var items = !finished || failed ? List.<OnlinePreset>of() : online.getNow(List.of());
            if (items.isEmpty()) ui.label(Face.REGULAR, 8, failed ? "Unavailable. Go back to retry." :
                online.isDone() ? "No presets available" : "Loading presets…", x, top + 10, Theme.text2());
            for (int i = 0; i < items.size(); i++) {
                var item = items.get(i);
                float left = x + i % across * (cw + GAP), row = top + i / across * (CARD + GAP);
                String id = "configs/online/" + item.name();
                boolean clicked = ui.click(id, left, row, cw, CARD);
                ui.entry(id, false, left, row, cw, CARD);
                ui.c.icon(item.icon, left + 14, row + 13, 10, Theme.accent2());
                ui.label(Face.SEMIBOLD, 9, item.title, left + 25, row + 13, Theme.text());
                ui.c.wrapped(Face.REGULAR, 7.2f, item.about, left + 8, row + 22, cw - 14, 9, Theme.text2());
                if (clicked) ui.confirm("Apply " + item.title + "?", item.about, "Apply", false,
                    () -> report(item.apply(), item.title + " applied", "Go back restores your previous setup"));
            }
            top += Math.max(1, (items.size() + across - 1) / across) * (CARD + GAP) + 5;
        }

        ui.label(Face.SEMIBOLD, 8, "Yours", x, top + 9, Theme.text2());
        float bx = x + w - 92;
        if (ui.button("configs/new", "Save as config", bx, top, 92, 18, Theme.accent())) ui.prompt("Save everything as it is now", "", "Name", "Save", name -> done(configs().create(name), "Config saved", name));
        bx -= 58;
        if (ui.button("configs/import", "Import", bx, top, 52, 18)) {
            String text = UnityClient.mc().keyboardHandler.getClipboard();
            ui.prompt("Import the code you copied", configs().free("Imported"), "Name", "Import", name -> done(configs().add(name, text), "Config added", name + ". Press Load to use it"));
        }
        if (ui.icon("configs/folder", "folder", bx - 13, top + 9, 10, "Open the folder")) folder();
        top += 25;

        float below = 21, room = y + h - top - below - 6;
        if (list.isEmpty()) empty(ui, "No configs yet", "Save as config keeps everything as it is now: modules, HUD, keys and theme. Or drop a friend's file onto this window.", x, top, w, room);
        else {
            float at = ui.beginScroll("configs/list", x, top, w, room);
            for (int i = 0; i < list.size(); i++) line(ui, list.get(i), x, at + i * LINE, w - 9);
            ui.endScroll(x, top, w, room, list.size() * LINE);
        }
        below(ui, x, y + h - below, w, below);
    }

    // ------------------------------------------------------------ those that come with Unity

    private void ready(Ui ui, Ready r, float x, float y, float w) {
        Canvas c = ui.c;
        String id = "configs/ready/" + r;
        boolean clicked = ui.click(id, x, y, w, CARD);
        ui.entry(id, false, x, y, w, CARD);
        c.icon(r.icon, x + 14, y + 13, 10, Theme.accent2());
        ui.label(Face.SEMIBOLD, 9, r.title, x + 25, y + 13, Theme.text());
        c.wrapped(Face.REGULAR, 7.2f, r.about, x + 8, y + 22.5f, w - 14, 9, Theme.text2());
        if (!clicked) return;
        Runnable use = () -> {
            String problem = r.use();
            report(problem, r.title + " is set up", "Go back, at the bottom of Configs, brings your old setup back");
        };
        if (r == Ready.FRESH) ui.confirm("Start fresh?", "All modules and the HUD go back to how they come. You can go back once.", "Start fresh", true, use);
        else use.run();
    }

    // ------------------------------------------------------------ your own

    private void line(Ui ui, Configs.Entry e, float x, float y, float w) {
        Canvas c = ui.c;
        if (!c.visible(x, y, w, 28)) return;
        String id = "configs/" + e.name();
        boolean here = e.name().equals(configs().current());
        ui.entry(id, here, x, y, w, 28);
        c.moon(x + 15, y + 14, 5, here ? 1 : 0.05f, here ? Theme.accent2() : Theme.disabled());
        float right = x + w - 15, mid = y + 14, room = w - 190;
        c.textMid(Face.SEMIBOLD, 9.2f, c.fit(Face.SEMIBOLD, 9.2f, e.name(), room), x + 28, y + 9.5f, Theme.text());
        c.textMid(Face.REGULAR, 7.2f, c.fit(Face.REGULAR, 7.2f, Configs.words(e.parts()) + "  ·  " + ago(e.changed()), room), x + 28, y + 20, Theme.text2());
        if (ui.icon(id + "/delete", "trash-2", right, mid, 10, "Delete")) ui.confirm("Delete " + e.name() + "?", "It can't be brought back. What's on now stays as it is.", "Delete", true, () -> done(configs().delete(e.name()), "Config deleted", e.name()));
        if (ui.icon(id + "/rename", "pencil", right - 20, mid, 10, "Rename")) ui.prompt("Rename " + e.name(), e.name(), "Name", "Rename", to -> done(configs().rename(e.name(), to), "Config renamed", to));
        if (ui.icon(id + "/share", "copy", right - 40, mid, 10, "Copy its code, to share. Your commands and hidden words stay out of it")) {
            String text = configs().share(e.name());
            if (text != null) UnityClient.mc().keyboardHandler.setClipboard(text);
            report(text == null ? "The file couldn't be read" : null, "Code copied", text == null || text.length() <= DISCORD ? "Paste it to a friend. They copy it and press Import" : "It's too long for one Discord message. Send the file from the folder instead");
        }
        if (ui.icon(id + "/save", "save", right - 60, mid, 10, "Save how it is now over it")) ui.confirm("Save over " + e.name() + "?", "It becomes everything as you have it now.", "Save", false, () -> done(configs().replace(e.name()), "Config saved", e.name()));
        if (ui.button(id + "/load", "Load", right - 118, mid - 8, 44, 16)) load(e.name());
    }

    private void load(String name) {
        Configs.Loaded done = configs().load(name, wanted);
        report(done.problem(), name + " is loaded", done.skipped() == 0 ? "Go back, at the bottom of Configs, brings your old setup back" : done.skipped() + " values weren't valid and were left at their defaults");
    }

    // ------------------------------------------------------------ the bottom line

    private void below(Ui ui, float x, float y, float w, float h) {
        float cx = x + ui.label(Face.REGULAR, 7.6f, "Load", x, y + 10.5f, Theme.text2()) + 7;
        for (ProfileKind kind : ProfileKind.values()) {
            cx += ui.chip("configs/part/" + kind, kind.label, wanted.contains(kind), cx, y + 3, () -> {
                if (!wanted.remove(kind)) wanted.add(kind);
            }) + 4;
        }
        Configs.Before before = configs().before();
        if (before == null) return;
        if (ui.button("configs/undo", "Go back", x + w - 58, y + 2, 58, 17)) report(configs().undo(), "Your old setup is back", "As it was before " + before.loaded());
        float room = x + w - 66 - cx - 8;
        if (room > 50) ui.c.textRight(Face.REGULAR, 7.4f, ui.c.fit(Face.REGULAR, 7.4f, "to before " + before.loaded() + ", " + ago(before.at()), room), x + w - 66, y + 10.5f, Theme.text2());
    }

    private static String ago(long at) {
        long min = Math.max(0, System.currentTimeMillis() - at) / 60_000;
        if (min < 1) return "just now";
        if (min < 60) return min + " min ago";
        if (min < 48 * 60) return min / 60 + " h ago";
        return min / 1440 + " days ago";
    }

    private static void folder() {
        client().workers.io(() -> {
            try {
                java.nio.file.Files.createDirectories(configs().folder());
                Util.getPlatform().openPath(configs().folder());
            } catch (java.io.IOException e) {
                UnityClient.LOG.warn("Can't open the folder", e);
            }
        });
    }

    /** For prompts: shows success, or hands the problem back to the prompt. */
    private String done(String problem, String title, String text) {
        read = 0;
        if (problem == null) client().notifications.post(Type.SUCCESS, title, text);
        return problem;
    }

    private void report(String problem, String title, String text) {
        read = 0;
        client().notifications.post(problem == null ? Type.SUCCESS : Type.ERROR, problem == null ? title : "That didn't work", problem == null ? text : problem);
    }
}
