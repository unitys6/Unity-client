package unity.modules.render;

import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import unity.events.Events;
import unity.gui.animations.Anim;
import unity.gui.themes.Theme;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.rendering.WorldCanvas;
import unity.rendering.WorldShapes;
import unity.rendering.WorldShapes.Plane;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.MultiSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;

@ModuleInfo(id = "block-highlight", name = "Block Highlight", category = Category.RENDER, icon = "focus", description = "Brackets and turning rings around the block you look at, in place of Minecraft's thin outline.", since = "1.2")
public final class BlockHighlight extends Module {
    private static final String CORNERS = "Corners", FACE = "Rings on the face", AROUND = "Ring around", OUTLINE = "Outline", FILL = "Fill";

    private final MultiSetting show = add(new MultiSetting("Show", "What it's made of.", List.of(CORNERS, FACE, AROUND, OUTLINE, FILL), Set.of(CORNERS, FACE, AROUND)));
    private final ColorSetting color = add(new ColorSetting("Colour", "Of the corners and the outer rings.", 0xFF8FC4FF));
    private final ColorSetting second = add(new ColorSetting("Second colour", "Of the inner ring and the fill.", 0xFFF1F5FC));
    private final NumberSetting thickness = add(new NumberSetting("Thickness", "Of the corners and rings.", 100, 40, 250, 10, "%"));
    private final NumberSetting length = add(Setting.when(() -> show.has(CORNERS), new NumberSetting("Corner length", "Of each arm, as part of the edge.", 25, 10, 50, 5, "%")));
    private final NumberSetting speed = add(new NumberSetting("Turning", "How fast the rings go round.", 1, 0, 4, 0.25, "x"));
    private final BoolSetting progress = add(new BoolSetting("Mining progress", "The outer ring closes as the block breaks.", true));
    private final BoolSetting glide = add(new BoolSetting("Glide", "Moves over to the next block instead of jumping.", true));
    /** The box as drawn, on its way to the block looked at. */
    private final double[] box = new double[6];
    private Direction side = Direction.UP;
    private Vec3 spot = Vec3.ZERO;
    private float shown, mined, ringShown;
    private double turn;
    private long last;

    public BlockHighlight() {
        on(Events.WorldRender.class, this::draw);
    }

    /** Whether Minecraft's own outline is left out. */
    public boolean replaces() {
        return isEnabled() && !show.get().isEmpty();
    }

