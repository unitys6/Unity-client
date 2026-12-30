package unity.modules.movement;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.rendering.Canvas;
import unity.rendering.FlightLine;
import unity.rendering.FlightPath;
import unity.rendering.FlightRibbon;
import unity.rendering.Projector;
import unity.rendering.WorldCanvas;
import unity.rendering.fonts.Face;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;
import unity.travel.Glide;
import unity.travel.Rockets;
import unity.travel.Travel;
import unity.utils.Durability;
import unity.utils.Format;

@ModuleInfo(id = "elytra-hud", name = "Elytra HUD", category = Category.MOVEMENT, icon = "circle-gauge", since = "1.8", description = "While you glide: your speed, height and angle, the rockets you carry, how long the elytra lasts and about how far you still get. A line of light shows where you're flying.", enabled = true)
public final class ElytraHud extends HudModule {
    private static final float R = 21, ROW = 10.5f, WIDE = 158;
    private static final int LOW = 60;

    public enum Ahead { LINE, RIBBON, OFF }

    private final BoolSetting always = add(new BoolSetting("Also on the ground", "Shows it whenever you wear an elytra, not only while you glide.", false));
    private final BoolSetting reach = add(new BoolSetting("Range", "About how far your rockets and your elytra take you, going by how you've flown so far.", true));

    private final ModeSetting<Ahead> ahead = add(new ModeSetting<>("Way ahead", "Where you're flying, drawn in the air. Line is a line of light with arrows on it and a ring with a beam at its end, Ribbon a wide band with an arrow.", Ahead.LINE));
    private final BoolSetting hand = add(Setting.when(() -> ahead.get() != Ahead.OFF, new BoolSetting("When you steer", "Shows where you'd get to if you kept looking the way you do. Off shows only where Unity flies you.", true)));
    private final NumberSetting size = add(Setting.when(() -> ahead.get() == Ahead.LINE, new NumberSetting("Arrow size", "Of the arrows and the ring.", 1, 0.5, 2, 0.1, "x")));
    private final NumberSetting wide = add(Setting.when(() -> ahead.get() == Ahead.RIBBON, new NumberSetting("Ribbon width", "Across.", 1.2, 0.4, 3, 0.1, " m")));
    private final BoolSetting tips = add(Setting.when(() -> ahead.get() == Ahead.RIBBON, new BoolSetting("Wing ribbons", "Two fine ones behind the tips of your wings.", true)));
    private final ColorSetting color = add(Setting.when(() -> ahead.get() != Ahead.OFF, ColorSetting.accent("Colour of the way", "Of the light around it.", 0xFF)));

    private final FlightLine line = new FlightLine();
    private final FlightRibbon ribbon = new FlightRibbon();
    /** Whether something is in the way of where you're gliding, and how far away the end of it is. */
    private boolean lands;
    private final float[] point = new float[3];

    /** What was flown and used; it starts out as if a few average ones had been. */
    private double flown = 500, used = 5;
    private int rockets = -1, spent;
    private double x, z;
    private boolean gliding;

    public ElytraHud() {
        super(0.1276f, 0.8954f);
        on(Events.WorldChange.class, e -> {
            gliding = false;
            line.clear();
            ribbon.clear();
        });
        on(Events.Tick.class, e -> {
            measureUse();
            look();
        });
        on(Events.WorldRender.class, e -> way(e.canvas(), e.partialTick()));
        on(Events.HudRender.class, e -> far(e.canvas()));
    }

    // ------------------------------------------------------------ the way ahead

    /** Works out where it goes from here, by Unity's own plan or by the way you look. */
    private void look() {
        List<Vec3> way = ahead.get() == Ahead.OFF ? List.of() : Travel.get().flight(FlightPath.POINTS);
        lands = false;
        if (way.isEmpty() && ahead.get() != Ahead.OFF && hand.get() && mc.player.isFallFlying()) {
            boolean push = !mc.level.getEntitiesOfClass(FireworkRocketEntity.class, mc.player.getBoundingBox().inflate(3)).isEmpty();
            way = Glide.ahead(mc.player.position(), mc.player.getDeltaMovement(), mc.player.getYRot(), mc.player.getXRot(), push ? 12 : 0, mc.player.getGravity(), 2, FlightPath.POINTS, this::stops);
        }
        line.way(ahead.get() == Ahead.LINE ? way : List.of());
        ribbon.way(ahead.get() == Ahead.RIBBON ? way : List.of());
    }

