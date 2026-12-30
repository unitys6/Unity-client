package unity.modules.utility;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import unity.gui.components.Logo;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;

@ModuleInfo(id = "watermark", name = "Watermark", category = Category.UTILITY, icon = "moon", description = "Unity's name at the top of the screen, with the time if you like.", enabled = true)
public final class Watermark extends HudModule {
    public enum Style { PILL, LOGO }

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static final float SIZE = 8, TRACK = 0.13f, HEIGHT = 17;
    private final ModeSetting<Style> style = add(new ModeSetting<>("Style", "A slim pill, or the whole logo.", Style.PILL));
    private final BoolSetting clock = add(new BoolSetting("Clock", "Your computer's time, behind the name.", false));

    public Watermark() {
        super(0.5f, 0);
    }

    @Override
    protected boolean ownPanel() {
        return style.get() == Style.LOGO;
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        if (style.get() == Style.LOGO) {
            width = Logo.WIDTH;
            height = Logo.HEIGHT;
            return;
        }
        width = pad() * 2 + 2 + 13 + c.spacedWidth(Face.SEMIBOLD, SIZE, "UNITY", TRACK) + 4 + c.spacedWidth(Face.REGULAR, SIZE, "CLIENT", TRACK);
        if (clock.get()) width += 11 + c.width(face(), SIZE, "00:00");
        height = HEIGHT;
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        if (style.get() == Style.LOGO) {
            Logo.draw(c, width / 2, height / 2, 1);
            return;
        }
        float x = pad() + 1, mid = HEIGHT / 2;
        Logo.star(c, x + 4, mid, 4.2f, 5.2f, Theme.mix(accent.argb(), 0xFFFFFFFF, 0.85f), accent.argb());
        x += 13;
        c.spaced(Face.SEMIBOLD, SIZE, "UNITY", x, mid, TRACK, text());
        x += c.spacedWidth(Face.SEMIBOLD, SIZE, "UNITY", TRACK) + 4;
        c.spaced(Face.REGULAR, SIZE, "CLIENT", x, mid, TRACK, label());
        if (!clock.get()) return;
        x += c.spacedWidth(Face.REGULAR, SIZE, "CLIENT", TRACK);
        c.rect(x + 5, 4.5f, 0.6f, HEIGHT - 9, 0, Theme.veil(0.22f));
        c.textRight(face(), SIZE, CLOCK.format(LocalTime.now()), width - pad() - 1, mid, text());
    }
}
