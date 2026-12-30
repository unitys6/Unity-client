package unity.modules.render;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.ARGB;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.attribute.WeatherAttributes;
import unity.UnityClient;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;

@ModuleInfo(id = "atmosphere", name = "Atmosphere", category = Category.RENDER, icon = "sunset", description = "Your own time of day, weather and fog. The world itself keeps its own.", since = "1.2")
public final class Atmosphere extends Module {
    public enum Time {
        AS_IS(-1), SUNRISE(23_200), DAY(6_000), SUNSET(12_800), NIGHT(18_000), CUSTOM(-1);

        final int ticks;

        Time(int ticks) {
            this.ticks = ticks;
        }
    }

    public enum Weather { AS_IS, CLEAR, RAIN, THUNDER }

    private static final int DAY = 24_000;
    private final ModeSetting<Time> time = add(new ModeSetting<>("Time of day", "Light, sun and sky as at this hour.", Time.AS_IS));
    private final NumberSetting hour = add(Setting.when(() -> time.get() == Time.CUSTOM, new NumberSetting("Hour", "0 is midnight, 12 is noon.", 21, 0, 24, 0.25, " h")));
    private final ModeSetting<Weather> weather = add(new ModeSetting<>("Weather", "What you see and hear. In deserts it stays dry, in the cold it snows.", Weather.AS_IS));
    private final NumberSetting distance = add(new NumberSetting("Fog distance", "How far off the fog is, compared with usual. 400% is none at all.", 100, 10, 400, 10, "%"));
    private final BoolSetting colored = add(new BoolSetting("Coloured fog", "The distance fades into your colour.", false));
    private final ColorSetting color = add(Setting.when(colored::get, new ColorSetting("Fog colour", "Of the distance.", 0xFF14233F)));
    /** Eased, so the sun travels across the sky rather than jumping. */
    private double shownTime = -1;
    private float rain, thunder;
    private EnvironmentAttributeSystem own;
    private ClientLevel ownFor;

    public Atmosphere() {
        on(Events.Tick.class, e -> {
            double real = Math.floorMod(mc.level.getDayTime(), DAY), wanted = target(real);
            if (shownTime < 0) shownTime = real;
            double way = wanted - shownTime;
            // The short way round.
            if (way > DAY / 2.0) way -= DAY;
            if (way < -DAY / 2.0) way += DAY;
            shownTime = Math.abs(way) < 5 ? wanted : (shownTime + way * 0.16 + DAY) % DAY;
            rain = ease(rain, weather.get() == Weather.AS_IS ? mc.level.getRainLevel(1) : weather.get() == Weather.CLEAR ? 0 : 1);
            thunder = ease(thunder, weather.get() == Weather.AS_IS ? mc.level.getThunderLevel(1) : weather.get() == Weather.THUNDER ? 1 : 0);
            if (own != null) own.invalidateTickCache();
        });
    }

    private static float ease(float value, float target) {
        return value + Math.max(-0.05f, Math.min(0.05f, target - value));
    }

    private double target(double real) {
        return switch (time.get()) {
            case AS_IS -> real;
            case CUSTOM -> (hour.get() * 1000 + 18_000) % DAY;
            default -> time.get().ticks;
        };
    }

    @Override
    protected void onEnable() {
        shownTime = -1;
        if (mc.level == null) return;
        rain = mc.level.getRainLevel(1);
        thunder = mc.level.getThunderLevel(1);
    }

    @Override
    protected void onDisable() {
        own = null;
        ownFor = null;
    }

    /** Time and day together, so the moon keeps its phase. */
    private long ticks() {
        long real = ownFor == null ? 0 : ownFor.getDayTime();
        return Math.floorDiv(real, (long) DAY) * DAY + (long) shownTime;
    }

    /** What the camera should ask about its surroundings: built as Minecraft builds its own, but on this module's clock and weather. */
    public EnvironmentAttributeSystem attributes(ClientLevel level, EnvironmentAttributeSystem real) {
        if (!isEnabled() || shownTime < 0 || time.get() == Time.AS_IS && weather.get() == Weather.AS_IS) return real;
        if (ownFor == level) return own;
        ownFor = level;
        EnvironmentAttributeSystem.Builder b = EnvironmentAttributeSystem.builder().addConstantLayer(level.dimensionType().attributes());
        EnvironmentAttributeSystem.addBiomeLayer(b, level.registryAccess().lookupOrThrow(Registries.BIOME), level.getBiomeManager());
        level.dimensionType().timelines().forEach(line -> b.addTimelineLayer(line, this::ticks));
        if (level.canHaveWeather()) {
            WeatherAttributes.addBuiltinLayers(b, new WeatherAttributes.WeatherAccess() {
                @Override
                public float rainLevel() {
                    return rain;
                }

                @Override
                public float thunderLevel() {
                    return thunder;
                }
            });
        }
        // Lightning, as in ClientLevel.
        int flash = ARGB.color(204, 204, 255);
        b.addTimeBasedLayer(EnvironmentAttributes.SKY_COLOR, (c, tick) -> level.getSkyFlashTime() > 0 ? ARGB.srgbLerp(0.22f, c, flash) : c);
        b.addTimeBasedLayer(EnvironmentAttributes.SKY_LIGHT_FACTOR, (f, tick) -> level.getSkyFlashTime() > 0 ? Float.valueOf(1) : f);
        return own = b.build();
    }

    private static Atmosphere active() {
        if (!UnityClient.ready()) return null;
        Atmosphere air = UnityClient.get().modules.get(Atmosphere.class);
        return air.isEnabled() && air.weather.get() != Weather.AS_IS ? air : null;
    }

    /** How much of the rain there should be in the picture, from what there really is. */
    public static float rain(float real) {
        Atmosphere air = active();
        return air == null ? real : air.rain;
    }

    public static float thunder(float real) {
        Atmosphere air = active();
        return air == null ? real : air.thunder;
    }

    /** The fog's colour, or 0 for Minecraft's. */
    public int fogColor() {
        return isEnabled() && colored.get() ? color.argb() | 0xFF000000 : 0;
    }

    /** Times further away than usual. */
    public float fogDistance() {
        return isEnabled() ? distance.f() / 100 : 1;
    }
}
