package unity.modules.utility;

import net.minecraft.client.multiplayer.PlayerInfo;
import java.util.List;
import unity.UnityClient;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.hud.TextHud;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.setting.*;
import unity.utils.*;

@ModuleInfo(id = "ping", name = "Ping", category = Category.UTILITY, icon = "wifi", description = "Your connection's round trip as the server measures it.")
public final class Ping extends TextHud {
    public Ping() {
        super(0.2102f, 0.0389f);
    }

    /** In milliseconds, or -1 before the server has measured it. */
    public static int ping() {
        PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return info == null ? -1 : info.getLatency();
    }

    /** Amber and red for a slow connection, or 0. */
    static int color(int ping) {
        return ping > 250 ? 0xFFF2555A : ping > 120 ? 0xFFF5B83D : 0;
    }

    @Override
    protected void rows(List<Row> out, boolean preview) {
        int ping = ping();
        boolean local = mc.hasSingleplayerServer() && ping <= 0;
        out.add(new Row("Ping", local ? "local" : ping < 0 ? "-" : ping + " ms", color(ping)));
    }
}
