package unity.world.analysis;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Every section of a chunk comes with the list of blocks its cells are numbered by. Now and then it names one that none
 * of the cells is: the block was there since the chunk was read from disk, or the server has put rock in its place. That
 * says something where only people bring such a block. A server that adds the same names everywhere to mislead says
 * nothing, so what many chunks name doesn't count.
 */
public final class NameLog {
    /** @param section counted from the bottom of the world, 16 blocks each; @param block its name without "minecraft:" */
    public record Named(int section, String block) {}

    /** With so few chunks looked at, there's no telling what's usual here. */
    static final int ENOUGH = 40;
    /** One storage room doesn't stand in more chunks than this, nor go through more sections of one. */
    private static final int CHUNKS = 9, SECTIONS = 3;
    private static final double PART = 0.06;

    private record Seen(List<Named> strange, Set<Structures> theirs) {}

    private final Map<Long, Seen> chunks = new HashMap<>();
    private final Map<String, Set<Long>> having = new HashMap<>();
    private final Set<String> usual = new HashSet<>();
    private boolean enough;

    /**
     * Notes what a chunk came with.
     *
     * @return chunks that have to be judged again, because more is known now about what's usual
     */
    public synchronized Set<Long> put(long key, Collection<Named> all) {
        Map<String, Integer> names = new HashMap<>();
        Map<String, Set<Integer>> deep = new HashMap<>();
        for (Named n : all) {
            names.put(n.block, 1000);
            deep.computeIfAbsent(n.block, k -> new HashSet<>()).add(n.section);
        }
        List<Named> strange = new ArrayList<>();
        for (Named n : all) if (BlockTraits.base(n.block) && deep.get(n.block).size() <= SECTIONS) strange.add(n);
        Seen before = chunks.put(key, new Seen(strange, names.isEmpty() ? Set.of() : new HashSet<>(Structures.in(names))));
        if (before != null) for (Named n : before.strange) if (having.get(n.block) instanceof Set<Long> s) s.remove(key);
        Set<Long> again = new HashSet<>();
        for (Named n : strange) having.computeIfAbsent(n.block, k -> new HashSet<>()).add(key);
        if (!enough && chunks.size() >= ENOUGH) {
            enough = true;
            having.values().forEach(again::addAll);
        }
        for (Named n : strange) {
            Set<Long> with = having.get(n.block);
            if (with.size() > Math.max(CHUNKS, chunks.size() * PART) && usual.add(n.block)) again.addAll(with);
        }
        again.remove(key);
        return again;
    }

    /** What a chunk names that only people bring, isn't there, and isn't usual on this server. */
    public synchronized List<Named> strange(long key) {
        Seen seen = chunks.get(key);
        if (!enough || seen == null || seen.strange.isEmpty()) return List.of();
        int x = ChunkReport.keyX(key), z = ChunkReport.keyZ(key);
        Set<Structures> near = new HashSet<>();
        for (int dx = -Structures.FURTHEST; dx <= Structures.FURTHEST; dx++) for (int dz = -Structures.FURTHEST; dz <= Structures.FURTHEST; dz++) {
            Seen s = chunks.get(ChunkReport.key(x + dx, z + dz));
            if (s != null) near.addAll(s.theirs);
        }
        return seen.strange.stream().filter(n -> !usual.contains(n.block) && near.stream().noneMatch(s -> s.explains(n.block))).toList();
    }

    /** Names that so many chunks have here that they mean nothing. */
    public synchronized Set<String> usual() {
        return new TreeSet<>(usual);
    }
}
