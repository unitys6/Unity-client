package unity.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import unity.UnityClient;
import unity.modules.Module;
import unity.modules.exploration.BaseMode;
import unity.setting.Setting;

/** Configs that come with Unity. They only touch the modules they're about: everything else stays the way you have it. */
public enum Ready {
    BASES("Base Finding", "house", "Every base finder on, with lines to all of it."),
    PVP("PvP", "swords", "Totems, crystals, anchors and who you're fighting. Base finding off."),
    LOOKS("Looks", "sparkles", "Sky, knives, pet, cape, wet ground and rings of light."),
    FAST("Most FPS", "gauge", "Everything that's only for looks off, big farms drawn cheaply."),
    STREAM("Streamer", "video", "Hides your name and where you are. Base finding off."),
    FRESH("Start fresh", "refresh-cw", "Modules and HUD as they come. Keys and theme stay.");

    private static final List<String> FIGHT = List.of("auto-totem", "auto-armor", "auto-eat", "replenish", "crystal-macro", "anchor-macro", "quick-throw", "blast-damage", "target-hud", "totem-counter",
        "armor-hud", "effects", "cps", "player-esp", "sprint", "view-model");
    private static final List<String> PRETTY = List.of("custom-sky", "mirror-ground", "shockwave", "item-glow", "glint", "knives", "pet", "cape", "custom-pearls", "custom-totems", "crosshair", "block-highlight",
        "break-animation");
    /** Only for looks, and what they cost. */
    private static final List<String> COSTLY = List.of("custom-sky", "mirror-ground", "shaders", "shockwave", "item-glow", "player-glow", "glass-skin", "aura", "step-tiles", "wings", "pet", "cape", "china-hat",
        "color-grading", "atmosphere");
    /** What tells whoever watches where you are. */
    private static final List<String> PLACES = List.of("coordinates", "region-map", "death-coordinates", "waypoint-rendering", "world-information", "radar", "breadcrumbs", "portal-calculator", "base-debug", "logout-spots");

    public final String title, icon, about;

    Ready(String title, String icon, String about) {
        this.title = title;
        this.icon = icon;
        this.about = about;
    }

    /** Sets it up. {@link Configs#undo} brings back what was there. Returns a problem to show, or null. */
    public String use() {
        String problem = UnityClient.get().config.configs.keep(title);
        if (problem != null) return problem;
        BaseMode bases = UnityClient.get().modules.get(BaseMode.class);
        switch (this) {
            case BASES -> {
                // With the lines put away there'd be nothing to see.
                set(false, List.of("lines-off"));
                bases.best();
            }
            case PVP -> {
                noBases(bases);
                set(true, FIGHT);
                set("player-esp", Map.of("health-bar", new JsonPrimitive(true), "label", new JsonPrimitive(true)));
            }
            case LOOKS -> set(true, PRETTY);
            case FAST -> {
                set(false, COSTLY);
                set(true, List.of("farm-boost"));
            }
            case STREAM -> {
                noBases(bases);
                set(false, PLACES);
                set(true, List.of("name-hider"));
            }
            case FRESH -> Configs.fresh(EnumSet.of(ProfileKind.MODULES, ProfileKind.HUD));
        }
        UnityClient.get().config.configs.current("");
        UnityClient.get().config.markDirty();
        return null;
    }

    /** First back to how it was before Base Mode, then off with what was on anyway. */
    private static void noBases(BaseMode bases) {
        bases.setEnabled(false);
        set(false, BaseMode.finders());
    }

    private static void set(boolean on, List<String> ids) {
        for (String id : ids) {
            Module module = UnityClient.get().modules.byId(id);
            if (module != null) module.setEnabled(on);
        }
    }

    private static void set(String id, Map<String, JsonElement> values) {
        Module module = UnityClient.get().modules.byId(id);
        if (module != null) for (Setting<?> s : module.settings()) if (values.containsKey(s.id)) s.load(values.get(s.id));
    }

    /** Every module one of them names, to check that they exist. */
    static Stream<String> named() {
        return Stream.of(FIGHT, PRETTY, COSTLY, PLACES).flatMap(List::stream);
    }

    public static Ready find(String name) {
        for (Ready r : values()) if (r.title.equalsIgnoreCase(name)) return r;
        return null;
    }
}
