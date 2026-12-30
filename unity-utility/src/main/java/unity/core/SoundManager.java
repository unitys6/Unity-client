package unity.core;

import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import unity.UnityClient;
import unity.modules.utility.AlertSounds;

/** Unity's own sounds, built from Minecraft's: soft, short, and each kind can be switched off. */
public final class SoundManager {
    private static void play(SoundEvent sound, float pitch, float volume) {
        float level = UnityClient.get().options.volume.f() * volume;
        if (level > 0 && UnityClient.mc().getSoundManager() != null) UnityClient.mc().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, level));
    }

    private static boolean click(boolean up) {
        if (!UnityClient.get().options.clicks.get()) return false;
        play(SoundEvents.UI_BUTTON_CLICK.value(), up ? 1.85f : 1.35f, 0.32f);
        return true;
    }

    public void page() {
        if (UnityClient.get().options.menuSounds.get()) click(true);
    }

    public void toggle(boolean on) {
        if (UnityClient.get().options.toggleSounds.get() && !click(on)) play(SoundEvents.AMETHYST_BLOCK_HIT, on ? 1.5f : 1.0f, 0.9f);
    }

    public void open() {
        if (UnityClient.get().options.menuSounds.get() && !click(true)) play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.6f, 0.5f);
    }

    public void close() {
        if (UnityClient.get().options.menuSounds.get() && !click(false)) play(SoundEvents.AMETHYST_BLOCK_CHIME, 1.1f, 0.4f);
    }

    public void notification(NotificationManager.Type type) {
        if (!UnityClient.get().options.notificationSound.get()) return;
        // A moment later: when something's found, its own sound may come after the message.
        UnityClient.mc().schedule(() -> {
            if (!UnityClient.get().modules.get(AlertSounds.class).message(type)) usual(type);
        });
    }

    private static void usual(NotificationManager.Type type) {
        switch (type) {
            case ERROR -> play(SoundEvents.NOTE_BLOCK_BASS.value(), 0.8f, 0.6f);
            case WARNING -> play(SoundEvents.NOTE_BLOCK_BELL.value(), 0.9f, 0.4f);
            default -> play(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.5f, 0.3f);
        }
    }

    public void waypoint() {
        if (UnityClient.get().options.waypointSounds.get()) play(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.4f, 0.4f);
    }
}
