package unity.pets;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.Identifier;
import unity.UnityClient;

/** The boxes and the paint of something home-made: a pet or a hand. Both come out of the scripts in {@code art}. */
public final class Shape {
    private static final Map<String, Shape> KNOWN = new HashMap<>();

    public final ModelPart root;
    /** Every part by its name. */
    public final Map<String, ModelPart> parts = new LinkedHashMap<>();
    final Identifier paint, glow;
    /** Whether one can see through some of it. */
    final boolean clear;

    private Shape(ModelPart root, Identifier paint, Identifier glow, boolean clear) {
        this.root = root;
        this.paint = paint;
        this.glow = glow;
        this.clear = clear;
    }

    public static Shape of(String name) {
        return KNOWN.computeIfAbsent(name, Shape::read);
    }

    private static Shape read(String name) {
        var files = UnityClient.mc().getResourceManager();
        JsonObject all;
        try (var in = new InputStreamReader(files.open(id("pets/" + name + ".json")), StandardCharsets.UTF_8)) {
            all = JsonParser.parseReader(in).getAsJsonObject();
        } catch (IOException e) {
            throw new IllegalStateException("The shape of the " + name + " is missing", e);
        }
        MeshDefinition mesh = new MeshDefinition();
        Map<String, PartDefinition> made = new HashMap<>();
        Map<String, String> parents = new LinkedHashMap<>();
        for (JsonElement e : all.getAsJsonArray("parts")) {
            JsonObject part = e.getAsJsonObject();
            String called = part.get("name").getAsString(), parent = part.has("parent") ? part.get("parent").getAsString() : null;
            CubeListBuilder boxes = CubeListBuilder.create();
            if (part.has("boxes")) for (JsonElement b : part.getAsJsonArray("boxes")) {
                float[] n = numbers(b.getAsJsonArray());
                boxes.texOffs((int) n[6], (int) n[7]).addBox(n[0], n[1], n[2], n[3], n[4], n[5], CubeDeformation.NONE);
            }
            float[] at = numbers(part.getAsJsonArray("pivot")), turn = part.has("turn") ? numbers(part.getAsJsonArray("turn")) : new float[3];
            made.put(called, (parent == null ? mesh.getRoot() : made.get(parent)).addOrReplaceChild(called, boxes, PartPose.offsetAndRotation(at[0], at[1], at[2], turn[0], turn[1], turn[2])));
            parents.put(called, parent);
        }
        ModelPart root = LayerDefinition.create(mesh, all.get("wide").getAsInt(), all.get("high").getAsInt()).bakeRoot();
        Identifier glow = id("textures/pet/" + name + "_glow.png");
        Shape shape = new Shape(root, id("textures/pet/" + name + ".png"), files.getResource(glow).isPresent() ? glow : null, all.has("clear") && all.get("clear").getAsBoolean());
        parents.forEach((part, parent) -> shape.parts.put(part, (parent == null ? root : shape.parts.get(parent)).getChild(part)));
        return shape;
    }

    private static float[] numbers(JsonArray a) {
        float[] out = new float[a.size()];
        for (int i = 0; i < out.length; i++) out[i] = a.get(i).getAsFloat();
        return out;
    }

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("unityutility", path);
    }
}
