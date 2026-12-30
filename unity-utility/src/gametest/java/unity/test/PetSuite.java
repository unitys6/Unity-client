package unity.test;

import static unity.test.Driver.same;
import static unity.test.Driver.that;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import unity.events.Events;
import unity.modules.render.Emotes;
import unity.modules.render.Pet;
import unity.pets.Companion;
import unity.pets.PetKind;
import unity.players.moves.Emote;
import unity.setting.BoolSetting;
import unity.setting.ChoiceSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.setting.TextSetting;

/** Somebody who follows you around, and whom nobody else can see. */
final class PetSuite {
    private PetSuite() {}

    static void run(Driver d) {
        if (!Driver.wants("pet:")) return;
        try (TestSingleplayerContext world = d.game.worldBuilder().create()) {
            world.getClientWorld().waitForChunksRender(4800);
            d.game.getInput().resizeWindow(1280, 720);
            run(world, "gamerule minecraft:spawn_mobs false", "time set noon", "gamemode survival Player0", "tp Player0 0.5 -60 0.5 0 8", "effect give Player0 resistance infinite 5 true", "effect give Player0 saturation infinite 1 true");
            d.check("pet: every kind comes, in all of its looks", () -> kinds(d, world));
            d.check("pet: the home-made ones do their thing", () -> homemade(d, world));
            d.check("pet: follows, gets up steps and comes along when you're somewhere else", () -> follows(d, world));
            d.check("pet: sits down, looks at you, gets stroked, dances and has a name", () -> company(d, world));
            d.check("pet: isn't in the world, and nothing is sent", () -> unseen(d, world));
            d.check("pet: flying away, another dimension, freecam, and gone when off", () -> elsewhere(d, world));
        }
    }

    private static void run(TestSingleplayerContext world, String... commands) {
        for (String c : commands) world.getServer().runCommand(c);
    }

    private static Pet pet(Driver d) {
        return (Pet) d.module("pet");
    }

    private static Companion companion(Driver d) {
        return d.ask(() -> pet(d).companion());
    }

    private static double away(Driver d) {
        return d.ask(() -> pet(d).companion().body.at().distanceTo(Minecraft.getInstance().player.position()));
    }

