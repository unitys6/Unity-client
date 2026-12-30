package unity.modules.render;

import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import unity.events.Events;
import unity.gui.animations.Anim;
import unity.gui.themes.Theme;
import unity.mixin.BreakingAccessor;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.BlockFaces;
import unity.rendering.Canvas;
import unity.rendering.Projector;
import unity.rendering.WorldCanvas;
import unity.rendering.fonts.Face;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;

@ModuleInfo(id = "break-animation", name = "Break Animation", category = Category.RENDER, icon = "boxes", description = "A small bar that fills as the block you're breaking gives way. If you like, blocks also burst into pieces.", since = "1.2")
public final class BreakAnimation extends Module {
    /** One flying piece: a box cut out of the block, with its part of each face's picture. */
    private static final class Piece {
        final BlockFaces faces;
        /** Where in the block it was cut out, 0 to 1. */
        final AABB part;
        final Vector3f half;
        final Quaternionf turn = new Quaternionf();
        final Vector3f axis;
        final BlockPos from;
        double x, y, z, vx, vy, vz;
        float spin, age, life;
        int light;

        Piece(BlockFaces faces, AABB part, BlockPos from, float life) {
            this.faces = faces;
            this.part = part;
            this.from = from;
            this.life = life;
            half = new Vector3f((float) part.getXsize() / 2, (float) part.getYsize() / 2, (float) part.getZsize() / 2);
            Vec3 c = part.getCenter();
            x = from.getX() + c.x;
            y = from.getY() + c.y;
            z = from.getZ() + c.z;
            ThreadLocalRandom random = ThreadLocalRandom.current();
            axis = new Vector3f(random.nextFloat() - 0.5f, random.nextFloat() - 0.5f, random.nextFloat() - 0.5f);
            if (axis.lengthSquared() < 0.001f) axis.set(1, 0, 0);
            axis.normalize();
        }
    }

    private static final int MAX = 900;
    private static final Direction[] SIDES = Direction.values();

    public enum Style { BAR, PIECES, BOTH }

    public enum Place { CROSSHAIR, BLOCK }

    private final ModeSetting<Style> style = add(new ModeSetting<>("Style", "Bar: how far the block is broken. Pieces: it bursts into large pieces of itself that tumble over the ground.", Style.BAR));
    private final ModeSetting<Place> place = add(Setting.when(this::bars, new ModeSetting<>("Bar at", "Under the crosshair, or on the block itself.", Place.CROSSHAIR)));
    private final NumberSetting length = add(Setting.when(this::bars, new NumberSetting("Bar length", "Across.", 56, 24, 160, 4, "")));
    private final ColorSetting fill = add(Setting.when(this::bars, ColorSetting.accent("Bar colour", "Of the part that's done.", 0xFF)));
    private final BoolSetting percent = add(Setting.when(this::bars, new BoolSetting("Percent", "The number beside the bar.", true)));
    private final NumberSetting cuts = add(Setting.when(this::bursts, new NumberSetting("Cuts", "Pieces along each side: 2 makes 8 of them, 4 makes 64.", 2, 2, 4, 1, "")));
    private final NumberSetting force = add(Setting.when(this::bursts, new NumberSetting("Force", "How hard they're thrown.", 100, 0, 300, 10, "%")));
    private final NumberSetting gravity = add(Setting.when(this::bursts, new NumberSetting("Gravity", "How fast they fall. 0 lets them float.", 100, 0, 200, 10, "%")));
    private final NumberSetting seconds = add(Setting.when(this::bursts, new NumberSetting("Lifetime", "Until they've shrunk to nothing.", 1.8, 0.4, 6, 0.1, " s")));
    private final BoolSetting outline = add(Setting.when(this::bursts, new BoolSetting("Outline", "A line of light around each piece.", true)));
    private final ColorSetting color = add(Setting.when(() -> bursts() && outlined(), new ColorSetting("Outline colour", "Of that line.", 0xFFA9CEFF)));
    private final NumberSetting width = add(Setting.when(() -> bursts() && outlined(), new NumberSetting("Outline width", "In pixels on a 1080p screen.", 1.5, 1, 6, 0.5, " px")));
    private final BoolSetting usual = add(Setting.when(this::bursts, new BoolSetting("Minecraft's particles", "Keeps the usual ones as well.", false)));
    private final ArrayDeque<Piece> pieces = new ArrayDeque<>();
    private long last;
    /** The bar: how far it's filled, how far the block was a tick ago and is now, how visible it is, and how long ago the block broke. */
    private float shown, before, now, there, done = 9;
    private BlockPos at;

