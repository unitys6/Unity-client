package unity.gui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import unity.UnityClient;
import unity.builder.DesignReader;
import unity.builder.Library;
import unity.gui.clickgui.UnityScreen;
import unity.modules.player.BaseBuilder;
import unity.core.NotificationManager.Type;
import unity.core.OwnSounds;
import unity.hud.HudModule;
import unity.hud.HudPicture;
import unity.rendering.pictures.OwnPictures;

/** Files dropped onto one of Unity's windows: pictures go onto the HUD, sounds into the list of sounds, schematics to the Builder page, configs to theirs. */
public final class Drops {
    private static final long LARGEST = 48L << 20;

    private Drops() {}

    public static void take(List<Path> files) {
        UnityClient.get().workers.io(() -> {
            List<String> pictures = new ArrayList<>(), sounds = new ArrayList<>(), designs = new ArrayList<>();
            Map<String, String> configs = new LinkedHashMap<>();
            String wrong = null;
            for (Path f : files) {
                String name = f.getFileName() == null ? "" : f.getFileName().toString();
                if (name.toLowerCase(Locale.ROOT).endsWith(".json") && Files.isRegularFile(f)) {
                    try {
                        if (Files.size(f) < 4 << 20) configs.put(name.substring(0, name.length() - 5), Files.readString(f));
                    } catch (IOException e) {
                        wrong = name + " couldn't be read";
                    }
                    continue;
                }
                boolean picture = OwnPictures.usable(name), design = DesignReader.readable(name);
                if (!Files.isRegularFile(f) || !picture && !design && !OwnSounds.playable(name)) {
                    wrong = name.endsWith(".schematic") ? "That's the old schematic format. Save it as .litematic or .schem" : "Pictures (PNG, JPG, GIF), sounds (OGG, WAV), schematics (.litematic, .schem, .nbt) and Unity configs (.json) work";
                    continue;
                }
                try {
                    if (Files.size(f) > LARGEST) {
                        wrong = name + " is larger than 48 MB";
                        continue;
                    }
                    (design ? designs : picture ? pictures : sounds).add(copy(f, design ? Library.folder() : picture ? OwnPictures.folder() : OwnSounds.folder(), name));
                } catch (IOException e) {
                    UnityClient.LOG.warn("Can't copy {}", name, e);
                    wrong = name + " couldn't be copied";
                }
            }
            String problem = wrong;
            UnityClient.mc().execute(() -> {
                done(pictures, sounds, designs, problem);
                if (!configs.isEmpty()) configs(configs);
            });
        });
    }

    /** @return the name it has there: another one if there's a different file with its name */
    static String copy(Path from, Path folder, String name) throws IOException {
        Files.createDirectories(folder);
        int dot = name.lastIndexOf('.');
        String as = name;
        for (int i = 2; Files.exists(folder.resolve(as)); i++) {
            if (Files.mismatch(from, folder.resolve(as)) < 0) return as;
            as = name.substring(0, dot) + " " + i + name.substring(dot);
        }
        Files.copy(from, folder.resolve(as));
        return as;
    }

    private static void configs(Map<String, String> files) {
        var notes = UnityClient.get().notifications;
        var store = UnityClient.get().config.configs;
        int added = 0;
        for (var e : files.entrySet()) {
            String name = store.free(e.getKey()), problem = store.add(name, e.getValue());
            if (problem == null) added++;
            else notes.post(Type.WARNING, e.getKey() + ".json", problem);
        }
        if (added == 0) return;
        UnityScreen.open("configs");
        notes.post(Type.SUCCESS, added == 1 ? "Config added" : added + " configs added", "Press Load to use it");
    }

    private static void done(List<String> pictures, List<String> sounds, List<String> designs, String problem) {
        var notes = UnityClient.get().notifications;
        OwnPictures.changed();
        OwnSounds.changed();
        Library.changed();
        if (!designs.isEmpty()) {
            UnityClient.get().modules.get(BaseBuilder.class).choose(designs.getLast());
            UnityScreen.open("builder");
            notes.post(Type.SUCCESS, designs.size() == 1 ? "Schematic added" : designs.size() + " schematics added", "Choose where it goes and press Start");
        }
        int shown = 0;
        for (String name : pictures) {
            for (HudModule m : UnityClient.get().modules.hud()) {
                if (!(m instanceof HudPicture p) || !p.free()) continue;
                p.file.set(name);
                if (!p.isEnabled()) p.setEnabled(true);
                shown++;
                break;
            }
        }
        UnityClient.get().config.markDirty();
        if (shown > 0) notes.post(Type.SUCCESS, shown == 1 ? "It's on your HUD" : shown + " pictures are on your HUD", shown == 1 ? "Move it and make it larger in the HUD editor" : "Move them and make them larger in the HUD editor");
        else if (!pictures.isEmpty()) notes.post(Type.INFO, "Picture added", "All three places are taken: choose it in one of the Picture modules");
        if (!sounds.isEmpty()) notes.post(Type.SUCCESS, sounds.size() == 1 ? sounds.getFirst() + " added" : sounds.size() + " sounds added", "Choose it in Alert Sounds");
        if (problem != null) notes.post(Type.WARNING, "That didn't work", problem);
    }
}
