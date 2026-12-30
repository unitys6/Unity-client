package unity.modules.utility;

import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import java.util.List;
import unity.UnityClient;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.hud.TextHud;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.setting.*;
import unity.utils.*;

@ModuleInfo(id = "block-inspector", name = "Block Inspector", category = Category.UTILITY, icon = "box", description = "What surrounds your feet and how well it stands up to explosions, plus the block you're looking at.")
public final class BlockInspector extends HudModule {
    private final BoolSetting target = add(new BoolSetting("Target block", "Name, light and toughness of what you're looking at.", true));
    private final BoolSetting surround = add(new BoolSetting("Surroundings", "The blocks around your feet. Blue edges stand up to end crystals, red ones don't.", true));
    private final List<TextHud.Row> rows = new ArrayList<>();

    public BlockInspector() {
        super(0.8164f, 0.427f);
    }

    /** Explosions of any strength leave these alone. */
    private static boolean tough(BlockState state) {
        return state.getBlock().getExplosionResistance() >= 600;
    }

    /** How many of the five blocks that shield a player's feet (four sides and below) are blast-proof. */
    public static int shielded() {
        BlockPos feet = mc.player.blockPosition();
        int n = tough(mc.level.getBlockState(feet.below())) ? 1 : 0;
        for (Direction d : Direction.Plane.HORIZONTAL) if (tough(mc.level.getBlockState(feet.relative(d)))) n++;
        return n;
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        rows.clear();
        if (target.get() && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            BlockState state = mc.level.getBlockState(hit.getBlockPos());
            float hard = state.getDestroySpeed(mc.level, hit.getBlockPos());
            rows.add(new TextHud.Row("", Format.block(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath())));
            rows.add(new TextHud.Row("Hardness", hard < 0 ? "unbreakable" : Format.number(hard, 1)));
            rows.add(new TextHud.Row("Blast", Format.number(state.getBlock().getExplosionResistance(), 0)));
            rows.add(new TextHud.Row("Light", String.valueOf(mc.level.getMaxLocalRawBrightness(hit.getBlockPos().relative(hit.getDirection())))));
        }
        if (rows.isEmpty() && (target.get() || !surround.get())) rows.add(new TextHud.Row("", "No block in reach"));
        float text = 0;
        for (TextHud.Row r : rows) text = Math.max(text, c.width(Face.REGULAR, 8, r.label()) + c.width(face(), 8, r.value()) + (r.label().isEmpty() ? 0 : 8));
        text = Math.max(text, 74);
        width = (surround.get() ? 46 + pad() : 0) + (rows.isEmpty() ? 0 : text) + pad() * 2;
        height = Math.max(surround.get() ? 56 : 0, rows.size() * 11) + pad() * 2;
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        float x = pad();
        if (surround.get()) {
            BlockPos feet = mc.player.blockPosition();
            // North is up.
            for (int dz = -1; dz <= 1; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    BlockPos pos = dx == 0 && dz == 0 ? feet.below() : feet.offset(dx, 0, dz);
                    BlockState state = mc.level.getBlockState(pos);
                    float bx = x + (dx + 1) * 15.5f, by = pad() + (dz + 1) * 15.5f;
                    boolean side = Math.abs(dx) + Math.abs(dz) < 2, air = state.isAir();
                    boolean lava = state.getFluidState().is(FluidTags.LAVA);
                    c.rect(bx, by, 14.5f, 14.5f, 2.5f, lava ? 0xFFB5471B : Theme.alpha(Theme.raised(), 0xC0));
                    ItemStack item = new ItemStack(state.getBlock());
                    if (!air && !item.isEmpty()) c.item(item, bx + 1.75f, by + 1.75f, 11, false);
                    if (side) c.stroke(bx, by, 14.5f, 14.5f, 2.5f, 1, tough(state) ? accent.argb() : Theme.alpha(0xF2555A, 0xB0));
                }
            }
            c.textCentered(Face.REGULAR, 7, shielded() + " of 5 safe", x + 23, pad() + 51, label());
            x += 46 + pad();
        }
        float y = pad() + 5;
        for (TextHud.Row r : rows) {
            c.textMid(Face.REGULAR, 8, r.label(), x, y, label());
            if (r.label().isEmpty()) c.textMid(Face.SEMIBOLD, 8.5f, r.value(), x, y, text());
            else c.textRight(face(), 8, r.value(), width - pad(), y, text());
            y += 11;
        }
    }
}
