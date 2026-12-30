package unity.modules.utility;

import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import unity.UnityClient;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.BoolSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;
import unity.setting.TextSetting;
import unity.utils.Leave;

/**
 * Goes back to a server after the connection was lost. Not after you were banned or weren't let in, and not after one of
 * Unity's modules left on purpose: then there's only a button.
 */
@ModuleInfo(id = "auto-reconnect", name = "Auto Reconnect", category = Category.UTILITY, icon = "refresh-cw", since = "1.9", description = "Joins the server again after a restart or a lost connection. Not after a ban, and not when Auto Log or another module left on purpose: then you get a button.")
public final class AutoReconnect extends Module {
    /** What a server says when trying again is pointless, or would only make it worse. */
    private static final List<String> NO_USE = List.of("banned", "ban ", "blacklist", "whitelist", "white-list", "another location", "already connected", "already online", "outdated", "incompatible", "not authenticated", "invalid session", "log in with", "please use minecraft", "unsupported version", "suspended");

    private final NumberSetting wait = add(new NumberSetting("Wait", "Seconds until it joins again.", 5, 1, 120, 1, " s"));
    private final BoolSetting longer = add(new BoolSetting("Wait longer each time", "Half as long again after every try that failed, up to two minutes. Servers that restart need a while.", true));
    private final NumberSetting tries = add(new NumberSetting("Give up after", "Tries in a row. 0 to go on for ever.", 0, 0, 100, 1, " tries"));
    private final BoolSetting failed = add(new BoolSetting("When joining fails", "Also tries again if you weren't on the server yet.", true));
    private final TextSetting send = add(new TextSetting("Then send", "A message or command once you're back, such as /server survival. Empty for none.", "", 200));
    private final NumberSetting after = add(Setting.when(() -> !send.get().isBlank(), new NumberSetting("Send after", "Seconds after joining.", 3, 1, 30, 1, " s")));

    private static ServerData server;
    /** Whether you've been in the world of the server that was joined last. */
    private boolean was;
    private int tried, inWorld, toSend = -1;
    private long due;
    /** Whether it's counting down, whether it's joining right now, and whether it was what brought you here. */
    private boolean waiting, starting, back;
    private Button button;

    public AutoReconnect() {
        on(Events.WorldChange.class, e -> {
            if (mc.level == null) return;
            inWorld = 0;
            was = true;
            toSend = back && !send.get().isBlank() ? after.i() * 20 : -1;
            back = false;
        });
        on(Events.Tick.class, e -> {
            // Counts as a success once you've stayed a while; some servers let you in only to throw you out.
            if (++inWorld == 600) tried = 0;
            if (toSend < 0 || toSend-- > 0) return;
            String line = send.get().trim();
            if (line.startsWith("/")) mc.getConnection().sendCommand(line.substring(1));
            else if (!line.isEmpty()) mc.getConnection().sendChat(line);
        });
    }

    /** A connection to a server begins, whoever asked for it. */
    public static void joining(ServerData to) {
        AutoReconnect me = UnityClient.get().modules.get(AutoReconnect.class);
        // Another try of its own keeps count, and one of yours starts again.
        me.back = me.starting;
        if (!me.back) me.tried = 0;
        me.was = false;
        server = to;
        Leave.joining();
    }

    /** The screen that says why you're no longer connected has been laid out. @return the button to put on it, or null */
    public Button lost(String why, int x, int y, int width) {
        if (!isEnabled() || server == null || server.isRealm()) return null;
        // Laid out again because the window changed.
        if (button == null || !waiting) {
            String said = why.toLowerCase(Locale.ROOT);
            boolean use = NO_USE.stream().noneMatch(said::contains), left = tries.i() == 0 || tried < tries.i();
            waiting = use && left && !Leave.own() && (was || failed.get());
            double seconds = longer.get() ? Math.min(Math.max(120, wait.get()), wait.get() * Math.pow(1.5, tried)) : wait.get();
            due = System.nanoTime() + (long) (seconds * 1e9);
        }
        button = Button.builder(label(), b -> {
            if (!waiting) join(false);
            else {
                waiting = false;
                b.setMessage(label());
            }
        }).bounds(x, y, width, 20).build();
        return button;
    }

    /** Twenty times a second while that screen is open. */
    public void tick() {
        if (button == null) return;
        if (waiting && System.nanoTime() >= due) {
            tried++;
            join(true);
        } else button.setMessage(label());
    }

    /** The screen was closed. */
    public void closed() {
        button = null;
        waiting = false;
    }

    private Component label() {
        if (!waiting) return Component.literal("Join again");
        long seconds = Math.max(0, (due - System.nanoTime() + 999_999_999L) / 1_000_000_000L);
        return Component.literal("Joining again in " + seconds + " s" + (tried > 0 ? " (try " + (tried + 1) + ")" : "") + ", click to stop");
    }

    private void join(boolean itself) {
        ServerData to = server;
        closed();
        starting = itself;
        ConnectScreen.startConnecting(new JoinMultiplayerScreen(new TitleScreen()), mc, ServerAddress.parseString(to.ip), to, false, null);
        starting = false;
    }

    public boolean owns(Button b) {
        return b == button;
    }

    public int tried() {
        return tried;
    }

    @Override
    protected void onDisable() {
        waiting = false;
        toSend = -1;
    }

    @Override
    public String status() {
        return waiting ? "Joining again" : null;
    }
}
