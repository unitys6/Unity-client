package unity.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ProfileCodecTest {
    @Test
    void whatIsNewIsSwitchedOnOnce() {
        assertTrue(ProfileCodec.later("1.7", "1.6"));
        assertTrue(ProfileCodec.later("1.6", "1.5"));
        assertTrue(ProfileCodec.later("1.10", "1.9"));
        assertFalse(ProfileCodec.later("1.7", "1.7"));
        assertFalse(ProfileCodec.later("1.6", "1.7"));
        assertFalse(ProfileCodec.later("", "1.5"));
    }

    /** Or the modules since then are switched on again at every start, whatever you did with them. */
    @Test
    void newsKeepsUpWithTheNewestModule() throws Exception {
        java.nio.file.Path root = java.nio.file.Path.of(unity.modules.Module.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        int[] news = version(ProfileCodec.NEWS);
        int seen = 0;
        try (var files = java.nio.file.Files.walk(root.resolve("unity/modules"))) {
            for (java.nio.file.Path f : files.filter(p -> p.toString().endsWith(".class") && !p.toString().contains("$")).toList()) {
                String name = root.relativize(f).toString().replace('/', '.').replace('\\', '.').replaceAll("\\.class$", "");
                var info = Class.forName(name, false, getClass().getClassLoader()).getAnnotation(unity.modules.ModuleInfo.class);
                if (info == null || info.since().isEmpty()) continue;
                seen++;
                int[] since = version(info.since());
                assertTrue(since[0] < news[0] || since[0] == news[0] && since[1] <= news[1], info.id() + " is from " + info.since() + ", NEWS says " + ProfileCodec.NEWS);
            }
        }
        assertTrue(seen > 90, "only " + seen + " modules looked at");
    }

    private static int[] version(String v) {
        String[] parts = v.split("\\.");
        return new int[] {Integer.parseInt(parts[0]), Integer.parseInt(parts[1])};
    }
}
