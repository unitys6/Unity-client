package unity.modules.render;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;
import unity.UnityClient;
import unity.config.JsonStore;
import unity.events.Events;
import unity.hud.HudPicture;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.items.Showing;
import unity.rendering.items.knife.KnifeArt;
import unity.rendering.items.knife.KnifeMoves;
import unity.rendering.items.knife.KnifeMoves.Frame;
import unity.rendering.items.knife.KnifeMoves.Inspect;
import unity.rendering.items.knife.KnifeMoves.Move;
import unity.rendering.items.knife.KnifeShape;
import unity.rendering.items.knife.KnifeSkin;
import unity.rendering.pictures.OwnPictures;
import unity.setting.ActionSetting;
import unity.setting.BoolSetting;
import unity.setting.ChoiceSetting;
import unity.setting.ColorSetting;
import unity.setting.KeySetting;
import unity.setting.ModeSetting;
import unity.setting.MultiSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;

@ModuleInfo(id = "knives", name = "Knives", category = Category.RENDER, icon = "sword", since = "2.0", description = "Your swords and pickaxes look like a karambit, a butterfly knife or a bayonet, smooth or in Minecraft's own blocky style, held in your own hand, with skins, tricks and a kill counter. Only on your screen: they hit and mine like what they are.")
public final class Knives extends Module {
    private static final String SWORDS = "Swords", AXES = "Axes", PICKAXES = "Pickaxes", PLAYERS = "Players", MOBS = "Mobs";

    /** Which trick the key does. */
    public enum Trick { ANY, TURN, TOSS, FLOURISH }

    /** How anything that isn't a knife is shown off. */
    public enum Way { TURN, SIDES, TOSS, WHEEL, ANY }

    /** A sound at one moment of a movement. */
    private record Cue(float at, SoundEvent sound, float pitch, float volume) {}

    private final ModeSetting<KnifeShape> shape = add(new ModeSetting<>("Knife", "Which one. The Minecraft ones are made of small blocks like Minecraft's own items.", KnifeShape.KARAMBIT));
    private final ModeSetting<KnifeSkin> skin = add(new ModeSetting<>("Skin", "What it's painted with. By item takes the colour of the sword it stands for: iron, gold, diamond or netherite.", KnifeSkin.MIDNIGHT));
    private final ChoiceSetting picture = add(Setting.when(() -> skin.get() == KnifeSkin.YOUR_PICTURE, new ChoiceSetting("Picture on it", "PNG, JPG and GIF files from Unity's folder for pictures. You can also drop a file onto Unity's window.", HudPicture.NONE, () -> OwnPictures.orNone(HudPicture.NONE))));
    private final NumberSetting wear = add(new NumberSetting("Wear", "How much of the paint has come off.", 0, 0, 100, 5, "%"));
    private final MultiSetting items = add(new MultiSetting("Instead of", "What looks like a knife. With pickaxes in it you mine with the knife.", List.of(SWORDS, AXES, PICKAXES), Set.of(SWORDS, PICKAXES)));
    private final BoolSetting icons = add(new BoolSetting("In the inventory too", "Off keeps Minecraft's pictures there, which show what the sword is made of.", true));
    private final BoolSetting hand = add(new BoolSetting("Your hand", "Your arm holds it, with your own skin.", true));
    private final NumberSetting size = add(new NumberSetting("Size", "In your hand.", 100, 60, 160, 5, "%"));
    private final BoolSetting drawing = add(new BoolSetting("Trick when you take it out", "It's spun, flipped open or pulled up.", true));
    private final ModeSetting<Trick> trick = add(new ModeSetting<>("Trick", "What the key does. Any: a different one each time.", Trick.ANY));
    private final BoolSetting anything = new BoolSetting("Inspect other items", "The key also shows off everything else you hold.", true);
    private final ModeSetting<Way> way = new ModeSetting<>("Other items", "Turn: once around. Sides: first one, then the other. Toss: up into the air and caught again. Wheel: over its edge. Any: another one each time.", Way.SIDES);
    private final NumberSetting seconds = new NumberSetting("Other items take", "Until it's back in your hand.", 2.4, 0.8, 6, 0.2, " s");
    private final BoolSetting idle = add(new BoolSetting("Now and then", "Also does one by itself while you stand still.", false));
    private final BoolSetting cuts = add(new BoolSetting("Cuts", "Cuts from side to side when you hit, instead of Minecraft's swing.", true));
    private final BoolSetting sounds = add(new BoolSetting("Sounds", "Quiet clicks and rings, which only you hear.", true));
    private final BoolSetting counter = add(new BoolSetting("Kill counter", "A small display on the blade. Every knife counts for itself what dies after you hit it with that knife.", true));
    private final MultiSetting counts = add(Setting.when(counter::get, new MultiSetting("Counts", "Whose deaths count.", List.of(PLAYERS, MOBS), Set.of(PLAYERS, MOBS))));
    private final ColorSetting digits = add(Setting.when(counter::get, ColorSetting.accent("Counter colour", "Of the numbers.", 0xFF)));
    private final BoolSetting glint = add(new BoolSetting("Enchantment shine", "Minecraft's purple shine on enchanted ones. It hides a good part of the skin.", false));
    private final BoolSetting others = add(new BoolSetting("Others too", "The swords of other players look like your knife as well.", false));

