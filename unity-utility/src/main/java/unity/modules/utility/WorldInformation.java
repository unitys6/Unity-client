package unity.modules.utility;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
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

@ModuleInfo(id = "world-information", name = "World Information", category = Category.UTILITY, icon = "globe", description = "Dimension, biome, time, chunks and entities in one panel.")
public final class WorldInformation extends TextHud {
    private static final List<String> LINES = List.of("Dimension", "Biome", "Day and time", "Light", "Loaded chunks", "Entities", "Players", "FPS", "Ping", "Coordinates");
    private final MultiSetting lines = add(new MultiSetting("Lines", "What the panel lists.", LINES, java.util.Set.of("Dimension", "Biome", "Day and time", "Loaded chunks", "Entities", "Players")));

    public WorldInformation() {
        super(0.8199f, 0.2415f, true);
    }

    public static String biome() {
        return mc.level.getBiome(mc.player.blockPosition()).unwrapKey().map(k -> Format.block(k.identifier().getPath())).orElse("Unknown");
    }

    @Override
    protected void rows(List<Row> out, boolean preview) {
        for (String line : LINES) if (lines.has(line)) out.add(new Row(line, value(line)));
        if (out.isEmpty()) out.add(new Row("World Information", "No lines chosen"));
    }

    private static String value(String line) {
        return switch (line) {
            case "Dimension" -> unity.core.Session.dimensionName(UnityClient.get().session.dimension());
            case "Biome" -> biome();
            case "Day and time" -> {
                long time = mc.level.getDayTime(), minutes = (time % 24000 + 6000) % 24000 * 60 / 1000;
                yield "Day " + (time / 24000 + 1) + ", " + String.format("%02d:%02d", minutes / 60, minutes % 60);
            }
            case "Light" -> String.valueOf(mc.level.getMaxLocalRawBrightness(mc.player.blockPosition()));
            case "Loaded chunks" -> String.valueOf(mc.level.getChunkSource().getLoadedChunksCount());
            case "Entities" -> {
                int all = 0, living = 0;
                for (Entity e : mc.level.entitiesForRendering()) {
                    all++;
                    if (e instanceof LivingEntity && !(e instanceof Player)) living++;
                }
                yield all + " (" + living + " mobs)";
            }
            case "Players" -> mc.level.players().size() + " near, " + mc.getConnection().getOnlinePlayers().size() + " online";
            case "FPS" -> String.valueOf(mc.getFps());
            case "Ping" -> Ping.ping() < 0 ? "-" : Ping.ping() + " ms";
            default -> Format.coords(mc.player.getX(), mc.player.getY(), mc.player.getZ());
        };
    }
}
