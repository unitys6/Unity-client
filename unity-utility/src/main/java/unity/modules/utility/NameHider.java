package unity.modules.utility;

import com.mojang.authlib.GameProfile;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.PlayerSkin;
import unity.UnityClient;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.players.PlayerRecord;
import unity.setting.BoolSetting;
import unity.setting.Setting;
import unity.setting.TextSetting;
import unity.utils.text.Aliases;

/**
 * Shows other names on your own screen, for videos and streams. Only what's drawn changes: chat, tab list, sidebar, name
 * tags, signs and every window. What you type and what the server knows stays as it is.
 */
@ModuleInfo(id = "name-hider", name = "Name Hider", category = Category.UTILITY, icon = "eye-off", since = "1.9", description = "Shows another name in place of yours, and if you like your friends' too, everywhere on your screen. Nobody else sees a difference.")
public final class NameHider extends Module {
    private final TextSetting mine = add(new TextSetting("Your name", "What's shown in its place.", "You", 40));
    private final BoolSetting friends = add(new BoolSetting("Friends too", "Those marked as a friend on the Players page, as Friend 1, Friend 2 and so on.", true));
    private final BoolSetting others = add(new BoolSetting("Everybody else too", "All players in the tab list, as Player 1, Player 2 and so on.", false));
    private final TextSetting words = add(new TextSetting("Also hide", "Other words to cover up, such as the server's address. Separated by commas.", "", 400));
    private final TextSetting cover = add(Setting.when(() -> !words.get().isBlank(), new TextSetting("Shown for those", "What's shown in place of those words.", "***", 40)));
    private final BoolSetting skins = add(new BoolSetting("Skins too", "Everybody whose name is hidden wears the default skin.", true));

    private static NameHider on;
    /** Set while something is drawn that has to be shown as it is, such as what you're typing into a setting. */
    private static boolean plain;
    private final Map<UUID, Integer> numbers = new HashMap<>();
    private final Map<UUID, Boolean> hidden = new HashMap<>();
    private Aliases aliases = new Aliases(Map.of());
    private long made;

    @Override
    protected void onEnable() {
        made = 0;
        on = this;
    }

    @Override
    protected void onDisable() {
        on = null;
    }

    private static Aliases current() {
        NameHider me = on;
        if (me == null || plain || !UnityClient.mc().isSameThread()) return null;
        long now = System.nanoTime();
        if (me.made == 0 || now - me.made > 250_000_000L) {
            me.made = now;
            me.make();
        }
        return me.aliases.isEmpty() ? null : me.aliases;
    }

    private void make() {
        Map<String, String> by = new LinkedHashMap<>();
        hidden.clear();
        for (String word : words.get().split(",")) if (!word.isBlank()) by.put(word.strip(), cover.get());
        if (friends.get()) for (PlayerRecord r : UnityClient.get().players.friends()) hide(by, r.uuid, r.name, "Friend ");
        if (others.get() && mc.getConnection() != null) for (PlayerInfo p : mc.getConnection().getOnlinePlayers()) if (!mc.isLocalPlayer(p.getProfile().id())) hide(by, p.getProfile().id(), p.getProfile().name(), "Player ");
        // Last, so that it counts whatever else is said about you.
        String name = mine.get().isBlank() ? "You" : mine.get();
        by.put(mc.getUser().getName(), name);
        hidden.put(mc.getUser().getProfileId(), true);
        if (mc.player != null) {
            by.put(mc.player.getGameProfile().name(), name);
            hidden.put(mc.player.getUUID(), true);
        }
        aliases = new Aliases(by);
    }

    private void hide(Map<String, String> by, UUID id, String name, String as) {
        if (hidden.putIfAbsent(id, true) != null) return;
        // The same number for as long as the game runs, whoever comes and goes.
        by.putIfAbsent(name, as + numbers.computeIfAbsent(id, k -> numbers.size() + 1));
    }

    /** What to draw for a text. */
    public static String shown(String text) {
        Aliases now = on == null || text == null ? null : current();
        return now == null ? text : now.in(text);
    }

    public static FormattedCharSequence shown(FormattedCharSequence text) {
        Aliases now = on == null || text == null ? null : current();
        return now == null ? text : now.in(text);
    }

    public static boolean active() {
        return on != null && current() != null;
    }

    /** What's drawn from now on is shown as it is, or no longer. */
    public static void plainly(boolean as) {
        plain = as;
    }

    /** The skin to draw for a player. */
    public static PlayerSkin skin(GameProfile player, PlayerSkin real) {
        NameHider me = on;
        if (me == null || !me.skins.get()) return real;
        if (me.made == 0) current();
        return me.hidden.containsKey(player.id()) ? DefaultPlayerSkin.getDefaultSkin() : real;
    }
}
