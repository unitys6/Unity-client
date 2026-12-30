package unity.modules.player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.gui.Gui;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.setting.BoolSetting;

@ModuleInfo(id = "effects", name = "Effects", category = Category.PLAYER, icon = "flask-conical", description = "Your potion effects with their level and the time they have left.")
public final class Effects extends HudModule {
    private static final float ROW = 15, GAP = 2.5f, SIZE = 8;
    private final BoolSetting replace = add(new BoolSetting("Hide Minecraft's icons", "In the top right corner, which show the same without the time.", true));
    private final BoolSetting warn = add(new BoolSetting("Warn when ending", "The time turns red and pulses for the last ten seconds.", true));
    private final BoolSetting right = add(new BoolSetting("Align right", "For the right side of the screen.", false));
    private final List<MobEffectInstance> list = new ArrayList<>();

    public Effects() {
        super(0, 0.1391f);
    }

    public boolean replaces() {
        return isEnabled() && replace.get();
    }

    @Override
    protected boolean growsDown() {
        return true;
    }

    @Override
    protected boolean ownPanel() {
        return true;
    }

    @Override
    protected boolean hasContent() {
        return !mc.player.getActiveEffects().isEmpty();
    }

    private static String name(MobEffectInstance effect) {
        String name = effect.getEffect().value().getDisplayName().getString();
        return effect.getAmplifier() == 0 ? name : name + " " + roman(effect.getAmplifier() + 1);
    }

    static String roman(int n) {
        if (n > 10) return String.valueOf(n);
        return List.of("I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X").get(n - 1);
    }

    private static String left(MobEffectInstance effect) {
        if (effect.isInfiniteDuration()) return "∞";
        int s = effect.getDuration() / 20;
        return s >= 3600 ? s / 3600 + ":" + String.format("%02d:%02d", s / 60 % 60, s % 60) : s / 60 + ":" + String.format("%02d", s % 60);
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        list.clear();
        list.addAll(mc.player.getActiveEffects());
        if (preview && list.isEmpty()) {
            list.add(new MobEffectInstance(MobEffects.SPEED, 1780, 1));
            list.add(new MobEffectInstance(MobEffects.WATER_BREATHING, 190));
        }
        // The longest first; what's about to run out is at the bottom, where it's noticed.
        list.sort(Comparator.comparingInt((MobEffectInstance e) -> e.isInfiniteDuration() ? Integer.MIN_VALUE : -e.getDuration()));
        width = 0;
        for (MobEffectInstance e : list) width = Math.max(width, row(c, e));
        height = list.size() * (ROW + GAP) - GAP;
    }

    private float nameRoom(Canvas c, MobEffectInstance e) {
        return 13 + c.width(Face.SEMIBOLD, SIZE, name(e)) + pad() * 2;
    }

    private float timeRoom(Canvas c, MobEffectInstance e) {
        return c.width(face(), SIZE, left(e).replaceAll("[0-9]", "0")) + pad() * 2;
    }

    private float row(Canvas c, MobEffectInstance e) {
        return nameRoom(c, e) + 2 + timeRoom(c, e);
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        float y = 0;
        for (MobEffectInstance e : list) {
            float a = nameRoom(c, e), b = timeRoom(c, e), x = right.get() ? width - a - b - 2 : 0;
            if (background.get()) {
                panel(c, x, y, a, ROW);
                panel(c, x + a + 2, y, b, ROW);
            }
            c.sprite(Gui.getMobEffectSprite(e.getEffect()), x + pad() - 1, y + ROW / 2 - 5, 10);
            c.textMid(Face.SEMIBOLD, SIZE, name(e), x + pad() + 12, y + ROW / 2, e.getEffect().value().isBeneficial() ? text() : Theme.mix(text(), 0xFFF2555A, 0.55f));
            boolean ending = warn.get() && e.endsWithin(200);
            int color = label();
            if (ending) color = Theme.mix(0xFFF2555A, text(), 0.5f + 0.5f * (float) Math.sin(System.nanoTime() / 1.6e8));
            else if (e.endsWithin(600)) color = 0xFFF5B83D;
            c.textCentered(face(), SIZE, left(e), x + a + 2 + b / 2, y + ROW / 2, color);
            y += ROW + GAP;
        }
    }
}