    public BreakAnimation() {
        on(Events.WorldChange.class, e -> {
            pieces.clear();
            at = null;
            there = before = now = shown = 0;
        });
        on(Events.Tick.class, e -> watch());
        on(Events.HudRender.class, e -> bar(e.canvas(), e.width(), e.height(), e.delta().getGameTimeDeltaPartialTick(false), e.delta().getRealtimeDeltaTicks() / 20));
        on(Events.WorldRender.class, e -> {
            long now = System.nanoTime();
            float dt = Math.min(0.05f, (now - last) / 1e9f);
            last = now;
            for (Iterator<Piece> all = pieces.iterator(); all.hasNext(); ) {
                Piece p = all.next();
                p.age += dt;
                if (p.age >= p.life) all.remove();
                else {
                    if (!mc.isPaused()) move(p, dt);
                    draw(e.canvas(), p);
                }
            }
        });
    }

    private boolean bars() {
        return style.get() != Style.PIECES;
    }

    private boolean bursts() {
        return style.get() != Style.BAR;
    }

    private boolean outlined() {
        return outline.get();
    }

    // ------------------------------------------------------------ the bar

    private void watch() {
        before = now;
        BreakingAccessor breaking = (BreakingAccessor) mc.gameMode;
        if (breaking == null || !bars() || !mc.gameMode.isDestroying()) {
            now = 0;
            return;
        }
        BlockPos block = breaking.unity$block();
        if (!block.equals(at) || breaking.unity$progress() < now) before = shown = 0;
        at = block.immutable();
        now = Math.min(1, breaking.unity$progress());
        if (now > 0) done = 9;
    }

    private void bar(Canvas c, float width, float height, float partial, float dt) {
        if (!bars() || at == null) return;
        boolean going = now > 0;
        done += dt;
        there = Anim.approach(there, going || done < 0.12f ? 1 : 0, going ? 22 : 12, dt);
        if (there < 0.01f) return;
        // Exactly where the block is between two ticks, so it runs instead of jumping.
        if (going) shown = before + (now - before) * partial;
        else if (done < 0.4f) shown = 1;
        float w = length.f(), h = 3.5f, x = width / 2 - w / 2, y = height / 2 + 15;
        if (place.get() == Place.BLOCK) {
            float[] on = new float[3];
            if (!Projector.project(at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, c.scale(), on)) return;
            x = on[0] - w / 2;
            y = on[1] - h / 2;
        }
        int own = fill.argb();
        c.pushAlpha(there);
        c.shadow(x - 1, y - 1, w + 2, h + 2, h, 5, 0x70000000);
        c.rect(x - 1, y - 1, w + 2, h + 2, h / 2 + 1, 0xB00A0D14);
        float much = Math.max(0, Math.min(1, shown)) * w;
        if (much > 0.5f) c.gradientH(x, y, Math.max(h, much), h, h / 2, Theme.mix(own, 0xFF000000, 0.25f), Theme.mix(own, 0xFFFFFFFF, done < 0.4f ? 0.7f : 0.2f));
        if (percent.get()) c.textMid(Face.SEMIBOLD, 7, Math.round(shown * 100) + "%", x + w + 5, y + h / 2, 0xF0FFFFFF);
        c.popAlpha();
    }

