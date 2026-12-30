package unity.modules.world;

/** Compass direction without loading Minecraft or its renderer. */
final class BaseBearing {
    private static final String[] BEARING = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};

    /** Horizontal bearing only. A reported height can be the surface of a chunk. */
    static String bearing(double dx, double dz) {
        long distance = Math.round(Math.hypot(dx, dz));
        if (distance == 0) return "Here";
        int sector = Math.floorMod((int) Math.round(Math.atan2(-dx, dz) * 4 / Math.PI), 8);
        return BEARING[sector] + "  " + distance + " m";
    }
}
