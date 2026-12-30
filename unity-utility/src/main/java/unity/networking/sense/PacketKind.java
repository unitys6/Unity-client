package unity.networking.sense;

/** What a packet is about. The group decides its colour; within a group the icon tells kinds apart. */
public enum PacketKind {
    CHUNK("Chunk data", "box", Group.TERRAIN),
    UNLOAD("Chunk unloading", "square-dashed", Group.TERRAIN),
    SECTION("Section updates", "layers", Group.TERRAIN),
    BLOCK("Block updates", "blocks", Group.TERRAIN),
    SPAWN("Entities spawned", "circle-plus", Group.ENTITIES),
    REMOVE("Entities removed", "circle-minus", Group.ENTITIES),
    MOVE("Entity movement", "footprints", Group.ENTITIES),
    ENTITY("Entity details", "shirt", Group.ENTITIES),
    POSITION("Position sync", "locate-fixed", Group.YOU),
    DIMENSION("Dimension changes", "globe", Group.YOU),
    LATENCY("Latency", "timer", Group.OTHER),
    OTHER("Everything else", "ellipsis", Group.OTHER);

    /** Colours that stay apart for colour-blind eyes on the dark panels. */
    public enum Group {
        TERRAIN("Terrain", 0xFF2F8CF5), ENTITIES("Entities", 0xFFE76624), YOU("You", 0xFF00A888), OTHER("Other", 0xFF7C8AA3);

        public final String label;
        public final int color;

        Group(String label, int color) {
            this.label = label;
            this.color = color;
        }
    }

    public static final PacketKind[] ALL = values();

    public final String label, icon;
    public final Group group;

    PacketKind(String label, String icon, Group group) {
        this.label = label;
        this.icon = icon;
        this.group = group;
    }

    public int color() {
        return group.color;
    }
}