    /** How far the bar is filled, 0 to 1, or -1 while there's none. */
    public float filled() {
        return there < 0.01f ? -1 : shown;
    }

    @Override
    protected void onDisable() {
        pieces.clear();
        at = null;
        there = before = now = shown = 0;
    }

    /** A block was broken. True if Minecraft's own particles should stay away. */
    public boolean broke(BlockPos pos, BlockState state) {
        if (!isEnabled()) return false;
        if (pos.equals(at)) done = 0;
        if (!bursts() || mc.level == null || mc.player == null || state.isAir() || !state.shouldSpawnTerrainParticles()) return false;
        if (pos.distToCenterSqr(mc.gameRenderer.getMainCamera().position()) > 48 * 48) return false;
        VoxelShape shape = state.getShape(mc.level, pos);
        if (shape.isEmpty()) return false;
        AABB bounds = shape.bounds();
        BlockFaces faces = BlockFaces.of(state, mc.level, pos);
        int nx = count(bounds.getXsize()), ny = count(bounds.getYsize()), nz = count(bounds.getZsize());
        double dx = bounds.getXsize() / nx, dy = bounds.getYsize() / ny, dz = bounds.getZsize() / nz;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        // Thrown away from whoever looks at it, mostly.
        Vec3 look = mc.player.getEyePosition().subtract(Vec3.atCenterOf(pos)).normalize().scale(-0.6);
        double power = force.get() / 100;
        for (int i = 0; i < nx; i++) {
            for (int j = 0; j < ny; j++) {
                for (int k = 0; k < nz; k++) {
                    AABB part = new AABB(bounds.minX + i * dx, bounds.minY + j * dy, bounds.minZ + k * dz, bounds.minX + (i + 1) * dx, bounds.minY + (j + 1) * dy, bounds.minZ + (k + 1) * dz);
                    Piece p = new Piece(faces, part, pos.immutable(), seconds.f() * (0.7f + random.nextFloat() * 0.3f));
                    Vec3 out = part.getCenter().subtract(bounds.getCenter());
                    p.vx = (out.x * 5 + look.x + random.nextDouble(-0.7, 0.7)) * power;
                    p.vy = (out.y * 4 + 2.6 + random.nextDouble(1.2)) * power;
                    p.vz = (out.z * 5 + look.z + random.nextDouble(-0.7, 0.7)) * power;
                    p.spin = (float) (random.nextDouble(2, 7) * Math.min(1.5, power));
                    p.light = light(p);
                    pieces.addLast(p);
                }
            }
        }
        while (pieces.size() > MAX) pieces.removeFirst();
        return !usual.get();
    }

    private int count(double size) {
        return Math.max(1, (int) Math.round(cuts.get() * Math.min(1, size)));
    }

    private int light(Piece p) {
        BlockPos here = BlockPos.containing(p.x, p.y, p.z);
        int light = LevelRenderer.getLightColor(mc.level, here);
        // Still inside of something solid: the light where the block was.
        return light == 0 ? LevelRenderer.getLightColor(mc.level, p.from) : light;
    }

    private boolean solid(double x, double y, double z) {
        BlockPos pos = BlockPos.containing(x, y, z);
        if (!mc.level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) return false;
        VoxelShape shape = mc.level.getBlockState(pos).getCollisionShape(mc.level, pos);
        if (shape.isEmpty()) return false;
        AABB b = shape.bounds();
        double lx = x - pos.getX(), ly = y - pos.getY(), lz = z - pos.getZ();
        return lx >= b.minX && lx <= b.maxX && ly >= b.minY && ly <= b.maxY && lz >= b.minZ && lz <= b.maxZ;
    }

