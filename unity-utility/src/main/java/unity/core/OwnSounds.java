package unity.core;

import com.mojang.blaze3d.audio.SoundBuffer;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import javax.sound.sampled.AudioFormat;
import net.minecraft.client.resources.sounds.AbstractSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.JOrbisAudioStream;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Util;
import net.minecraft.util.valueproviders.ConstantFloat;
import org.lwjgl.BufferUtils;
import unity.UnityClient;
import unity.utils.Wave;

/** Sounds from the player's own files, in config/unityutility/sounds. */
public final class OwnSounds {
    /** Sounds under this name come from here instead of from a resource pack. */
    public static final String SPACE = "unityutility-files";
    /** Longer ones would keep half the memory busy. */
    private static final long LARGEST = 24 << 20;
    private static final Map<String, Path> FILES = new ConcurrentHashMap<>();
    private static List<String> names = List.of();
    private static long listed;

    private OwnSounds() {}

    public static Path folder() {
        return UnityClient.get().config.folder.resolve("sounds");
    }

    /** What's in the folder, looked up again every other second. */
    public static List<String> names() {
        long now = System.nanoTime();
        if (listed != 0 && now - listed < 2_000_000_000L) return names;
        listed = now;
        try (Stream<Path> files = Files.isDirectory(folder()) ? Files.list(folder()) : Stream.empty()) {
            names = files.filter(Files::isRegularFile).map(f -> f.getFileName().toString()).filter(OwnSounds::playable).sorted(String.CASE_INSENSITIVE_ORDER).limit(200).toList();
        } catch (IOException e) {
            names = List.of();
        }
        return names;
    }

    /** The folder has changed and is looked at again right away. */
    public static void changed() {
        listed = 0;
    }

    public static boolean playable(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".ogg") || n.endsWith(".wav");
    }

    /** Something to hand to Minecraft's sound engine, or null if there's no such file. */
    public static SoundInstance of(String name, float volume) {
        Path file = folder().resolve(name).normalize();
        if (!file.getParent().equals(folder().normalize()) || !playable(name) || !Files.isRegularFile(file)) return null;
        long time = 0, size = 0;
        try {
            time = Files.getLastModifiedTime(file).toMillis();
            size = Files.size(file);
        } catch (IOException ignored) {
            // Then it can't be read either, which loading it will say.
        }
        // Another name once the file has changed, or the old sound would go on being used.
        String key = Integer.toHexString(name.hashCode()) + "-" + Long.toHexString(time) + "-" + Long.toHexString(size);
        FILES.put(key, file);
        return new Instance(Identifier.fromNamespaceAndPath(SPACE, key), volume);
    }

    private static final class Instance extends AbstractSoundInstance {
        Instance(Identifier id, float volume) {
            super(id, SoundSource.UI, SoundInstance.createUnseededRandom());
            this.volume = volume;
            relative = true;
            attenuation = Attenuation.NONE;
        }

        @Override
        public WeighedSoundEvents resolve(SoundManager manager) {
            sound = new Sound(identifier, ConstantFloat.of(1), ConstantFloat.of(1), 1, Sound.Type.FILE, false, false, 16);
            return new WeighedSoundEvents(identifier, null);
        }
    }

    /** Asked for by the sound engine, under the name it makes of ours. */
    public static CompletableFuture<SoundBuffer> load(Identifier id) {
        String path = id.getPath(), key = path.substring(path.lastIndexOf('/') + 1).replace(".ogg", "");
        return CompletableFuture.supplyAsync(() -> {
            Path file = FILES.get(key);
            try {
                if (file == null) throw new IOException("unknown");
                if (Files.size(file) > LARGEST) throw new IOException("it's larger than 24 MB");
                byte[] bytes = Files.readAllBytes(file);
                if (!file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".wav")) {
                    try (JOrbisAudioStream ogg = new JOrbisAudioStream(new ByteArrayInputStream(bytes))) {
                        ByteBuffer all = ogg.readAll();
                        return new SoundBuffer(all, ogg.getFormat());
                    }
                }
                Wave wave = Wave.read(bytes);
                ByteBuffer all = BufferUtils.createByteBuffer(wave.samples().length * 2);
                for (short s : wave.samples()) all.putShort(s);
                all.flip();
                return new SoundBuffer(all, new AudioFormat(wave.rate(), 16, wave.channels(), true, java.nio.ByteOrder.nativeOrder() == java.nio.ByteOrder.BIG_ENDIAN));
            } catch (IOException | RuntimeException e) {
                String name = file == null ? key : file.getFileName().toString();
                UnityClient.LOG.warn("Can't play {}: {}", name, e.getMessage());
                UnityClient.get().notifications.quietly(NotificationManager.Type.ERROR, "Can't play " + name, e instanceof IOException && e.getMessage() != null ? e.getMessage() : "it isn't a sound file");
                throw new CompletionException(e);
            }
        }, Util.nonCriticalIoPool());
    }
}
