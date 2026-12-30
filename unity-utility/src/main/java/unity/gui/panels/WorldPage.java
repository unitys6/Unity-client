package unity.gui.panels;

import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import unity.UnityClient;
import unity.gui.components.MapView;
import unity.gui.components.Progress;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.modules.Module;
import unity.world.WorldIntel;

/** World intelligence: ChunkSleuth, CaveMapper, OreWatch, anomalies, comparison, history, the base book and remembered chests as tabs. */
public final class WorldPage extends Page {
    private static final List<String> TABS = List.of("Sus Chunk", "CaveMapper", "OreWatch", "Anomalies", "Compare", "History", "Bases", "Chests");
    /** The ones that are in the list. OreWatch and the remembered chests left the menu, their pages can still be asked for by name. */
    private static final int[] SHOWN = {0, 1, 3, 4, 5, 6};
    private static final int SLEUTH = 0, HISTORY = 5, BASES = 6, CHESTS = 7;
    /** One map for all tabs, so that it stays where it was. */
    final MapView map = new MapView();
    /** The chosen chunk and the one it's compared with, as {x, z}, or null. */
    int[] chosen, pinned;
    private final SleuthTab sleuth = new SleuthTab(this);
    private final CaveTab caves = new CaveTab(this);
    private final OreTab ores = new OreTab(this);
    private final AnomalyTab anomalies = new AnomalyTab(this);
    private final CompareTab compare = new CompareTab(this);
    private final HistoryTab history = new HistoryTab(this);
    private final BasesTab bases = new BasesTab();
    private final ChestsTab chests = new ChestsTab();
    private int tab;

    public WorldPage() {
        super("World Intel", "scan-search", "sleuth", "map", "ores", "anomalies", "compare", "history", "bases", "chests");
    }

    @Override
    public String about() {
        return switch (tab) {
            case 0 -> "What each chunk is made of, and what looks out of place";
            case 1 -> "The surface, the caves, and what changed since you were here";
            case 2 -> "How much ore there is, how deep, and where it's richest";
            case 3 -> "Shapes that nature rarely makes";
            case 4 -> "Two chunks side by side, or one then and now";
            case 5 -> "Everything that stood out here, with when";
            case 6 -> "Every base that was found, with a picture and your notes";
            default -> "What was in each chest when you last closed it";
        };
    }

    @Override
    public void show(String id) {
        tab = Math.max(0, ids.indexOf(id));
    }

    @Override
    public void closed() {
        map.close();
        bases.close();
    }

    private void go(int to) {
        tab = to;
        client().layout.page = ids.get(tab);
    }

    /** Shows a chunk and everything about it. */
    void open(int x, int z) {
        chosen = new int[] {x, z};
        map.look(x * 16 + 8, z * 16 + 8);
        sleuth.single();
        go(SLEUTH);
    }

    /** Looks something up in the history. */
    void search(String text) {
        history.search(text);
        go(HISTORY);
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        float[] end = new float[1];
        int at = -1;
        for (int i = 0; i < SHOWN.length; i++) if (SHOWN[i] == tab) at = i;
        int next = ui.pills("world/tabs", Arrays.stream(SHOWN).mapToObj(TABS::get).toList(), null, at, x, y, w - 74, end);
        if (next != at) go(SHOWN[next]);
        WorldIntel world = client().world;
        Progress.draw(ui, x + w, y + 10, x + w - end[0] - 8);
        y += 28;
        h -= 28;
        if (client().session.dimension().isEmpty() || UnityClient.mc().player == null) {
            empty(ui, "No world to look at", "Join a world first.", x, y, w, h);
            return;
        }
        if (!world.active() && world.reports().isEmpty() && tab < HISTORY) {
            empty(ui, "Analysis is off", "It runs while Sus Chunk, CaveMapper, the anomaly detector or the radar's map is on.", x, y, w, h - 30);
            Module wanted = client().modules.byId(tab == 1 ? "cave-mapper" : tab == 3 ? "terrain-anomalies" : "chunk-sleuth");
            if (ui.button("world/on", "Turn on " + wanted.name, x + w / 2 - 75, y + h / 2 + 26, 150, 19, Theme.accent())) wanted.toggle();
            return;
        }
        switch (tab) {
            case 0 -> sleuth.draw(ui, x, y, w, h);
            case 1 -> caves.draw(ui, x, y, w, h);
            case 2 -> ores.draw(ui, x, y, w, h);
            case 3 -> anomalies.draw(ui, x, y, w, h);
            case 4 -> compare.draw(ui, x, y, w, h);
            case 5 -> history.draw(ui, x, y, w, h);
            case 6 -> bases.draw(ui, x, y, w, h);
            default -> chests.draw(ui, x, y, w, h);
        }
    }

    /** The chosen chunk, or the one you're in. */
    int[] chunk() {
        if (chosen != null) return chosen;
        var pos = UnityClient.mc().player.chunkPosition();
        return new int[] {pos.x, pos.z};
    }

    static void waypoint(String name, int x, int y, int z) {
        client().waypoints.add(name, "World Intel", new BlockPos(x, y, z), client().session.dimension(), Theme.accent2());
    }
}
