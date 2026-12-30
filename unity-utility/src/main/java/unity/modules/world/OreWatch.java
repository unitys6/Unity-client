package unity.modules.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import unity.hud.HudModule;
import unity.UnityClient;
import unity.events.Events;
import unity.gui.clickgui.UnityScreen;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.*;
import unity.rendering.fonts.Face;
import unity.setting.*;
import unity.utils.*;
import unity.world.WorldIntel;
import unity.world.analysis.*;

/**
 * Ore statistics of the chunks the server has sent. It shows amounts, densities and heights, never the
 * position of a single ore, and says so when a server disguises its ores.
 */
@ModuleInfo(id = "ore-watch", name = "OreWatch", category = Category.WORLD, icon = "gem", shelved = true, description = "How much ore the chunks around you hold and at which heights. Says so when the server hides its ores.")
public final class OreWatch extends HudModule {
    public static final List<String> ORES = List.of("diamond", "ancient debris", "emerald", "gold", "lapis", "redstone", "iron", "copper", "coal", "nether gold", "nether quartz");
    private static final Map<String, Integer> COLORS = new LinkedHashMap<>();

    static {
        int[] rgb = {0xFF5DE8D4, 0xFFC98B6B, 0xFF3DD68C, 0xFFF5B83D, 0xFF4F7DFF, 0xFFF2555A, 0xFFE3C3A8, 0xFFE8875A, 0xFF8796AD, 0xFFFFD36B, 0xFFF1F5FC};
        for (int i = 0; i < rgb.length; i++) COLORS.put(ORES.get(i), rgb[i]);
    }

    private final MultiSetting ores = add(new MultiSetting("Ores", "Which to list.", ORES, java.util.Set.of("diamond", "ancient debris", "emerald", "gold", "iron")));
    private final NumberSetting radius = add(new NumberSetting("Radius", "Chunks around you that are counted.", 2, 0, 8, 1, ""));
    private final BoolSetting overlay = add(new BoolSetting("Density overlay", "Outlines nearby chunks by how rich they are, as a whole.", false));
    private final List<Map.Entry<String, Integer>> counts = new ArrayList<>();
    private int chunks, hidden;

    public OreWatch() {
        super(0.8166f, 0.5038f);
        add(new ActionSetting("Charts", "Heights, densities and comparisons.", "Open", () -> UnityScreen.open("ores")));
        on(Events.WorldRender.class, e -> {
            if (!overlay.get()) return;
            int px = mc.player.chunkPosition().x, pz = mc.player.chunkPosition().z, r = Math.max(1, radius.i());
            e.canvas().throughWalls(false);
            for (int x = px - r; x <= px + r; x++) {
                for (int z = pz - r; z <= pz + r; z++) {
                    ChunkReport report = UnityClient.get().world.report(x, z);
                    if (report == null || report.obfuscated) continue;
                    int n = 0;
                    for (String ore : ORES) if (ores.has(ore)) n += report.ore(ore);
                    int color = Theme.mix(Theme.alpha(Theme.border(), 0x60), 0xFFF5B83D, Math.min(1, n / 120f));
                    double y = mc.player.getY() + 0.05, a = x * 16 + 0.4, b = z * 16 + 0.4;
                    e.canvas().line(a, y, b, a + 15.2, y, b, 2, color);
                    e.canvas().line(a + 15.2, y, b, a + 15.2, y, b + 15.2, 2, color);
                    e.canvas().line(a + 15.2, y, b + 15.2, a, y, b + 15.2, 2, color);
                    e.canvas().line(a, y, b + 15.2, a, y, b, 2, color);
                }
            }
        });
    }

    public static int color(String ore) {
        return COLORS.getOrDefault(ore, 0xFFB9C4D9);
    }

    public static String label(String ore) {
        return Format.block(ore);
    }

    private void count() {
        counts.clear();
        chunks = hidden = 0;
        Map<String, Integer> sum = new LinkedHashMap<>();
        int px = mc.player.chunkPosition().x, pz = mc.player.chunkPosition().z, r = radius.i();
        for (int x = px - r; x <= px + r; x++) {
            for (int z = pz - r; z <= pz + r; z++) {
                ChunkReport report = UnityClient.get().world.report(x, z);
                if (report == null) continue;
                if (report.obfuscated) {
                    hidden++;
                    continue;
                }
                chunks++;
                for (String ore : ORES) if (ores.has(ore) && report.ore(ore) > 0) sum.merge(ore, report.ore(ore), Integer::sum);
            }
        }
        counts.addAll(sum.entrySet());
        counts.sort(Comparator.comparingInt(e -> -e.getValue()));
    }

    @Override
    protected boolean growsDown() {
        return true;
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        count();
        width = 124 + pad() * 2;
        height = 14 + Math.max(1, counts.size()) * 11 + pad() * 2 - 3;
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        float x = pad(), y = pad() + 4;
        c.textMid(Face.SEMIBOLD, 8.5f, "OreWatch", x, y, text());
        c.textRight(Face.REGULAR, 7, chunks + (chunks == 1 ? " chunk" : " chunks"), width - pad(), y, label());
        y += 13;
        if (counts.isEmpty()) {
            c.textMid(Face.REGULAR, 7.5f, hidden > 0 ? "This server hides its ores" : chunks == 0 ? "Analysing..." : "None of the chosen ores", x, y, label());
            return;
        }
        int top = counts.getFirst().getValue();
        for (Map.Entry<String, Integer> e : counts) {
            c.textMid(Face.REGULAR, 7.5f, label(e.getKey()), x, y, label());
            c.rect(x + 58, y - 1.5f, 40, 3, 1.5f, Theme.raised());
            c.rect(x + 58, y - 1.5f, Math.max(3, 40f * e.getValue() / top), 3, 1.5f, color(e.getKey()));
            c.textRight(face(), 8, String.valueOf(e.getValue()), width - pad(), y, text());
            y += 11;
        }
    }
}
