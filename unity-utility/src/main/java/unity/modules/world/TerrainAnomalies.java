package unity.modules.world;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.world.phys.AABB;
import unity.core.NotificationManager;
import unity.UnityClient;
import unity.events.Events;
import unity.gui.clickgui.UnityScreen;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.WorldLabels;
import unity.setting.*;
import unity.utils.*;
import unity.world.WorldIntel;
import unity.world.analysis.*;

@ModuleInfo(id = "terrain-anomalies", name = "Terrain Anomaly Detector", category = Category.WORLD, icon = "triangle-alert", description = "Looks for tunnels, shafts, flattened ground and other shapes nature rarely makes, with how sure it is.")
public final class TerrainAnomalies extends Module {
    private final NumberSetting sure = add(new NumberSetting("Confidence", "Only mentions findings at least this certain.", 60, 10, 95, 5, "%"));
    private final BoolSetting mark = add(new BoolSetting("Mark in world", "Outlines findings and labels them. Large caves, cliffs and level ground are only in the list.", true));
    private final NumberSetting distance = add(new NumberSetting("Mark distance", "How far away they're marked.", 96, 16, 256, 16, " m"));
    private final BoolSetting notify = add(new BoolSetting("Notify", "Says when something new turns up.", true));
    private final Set<String> told = new HashSet<>();
    /** The nearest get a name; the box says enough for the others. */
    private static final int NAMED = 4;
    /** What's marked, the nearest first. */
    private List<RegionAnalyzer.Finding> near = List.of();
    private int clock;

    public TerrainAnomalies() {
        add(new ActionSetting("Findings", "The full list, with explanations.", "Open", () -> UnityScreen.open("anomalies")));
        on(Events.WorldChange.class, e -> {
            told.clear();
            near = List.of();
        });
        on(Events.Tick.class, e -> {
            if (++clock % 40 == 0) tell();
            if (clock % 10 == 0) near = near();
        });
        on(Events.WorldRender.class, e -> {
            if (!mark.get()) return;
            e.canvas().throughWalls(false);
            for (RegionAnalyzer.Finding f : near) {
                int[] b = f.box();
                e.canvas().edges(new AABB(b[0], b[1], b[2], b[3] + 1, b[4] + 1, b[5] + 1), 1.5f, color(f));
            }
        });
        on(Events.HudRender.class, e -> {
            if (!mark.get()) return;
            for (RegionAnalyzer.Finding f : near.subList(0, Math.min(NAMED, near.size()))) {
                e.labels().add(f.kind() + "/" + f.centreX() + "/" + f.centreZ(), f.centreX() + 0.5, f.box()[4] + 1.5, f.centreZ() + 0.5, f.title(), Math.round(f.confidence() * 100) + "% sure", color(f), WorldLabels.Mark.DOT, 1);
            }
        });
    }

    public static int color(RegionAnalyzer.Finding f) {
        return f.confidence() > 0.8f ? 0xFFF5B83D : 0xFF45B6FF;
    }

    public boolean certain(RegionAnalyzer.Finding f) {
        return certain(f.confidence());
    }

    /** @param confidence 0 to 1 */
    public boolean certain(float confidence) {
        return confidence >= least();
    }

    /** What the Confidence setting asks for, 0 to 1. */
    public float least() {
        return sure.f() / 100;
    }

    private List<RegionAnalyzer.Finding> near() {
        double max = distance.get() * distance.get();
        boolean dug = UnityClient.get().modules.get(WorldFinds.class).showsDigs(), filled = UnityClient.get().modules.get(HoleEsp.class).showsFilled();
        return UnityClient.get().world.findings().stream().filter(f -> certain(f) && !f.natural() && !(dug && dug(f)) && !(filled && f.kind() == Evidence.Kind.FILLED))
            .filter(f -> mc.player.distanceToSqr(f.centreX(), mc.player.getY(), f.centreZ()) < max)
            .sorted(java.util.Comparator.comparingDouble(f -> mc.player.distanceToSqr(f.centreX(), mc.player.getY(), f.centreZ()))).limit(24).toList();
    }

    /** Drawn and named by World Finds, when that's on. */
    private static boolean dug(RegionAnalyzer.Finding f) {
        return f.kind() == Evidence.Kind.TUNNEL || f.kind() == Evidence.Kind.STAIRS || f.kind() == Evidence.Kind.SHAFT || f.kind() == Evidence.Kind.ROOM;
    }

    private void tell() {
        int fresh = 0;
        RegionAnalyzer.Finding first = null;
        for (RegionAnalyzer.Finding f : UnityClient.get().world.findings()) {
            // By place, roughly: a finding's box shifts as neighbouring chunks come in.
            if (!certain(f) || f.natural() || !told.add(f.kind() + "," + (f.centreX() >> 6) + "," + (f.centreZ() >> 6))) continue;
            fresh++;
            if (first == null) first = f;
        }
        if (first == null || !notify.get()) return;
        UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "Unusual terrain detected",
            first.title() + " at " + first.centreX() + ", " + first.centreZ() + (fresh > 1 ? " and " + (fresh - 1) + " more" : ""));
    }

    @Override
    public String status() {
        return near.isEmpty() ? null : near.size() + " near";
    }
}
