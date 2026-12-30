package unity.modules.render;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import unity.UnityClient;
import unity.events.Events;
import unity.gui.animations.Anim;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.players.Vital;
import unity.rendering.Canvas;
import unity.rendering.Projector;
import unity.rendering.WorldCanvas;
import unity.rendering.WorldLabels;
import unity.rendering.fonts.Face;
import unity.setting.*;
import unity.utils.Entities;

/** Boxes around players the server shows, through walls. Whom it hides, nobody can box: Player Finder guesses at those. */
@ModuleInfo(id = "player-esp", name = "Player ESP", category = Category.RENDER, icon = "users", since = "2.1", enabled = true, description = "A red glass box around every other player, seen through walls, with their name, health and distance above it.")
public final class PlayerEsp extends Module {
    private final ColorSetting color = add(new ColorSetting("Colour", "Players without a colour of their own on the Players page.", 0xFFFF2E3E));
    private final ColorSetting friend = add(new ColorSetting("Friends", "Those marked as a friend on the Players page.", 0xFF5DE8D4));
    private final NumberSetting fill = add(new NumberSetting("Fill", "How solid the box looks. 0 leaves only its edges.", 26, 0, 80, 2, "%"));
    private final NumberSetting width = add(new NumberSetting("Line width", "In pixels on a 1080p screen.", 2, 1, 6, 0.5, " px"));
    private final NumberSetting distance = add(new NumberSetting("Distance", "The server decides how far away it shows players at all.", 512, 8, 512, 8, " m"));
    private final BoolSetting tracer = add(new BoolSetting("Tracers", "A thin line to each. The Tracers module has more kinds.", false));
    private final BoolSetting health = add(new BoolSetting("Health bar", "A bar beside the box that empties from the top, from green over yellow to red. Golden hearts sit on top of it. A ~ before the number means that the server hides their health, so it's worked out: from every hit, the weapon with its Sharpness, their armor, golden apples and totems.", true));
    private final BoolSetting number = add(Setting.when(health::get, new BoolSetting("Health number", "How much is left, beside the end of the bar.", true)));
    private final BoolSetting label = add(new BoolSetting("Label", "Name, health and distance. Left out while NameTags has one.", true));
    private final BoolSetting walls = add(new BoolSetting("Through walls", "Also behind blocks.", true));

    /** What each bar shows, on its way to what's true: the share of the health, and that of the golden hearts. */
    private final Map<UUID, float[]> bars = new HashMap<>();
    private long last;
    /** The bar of somebody whose health the server keeps to itself. */
    private static final int HIDDEN = 0xFF9AA4B5;

    public PlayerEsp() {
        on(Events.WorldChange.class, e -> bars.clear());
        on(Events.WorldRender.class, e -> {
            WorldCanvas c = e.canvas();
            c.throughWalls(walls.get());
            long now = System.nanoTime();
            float dt = Math.min(0.1f, (now - last) / 1e9f);
            last = now;
            for (AbstractClientPlayer p : mc.level.players()) {
                if (!draws(p)) continue;
                AABB box = Entities.box(p, e.partialTick()).inflate(0.08);
                int own = color(p), body = Theme.fade(own, fill.f() / 100);
                if (fill.get() > 0) c.fill(box, body, body);
                c.edges(box, width.f(), own);
                if (health.get()) bar(c, p, box, dt);
                if (tracer.get()) c.tracer(box.getCenter().x, box.getCenter().y, box.getCenter().z, 1.25f, own, 0.8f);
            }
        });
        on(Events.HudRender.class, e -> {
            float partial = e.delta().getGameTimeDeltaPartialTick(true);
            if (health.get() && number.get()) numbers(e.canvas(), partial);
            if (!label.get()) return;
            for (AbstractClientPlayer p : mc.level.players()) {
                if (!draws(p) || UnityClient.get().modules.get(NameTags.class).replaces(p) || !walls.get() && !mc.player.hasLineOfSight(p)) continue;
                AABB box = Entities.box(p, partial);
                // Above the game's own name, which crouching hides.
                double up = p.isDiscrete() ? 0.3 : 0.65;
                e.labels().add(p.getUUID(), box.getCenter().x, box.maxY + up, box.getCenter().z, p.getGameProfile().name(), health.get() ? "" : hp(p), color(p), WorldLabels.Mark.DOT, 1, 0);
            }
        });
    }

    // ------------------------------------------------------------ the health bar

