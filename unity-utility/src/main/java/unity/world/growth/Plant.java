package unity.world.growth;

/**
 * Things that grow at a known pace while their chunk is kept loaded, and that world generation leaves at a
 * known stage. All numbers are Minecraft 1.21.11's own.
 */
public enum Plant {
    /** One open face of a budding amethyst block. Stages: 0 bare, 1 to 3 buds, 4 a full cluster. */
    AMETHYST("amethyst", 1 / 30.0, 4, 0, 0),
    /** Stage is the head's age, which goes up with every block it grows. */
    KELP("kelp", 0.14, 25, 20, 23),
    CAVE_VINES("cave vines", 0.1, 25, 23, 25),
    WEEPING_VINES("weeping vines", 0.1, 25, 17, 25),
    TWISTING_VINES("twisting vines", 0.1, 25, 17, 25),
    /** Stage counts the times the top block was picked since it last grew. */
    CANE("sugar cane", 1, 15, 0, 0),
    CACTUS("cactus", 1, 15, 0, 0),
    COCOA("cocoa", 0.2, 2, 0, 2),
    /**
     * A string of vines hanging free. Stages count the blocks nothing beside them holds up. Trees hang four of those at
     * most, and a few more when leaves above them have rotted away; the rest grew.
     */
    VINES("vines", 0.1, 120, 7, 7),
    /** Only stalks that are still growing. Those from generation are finished from the start. */
    BAMBOO("bamboo", 1 / 3.0, 15, 0, 0),
    /** Only bushes that aren't ripe. Those from generation are. */
    BERRIES("berry bushes", 0.2, 3, 3, 3),
    /** A stalactite under a block with water on it. How long one is says nothing, only how much longer it got. */
    DRIPSTONE("dripstone", 0.0056889, 7, 0, 0),
    /** A wild nest, by the honey in it. Bees fill it, not random ticks, so {@link GrowthClock} counts their trips. */
    HONEY("bee nests", 0, 5, 0, 0);

    public final String label;
    /** Chance that being picked for a random tick moves it on by a stage. */
    public final double chance;
    public final int last;
    /** The stages world generation starts it at, each as likely as the others. */
    public final int first, startLast;

    Plant(String label, double chance, int last, int first, int startLast) {
        this.label = label;
        this.chance = chance;
        this.last = last;
        this.first = first;
        this.startLast = startLast;
    }

    /** Whether it's one of the plants whose head gets a random age when somebody plants or cuts it. */
    boolean vine() {
        return last == 25;
    }

    /** Whether how far it is tells how long that took, one random tick after the other. */
    boolean clock() {
        return this != BAMBOO && this != BERRIES && this != DRIPSTONE && this != HONEY;
    }
}