    /** Turns to it, so that it's in the middle of the picture. */
    private static void face(Driver d) {
        d.tell(() -> {
            var p = Minecraft.getInstance().player;
            Companion c = pet(d).companion();
            Vec3 to = c.body.at().add(0, 0.25, 0).subtract(p.getEyePosition());
            p.setYRot((float) Math.toDegrees(Math.atan2(-to.x, to.z)));
            p.setXRot((float) -Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z))));
            p.setOldPosAndRot();
        });
        d.game.waitTicks(1);
    }

    private static void kinds(Driver d, TestSingleplayerContext world) {
        d.tell(() -> Minecraft.getInstance().options.setCameraType(CameraType.FIRST_PERSON));
        run(world, "tp Player0 0.5 -60 0.5 0 8");
        List<String> failed = new ArrayList<>();
        for (PetKind kind : PetKind.values()) {
            String name = kind.name().toLowerCase(Locale.ROOT);
            d.<ModeSetting<PetKind>>set("pet", "Kind", s -> s.set(kind));
            d.enable("pet");
            d.until("the " + name, 60, () -> pet(d).companion() != null && pet(d).companion().kind == kind && !pet(d).companion().body.gone());
            d.game.waitTicks(kind == PetKind.CAT ? 70 : 25);
            face(d);
            d.shot("pet-" + name);
            double away = away(d);
            if (away > 4.5) failed.add(name + " is " + away + " blocks away");
            // All of its coats have to be there. What the server didn't send would fail right here.
            List<String> looks = d.ask(kind::looks);
            same(kind.varied(), looks.size() > 1, "looks of the " + name + " " + looks);
            for (String look : looks) {
                d.<ChoiceSetting>set("pet", "Look", s -> s.set(look));
                d.game.waitTicks(2);
                if (looks.indexOf(look) < 3) {
                    face(d);
                    d.shot("pet-" + name + "-" + look);
                }
            }
            d.<ChoiceSetting>set("pet", "Look", s -> s.reset());
        }
        d.<ModeSetting<PetKind>>set("pet", "Kind", s -> s.set(PetKind.CAT));
        d.<TextSetting>set("pet", "Name", s -> s.set("Mochi"));
        d.page("render", "pet");
        d.<TextSetting>set("pet", "Name", s -> s.reset());
        that(failed.isEmpty(), String.join(", ", failed));
    }

    /** Close up: stroked, sitting, walking and dancing. */
    private static void homemade(Driver d, TestSingleplayerContext world) {
        run(world, "tp Player0 0.5 -60 0.5 0 8");
        d.<NumberSetting>set("pet", "Size", s -> s.set(200.0));
        try {
            for (PetKind kind : PetKind.values()) {
                if (!kind.homemade) continue;
                String name = kind.name().toLowerCase(Locale.ROOT);
                d.<ModeSetting<PetKind>>set("pet", "Kind", s -> s.set(kind));
                d.enable("pet");
                d.until("the " + name, 60, () -> pet(d).companion() != null && pet(d).companion().kind == kind && !pet(d).companion().body.gone());
                d.game.waitTicks(30);
                face(d);
                d.shot("made-" + name);
                d.tell(() -> pet(d).stroke());
                d.game.waitTicks(4);
                face(d);
                d.shot("made-" + name + "-glad");
                d.game.waitTicks(8);
                face(d);
                d.shot("made-" + name + "-glad-2");
                if (!kind.flies) {
                    d.until("the " + name + " to sit down", 900, () -> pet(d).companion().body.sits());
                    d.game.waitTicks(14);
                    face(d);
                    d.shot("made-" + name + "-sits");
                }
                that(d.ask(() -> pet(d).isEnabled()), "the " + name + " switched it off");
            }
        } finally {
            d.<NumberSetting>set("pet", "Size", s -> s.reset());
            d.<ModeSetting<PetKind>>set("pet", "Kind", s -> s.set(PetKind.CAT));
        }
    }

    private static void follows(Driver d, TestSingleplayerContext world) {
        run(world, "fill -4 -60 8 4 -60 40 stone", "fill -4 -59 11 4 -59 40 stone", "fill -4 -58 14 4 -58 40 stone", "tp Player0 0.5 -60 0.5 0 8");
        d.enable("pet");
        for (PetKind kind : new PetKind[] {PetKind.CAT, PetKind.MINI_YOU, PetKind.BEE}) {
            String name = kind.name().toLowerCase(Locale.ROOT);
            run(world, "tp Player0 0.5 -60 0.5 0 8");
            d.<ModeSetting<PetKind>>set("pet", "Kind", s -> s.set(kind));
            d.game.waitTicks(40);
            that(away(d) < 5, name + " needs more than two seconds to catch up: " + away(d));
            d.tell(() -> Minecraft.getInstance().options.autoJump().set(true));
            d.game.getInput().holdKey(o -> o.keyUp);
            double farthest = 0;
            int put = 0;
            for (int i = 0; i < 110; i++) {
                d.game.waitTick();
                farthest = Math.max(farthest, away(d));
                if (d.ask(() -> pet(d).companion().body.came())) put++;
                if (i == 45 || i == 90) {
                    d.tell(() -> Minecraft.getInstance().options.setCameraType(CameraType.THIRD_PERSON_BACK));
                    d.game.waitTicks(2);
                    d.shot("pet-" + name + "-following-" + i);
                    d.tell(() -> Minecraft.getInstance().options.setCameraType(CameraType.FIRST_PERSON));
                    d.game.waitTicks(2);
                    d.shot("pet-" + name + "-beside-you-" + i);
                }
            }
            d.game.getInput().releaseKey(o -> o.keyUp);
            double you = d.ask(() -> Minecraft.getInstance().player.getY());
            Driver.LOG.info("RESULT the {} was at most {} away, put back {} times, you're at {}", name, farthest, put, you);
            that(you > -57.1, "you didn't get up the steps yourself: " + you);
            that(farthest < 9 && put == 0, name + " fell back to " + farthest + " and was put back " + put + " times");
            d.game.waitTicks(40);
            that(Math.abs(d.ask(() -> pet(d).companion().body.at().y) - you) < (kind.flies ? 3 : 0.1), "it isn't up there: " + companion(d).body.at());
        }
        run(world, "tp Player0 150.5 -60 150.5 0 8");
        d.game.waitTicks(30);
        d.until("it to come along", 100, () -> !pet(d).companion().body.gone() && pet(d).companion().body.at().distanceTo(Minecraft.getInstance().player.position()) < 5);
    }

    private static void company(Driver d, TestSingleplayerContext world) {
        run(world, "tp Player0 0.5 -60 0.5 0 8");
        for (PetKind kind : new PetKind[] {PetKind.CAT, PetKind.FOX, PetKind.WOLF, PetKind.PANDA, PetKind.MINI_YOU, PetKind.FROG}) {
            d.<ModeSetting<PetKind>>set("pet", "Kind", s -> s.set(kind));
            if (kind == PetKind.MINI_YOU) run(world, "item replace entity Player0 armor.head with golden_helmet", "item replace entity Player0 weapon.mainhand with diamond_sword");
            d.game.waitTicks(20);
            d.until("the " + kind + " to sit down", 900, () -> pet(d).companion().body.sits());
            d.game.waitTicks(12);
            face(d);
            d.shot("pet-" + kind.name().toLowerCase(Locale.ROOT) + "-sitting");
        }
        // It looks at whoever stands beside it.
        float off = d.ask(() -> {
            Companion c = pet(d).companion();
            Vec3 to = Minecraft.getInstance().player.position().subtract(c.body.at());
            return Math.abs(net.minecraft.util.Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-to.x, to.z)) - c.body.head()));
        });
        that(off < 25, "it looks away by " + off + " degrees");
        run(world, "clear Player0");
        d.<ModeSetting<PetKind>>set("pet", "Kind", s -> s.set(PetKind.CAT));
        d.<TextSetting>set("pet", "Name", s -> s.set("Mochi"));
        d.<NumberSetting>set("pet", "Size", s -> s.set(150.0));
        d.game.waitTicks(30);
        d.tell(() -> pet(d).stroke());
        d.game.waitTicks(4);
        face(d);
        d.shot("pet-stroked");
        d.game.waitTicks(30);
        face(d);
        d.shot("pet-with-a-name");
        d.<BoolSetting>set("pet", "Name above it", s -> s.set(false));
        d.game.waitTicks(20);
        face(d);
        d.shot("pet-without-name");
        d.<TextSetting>set("pet", "Name", s -> s.reset());
        d.<BoolSetting>set("pet", "Name above it", s -> s.reset());
        d.<NumberSetting>set("pet", "Size", s -> s.reset());
        d.enable("emotes");
        d.<ModeSetting<Emotes.View>>set("emotes", "Look at yourself", s -> s.set(Emotes.View.STAY));
        for (PetKind kind : new PetKind[] {PetKind.PARROT, PetKind.ALLAY}) {
            d.<ModeSetting<PetKind>>set("pet", "Kind", s -> s.set(kind));
            d.game.waitTicks(20);
            d.tell(() -> ((Emotes) d.module("emotes")).play(Emote.DANCE));
            for (int i = 0; i < 3; i++) {
                d.game.waitTicks(9);
                face(d);
                d.shot("pet-" + kind.name().toLowerCase(Locale.ROOT) + "-dancing-" + i);
            }
            d.tell(() -> ((Emotes) d.module("emotes")).stop());
            d.game.waitTicks(10);
        }
        d.<ModeSetting<Emotes.View>>set("emotes", "Look at yourself", s -> s.reset());
        d.disable("emotes");
        d.tell(() -> Minecraft.getInstance().options.setCameraType(CameraType.FIRST_PERSON));
    }

    private static Set<Integer> entities(Driver d) {
        return d.ask(() -> {
            Set<Integer> out = new HashSet<>();
            for (Entity e : Minecraft.getInstance().level.entitiesForRendering()) out.add(e.getId());
            return out;
        });
    }

    private static void unseen(Driver d, TestSingleplayerContext world) {
        d.disable("pet");
        run(world, "tp Player0 0.5 -60 0.5 0 8", "kill @e[type=!player]");
        d.game.waitTicks(40);
        Set<Integer> before = entities(d);
        Set<String> usual = new HashSet<>(), sent = new HashSet<>();
        var into = new java.util.concurrent.atomic.AtomicReference<>(usual);
        d.tell(() -> Driver.unity().events.on(Events.PacketOut.class, e -> into.get().add(e.packet().getClass().getSimpleName())));
        d.game.waitTicks(60);
        into.set(sent);
        d.<ModeSetting<PetKind>>set("pet", "Kind", s -> s.set(PetKind.MINI_YOU));
        d.enable("pet", "player-detection", "esp", "name-tags");
        d.game.waitTicks(40);
        d.tell(() -> pet(d).stroke());
        d.game.waitTicks(20);
        // Turning to it is sent, of course.
        into.set(new HashSet<>());
        face(d);
        d.shot("pet-beside-the-finders");
        same(before, entities(d), "the entities in the world");
        that(d.ask(() -> {
            Companion c = pet(d).companion();
            return c.level.getEntity(c.entity.getId()) != c.entity && c.level.players().size() == 1;
        }), "it's in the world");
        // Looking right at it, there's nothing to hit.
        d.<TextSetting>set("pet", "Name", s -> s.set("Mini"));
        d.game.waitTicks(3);
        d.shot("pet-name-with-nametags");
        that(d.ask(() -> Minecraft.getInstance().getEntityRenderDispatcher().extractEntity(pet(d).companion().entity, 1).nameTag != null), "NameTags takes its name away");
        d.<TextSetting>set("pet", "Name", s -> s.reset());
        that(d.ask(() -> !(Minecraft.getInstance().hitResult instanceof net.minecraft.world.phys.EntityHitResult)), "it can be hit");
        Driver.LOG.info("RESULT sent without a pet {}, with one {}", usual, sent);
        that(usual.containsAll(sent), "something else is sent: " + sent + " and not only " + usual);
        d.disable("player-detection", "esp", "name-tags");
    }

    private static void elsewhere(Driver d, TestSingleplayerContext world) {
        run(world, "gamemode creative Player0", "tp Player0 0.5 -60 0.5 0 8");
        d.<ModeSetting<PetKind>>set("pet", "Kind", s -> s.set(PetKind.CAT));
        d.enable("pet");
        d.game.waitTicks(20);
        run(world, "gamemode spectator Player0", "tp Player0 0.5 -20 0.5 0 8");
        d.game.waitTicks(20);
        that(d.ask(() -> pet(d).companion().body.gone()), "the cat is up in the air at " + companion(d).body.at());
        d.<ModeSetting<PetKind>>set("pet", "Kind", s -> s.set(PetKind.DRAGON));
        d.game.waitTicks(30);
        run(world, "gamemode creative Player0", "tp Player0 0.5 -60 0.5 0 8");
        d.game.waitTicks(40);
        that(away(d) < 6, "the dragon stayed up there, " + away(d) + " away");
        // There's no floor to be laid where nothing has been made yet.
        run(world, "execute in minecraft:the_nether run forceload add -8 -8 7 7");
        d.until("a place in the nether", 1200, () -> Minecraft.getInstance().getSingleplayerServer().getLevel(net.minecraft.world.level.Level.NETHER).isLoaded(new net.minecraft.core.BlockPos(4, 80, 4))
            && Minecraft.getInstance().getSingleplayerServer().getLevel(net.minecraft.world.level.Level.NETHER).isLoaded(new net.minecraft.core.BlockPos(-4, 80, -4)));
        run(world, "execute in minecraft:the_nether run fill -4 80 -4 4 84 4 air", "execute in minecraft:the_nether run fill -4 79 -4 4 79 4 stone", "execute in minecraft:the_nether run tp Player0 0.5 80 0.5 0 8");
        run(world, "gamemode survival Player0");
        d.until("the nether", 600, () -> Minecraft.getInstance().level != null && Minecraft.getInstance().level.dimension() == net.minecraft.world.level.Level.NETHER);
        d.<ModeSetting<PetKind>>set("pet", "Kind", s -> s.set(PetKind.FOX));
        d.until("it to be in the nether, too", 200, () -> pet(d).companion() != null && pet(d).companion().level == Minecraft.getInstance().level && !pet(d).companion().body.gone());
        d.game.waitTicks(60);
        face(d);
        d.shot("pet-in-the-nether");
        that(d.ask(() -> Math.abs(Minecraft.getInstance().player.getY() - 80) < 0.1), "you aren't on the floor that was laid");
        that(away(d) < 6, "it's " + away(d) + " away");
        run(world, "execute in minecraft:overworld run tp Player0 0.5 -60 0.5 0 8");
        d.until("the way back", 600, () -> Minecraft.getInstance().level != null && Minecraft.getInstance().level.dimension() == net.minecraft.world.level.Level.OVERWORLD);
        d.game.waitTicks(40);
        d.enable("freecam");
        d.game.waitTicks(20);
        that(away(d) < 6, "it follows the camera instead of you");
        d.disable("freecam");
        long nanos = d.ask(() -> {
            long begun = System.nanoTime();
            for (int i = 0; i < 2000; i++) pet(d).extract(i % 10 / 10f);
            return (System.nanoTime() - begun) / 2000;
        });
        Driver.LOG.info("MEASURE a pet's picture takes {} us a frame", nanos / 1000f);
        that(nanos < 400_000, "too slow: " + nanos + " ns a frame");
        d.disable("pet");
        d.game.waitTicks(3);
        that(d.ask(() -> pet(d).companion() == null), "it's still there");
        d.shot("pet-off");
    }
}
