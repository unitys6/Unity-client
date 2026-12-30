package unity.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import unity.modules.Module;
import unity.modules.ModuleInfo;

class ConfigsTest {
    @TempDir
    Path folder;

    private static JsonObject profile(String kind, String data) {
        return JsonStore.parse("{\"format\":1,\"kind\":\"" + kind + "\",\"data\":" + data + "}");
    }

    @Test
    void holdsSomeOrAllOfASetup() {
        JsonObject both = Configs.join(Map.of(ProfileKind.MODULES, profile("modules", "{}"), ProfileKind.HUD, profile("hud", "{}")));
        assertNull(Configs.problem(both));
        assertEquals(Set.of(ProfileKind.MODULES, ProfileKind.HUD), Configs.parts(both).keySet());
        assertEquals("Modules, HUD", Configs.words(Configs.parts(both).keySet()));
        // A profile of one kind works as well, such as one that was shared before there were configs.
        assertEquals(Set.of(ProfileKind.THEME), Configs.parts(profile("theme", "{}")).keySet());
    }

    @Test
    void saysWhatIsNotAConfig() {
        assertNotNull(Configs.problem(null));
        assertNotNull(Configs.problem(new JsonObject()));
        assertNotNull(Configs.problem(JsonStore.parse("{\"kind\":\"config\"}")));
        assertNotNull(Configs.problem(JsonStore.parse("{\"kind\":\"config\",\"format\":99,\"modules\":{\"kind\":\"modules\",\"data\":{}}}")));
        // A part that says it's something else is no part.
        assertNotNull(Configs.problem(JsonStore.parse("{\"kind\":\"config\",\"hud\":{\"kind\":\"modules\",\"data\":{}}}")));
    }

    @Test
    void leavesOutWhatsOnlyForWhoTypedIt() {
        JsonObject modules = profile("modules", "{\"auto-rtp\":{\"enabled\":true,\"settings\":{\"command\":\"pay somebody 1000\",\"range\":200}},\"auto-reconnect\":{\"settings\":{\"then-send\":\"/login secret\"}},\"name-hider\":{\"settings\":{\"also-hide\":\"play.example.org\",\"your-name\":\"You\"}}}");
        JsonObject root = Configs.join(Map.of(ProfileKind.MODULES, modules));
        Configs.clean(root);
        String text = JsonStore.text(root);
        assertFalse(text.contains("pay somebody") || text.contains("secret") || text.contains("play.example.org"), text);
        assertTrue(text.contains("\"range\"") && text.contains("\"your-name\""), text);
        // Nothing to take out is no trouble.
        Configs.clean(Configs.join(Map.of(ProfileKind.HUD, profile("hud", "{}"))));
    }

    @Test
    void aCodeHoldsOnlyWhatIsDifferent() {
        String comes = "{\"esp\":{\"enabled\":false,\"settings\":{\"range\":64.0,\"walls\":true}},\"pet\":{\"enabled\":true,\"settings\":{\"size\":1.0}}}";
        String mine = "{\"esp\":{\"enabled\":true,\"settings\":{\"range\":64.0,\"walls\":false}},\"pet\":{\"enabled\":true,\"settings\":{\"size\":1.0}}}";
        JsonObject root = Configs.join(Map.of(ProfileKind.MODULES, profile("modules", mine)));
        ConfigCode.shorten(root, Configs.join(Map.of(ProfileKind.MODULES, profile("modules", comes))));
        JsonObject read = ConfigCode.read(ConfigCode.write(root));
        JsonObject data = JsonStore.object(Configs.parts(read).get(ProfileKind.MODULES), "data").deepCopy();
        // And whoever loads it has all of it again, whatever they had before.
        ConfigCode.complete(read, Configs.join(Map.of(ProfileKind.MODULES, profile("modules", comes))));
        assertEquals(JsonStore.parse(mine), JsonStore.object(Configs.parts(read).get(ProfileKind.MODULES), "data"));
        assertEquals(JsonStore.parse("{\"esp\":{\"enabled\":true,\"settings\":{\"walls\":false}}}"), data);
    }

