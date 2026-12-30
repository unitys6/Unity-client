package unity.test;

import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayInputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unity.UnityClient;
import unity.events.Events.Found;
import unity.modules.exploration.BaseBook;
import unity.modules.utility.DiscordAlerts;
import unity.modules.world.ChestMemory;
import unity.setting.*;
import unity.world.bases.Base;
import unity.world.storage.Stash;

/** What's kept: chests you've opened, bases that were found, and what goes to Discord. */
@SuppressWarnings("UnstableApiUsage")
final class KeepSuite {
    private static final Logger LOG = LoggerFactory.getLogger("unity-test");

    private KeepSuite() {}

    static void run(Driver d) {
        TestWorldSave save;
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            run(world, "gamerule spawn_mobs false", "gamerule advance_time false", "time set noon", "gamemode creative Player0");
            // While Chest Memory is on the shelf nobody can switch it on.
            if (remembers(d)) {
                d.check("chests: what was in it when it was closed", () -> opened(d, world));
                d.check("chests: large ones, barrels, boxes and the ender chest", () -> kinds(d, world));
                d.check("chests: a server's own menu isn't a chest", () -> menu(d, world));
                d.check("chests: looking for something", () -> looking(d, world));
                d.check("chests: the page", () -> chests(d));
                d.check("chests: broken ones are forgotten", () -> broken(d, world));
            }
            d.check("bases: written down with a picture", () -> written(d, world));
            d.check("bases: a better picture from near", () -> nearer(d, world));
            d.check("bases: the page", () -> bases(d, world));
            d.check("discord: a find goes out with its picture", () -> alert(d, world));
            d.check("discord: waits when it's asked to, says what's wrong", () -> trouble(d));
            d.check("discord: the address stays secret", () -> secret(d));
            save = world.getWorldSave();
        }
        try (TestSingleplayerContext world = save.open()) {
            world.getClientWorld().waitForChunksRender(4800);
            d.check("chests and bases: still there the next time", () -> again(d));
        }
    }

    private static void run(TestSingleplayerContext world, String... commands) {
        for (String c : commands) world.getServer().runCommand(c);
    }

    private static boolean remembers(Driver d) {
        return d.ask(() -> unity().modules.byId("chest-memory") != null);
    }

    private static ChestMemory memory() {
        return unity().modules.get(ChestMemory.class);
    }

    private static BaseBook book() {
        return unity().modules.get(BaseBook.class);
    }

    // ------------------------------------------------------------ chests

    /** Goes in front of it, clicks it like you would, and closes it again. */
    private static void open(Driver d, TestSingleplayerContext world, int x, int y, int z) {
        run(world, "tp Player0 " + (x + 0.5) + " " + y + " " + (z - 1.7) + " 0 38");
        d.game.waitTicks(5);
        d.game.getInput().pressKey(o -> o.keyUse);
        d.until("the window", 60, () -> UnityClient.mc().screen instanceof AbstractContainerScreen<?>);
        d.game.waitTicks(6);
        d.game.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
        d.until("it's closed", 40, () -> UnityClient.mc().screen == null);
        d.game.waitTicks(3);
    }

    private static Stash at(Driver d, int x, int y, int z) {
        Stash s = d.ask(() -> memory().stashes().stream().filter(o -> o.covers(x, y, z)).findFirst().orElse(null));
        that(s != null, "nothing remembered at " + x + " " + y + " " + z);
        return s;
    }

    private static void opened(Driver d, TestSingleplayerContext world) {
        run(world, "setblock 0 -60 10 chest", "item replace block 0 -60 10 container.0 with diamond 12", "item replace block 0 -60 10 container.14 with diamond_sword[enchantments={sharpness:5,looting:3}]", "item replace block 0 -60 10 container.26 with splash_potion[potion_contents={potion:\"strength\"}]");
        d.game.waitTicks(5);
        that(d.ask(() -> memory().stashes().isEmpty()), "it knows a chest nobody opened");
        open(d, world, 0, -60, 10);
        Stash s = at(d, 0, -60, 10);
        LOG.info("RESULT {}", s.items().stream().map(h -> h.slot() + " " + h.count() + " " + h.name() + " [" + h.words() + "]").toList());
        same(3, s.items().size(), "stacks");
        same(27, s.size(), "slots");
        same(12, s.count("diamond") - s.count("diamond sword"), "diamonds");
        for (String wanted : new String[] {"sharpness v", "looting", "strength", "sword"}) same(1, s.count(wanted), wanted);
        same(0, s.count("emerald"), "emeralds");
        d.game.waitTicks(20);
        d.shot("chest-peek");
        // Taken out by you: gone from the memory too.
        run(world, "item replace block 0 -60 10 container.0 with air");
        open(d, world, 0, -60, 10);
        same(2, at(d, 0, -60, 10).items().size(), "stacks after taking one out");
        same(1, d.ask(() -> memory().stashes().size()), "chests");
    }

    private static void kinds(Driver d, TestSingleplayerContext world) {
        run(world, "setblock 5 -60 10 chest[type=right,facing=north]", "setblock 4 -60 10 chest[type=left,facing=north]", "item replace block 5 -60 10 container.3 with emerald 7", "item replace block 4 -60 10 container.3 with emerald 9",
            "setblock 9 -60 10 barrel[facing=up]{CustomName:\"Loot\"}", "item replace block 9 -60 10 container.1 with purple_shulker_box[container=[{slot:0,item:{id:\"minecraft:totem_of_undying\",count:1}},{slot:5,item:{id:\"minecraft:emerald\",count:32}}]]",
            "setblock 13 -60 10 cyan_shulker_box", "item replace block 13 -60 10 container.0 with gold_ingot 64",
            "setblock 17 -60 10 ender_chest", "item replace entity Player0 enderchest.4 with netherite_ingot 3");
        for (int x : new int[] {5, 9, 13, 17}) open(d, world, x, -60, 10);
        Stash large = at(d, 4, -60, 10), barrel = at(d, 9, -60, 10), box = at(d, 13, -60, 10);
        that(large == at(d, 5, -60, 10), "the halves are two");
        same(54, large.size(), "slots of the large one");
        same(16, large.count("emerald"), "emeralds");
        same("Loot", barrel.name(), "name of the barrel");
        same(32, barrel.count("emerald"), "emeralds in the box in the barrel");
        same(1, barrel.count("totem"), "totems in the box in the barrel");
        same(1, barrel.count("shulker"), "boxes in the barrel");
        same(64, box.count("gold"), "gold");
        Stash ender = d.ask(() -> memory().stashes().stream().filter(Stash::ender).findFirst().orElse(null));
        that(ender != null && ender.count("netherite") == 3, "ender chest: " + ender);
        same(5, d.ask(() -> memory().stashes().size()), "chests");
        LOG.info("RESULT called {}", d.ask(() -> memory().stashes().stream().map(ChestMemory::title).toList()));
        // Another ender chest shows the same.
        run(world, "setblock 21 -60 10 ender_chest", "tp Player0 21.5 -60 8.3 0 38");
        d.game.waitTicks(20);
        d.shot("chest-peek-ender");
        run(world, "tp Player0 9.5 -60 8.3 0 38");
        d.game.waitTicks(20);
        d.shot("chest-peek-barrel");
    }

    private static void menu(Driver d, TestSingleplayerContext world) {
        int before = d.ask(() -> memory().stashes().size());
        run(world, "tp Player0 -20.5 -60 0.5 0 0");
        d.game.waitTicks(100);
        // A shop, say: a chest's window that no chest was clicked for.
        world.getServer().runOnServer(s -> s.getPlayerList().getPlayers().getFirst().openMenu(new net.minecraft.world.SimpleMenuProvider((id, inventory, player) -> {
            var goods = new net.minecraft.world.SimpleContainer(27);
            goods.setItem(3, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ELYTRA));
            return net.minecraft.world.inventory.ChestMenu.threeRows(id, inventory, goods);
        }, net.minecraft.network.chat.Component.literal("Shop"))));
        d.until("the shop", 60, () -> UnityClient.mc().screen instanceof AbstractContainerScreen<?>);
        d.game.waitTicks(6);
        d.game.getInput().pressKey(GLFW.GLFW_KEY_ESCAPE);
        d.game.waitTicks(5);
        same(before, d.ask(() -> memory().stashes().size()), "chests");
        that(d.ask(() -> memory().stashes().stream().allMatch(s -> s.count("elytra") == 0)), "the shop counts as a chest");
    }

    private static void looking(Driver d, TestSingleplayerContext world) {
        run(world, "tp Player0 8.5 -57 -4.5 0 22");
        d.set("chest-memory", "Find", (TextSetting t) -> t.set("Emerald"));
        d.until("the chests with emeralds", 60, () -> memory().found() == 2);
        d.game.waitTicks(20);
        d.shot("chest-search");
        same("2 with Emerald", d.ask(() -> memory().status()), "status");
        d.set("chest-memory", "Find", (TextSetting t) -> t.set("sharpness"));
        d.until("the one with the sword", 60, () -> memory().found() == 1);
        d.set("chest-memory", "Find", (TextSetting t) -> t.set(""));
        d.until("none", 60, () -> memory().found() == 0);
    }

    private static void chests(Driver d) {
        d.open("chests");
        d.shot("chests-page");
        d.click("chests/find");
        d.game.getInput().typeChars("emerald");
        d.settle();
        d.shot("chests-page-search");
        same("emerald", d.ask(() -> memory().search().get()), "what's looked for");
        // The barrel's box, under the mouse.
        d.click("chest/9/-60/10barrel");
        d.settle();
        d.click("chests/waypoint");
        that(d.ask(() -> unity().waypoints.all().stream().anyMatch(w -> w.name.equals("Loot"))), "no waypoint");
        d.shot("chests-page-barrel");
        d.set("chest-memory", "Find", (TextSetting t) -> t.set(""));
        d.settle();
        d.click("chest/13/-60/10cyan_shulker_box");
        d.settle();
        d.click("chests/forget");
        d.settle();
        same(4, d.ask(() -> memory().stashes().size()), "chests after forgetting one");
        d.close();
    }

    private static void broken(Driver d, TestSingleplayerContext world) {
        run(world, "tp Player0 5.5 -60 6.5 0 20");
        d.game.waitTicks(5);
        run(world, "setblock 5 -60 10 air");
        d.until("the large one is forgotten", 60, () -> memory().stashes().stream().noneMatch(s -> s.covers(4, -60, 10)));
        // One that's only opened, and stays.
        open(d, world, 0, -60, 10);
        d.game.waitTicks(20);
        that(d.ask(() -> memory().stashes().stream().anyMatch(s -> s.covers(0, -60, 10))), "the other one went too");
    }

    // ------------------------------------------------------------ bases

    private static void find(Driver d, Found.Kind kind, String title, String what, int x, int y, int z) {
        d.tell(() -> UnityClient.get().events.post(new Found(kind, title, what, x, y, z)));
    }

    /** Whether it's a picture of something: more than a few colours in it. */
    private static int[] look(byte[] png) throws java.io.IOException {
        try (NativeImage image = NativeImage.read(new ByteArrayInputStream(png))) {
            java.util.Set<Integer> colors = new java.util.HashSet<>();
            for (int x = 0; x < image.getWidth(); x += 7) for (int y = 0; y < image.getHeight(); y += 7) colors.add(image.getPixel(x, y) & 0xF8F8F8);
            return new int[] {image.getWidth(), image.getHeight(), colors.size()};
        }
    }

    private static int window(Driver d) {
        return d.ask(() -> UnityClient.mc().getWindow().getWidth());
    }

    private static byte[] picture(Driver d, Base b) throws java.io.IOException {
        Path file = d.ask(() -> book().file(b));
        that(file != null && Files.exists(file), "no picture of " + b.name);
        return Files.readAllBytes(file);
    }

    private static void written(Driver d, TestSingleplayerContext world) throws java.io.IOException {
        run(world, "fill 100 -60 100 108 -56 108 oak_planks hollow", "setblock 104 -60 100 oak_door", "fill 101 -59 100 102 -58 100 glass", "setblock 106 -58 99 wall_torch", "tp Player0 104.5 -52 40.5 0 8");
        d.game.waitTicks(80);
        find(d, Found.Kind.BASE, "Base found", "2 chests, a bed and a furnace", 104, -59, 104);
        d.until("it's in the book", 40, () -> book().bases().size() == 1);
        Base b = d.ask(() -> book().bases().getFirst());
        d.until("its picture", 200, () -> !b.picture.isEmpty());
        int[] seen = look(picture(d, b));
        LOG.info("RESULT {} at {} {} {}, picture {} x {} with {} colours", b.name, b.x, b.y, b.z, seen[0], seen[1], seen[2]);
        that(seen[0] == Math.min(960, window(d)) && seen[2] > 40, "the picture shows nothing");
        // The same one again, one it isn't to write down, and another far away.
        find(d, Found.Kind.BASE, "Base found", "2 chests, a bed, a furnace and 14 more", 120, -59, 90);
        find(d, Found.Kind.SPAWNER, "Spawner", "", 5000, 0, 0);
        find(d, Found.Kind.HIDDEN, "Hidden blocks", "9 chests listed", -900, -30, 400);
        d.game.waitTicks(20);
        same("[Base, Hidden blocks]", d.ask(() -> book().bases().stream().map(o -> o.name).toList().toString()), "the book");
        same("2 chests, a bed, a furnace and 14 more", d.ask(() -> b.what), "what's there");
        that(d.ask(() -> b.visited) == 0, "you were never there");
    }

    private static void nearer(Driver d, TestSingleplayerContext world) throws java.io.IOException {
        Base b = d.ask(() -> book().bases().getFirst());
        String before = d.ask(() -> b.picture);
        Path old = d.ask(() -> book().file(b));
        double from = d.ask(() -> b.from);
        run(world, "tp Player0 104.5 -57 84.5 180 0");
        d.game.waitTicks(60);
        same(before, d.ask(() -> b.picture), "the picture while you look away");
        run(world, "tp Player0 104.5 -57 84.5 0 8");
        d.until("a nearer picture", 200, () -> !b.picture.equals(before));
        that(d.ask(() -> b.from) < from / 2, "taken from " + b.from);
        that(look(picture(d, b))[2] > 40, "the new one shows nothing");
        d.until("the old one is deleted", 100, () -> !Files.exists(old));
        that(d.ask(() -> b.visited) > 0, "you were there");
        d.game.waitTicks(100);
        LOG.info("RESULT nearer: from {} to {} m", from, d.ask(() -> b.from));
        d.<BoolSetting>set("base-book", "Marks", s -> s.set(true));
        run(world, "tp Player0 80.5 -50 60.5 -30 12");
        d.game.waitTicks(20);
        d.shot("base-mark");
        d.<BoolSetting>set("base-book", "Marks", s -> s.reset());
    }

    private static void bases(Driver d, TestSingleplayerContext world) {
        run(world, "tp Player0 80.5 -60 -300.5 -30 12");
        d.game.waitTicks(30);
        d.open("bases");
        d.game.waitTicks(20);
        d.shot("bases-page");
        Base b = d.ask(() -> book().bases().stream().filter(o -> o.name.equals("Base")).findFirst().orElseThrow());
        d.click("bases/" + b.id);
        d.settle();
        d.click("bases/note" + b.id);
        d.game.getInput().typeChars("Two people, always asleep by ten. The farm is under the house, take the ladder behind the furnace");
        d.settle();
        d.click("bases/name" + b.id);
        d.game.getInput().typeChars(" by the lake");
        d.settle();
        d.shot("bases-page-note");
        same("Base by the lake", d.ask(() -> b.name), "name");
        that(d.ask(() -> b.note).endsWith("behind the furnace"), "note: " + b.note);
        d.click("bases/waypoint");
        that(d.ask(() -> unity().waypoints.all().stream().anyMatch(w -> w.name.equals("Base by the lake"))), "no waypoint");
        d.click("bases/add");
        d.settle();
        same(3, d.ask(() -> book().bases().size()), "bases with the one here");
        Base other = d.ask(() -> book().bases().stream().filter(o -> o.name.equals("Hidden blocks")).findFirst().orElseThrow());
        d.click("bases/" + other.id);
        d.settle();
        d.click("bases/delete");
        d.settle();
        d.shot("bases-delete");
        d.click("confirm/yes");
        d.settle();
        same(2, d.ask(() -> book().bases().size()), "bases after deleting one");
        d.close();
        find(d, Found.Kind.HIDDEN, "Hidden blocks", "9 chests listed", -910, -30, 390);
        d.game.waitTicks(5);
        same(2, d.ask(() -> book().bases().size()), "the deleted one came back");
    }

    // ------------------------------------------------------------ Discord

    private record Post(String type, byte[] body) {
        /** The message, and the picture if there's one. */
        byte[][] parts() {
            if (type.equals("application/json")) return new byte[][] {body, null};
            String all = new String(body, StandardCharsets.ISO_8859_1), edge = "--" + type.substring(type.indexOf("boundary=") + 9);
            String[] parts = all.split(java.util.regex.Pattern.quote(edge));
            byte[][] out = new byte[2][];
            for (int i = 0; i < 2; i++) out[i] = parts[i + 1].substring(parts[i + 1].indexOf("\r\n\r\n") + 4, parts[i + 1].length() - 2).getBytes(StandardCharsets.ISO_8859_1);
            return out;
        }
    }

    /** Stands in for Discord on this computer. Answers with what's next in line, and with 204 when there's nothing. */
    private static final class Channel implements AutoCloseable {
        final List<Post> posts = new CopyOnWriteArrayList<>();
        final List<Integer> answers = new CopyOnWriteArrayList<>();
        final HttpServer server;

        Channel() throws java.io.IOException {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            server.createContext("/hook", e -> {
                posts.add(new Post(e.getRequestHeaders().getFirst("Content-Type"), e.getRequestBody().readAllBytes()));
                int answer = answers.isEmpty() ? 204 : answers.removeFirst();
                if (answer == 429) e.getResponseHeaders().add("Retry-After", "1.5");
                e.sendResponseHeaders(answer, -1);
                e.close();
            });
            server.start();
        }

        String address() {
            return "http://127.0.0.1:" + server.getAddress().getPort() + "/hook?key=verysecret";
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }

    private static DiscordAlerts alerts() {
        return unity().modules.get(DiscordAlerts.class);
    }

    private static void alert(Driver d, TestSingleplayerContext world) throws java.io.IOException {
        run(world, "tp Player0 104.5 -52 60.5 0 8");
        d.game.waitTicks(60);
        same("no webhook", d.ask(() -> alerts().status()), "status without one");
        try (Channel c = new Channel()) {
            d.set("discord-alerts", "Webhook", (TextSetting t) -> t.set(c.address()));
            d.game.waitTicks(30);
            find(d, Found.Kind.BASE, "Base found", "2 chests @everyone", 104, -59, 104);
            find(d, Found.Kind.BASE, "Base found", "the same one", 110, -59, 100);
            find(d, Found.Kind.PLACE, "Built", "not asked for", 9000, 0, 0);
            d.until("the message", 400, () -> c.posts.size() == 1);
            d.game.waitTicks(80);
            same(1, c.posts.size(), "messages");
            byte[][] parts = c.posts.getFirst().parts();
            JsonObject m = JsonParser.parseString(new String(parts[0], StandardCharsets.UTF_8)).getAsJsonObject();
            LOG.info("RESULT message {}", m);
            JsonObject e = m.getAsJsonArray("embeds").get(0).getAsJsonObject();
            same("Base found", e.get("title").getAsString(), "title");
            that(e.getAsJsonArray("fields").toString().contains("104 -59 104"), "no coordinates");
            that(!m.has("content") && m.getAsJsonObject("allowed_mentions").getAsJsonArray("parse").isEmpty(), "it pings somebody");
            int[] seen = look(parts[1]);
            LOG.info("RESULT its picture {} x {} with {} colours, {} KB", seen[0], seen[1], seen[2], parts[1].length / 1024);
            that(seen[0] == Math.min(1280, window(d)) && seen[2] > 40, "the picture shows nothing");
            Files.write(Path.of("discord-view.png"), parts[1]);
            // Without a picture and without the coordinates, for those who don't want them in there.
            d.<BoolSetting>set("discord-alerts", "Picture", s -> s.set(false));
            d.<BoolSetting>set("discord-alerts", "Coordinates", s -> s.set(false));
            find(d, Found.Kind.ELYTRA, "Elytra", "in an item frame", 4000, 70, 4000);
            d.until("the second", 400, () -> c.posts.size() == 2);
            that(c.posts.get(1).type.equals("application/json") && !new String(c.posts.get(1).body, StandardCharsets.UTF_8).contains("4000"), "it tells where: " + new String(c.posts.get(1).body, StandardCharsets.UTF_8));
            d.<BoolSetting>set("discord-alerts", "Coordinates", s -> s.reset());
        }
    }

    private static void trouble(Driver d) throws java.io.IOException {
        try (Channel c = new Channel()) {
            d.set("discord-alerts", "Webhook", (TextSetting t) -> t.set(c.address()));
            c.answers.addAll(List.of(429, 500, 204));
            int sent = d.ask(() -> alerts().sent());
            long began = System.nanoTime();
            find(d, Found.Kind.SHIP, "End ship", "", 7000, 80, 7000);
            find(d, Found.Kind.SHIP, "End ship", "", 8000, 80, 8000);
            d.until("both got through", 1600, () -> alerts().sent() == sent + 2);
            LOG.info("RESULT sent {} posts for 2 messages in {} s", c.posts.size(), (System.nanoTime() - began) / 1_000_000_000L);
            same(4, c.posts.size(), "posts");
            that(new String(c.posts.get(2).body, StandardCharsets.UTF_8).contains("7000") && new String(c.posts.get(3).body, StandardCharsets.UTF_8).contains("8000"), "not in their order");
            c.answers.add(404);
            find(d, Found.Kind.SHIP, "End ship", "", 9000, 80, 9000);
            d.until("it says so", 400, () -> alerts().status().contains("doesn't know this webhook"));
            d.game.waitTicks(10);
            d.shot("discord-gone");
        }
        d.set("discord-alerts", "Webhook", (TextSetting t) -> t.set("https://example.com/hook"));
        same("not a webhook", d.ask(() -> alerts().status()), "status with a wrong one");
    }

    private static void secret(Driver d) throws java.io.IOException {
        try (Channel c = new Channel()) {
            d.set("discord-alerts", "Webhook", (TextSetting t) -> t.set(""));
            d.open("utility");
            d.reveal("card/discord-alerts");
            d.click("card/discord-alerts");
            d.settle();
            String id = d.ask(() -> {
                unity.gui.clickgui.UnityScreen.ui().placed = new java.util.HashMap<>();
                return alerts().settings().stream().filter(s -> s.name.equals("Webhook")).findFirst().orElseThrow().id;
            });
            d.game.waitTicks(3);
            String field = d.ask(() -> unity.gui.clickgui.UnityScreen.ui().placed.keySet().stream().filter(k -> k.contains("discord-alerts") && k.endsWith("/" + id)).findFirst().orElse(null));
            that(field != null, "no field for the webhook: " + d.ask(() -> unity.gui.clickgui.UnityScreen.ui().placed.keySet()));
            d.click(field);
            d.paste(c.address());
            d.game.getInput().pressKey(GLFW.GLFW_KEY_ENTER);
            d.game.waitTicks(30);
            d.shot("discord-settings");
            same(c.address(), d.ask(() -> (Object) alerts().settings().stream().filter(s -> s.name.equals("Webhook")).findFirst().orElseThrow().get()), "the address after pasting it");
            String button = d.ask(() -> alerts().settings().stream().filter(s -> s.name.equals("Test")).findFirst().orElseThrow().id);
            String test = field.substring(0, field.length() - id.length()) + button;
            // Further down than the window goes.
            for (int i = 0; i < 20 && !d.ask(() -> unity.gui.clickgui.UnityScreen.ui().placed.containsKey(test)); i++) {
                d.game.getInput().scroll(-1);
                d.game.waitTicks(8);
                d.tell(() -> unity.gui.clickgui.UnityScreen.ui().placed = new java.util.HashMap<>());
                d.game.waitTicks(2);
            }
            // It may only just look out from behind the buttons at the bottom.
            for (int i = 0; i < 6; i++) d.game.getInput().scroll(-1);
            d.settle();
            d.click(test);
            d.until("the test message", 200, () -> c.posts.size() == 1);
            that(new String(c.posts.getFirst().parts()[0], StandardCharsets.UTF_8).contains("It works"), "another message");
            d.game.waitTicks(20);
            d.close();
        }
        d.tell(() -> unity().config.save(false));
        d.game.waitTicks(60);
        // Only in its own file.
        List<String> with = new java.util.ArrayList<>();
        Path root = Path.of(".").toAbsolutePath().normalize();
        try (var files = Files.walk(root)) {
            for (Path p : files.filter(Files::isRegularFile).filter(p -> p.toString().matches(".*\\.(json|log|txt|corrupt|tmp|toml|properties)")).toList()) if (Files.readString(p, StandardCharsets.ISO_8859_1).contains("verysecret")) with.add(root.relativize(p).toString());
        }
        LOG.info("RESULT the address is in {}", with);
        that(with.size() == 1 && with.getFirst().endsWith("discord.json"), "the address is in " + with);
        d.set("discord-alerts", "Webhook", (TextSetting t) -> t.set(""));
        d.game.waitTicks(40);
    }

    private static void again(Driver d) {
        boolean chests = remembers(d);
        if (chests) {
            d.until("the chests", 200, () -> !memory().stashes().isEmpty());
            same(1, at(d, 0, -60, 10).count("sharpness"), "swords in the first chest");
            that(d.ask(() -> memory().stashes().stream().anyMatch(s -> s.ender() && s.count("netherite") == 3)), "the ender chest");
        } else d.until("the bases", 200, () -> !book().bases().isEmpty());
        List<Base> bases = d.ask(() -> List.copyOf(book().bases()));
        that(bases.stream().anyMatch(b -> b.name.equals("Base by the lake") && b.note.startsWith("Two people") && !b.picture.isEmpty() && b.visited > 0), "bases: " + bases.stream().map(b -> b.name + ": " + b.note).toList());
        d.open("bases");
        d.game.waitTicks(20);
        d.shot("bases-again");
        d.close();
        that(d.on("base-book") && d.on("discord-alerts"), "not on from the start");
    }
}
