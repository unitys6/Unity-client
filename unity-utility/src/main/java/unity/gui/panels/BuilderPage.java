package unity.gui.panels;

import java.util.List;
import java.util.Locale;
import java.util.function.IntPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import unity.UnityClient;
import unity.builder.Bill;
import unity.builder.Builder;
import unity.builder.Design;
import unity.builder.Library;
import unity.builder.Progress;
import unity.builder.Site;
import unity.gui.components.DesignView;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.modules.player.BaseBuilder;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;

/** Choosing a design, seeing it from all sides, putting it somewhere, and watching it being built. */
public final class BuilderPage extends Page {
    private static final int WARN = 0xFFFFB454, GOOD = 0xFF63D69A;
    private final DesignView view = new DesignView();
    private String filter = "";
    private int layers = Integer.MAX_VALUE, looked;
    private Design last;
    private Site counted;
    private List<Bill.Line> bill = List.of();

    public BuilderPage() {
        super("Builder", "hammer", "builder");
    }

    @Override
    public String about() {
        return "Builds a design with your own keys, mouse and camera";
    }

    @Override
    public void closed() {
        view.close();
    }

    private static BaseBuilder module() {
        return UnityClient.get().modules.get(BaseBuilder.class);
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        BaseBuilder m = module();
        float list = Math.clamp(w * 0.27f, 116, 176);
        list(ui, m, x, y, list, h);
        x += list + 10;
        w -= list + 10;
        if (m.design() == null) {
            card(ui, x, y, w, h);
            if (m.loading()) ui.waiting(x + w / 2, y + h / 2, 8);
            else if (m.problem() != null) empty(ui, "That one can't be read", m.problem(), x, y, w, h);
            else empty(ui, "Choose a design", "One of those on the left, or your own: drop a .litematic, .schem or .nbt file onto this window.", x, y, w, h);
            return;
        }
        if (m.design() != last) {
            last = m.design();
            layers = Integer.MAX_VALUE;
            counted = null;
        }
        float side = Math.clamp(w * 0.38f, 150, 214), pw = w - side - 10, below = 98;
        preview(ui, m, x, y, pw, h - below - 8);
        progress(ui, m, x, y + h - below, pw, below);
        controls(ui, m, x + pw + 10, y, side, h);
    }

    // ------------------------------------------------------------ the designs

    private void list(Ui ui, BaseBuilder m, float x, float y, float w, float h) {
        filter = ui.textField("builder/filter", filter, "Find a design", x, y, w, 18, 40, "search");
        String wanted = filter.strip().toLowerCase(Locale.ROOT);
        List<Library.Entry> all = Library.all().stream().filter(e -> e.name().toLowerCase(Locale.ROOT).contains(wanted)).toList();
        float top = y + 24, room = h - 24 - 46, tall = 30;
        if (all.isEmpty()) empty(ui, "Nothing matches", "Try another word.", x, top, w, room);
        float at = ui.beginScroll("builder/list", x, top, w, room);
        for (int i = 0; i < all.size(); i++) {
            Library.Entry e = all.get(i);
            float ey = at + i * tall, ew = w - 8;
            if (!ui.c.visible(x, ey, ew, tall)) continue;
            String id = "builder/" + e.key();
            if (ui.click(id, x, ey, ew, tall - 4)) choose(ui, m, e);
            ui.entry(id, e.key().equals(m.key()), x, ey, ew, tall - 4);
            ui.c.icon(e.file() == null ? "blocks" : "package", x + 12, ey + 13, 9, Theme.accent2());
            ui.c.textMid(Face.SEMIBOLD, 8.4f, ui.c.fit(Face.SEMIBOLD, 8.4f, e.name(), ew - 30), x + 23, ey + 9, Theme.text());
            ui.c.textMid(Face.REGULAR, 7, e.file() == null ? "Comes with Unity" : e.file().substring(e.file().lastIndexOf('.') + 1) + ", " + Math.max(1, e.size() / 1024) + " KB", x + 23, ey + 18.5f, Theme.text2());
        }
        ui.endScroll(x, top, w, room, all.size() * tall);
        ui.c.wrapped(Face.REGULAR, 7, "Drop .litematic, .schem or .nbt files here to add them.", x + 2, y + h - 42, w - 4, 9, Theme.text2());
        if (ui.button("builder/folder", "Open folder", x, y + h - 19, w, 18)) {
            UnityClient.get().workers.io(() -> {
                try {
                    java.nio.file.Files.createDirectories(Library.folder());
                    Util.getPlatform().openPath(Library.folder());
                } catch (java.io.IOException e) {
                    UnityClient.LOG.warn("Can't open the folder", e);
                }
            });
        }
    }

