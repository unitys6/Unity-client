package unity.modules.player;

import java.util.Locale;
import unity.UnityClient;
import unity.builder.Builder;
import unity.builder.Progress;
import unity.gui.animations.Anim;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;

/** How far Base Builder is, in a small box that's only there while it builds or waits. */
@ModuleInfo(id = "build-progress", name = "Build Progress", category = Category.PLAYER, icon = "hammer", since = "2.6", enabled = true, description = "How far Base Builder is, how many blocks are left, and what it's doing. Only there while something is being built.")
public final class BuildProgress extends HudModule {
    private static final float WIDE = 118;
    private static final int WAITS = 0xFFFFB454;
    private float shown;

    public BuildProgress() {
        super(0, 0.655f);
    }

    private static Builder builder() {
        return UnityClient.get().modules.get(BaseBuilder.class).builder;
    }

    @Override
    protected boolean hasContent() {
        Builder b = builder();
        return b.site() != null && (b.state() == Builder.State.BUILDING || b.state() == Builder.State.PAUSED);
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        width = WIDE + pad() * 2;
        height = 34 + pad() * 2;
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        Builder b = builder();
        Progress p = b.progress();
        boolean real = p != null, waits = real && b.state() == Builder.State.PAUSED;
        float part = real ? p.part() : 0.58f, x = pad(), y = pad();
        shown = Anim.approach(shown, part, 6, dt());
        String name = real ? b.site().design.name() : "Starter hut", percent = Math.round(part * 100) + "%";
        c.textMid(face(), 8, c.fit(face(), 8, name, WIDE - c.width(face(), 8, percent) - 8), x, y + 4, text());
        c.textRight(face(), 8, percent, x + WIDE, y + 4, waits ? WAITS : accent.argb());
        c.rect(x, y + 11, WIDE, 3, 1.5f, Theme.veil(0.14f));
        if (shown > 0.01f) c.gradientH(x, y + 11, Math.max(3, WIDE * shown), 3, 1.5f, waits ? WAITS : accent.argb(), waits ? WAITS : Theme.partner());
        int done = real ? p.done() : 120, left = real ? p.remaining() : 87;
        c.textMid(Face.REGULAR, 7, String.format(Locale.ROOT, "%,d placed", done), x, y + 21, label());
        c.textRight(Face.REGULAR, 7, String.format(Locale.ROOT, "%,d left", left), x + WIDE, y + 21, label());
        c.textMid(Face.REGULAR, 7, c.fit(Face.REGULAR, 7, real ? b.doing() : "Placing Oak Planks", WIDE), x, y + 30.5f, waits ? WAITS : label());
    }
}
