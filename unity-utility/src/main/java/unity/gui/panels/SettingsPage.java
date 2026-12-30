package unity.gui.panels;

import java.util.ArrayList;
import java.util.List;
import unity.UnityClient;
import unity.config.ProfileKind;
import unity.config.Profiles;
import unity.core.ClientOptions;
import unity.core.ConfigManager;
import unity.core.NotificationManager;
import unity.gui.components.ColorPicker;
import unity.gui.components.SettingRow;
import unity.gui.components.Ui;
import unity.gui.themes.Palette;
import unity.gui.themes.Theme;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;

/** Unity's own settings: general options, themes and profiles. */
public final class SettingsPage extends Page {
    private static final java.util.Map<String, Float> GROUPS = new java.util.HashMap<>();
    private int tab;
    private ProfileKind kind = ProfileKind.MODULES;
    private List<String> names;
    private String namesFor = "";
    private long namesAt;

    public SettingsPage() {
        super("Settings", "settings", "settings", "themes", "profiles");
    }

    @Override
    public String about() {
        return switch (tab) {
            case 0 -> "How Unity looks, sounds and speaks up";
            case 1 -> "Colours for every window and the HUD";
            default -> "Setups to switch between, share and back up";
        };
    }

    @Override
    public void show(String id) {
        tab = Math.max(0, ids.indexOf(id));
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        int next = ui.tabs("settings/tabs", List.of("General", "Themes", "Profiles"), tab, x, y);
        if (next != tab) client().layout.page = ids.get(tab = next);
        y += 28;
        h -= 28;
        switch (tab) {
            case 0 -> general(ui, x, y, w, h);
            case 1 -> themes(ui, x, y, w, h);
            default -> profiles(ui, x, y, w, h);
        }
    }

    private static void general(Ui ui, float x, float y, float w, float h) {
        List<ClientOptions.Group> groups = client().options.groups();
        float start = ui.beginScroll("settings/general", x, y, w + 5, h), each = (w - 14) / 2, rx = x + each + 9;
        // How it looks on the left, how it speaks up on the right.
        float left = group(ui, groups.get(0), x, start, each, 30);
        if (ui.button("settings/window", "Reset the window's size and place", x + 12, start + left - 27, each - 24, 18)) client().layout.resetWindow();
        float right = group(ui, groups.get(1), rx, start, each, 0) + 9;
        right += group(ui, groups.get(2), rx, start + right, each, 0) + 9;
        right += group(ui, groups.get(3), rx, start + right, each, 0);
        ui.endScroll(x, y, w + 5, h, Math.max(left, right) + 4);
    }

    /** One group of options on a panel; {@code more} is room left at its foot. Returns the height used. */
    private static float group(Ui ui, ClientOptions.Group group, float x, float y, float w, float more) {
        // Last frame's height: the panel goes under what's drawn on it.
        float tall = ui.ease("options/" + group.name(), GROUPS.getOrDefault(group.name(), 60f), 1000) + more;
        ui.panel(x, y, w, tall);
        ui.label(Face.SEMIBOLD, 8.4f, group.name(), x + 12, y + 13, Theme.text2());
        float used = 26 + SettingRow.all(ui, "options", group.settings(), x + 12, y + 26, w - 24);
        GROUPS.put(group.name(), used);
        return used + more;
    }

    private static void themes(Ui ui, float x, float y, float w, float h) {
        Canvas c = ui.c;
        int columns = Math.max(2, (int) (w / 190));
        float each = (w - (columns - 1) * 10) / columns, tall = 92;
        for (int i = 0; i < Theme.ALL.size(); i++) {
            Palette p = Theme.ALL.get(i);
            float cx = x + i % columns * (each + 10), cy = y + i / columns * (tall + 10);
            String id = "theme/" + p.name();
            if (ui.click(id, cx, cy, each, tall) && Theme.palette() != p) {
                Theme.use(p);
                client().config.markDirty();
            }
            float t = ui.ease(id, Theme.palette() == p ? 1 : ui.hover(id, cx, cy, each, tall) ? 0.4f : 0, 16);
            // A small window in the theme's own colours.
            c.gradientV(cx, cy, each, tall, 7, 0xFF000000 | p.background2(), 0xFF000000 | p.background());
            c.rect(cx + 10, cy + 10, each * 0.24f, tall - 38, 4, 0xFF000000 | p.panel());
            for (int k = 0; k < 3; k++) c.rect(cx + 15, cy + 17 + k * 9, each * 0.24f - 10, 3, 1.5f, 0xFF000000 | (k == 0 ? p.accent() : p.border()));
            for (int k = 0; k < 2; k++) {
                float ry = cy + 10 + k * 28;
                c.rect(cx + each * 0.24f + 16, ry, each * 0.76f - 26, 23, 4, 0xFF000000 | p.raised());
                c.rect(cx + each * 0.24f + 23, ry + 7, each * 0.3f, 3, 1.5f, 0xFF000000 | p.text());
                c.rect(cx + each * 0.24f + 23, ry + 14, each * 0.42f, 2, 1, 0xFF000000 | p.text2());
                c.moon(cx + each - 21, ry + 11.5f, 4.5f, k == 0 ? 1 : 0, 0xFF000000 | (k == 0 ? p.accent2() : p.disabled()));
            }
            c.textMid(Face.SEMIBOLD, 9.5f, p.name(), cx + 11, cy + tall - 13, 0xFF000000 | p.text());
            if (Theme.palette() == p) c.icon("check", cx + each - 16, cy + tall - 13, 10, 0xFF000000 | p.accent2());
            c.stroke(cx, cy, each, tall, 7, 0.75f + t * 0.5f, Theme.mix(0xFF000000 | p.border(), 0xFF000000 | p.accent(), t));
        }
        float at = y + (float) Math.ceil(Theme.ALL.size() / (double) columns) * (tall + 10) + 8;
        ui.label(Face.SEMIBOLD, 8.8f, "Your own accent", x, at + 5, Theme.text());
        c.textMid(Face.REGULAR, 8, "Replaces the theme's blue wherever it's used, HUD included.", x, at + 17, Theme.text2());
        ColorPicker.swatch(ui, "theme/accent", Theme.accent() | 0xFF000000, x + w - 26, at + 3, argb -> {
            Theme.customAccent(argb | 0xFF000000);
            client().config.markDirty();
        });
        if (Theme.customAccent() != 0 && ui.button("theme/reset", "Use the theme's", x + w - 122, at + 2, 88, 17)) {
            Theme.customAccent(0);
            client().config.markDirty();
        }
    }