    private void draw(Events.WorldRender e) {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - last) / 1e9f);
        last = now;
        turn += dt * speed.get() * 0.9;
        AABB target = mc.options.hideGui || !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK ? null : box(hit.getBlockPos());
        shown = Anim.approach(shown, target == null ? 0 : 1, 14, dt);
        if (target != null) {
            BlockHitResult hit = (BlockHitResult) mc.hitResult;
            double[] to = {target.minX, target.minY, target.minZ, target.maxX, target.maxY, target.maxZ};
            boolean jump = shown < 0.05 || !glide.get() || Math.abs(to[0] - box[0]) + Math.abs(to[1] - box[1]) + Math.abs(to[2] - box[2]) > 6;
            double part = jump ? 1 : 1 - Math.exp(-18 * dt);
            for (int i = 0; i < 6; i++) box[i] += (to[i] - box[i]) * part;
            if (hit.getDirection() != side) {
                side = hit.getDirection();
                ringShown = 0;
                jump = true;
            }
            Vec3 middle = middle(target, side);
            spot = jump ? middle : spot.add(middle.subtract(spot).scale(part));
        }
        ringShown = Anim.approach(ringShown, 1, 12, dt);
        int stage = mc.gameMode == null ? -1 : mc.gameMode.getDestroyStage();
        mined = stage < 0 ? 0 : Anim.approach(mined, (stage + 1) / 10f, 16, dt);
        if (shown > 0.01f) shapes(e.canvas(), new AABB(box[0], box[1], box[2], box[3], box[4], box[5]));
    }

    private AABB box(BlockPos pos) {
        BlockState state = mc.level.getBlockState(pos);
        if (state.isAir() || !mc.level.getWorldBorder().isWithinBounds(pos)) return null;
        VoxelShape shape = state.getShape(mc.level, pos, CollisionContext.of(mc.player));
        return shape.isEmpty() ? null : shape.bounds().move(pos);
    }

    private static Vec3 middle(AABB b, Direction side) {
        Vec3 c = b.getCenter();
        return new Vec3(c.x + side.getStepX() * b.getXsize() / 2, c.y + side.getStepY() * b.getYsize() / 2, c.z + side.getStepZ() * b.getZsize() / 2);
    }

    private void shapes(WorldCanvas c, AABB b) {
        double size = Math.min(1, Math.max(b.getXsize(), Math.max(b.getYsize(), b.getZsize()))), thick = thickness.get() / 100;
        int main = Theme.fade(color.argb(), shown), light = Theme.fade(second.argb(), shown);
        c.throughWalls(false);
        if (show.has(FILL)) c.fill(b.inflate(0.003), Theme.fade(light, 0.10f), Theme.fade(light, 0.18f));
        if (show.has(OUTLINE)) c.edges(b.inflate(0.003), (float) (2 * thick), main);
        if (show.has(FACE)) face(c, b, thick, main, light);
        if (show.has(AROUND)) {
            double radius = Math.hypot(b.getXsize(), b.getZsize()) / 2 * 1.24;
            WorldShapes.arcs(c, Plane.ground(b.getCenter().x, b.minY + b.getYsize() * 0.5, b.getCenter().z), radius, 0.022 * thick, 2, 0.80, -turn * 0.6, Theme.fade(light, 0.75f));
        }
        if (show.has(CORNERS)) corners(c, b, size, thick);
    }

    private void corners(WorldCanvas c, AABB b, double size, double thick) {
        // Solid bodies can't be see-through, so they grow into place instead of fading in.
        double grown = Anim.smooth(shown), out = 0.05 + (1 - grown) * 0.12, bar = 0.026 * thick * grown;
        int solid = color.argb() | 0xFF000000;
        c.bodies();
        for (int i = 0; i < 8; i++) {
            int sx = (i & 1) == 0 ? -1 : 1, sy = (i & 2) == 0 ? -1 : 1, sz = (i & 4) == 0 ? -1 : 1;
            Vec3 at = new Vec3(sx < 0 ? b.minX - out : b.maxX + out, sy < 0 ? b.minY - out : b.maxY + out, sz < 0 ? b.minZ - out : b.maxZ + out);
            double part = length.get() / 100 * grown;
            WorldShapes.stick(c, at, at.add(-sx * b.getXsize() * part, 0, 0), bar, solid);
            WorldShapes.stick(c, at, at.add(0, -sy * b.getYsize() * part, 0), bar, solid);
            WorldShapes.stick(c, at, at.add(0, 0, -sz * b.getZsize() * part), bar, solid);
            WorldShapes.diamond(c, at, bar * 1.55, solid);
        }
        c.throughWalls(false);
    }

    private void face(WorldCanvas c, AABB b, double thick, int main, int light) {
        double across = switch (side.getAxis()) {
            case X -> Math.min(b.getYsize(), b.getZsize());
            case Y -> Math.min(b.getXsize(), b.getZsize());
            case Z -> Math.min(b.getXsize(), b.getYsize());
        };
        float in = Anim.smooth(ringShown);
        double r = Math.max(0.12, across / 2) * (0.7 + 0.3 * in), width = 0.024 * thick;
        Plane p = Plane.face(spot.add(side.getStepX() * 0.006, side.getStepY() * 0.006, side.getStepZ() * 0.006), side);
        int outer = Theme.fade(main, in), inner = Theme.fade(light, in);
        boolean mining = progress.get() && mined > 0;
        WorldShapes.arcs(c, p, r * 0.76, width, 2, 0.78, turn, mining ? Theme.fade(outer, 0.35f) : outer);
        if (mining) WorldShapes.arc(c, p, r * 0.76, width * 1.7, Math.PI / 2, -Math.PI * 2 * mined, outer, Theme.mix(outer, inner, 0.7f));
        WorldShapes.arcs(c, p, r * 0.52, width * 0.85, 4, 0.66, -turn * 1.4, inner);
        WorldShapes.ticks(c, p, r * 0.84, r * 0.92, width * 0.8, 4, turn + Math.PI / 4, outer);
        WorldShapes.square(c, p, r * 0.15, width * 0.85, turn * 0.7, inner);
    }
}
