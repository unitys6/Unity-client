package unity.test;

import static unity.test.Driver.same;
import static unity.test.Driver.that;
import static unity.test.Driver.unity;

import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import unity.modules.exploration.BaseHunter;
import unity.modules.exploration.ElytraFinder;
import unity.modules.exploration.ElytraFinder.State;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.travel.Travel;

/** Elytras in End ships and elsewhere, and a base that's found by going there. */
@SuppressWarnings("UnstableApiUsage")
final class HuntSuite {
    private static final String END = "execute in minecraft:the_end run ", ELYTRA = "elytra-finder", BASE = "base-hunter";
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("unity-test");

    private HuntSuite() {}

    static void run(Driver d) {
        // Tests go without structures unless they ask for them.
        try (TestSingleplayerContext world = d.game.worldBuilder().adjustSettings(s -> {
            s.setWorldType(new WorldCreationUiState.WorldTypeEntry(s.getSettings().worldgenLoadContext().lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)));
            s.setGenerateStructures(true);
            s.setSeed("20261227");
        }).create()) {
            world.getClientWorld().waitForChunksRender(4800);
            // They have messages of their own.
            d.disable("chunk-sleuth", "new-chunks", "netherite-finder", "underground-map", "spawner-notifier", "pearl-finder", "player-detection");
            run(world, "gamemode creative Player0", "difficulty peaceful");
            d.check("elytra in a frame in the nether", () -> frames(d, world));
            d.check("ships built from the game's own blocks", () -> ships(d, world));
            d.check("a ship of a real end city", () -> real(d, world));
            d.check("goes to the elytra and takes it", () -> fetch(d, world));
            d.check("searches the end by itself", () -> search(d, world));
            d.check("flies straight to a ship when the seed is known", () -> straight(d, world));
        }
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            d.disable("chunk-sleuth", "new-chunks", "netherite-finder", "underground-map", "spawner-notifier", "pearl-finder", "player-detection");
            d.check("walks past a trial chamber to a base", () -> bases(d, world));
        }
    }

    private static void run(TestSingleplayerContext world, String... commands) {
        for (String c : commands) world.getServer().runCommand(c);
    }

    private static List<ElytraFinder.Place> places(Driver d) {
        return d.ask(() -> unity().modules.get(ElytraFinder.class).places());
    }

    private static State state(Driver d, BlockPos at) {
        return places(d).stream().filter(p -> p.at().equals(at)).map(ElytraFinder.Place::state).findFirst().orElse(null);
    }

    private static void frames(Driver d, TestSingleplayerContext world) {
        String n = "execute in minecraft:the_nether run ";
        run(world, n + "forceload add 0 0 15 15", n + "fill 0 100 0 15 100 15 stone", n + "fill 0 101 0 15 106 15 air", n + "fill 4 101 12 8 103 12 stone",
            n + "summon item_frame 5 102 11 {Facing:2b,Item:{id:\"minecraft:elytra\",count:1}}", n + "summon item_frame 7 102 11 {Facing:2b,Item:{id:\"minecraft:diamond_sword\",count:1}}", n + "tp Player0 6 101 5 0 0");
        d.until("the nether", 400, () -> unity().session.dimension().equals("minecraft:the_nether"));
        d.game.waitTicks(40);
        int before = d.ask(() -> unity().notifications.posted());
        d.enable(ELYTRA);
        BlockPos at = new BlockPos(5, 102, 11);
        d.until("the elytra", 200, () -> !unity().modules.get(ElytraFinder.class).places().isEmpty());
        that(state(d, at) == State.ELYTRA, "found " + places(d));
        that(d.lastChat().contains("Elytra found at 5 102 11"), "chat: " + d.lastChat());
        same(0, d.ask(() -> unity().modules.get(ElytraFinder.class).framed().size()), "other frames while they're off");
        d.<BoolSetting>set(ELYTRA, "All item frames", s -> s.set(true));
        d.until("the sword", 100, () -> unity().modules.get(ElytraFinder.class).framed().size() == 1);
        same("Diamond Sword", d.ask(() -> unity().modules.get(ElytraFinder.class).framed().getFirst().item()), "in the other frame");
        d.game.waitTicks(40);
        same(before + 1, d.ask(() -> unity().notifications.posted()), "messages");
        d.settle();
        d.shot("elytra-frames");
        // Somebody takes it, and then the frame.
        world.getServer().runOnServer(s -> frame(s.getLevel(Level.NETHER), at).setItem(net.minecraft.world.item.ItemStack.EMPTY));
        d.until("the empty frame", 100, () -> unity().modules.get(ElytraFinder.class).places().getFirst().state() == State.EMPTY);
        world.getServer().runOnServer(s -> frame(s.getLevel(Level.NETHER), at).discard());
        d.until("no frame", 200, () -> unity().modules.get(ElytraFinder.class).places().getFirst().state() == State.GONE);
        d.<BoolSetting>set(ELYTRA, "All item frames", s -> s.reset());
        d.disable(ELYTRA);
    }

    private static ItemFrame frame(ServerLevel level, BlockPos at) {
        return level.getEntities(EntityType.ITEM_FRAME, f -> f.getPos().equals(at)).getFirst();
    }

    /** One whole ship, one turned round without its head whose frame is empty, one with no frame, and a head on a purpur wall. */
    private static void ships(Driver d, TestSingleplayerContext world) {
        run(world, END + "forceload add 2990 -40 3110 60", END + "fill 2998 128 -30 3002 128 -26 stone", END + "tp Player0 3000 130 -28 0 30");
        d.until("the end", 400, () -> unity().session.dimension().equals("minecraft:the_end"));
        d.game.waitTicks(60);
        run(world, END + "place template minecraft:end_city/ship 3000 100 0", END + "setblock 3006 105 7 air",
            END + "summon item_frame 3006 105 7 {Facing:3b,Item:{id:\"minecraft:elytra\",count:1}}",
            END + "place template minecraft:end_city/ship 3050 100 20 180", END + "setblock 3044 105 13 air", END + "setblock 3044 108 20 air",
            END + "summon item_frame 3044 105 13 {Facing:2b}",
            END + "place template minecraft:end_city/ship 3030 100 -10 clockwise_90", END + "setblock 3023 105 -4 air",
            END + "fill 2990 100 -20 2996 104 -20 purpur_block", END + "setblock 2993 102 -21 dragon_wall_head[facing=north]");
        BlockPos whole = new BlockPos(3006, 105, 7), empty = new BlockPos(3044, 105, 13), bare = new BlockPos(3023, 105, -4);
        d.enable(ELYTRA);
        d.until("three ships", 1200, () -> unity().modules.get(ElytraFinder.class).places().size() >= 3);
        d.game.waitTicks(100);
        LOG.info("MEASURE ships {}", places(d));
        same(3, places(d).size(), "ships in " + places(d));
        that(state(d, whole) != null && state(d, empty) != null && state(d, bare) != null, "ships at " + places(d));
        d.settle();
        d.shot("elytra-ships");
        // Beside each of them it's clear what's in the frame.
        run(world, "gamemode spectator Player0", END + "tp Player0 3006 105 10 180 0");
        d.until("the elytra", 300, () -> unity().modules.get(ElytraFinder.class).places().getFirst().state() == State.ELYTRA);
        d.settle();
        d.shot("elytra-in-ship");
        run(world, END + "tp Player0 3044 105 10 0 0");
        d.until("the empty frame", 300, () -> state(unity().modules.get(ElytraFinder.class), empty) == State.EMPTY);
        run(world, END + "tp Player0 3026 105 -4 90 0");
        d.until("that the frame is gone", 300, () -> state(unity().modules.get(ElytraFinder.class), bare) == State.GONE);
        that(state(d, whole) == State.ELYTRA, "the first is " + state(d, whole));
        // It's known again the next time, without another message.
        d.disable(ELYTRA);
        d.game.waitTicks(20);
        int before = d.ask(() -> unity().notifications.posted());
        d.enable(ELYTRA);
        d.game.waitTicks(100);
        same(3, places(d).size(), "ships the second time");
        same(before, d.ask(() -> unity().notifications.posted()), "messages");
        d.disable(ELYTRA);
        run(world, "gamemode creative Player0");
    }

    private static State state(ElytraFinder finder, BlockPos at) {
        return finder.places().stream().filter(p -> p.at().equals(at)).map(ElytraFinder.Place::state).findFirst().orElse(null);
    }

    private static volatile BlockPos frame;

    /** The nearest city with a ship that the game itself makes. */
    private static void real(Driver d, TestSingleplayerContext world) {
        BoundingBox ship = world.getServer().computeOnServer(s -> {
            ServerLevel end = s.getLevel(Level.END);
            var structure = end.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.END_CITY);
            var state = end.getChunkSource().getGeneratorState();
            state.ensureStructuresGenerated();
            var placement = (RandomSpreadStructurePlacement) state.getPlacementsForStructure(structure).getFirst();
            for (int r = 4; r < 12; r++) for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                if (Math.max(Math.abs(x), Math.abs(z)) != r) continue;
                ChunkPos at = placement.getPotentialStructureChunk(state.getLevelSeed(), x * 20, z * 20);
                that(Math.floorMod(at.x, 20) < 9 && Math.floorMod(at.z, 20) < 9, "a city can be at chunk " + at);
                var start = end.getChunk(at.x, at.z, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(structure.value());
                if (start == null || !start.isValid()) continue;
                for (StructurePiece p : start.getPieces()) if (p.getBoundingBox().getYSpan() == 24) return p.getBoundingBox();
            }
            return null;
        });
        that(ship != null, "no city with a ship");
        BlockPos c = ship.getCenter();
        run(world, "gamemode spectator Player0", END + "tp Player0 " + c.getX() + " " + (ship.maxY() + 20) + " " + (c.getZ() - 40) + " 0 45");
        d.enable(ELYTRA);
        d.until("the ship", 2400, () -> unity().modules.get(ElytraFinder.class).places().stream().anyMatch(p -> p.ship() && ship.isInside(p.at())));
        d.settle();
        d.shot("elytra-real-ship");
        frame = world.getServer().computeOnServer(s -> s.getLevel(Level.END).getEntities(EntityType.ITEM_FRAME, f -> ship.isInside(f.getPos()) && f.getItem().is(Items.ELYTRA)).stream().map(ItemFrame::getPos).findFirst().orElse(null));
        that(frame != null, "the game made no frame in " + ship);
        LOG.info("MEASURE real ship {} frame {} found {}", ship, frame, places(d));
        that(state(d, frame) != null, "the frame is at " + frame + ", found " + places(d));
        run(world, END + "tp Player0 " + frame.getX() + " " + (frame.getY() + 10) + " " + frame.getZ() + " 0 90");
        d.until("the elytra in it", 400, () -> state(unity().modules.get(ElytraFinder.class), frame) == State.ELYTRA);
        d.disable(ELYTRA);
    }

    /** From the deck down to the frame of the real ship. */
    private static void fetch(Driver d, TestSingleplayerContext world) {
        that(frame != null, "no real ship");
        run(world, END + "tp Player0 " + (frame.getX() + 0.5) + " " + (frame.getY() + 3) + " " + (frame.getZ() + 0.5), "clear Player0", "gamemode survival Player0", "effect give Player0 resistance infinite 4 true", "kill @e[type=shulker]");
        d.game.waitTicks(40);
        d.<BoolSetting>set(ELYTRA, "Travel there", s -> s.set(true));
        d.<ModeSetting<Travel.Way>>set(ELYTRA, "Way", s -> s.set(Travel.Way.WALK));
        d.<BoolSetting>set(ELYTRA, "Take it", s -> s.set(true));
        try {
            d.enable(ELYTRA);
            d.until("the elytra in the inventory", 2400, () -> Minecraft.getInstance().player.getInventory().countItem(Items.ELYTRA) == 1 || unity().modules.get(ElytraFinder.class).stopped());
            d.game.waitTicks(20);
            same(State.TAKEN, state(d, frame), "chat: " + d.lastChat() + ", status " + d.ask(() -> d.module(ELYTRA).status()) + ", state");
            that(d.lastChat().contains("Elytra taken"), "chat: " + d.lastChat());
        } finally {
            d.disable(ELYTRA);
            d.<BoolSetting>set(ELYTRA, "Travel there", s -> s.reset());
            d.<BoolSetting>set(ELYTRA, "Take it", s -> s.reset());
            run(world, "gamemode creative Player0");
        }
    }

    private static void search(Driver d, TestSingleplayerContext world) {
        // Solid ground from here to the nearest stop, chunk 364 364, and nothing around it.
        run(world, "gamemode survival Player0", END + "forceload add 5820 5820 6010 5844", END + "fill 5820 100 5820 6005 100 5844 end_stone", END + "tp Player0 5960 101 5832");
        d.game.waitTicks(100);
        d.<BoolSetting>set(ELYTRA, "Travel there", s -> s.set(true));
        d.<ModeSetting<Travel.Way>>set(ELYTRA, "Way", s -> s.set(Travel.Way.WALK));
        try {
            forget(d);
            d.enable(ELYTRA);
            d.until("somewhere to go", 400, () -> unity().modules.get(ElytraFinder.class).heading() != null);
            int[] to = d.ask(() -> unity().modules.get(ElytraFinder.class).heading());
            that(to[0] == 364 && to[1] == 364, "heading to chunk " + to[0] + " " + to[1]);
            d.until("the first stop", 2400, () -> {
                int[] next = unity().modules.get(ElytraFinder.class).heading();
                return next == null || next[0] != 364 || next[1] != 364;
            });
            double x = d.ask(() -> Minecraft.getInstance().player.getX());
            that(x < 5864, "it went on at " + x + ", travel says " + d.ask(() -> Travel.get().reason()));
            // There's only void from there.
            int[] ticks = {0};
            d.until("the end of the search", 4000, () -> {
                if (++ticks[0] % 200 == 0) LOG.info("MEASURE at {}, travel {} {} to {}", Minecraft.getInstance().player.blockPosition(), Travel.get().state(), Travel.get().reason(), Travel.get().target());
                return unity().modules.get(ElytraFinder.class).stopped();
            });
            that(d.lastChat().contains("can't get any further") && d.ask(() -> Minecraft.getInstance().player.getY()) > 100, "chat: " + d.lastChat());
        } finally {
            d.disable(ELYTRA);
            d.<BoolSetting>set(ELYTRA, "Travel there", s -> s.reset());
            d.<ModeSetting<Travel.Way>>set(ELYTRA, "Way", s -> s.reset());
            run(world, "gamemode creative Player0");
        }
    }

    /** With the seed typed in: off to the nearest real ship, into sight of its elytra, and on to the next. */
    private static void straight(Driver d, TestSingleplayerContext world) {
        run(world, "gamemode survival Player0", "clear Player0", "effect give Player0 resistance infinite 4 true", END + "forceload add -2016 -2016 -1985 -1985", END + "fill -2005 90 -2005 -1995 90 -1995 end_stone", END + "fill -2005 91 -2005 -1995 140 -1995 air", END + "tp Player0 -2000 91 -2000 0 0",
            "item replace entity Player0 armor.chest with elytra", "item replace entity Player0 hotbar.4 with firework_rocket[fireworks={flight_duration:3}] 64", "item replace entity Player0 hotbar.5 with firework_rocket[fireworks={flight_duration:3}] 64");
        d.game.waitTicks(100);
        d.set("seed-finder", "Seed", (unity.setting.TextSetting t) -> t.set("20261227"));
        d.enable("seed-finder", "structure-locator");
        d.<BoolSetting>set(ELYTRA, "Travel there", s -> s.set(true));
        ElytraFinder finder = d.ask(() -> unity().modules.get(ElytraFinder.class));
        try {
            forget(d);
            d.enable(ELYTRA);
            for (int i = 0; i < 2; i++) {
                d.until("a ship to go to", 1200, () -> finder.ship() != null);
                unity.world.seed.Locator.Place ship = d.ask(finder::ship);
                double far = d.ask(() -> Math.hypot(Minecraft.getInstance().player.getX() - ship.x(), Minecraft.getInstance().player.getZ() - ship.z()));
                // What the game itself has there.
                boolean real = world.getServer().computeOnServer(s -> {
                    ServerLevel end = s.getLevel(Level.END);
                    var structure = end.registryAccess().lookupOrThrow(Registries.STRUCTURE).getOrThrow(BuiltinStructures.END_CITY);
                    for (int x = (ship.x() >> 4) - 8; x <= (ship.x() >> 4) + 8; x++) for (int z = (ship.z() >> 4) - 8; z <= (ship.z() >> 4) + 8; z++) {
                        if (Math.floorMod(x, 20) > 8 || Math.floorMod(z, 20) > 8) continue;
                        var start = end.getChunk(x, z, ChunkStatus.STRUCTURE_STARTS).getStartForStructure(structure.value());
                        if (start != null && start.isValid()) for (StructurePiece p : start.getPieces()) if (p.getBoundingBox().getYSpan() == 24 && p.getBoundingBox().inflatedBy(2).isInside(ship.x(), ship.y(), ship.z())) return true;
                    }
                    return false;
                });
                LOG.info("RESULT straight: off to {} at {} {} {}, {} blocks away, really there: {}", ship.title(), ship.x(), ship.y(), ship.z(), Math.round(far), real);
                that(real, "there's no ship at " + ship);
                if (i == 1) break;
                int[] ticks = {0};
                d.until("the elytra of that ship", 6000, () -> {
                    if (++ticks[0] % 100 == 0) LOG.info("straight: at {}, {}, travel {} {}", Minecraft.getInstance().player.blockPosition().toShortString(), finder.status(), Travel.get().state(), Travel.get().reason());
                    return finder.stopped();
                });
                LOG.info("RESULT straight: {} ticks, {}, chat {}", ticks[0], d.ask(finder::status), d.lastChat());
                d.shot("elytra-straight");
                that(places(d).stream().anyMatch(p -> p.state() == State.ELYTRA && p.visited() && Math.hypot(p.at().getX() - ship.x(), p.at().getZ() - ship.z()) < 40), "it knows " + places(d) + ", status " + d.ask(finder::status) + ", chat: " + d.lastChat());
                d.tell(finder::goOn);
            }
        } finally {
            d.disable(ELYTRA);
            d.<BoolSetting>set(ELYTRA, "Travel there", s -> s.reset());
            d.set("seed-finder", "Seed", (unity.setting.TextSetting t) -> t.reset());
            run(world, "gamemode creative Player0");
        }
    }

    /** What the ships of the other checks left, so that only the search is left to do. */
    private static void forget(Driver d) {
        d.tell(() -> {
            try {
                java.nio.file.Files.deleteIfExists(unity().session.folder("elytras").resolve("minecraft.the_end.json"));
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
    }

    /** A floor over land where everything under it is hidden: a trial chamber on the way, chests under a later stop, furnaces on show at the next. */
    private static void bases(Driver d, TestSingleplayerContext world) {
        run(world, "gamemode creative Player0", "difficulty peaceful", "time set noon", "forceload add -112 -112 127 127", "tp Player0 56 25 56");
        d.game.waitTicks(60);
        for (int z = -110; z < 126; z += 60) run(world, "fill -110 20 " + z + " 125 20 " + (Math.min(z + 59, 125)) + " grass_block");
        run(world, "fill 40 -60 -56 71 -40 -25 stone");
        for (String b : List.of("52 -55 -40 vault", "56 -55 -40 trial_spawner", "60 -55 -40 decorated_pot", "52 -55 -34 decorated_pot", "58 -55 -34 barrel", "62 -55 -30 hopper", "54 -52 -28 dispenser")) run(world, "setblock " + b);
        run(world, "fill -50 -60 -50 -30 -40 -30 stone", "fill -43 -55 -40 -38 -55 -40 barrel", "setblock -40 -55 -43 ender_chest", "fill -42 21 54 -39 21 54 furnace");
        d.game.waitTicks(40);
        Hiding.mode = Hiding.Mode.BLOCKS;
        try {
            // Everything once more, this time without what's hidden.
            run(world, "execute in minecraft:the_nether run tp Player0 0 120 0");
            d.until("the nether", 400, () -> unity().session.dimension().equals("minecraft:the_nether"));
            run(world, "gamemode survival Player0", "execute in minecraft:overworld run tp Player0 56 21 56");
            d.until("the overworld", 400, () -> unity().session.dimension().equals("minecraft:overworld"));
            d.game.waitTicks(40);
            d.<NumberSetting>set(BASE, "Spacing", s -> s.set(6.0));
            d.<NumberSetting>set(BASE, "Farthest", s -> s.set(250.0));
            // Nothing left out; the long ways are tried in BehindSuite.
            d.<ModeSetting<BaseHunter.Route>>set(BASE, "Route", s -> s.set(BaseHunter.Route.PATCHES));
            d.<ModeSetting<Travel.Way>>set(BASE, "Way", s -> s.set(Travel.Way.WALK));
            BaseHunter hunter = d.ask(() -> unity().modules.get(BaseHunter.class));
            d.enable(BASE);
            // The keys are yours at any time.
            d.until("it to walk", 600, () -> Travel.get().state() == Travel.State.MOVING);
            d.game.getInput().holdKeyFor(o -> o.keyDown, 6);
            d.until("it to leave the walking to you", 40, hunter::waiting);
            that(d.lastChat().contains("You took over"), "chat: " + d.lastChat());
            d.tell(hunter::goOn);
            // Both of them, whichever comes first, and nothing else on the way: not the chamber either.
            boolean barrels = false, furnaces = false;
            for (int i = 0; i < 2; i++) {
                d.until(i == 0 ? "a find" : "another find", 6000, () -> hunter.found() != null || hunter.waiting());
                BaseHunter.Found f = d.ask(hunter::found);
                LOG.info("MEASURE base {} status {} at {} chat {}", f, d.ask(hunter::status), d.ask(() -> Minecraft.getInstance().player.position()), d.lastChat());
                that(f != null && d.lastChat().contains(f.x() + " " + f.y() + " " + f.z()), "found " + f + ", " + d.ask(hunter::status) + ", chat: " + d.lastChat());
                if (f.y() == 21) {
                    that(!furnaces && f.what().equals("4 furnace"), "found " + f);
                    furnaces = true;
                } else {
                    that(!barrels && Math.abs(f.x() + 40) < 6 && f.y() == -55 && Math.abs(f.z() + 41) < 4 && f.what().contains("6 barrel"), "found " + f);
                    barrels = true;
                }
                d.until("the walk there", 1200, hunter::waiting);
                that(d.ask(() -> Math.hypot(Minecraft.getInstance().player.getX() - f.x(), Minecraft.getInstance().player.getZ() - f.z())) < 6, "stands at " + d.ask(() -> Minecraft.getInstance().player.position()));
                d.settle();
                d.shot("base-hunter-" + i);
                d.tell(hunter::goOn);
            }
        } finally {
            Hiding.mode = Hiding.Mode.NOTHING;
            d.disable(BASE);
        }
    }
}
