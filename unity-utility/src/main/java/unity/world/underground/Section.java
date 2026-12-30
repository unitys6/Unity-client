package unity.world.underground;

/**
 * One section of a chunk that was sent.
 *
 * @param solid      share of its cells that are solid, 0 to 1
 * @param fluid      share that's water or lava
 * @param deepslate  share that's deepslate or its ores
 * @param bedrock    number of bedrock blocks
 * @param blockLight brightest light from blocks in it, or -1 when the server sent no such data
 * @param skyLight   whether sky light data is there
 * @param changed    blocks that differ from the last visit
 * @param alongX     open share (0 to 100) of 4x4-block tiles as seen from the south: tile (x, y) at y * 4 + x
 * @param alongZ     the same as seen from the west: tile (z, y) at y * 4 + z
 */
public record Section(int minY, Availability availability, float solid, float fluid, float deepslate, int bedrock, int blockLight, boolean skyLight, int changed, byte[] alongX, byte[] alongZ) {
    public float open() {
        return 1 - solid - fluid;
    }
}
