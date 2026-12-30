package unity.rendering.wear;

/** How wings are held and beaten: folded while you stand, spread in the air, still while you glide. */
public final class Flight {
    /** What the wearer is doing. {@code rising} is in blocks a second, {@code pace} over the ground. */
    public record Doing(boolean ground, boolean gliding, boolean crouching, float rising, float pace) {}

    /** From 0, folded behind the back, to 1, straight out to the sides. */
    private float spread = 0.35f;
    private float strength = 0.1f, phase, speed = 1;

    /** Goes on by some time. */
    public void move(float dt, Doing d, float beat) {
        float open, strong, quick;
        if (d.gliding) {
            // A few strokes while climbing, otherwise only the wind in them.
            boolean climbs = d.rising > 2;
            open = 0.98f;
            strong = climbs ? 0.75f : 0.14f;
            quick = climbs ? 1.9f : 0.45f;
        } else if (!d.ground) {
            boolean falls = d.rising < -6;
            open = 0.92f;
            strong = falls ? 0.22f : 0.95f;
            quick = falls ? 1.0f : 2.1f;
        } else if (d.crouching) {
            open = 0.08f;
            strong = 0.03f;
            quick = 0.3f;
        } else {
            float run = Math.min(1, d.pace / 5.6f);
            open = 0.40f + 0.12f * run;
            strong = 0.10f + 0.12f * run;
            quick = 0.35f + 0.75f * run;
        }
        spread += (open - spread) * Math.min(1, dt * 5);
        strength += (strong - strength) * Math.min(1, dt * 6);
        speed += (quick - speed) * Math.min(1, dt * 5);
        phase = (phase + dt * speed * beat * (float) (2 * Math.PI)) % (float) (2000 * Math.PI);
    }

    public float spread() {
        return spread;
    }

    /**
     * How far a place on the wing is turned backwards from straight out, in radians.
     *
     * @param along from 0 at the root to 1 at the tip
     * @param down from the front edge backwards, from about -0.5 to 0.5: the back of a wing comes after its front */
    public float turn(float along, float down) {
        float late = phase - along * 1.15f - down * 0.55f, stroke = (float) Math.sin(late) * 0.80f * strength;
        // Folded, the tips point down behind the back; spread, they bend up a little with each stroke.
        return (1 - spread) * (1.28f + 0.22f * along) + spread * 0.10f + stroke * (0.42f + 0.58f * along);
    }

    /** How far up the tips are held, as a slope. */
    public float raised() {
        return 0.10f + 0.16f * spread + 0.10f * strength * (float) Math.cos(phase);
    }
}
