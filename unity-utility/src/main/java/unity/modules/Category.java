package unity.modules;

public enum Category {
    COMBAT("Combat", "swords", "Timing, targets and click analysis"),
    MOVEMENT("Movement", "footprints", "Getting around with less effort"),
    RENDER("Render", "eye", "What the world looks like"),
    WORLD("World", "globe", "Terrain and chunk intelligence"),
    PLAYER("Player", "user", "Your gear, health and hands"),
    UTILITY("Utility", "wrench", "Readouts and everyday tools"),
    EXPLORATION("Exploration", "compass", "Finding places and finding them again"),
    DIAGNOSTICS("Diagnostics", "activity", "What the client and server tell each other");

    public final String label;
    public final String icon;
    public final String blurb;

    Category(String label, String icon, String blurb) {
        this.label = label;
        this.icon = icon;
        this.blurb = blurb;
    }
}
