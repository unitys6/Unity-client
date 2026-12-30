package unity.gui.components;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.lwjgl.glfw.GLFW;
import unity.gui.themes.Theme;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.setting.BlocksSetting;

/** The blocks that are chosen, with a click to take one out, and a field to look for more. */
final class BlockPicker {
    private static final int SHOWN = 5;
    /** What's typed into each field, and what that finds. */
    private static final Map<String, String> TYPED = new HashMap<>();
    private static final Map<String, List<Block>> FOUND = new HashMap<>();

    private BlockPicker() {}

    /** @return the height used */
    static float draw(Ui ui, String id, BlocksSetting setting, float x, float y, float w, Runnable changed) {
        Canvas c = ui.c;
        float cx = x, cy = y;
        String gone = null;
        for (String one : setting.get()) {
            String label = name(one);
            float cw = Math.min(w, c.width(Face.REGULAR, 8, label) + 34);
            if (cx > x && cx + cw > x + w) {
                cx = x;
                cy += 19;
            }
            String key = id + "/" + one;
            boolean over = ui.hover(key, cx, cy, cw, 16);
            float hot = ui.ease(key + "/hot", over ? 1 : 0, 18);
            c.rect(cx, cy, cw, 16, 8, Theme.veil(0.07f + 0.06f * hot));
            c.stroke(cx, cy, cw, 16, 8, 0.5f, Theme.veil(0.12f + 0.1f * hot));
            icon(c, one, cx + 5, cy + 2.5f, 11);
            c.textMid(Face.REGULAR, 8, c.fit(Face.REGULAR, 8, label, cw - 34), cx + 20, cy + 8, Theme.text());
            c.icon("x", cx + cw - 9, cy + 8, 6, Theme.mix(Theme.faint(), Theme.text(), hot));
            if (over) ui.tooltip("Take it out");
            if (ui.click(key, cx, cy, cw, 16)) gone = one;
            cx += cw + 4;
        }
        if (gone != null) {
            setting.toggle(gone);
            changed.run();
        }
        float at = setting.get().isEmpty() ? y : cy + 20;
        String field = id + "/find", before = TYPED.getOrDefault(id, ""), now = ui.textField(field, before, "Add a block by its name", x, at, w, 17, 40, "search");
        if (!now.equals(before) || !FOUND.containsKey(id)) {
            TYPED.put(id, now);
            FOUND.put(id, search(now, setting));
        }
        at += 20;
        List<Block> found = FOUND.get(id);
        Block chosen = !found.isEmpty() && ui.focused(field) && ui.key(GLFW.GLFW_KEY_ENTER) ? found.getFirst() : null;
        for (Block b : found) {
            String one = BuiltInRegistries.BLOCK.getKey(b).toString(), key = id + "/add/" + one;
            float hot = ui.ease(key, ui.hover(key, x, at, w, 16) ? 1 : 0, 18);
            c.rect(x, at, w, 16, 6, Theme.veil(0.03f + 0.07f * hot));
            icon(c, one, x + 5, at + 2.5f, 11);
            c.textMid(Face.REGULAR, 8, c.fit(Face.REGULAR, 8, name(one), w - 40), x + 21, at + 8, Theme.mix(Theme.text2(), Theme.text(), hot));
            c.icon("plus", x + w - 10, at + 8, 7, Theme.mix(Theme.faint(), Theme.accent2(), hot));
            if (ui.click(key, x, at, w, 16)) chosen = b;
            at += 17;
        }
        if (chosen != null) {
            setting.toggle(BuiltInRegistries.BLOCK.getKey(chosen).toString());
            TYPED.put(id, "");
            FOUND.put(id, List.of());
            changed.run();
        }
        if (!now.isBlank() && found.isEmpty() && chosen == null) {
            c.textMid(Face.REGULAR, 7.5f, "No other block is called that", x + 4, at + 5, Theme.faint());
            at += 12;
        }
        return at - y;
    }

    private static String name(String id) {
        Block b = block(id);
        return b == null ? id.substring(id.indexOf(':') + 1).replace('_', ' ') : b.getName().getString();
    }

    private static Block block(String id) {
        return BuiltInRegistries.BLOCK.getOptional(Identifier.parse(id)).orElse(null);
    }

    private static void icon(Canvas c, String id, float x, float y, float size) {
        Block b = block(id);
        ItemStack stack = b == null ? ItemStack.EMPTY : new ItemStack(b);
        if (stack.isEmpty()) c.rect(x + 1, y + 1, size - 2, size - 2, 2, b == null ? Theme.faint() : 0xFF000000 | b.defaultMapColor().col);
        else c.item(stack, x, y, size, false);
    }

    /** By name or id: those that start with it first, then those with a word that does, then the rest. */
    private static List<Block> search(String typed, BlocksSetting setting) {
        String q = typed.strip().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return List.of();
        record Hit(Block block, String name, int rank) {}
        List<Hit> hits = new ArrayList<>();
        for (Block b : BuiltInRegistries.BLOCK) {
            String id = BuiltInRegistries.BLOCK.getKey(b).toString(), name = b.getName().getString().toLowerCase(Locale.ROOT), path = id.substring(id.indexOf(':') + 1).replace('_', ' ');
            if (b == Blocks.AIR || b == Blocks.CAVE_AIR || b == Blocks.VOID_AIR || setting.has(id)) continue;
            int rank = name.equals(q) ? 0 : name.startsWith(q) || path.startsWith(q) ? 1 : name.contains(" " + q) ? 2 : name.contains(q) || path.contains(q) || id.contains(q) ? 3 : 4;
            if (rank < 4) hits.add(new Hit(b, name, rank));
        }
        hits.sort(Comparator.comparingInt(Hit::rank).thenComparingInt(h -> h.name.length()).thenComparing(Hit::name));
        return hits.stream().limit(SHOWN).map(Hit::block).toList();
    }
}
