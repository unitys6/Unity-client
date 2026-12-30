package unity.modules.render;

import net.minecraft.world.phys.HitResult;
import unity.UnityClient;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.gui.animations.Anim;
import unity.gui.themes.Theme;
import unity.rendering.Canvas;
import unity.setting.BoolSetting;
import unity.setting.ColorSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.setting.PixelsSetting;
import unity.setting.Setting;

@ModuleInfo(id = "crosshair", name = "Custom Crosshair", category = Category.RENDER, icon = "crosshair", description = "Replaces Minecraft's crosshair with your own.")
public final class Crosshair extends Module {
    public enum Shape { CROSS, TEE, CIRCLE, DOT, CHEVRON, MOON, STAR_OF_DAVID, DRAWN, HALO }

    private final ModeSetting<Shape> shape = add(new ModeSetting<>("Shape", "Halo refills as your attack recharges. A full ring means full strength.", Shape.CROSS));
    private final PixelsSetting picture = add(Setting.when(() -> shape.get() == Shape.DRAWN, new PixelsSetting("Drawing", "Draw with the left button, rub out with the right one. The middle square is where you aim.", 17,
        ".##...##.", "####.####", "#########", "#########", ".#######.", "..#####..", "...###...", "....#....")));
    private final ColorSetting color = add(new ColorSetting("Colour", "Of the crosshair.", 0xFFF1F5FC));
    private final BoolSetting highlight = add(new BoolSetting("Colour on target", "Changes colour while an entity is in reach.", true));
    private final ColorSetting targetColor = add(Setting.when(highlight::get, ColorSetting.accent("Target colour", "Used while an entity is in reach.", 0xFF)));
    private final NumberSetting size = add(new NumberSetting("Size", "Length of the arms, or the radius.", 4, 1, 16, 0.5, ""));
    private final NumberSetting thickness = add(Setting.when(() -> shape.get() != Shape.DRAWN, new NumberSetting("Thickness", "Of the lines.", 1, 0.5, 5, 0.25, "")));
    private final NumberSetting spin = add(Setting.when(() -> shape.get() == Shape.STAR_OF_DAVID, new NumberSetting("Spin", "How fast it turns, in degrees a second.", 0, -360, 360, 15, "°/s")));
    private final NumberSetting gap = add(Setting.when(() -> shape.get() == Shape.CROSS || shape.get() == Shape.TEE, new NumberSetting("Gap", "Space around the centre.", 2.5, 0, 12, 0.5, "")));
    private final BoolSetting dot = add(Setting.when(() -> shape.get() != Shape.DOT && shape.get() != Shape.DRAWN, new BoolSetting("Centre dot", "Marks the exact middle.", false)));
    private final BoolSetting outline = add(new BoolSetting("Outline", "A dark edge, for bright backgrounds.", true));
    private final BoolSetting dynamic = add(new BoolSetting("Dynamic", "Opens up as you move and closes as your attack recharges.", true));
    private final BoolSetting thirdPerson = add(new BoolSetting("In third person", "Also shows it when you can see yourself.", false));
    private float spread, target, turn, charge;
    private long last;

    public Crosshair() {
        on(Events.HudRender.class, e -> {
            if ((!mc.options.getCameraType().isFirstPerson() || UnityClient.get().camera.besideYou()) && !thirdPerson.get() || mc.player.isSpectator() || mc.screen != null) return;
            long now = System.nanoTime();
            float dt = Math.min(0.1f, (now - last) / 1e9f);
            last = now;
            turn = (turn + spin.f() * dt) % 360;
            charge = mc.player.getAttackStrengthScale(0.5f);
            float speed = (float) mc.player.getDeltaMovement().horizontalDistance();
            float wanted = dynamic.get() ? Math.min(6, speed * 14 + (mc.player.onGround() ? 0 : 1.5f)) + (1 - mc.player.getAttackStrengthScale(0)) * 3 : 0;
            spread = Anim.approach(spread, wanted, 16, dt);
            target = Anim.approach(target, highlight.get() && mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.ENTITY ? 1 : 0, 18, dt);
            // Aligned to whole pixels, or a thin crosshair smears over two.
            float px = e.canvas().pixel(), cx = Math.round(e.width() / 2 / px) * px, cy = Math.round(e.height() / 2 / px) * px;
            if (outline.get()) draw(e.canvas(), cx, cy, 0.6f, Theme.fade(0xB0000000, (color.argb() >>> 24) / 255f));
            draw(e.canvas(), cx, cy, 0, Theme.mix(color.argb(), targetColor.argb(), target));
        });
    }

