package unity.modules.diagnostics;

import java.util.ArrayDeque;
import unity.UnityClient;
import unity.core.NotificationManager;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.networking.ServerClock;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;
import unity.utils.Format;

@ModuleInfo(id = "server-health", name = "Server Health", category = Category.DIAGNOSTICS, icon = "server", shelved = true, description = "How the server is doing: its tick rate, when it stops answering and when it puts you back.")
public final class ServerHealth extends HudModule {
    private static final int GOOD = 0xFF3DD68C, SLOW = 0xFFF5B83D, BAD = 0xFFF2555A;
    private final NumberSetting silence = add(new NumberSetting("Warn after silence", "Tells you when nothing has arrived for this long.", 3, 1, 20, 1, " s"));
    private final BoolSetting details = add(new BoolSetting("Details", "Tick rate, last packet and corrections, each on a line.", false));
    /** When the server moved the player back, over the last minute. */
    private final ArrayDeque<Long> corrections = new ArrayDeque<>();
    private boolean warned;

    public ServerHealth() {
        super(0.5f, 0.0992f);
        on(Events.Correction.class, e -> corrections.addLast(System.currentTimeMillis()));
        on(Events.WorldChange.class, e -> corrections.clear());
        on(Events.Tick.class, e -> {
            while (!corrections.isEmpty() && System.currentTimeMillis() - corrections.getFirst() > 60_000) corrections.removeFirst();
            boolean quiet = clock().quiet() > silence.get();
            if (quiet && !warned) UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "The server has gone quiet", "Nothing received for " + silence.i() + " s");
            warned = quiet;
        });
    }

    private static ServerClock clock() {
        return UnityClient.get().clock;
    }

    private int color() {
        double rate = clock().rate();
        if (clock().quiet() > silence.get() || rate >= 0 && rate < 15) return BAD;
        return clock().quiet() > 1.2 || rate >= 0 && rate < 18 || !corrections.isEmpty() ? SLOW : GOOD;
    }

    /** The state in a few words, worst thing first. */
    private String state() {
        double quiet = clock().quiet(), rate = clock().rate();
        if (quiet > 1.2) return "Silent for " + Format.number(quiet, 1) + " s";
        if (rate >= 0 && rate < 18) return "Slow, " + clock().text() + " tps";
        if (!corrections.isEmpty()) return "Put you back " + corrections.size() + (corrections.size() == 1 ? " time" : " times");
        return rate < 0 ? "Measuring" : "Steady, " + clock().text() + " tps";
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        width = Math.max(96, 20 + c.width(Face.SEMIBOLD, 8.4f, state()) + pad());
        height = 28 + (details.get() ? 33 : 0);
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        int color = color();
        c.rect(0, 5, 2, height - 10, 1, color);
        c.icon("server", 12, 9.5f, 8, label());
        c.spaced(Face.SEMIBOLD, 6.6f, "SERVER", 19, 9.5f, 0.1f, label());
        c.glow(12, 20, 7, Theme.fade(color, 0.5f));
        c.circle(12, 20, 1.8f, color);
        c.textMid(Face.SEMIBOLD, 8.4f, state(), 19, 20, Theme.mix(color, text(), 0.25f));
        if (!details.get()) return;
        row(c, "Tick rate", clock().text() + " tps", 33);
        row(c, "Last packet", clock().quiet() < 1 ? "now" : Format.number(clock().quiet(), 1) + " s ago", 43);
        row(c, "Put back, last minute", String.valueOf(corrections.size()), 53);
    }

    private void row(Canvas c, String label, String value, float y) {
        c.textMid(Face.REGULAR, 7.4f, label, 9, y, label());
        c.textRight(Face.SEMIBOLD, 7.4f, value, width - 8, y, text());
    }

    @Override
    protected void onEnable() {
        warned = false;
        corrections.clear();
    }

    @Override
    public String status() {
        return clock().rate() < 0 ? null : clock().text();
    }
}