    private final Map<KnifeShape, Integer> kills = new EnumMap<>(KnifeShape.class);
    /** Who was hit with which knife, and when. */
    private final Map<Integer, Hit> hit = new HashMap<>();
    private record Hit(LivingEntity who, KnifeShape with, long tick) {}

    private Path file;
    private boolean dirty;
    private long clock, stood;
    private int last = -1, lastWay = -1;

    private Move move;
    private long begun, stopped;
    private List<Cue> cues = List.of();
    private int cue;
    private String held = "";
    private boolean fresh, cutting, back;
    /** On its way out of the hand or into it, and since when; and when the one that's held now came up. */
    private boolean switching;
    private long switched, shown;
    private float swing;

    public Knives() {
        add(new KeySetting("Inspect key", "Shows off what you hold: a knife is turned, thrown or spun.", GLFW.GLFW_KEY_H, this::show));
        add(anything);
        add(Setting.when(anything::get, way));
        add(Setting.when(anything::get, seconds));
        add(Setting.when(counter::get, new ActionSetting("Start again at 0", "Only the knife that's chosen above.", "Start again", () -> {
            kills.remove(shape.get());
            dirty = true;
        })));
        on(Events.Attack.class, e -> {
            if (e.target() instanceof LivingEntity l && knife(mc.player.getMainHandItem())) hit.put(l.getId(), new Hit(l, shape.get(), clock));
        });
        on(Events.EntityRemoved.class, e -> {
            Hit h = hit.get(e.entity().getId());
            if (h != null && h.who == e.entity() && h.who.isDeadOrDying()) killed(h);
        });
        on(Events.WorldChange.class, e -> {
            hit.clear();
            save();
        });
        on(Events.Tick.class, e -> tick());
    }

    /** Whether this looks like a knife while the module is on. */
    public boolean knife(ItemStack stack) {
        return stack.is(ItemTags.SWORDS) && items.has(SWORDS) || stack.is(ItemTags.AXES) && items.has(AXES) || stack.is(ItemTags.PICKAXES) && items.has(PICKAXES);
    }

    // ------------------------------------------------------------ every tick

    private void tick() {
        clock++;
        load();
        ItemStack stack = mc.player.getMainHandItem();
        String now = knife(stack) ? mc.player.getInventory().getSelectedSlot() + BuiltInRegistries.ITEM.getKey(stack.getItem()).toString() : "";
        if (!now.equals(held)) {
            held = now;
            fresh = !now.isEmpty() && drawing.get();
            if (now.isEmpty()) move = null;
            // Two swords that are the same change places without moving, and so does one that's in the hand when this is switched on.
            if (mc.player.getItemSwapScale(0) < 0.2f) lower();
        }
        if (move != null && stopped == 0) {
            float at = seconds(begun);
            while (cue < cues.size() && cues.get(cue).at <= at) play(cues.get(cue++));
        }
        // Dead ones stay for a second, some are taken away at once.
        hit.values().removeIf(h -> {
            if (h.who.isDeadOrDying()) {
                count(h);
                return true;
            }
            return h.who.isRemoved() || clock - h.tick > 100;
        });
        if (dirty && clock % 60 == 0) save();
        boolean still = mc.player.getDeltaMovement().horizontalDistanceSqr() < 1e-4 && mc.screen == null && !mc.player.swinging && !mc.player.isUsingItem();
        if (!still || now.isEmpty() || move != null) stood = clock;
        if (idle.get() && clock - stood > 200) inspect();
    }

    private void killed(Hit h) {
        hit.remove(h.who.getId());
        count(h);
    }

    private void count(Hit h) {
        if (h.who == mc.player || !counts.has(h.who instanceof Player ? PLAYERS : MOBS)) return;
        kills.merge(h.with, 1, Integer::sum);
        dirty = true;
    }

