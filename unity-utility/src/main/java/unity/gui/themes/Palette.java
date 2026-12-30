package unity.gui.themes;

/** A theme's colours. Opaque ARGB. */
public record Palette(String name, int background, int background2, int panel, int raised, int accent, int accent2, int glow,
                      int text, int text2, int disabled, int border) {
    static Palette of(String name, int... rgb) {
        for (int i = 0; i < rgb.length; i++) rgb[i] |= 0xFF000000;
        return new Palette(name, rgb[0], rgb[1], rgb[2], rgb[3], rgb[4], rgb[5], rgb[6], rgb[7], rgb[8], rgb[9], rgb[10]);
    }

    int[] colors() {
        return new int[] {background, background2, panel, raised, accent, accent2, glow, text, text2, disabled, border};
    }
}
