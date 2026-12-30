package unity.rendering.fonts;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTextureView;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.texture.AbstractTexture;
import unity.UnityClient;

/**
 * Metrics for the distance-field font atlas (built by {@code tools/build_atlas.py}). One small texture
 * gives sharp text at any size, so nothing depends on Minecraft's GUI scale.
 */
public final class FontAtlas {
    /** One glyph: its advance and box (em units, y down from the baseline) and its place in the atlas. */
    public record Glyph(float advance, float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1) {
        boolean visible() {
            return x1 > x0;
        }
    }

    private static final FontAtlas INSTANCE = new FontAtlas();
    private static final int DIRECT = 0x250;
    private final Glyph[][] direct = new Glyph[Face.values().length][DIRECT];
    private final Map<Integer, Glyph>[] others;
    private final float[] cap = new float[Face.values().length];
    private final Map<String, Integer> icons = new HashMap<>();
    /** Distance range of the field, in ems from one extreme to the other. */
    public final float range;

    @SuppressWarnings({"unchecked", "rawtypes"})
    private FontAtlas() {
        others = new Map[Face.values().length];
        try (InputStream in = FontAtlas.class.getResourceAsStream("/assets/unityutility/atlas/glyphs.json")) {
            JsonObject json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            range = 2f * json.get("spread").getAsFloat() / json.get("em").getAsFloat();
            for (Face face : Face.values()) {
                JsonObject data = json.getAsJsonObject("faces").getAsJsonObject(face.key);
                cap[face.ordinal()] = data.get("cap").getAsFloat();
                Map<Integer, Glyph> rest = others[face.ordinal()] = new HashMap<>();
                for (Map.Entry<String, JsonElement> e : data.getAsJsonObject("glyphs").entrySet()) {
                    JsonArray a = e.getValue().getAsJsonArray();
                    float[] v = new float[9];
                    for (int i = 0; i < a.size(); i++) v[i] = a.get(i).getAsFloat();
                    Glyph glyph = new Glyph(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8]);
                    int code = Integer.parseInt(e.getKey());
                    if (code < DIRECT) direct[face.ordinal()][code] = glyph;
                    else rest.put(code, glyph);
                }
            }
            for (Map.Entry<String, JsonElement> e : json.getAsJsonObject("icons").entrySet()) icons.put(e.getKey(), e.getValue().getAsInt());
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("Unity Client's font atlas is missing or damaged", e);
        }
    }

    public static FontAtlas get() {
        return INSTANCE;
    }

    /** The glyph, or null when the atlas doesn't have that character. */
    public Glyph glyph(Face face, int code) {
        return code < DIRECT ? direct[face.ordinal()][code] : others[face.ordinal()].get(code);
    }

    public Glyph icon(String name) {
        Integer code = icons.get(name);
        if (code == null) throw new IllegalArgumentException("No icon called " + name);
        return glyph(Face.ICONS, code);
    }

    /** Height of capitals, in ems. */
    public float cap(Face face) {
        return cap[face.ordinal()];
    }

    /** Whether every character of a line can be drawn from the atlas. */
    public boolean covers(Face face, String text) {
        for (int i = 0; i < text.length(); i++) if (glyph(face, text.charAt(i)) == null) return false;
        return true;
    }

    /**
     * The atlas texture with smooth sampling, and a second texture beside it (the atlas again when there's none:
     * the shader wants both). Loaded by Minecraft's texture manager, so resource reloads just work.
     */
    public static TextureSetup texture(GpuTextureView second) {
        AbstractTexture texture = UnityClient.mc().getTextureManager().getTexture(UnityClient.id("textures/font/atlas.png"));
        GpuSampler smooth = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        return TextureSetup.doubleTexture(texture.getTextureView(), smooth, second == null ? texture.getTextureView() : second, smooth);
    }
}
