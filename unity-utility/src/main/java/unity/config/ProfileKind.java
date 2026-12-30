package unity.config;

/** The four things that have their own profiles, so a HUD can be swapped without touching keybinds. */
public enum ProfileKind {
    MODULES("Modules", "modules"),
    HUD("HUD", "hud"),
    KEYBINDS("Keybinds", "keybinds"),
    THEME("Theme", "theme");

    public final String label;
    public final String folder;

    ProfileKind(String label, String folder) {
        this.label = label;
        this.folder = folder;
    }

    public static ProfileKind find(String text) {
        for (ProfileKind kind : values()) if (kind.folder.equalsIgnoreCase(text)) return kind;
        return null;
    }
}
