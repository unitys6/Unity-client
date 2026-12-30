package unity.utils;

/** What a meal is worth to someone with a given hunger. */
public final class Foods {
    public static final int FULL = 20;

    private Foods() {}

    /**
     * The hunger and saturation that would really be gained, less three times the hunger that would go to waste. Saturation
     * can't go above the hunger bar, so what goes over that counts for nothing.
     *
     * @param nutrition what the food adds to the hunger bar
     * @param rich what it adds to saturation
     */
    public static double worth(int hunger, float saturation, int nutrition, float rich) {
        int gained = Math.max(0, Math.min(nutrition, FULL - hunger)), after = hunger + gained;
        double kept = Math.min(saturation + rich, after) - Math.min(saturation, after);
        return gained + kept - 3.0 * (nutrition - gained);
    }

    /** Whether eating anything would bring health back sooner: you only heal with 18 hunger or more, and fast with saturation. */
    public static boolean heals(int hunger, float saturation) {
        return hunger < 18 || hunger < FULL && saturation < 1;
    }
}