    private static void choose(Ui ui, BaseBuilder m, Library.Entry e) {
        if (e.key().equals(m.key()) && m.design() != null) return;
        Builder b = m.builder;
        boolean open = b.site() != null && b.state() != Builder.State.DONE && b.progress().done() > 0;
        if (!open) m.choose(e.key());
        else ui.confirm("Leave this build?", b.site().design.name() + " isn't finished. What stands stays, but it won't go on by itself.", "Leave it", true, () -> m.choose(e.key()));
    }

    // ------------------------------------------------------------ what it looks like

    private void preview(Ui ui, BaseBuilder m, float x, float y, float w, float h) {
        Design d = m.design();
        DesignView.backdrop(ui, x, y, w, h);
        Site site = m.builder.site();
        Progress progress = m.builder.progress();
        // While it's being built, what's missing is drawn as if of glass.
        boolean building = site != null && site.design == d && progress.seen() && progress.done() > 0;
        IntPredicate missing = building ? cell -> progress.missing(site.turned(cell)) : null;
        int show = Math.min(layers, d.high());
        view.draw(ui, d, m.turns(), show, missing, building ? progress.done() : -1, x + 1, y + 1, w - 2, h - 20);
        String size = d.wide() + " × " + d.high() + " × " + d.deep();
        ui.c.textMid(Face.SEMIBOLD, 10, ui.c.fit(Face.SEMIBOLD, 10, d.name(), w - 60), x + 10, y + 13, Theme.text());
        ui.c.textMid(Face.REGULAR, 7.6f, ui.c.fit(Face.REGULAR, 7.6f, size + (d.author().isEmpty() || d.author().equals("Unity") ? "" : ", by " + d.author()), w - 60), x + 10, y + 25, Theme.text2());
        boolean free = m.builder.state() != Builder.State.BUILDING;
        if (ui.icon("builder/turn", "rotate-cw", x + w - 14, y + 14, 9, free ? "Turn it" : "Pause first to turn it") && free) m.turn();
        if (ui.icon("builder/mirror", "arrow-left-right", x + w - 32, y + 14, 9, free ? "Mirror it" : "Pause first to mirror it") && free) m.mirror();
        ui.label(Face.REGULAR, 7.4f, "Layers", x + 10, y + h - 10, Theme.text2());
        float moved = ui.slider("builder/layers", d.high() < 2 ? 1 : (show - 1f) / (d.high() - 1), x + 42, y + h - 10, w - 100);
        if (moved >= 0) layers = 1 + Math.round(moved * (d.high() - 1));
        ui.c.textRight(Face.MONO, 7.4f, show + " of " + d.high(), x + w - 10, y + h - 10, Theme.text2());
    }

    // ------------------------------------------------------------ how far it is

