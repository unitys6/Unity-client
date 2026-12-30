package unity.modules.diagnostics;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import unity.UnityClient;
import unity.core.NotificationManager;
import unity.gui.clickgui.UnityScreen;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.networking.sense.PacketIntel;
import unity.networking.sense.PacketKind;
import unity.networking.sense.PacketRates;
import unity.setting.*;
import unity.utils.Format;

@ModuleInfo(id = "packet-sense", name = "PacketSense", category = Category.DIAGNOSTICS, icon = "network", shelved = true, description = "Records what the server and your game tell each other: chunks, blocks, entities, corrections, delays. It only listens and never changes a packet.")
public final class PacketSense extends Module {
    private static final List<String> KINDS = Arrays.stream(PacketKind.ALL).map(k -> k.label).toList();
    private final MultiSetting kinds = add(new MultiSetting("Record", "What goes into the timeline. The charts always count everything.", KINDS, Set.copyOf(KINDS)));
    private final BoolSetting sent = add(new BoolSetting("What you send", "Records your own game's packets as well.", true));
    private final NumberSetting keep = add(new NumberSetting("Remember", "Packets kept for the timeline, the oldest go first. A busy server sends 20,000 in a few minutes.", 20_000, 2000, 100_000, 1000, ""));
    private final NumberSetting slow = add(new NumberSetting("Slow packets", "Marks packets that hold up the game for this long. 0 turns it off.", 50, 0, 500, 5, " ms"));
    private final BoolSetting alert = add(Setting.when(() -> slow.get() > 0, new BoolSetting("Slow packet alerts", "Says so when it happens.", false)));

    public PacketSense() {
        add(new ActionSetting("Dashboard", "Charts of the last hour.", "Open", () -> UnityScreen.open("packets")));
        add(new ActionSetting("Timeline", "Every packet, to search and look back through.", "Open", () -> UnityScreen.open("timeline")));
        add(new ActionSetting("Recording", "Forgets everything recorded so far.", "Clear", () -> UnityClient.get().packets.clear()));
    }

    /** Called once every module exists: the recorder asks this module how to run. */
    public void connect(PacketIntel intel) {
        intel.tuning(new PacketIntel.Tuning() {
            @Override
            public boolean on() {
                return isEnabled();
            }

            @Override
            public boolean wants(PacketKind kind) {
                return kinds.has(kind.label);
            }

            @Override
            public boolean sent() {
                return sent.get();
            }

            @Override
            public int keep() {
                return keep.i();
            }

            @Override
            public int slow() {
                return slow.i();
            }

            @Override
            public void slow(PacketIntel.Moment moment) {
                if (alert.get()) UnityClient.get().notifications.post(NotificationManager.Type.WARNING, "A packet held up the game", moment.text());
            }
        });
    }

    @Override
    public String status() {
        float[] last = UnityClient.get().packets.rates.of(PacketRates.Measure.RECEIVED, System.currentTimeMillis(), 1, 1);
        return Format.count(Math.round(last[0])) + "/s";
    }
}