    @Test
    void shortCodesRestoreOldSharesAndRejectDamage() {
        String legacy = "UNITY-eNp1kD0OwyAMRu_iGYauuY0JTkAhODJGVRT17iWqujnerPfkn--ChWVHhenlYMs1wgQz1yWv4GDn2As1mC7D-kMHERVvB7uyV1ba744qhkLDVOn0cRCwkQ-F561Z-Ch4knhqh0UraSLJSn4Z20ksB2Vn8alHc3uv9fSRQl8tLBjRHDoLt5Ywy-NLIwey4JulRJ_rL7nM1ZJKXpM-n2WmMeoLKxuaNg";
        JsonObject config = ConfigCode.read(legacy);
        assertNotNull(config);
        String code = ConfigCode.write(config);
        assertTrue(code.length() < legacy.length());
        assertEquals(config, ConfigCode.read("Paste " + code + " here"));
        assertNull(ConfigCode.read(code.substring(0, code.length() - 4)));
        assertNull(ConfigCode.read(code + "abcd"));
        String wrongDictionary = code.substring(0, 10) + (code.charAt(10) == 'A' ? 'B' : 'A') + code.substring(11);
        assertNull(ConfigCode.read(wrongDictionary));
    }

    @Test
    void aCodeCannotFillTheMemory() {
        JsonObject huge = new JsonObject();
        huge.addProperty("x", "a".repeat(20_000_000));
        String code = ConfigCode.write(huge);
        assertTrue(code.length() < 60_000);
        assertNull(ConfigCode.read(code));
        assertNull(ConfigCode.read("UNITY-notreallyone"));
        assertNull(ConfigCode.read("nothing here"));
    }

    @Test
    void addsSharesRenamesAndDeletes() throws Exception {
        Configs configs = new Configs(folder);
        assertTrue(configs.all().isEmpty());
        String text = JsonStore.text(Configs.join(Map.of(ProfileKind.HUD, profile("hud", "{}"))));
        assertNull(configs.add("Mine", text));
        assertNotNull(configs.add("mine", text));
        assertNotNull(configs.add("../out", text));
        assertNotNull(configs.add("Other", "hello"));
        Files.writeString(configs.folder().resolve("notes.json"), "[1, 2]");
        assertEquals(List.of("Mine"), configs.all().stream().map(Configs.Entry::name).toList());
        assertEquals("Mine", configs.find("MINE"));
        assertEquals("Mine 2", configs.free("Mine"));
        assertEquals("a b c", configs.free("a/b\\c"));
        assertEquals("Imported", configs.free("///"));
        String code = configs.share("Mine");
        assertTrue(code.startsWith("UNITY-"), code);
        assertNull(configs.add("From a chat", "try this one: `" + code + "` it's good"));
        assertEquals(Set.of(ProfileKind.HUD), configs.all().stream().filter(e -> e.name().equals("From a chat")).findFirst().orElseThrow().parts());
        assertNotNull(configs.add("Half", code.substring(0, code.length() - 6)));
        assertNull(configs.delete("From a chat"));
        assertNull(configs.share("Nobody"));
        assertNull(configs.rename("Mine", "Yours"));
        assertEquals("Yours", configs.find("yours"));
        assertNull(configs.delete("Yours"));
        assertTrue(configs.all().isEmpty());
        assertNull(configs.before());
        assertNotNull(configs.undo());
    }

    @Test
    void theReadyOnesNameRealModules() throws Exception {
        Path root = Path.of(Module.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Set<String> ids = new HashSet<>();
        try (var files = Files.walk(root.resolve("unity"))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".class") && !p.toString().contains("$") && (p.toString().contains("modules") || p.toString().contains("hud"))).toList()) {
                String name = root.relativize(f).toString().replace('/', '.').replace('\\', '.').replaceAll("\\.class$", "");
                ModuleInfo info = Class.forName(name, false, getClass().getClassLoader()).getAnnotation(ModuleInfo.class);
                if (info != null) ids.add(info.id());
            }
        }
        assertEquals(List.of(), Ready.named().filter(id -> !ids.contains(id)).toList());
        assertEquals(Ready.PVP, Ready.find("pvp"));
    }
}