    private void progress(Ui ui, BaseBuilder m, float x, float y, float w, float h) {
        card(ui, x, y, w, h);
        Canvas c = ui.c;
        Builder b = m.builder;
        Progress p = b.progress();
        float ix = x + 12, iw = w - 24;
        if (p == null) {
            c.textMid(Face.SEMIBOLD, 9, "Not placed yet", ix, y + 16, Theme.text());
            c.wrapped(Face.REGULAR, 8, "Look at the ground where it should stand and press \"Put it here\". You'll see its outline in the world, and can still move and turn it.", ix, y + 26, iw, 10.5f, Theme.text2());
            return;
        }
        float part = ui.ease("builder/part", p.part(), 6);
        c.textMid(Face.SEMIBOLD, 15, Math.round(p.part() * 100) + "%", ix, y + 17, Theme.text());
        String state = switch (b.state()) {
            case BUILDING -> "Building";
            case PAUSED -> b.needs().isEmpty() ? "Paused" : "Waiting for blocks";
            case DONE -> "Done";
            default -> "";
        };
        int color = b.state() == Builder.State.DONE ? GOOD : b.state() == Builder.State.BUILDING ? Theme.accent2() : WARN;
        c.textRight(Face.SEMIBOLD, 8.5f, state, x + w - 12, y + 13, color);
        c.textRight(Face.REGULAR, 7.4f, time(b, p), x + w - 12, y + 23, Theme.text2());
        c.rect(ix, y + 30, iw, 5, 2.5f, Theme.veil(0.12f));
        if (part > 0.004f) {
            c.gradientH(ix, y + 30, Math.max(5, iw * part), 5, 2.5f, Theme.accent(), Theme.partner());
            c.glow(ix + iw * part, y + 32.5f, 9, Theme.fade(Theme.glow(), 0.5f));
        }
        float third = iw / 3;
        number(c, "Placed", p.done(), ix, y + 45, Theme.text());
        number(c, "Remaining", p.remaining(), ix + third, y + 45, Theme.text());
        number(c, p.left() > 0 ? "Couldn't place" : "In the way", p.left() > 0 ? p.left() : p.wrong(), ix + third * 2, y + 45, p.left() + p.wrong() > 0 ? WARN : Theme.text());
        List<String> lines = c.wrap(Face.REGULAR, 7.8f, p.seen() ? b.doing() : "Looking at what's there already", iw);
        for (int i = 0; i < Math.min(2, lines.size()); i++) c.textMid(Face.REGULAR, 7.8f, i == 1 && lines.size() > 2 ? lines.get(i) + "…" : lines.get(i), ix, y + 76 + i * 10, b.state() == Builder.State.PAUSED && !b.needs().isEmpty() ? WARN : Theme.text2());
    }

    private static String time(Builder b, Progress p) {
        int rate = b.perMinute();
        if (b.state() != Builder.State.BUILDING || rate == 0 || p.remaining() == 0) return p.all() + " blocks in all";
        int seconds = p.remaining() * 60 / rate;
        return "about " + (seconds < 90 ? Math.max(5, seconds / 5 * 5) + " seconds" : seconds < 5400 ? Math.round(seconds / 60f) + " minutes" : String.format(Locale.ROOT, "%.1f hours", seconds / 3600f)) + " left";
    }

    private static void number(Canvas c, String label, int n, float x, float y, int color) {
        c.textMid(Face.MONO, 11, String.format(Locale.ROOT, "%,d", n), x, y + 5, color);
        c.textMid(Face.REGULAR, 7.2f, label, x, y + 16, Theme.text2());
    }

    // ------------------------------------------------------------ what you can do

    private void controls(Ui ui, BaseBuilder m, float x, float y, float w, float h) {
        card(ui, x, y, w, h);
        Builder b = m.builder;
        Site site = b.site();
        float ix = x + 11, iw = w - 22, at = y + 11, half = (iw - 6) / 2;
        boolean building = b.state() == Builder.State.BUILDING;
        if (site == null || b.state() == Builder.State.DONE) {
            if (ui.button("builder/place", site == null ? "Put it here" : "Build another one here", ix, at, iw, 20, Theme.accent())) {
                m.place();
                UnityClient.mc().setScreen(null);
            }
            at += 26;
        } else {
            String go = building ? "Pause" : b.placed() > 0 || b.progress().done() > 0 ? "Resume (Untested)" : "Start (Untested)";
            if (ui.button("builder/go", go, ix, at, iw, 20, Theme.accent())) {
                if (building) b.pause("Paused");
                else {
                    UnityClient.mc().setScreen(null);
                    m.start();
                }
            }
            at += 25;
            if (ui.button("builder/here", "Put it here", ix, at, half, 17) && !building) {
                m.place();
                UnityClient.mc().setScreen(null);
            }
            if (ui.button("builder/cancel", "Cancel", ix + half + 6, at, half, 17)) ui.confirm("Cancel this build?", "It stops, and forgets where the design goes. What stands stays.", "Cancel it", true, m::cancel);
            at += 24;
            if (!building) at += move(ui, m, ix, at, iw);
        }
        ui.label(Face.REGULAR, 7.8f, "Speed", ix, at + 5, Theme.text2());
        ui.c.textRight(Face.MONO, 7.8f, m.speed.get() % 1 == 0 ? m.speed.i() + " blocks/s" : m.speed.get() + " blocks/s", x + w - 11, at + 5, Theme.text());
        float moved = ui.slider("builder/speed", (float) ((m.speed.get() - 1) / 9), ix + 3, at + 17, iw - 6);
        if (moved >= 0) {
            m.speed.set(Math.round((1 + moved * 9) * 2) / 2.0);
            UnityClient.get().config.markDirty();
        }
        at += 28;
        ui.rule(ix, at, iw);
        materials(ui, m, ix, at + 5, iw + 6, y + h - at - 10);
    }

