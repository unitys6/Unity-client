package unity.modules.render;

import net.minecraft.resources.Identifier;
import unity.hud.HudPicture;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.players.Movement;
import unity.rendering.pictures.OwnPictures;
import unity.rendering.pictures.Painted;
import unity.rendering.wear.CapeDesign;
import unity.rendering.wear.Cloth;
import unity.rendering.wear.Emblem;
import unity.setting.BoolSetting;
import unity.setting.ChoiceSetting;
import unity.setting.ColorSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;

@ModuleInfo(id = "cape", name = "Cape", category = Category.RENDER, icon = "flag", since = "2.0", description = "A cape of your own that swings and flies like cloth: ten designs, eleven emblems and any colour, or your own picture or GIF. Only on your screen.")
public final class Cape extends Module {
    /**
     * How it's drawn in this frame.
     *
     * @param glow the emblem alone, or null if it doesn't glow
     * @param moving an animation in place of the outer side, and which part of it, or null */
    public record Look(Cloth cloth, Identifier paint, Identifier glow, Identifier moving, float u0, float v0) {}

    private static final Painted<CapeDesign.Wish> PAINTED = new Painted<>("cape", 4, w -> new Painted.Pixels(CapeDesign.WIDTH, CapeDesign.HEIGHT, CapeDesign.paint(w)));
    private static final Painted<CapeDesign.Wish> GLOWING = new Painted<>("cape", 2, w -> new Painted.Pixels(CapeDesign.WIDTH, CapeDesign.HEIGHT, CapeDesign.glow(w)));

    private final ModeSetting<CapeDesign.Pattern> design = add(new ModeSetting<>("Design", "What's on the cloth.", CapeDesign.Pattern.FADE));
    private final ChoiceSetting picture = add(Setting.when(() -> design.get() == CapeDesign.Pattern.YOUR_PICTURE, new ChoiceSetting("Picture", "From config/unityutility/pictures, or drop one onto the menu. Pictures laid out like Minecraft's capes work as well, and GIFs move.", HudPicture.NONE, () -> OwnPictures.orNone(HudPicture.NONE))));
    private final ColorSetting first = add(new ColorSetting("Colour", "The main one.", 0xFF0B1024));
    private final ColorSetting second = add(new ColorSetting("Second colour", "The other one in the design.", 0xFF2589FF));
    private final ModeSetting<Emblem> emblem = add(new ModeSetting<>("Emblem", "The sign on your back.", Emblem.MOON));
    private final ColorSetting sign = add(new ColorSetting("Emblem and trim", "Their colour.", 0xFFCFE2FF));
    private final BoolSetting glow = add(new BoolSetting("Emblem glows", "It shines in the dark.", true));
    private final BoolSetting trim = add(new BoolSetting("Trim", "A border all around.", true));
    private final ModeSetting<CapeDesign.Cut> cut = add(new ModeSetting<>("Lower edge", "How it's cut.", CapeDesign.Cut.STRAIGHT));
    private final NumberSetting length = add(new NumberSetting("Length", "100% is as long as Minecraft's.", 105, 60, 140, 5, "%"));
    private final NumberSetting wind = add(new NumberSetting("Wind", "How much it moves by itself.", 40, 0, 100, 5, "%"));

    private final Cloth cloth = new Cloth();
    private final Movement movement = new Movement();
    private CapeDesign.Picture own;

    /** The cape in this frame, or null while it's off or being painted the first time. {@code lean} is how far the back is bent, {@code leg} how far back the leg behind has swung. */
    public Look look(float lean, float leg) {
        if (!isEnabled()) return null;
        CapeDesign.Wish wish = wish();
        Identifier paint = PAINTED.get(wish);
        if (paint == null) paint = PAINTED.like(w -> true);
        if (paint == null) return null;
        Movement.Now now = movement.next();
        if (now == null) cloth.rest(16 * length.f() / 100);
        else if (now.dt() > 0) cloth.move(now.dt(), now.left(), now.down(), now.back(), now.turning(), lean, leg, 16 * length.f() / 100, wind.f() / 100);
        Identifier moving = null;
        float u = 0, v = 0;
        if (wish.pattern() == CapeDesign.Pattern.YOUR_PICTURE && !picture.get().equals(HudPicture.NONE)) {
            OwnPictures p = OwnPictures.get(picture.get(), 512);
            if (p.ready() && p.frames() > 1) {
                moving = p.texture(1);
                // The middle of it, as wide as ten to sixteen of its height.
                u = Math.max(0, 0.5f - 0.3125f / p.ratio());
                v = Math.max(0, 0.5f - 0.8f * p.ratio());
            }
        }
        return new Look(cloth, paint, glow.get() && wish.emblem() != Emblem.NONE && moving == null ? GLOWING.get(wish) : null, moving, u, v);
    }

    private CapeDesign.Wish wish() {
        return new CapeDesign.Wish(design.get(), first.get(), second.get(), emblem.get(), sign.get(), trim.get(), cut.get(), design.get() == CapeDesign.Pattern.YOUR_PICTURE ? own() : null);
    }

    private CapeDesign.Picture own() {
        if (picture.get().equals(HudPicture.NONE)) return null;
        if (own != null && own.name().equals(picture.get())) return own;
        OwnPictures p = OwnPictures.get(picture.get(), 512);
        return p.ready() ? own = new CapeDesign.Picture(picture.get(), p.width(), p.height(), p.pixels()) : null;
    }

    public Cloth cloth() {
        return cloth;
    }
}
