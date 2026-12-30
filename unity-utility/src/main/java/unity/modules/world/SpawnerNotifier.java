package unity.modules.world;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import unity.UnityClient;
import unity.core.*;
import unity.events.Events;
import unity.gui.themes.Theme;
import unity.modules.*;
import unity.modules.Module;
import unity.setting.*;
import unity.utils.ChunkSweep;

@ModuleInfo(id = "spawner-notifier", name = "Spawner Notifier", category = Category.WORLD, icon = "flame", since = "1.6", enabled = true, description = "Says when a spawner turns up in the chunks you've received: the mob, where it is and how far.")
public final class SpawnerNotifier extends Module {
    private static final int TOGETHER = 16;
    private final NumberSetting distance = add(new NumberSetting("Distance", "How far away it looks. What the server hasn't sent can't be found.", 192, 16, 512, 16, " m"));
    private final BoolSetting hidden = add(new BoolSetting("Hidden spawners", "Also those the server listed without sending their block.", true));
    private final BoolSetting trial = add(new BoolSetting("Trial spawners", "Trial chambers have dozens.", false));
    private final BoolSetting chat = add(new BoolSetting("Chat message", "Writes the coordinates in your chat, for you only. Click them to copy.", true));
    private final Set<BlockPos> told = new HashSet<>();
    private final ChunkSweep<SpawnerHighlight.Found> sweep = new ChunkSweep<>(SpawnerHighlight::all);
    private int clock;

    public SpawnerNotifier() {
        on(Events.WorldChange.class, e -> {
            sweep.clear();
            told.clear();
        });
        on(Events.Tick.class, e -> {
            sweep.tick(distance.i());
            if (++clock % 20 == 0) tell();
        });
    }

    /** One message for spawners that stand together. */
    private void tell() {
        Vec3 at = mc.player.position();
        List<SpawnerHighlight.Found> fresh = new ArrayList<>(sweep.all());
        fresh.removeIf(f -> f.trial() && !trial.get() || f.hidden() && !hidden.get() || told.contains(f.pos()) || f.pos().distToCenterSqr(at) > distance.get() * distance.get());
        fresh.sort(Comparator.comparingDouble(f -> f.pos().distToCenterSqr(at)));
        while (!fresh.isEmpty()) {
            SpawnerHighlight.Found first = fresh.getFirst();
            List<SpawnerHighlight.Found> group = fresh.stream().filter(f -> f.pos().closerThan(first.pos(), TOGETHER)).toList();
            // Later ones of a group that was mentioned stay quiet.
            boolean known = told.stream().anyMatch(p -> p.closerThan(first.pos(), TOGETHER));
            group.forEach(f -> told.add(f.pos()));
            fresh.removeAll(group);
            if (known) continue;
            String coords = first.pos().getX() + " " + first.pos().getY() + " " + first.pos().getZ(), title = first.title() + (group.size() > 1 ? " and " + (group.size() - 1) + " more" : "");
            long metres = Math.round(Math.sqrt(first.pos().distToCenterSqr(at)));
            UnityClient.get().notifications.post(NotificationManager.Type.INFO, title, "At " + coords + ", " + metres + " m away");
            UnityClient.get().events.post(new Events.Found(Events.Found.Kind.SPAWNER, title, first.hidden() ? "Hidden by the server" : "", first.pos().getX(), first.pos().getY(), first.pos().getZ()));
            if (chat.get()) CommandManager.say(title + " at ", coords, ", " + metres + " m away" + (first.hidden() ? ", hidden by the server" : ""));
        }
    }

    /** How many have been mentioned in this world. */
    public int told() {
        return told.size();
    }

    @Override
    protected void onDisable() {
        sweep.clear();
        told.clear();
    }
}
