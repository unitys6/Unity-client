package unity.utils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import unity.UnityClient;
import unity.modules.world.BaseDebug;
import unity.world.analysis.ChunkReport;
import unity.world.analysis.Dig;
import unity.world.analysis.Evidence;
import unity.world.analysis.Masking;
import unity.world.analysis.Site;
import unity.world.underground.ChunkExtras;
import unity.world.underground.Clue;

/**
 * Everything the client knows about one place as a text file, to work out why it was marked. Has the place's coordinates
 * and what's written on signs in it, but neither the server's address nor the names of players who were seen.
 */
public final class BaseReport {
    /** Chunks around the place that go into it. */
    private static final int AROUND = 2;

    private BaseReport() {}

    public static Path folder() {
        return UnityClient.get().config.folder.resolve("reports");
    }

    /** @param then gets the file on the client's own thread, or null when it couldn't be written */
    public static void save(BaseDebug.Place place, Consumer<Path> then) {
        String text = write(place);
        Path file = folder().resolve("base-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss")) + ".txt");
        UnityClient.get().workers.io(() -> {
            Path done = file;
            try {
                Files.createDirectories(file.getParent());
                Files.writeString(file, text);
            } catch (IOException error) {
                UnityClient.LOG.error("Couldn't write the report", error);
                done = null;
            }
            Path to = done;
            UnityClient.mc().execute(() -> then.accept(to));
        });
    }

    static String write(BaseDebug.Place place) {
        var mc = UnityClient.mc();
        var client = UnityClient.get();
        StringBuilder out = new StringBuilder();
        line(out, "UNITY BASE REPORT");
        line(out, "client " + FabricLoader.getInstance().getModContainer("unityutility").map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?") + ", Minecraft " + SharedConstants.getCurrentVersion().name());
        line(out, "dimension " + client.session.dimension() + ", y " + mc.level.getMinY() + " to " + (mc.level.getMinY() + mc.level.getHeight() - 1) + ", chunks reach " + mc.options.getEffectiveRenderDistance());
        var view = client.underground.view();
        line(out, "server: " + view.ground().title() + ". " + view.ground().detail());
        line(out, "you stand at " + mc.player.blockPosition().toShortString());
        line(out, "");
        line(out, "PLACE " + place.title() + ", score " + place.score() + ", at " + place.x() + " " + place.y() + " " + place.z() + " (" + place.from() + ")");
        for (Site s : client.world.region().sites()) if (near(s.x(), s.z(), place)) line(out, "  site " + s.title() + " " + s.score() + ", " + s.chunks() + " chunks, " + s.tags() + ": " + s.why());
        for (Dig d : client.world.region().digs()) if (near(d.box()[0], d.box()[2], place)) line(out, "  dug " + d.type() + " " + Arrays.toString(d.box()) + " closed " + d.closed());
        client.predictions.all().stream().filter(p -> p.subject() == null && near((int) p.x(), (int) p.z(), place)).forEach(p -> line(out, "  guess " + p.kind() + " " + Math.round(p.confidence() * 100) + "%: " + p.title() + ". " + p.summary()));
        for (Clue c : client.underground.clues()) if (near(c.x(), c.z(), place)) line(out, "  clue " + c.kind() + " " + Math.round(c.confidence() * 100) + "% at " + c.x() + " " + c.y() + " " + c.z() + ": " + c.detail());
        int cx = place.x() >> 4, cz = place.z() >> 4;
        for (int x = cx - AROUND; x <= cx + AROUND; x++) for (int z = cz - AROUND; z <= cz + AROUND; z++) chunk(out, x, z);
        return out.toString();
    }

    private static boolean near(int x, int z, BaseDebug.Place place) {
        return Math.abs(x - place.x()) <= 48 && Math.abs(z - place.z()) <= 48;
    }

    private static void chunk(StringBuilder out, int x, int z) {
        line(out, "");
        ChunkReport r = UnityClient.get().world.report(x, z);
        LevelChunk chunk = UnityClient.mc().level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false);
        line(out, "CHUNK " + x + " " + z + (chunk == null ? ", not sent" : "") + (r == null ? ", not looked at yet" : ", score " + r.score + " " + r.classification + ", looked at " + (System.currentTimeMillis() - r.time) / 1000 + " s ago"));
        if (r != null) {
            for (Evidence e : r.evidence) line(out, "  " + (e.weight() > 0 ? "+" + Math.round(e.weight() * e.confidence() * 100) : "  ") + " " + e.kind() + " \"" + e.title() + "\" weight " + e.weight() + " sure " + e.confidence() + (e.box() == null ? "" : " " + Arrays.toString(e.box())) + ": " + e.detail());
            Masking.Summary m = r.masked;
            line(out, "  ground " + m.ground() + ", held back " + m.held() + " as " + m.filler() + ", swapped " + m.faked() + (m.air() ? " with air" : "") + ", bare " + m.bare() + ", covered " + m.cover());
            line(out, "  surface " + r.surface.min() + " to " + r.surface.max() + String.format(Locale.ROOT, ", rough %.2f, hollow %.3f", r.surface.roughness(), r.caves) + ", kept loaded " + r.exposure.atLeast() + " s, live changes " + r.activity);
            line(out, "  structures here " + r.signs + ", close by " + r.around + ", counted " + r.structures);
            if (r.changes != null) line(out, "  since last visit: " + r.changes.placed() + " added, " + r.changes.removed() + " removed, " + r.changes.replaced() + " swapped, " + r.changes.deep() + " deep");
            if (!r.spots.isEmpty()) line(out, "  base blocks " + r.spots.stream().map(s -> s.block() + " " + s.x() + " " + s.y() + " " + s.z()).collect(Collectors.joining(", ")));
            if (!r.lights.isEmpty()) line(out, "  lamps " + r.lights.stream().limit(40).map(s -> s.block() + " " + s.x() + " " + s.y() + " " + s.z()).collect(Collectors.joining(", ")));
            line(out, "  blocks " + r.blocks.entrySet().stream().map(e -> e.getValue() + " " + e.getKey()).collect(Collectors.joining(", ")));
        }
        if (chunk == null) return;
        Map<BlockPos, String> data = new TreeMap<>(Comparator.comparingLong(BlockPos::asLong));
        for (BlockEntity b : chunk.getBlockEntities().values()) data.put(b.getBlockPos(), BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(b.getType()).getPath() + (b instanceof SignBlockEntity s ? " \"" + words(s) + "\"" : ""));
        for (ChunkExtras.Orphan o : UnityClient.get().underground.orphans(chunk)) data.put(new BlockPos(o.x(), o.y(), o.z()), o.type() + " (without its block)");
        if (!data.isEmpty()) line(out, "  block data " + data.entrySet().stream().limit(300).map(e -> e.getValue() + " " + e.getKey().getX() + " " + e.getKey().getY() + " " + e.getKey().getZ()).collect(Collectors.joining(", ")));
    }

    /** What's written on a sign, front and back, on one line. */
    public static String words(SignBlockEntity sign) {
        StringBuilder out = new StringBuilder();
        for (var side : List.of(sign.getFrontText(), sign.getBackText())) for (var line : side.getMessages(false)) {
            String text = line.getString().strip();
            if (!text.isEmpty()) out.append(out.isEmpty() ? "" : " ").append(text);
        }
        return out.toString();
    }

    private static void line(StringBuilder out, String text) {
        out.append(text).append('\n');
    }
}