    /** Where a bar stands: to the left of the box as you see it, whichever way they face. */
    private static Vec3 beside(WorldCanvas c, AABB box) {
        Vector3f left = c.left();
        double flat = Math.max(0.01, Math.hypot(left.x, left.z)), out = box.getXsize() / 2 * 1.25 + 0.1;
        return new Vec3(box.getCenter().x + left.x / flat * out, box.minY, box.getCenter().z + left.z / flat * out);
    }

    private void bar(WorldCanvas c, AbstractClientPlayer p, AABB box, float dt) {
        Vital.Reading life = Vital.of(p);
        float is = life.share(), gold = Math.clamp(life.gold() / life.most(), 0, 1);
        float[] shown = bars.computeIfAbsent(p.getUUID(), id -> new float[] {is, gold});
        shown[0] = Anim.approach(shown[0], is, 10, dt);
        shown[1] = Anim.approach(shown[1], gold, 10, dt);
        Vec3 at = beside(c, box);
        double high = box.getYsize();
        // As wide as a hand near by, and still there far away.
        float wide = (float) Math.clamp(0.09 / c.pixelAt(at.x, at.y + high / 2, at.z), 2.5, 9);
        c.line(at.x, at.y - 0.02, at.z, at.x, at.y + high + 0.02, at.z, wide + 2.5f, 0xD0080B12);
        if (shown[0] > 0.005f) c.line(at.x, at.y, at.z, at.x, at.y + high * shown[0], at.z, wide, life.known() ? tint(shown[0] * 0.55f) : HIDDEN, life.known() ? tint(shown[0]) : HIDDEN);
        if (shown[1] > 0.005f) c.line(at.x, at.y + high * Math.max(0, shown[0] - shown[1]), at.z, at.x, at.y + high * Math.max(shown[0], shown[1]), at.z, wide * 0.45f, 0xFFFFD34D);
    }

    private static String hp(Player p) {
        Vital.Reading life = Vital.of(p);
        return life.known() ? life.text() + " hp" : "";
    }

    /** Red at the bottom over yellow to green. */
    static int tint(float share) {
        return share < 0.5f ? Theme.mix(0xFFF2383F, 0xFFF9C22E, share * 2) : Theme.mix(0xFFF9C22E, 0xFF35D46A, share * 2 - 1);
    }

    private void numbers(Canvas c, float partial) {
        float[] low = new float[3], high = new float[3];
        for (AbstractClientPlayer p : mc.level.players()) {
            if (!draws(p) || !walls.get() && !mc.player.hasLineOfSight(p)) continue;
            AABB box = Entities.box(p, partial).inflate(0.08);
            Vec3 at = beside(WorldCanvas.get(), box);
            float share = bars.getOrDefault(p.getUUID(), new float[] {1, 0})[0];
            // Not on somebody who's only a dot.
            if (!Projector.project(at.x, box.minY, at.z, c.scale(), low) || !Projector.project(at.x, box.maxY, at.z, c.scale(), high) || low[1] - high[1] < 16) continue;
            float y = low[1] + (high[1] - low[1]) * share;
            Vital.Reading life = Vital.of(p);
            String text = life.text();
            float size = Math.clamp((low[1] - high[1]) / 9, 6, 9);
            c.textRight(Face.SEMIBOLD, size, text, high[0] - size * 0.75f + 0.5f, y + 0.5f, 0xC0000000);
            c.textRight(Face.SEMIBOLD, size, text, high[0] - size * 0.75f, y, !life.known() ? HIDDEN : life.gold() > 0 ? 0xFFFFD34D : tint(share));
        }
    }

    /** How much of somebody's bar is filled, 0 to 1, or -1 when there's none. */
    public float bar(UUID who) {
        float[] shown = bars.get(who);
        return shown == null ? -1 : shown[0];
    }

    @Override
    protected void onDisable() {
        bars.clear();
    }

    /** Whether a box is drawn around somebody here. */
    public boolean draws(Entity e) {
        return isEnabled() && e instanceof Player p && p != mc.player && p != mc.getCameraEntity() && Vital.alive(p) && !p.isSpectator() && mc.level.getEntity(p.getId()) == p && p.distanceTo(mc.player) <= distance.get();
    }

    private int color(Player p) {
        return Entities.kind(p).equals(Entities.FRIENDS) ? friend.argb() : Entities.color(p, color);
    }
}