    private void profiles(Ui ui, float x, float y, float w, float h) {
        Canvas c = ui.c;
        ConfigManager config = client().config;
        ProfileKind[] kinds = ProfileKind.values();
        kind = kinds[ui.segmented("profiles/kind", List.of("Modules", "HUD", "Keybinds", "Theme"), kind.ordinal(), x, y, Math.min(280, w - 180), 18)];
        if (ui.button("profiles/new", "New profile", x + w - 78, y, 78, 18, Theme.accent())) {
            ui.prompt("New " + kind.label.toLowerCase(java.util.Locale.ROOT).replace("hud", "HUD") + " profile", "", "Name", "Create", name -> done(config.create(kind, name), "Profile created", name));
        }
        if (ui.button("profiles/import", "Import", x + w - 144, y, 60, 18)) {
            String text = UnityClient.mc().keyboardHandler.getClipboard();
            ui.prompt("Import from the clipboard", "Imported", "Name", "Import", name -> done(config.profiles().importText(kind, name, text), "Profile imported", name));
        }
        y += 28;
        c.textMid(Face.REGULAR, 8, switch (kind) {
            case MODULES -> "Which modules are on, and their settings. HUD elements are in HUD profiles.";
            case HUD -> "HUD elements: which are on, where they sit and how they look.";
            case KEYBINDS -> "Every module's key.";
            case THEME -> "Theme and accent.";
        }, x, y + 4, Theme.text2());
        y += 16;
        h -= 44;
        // Files can change outside the game, so the list is read again now and then.
        String key = kind + config.active(kind);
        if (names == null || !key.equals(namesFor) || System.currentTimeMillis() - namesAt > 1000) {
            names = new ArrayList<>(config.profiles().names(kind));
            namesFor = key;
            namesAt = System.currentTimeMillis();
        }
        float at = ui.beginScroll("profiles/list", x, y, w, h), start = at;
        for (String name : List.copyOf(names)) {
            boolean active = name.equals(config.active(kind)), fixed = name.equals(Profiles.DEFAULT);
            String id = "profile/" + kind + "/" + name;
            ui.entry(id, active, x, at, w - 9, 28);
            c.moon(x + 15, at + 14, 5, active ? 1 : 0.05f, active ? Theme.accent2() : Theme.disabled());
            float nw = c.textMid(Face.SEMIBOLD, 9.5f, name, x + 28, at + 14, Theme.text());
            if (active) c.textMid(Face.REGULAR, 8, "In use, saves itself", x + 28 + nw + 10, at + 14, Theme.text2());
            float ix = x + w - 25, mid = at + 14;
            if (!fixed) {
                if (ui.icon(id + "/delete", "trash-2", ix, mid, 10, "Delete")) ui.confirm("Delete " + name + "?", active ? "It's in use: Default takes its place." : "It can't be brought back.", "Delete", true, () -> done(config.delete(kind, name), "Profile deleted", name));
                if (ui.icon(id + "/rename", "pencil", ix - 20, mid, 10, "Rename")) ui.prompt("Rename " + name, name, "Name", "Rename", to -> done(config.rename(kind, name, to), "Profile renamed", to));
            }
            if (ui.icon(id + "/copy", "copy", ix - 40, mid, 10, "Duplicate")) {
                if (active) config.save(true);
                report(config.profiles().duplicate(kind, name), "Profile duplicated", name);
            }
            if (ui.icon(id + "/export", "upload", ix - 60, mid, 10, "Copy to the clipboard, to share")) {
                if (active) config.save(true);
                String text = config.profiles().exportText(kind, name);
                if (text != null) UnityClient.mc().keyboardHandler.setClipboard(text);
                report(text == null ? "The file couldn't be read" : null, "Profile copied", name + " is on the clipboard");
            }
            if (!active && ui.button(id + "/use", "Use", ix - 118, mid - 8, 42, 16)) report(config.use(kind, name), null, name);
            at += 33;
        }
        ui.endScroll(x, y, w, h, at - start);
    }

    /** For prompts: shows success, or hands the problem back to the prompt. */
    private String done(String problem, String title, String text) {
        namesAt = 0;
        if (problem == null) client().notifications.post(NotificationManager.Type.SUCCESS, title, text);
        return problem;
    }

    private void report(String problem, String title, String text) {
        namesAt = 0;
        if (problem != null) client().notifications.post(NotificationManager.Type.ERROR, "That didn't work", problem);
        else if (title != null) client().notifications.post(NotificationManager.Type.SUCCESS, title, text);
    }
}
