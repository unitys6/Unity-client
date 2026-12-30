package unity.modules;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.Minecraft;
import unity.UnityClient;
import unity.core.EventManager;
import unity.core.Keybind;
import unity.core.NotificationManager;
import unity.setting.Setting;

/**
 * One feature. Subclasses carry {@link ModuleInfo}, declare settings with {@link #add} and listen with
 * {@link #on}; listeners only exist while the module is on, so a module that's off costs nothing.
 */
public abstract class Module {
    /** What counts as new: everything since the last version most players have had. */
    private static final java.util.Set<String> NEW = java.util.Set.of("2.4", "2.5", "2.6");
    protected static final Minecraft mc = Minecraft.getInstance();

    private record Subscription<E>(Class<E> type, EventManager.Listener<E> listener) {
        void open(EventManager events, Module owner) {
            events.on(type, listener, owner);
        }
    }

    public final String id;
    public final String name;
    public final String description;
    public final String icon;
    public final Category category;
    public final boolean enabledByDefault;
    /** The version it came with, such as 1.6, or nothing. */
    public final String since;
    /** Whether it came with this version. */
    public final boolean fresh;
    public final Keybind bind = new Keybind();
    /** Whether it has left the menu, see {@link ModuleInfo#shelved}. */
    public final boolean shelved;
    private final List<Setting<?>> settings = new ArrayList<>();
    private final List<Subscription<?>> subscriptions = new ArrayList<>();
    private boolean enabled;

    protected Module() {
        ModuleInfo info = getClass().getAnnotation(ModuleInfo.class);
        if (info == null) throw new IllegalStateException(getClass() + " has no @ModuleInfo");
        id = info.id();
        name = info.name();
        description = info.description();
        icon = info.icon();
        category = info.category();
        enabledByDefault = info.enabled();
        since = info.since();
        shelved = info.shelved();
        fresh = NEW.contains(info.since());
    }

    protected final <S extends Setting<?>> S add(S setting) {
        for (Setting<?> other : settings) {
            if (other.id.equals(setting.id)) throw new IllegalStateException(id + " has two settings called " + setting.id);
        }
        settings.add(setting);
        return setting;
    }

    protected final <E> void on(Class<E> type, EventManager.Listener<E> listener) {
        subscriptions.add(new Subscription<>(type, listener));
    }

    public final List<Setting<?>> settings() {
        return Collections.unmodifiableList(settings);
    }

    public final boolean isEnabled() {
        return enabled;
    }

    /** Turns the module on or off without any feedback (loading a profile, for instance). */
    public final void setEnabled(boolean on) {
        if (on == enabled) return;
        enabled = on;
        EventManager events = UnityClient.get().events;
        if (on) for (Subscription<?> s : subscriptions) s.open(events, this);
        else for (Subscription<?> s : subscriptions) events.off(s.type, s.listener);
        try {
            if (on) onEnable();
            else onDisable();
        } catch (RuntimeException error) {
            if (on) fail(error);
            else UnityClient.LOG.error("{} didn't switch off cleanly", name, error);
        }
        UnityClient.get().config.markDirty();
    }

    /** What a key, a click or a command does: switches it, with sound and (if wanted) a notification. */
    public final void toggle() {
        setEnabled(!enabled);
        UnityClient.get().sounds.toggle(enabled);
        UnityClient.get().modules.toggled(this);
    }

    /** Switches the module off after an error, and says so. */
    public final void fail(Throwable error) {
        UnityClient.LOG.error("{} failed and was switched off", name, error);
        mc.execute(() -> {
            setEnabled(false);
            UnityClient.get().notifications.post(NotificationManager.Type.ERROR, name + " switched off", "It ran into an error. The log has the details.");
        });
    }

    public final void resetSettings() {
        for (Setting<?> setting : settings) setting.reset();
        UnityClient.get().config.markDirty();
    }

    protected void onEnable() {}

    protected void onDisable() {}

    /** A short live value for the active-modules list, or null. */
    public String status() {
        return null;
    }
}