    private void draw(Canvas c, float x, float y, float grow, int paint) {
        float t = thickness.f(), s = size.f(), g = gap.f() + spread;
        switch (shape.get()) {
            case CROSS, TEE -> {
                bar(c, x - g - s, y - t / 2, s, t, grow, paint);
                bar(c, x + g, y - t / 2, s, t, grow, paint);
                bar(c, x - t / 2, y + g, t, s, grow, paint);
                if (shape.get() == Shape.CROSS) bar(c, x - t / 2, y - g - s, t, s, grow, paint);
            }
            case HALO -> {
                // A fixed radius keeps the missing arc readable while moving.
                if (grow > 0) c.ring(x, y, s + grow, t + grow * 2, paint);
                else {
                    int tint = Theme.mix(0xFFFF95BD, paint, target);
                    if (charge < 1) c.ring(x, y, s, t, Theme.fade(tint, 0.22f));
                    c.arc(x, y, s, t, 0, charge, tint);
                    paint = tint;
                }
                if (!dot.get()) c.circle(x, y, 0.65f + grow, paint);
            }
            case CIRCLE -> c.ring(x, y, s + spread + t / 2 + grow, t + grow * 2, paint);
            case DOT -> c.circle(x, y, s / 2 + grow, paint);
            case CHEVRON -> {
                c.line(x - s, y + s + spread, x, y + spread * 0.5f, t + grow * 2, paint);
                c.line(x + s, y + s + spread, x, y + spread * 0.5f, t + grow * 2, paint);
            }
            case STAR_OF_DAVID -> {
                // Two triangles, one on its head, with thin lines so that you still see what's behind.
                float r = s * 1.5f + 1 + spread * 0.6f;
                for (int i = 0; i < 6; i++) {
                    double a = Math.toRadians(turn + i * 60 - 90), b = a + Math.PI * 2 / 3;
                    c.line(x + (float) Math.cos(a) * r, y + (float) Math.sin(a) * r, x + (float) Math.cos(b) * r, y + (float) Math.sin(b) * r, t + grow * 2, paint);
                }
            }
            case DRAWN -> {
                // Whole pixels for each square, or some would come out wider than others.
                float px = c.pixel(), each = Math.max(1, Math.round(s / 4 / px)) * px;
                float left = x - picture.size / 2f * each, top = y - picture.size / 2f * each;
                left = Math.round(left / px) * px;
                top = Math.round(top / px) * px;
                for (int row = 0; row < picture.size; row++) for (int from = 0; from < picture.size; from++) {
                    if (!picture.at(from, row)) continue;
                    int to = from;
                    while (picture.at(to + 1, row)) to++;
                    bar(c, left + from * each, top + row * each, (to - from + 1) * each, each, grow, paint);
                    from = to;
                }
            }
            case MOON -> {
                if (grow == 0) c.moon(x, y, s + 1 + spread * 0.5f, 0.1f, paint);
            }
        }
        if (dot.get() && shape.get() != Shape.DOT && shape.get() != Shape.DRAWN) c.circle(x, y, Math.max(0.75f, t * 0.6f) + grow, paint);
    }

    private static void bar(Canvas c, float x, float y, float w, float h, float grow, int paint) {
        c.rect(x - grow, y - grow, w + grow * 2, h + grow * 2, 0, paint);
    }
}
