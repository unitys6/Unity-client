package unity.modules.utility;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;
import unity.UnityClient;
import unity.core.NotificationManager;
import unity.core.OwnSounds;
import unity.events.Events;
import unity.events.Events.Found;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.ActionSetting;
import unity.setting.ChoiceSetting;
import unity.setting.NumberSetting;

@ModuleInfo(id = "alert-sounds", name = "Alert Sounds", category = Category.UTILITY, icon = "volume-2", since = "1.9", description = "A sound of its own for everything that's found, so you know what it was without looking. Your own .ogg and .wav files work too: put them into the folder.")
public final class AlertSounds extends Module {
    public static final String USUAL = "As usual", NONE = "No sound";

    private record Tone(SoundEvent sound, float pitch) {}

    private static final Map<String, Tone> TONES = new LinkedHashMap<>();

    static {
        TONES.put("Bell", new Tone(SoundEvents.NOTE_BLOCK_BELL.value(), 1.2f));
        TONES.put("Chime", new Tone(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.4f));
        TONES.put("Pling", new Tone(SoundEvents.NOTE_BLOCK_PLING.value(), 1.6f));
        TONES.put("Bit", new Tone(SoundEvents.NOTE_BLOCK_BIT.value(), 1.3f));
        TONES.put("Amethyst", new Tone(SoundEvents.AMETHYST_BLOCK_RESONATE, 1));
        TONES.put("Orb", new Tone(SoundEvents.EXPERIENCE_ORB_PICKUP, 1));
        TONES.put("Level up", new Tone(SoundEvents.PLAYER_LEVELUP, 1));
        TONES.put("Challenge complete", new Tone(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1));
        TONES.put("Totem", new Tone(SoundEvents.TOTEM_USE, 1));
        TONES.put("Village bell", new Tone(SoundEvents.BELL_BLOCK, 1));
        TONES.put("Anvil", new Tone(SoundEvents.ANVIL_LAND, 1));
        TONES.put("Beacon", new Tone(SoundEvents.BEACON_ACTIVATE, 1.2f));
        TONES.put("Thunder", new Tone(SoundEvents.LIGHTNING_BOLT_THUNDER, 1));
        TONES.put("Dragon", new Tone(SoundEvents.ENDER_DRAGON_GROWL, 1));
        TONES.put("Warden", new Tone(SoundEvents.WARDEN_ROAR, 1));
        TONES.put("Wither", new Tone(SoundEvents.WITHER_SPAWN, 1));
        TONES.put("Cat", new Tone(SoundEvents.CAT_AMBIENT, 1));
        TONES.put("Creeper", new Tone(SoundEvents.CREEPER_PRIMED, 1));
    }

    private final NumberSetting volume = add(new NumberSetting("Volume", "Of all of these.", 100, 5, 200, 5, "%"));
    private final Map<Found.Kind, ChoiceSetting> finds = new EnumMap<>(Found.Kind.class);
    private final Map<NotificationManager.Type, ChoiceSetting> messages = new EnumMap<>(NotificationManager.Type.class);
    private long found;

    public AlertSounds() {
        add(new ActionSetting("Your own sounds", "Opens the folder for .ogg and .wav files. They show up in the lists below right away.", "Folder", AlertSounds::open));
        for (Found.Kind kind : Found.Kind.values()) finds.put(kind, add(choice(kind.label, switch (kind) {
            case BASE -> "When a base is found.";
            case HIDDEN -> "Chests and other things the server hides, seen by their data.";
            case CHANGED -> "When Seed Compare finds what somebody changed.";
            case PLACE -> "Chunks that look like somebody was there.";
            case STAYED -> "When Deep Scan works out where somebody spends their time.";
            case ELYTRA -> "In an item frame of an End ship.";
            case SHIP -> "Before it's known whether there's an elytra.";
            case PEARL -> "One that hangs in a stasis chamber.";
            case SPAWNER -> "When a spawner comes into range.";
            case PLAYER -> "When somebody comes near.";
            case AREA -> "When Player Finder knows where somebody must be.";
            case DEATH -> "When you die.";
            case STOPPED -> "When Auto RTP, Base Hunter and the like stop.";
        }, kind == Found.Kind.PLAYER ? "Village bell" : kind == Found.Kind.ELYTRA ? "Challenge complete" : kind == Found.Kind.BASE ? "Level up" : USUAL)));
        messages.put(NotificationManager.Type.INFO, add(choice("Other messages", "Everything else that's shown in a corner.", USUAL)));
        messages.put(NotificationManager.Type.WARNING, add(choice("Warnings", "Such as few totems left.", USUAL)));
        messages.put(NotificationManager.Type.ERROR, add(choice("Errors", "When something doesn't work.", USUAL)));
        on(Events.Found.class, e -> {
            String tone = finds.get(e.kind()).get();
            // Dying has no message with a sound that could be used instead.
            if (tone.equals(USUAL)) return;
            found = System.nanoTime();
            play(tone);
        });
    }

    private ChoiceSetting choice(String name, String description, String value) {
        return new ChoiceSetting(name, description, value, AlertSounds::options, this::play);
    }

    private static List<String> options() {
        List<String> out = new ArrayList<>(OwnSounds.names());
        out.addAll(0, List.of(USUAL, NONE));
        out.addAll(TONES.keySet());
        return out;
    }

    private static void open() {
        try {
            Files.createDirectories(OwnSounds.folder());
        } catch (IOException e) {
            UnityClient.LOG.warn("Can't make the folder for sounds", e);
        }
        Util.getPlatform().openPath(OwnSounds.folder());
    }

    /** A message is shown. @return whether its usual sound is left out */
    public boolean message(NotificationManager.Type type) {
        if (!isEnabled()) return false;
        // The message about a find that has just been heard.
        if (System.nanoTime() - found < 700_000_000L) return true;
        ChoiceSetting choice = messages.get(type == NotificationManager.Type.SUCCESS ? NotificationManager.Type.INFO : type);
        if (choice.get().equals(USUAL)) return false;
        play(choice.get());
        return true;
    }

    private void play(String tone) {
        if (tone.equals(NONE) || mc.getSoundManager() == null) return;
        float loud = volume.f() / 100 * UnityClient.get().options.volume.f();
        Tone known = TONES.get(tone);
        SoundInstance sound = known != null ? SimpleSoundInstance.forUI(known.sound, known.pitch, loud * 0.6f) : tone.equals(USUAL) ? SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.5f, 0.3f * loud) : OwnSounds.of(tone, loud);
        if (sound != null) mc.getSoundManager().play(sound);
    }
}
