package unity.world.regions;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import unity.UnityClient;
import unity.config.JsonStore;
import unity.setting.ColorSetting;

/**
 * How a server splits its world into numbered regions, as a grid of squares. Unity comes with one for Donut SMP;
 * files in {@code config/unityutility/regions} add others or replace it.
 */
public final class RegionGrid {
    /** Neighbouring regions run in the same place. */
    public record Group(String name, int color, ZoneId zone) {}

    public record Cell(int number, Group group) {}

    public final String name;
    public final String dimension;
    public final List<Group> groups;
    private final List<String> servers;
    private final int west, north, cell;
    private final List<List<Cell>> rows;

    private RegionGrid(String name, String dimension, List<Group> groups, List<String> servers, int west, int north, int cell, List<List<Cell>> rows) {
        this.name = name;
        this.dimension = dimension;
        this.groups = groups;
        this.servers = servers;
        this.west = west;
        this.north = north;
        this.cell = cell;
        this.rows = rows;
    }

    public int rows() {
        return rows.size();
    }

    public int columns() {
        return rows.getFirst().size();
    }

    public Cell cell(int column, int row) {
        return column < 0 || row < 0 || row >= rows() || column >= columns() ? null : rows.get(row).get(column);
    }

    /** Where a coordinate is on the grid, in cells from its west or north edge. */
    public double column(double x) {
        return (x - west) / cell;
    }

    public double row(double z) {
        return (z - north) / cell;
    }

    /** Whether this grid belongs to a server's address. */
    public boolean covers(String address) {
        String host = address.toLowerCase(Locale.ROOT).replaceAll(":\\d+$", "");
        for (String server : servers) if (host.equals(server) || host.endsWith("." + server)) return true;
        return false;
    }

    /** Reads a grid, or says what's wrong with it in an {@link IllegalArgumentException}. */
    public static RegionGrid read(JsonObject json) {
        int cell = (int) JsonStore.number(json, "cell", 0);
        if (cell < 16) throw new IllegalArgumentException("\"cell\" must be the width of a region in blocks");
        JsonObject named = JsonStore.object(json, "groups");
        java.util.Map<String, Group> groups = new java.util.LinkedHashMap<>();
        for (String id : named.keySet()) {
            JsonObject g = JsonStore.object(named, id);
            Integer color = ColorSetting.parse(JsonStore.string(g, "color", ""));
            ZoneId zone = null;
            try {
                String text = JsonStore.string(g, "zone", "");
                if (!text.isEmpty()) zone = ZoneId.of(text);
            } catch (DateTimeException e) {
                // Then the legend leaves out its time.
            }
            groups.put(id, new Group(JsonStore.string(g, "name", id), color == null ? 0xFF5B6B84 : color | 0xFF000000, zone));
        }
        List<List<Cell>> rows = new ArrayList<>();
        for (JsonElement line : json.get("rows") instanceof JsonArray a ? a : new JsonArray()) {
            List<Cell> row = new ArrayList<>();
            for (String entry : line.getAsString().trim().split("\\s+")) {
                String[] part = entry.split(":");
                Group group = part.length < 2 ? null : groups.get(part[1]);
                if (group == null) throw new IllegalArgumentException("\"" + entry + "\" should be a number, a colon and one of the groups");
                row.add(new Cell(Integer.parseInt(part[0]), group));
            }
            if (!rows.isEmpty() && rows.getFirst().size() != row.size()) throw new IllegalArgumentException("Every row needs the same number of regions");
            rows.add(List.copyOf(row));
        }
        if (rows.isEmpty()) throw new IllegalArgumentException("There are no \"rows\"");
        List<String> servers = new ArrayList<>();
        if (json.get("servers") instanceof JsonArray list) for (JsonElement s : list) servers.add(s.getAsString().toLowerCase(Locale.ROOT));
        return new RegionGrid(JsonStore.string(json, "name", "Regions"), JsonStore.string(json, "dimension", "minecraft:overworld"), List.copyOf(groups.values()), servers,
            (int) JsonStore.number(json, "west", 0), (int) JsonStore.number(json, "north", 0), cell, rows);
    }

    /** Every grid there is, a person's own first. {@code problems} gets a line for each file that can't be used. */
    public static List<RegionGrid> loadAll(List<String> problems) {
        List<RegionGrid> grids = new ArrayList<>();
        Path folder = UnityClient.get().config.folder.resolve("regions");
        if (Files.isDirectory(folder)) {
            try (Stream<Path> files = Files.list(folder)) {
                for (Path file : files.filter(f -> f.toString().endsWith(".json")).sorted().toList()) {
                    try {
                        JsonObject json = JsonStore.parse(Files.readString(file));
                        if (json == null) throw new IllegalArgumentException("it isn't valid JSON");
                        grids.add(read(json));
                    } catch (IOException | RuntimeException e) {
                        problems.add(file.getFileName() + ": " + e.getMessage());
                    }
                }
            } catch (IOException e) {
                problems.add("The regions folder can't be read");
            }
        }
        try (InputStream in = RegionGrid.class.getResourceAsStream("/assets/unityutility/regions/donutsmp.json")) {
            grids.add(read(JsonStore.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8))));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return grids;
    }
}
