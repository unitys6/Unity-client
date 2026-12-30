package unity.world.analysis;

public enum Classification {
    NORMAL("Normal", 0xFF645A78), UNUSUAL("Unusual", 0xFFCDB4FF), POSSIBLY_MODIFIED("Possibly modified", 0xFFA84DFF),
    HIGH_ACTIVITY("High activity", 0xFFFF3DC8), NEEDS_REVIEW("Needs review", 0xFF7D8BFF);

    public final String label;
    public final int color;

    Classification(String label, int color) {
        this.label = label;
        this.color = color;
    }
}
