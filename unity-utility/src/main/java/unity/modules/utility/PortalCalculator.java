package unity.modules.utility;

import unity.world.waypoints.Portals;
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

@ModuleInfo(id = "portal-calculator", name = "Portal Calculator", category = Category.UTILITY, icon = "arrow-left-right", description = "Where a portal built here comes out in the other dimension.")
public final class PortalCalculator extends TextHud {
    public PortalCalculator() {
        super(0, 0.1012f);
    }

    @Override
    protected boolean hasContent() {
        String here = UnityClient.get().session.dimension();
        return here.equals(Portals.OVERWORLD) || here.equals(Portals.NETHER);
    }

    @Override
    protected void rows(List<Row> out, boolean preview) {
        boolean nether = UnityClient.get().session.dimension().equals(Portals.NETHER);
        int x = mc.player.getBlockX(), z = mc.player.getBlockZ();
        out.add(new Row(nether ? "Overworld" : "Nether", (nether ? Portals.toOverworld(x) : Portals.toNether(x)) + ", " + (nether ? Portals.toOverworld(z) : Portals.toNether(z))));
    }
}
