package unity.players;

import net.minecraft.util.Mth;

/** How much of a hit gets through, by Minecraft's own rules. Only arithmetic, so it can be checked by itself. */
public final class Hurt {
    private Hurt() {}

    /**
     * A swing of a weapon, before any armor.
     *
     * @param weapon attack damage with what's in the hand, strength included
     * @param sharpness its level
     * @param charged how far the swing had recovered, 0 to 1
     */
    public static float swing(float weapon, int sharpness, float charged, boolean crit) {
        float base = weapon * (0.2f + charged * charged * 0.8f);
        if (crit) base *= 1.5f;
        return base + (sharpness > 0 ? (0.5f + 0.5f * sharpness) * charged : 0);
    }

    /**
     * What's left after armor, resistance and enchantments.
     *
     * @param armor points of armor, 20 for a full set of diamond or netherite
     * @param guard points of protecting enchantments: one for each level of Protection, more for the special ones
     * @param breach the level on the weapon, which goes through armor
     */
    public static float after(float damage, float armor, float toughness, int guard, int resistance, int breach) {
        float left = Mth.clamp(armor - damage / (2 + toughness / 4), armor * 0.2f, 20) / 25;
        damage *= 1 - Mth.clamp(left - 0.15f * breach, 0, 1);
        damage *= Math.max(0, 1 - 0.2f * resistance);
        return damage * (1 - Mth.clamp(guard, 0, 20) / 25f);
    }
}
