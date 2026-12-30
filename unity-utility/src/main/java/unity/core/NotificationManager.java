package unity.core;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import unity.UnityClient;
import unity.core.ClientOptions.Place;
import unity.gui.animations.Anim;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;

/** Messages on the screen, and small cards for modules being switched. Safe to post from any thread. */
public final class NotificationManager {
    public enum Type {
        INFO("info"), SUCCESS("circle-check"), WARNING("triangle-alert"), ERROR("circle-x");

        final String icon;

        Type(String icon) {
            this.icon = icon;
        }

        public int color() {
            ClientOptions options = UnityClient.get().options;
            return switch (this) {
                case INFO -> options.infoColor.argb();
                case SUCCESS -> options.successColor.argb();
                case WARNING -> options.warningColor.argb();
                case ERROR -> options.errorColor.argb();
            };
        }
    }

    private static final int MAX = 5;
    private static final float WIDTH = 204, SMALL_WIDTH = 124, GAP = 6, MARGIN = 10;

    private static final class Note {
        final String icon, title;
        final int color;
        /** A module being switched: a small card instead of a message. */
        final boolean small;
        String text;
        /** The text broken into lines, worked out when it's first drawn. */
        List<String> lines;
        double life, age;
        float shown, y = Float.NaN;

        Note(String icon, String title, String text, int color, double life, boolean small) {
            this.icon = icon;
            this.title = title;
            this.text = text;
            this.color = color;
            this.life = life;
            this.small = small;
        }

        float width() {
            return small ? SMALL_WIDTH : WIDTH;
        }

        float height() {
            return small ? 30 : 24 + 10 * Math.max(1, lines == null ? 1 : lines.size());
        }
    }

    private final List<Note> notes = new ArrayList<>();
    private int posted;

    public void post(Type type, String title, String text) {
        post(type, title, text, type.color(), 0);
    }

    /** @param seconds how long it stays, or 0 for the usual time */
    public void post(Type type, String title, String text, int color, double seconds) {
        add(type, type.icon, title, text, color, seconds, false, true);
    }

    /** Without a sound. */
    public void quietly(Type type, String title, String text) {
        add(type, type.icon, title, text, type.color(), 0, false, false);
    }

    /** A module was switched by hand. */
    void switched(String name, boolean on) {
        add(on ? Type.SUCCESS : Type.INFO, on ? "check" : "x", name, on ? "Enabled" : "Disabled", on ? Theme.accent2() : Theme.text2(), 2.2, true, false);
    }

    private void add(Type type, String icon, String title, String text, int color, double seconds, boolean small, boolean heard) {
        UnityClient.mc().execute(() -> {
            posted++;
            ClientOptions options = UnityClient.get().options;
            if (!options.notifications.get()) return;
            double life = seconds > 0 ? seconds : options.notificationTime.get();
            for (Note note : notes) {
                // The same thing again (a module flicked on and off) refreshes the message instead of stacking.
                if (note.small == small && note.title.equals(title) && note.icon.equals(icon) && note.age < note.life) {
                    note.text = text;
                    note.lines = null;
                    note.life = note.age + life;
                    return;
                }
            }
            if (small) for (Note note : notes) if (note.small && note.title.equals(title)) note.life = Math.min(note.life, note.age);
            notes.add(new Note(icon, title, text, color, life, small));
            int staying = 0;
            for (int i = notes.size() - 1; i >= 0; i--) {
                Note note = notes.get(i);
                if (note.small == small && note.age < note.life && ++staying > MAX) note.life = note.age;
            }
            // A switch has its own sound.
            if (heard) UnityClient.get().sounds.notification(type);
        });
    }

    /** How many have been posted since start-up, shown or not. */
    public int posted() {
        return posted;
    }

    /** @param around what's on the HUD, to stay clear of */
    public void render(Canvas c, float width, float height, float dt, List<HudModule> around) {
        if (notes.isEmpty()) return;
        ClientOptions options = UnityClient.get().options;
        Map<Place, Float> next = new EnumMap<>(Place.class);
        for (Note note : notes) if (!note.small && note.lines == null) note.lines = lines(c, note.text);
        // From the oldest at the edge of the screen inwards, or the other way round from the bottom.
        for (Place place : Place.values()) {
            boolean up = place == Place.BOTTOM_RIGHT;
            for (int k = 0; k < notes.size(); k++) {
                Note note = notes.get(up ? notes.size() - 1 - k : k);
                if ((note.small ? options.togglePlace : options.place).get() != place) continue;
                float w = note.width(), h = note.height(), x = place == Place.TOP_CENTRE ? (width - w) / 2 : width - MARGIN - w;
                float edge = next.computeIfAbsent(place, p -> clear(around, x, w, width, height, up));
                float y = up ? edge - h : edge;
                note.age += dt;
                boolean leaving = note.age >= note.life;
                note.shown = Anim.approach(note.shown, leaving ? 0 : 1, leaving ? 12 : 10, dt);
                note.y = Float.isNaN(note.y) ? y : Anim.approach(note.y, y, 13, dt);
                float away = 1 - note.shown;
                if (note.small) small(c, note, x + away * 30, note.y, w, h);
                else if (place == Place.TOP_CENTRE) message(c, note, x, note.y - away * 14, w, h);
                else message(c, note, x + away * 36, note.y, w, h);
                next.put(place, edge + (up ? -1 : 1) * (h + GAP) * note.shown);
            }
        }
        notes.removeIf(note -> note.age >= note.life && note.shown < 0.01f);
    }

