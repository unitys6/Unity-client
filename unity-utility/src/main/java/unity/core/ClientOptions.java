package unity.core;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;
import unity.setting.TextSetting;

/** The client's own settings, shown on the Settings page. Not part of any profile. */
public final class ClientOptions {
    /** Where the window's categories are: down the left side, or as a row of pills along the top. */
    public enum Navigation { SIDEBAR, TOP }

    /** Where messages come in. */
    public enum Place { TOP_CENTRE, TOP_RIGHT, BOTTOM_RIGHT }

    /** Settings that belong together, under a caption. */
    public record Group(String name, List<Setting<?>> settings) {}

    private final List<Group> groups = new ArrayList<>();

    {
        group("Look");
    }

    public final ModeSetting<Navigation> navigation = add(new ModeSetting<>("Navigation", "Where the window lists its categories. Along the top makes a smaller window.", Navigation.SIDEBAR));
    public final NumberSetting uiScale = add(new NumberSetting("Interface size", "How large Unity's windows are drawn. Independent of Minecraft's GUI scale.", 1, 0.7, 1.6, 0.05, "x"));
    public final BoolSetting largeCards = add(new BoolSetting("Large cards", "Bigger cards for the modules, with more of what each one does. Fewer fit on the screen.", false));
    public final NumberSetting hudScale = add(new NumberSetting("HUD size", "Scales every HUD element together.", 1, 0.6, 1.8, 0.05, "x"));
    public final BoolSetting hudOnTop = add(new BoolSetting("HUD over windows", "The HUD also covers inventories, chat and other mods' windows. It's always above other mods' HUDs.", true));
    public final NumberSetting animations = add(new NumberSetting("Animation speed", "How quickly things move. The top value makes changes instant.", 1, 0.5, 4, 0.25, "x"));
    public final BoolSetting capitals = add(new BoolSetting("Capital letters", "Writes names and labels in Unity's windows in capitals.", true));
    public final BoolSetting blur = add(new BoolSetting("Frosted glass", "Windows and HUD panels show the world behind them, blurred. Off saves a little graphics work.", true));

    {
        group("Behind windows");
    }

    public final BoolSetting behind = add(new BoolSetting("Goes on behind windows", "Base Hunter, Auto RTP, flying, digging, building, eating, totems and armor go on while Unity's menu, the HUD editor or the pause menu is open. They always wait while you're in a chest or the inventory.", true));

    {
        group("Notifications");
    }

    public final BoolSetting notifications = add(new BoolSetting("Notifications", "Shows messages on the screen.", true));
    public final ModeSetting<Place> place = add(when(new ModeSetting<>("Notification place", "Where messages come in.", Place.TOP_CENTRE)));
    public final BoolSetting toggleNotifications = add(when(new BoolSetting("Module notifications", "Also says when a keybind switches a module.", true)));
    public final ModeSetting<Place> togglePlace = add(Setting.when(() -> notifications.get() && toggleNotifications.get(), new ModeSetting<>("Module notification place", "Where the small cards for switched modules come in.", Place.BOTTOM_RIGHT)));
    public final NumberSetting notificationTime = add(when(new NumberSetting("Notification time", "How long a message stays.", 4, 1, 12, 0.5, " s")));
    public final ColorSetting infoColor = add(when(ColorSetting.accent("Information colour", "For ordinary messages.", 0xFF)));
    public final ColorSetting successColor = add(when(new ColorSetting("Success colour", "For something that worked.", 0xFF3DD68C)));
    public final ColorSetting warningColor = add(when(new ColorSetting("Warning colour", "For something to look at.", 0xFFF5B83D)));
    public final ColorSetting errorColor = add(when(new ColorSetting("Error colour", "For something that failed.", 0xFFF2555A)));

    {
        group("Sound");
    }

    public final NumberSetting volume = add(new NumberSetting("Sound volume", "Volume of Unity's own sounds.", 0.6, 0, 1, 0.05, ""));
    public final BoolSetting notificationSound = add(when(new BoolSetting("Notification sound", "A quiet chime with each message.", true)));
    public final BoolSetting clicks = add(new BoolSetting("Soft clicks", "Use short clicks for menus and module switches.", false));
    public final BoolSetting menuSounds = add(new BoolSetting("Menu sounds", "Opening and closing Unity's windows.", true));
    public final BoolSetting toggleSounds = add(new BoolSetting("Toggle sounds", "Switching modules on and off.", true));
    public final BoolSetting waypointSounds = add(new BoolSetting("Waypoint sounds", "Creating a waypoint.", true));

    {
        group("Commands");
    }

    public final TextSetting prefix = add(new TextSetting("Command prefix", "What a chat line starts with to be a Unity command.", ".", 1));

    private void group(String name) {
        groups.add(new Group(name, new ArrayList<>()));
    }

    private <S extends Setting<?>> S add(S setting) {
        groups.getLast().settings.add(setting);
        return setting;
    }

    /** Only matters while notifications are on. */
    private <S extends Setting<?>> S when(S setting) {
        BooleanSupplier on = () -> notifications.get();
        return Setting.when(on, setting);
    }

    public List<Group> groups() {
        return groups;
    }

    public List<Setting<?>> all() {
        List<Setting<?>> all = new ArrayList<>();
        for (Group group : groups) all.addAll(group.settings);
        return all;
    }

    /** The command prefix; never blank or a slash, which belongs to the server. */
    public String commandPrefix() {
        String p = prefix.get();
        return p.isBlank() || p.equals("/") ? "." : p;
    }

    JsonObject save() {
        JsonObject json = new JsonObject();
        for (Setting<?> setting : all()) json.add(setting.id, setting.save());
        return json;
    }

    void load(JsonObject json) {
        for (Setting<?> setting : all()) if (json.has(setting.id) && !setting.load(json.get(setting.id))) setting.reset();
        // Before 1.2 the glass was called "Background blur".
        if (!json.has(blur.id) && json.has("background-blur") && !blur.load(json.get("background-blur"))) blur.reset();
    }
}
