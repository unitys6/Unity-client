package unity.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/** A config as one short word to paste into a chat: {@code UNITY-} and then only what isn't the way it comes, packed. */
final class ConfigCode {
    static final String START = "UNITY-";
    private static final Pattern CODE = Pattern.compile(START + "([A-Za-z0-9_-]{8,})");
    /** No config is anywhere near as large. A few letters could be made to unpack to gigabytes. */
    private static final int MOST = 4 << 20;

    // Frozen UTF-8 fragments of public module names and common profile fields.
    // Never regenerate v1: zlib records its dictionary ID in every compact code.
    private static final byte[] V1 = dictionary();

    private static byte[] dictionary() {
        try (var input = ConfigCode.class.getResourceAsStream("/unity/config-v1.dict")) {
            if (input == null) throw new IllegalStateException("Missing config dictionary");
            return input.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private ConfigCode() {}

    static String write(JsonObject root) {
        byte[] bytes = root.toString().getBytes(StandardCharsets.UTF_8);
        String normal = encode(bytes, false);
        String compact = encode(bytes, true);
        return compact.length() < normal.length() ? compact : normal;
    }

    private static String encode(byte[] bytes, boolean compact) {
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        try {
            if (compact) deflater.setDictionary(V1);
            deflater.setInput(bytes);
            deflater.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] part = new byte[4096];
            while (!deflater.finished()) out.write(part, 0, deflater.deflate(part));
            return START + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray());
        } finally {
            deflater.end();
        }
    }

    /** Whether there's a code in it, whole or not. */
    static boolean in(String text) {
        return CODE.matcher(text).find();
    }

    /** The config in a piece of text, with or without words around the code; null if the code is damaged or there's none. */
    static JsonObject read(String text) {
        Matcher m = CODE.matcher(text);
        if (!m.find()) return null;
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(Base64.getUrlDecoder().decode(m.group(1)));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] part = new byte[4096];
            while (!inflater.finished()) {
                int n = inflater.inflate(part);
                if (inflater.needsDictionary()) {
                    inflater.setDictionary(V1);
                    continue;
                }
                if ((n == 0 && !inflater.finished()) || out.size() + n > MOST) return null;
                out.write(part, 0, n);
            }
            if (inflater.getRemaining() != 0) return null;
            return JsonStore.parse(out.toString(StandardCharsets.UTF_8));
        } catch (DataFormatException | IllegalArgumentException e) {
            return null;
        } finally {
            inflater.end();
        }
    }

    /** Leaves out of the modules, HUD and keys whatever is as it comes. {@link #complete} puts it back. */
    static void shorten(JsonObject root, JsonObject defaults) {
        Map<ProfileKind, JsonObject> parts = Configs.parts(root), first = Configs.parts(defaults);
        parts.forEach((kind, part) -> {
            if (kind == ProfileKind.THEME || !first.containsKey(kind)) return;
            JsonObject data = JsonStore.object(part, "data"), as = JsonStore.object(first.get(kind), "data");
            for (String id : java.util.List.copyOf(data.keySet())) {
                if (!(data.get(id) instanceof JsonObject entry)) continue;
                JsonObject comes = JsonStore.object(as, id);
                drop(JsonStore.object(entry, "settings"), JsonStore.object(comes, "settings"));
                if (JsonStore.object(entry, "settings").isEmpty()) entry.remove("settings");
                drop(entry, comes);
                // A key is told by its module being there at all.
                if (entry.isEmpty()) data.remove(id);
            }
        });
    }

    /** Puts in what {@link #shorten} left out, so that loading it changes that back too, whatever was set before. */
    static void complete(JsonObject root, JsonObject defaults) {
        Map<ProfileKind, JsonObject> parts = Configs.parts(root), first = Configs.parts(defaults);
        parts.forEach((kind, part) -> {
            if (kind == ProfileKind.THEME || !first.containsKey(kind)) return;
            JsonObject whole = JsonStore.object(first.get(kind), "data").deepCopy();
            fill(whole, JsonStore.object(part, "data"));
            part.add("data", whole);
        });
    }

    private static void fill(JsonObject whole, JsonObject with) {
        for (Map.Entry<String, JsonElement> e : with.entrySet()) {
            if (e.getValue() instanceof JsonObject inner && whole.get(e.getKey()) instanceof JsonObject into) fill(into, inner);
            else whole.add(e.getKey(), e.getValue());
        }
    }

    private static void drop(JsonObject from, JsonObject same) {
        for (Map.Entry<String, JsonElement> e : same.entrySet()) if (e.getValue().equals(from.get(e.getKey()))) from.remove(e.getKey());
    }
}