    private static List<String> lines(Canvas c, String text) {
        List<String> lines = c.wrap(Face.SEMIBOLD, 8.2f, text, WIDTH - 42);
        if (lines.size() <= 2) return lines;
        return List.of(lines.get(0), c.fit(Face.SEMIBOLD, 8.2f, String.join(" ", lines.subList(1, lines.size())), WIDTH - 42));
    }

    /** Where a stack starts: past whatever HUD elements are already at that edge of the screen. */
    private static float clear(List<HudModule> around, float x, float w, float width, float height, boolean up) {
        float edge = up ? height - MARGIN : MARGIN;
        for (boolean moved = true; moved; ) {
            moved = false;
            for (HudModule m : around) {
                if (!m.showing() || m.x(width) > x + w || m.x(width) + m.width() < x) continue;
                float top = m.y(height), bottom = top + m.height();
                if (up ? bottom > edge - 30 && top < edge && top > height / 2 : top < edge + 30 && bottom > edge && bottom < height / 2) {
                    edge = up ? top - GAP : bottom + GAP;
                    moved = true;
                }
            }
        }
        return edge;
    }

    private static void message(Canvas c, Note note, float x, float y, float w, float h) {
        c.pushAlpha(note.shown);
        c.shadow(x, y + 3, w, h, 7, 11, 0x60000000);
        c.glass(x, y, w, h, 7, Theme.alpha(Theme.mix(Theme.panel(), Theme.raised(), 0.4f), 0xB4), Theme.alpha(Theme.background(), 0xC8));
        c.strokeV(x, y, w, h, 7, 0.5f, Theme.veil(0.2f), Theme.veil(0.07f));
        // The bar down the left side carries the colour.
        c.glow(x + 2, y + h / 2, 15, Theme.fade(note.color, 0.3f));
        c.rect(x - 0.6f, y + 2.5f, 2, h - 5, 1, note.color);
        c.icon(note.icon, x + 17, y + h / 2, 12, Theme.mix(note.color, 0xFFFFFFFF, 0.25f));
        c.spaced(Face.SEMIBOLD, 6.8f, c.fit(Face.SEMIBOLD, 6.8f, note.title.toUpperCase(Locale.ROOT), w - 42, 0.09f), x + 31, y + 9.5f, 0.09f, Theme.mix(Theme.text2(), Theme.text(), 0.3f));
        for (int i = 0; i < note.lines.size(); i++) c.textMid(Face.SEMIBOLD, 8.2f, note.lines.get(i), x + 31, y + 20.5f + i * 10, Theme.text());
        time(c, note, x + 31, y + h - 3, w - 42, 0xD0);
        c.popAlpha();
    }

    private static void small(Canvas c, Note note, float x, float y, float w, float h) {
        c.pushAlpha(note.shown);
        c.shadow(x, y + 2, w, h, 7, 9, 0x58000000);
        c.glass(x, y, w, h, 7, Theme.alpha(Theme.panel(), 0xC0), Theme.alpha(Theme.background(), 0xD4));
        c.strokeV(x, y, w, h, 7, 0.5f, Theme.veil(0.18f), Theme.veil(0.07f));
        c.rect(x + 6, y + 6, 18, 18, 5, Theme.veil(0.09f));
        c.icon(note.icon, x + 15, y + 15, 10, note.color);
        c.textMid(Face.SEMIBOLD, 8.2f, c.fit(Face.SEMIBOLD, 8.2f, note.title, w - 38), x + 30, y + 9.5f, Theme.text());
        c.textMid(Face.REGULAR, 7, note.text, x + 30, y + 18.5f, Theme.text2());
        time(c, note, x + 30, y + h - 5, w - 38, 0xA0);
        c.popAlpha();
    }

    /** What's left of a message's time, as a thin line. */
    private static void time(Canvas c, Note note, float x, float y, float w, int alpha) {
        float left = (float) Math.max(0, 1 - note.age / note.life);
        c.rect(x, y, w * left, 1, 0.5f, Theme.alpha(Theme.text(), alpha));
    }
}
