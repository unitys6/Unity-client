package unity.gui.panels;

import java.util.List;
import unity.gui.components.Ui;
import unity.gui.themes.Theme;
import unity.modules.diagnostics.PacketSense;
import unity.rendering.fonts.Face;

/** PacketSense: what the server and the client tell each other. */
public final class PacketsPage extends Page {
    private final PacketDashboard dashboard = new PacketDashboard();
    private final PacketTimeline timeline = new PacketTimeline(this);
    private final PacketChunks chunks = new PacketChunks(this);
    private int tab;

    public PacketsPage() {
        super("PacketSense", "network", "packets", "timeline", "traffic");
    }

    @Override
    public void show(String id) {
        tab = Math.max(0, ids.indexOf(id));
    }

    @Override
    public void closed() {
        chunks.closed();
    }

    @Override
    public String about() {
        return switch (tab) {
            case 1 -> "Every packet as it came, to search and look back through";
            case 2 -> "What each chunk was sent, next to what Unity makes of it";
            default -> "What the server and your game tell each other. Only listens";
        };
    }

    @Override
    public void draw(Ui ui, float x, float y, float w, float h) {
        PacketSense module = client().modules.get(PacketSense.class);
        float used = ui.labelWidth(Face.SEMIBOLD, 7.8f, "Recording");
        ui.label(Face.SEMIBOLD, 7.8f, "Recording", x + w - 34 - used, y + 10, Theme.text2());
        if (ui.moonSwitch("packets/on", module.isEnabled(), x + w - 27, y + 3)) module.toggle();
        int next = ui.tabs("packets/tabs", List.of("Dashboard", "Timeline", "Chunks"), tab, x, y);
        if (next != tab) go(next);
        y += 28;
        h -= 28;
        if (!module.isEnabled() && client().packets.log.first() == client().packets.log.end()) {
            empty(ui, "PacketSense is off", "It records what the server sends and how long your game takes over it. Nothing is ever changed, held back or sent by it.", x, y, w, h - 30);
            if (ui.button("packets/start", "Start recording", x + w / 2 - 60, y + h / 2 + 30, 120, 19, Theme.accent())) module.setEnabled(true);
            return;
        }
        switch (tab) {
            case 1 -> timeline.draw(ui, x, y, w, h);
            case 2 -> chunks.draw(ui, x, y, w, h);
            default -> dashboard.draw(ui, x, y, w, h);
        }
    }

    private void go(int next) {
        tab = next;
        client().layout.page = ids.get(tab);
    }

    /** From a packet to its chunk. */
    void chunk(int x, int z) {
        chunks.look(x, z);
        go(2);
    }

    /** From a chunk to its packets. */
    void packets(int x, int z) {
        timeline.only(x, z);
        go(1);
    }
}