    private void move(Piece p, float dt) {
        float size = Math.min(p.half.x, Math.min(p.half.y, p.half.z));
        p.vy -= 17 * gravity.get() / 100 * dt;
        double air = Math.exp(-0.5 * dt);
        p.vx *= air;
        p.vz *= air;
        double nx = p.x + p.vx * dt, ny = p.y + p.vy * dt, nz = p.z + p.vz * dt;
        // One direction after the other, so a piece slides along what it hits.
        if (solid(nx + Math.signum(p.vx) * size, p.y, p.z) && !solid(p.x, p.y, p.z)) {
            p.vx *= -0.4;
            nx = p.x;
        }
        if (solid(nx, p.y, nz + Math.signum(p.vz) * size) && !solid(p.x, p.y, p.z)) {
            p.vz *= -0.4;
            nz = p.z;
        }
        if (solid(nx, ny + Math.signum(p.vy) * size, nz) && !solid(p.x, p.y, p.z)) {
            p.vy = Math.abs(p.vy) < 1.2 ? 0 : p.vy * -0.36;
            double grip = Math.exp(-7 * dt) * 0.93;
            p.vx *= grip;
            p.vz *= grip;
            p.spin *= 0.82f;
            ny = p.y;
        }
        p.x = nx;
        p.y = ny;
        p.z = nz;
        p.turn.premul(new Quaternionf().rotationAxis(p.spin * dt, p.axis));
        p.light = light(p);
    }

    private void draw(WorldCanvas c, Piece p) {
        float left = p.life - p.age, scale = Math.min(1, left / (p.life * 0.35f));
        Vector3f[] corners = new Vector3f[8];
        for (int i = 0; i < 8; i++) {
            corners[i] = new Vector3f((i & 1) == 0 ? -p.half.x : p.half.x, (i & 2) == 0 ? -p.half.y : p.half.y, (i & 4) == 0 ? -p.half.z : p.half.z).mul(scale);
            p.turn.transform(corners[i]);
        }
        Vec3 eye = c.camera();
        boolean[] front = new boolean[6];
        for (Direction side : SIDES) {
            Vector3f n = p.turn.transform(new Vector3f(side.getStepX(), side.getStepY(), side.getStepZ()));
            float reach = scale * (side.getAxis() == Direction.Axis.X ? p.half.x : side.getAxis() == Direction.Axis.Y ? p.half.y : p.half.z);
            boolean seen = front[side.ordinal()] = (eye.x - p.x) * n.x + (eye.y - p.y) * n.y + (eye.z - p.z) * n.z > reach;
            if (!seen) continue;
            float shade = 0.62f + 0.38f * Math.max(0, n.x * 0.35f + n.y * 0.86f + n.z * 0.36f);
            int[] face = BlockFaces.CORNERS[side.ordinal()];
            for (int k = 0; k < 4; k++) {
                Vector3f v = corners[face[k]];
                float u = p.faces.u(side, p.part, face[k]), w = p.faces.v(side, p.part, face[k]);
                c.piece(p.x + v.x, p.y + v.y, p.z + v.z, u, w, BlockFaces.shade(p.faces.tint(side), shade), p.light);
            }
        }
        if (!outline.get()) return;
        // Its silhouette: every edge between a side that's seen and one that isn't.
        c.throughWalls(false);
        int line = Theme.fade(color.argb(), scale);
        for (int i = 0; i < 8; i++) {
            for (int bit = 1; bit < 8; bit <<= 1) {
                if ((i & bit) != 0) continue;
                int[] sides = BlockFaces.sidesOfEdge(i, bit);
                if (front[sides[0]] == front[sides[1]]) continue;
                Vector3f a = corners[i], b = corners[i | bit];
                c.line(p.x + a.x * 1.02, p.y + a.y * 1.02, p.z + a.z * 1.02, p.x + b.x * 1.02, p.y + b.y * 1.02, p.z + b.z * 1.02, width.f(), line);
            }
        }
    }

    /** Pieces in the air or on the ground at the moment. */
    public int count() {
        return pieces.size();
    }
}
