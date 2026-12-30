package unity.core;

import java.nio.file.Path;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.world.level.storage.LevelResource;
import unity.UnityClient;
import unity.events.Events;

/** Where the player is: which world or server, and which dimension. Saved data is filed under these. */
public final class Session {
    private String place = "menu";
    private String label = "Not in a world";
    private long joined;

    void start(EventManager events) {
        events.on(Events.WorldChange.class, e -> refresh());
        refresh();
    }

    private void refresh() {
        Minecraft mc = UnityClient.mc();
        String before = place;
        if (mc == null || mc.level == null) {
            place = "menu";
            label = "Not in a world";
        } else if (mc.getSingleplayerServer() != null) {
            Path root = mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            place = "world-" + safe(root.getFileName().toString());
            label = mc.getSingleplayerServer().getWorldData().getLevelName();
        } else {
            ServerData server = mc.getCurrentServer();
            String address = server == null ? "unknown" : server.ip.toLowerCase(Locale.ROOT);
            place = "server-" + safe(address);
            label = address;
        }
        if (!place.equals(before)) joined = System.currentTimeMillis();
    }

    private static String safe(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "_");
    }

    /** A file-safe name for this world or server; "menu" outside one. */
    public String place() {
        return place;
    }

    /** The world's or server's own name. */
    public String label() {
        return label;
    }

    /** When this world or server was joined, in epoch milliseconds. */
    public long joined() {
        return joined;
    }

    /** Such as {@code minecraft:the_nether}; the overworld outside a world. */
    public String dimension() {
        Minecraft mc = UnityClient.mc();
        return mc.level == null ? "minecraft:overworld" : mc.level.dimension().identifier().toString();
    }

    /** "The Nether" for {@code minecraft:the_nether}. */
    public static String dimensionName(String id) {
        String path = id.substring(id.indexOf(':') + 1);
        StringBuilder out = new StringBuilder();
        for (String word : path.split("[_/]")) if (!word.isEmpty()) out.append(out.isEmpty() ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        return out.toString();
    }

    /** {@code dimension} as part of a file path. */
    public static String fileName(String dimension) {
        return safe(dimension.replace(':', '.').replace('/', '.'));
    }

    public Path folder(String kind) {
        return UnityClient.get().config.folder.resolve(kind).resolve(place);
    }
}
