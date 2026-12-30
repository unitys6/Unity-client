package unity.rendering.fonts;

/** The faces in the font atlas. */
public enum Face {
    REGULAR("regular"), SEMIBOLD("semibold"), MONO("mono"), ICONS("icons");

    final String key;

    Face(String key) {
        this.key = key;
    }
}