    public int kills(KnifeShape of) {
        return kills.getOrDefault(of, 0);
    }

    // ------------------------------------------------------------ movements

    /** Shows off whatever is in your hand. */
    private void show() {
        ItemStack item = mc.player == null ? ItemStack.EMPTY : mc.player.getMainHandItem();
        if (item.isEmpty()) return;
        if (knife(item)) {
            inspect();
            return;
        }
        if (!anything.get()) return;
        Showing.Style[] all = Showing.Style.values();
        lastWay = way.get() == Way.ANY ? (lastWay + 1 + (int) (Math.random() * (all.length - 1))) % all.length : way.get().ordinal();
        Showing.start(all[lastWay], seconds.get());
    }

    /** Shows the knife in your hand off. */
    public void inspect() {
        if (!isEnabled() || held.isEmpty() || busy()) return;
        int which = trick.get() == Trick.ANY ? (last + 1 + (int) (Math.random() * 2)) % 3 : trick.get().ordinal() - 1;
        last = which;
        Inspect what = Inspect.values()[which];
        begin(KnifeMoves.inspect(shape.get(), what), cues(shape.get(), what));
    }

    /** Whether it's in the middle of something. */
    public boolean busy() {
        return move != null && stopped == 0 && seconds(begun) < move.length();
    }

    private void begin(Move next, List<Cue> with) {
        move = next;
        begun = System.nanoTime();
        stopped = 0;
        cues = with;
        cue = 0;
    }

    private static float seconds(long since) {
        return (System.nanoTime() - since) / 1e9f;
    }

    private void lower() {
        switching = true;
        switched = clock;
    }

    /**
     * How far the hand is lowered, from 0 to 1. Minecraft drops it after every hit until the next one is charged, and a
     * cut would happen out of sight. So a knife stays up, and only goes down when something else is taken.
     */
    public float lowered(InteractionHand which, ItemStack item, float usual) {
        if (which != InteractionHand.MAIN_HAND || !isEnabled()) return usual;
        if (mc.player.isHandsBusy()) lower();
        if (switching && (ItemStack.isSameItem(item, mc.player.getMainHandItem()) && usual > 0.85f || clock - switched > 8)) {
            switching = false;
            shown = System.nanoTime();
        }
        return switching || !cuts.get() || !knife(item) ? usual : Math.min(usual, Math.max(0, 1 - seconds(shown) / 0.2f));
    }

    /** What's in a hand right now, before it's drawn. */
    public void hold(InteractionHand which, ItemStack item, float progress) {
        boolean is = isEnabled() && knife(item);
        cutting = is && cuts.get();
        if (which != InteractionHand.MAIN_HAND) return;
        if (is && fresh && !switching && ItemStack.isSameItem(item, mc.player.getMainHandItem())) {
            fresh = false;
            begin(KnifeMoves.draw(shape.get()), cues(shape.get(), null));
        }
        if (progress > 0 && progress < swing || progress > 0 && swing == 0) {
            back = !back;
            // A hit comes before any trick.
            if (busy()) stopped = System.nanoTime();
        }
        swing = progress;
    }

    /** Whether the hand that's drawn now cuts in its own way. */
    public boolean cutting() {
        return cutting;
    }

    /** How the knife in the main hand is held at this moment. */
    public Frame frame() {
        Frame f = Frame.REST;
        if (move != null) {
            float t = seconds(begun);
            if (stopped != 0) {
                float left = 1 - seconds(stopped) / 0.12f;
                if (left <= 0) move = null;
                else f = move.at((stopped - begun) / 1e9f).weakened(left);
            } else if (t >= move.length()) move = null;
            else f = move.at(t);
        }
        return cuts.get() ? f.plus(KnifeMoves.cut(swing, back)) : f;
    }

    public boolean hand() {
        return hand.get();
    }

    public float size() {
        return size.f() / 100;
    }

    // ------------------------------------------------------------ sounds

