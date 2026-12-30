package unity.utils;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.network.chat.Component;
import unity.UnityClient;

/** Leaving a server on purpose, with the reason on the screen. */
public final class Leave {
    private static boolean own;

    private Leave() {}

    public static void server(String why) {
        server("Left the server", why);
    }

    /** Between ticks: the rest of this one still needs the world. */
    public static void server(String title, String why) {
        Minecraft mc = UnityClient.mc();
        Component text = Component.literal(why);
        mc.schedule(() -> {
            if (mc.level == null) return;
            own = true;
            mc.disconnectFromWorld(text);
            // Minecraft goes back to its menu without a word.
            mc.setScreen(new DisconnectedScreen(new JoinMultiplayerScreen(new TitleScreen()), Component.literal(title), text));
        });
    }

    /** Whether a module left the server you were on last, instead of the connection being lost. */
    public static boolean own() {
        return own;
    }

    /** On the way to a server again. */
    public static void joining() {
        own = false;
    }
}
