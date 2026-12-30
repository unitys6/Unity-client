package unity.gui.animations;

import unity.UnityClient;

/** Frame-rate independent easing. */
public final class Anim {
    private Anim() {}

    /** Moves a value towards a target by exponential decay: {@code speed} is roughly how many times a second the gap closes to a third. */
    public static float approach(float value, float target, float speed, float dt) {
        float multiplier = UnityClient.get() == null ? 1 : UnityClient.get().options.animations.f();
        if (multiplier >= 4) return target;
        float next = target + (value - target) * (float) Math.exp(-speed * multiplier * dt);
        return Math.abs(next - target) < 0.0015f ? target : next;
    }

    /** Smoothstep of a 0..1 progress. */
    public static float smooth(float t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }
}
