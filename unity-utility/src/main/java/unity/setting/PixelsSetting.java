package unity.setting;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.BitSet;

/** A small square picture in one colour, drawn by hand. */
public final class PixelsSetting extends Setting<BitSet> {
    public final int size;

    /** @param rows the picture to begin with, a line for each row, with # for what's drawn */
    public PixelsSetting(String name, String description, int size, String... rows) {
        super(name, description, read(size, rows));
        this.size = size;
        value = (BitSet) defaultValue.clone();
    }

    /** Smaller pictures go in the middle. */
    public static BitSet read(int size, String... rows) {
        BitSet out = new BitSet(size * size);
        int top = (size - rows.length) / 2;
        for (int y = 0; y < rows.length; y++) {
            int left = (size - rows[y].length()) / 2;
            for (int x = 0; x < rows[y].length(); x++) if (rows[y].charAt(x) == '#' && x + left >= 0 && x + left < size && y + top >= 0 && y + top < size) out.set((y + top) * size + x + left);
        }
        return out;
    }

    public boolean at(int x, int y) {
        return x >= 0 && y >= 0 && x < size && y < size && value.get(y * size + x);
    }

    public void draw(int x, int y, boolean on) {
        if (x < 0 || y < 0 || x >= size || y >= size) return;
        value.set(y * size + x, on);
    }

    @Override
    public void set(BitSet value) {
        this.value = (BitSet) value.clone();
    }

    @Override
    public void reset() {
        value = (BitSet) defaultValue.clone();
    }

    @Override
    public JsonElement save() {
        JsonArray out = new JsonArray();
        for (int y = 0; y < size; y++) {
            StringBuilder row = new StringBuilder();
            for (int x = 0; x < size; x++) row.append(at(x, y) ? '#' : '.');
            out.add(row.toString());
        }
        return out;
    }

    @Override
    public boolean load(JsonElement json) {
        if (!(json instanceof JsonArray rows) || rows.size() != size) return false;
        String[] lines = new String[size];
        for (int i = 0; i < size; i++) {
            if (!(rows.get(i) instanceof JsonPrimitive p) || !p.isString() || p.getAsString().length() != size) return false;
            lines[i] = p.getAsString();
        }
        value = read(size, lines);
        return true;
    }
}