    /** Six small buttons, one for each way. */
    private static float move(Ui ui, BaseBuilder m, float x, float y, float w) {
        Site s = m.builder.site();
        ui.label(Face.REGULAR, 7.8f, "Move it", x, y + 5, Theme.text2());
        ui.c.textRight(Face.MONO, 7.2f, s.corner.getX() + " " + s.corner.getY() + " " + s.corner.getZ(), x + w, y + 5, Theme.text2());
        String[] names = {"West", "East", "Up", "Down", "North", "South"};
        int[][] by = {{-1, 0, 0}, {1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, -1}, {0, 0, 1}};
        float each = (w - 8) / 3;
        for (int i = 0; i < 6; i++) {
            float bx = x + i % 3 * (each + 4), top = y + 12 + i / 3 * 18;
            if (ui.button("builder/move" + i, names[new int[] {0, 4, 2, 1, 5, 3}[i]], bx, top, each, 15)) {
                int[] d = by[new int[] {0, 4, 2, 1, 5, 3}[i]];
                int n = UnityClient.mc().hasShiftDown() ? 10 : 1;
                m.move(d[0] * n, d[1] * n, d[2] * n);
            }
        }
        return 12 + 36 + 6;
    }

    private void materials(Ui ui, BaseBuilder m, float x, float y, float w, float h) {
        Builder b = m.builder;
        Site site = b.site() != null ? b.site() : counted != null && counted.design == m.design() ? counted : new Site(m.design(), net.minecraft.core.BlockPos.ZERO, 0, false);
        // A large one takes a moment to count, so not in every frame.
        if (site != counted || ++looked % 40 == 0) {
            counted = site;
            Progress p = b.progress();
            bill = Bill.of(site, p == null ? i -> false : p::finished, BuilderPage::carried);
        }
        int short_ = (int) bill.stream().filter(l -> l.missing() > 0).count();
        ui.label(Face.SEMIBOLD, 8, "Materials", x, y + 6, Theme.text2());
        ui.c.textRight(Face.REGULAR, 7.4f, short_ == 0 ? "You have everything" : short_ == 1 ? "1 is missing" : short_ + " are missing", x + w - 6, y + 6, short_ == 0 ? GOOD : WARN);
        float top = y + 14, room = h - 14, tall = 16.5f, at = ui.beginScroll("builder/bill", x, top, w, room);
        for (int i = 0; i < bill.size(); i++) {
            Bill.Line l = bill.get(i);
            float ly = at + i * tall;
            if (!ui.c.visible(x, ly, w, tall)) continue;
            ui.c.item(new ItemStack(l.item()), x, ly + 1, 13, false);
            String count = l.left() == 0 ? "done" : Math.min(l.have(), l.left()) + " / " + l.left();
            float used = ui.c.width(Face.MONO, 7.4f, count);
            ui.c.textRight(Face.MONO, 7.4f, count, x + w - 9, ly + 8, l.left() == 0 ? Theme.text2() : l.missing() > 0 ? WARN : GOOD);
            ui.c.textMid(Face.REGULAR, 7.8f, ui.c.fit(Face.REGULAR, 7.8f, l.name(), w - used - 32), x + 17, ly + 8, Theme.text());
        }
        ui.endScroll(x, top, w, room, bill.size() * tall);
    }

    private static int carried(Item item) {
        if (Minecraft.getInstance().player == null) return 0;
        Inventory all = Minecraft.getInstance().player.getInventory();
        int n = 0;
        for (int i = 0; i < all.getContainerSize(); i++) if (all.getItem(i).is(item)) n += all.getItem(i).getCount();
        return n;
    }
}
