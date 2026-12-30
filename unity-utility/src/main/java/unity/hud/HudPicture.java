package unity.hud;

import net.minecraft.util.Util;
import unity.UnityClient;
import unity.gui.themes.Theme;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.rendering.pictures.OwnPictures;
import unity.setting.ActionSetting;
import unity.setting.BoolSetting;
import unity.setting.ChoiceSetting;
import unity.setting.NumberSetting;
import unity.setting.Setting;

/** A picture or an animation of the player's own on the HUD. */
public abstract class HudPicture extends HudModule {
    public static final String NONE = "None";

    public final ChoiceSetting file = add(new ChoiceSetting("Picture", "PNG, JPG and GIF files from the folder. You can also drop a file onto Unity's window.", NONE, () -> OwnPictures.orNone(NONE)));
    private final NumberSetting wide = add(new NumberSetting("Width", "How wide it is.", 90, 16, 480, 2, ""));
    private final NumberSetting speed = add(Setting.when(this::moves, new NumberSetting("Speed", "Of the animation. 0 stands still.", 1, 0, 4, 0.1, "x")));
    private final BoolSetting frame = add(new BoolSetting("Frame", "A thin line of light around it.", false));

    protected HudPicture(float x, float y) {
        super(x, y);
        add(new ActionSetting("Your pictures", "Opens the folder they're in.", "Folder", HudPicture::open));
    }

    public static void open() {
        try {
            java.nio.file.Files.createDirectories(OwnPictures.folder());
        } catch (java.io.IOException e) {
            UnityClient.LOG.warn("Can't make the folder for pictures", e);
        }
        Util.getPlatform().openPath(OwnPictures.folder());
    }

    /** Whether nothing has been chosen for it yet. */
    public boolean free() {
        return file.get().equals(NONE);
    }

    private OwnPictures picture() {
        return free() ? null : OwnPictures.get(file.get(), wide.f() * scale.f() * HudRenderer.unit() * 1.01f);
    }

    private boolean moves() {
        if (free() || !isEnabled()) return false;
        OwnPictures p = picture();
        return p.ready() && p.frames() > 1;
    }

    @Override
    protected boolean panelAtFirst() {
        return false;
    }

    @Override
    protected boolean hasContent() {
        OwnPictures p = picture();
        return p != null && p.ready();
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        OwnPictures p = picture();
        float ratio = p == null || !p.ready() ? 1.6f : p.ratio(), around = background.get() ? pad() * 2 : 0;
        width = wide.f() + around;
        height = wide.f() / ratio + around;
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        OwnPictures p = picture();
        float in = background.get() ? pad() : 0, w = width - in * 2, h = height - in * 2;
        if (p == null || !p.ready()) {
            c.rect(in, in, w, h, 5, Theme.veil(0.06f));
            c.stroke(in, in, w, h, 5, 0.5f, Theme.veil(0.2f));
            c.icon("image", width / 2, height / 2 - (w > 70 ? 6 : 0), 14, Theme.text2());
            if (w > 70) c.textCentered(Face.REGULAR, 7.5f, p == null ? "No picture yet" : p.failed() ? "Can't be shown" : "Loading", width / 2, height / 2 + 10, Theme.text2());
            return;
        }
        c.image(p.texture(speed.f()), in, in, w, h, 0, 0, p.width(), p.height(), p.width(), p.height(), -1);
        if (frame.get()) c.stroke(in, in, w, h, 0, 0.75f, accent.argb());
    }
}