    private Vec3 stops(Vec3 from, Vec3 to) {
        var hit = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, mc.player));
        if (hit.getType() == HitResult.Type.MISS) return null;
        lands = true;
        return hit.getLocation();
    }

    private void way(WorldCanvas c, float partial) {
        Vec3 me = mc.player.getPosition(partial);
        float dt = mc.getDeltaTracker().getRealtimeDeltaTicks() / 20;
        if (ahead.get() == Ahead.LINE || line.shown() > 0.02f) line.draw(c, me, mc.options.getCameraType().isFirstPerson() && mc.getCameraEntity() == mc.player, size.get(), color.argb(), dt);
        if (ahead.get() == Ahead.RIBBON || ribbon.shown() > 0.02f) ribbon.draw(c, me, mc.player.getViewYRot(partial), mc.player.isFallFlying(), tips.get(), wide.get(), color.argb(), dt);
    }

    /** Below the ring: how far it still is, to where you're going or to where you'd touch the ground. */
    private void far(Canvas c) {
        if (ahead.get() != Ahead.LINE || line.shown() < 0.05f || mc.player == null) return;
        Vec3 me = mc.player.getPosition(mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)), at = line.goal(me);
        BlockPos to = Travel.get().travelling() ? Travel.get().target() : null;
        if (to == null && !lands || !Projector.project(at.x, at.y, at.z, c.scale(), point)) return;
        double left = to != null ? Math.hypot(to.getX() + 0.5 - me.x, to.getZ() + 0.5 - me.z) : at.distanceTo(me);
        double away = at.distanceTo(Projector.camera());
        // As far below its middle as the ring is tall.
        float under = (float) (Math.clamp(away * 0.042, 0.55, 8) * size.get() / (Projector.tanHalfFov() * away) * mc.getWindow().getHeight() / 2 / c.scale());
        c.textCentered(face(), 8.5f, Format.distance(left), point[0], point[1] + under + 7, Theme.fade(0xFFFFFFFF, line.shown() * (float) Math.clamp((away - 3) / 6, 0, 1)));
    }

    /** The line it draws. */
    public FlightLine line() {
        return line;
    }

    public FlightRibbon ribbon() {
        return ribbon;
    }

    private void measureUse() {
        boolean now = mc.player.isFallFlying();
        int carried = Rockets.carried();
        if (now && gliding) {
            double moved = Math.hypot(mc.player.getX() - x, mc.player.getZ() - z);
            if (moved < 10) flown += moved;
            if (carried == rockets - 1) {
                used++;
                spent++;
            }
            // Lately counts for more than long ago.
            if (used > 40) {
                flown /= 2;
                used /= 2;
            }
        }
        if (now && !gliding) spent = 0;
        gliding = now;
        rockets = carried;
        x = mc.player.getX();
        z = mc.player.getZ();
    }

    /** Seconds of gliding the elytra has left, on average: Unbreaking spares it some of the wear. */
    public static int seconds(ItemStack elytra) {
        int wear = Rockets.wear(elytra);
        if (wear == Integer.MAX_VALUE) return wear;
        int unbreaking = 0;
        for (var e : elytra.getEnchantments().entrySet()) if (e.getKey().is(Enchantments.UNBREAKING)) unbreaking = e.getIntValue();
        return wear * (unbreaking + 1);
    }

    /** Blocks, by whichever runs out first. */
    public double range() {
        int seconds = seconds(mc.player.getItemBySlot(EquipmentSlot.CHEST));
        return Math.min(Rockets.carried() * flown / used, seconds == Integer.MAX_VALUE ? Double.MAX_VALUE : seconds * 28.0);
    }

    /** Rockets used since you last took off. */
    public int spent() {
        return spent;
    }

    @Override
    protected boolean hasContent() {
        return mc.player != null && (mc.player.isFallFlying() || always.get() && Rockets.wear() > 0);
    }

    @Override
    protected boolean fadesOut() {
        return true;
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        width = WIDE + pad() * 2;
        height = Math.max(R * 2, ROW * (reach.get() ? 4 : 3) + 2) + pad() * 2;
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        boolean real = mc.player != null && (mc.player.isFallFlying() || Rockets.wear() > 0) || !preview;
        double speed = real ? UnityClient.get().speed.now() : 31.4, y = real ? mc.player.getY() : 204;
        float angle = real ? -mc.player.getXRot() : 6;
        dial(c, pad() + R, height / 2, angle, speed);

        float left = pad() + R * 2 + 9, right = width - pad() - 1, top = pad() + ROW / 2 + (height - pad() * 2 - ROW * (reach.get() ? 4 : 3)) / 2;
        int over = real ? above() : 132;
        row(c, left, right, top, "Height", Format.number(y, 0) + (over == Integer.MIN_VALUE ? "" : "  (" + over + " up)"), text());
        int n = real ? Rockets.carried() : 128;
        row(c, left, right, top + ROW, "Rockets", String.valueOf(n), n == 0 ? 0xFFF2555A : n < 6 ? 0xFFF5B83D : text());
        ItemStack worn = real ? mc.player.getItemBySlot(EquipmentSlot.CHEST) : ItemStack.EMPTY;
        int seconds = real ? seconds(worn) : 1420;
        row(c, left, right, top + ROW * 2, "Elytra", seconds == Integer.MAX_VALUE ? "never breaks" : seconds <= 0 ? "worn out" : Format.duration(seconds * 1000L), seconds < LOW ? 0xFFF2555A : real ? Durability.color(Durability.left(worn), text()) : text());
        if (reach.get()) row(c, left, right, top + ROW * 3, "Gets you", "about " + Format.distance(real ? range() : 12_400), text());
    }

    private void row(Canvas c, float left, float right, float y, String label, String value, int color) {
        c.textMid(Face.REGULAR, 7.5f, label, left, y, label());
        c.textRight(face(), 8, value, right, y, color);
    }

    /** A round horizon that tips with the way you look, with the speed on it. */
    private void dial(Canvas c, float cx, float cy, float angle, double speed) {
        int line = accent.argb();
        c.circle(cx, cy, R, Theme.fade(Theme.background(), 0.55f));
        c.ring(cx, cy, R, 0.75f, Theme.veil(0.18f));
        // As much of the ring as of the fastest a rocket pushes.
        c.arc(cx, cy, R - 1.6f, 1.6f, -0.375f, 0.75f * (float) Math.min(1, speed / 34), Theme.fade(line, 0.95f));
        float off = Math.max(-R * 0.62f, Math.min(R * 0.62f, angle / 60 * R * 0.62f)), half = (float) Math.sqrt(Math.max(0, R * R * 0.62 - off * off));
        c.line(cx - half, cy + off, cx + half, cy + off, 0.75f, Theme.fade(line, 0.4f));
        c.textCentered(face(), 11, Format.number(speed, 0), cx, cy - 1.5f, text());
        c.textCentered(Face.REGULAR, 5.5f, "b/s", cx, cy + 7, label());
        c.textCentered(Face.REGULAR, 5.5f, (angle > 0 ? "+" : "") + Math.round(angle) + "°", cx, cy + R - 5, label());
    }

    /** Blocks between you and the ground below, or MIN_VALUE over the void and where nothing was received. */
    private static int above() {
        int px = mc.player.getBlockX(), pz = mc.player.getBlockZ();
        if (mc.level.dimensionType().hasCeiling() || !mc.level.getChunkSource().hasChunk(px >> 4, pz >> 4)) return Integer.MIN_VALUE;
        int top = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, px, pz);
        return top <= mc.level.getMinY() || top > mc.player.getY() + 1 ? Integer.MIN_VALUE : Math.max(0, mc.player.getBlockY() - top);
    }

    @Override
    public String status() {
        return Format.number(UnityClient.get().speed.now(), 0) + " b/s";
    }
}
