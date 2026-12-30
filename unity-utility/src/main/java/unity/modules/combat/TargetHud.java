package unity.modules.combat;

import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import unity.UnityClient;
import unity.events.Events;
import unity.gui.animations.Anim;
import unity.gui.themes.Theme;
import unity.hud.HudModule;
import unity.modules.Category;
import unity.modules.ModuleInfo;
import unity.modules.player.TotemCounter;
import unity.players.Vital;
import unity.rendering.Canvas;
import unity.rendering.fonts.Face;
import unity.setting.BoolSetting;
import unity.setting.ModeSetting;
import unity.setting.NumberSetting;
import unity.utils.Durability;
import unity.utils.Format;

@ModuleInfo(id = "target-hud", name = "Target HUD", category = Category.COMBAT, icon = "target", description = "Health, distance and gear of whoever you're fighting or looking at, in three layouts.")
public final class TargetHud extends HudModule {
    public enum Layout { CARD, RING, COMPACT }

    public enum Bar { ACCENT, BY_HEALTH }

    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND};
    private static final int GOLD = 0xFFF5B83D;
    private final ModeSetting<Layout> layout = add(new ModeSetting<>("Layout", "A card, their head in a ring of health, or a single line.", Layout.CARD));
    private final ModeSetting<Bar> bar = add(new ModeSetting<>("Health colour", "Your accent until it gets low, or green to red all the way.", Bar.ACCENT));
    private final BoolSetting players = add(new BoolSetting("Players only", "Leaves out mobs and animals.", false));
    private final BoolSetting look = add(new BoolSetting("On sight", "Shows whoever is under your crosshair, not only who you hit.", true));
    private final NumberSetting stay = add(new NumberSetting("Stay for", "Keeps showing the target after you last hit or saw it.", 3, 0.5, 15, 0.5, " s"));
    private final BoolSetting gear = add(new BoolSetting("Gear", "Held items and armour.", true));
    private LivingEntity target, drawn;
    private long until;
    private float shown, trail;

    public TargetHud() {
        super(0.5f, 0.66f);
        on(Events.WorldChange.class, e -> target = drawn = null);
        on(Events.Attack.class, e -> target(e.target() instanceof LivingEntity l ? l : null));
        on(Events.Tick.class, e -> {
            if (look.get() && mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity l) target(l);
            if (target != null && (System.currentTimeMillis() > until || target.isRemoved() || target.level() != mc.level)) target = null;
        });
    }

    private void target(LivingEntity entity) {
        if (entity == null || entity == mc.player || players.get() && !(entity instanceof Player) || entity.isInvisibleTo(mc.player)) return;
        if (entity != target) shown = trail = share(entity);
        target = drawn = entity;
        until = System.currentTimeMillis() + (long) (stay.get() * 1000);
    }

    private static float share(LivingEntity e) {
        return e instanceof Player p && p != mc.player ? Vital.of(p).share() : Math.max(0, Math.min(1, e.getHealth() / Math.max(1, e.getMaxHealth())));
    }

    /** Who's shown at the moment, or null. */
    public LivingEntity target() {
        return target;
    }

    @Override
    protected boolean hasContent() {
        return target != null;
    }

    @Override
    protected boolean fadesOut() {
        return drawn != null;
    }

    @Override
    protected void measure(Canvas c, boolean preview) {
        switch (layout.get()) {
            case CARD -> {
                width = 136 + pad() * 2;
                height = (gear.get() ? 49 : 34) + pad() * 2;
            }
            case RING -> {
                width = 142 + pad() * 2;
                height = 44 + pad() * 2;
            }
            case COMPACT -> {
                width = 128 + pad() * 2;
                height = 15 + pad() * 2;
            }
        }
    }

    @Override
    protected void draw(Canvas c, boolean preview) {
        LivingEntity e = target != null ? target : drawn != null && !preview ? drawn : mc.player;
        shown = Anim.approach(shown, share(e), 14, dt());
        // The pale part shows the damage just done, then catches up.
        trail = Math.max(shown, Anim.approach(trail, shown, 3.5f, dt()));
        switch (layout.get()) {
            case CARD -> card(c, e);
            case RING -> ring(c, e);
            case COMPACT -> compact(c, e);
        }
    }

    private int life() {
        if (bar.get() == Bar.BY_HEALTH) return shown > 0.5f ? Theme.mix(GOLD, 0xFF3DD68C, shown * 2 - 1) : Theme.mix(0xFFF2555A, GOLD, shown * 2);
        return shown > 0.5f ? accent.argb() : Durability.color(shown, accent.argb());
    }

    private void head(Canvas c, LivingEntity e, float x, float y, float size) {
        if (e instanceof Player p) {
            var info = mc.getConnection().getPlayerInfo(p.getUUID());
            c.face((info == null ? DefaultPlayerSkin.get(p.getUUID()) : info.getSkin()).body().texturePath(), x, y, size);
            // A flash of red when they've just been hurt.
            if (e.hurtTime > 0) c.rect(x, y, size, size, 0, Theme.alpha(0xF2555A, Math.min(150, e.hurtTime * 16)));
        } else {
            c.rect(x, y, size, size, size * 0.16f, Theme.veil(0.08f));
            c.moon(x + size / 2, y + size / 2, size * 0.27f, 0.45f, accent.argb());
        }
    }

    private String hearts(LivingEntity e) {
        return e instanceof Player p && p != mc.player && Vital.of(p).guess() ? Vital.of(p).text() : Format.number(e.getHealth() + e.getAbsorptionAmount(), 1);
    }

    private String details(LivingEntity e) {
        String text = Format.number(e.distanceTo(mc.player), 1) + " m";
        if (e.getArmorValue() > 0) text += "   armour " + e.getArmorValue();
        if (e instanceof Player p) {
            int pops = UnityClient.get().modules.get(TotemCounter.class).pops(p);
            if (pops > 0) text += "   pops " + pops;
        }
        return text;
    }

    private void bar(Canvas c, LivingEntity e, float x, float y, float w, float h) {
        int life = life();
        c.rect(x, y, w, h, h / 2, Theme.veil(0.1f));
        c.rect(x, y, w * trail, h, h / 2, Theme.veil(0.4f));
        if (shown > 0.01f) {
            c.shadow(x, y, w * shown, h, h / 2, 4, Theme.fade(life, 0.5f));
            c.gradientH(x, y, w * shown, h, h / 2, life, Theme.mix(life, 0xFFFFFFFF, 0.25f));
        }
        if (e.getAbsorptionAmount() > 0) c.rect(x, y + h + 1.2f, w * Math.min(1, e.getAbsorptionAmount() / 20), 1.5f, 0.75f, GOLD);
    }

    private void gear(Canvas c, LivingEntity e, float x, float y, float pitch, float size) {
        for (int i = 0; i < SLOTS.length; i++) {
            ItemStack stack = e.getItemBySlot(SLOTS[i]);
            c.rect(x + i * pitch, y, size + 2, size + 2, 3, Theme.veil(0.05f));
            if (!stack.isEmpty()) c.item(stack, x + i * pitch + 1, y + 1, size, true);
        }
    }

    private void card(Canvas c, LivingEntity e) {
        float x = pad(), y = pad(), left = x + 38, w = width - pad() - left;
        head(c, e, x, y, 32);
        c.stroke(x - 0.8f, y - 0.8f, 33.6f, 33.6f, 2, 0.8f, Theme.veil(0.22f));
        c.textRight(face(), 9, hearts(e), width - pad(), y + 5.5f, life());
        c.textMid(Face.SEMIBOLD, 9.2f, c.fit(Face.SEMIBOLD, 9.2f, e.getDisplayName().getString(), w - c.width(face(), 9, hearts(e)) - 5), left, y + 5.5f, text());
        bar(c, e, left, y + 14.5f, w, 4.5f);
        c.textMid(Face.REGULAR, 7.5f, details(e), left, y + 27.5f, label());
        if (gear.get()) gear(c, e, x, y + 36, 16.4f, 11.5f);
    }

    private void ring(Canvas c, LivingEntity e) {
        float r = 22, cx = pad() + r, cy = height / 2, left = cx + r + 7;
        c.ring(cx, cy, r, 3, Theme.veil(0.1f));
        if (trail > 0.01f) c.arc(cx, cy, r, 3, 0, Math.min(0.9999f, trail), Theme.veil(0.4f));
        if (shown > 0.01f) {
            c.glow(cx, cy, r * 1.35f, Theme.fade(life(), 0.25f));
            c.arc(cx, cy, r, 3, 0, Math.min(0.9999f, shown), life());
        }
        head(c, e, cx - 12.5f, cy - 12.5f, 25);
        float w = width - pad() - left;
        c.textMid(Face.SEMIBOLD, 9.2f, c.fit(Face.SEMIBOLD, 9.2f, e.getDisplayName().getString(), w), left, cy - 14, text());
        float wide = c.textMid(face(), 8.5f, hearts(e), left, cy - 2.5f, life());
        c.textMid(Face.REGULAR, 7.2f, c.fit(Face.REGULAR, 7.2f, details(e), w - wide - 5), left + wide + 5, cy - 2.2f, label());
        if (gear.get()) gear(c, e, left, cy + 6, 14.6f, 10.5f);
    }

    private void compact(Canvas c, LivingEntity e) {
        float x = pad(), mid = height / 2;
        head(c, e, x, mid - 7.5f, 15);
        String hearts = hearts(e);
        c.textRight(face(), 8.5f, hearts, width - pad(), mid - 3.5f, life());
        c.textMid(Face.SEMIBOLD, 8.5f, c.fit(Face.SEMIBOLD, 8.5f, e.getDisplayName().getString(), width - pad() * 2 - 26 - c.width(face(), 8.5f, hearts)), x + 20, mid - 3.5f, text());
        bar(c, e, x + 20, mid + 3.5f, width - pad() * 2 - 20, 3);
    }

    @Override
    protected void onDisable() {
        target = drawn = null;
    }
}
