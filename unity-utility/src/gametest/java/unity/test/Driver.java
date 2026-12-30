package unity.test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unity.UnityClient;
import unity.core.ClientManager;
import unity.gui.clickgui.UnityScreen;
import unity.gui.components.Ui;
import unity.modules.Module;
import unity.setting.Setting;

/** Runs named checks, keeps going after a failure, and works Unity's interface with a real mouse and keyboard. */
final class Driver {
    static final Logger LOG = LoggerFactory.getLogger("unity-test");

    interface Check {
        void run() throws Exception;
    }

    interface Question<T> {
        T ask() throws Exception;
    }

    final ClientGameTestContext game;
    private final List<String> failures = new ArrayList<>(), passed = new ArrayList<>();
    private int shots;

    Driver(ClientGameTestContext game) {
        this.game = game;
        // Ten minutes without a key and Minecraft draws ten pictures a second, to save power. Here the server waits for them.
        game.runOnClient(mc -> mc.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED));
    }

    /** While working on one thing: a pattern for the checks to run, the rest is left out. */
    private static final String ONLY = System.getenv("UNITY_ONLY");

    /** Whether a check whose name has this in it would run: to leave out a whole world that's not needed. */
    static boolean wants(String part) {
        return ONLY == null || ONLY.contains(part) || !ONLY.matches(".*[a-z]+:.*");
    }

    void check(String name, Check check) {
        if (ONLY != null && !java.util.regex.Pattern.compile(ONLY).matcher(name).find()) return;
        try {
            check.run();
            passed.add(name);
            LOG.info("PASS  {}", name);
        } catch (Throwable error) {
            failures.add(name + ": " + error);
            LOG.error("FAIL  {}", name, error);
            shot("failed-" + name.replaceAll("[^a-zA-Z0-9]+", "-"));
            // What this one left open shouldn't make the next ones fail too.
            tell(() -> {
                if (UnityClient.mc().level != null) UnityClient.mc().setScreen(null);
            });
        }
    }

    void finish() {
        StringBuilder report = new StringBuilder();
        passed.forEach(p -> report.append("PASS  ").append(p).append('\n'));
        failures.forEach(f -> report.append("FAIL  ").append(f).append('\n'));
        try {
            Files.writeString(Path.of("unity-test-report.txt"), report);
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        LOG.info("{} passed, {} failed", passed.size(), failures.size());
        if (!failures.isEmpty()) throw new AssertionError(failures.size() + " checks failed:\n" + String.join("\n", failures));
    }

    static void that(boolean condition, String otherwise) {
        if (!condition) throw new AssertionError(otherwise);
    }

    static void same(Object expected, Object actual, String what) {
        if (!expected.equals(actual)) throw new AssertionError(what + ": expected " + expected + " but got " + actual);
    }

    void shot(String name) {
        game.takeScreenshot(String.format("%02d-%s", ++shots, name));
    }

    /** Asks something on the client thread. */
    <T> T ask(Question<T> question) {
        return game.computeOnClient(mc -> {
            try {
                return question.ask();
            } catch (RuntimeException | Error e) {
                throw e;
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    /** A picture of a module's settings, as they are in the menu. */
    void page(String category, String id) {
        open(category);
        reveal("card/" + id);
        click("card/" + id);
        settle();
        shot("settings-" + id);
        close();
    }

    void tell(Runnable action) {
        game.runOnClient(mc -> action.run());
    }

    void until(String what, int ticks, Question<Boolean> done) {
        for (int i = 0; i < ticks; i++) {
            if (ask(done)) return;
            game.waitTick();
        }
        throw new AssertionError("Waited " + ticks + " ticks for " + what);
    }

    static ClientManager unity() {
        return UnityClient.get();
    }

    Module module(String id) {
        // The ones that left the menu still have to work for those that build on them.
        Module m = unity().modules.byId(id) != null ? unity().modules.byId(id) : unity().modules.shelved(id);
        that(m != null, "no module " + id);
        return m;
    }

    void enable(String... ids) {
        tell(() -> {
            for (String id : ids) module(id).setEnabled(true);
        });
    }

    void disable(String... ids) {
        tell(() -> {
            for (String id : ids) module(id).setEnabled(false);
        });
    }

    boolean on(String id) {
        return ask(() -> module(id).isEnabled());
    }

    /** Changes a setting by the name it's shown with. */
    @SuppressWarnings("unchecked")
    <S extends Setting<?>> void set(String id, String setting, java.util.function.Consumer<S> change) {
        tell(() -> change.accept((S) module(id).settings().stream().filter(s -> s.name.equals(setting)).findFirst().orElseThrow(() -> new AssertionError(id + " has no setting " + setting))));
    }

    /** Types a line into the real chat screen and sends it. */
    void chat(String line) {
        game.getInput().pressKey(o -> o.keyChat);
        game.waitForScreen(net.minecraft.client.gui.screens.ChatScreen.class);
        // Minecraft keeps what was left unsent.
        tell(() -> Driver.<net.minecraft.client.gui.components.EditBox>peek(UnityClient.mc().screen, net.minecraft.client.gui.screens.ChatScreen.class, "input").setValue(""));
        game.getInput().typeChars(line);
        game.getInput().pressKey(GLFW.GLFW_KEY_ENTER);
        game.waitTicks(2);
    }

    /** A private field of one of Minecraft's classes; names aren't obfuscated in the test environment. */
    @SuppressWarnings("unchecked")
    static <T> T peek(Object from, Class<?> type, String field) {
        try {
            var f = type.getDeclaredField(field);
            f.setAccessible(true);
            return (T) f.get(from);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static List<net.minecraft.client.GuiMessage> messages() {
        return peek(UnityClient.mc().gui.getChat(), net.minecraft.client.gui.components.ChatComponent.class, "allMessages");
    }

    /** The latest lines in the chat, newest first. */
    String lastChat() {
        return ask(() -> {
            StringBuilder out = new StringBuilder();
            messages().stream().limit(14).forEach(m -> out.append(m.content().getString()).append('\n'));
            return out.toString();
        });
    }

    // ------------------------------------------------------------ interface

    /** Ctrl+V, which the framework's own keys can't say. */
    void paste(String text) {
        tell(() -> {
            UnityClient.mc().keyboardHandler.setClipboard(text);
            UnityClient.mc().screen.keyPressed(new net.minecraft.client.input.KeyEvent(GLFW.GLFW_KEY_V, 0, GLFW.GLFW_MOD_CONTROL));
        });
        game.waitTicks(3);
    }

    void open(String page) {
        tell(() -> UnityScreen.open(page));
        settle();
    }

    void settle() {
        game.waitTicks(12);
    }

    void close() {
        tell(() -> UnityClient.mc().setScreen(null));
        game.waitTicks(2);
    }

    float[] find(Ui ui, String id) {
        tell(() -> ui.placed = new HashMap<>());
        game.waitTicks(2);
        Map<String, float[]> placed = ask(() -> Map.copyOf(ui.placed));
        float[] at = placed.get(id);
        if (at == null) throw new AssertionError("No widget called " + id + " on screen");
        return at;
    }

    /** Turns the wheel over the cards until one of them is in sight. */
    void reveal(String id) {
        Ui ui = UnityScreen.ui();
        for (int i = 0; i < 30; i++) {
            tell(() -> ui.placed = new HashMap<>());
            game.waitTicks(2);
            Map<String, float[]> placed = ask(() -> Map.copyOf(ui.placed));
            if (placed.containsKey(id)) {
                // It may be cut off at the edge still.
                if (i > 0) game.getInput().scroll(-1);
                settle();
                return;
            }
            // The one nearest the middle: the wheel does nothing over one that's cut off at the edge.
            float middle = ask(() -> UnityClient.mc().getWindow().getHeight() / 2f);
            String other = placed.keySet().stream().filter(k -> k.matches("card/[a-z-]+"))
                .min(java.util.Comparator.comparingDouble(k -> Math.abs(placed.get(k)[1] + placed.get(k)[3] / 2 - middle))).orElseThrow(() -> new AssertionError("No cards on screen"));
            point(ui, other);
            game.getInput().scroll(-1);
            settle();
        }
        throw new AssertionError("No widget called " + id + " however far down");
    }

    void point(Ui ui, String id) {
        float[] at = find(ui, id);
        move(at[0] + at[2] / 2, at[1] + at[3] / 2);
    }

    void move(double x, double y) {
        double k = ask(() -> UnityClient.mc().getWindow().getScreenWidth() / (double) UnityClient.mc().getWindow().getWidth());
        game.getInput().setCursorPos(x * k, y * k);
        game.waitTick();
    }

    void click(String id) {
        click(UnityScreen.ui(), id, 0);
    }

    void click(Ui ui, String id, int button) {
        point(ui, id);
        game.getInput().pressMouse(button);
        game.waitTicks(3);
    }

    void drag(Ui ui, String id, double dx, double dy) {
        point(ui, id);
        float[] at = find(ui, id);
        double x = at[0] + at[2] / 2, y = at[1] + at[3] / 2;
        game.getInput().holdMouse(0);
        game.waitTick();
        for (int i = 1; i <= 4; i++) move(x + dx * i / 4, y + dy * i / 4);
        game.getInput().releaseMouse(0);
        game.waitTicks(2);
    }

    /** How many chunks a tick Minecraft asks the server for: fewer when it thinks it's slow. */
    static String rate(net.minecraft.client.Minecraft mc) {
        try {
            var field = net.minecraft.client.multiplayer.ClientPacketListener.class.getDeclaredField("chunkBatchSizeCalculator");
            field.setAccessible(true);
            Object calculator = field.get(mc.getConnection());
            var ask = calculator.getClass().getDeclaredMethod("getDesiredChunksPerTick");
            ask.setAccessible(true);
            return String.valueOf(ask.invoke(calculator));
        } catch (ReflectiveOperationException e) {
            return e.toString();
        }
    }
}
