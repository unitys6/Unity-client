package unity.core;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import unity.UnityClient;
import unity.modules.Module;

/**
 * Typed events. Posting walks a plain array, so an event nobody listens to costs one map lookup.
 * Subscribing copies that array, so it's safe from any thread and while posting. Packet events are
 * posted on the network thread; everything else on the client thread.
 *
 * <p>A listener that throws is contained: its module is switched off rather than crashing the game.
 */
public final class EventManager {
    @FunctionalInterface
    public interface Listener<E> {
        void on(E event);
    }

    private record Entry<E>(Listener<E> listener, Module owner) {}

    private static final Entry<?>[] NONE = new Entry[0];
    private final Map<Class<?>, Entry<?>[]> listeners = new ConcurrentHashMap<>();

    /** Listens for good (client systems). */
    public <E> void on(Class<E> type, Listener<E> listener) {
        on(type, listener, null);
    }

    public <E> void on(Class<E> type, Listener<E> listener, Module owner) {
        listeners.merge(type, new Entry<?>[] {new Entry<>(listener, owner)}, (old, added) -> {
            Entry<?>[] all = Arrays.copyOf(old, old.length + 1);
            all[old.length] = added[0];
            return all;
        });
    }

    public void off(Class<?> type, Listener<?> listener) {
        listeners.computeIfPresent(type, (t, all) -> Arrays.stream(all).filter(e -> e.listener != listener).toArray(Entry<?>[]::new));
    }

    /** How many listeners there are in all, to check that modules clean up. */
    public int size() {
        return listeners.values().stream().mapToInt(all -> all.length).sum();
    }

    public boolean hasListeners(Class<?> type) {
        return listeners.getOrDefault(type, NONE).length > 0;
    }

    @SuppressWarnings("unchecked")
    public <E> E post(E event) {
        for (Entry<?> entry : listeners.getOrDefault(event.getClass(), NONE)) {
            try {
                ((Entry<E>) entry).listener.on(event);
            } catch (Exception | LinkageError error) {
                if (entry.owner != null) entry.owner.fail(error);
                else UnityClient.LOG.error("A listener for {} failed", event.getClass().getSimpleName(), error);
            }
        }
        return event;
    }
}
