package unity.world.sound;

/** Fine display groups independent of the older source filters saved in profiles. */
public enum SoundBand {
    STEPS("Steps",0xff89d8ff), BREAK("Breaking",0xffff9660), PLACE("Placing",0xffedce72),
    STORAGE("Containers",0xff68ead2), DOOR("Doors",0xff9d8cfa), PISTON("Pistons",0xffb3c6d7),
    WATER("Water",0xff539cff), LAVA("Lava",0xfffc613a), MOB("Creatures",0xff62d693),
    USE("Interactions",0xfff1a3ee), BLAST("Blasts",0xffff576c), CART("Minecarts",0xffc3b59c), OTHER("Other",0xffa1adc2);

    public final String label;
    public final int color;

    SoundBand(String label, int color) {
        this.label = label;
        this.color = color;
    }

    public String icon() {
        return switch (this) {
            case STEPS -> "footprints";
            case BREAK -> "pickaxe";
            case PLACE -> "box";
            case STORAGE -> "package";
            case DOOR -> "door-open";
            case PISTON -> "move-3d";
            case WATER -> "droplets";
            case LAVA -> "flame";
            case MOB -> "volume-2";
            case USE -> "hand";
            case BLAST -> "zap";
            case CART -> "layers";
            case OTHER -> "audio-lines";
        };
    }

    public static SoundBand of(String id, SoundKind kind) {
        if (id.endsWith(".step") || id.endsWith(".step_water")) return STEPS;
        if (id.contains("explode") || id.contains("explosion")) return BLAST;
        if (id.startsWith("block.") && (id.endsWith(".break") || id.endsWith(".hit"))) return BREAK;
        if (id.endsWith(".place") || id.endsWith(".place_in_water")) return PLACE;
        if (id.contains("chest.") || id.contains("barrel.") || id.contains("shulker_box.")) return STORAGE;
        if (id.contains("door.") || id.contains("fence_gate.")) return DOOR;
        if (id.contains("piston.")) return PISTON;
        if (id.contains("minecart.")) return CART;
        if (id.contains("water.") || id.contains("bubble_column.")) return WATER;
        if (id.contains("lava.")) return LAVA;
        return kind == SoundKind.MOB ? MOB : kind == SoundKind.USE ? USE : OTHER;
    }
}
