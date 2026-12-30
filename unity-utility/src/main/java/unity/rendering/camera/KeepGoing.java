package unity.rendering.camera;

import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import unity.utils.Keys;

/**
 * What the body goes on doing while Freecam has the keyboard: whatever was held down when the camera left. It only
 * ever stands in for a finger on Minecraft's own keys, so the player moves and mines exactly as with one.
 */
public final class KeepGoing {
    public enum Key {
        FORWARD("W"), BACK("S"), LEFT("A"), RIGHT("D"), JUMP("Jump"), SNEAK("Sneak"), SPRINT("Sprint"), ATTACK("Mine"), USE("Use");

        final String label;

        Key(String label) {
            this.label = label;
        }

        KeyMapping mapping() {
            Minecraft mc = Minecraft.getInstance();
            return switch (this) {
                case FORWARD -> mc.options.keyUp;
                case BACK -> mc.options.keyDown;
                case LEFT -> mc.options.keyLeft;
                case RIGHT -> mc.options.keyRight;
                case JUMP -> mc.options.keyJump;
                case SNEAK -> mc.options.keyShift;
                case SPRINT -> mc.options.keySprint;
                case ATTACK -> mc.options.keyAttack;
                case USE -> mc.options.keyUse;
            };
        }

        boolean mouse() {
            return this == ATTACK || this == USE;
        }
    }

    /** The keys that stay down for the body. */
    private final Set<Key> kept = EnumSet.noneOf(Key.class);
    /** Keys still held from before. They move the body, and the camera only once they've been let go of. */
    private final Set<Key> before = EnumSet.noneOf(Key.class);
    private boolean paused;

    /** The camera leaves. @param keep whether the body goes on with what it was doing, or stands still */
    public void begin(boolean keep) {
        kept.clear();
        before.clear();
        paused = false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !keep) return;
        for (Key k : Key.values()) {
            // A mouse button can also be down without being held: it's set to toggle, or another mod presses it.
            if (Keys.held(k.mapping()) || k.mouse() && k.mapping().isDown()) before.add(k);
        }
        kept.addAll(before);
        // Sprinting by a double tap and sneaking by a switch have no key that's held.
        if (kept.contains(Key.FORWARD) && mc.player.isSprinting()) kept.add(Key.SPRINT);
        if (mc.player.isShiftKeyDown()) kept.add(Key.SNEAK);
    }

    /** The camera is back: whatever isn't really held is let go of. */
    public void end() {
        for (Key k : kept) if (k.mouse() && !Keys.held(k.mapping())) Keys.set(k.mapping(), false);
        kept.clear();
        before.clear();
    }

    /** At the start of a tick, before Minecraft looks at its keys: a mouse button that has just come up is down again in time. */
    public void press() {
        if (kept.isEmpty()) return;
        boolean wait = Minecraft.getInstance().screen instanceof AbstractContainerScreen<?>;
        for (Key k : kept) if (k.mouse() && (!wait || !paused)) Keys.set(k.mapping(), !wait);
        paused = wait;
    }

    /** Whether a key moves the camera: it's held, and not left over from before. */
    boolean flies(Key k) {
        if (Keys.held(k.mapping())) return !before.contains(k);
        before.remove(k);
        return false;
    }

    public boolean keeps(Key k) {
        return !paused && kept.contains(k);
    }

    /** What the body does, or null when it stands still. */
    public Input input() {
        if (paused || kept.isEmpty()) return null;
        return new Input(keeps(Key.FORWARD), keeps(Key.BACK), keeps(Key.LEFT), keeps(Key.RIGHT), keeps(Key.JUMP), keeps(Key.SNEAK), keeps(Key.SPRINT));
    }

    /** The direction of an input, as Minecraft works it out. */
    public static Vec2 direction(Input in) {
        float ahead = in.forward() == in.backward() ? 0 : in.forward() ? 1 : -1, side = in.left() == in.right() ? 0 : in.left() ? 1 : -1;
        return new Vec2(side, ahead).normalized();
    }

    /** "W + Mine", or null when the body stands still. */
    public String words() {
        return kept.isEmpty() ? null : kept.stream().map(k -> k.label).collect(Collectors.joining(" + "));
    }

    /** From -1 to 1, by which of two keys flies the camera. */
    public double axis(Key plus, Key minus) {
        return (flies(plus) ? 1 : 0) - (flies(minus) ? 1 : 0);
    }

    public boolean boosts() {
        return flies(Key.SPRINT);
    }
}
