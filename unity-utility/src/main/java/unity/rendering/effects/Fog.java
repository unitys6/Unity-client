package unity.rendering.effects;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.material.FogType;
import org.joml.Vector4f;
import unity.UnityClient;
import unity.modules.render.Atmosphere;
import unity.modules.render.ClearView;
import unity.modules.render.CustomSky;

/** What becomes of Minecraft's fog once every module has had its say. */
public final class Fog {
    private static final float FAR = 1e6f;

    private Fog() {}

    public static Vector4f color(Vector4f real, FogType type) {
        if (!UnityClient.ready() || type != FogType.ATMOSPHERIC || blinded()) return real;
        int color = UnityClient.get().modules.get(Atmosphere.class).fogColor();
        if (color == 0) color = UnityClient.get().modules.get(CustomSky.class).fog();
        if (color == 0) return real;
        Vector4f own = Passes.color(color);
        own.w = real.w;
        return own;
    }

    /** Blindness and darkness bring a black fog of their own. */
    private static boolean blinded() {
        LocalPlayer player = UnityClient.mc().player;
        return player != null && (player.hasEffect(MobEffects.BLINDNESS) || player.hasEffect(MobEffects.DARKNESS));
    }

    /** Start and end of the fog in the air, of the fog at the edge of the loaded world, then where the sky and the clouds end. */
    public static float[] distances(FogType type, float start, float end, float edgeStart, float edgeEnd, float sky, float clouds) {
        float[] d = {start, end, edgeStart, edgeEnd, sky, clouds};
        if (!UnityClient.ready()) return d;
        ClearView clear = UnityClient.get().modules.get(ClearView.class);
        if (type != FogType.ATMOSPHERIC || blinded()) {
            float reach = clear.sight(type);
            if (reach > end) {
                d[0] = reach * 0.4f;
                d[1] = reach;
            }
            return d;
        }
        Atmosphere air = UnityClient.get().modules.get(Atmosphere.class);
        float times = air.fogDistance();
        if (times == 1) return d;
        if (times >= 4) return new float[] {FAR, FAR * 2, FAR, FAR * 2, sky, FAR};
        // Thinner fog can't hide where the loaded world ends, thicker fog comes closer all by itself.
        d[0] = start * times;
        d[1] = end * times;
        if (times < 1) {
            d[2] = edgeStart * times * 0.6f;
            d[3] = edgeEnd * times;
        } else {
            d[2] = edgeEnd - (edgeEnd - edgeStart) / times;
        }
        return d;
    }
}