    private static List<Cue> cues(KnifeShape shape, Inspect what) {
        SoundEvent click = SoundEvents.TRIPWIRE_CLICK_ON, off = SoundEvents.TRIPWIRE_CLICK_OFF, ring = SoundEvents.ARMOR_EQUIP_IRON.value(), air = SoundEvents.PLAYER_ATTACK_WEAK;
        if (what == null) return switch (shape.like()) {
            case KARAMBIT -> List.of(new Cue(0.05f, air, 1.6f, 0.25f), new Cue(0.70f, click, 1.7f, 0.35f));
            case BUTTERFLY -> List.of(new Cue(0.10f, click, 1.9f, 0.3f), new Cue(0.36f, off, 2.0f, 0.3f), new Cue(0.72f, click, 1.6f, 0.4f));
            default -> List.of(new Cue(0.05f, ring, 1.7f, 0.35f));
        };
        return switch (what) {
            case TURN -> List.of(new Cue(1.5f, ring, 1.9f, 0.2f));
            case TOSS -> List.of(new Cue(0.40f, air, 1.4f, 0.25f), new Cue(1.27f, click, 1.3f, 0.4f));
            case FLOURISH -> shape.like() == KnifeShape.BUTTERFLY ? List.of(new Cue(0.50f, click, 1.9f, 0.3f), new Cue(1.05f, off, 2.0f, 0.3f), new Cue(1.75f, click, 1.8f, 0.3f), new Cue(2.45f, click, 1.6f, 0.4f))
                    : List.of(new Cue(0.50f, air, 1.6f, 0.2f), new Cue(1.10f, air, 1.8f, 0.2f), new Cue(1.70f, air, 1.6f, 0.2f), new Cue(2.60f, click, 1.6f, 0.35f));
        };
    }

    private void play(Cue c) {
        if (sounds.get()) mc.getSoundManager().play(SimpleSoundInstance.forUI(c.sound, c.pitch, c.volume));
    }

    // ------------------------------------------------------------ its looks

    public boolean draw(ItemStackRenderState state, ItemStack stack, ItemDisplayContext context, ItemOwner owner) {
        if (!isEnabled() || !knife(stack)) return false;
        if (context == ItemDisplayContext.GUI && !icons.get()) return false;
        LivingEntity holder = owner == null ? null : owner.asLivingEntity();
        if (holder != null && holder != mc.player && (!others.get() || !(holder instanceof AbstractClientPlayer))) return false;
        Identifier paint = KnifeArt.paint(new KnifeSkin.Wish(skin.get(), shape.get(), wear.f() / 100, skin.get() == KnifeSkin.BY_ITEM ? material(stack) : 0, skin.get() == KnifeSkin.YOUR_PICTURE ? own() : null));
        // Until it's painted, some moments after the start, the sword stays as it is.
        if (paint == null) return false;
        KnifeArt.add(state, new KnifeArt.Look(shape.get(), paint, counter.get() ? kills(shape.get()) : -1, digits.argb() & 0xFFFFFF, glint.get() && stack.hasFoil()), context);
        return true;
    }

    private KnifeSkin.Picture own;

    private KnifeSkin.Picture own() {
        if (picture.get().equals(HudPicture.NONE)) return null;
        if (own != null && own.name().equals(picture.get())) return own;
        OwnPictures p = OwnPictures.get(picture.get(), 512);
        return p.ready() ? own = new KnifeSkin.Picture(picture.get(), p.width(), p.height(), p.pixels()) : null;
    }

    /** The colour of what a sword is made of. */
    private static int material(ItemStack stack) {
        String name = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        if (name.startsWith("netherite")) return 0x5A5259;
        if (name.startsWith("diamond")) return 0x3FD6C6;
        if (name.startsWith("golden")) return 0xF0C93A;
        if (name.startsWith("iron")) return 0xCDD2D8;
        if (name.startsWith("copper")) return 0xD0805A;
        if (name.startsWith("stone")) return 0x8B8B8F;
        if (name.startsWith("wooden")) return 0x9A7444;
        return 0xB9BEC6;
    }

    // ------------------------------------------------------------ the counter on disk

    private void load() {
        if (file != null) return;
        file = UnityClient.get().config.folder.resolve("knives.json");
        JsonObject json = JsonStore.read(file).json();
        if (json == null) return;
        for (KnifeShape s : KnifeShape.values()) {
            JsonElement n = json.get(s.name().toLowerCase(Locale.ROOT));
            if (n != null && n.isJsonPrimitive() && n.getAsJsonPrimitive().isNumber()) kills.merge(s, Math.max(0, n.getAsInt()), Integer::sum);
        }
    }

    private void save() {
        if (!dirty || file == null) return;
        dirty = false;
        JsonObject json = new JsonObject();
        kills.forEach((s, n) -> json.addProperty(s.name().toLowerCase(Locale.ROOT), n));
        Path to = file;
        UnityClient.get().workers.io(() -> {
            try {
                JsonStore.write(to, json);
            } catch (IOException error) {
                UnityClient.LOG.error("Couldn't save the kill counters", error);
            }
        });
    }

    @Override
    protected void onDisable() {
        save();
        hit.clear();
        move = null;
        held = "";
        cutting = switching = false;
    }
}
