package unity.core;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import org.lwjgl.glfw.GLFW;
import unity.UnityClient;
import unity.events.Events;
import unity.gui.clickgui.UnityScreen;
import unity.modules.Module;
import unity.modules.diagnostics.PacketSense;
import unity.modules.exploration.AutoRtp;
import unity.modules.exploration.BaseHunter;
import unity.modules.exploration.DeepScan;
import unity.modules.exploration.DigDown;
import unity.modules.exploration.PlayerFinder;
import unity.modules.exploration.Radar;
import unity.modules.exploration.TrailFollower;
import unity.modules.exploration.UndergroundMap;
import unity.modules.movement.AutoFly;
import unity.modules.render.Arrows;
import unity.modules.render.BaseBlocks;
import unity.modules.render.StorageEsp;
import unity.modules.render.BlockEsp;
import unity.modules.render.Freecam;
import unity.modules.render.Freelook;
import unity.modules.render.Zoom;
import unity.modules.world.BlockEntityDebug;
import unity.modules.world.CaveMapper;
import unity.modules.world.ChunkSleuth;
import unity.modules.world.HoleEsp;
import unity.modules.world.LightDebug;
import unity.modules.world.LookDown;
import unity.modules.world.NetheriteFinder;
import unity.modules.world.NewChunks;
import unity.modules.world.OreWatch;
import unity.modules.world.SeedCompare;
import unity.modules.world.TerrainAnomalies;
import unity.modules.world.WorldFinds;
import unity.networking.ServerClock;
import unity.networking.sense.PacketIntel;
import unity.players.LocatorBar;
import unity.players.PlayerIntel;
import unity.players.Wounds;
import unity.rendering.Snapshot;
import unity.rendering.WorldCanvas;
import unity.rendering.camera.CameraRig;
import unity.rendering.pictures.OwnPictures;
import unity.rendering.wear.WearLayer;
import unity.travel.Travel;
import unity.utils.Clicks;
import unity.utils.MapMarks;
import unity.utils.Speedometer;
import unity.world.Landings;
import unity.world.NotBases;
import unity.world.WorldIntel;
import unity.world.predictions.PredictionEngine;
import unity.world.underground.UndergroundIntel;
import unity.world.waypoints.WaypointManager;

/** Owns every system and connects them to Fabric. Created once, at start-up. */
public final class ClientManager {
    public final EventManager events = new EventManager();
    public final Workers workers = new Workers();
    public final ClientOptions options = new ClientOptions();
    public final Layout layout = new Layout();
    public final SoundManager sounds = new SoundManager();
    public final NotificationManager notifications = new NotificationManager();
    public final KeybindManager keybinds = new KeybindManager();
    public final ConfigManager config = new ConfigManager();
    public final ModuleManager modules = new ModuleManager();
    public final CommandManager commands = new CommandManager();
    public final Session session = new Session();
    public final ServerClock clock = new ServerClock();
    public final Speedometer speed = new Speedometer();
    public final WorldIntel world = new WorldIntel();
    public final PlayerIntel players = new PlayerIntel();
    public final LocatorBar locator = new LocatorBar();
    public final MapMarks marks = new MapMarks();
    public final UndergroundIntel underground = new UndergroundIntel();
    public final PredictionEngine predictions = new PredictionEngine();
    public final PacketIntel packets = new PacketIntel();
    public final CameraRig camera = new CameraRig();
    public final WaypointManager waypoints = new WaypointManager();
    public final Landings landings = new Landings();
    public final NotBases notBases = new NotBases();
    private ClientLevel lastLevel;
    private LocalPlayer lastBody;
    private boolean started;

    public void start() {
        modules.discover();
        modules.get(ChunkSleuth.class).connect(world);
        modules.get(Radar.class).connect(world, marks);
        for (Class<? extends Module> user : List.of(OreWatch.class, CaveMapper.class, TerrainAnomalies.class, WorldFinds.class, NetheriteFinder.class, LightDebug.class, NewChunks.class, BlockEntityDebug.class)) world.user(modules.get(user)::isEnabled);
        modules.get(DeepScan.class).connect(players, underground, world, predictions);
        modules.get(UndergroundMap.class).connect(underground, world, marks);
        modules.get(LightDebug.class).connect(underground);
        Travel.get().start(events);
        modules.get(AutoRtp.class).connect(underground, world);
        modules.get(PlayerFinder.class).connect(underground);
        modules.get(BaseHunter.class).connect(underground, world);
        modules.get(AutoFly.class).connect(underground, world);
        modules.get(HoleEsp.class).connect(world);
        modules.get(NetheriteFinder.class).connect(world);
        modules.get(unity.modules.world.BaseDebug.class).connect(world);
        modules.get(BlockEsp.class).connect(world);
        modules.get(BaseBlocks.class).connect(world);
        modules.get(StorageEsp.class).connect(world);
        modules.get(Arrows.class).connect(world);
        modules.get(DigDown.class).connect(underground, world);
        modules.get(TrailFollower.class).connect(underground, world);
        modules.get(SeedCompare.class).connect(world);
        modules.get(LookDown.class).connect(world, underground);
        modules.get(PacketSense.class).connect(packets);
        camera.connect(modules.get(Freecam.class), modules.get(Freelook.class), modules.get(Zoom.class));
        // First: the others file their data under the session's world.
        session.start(events);
        clock.start(events);
        speed.start(events);
        Clicks.start(events);
        Wounds.get().start(events);
        world.start(events);
        locator.start(events);
        marks.start(events);
        players.start(events);
        underground.start(events, world);
        predictions.start(events, players, world, underground);
        packets.start(events);
        camera.start(events);
        waypoints.start(events);
        Snapshot.start(events);
        config.loadAll();
        commands.registerAll();

        // Donut Util, from the same author, opens on Right Shift: step aside when it's installed too.
        boolean donut = FabricLoader.getInstance().isModLoaded("donututil");
        KeyMapping open = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.unityutility.open", InputConstants.Type.KEYSYM,
            donut ? GLFW.GLFW_KEY_RIGHT_CONTROL : GLFW.GLFW_KEY_RIGHT_SHIFT, KeyMapping.Category.register(UnityClient.id("main"))));

        ClientTickEvents.START_CLIENT_TICK.register(mc -> camera.body().press());
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (open.consumeClick()) if (mc.screen == null) mc.setScreen(new UnityScreen());
            tick(mc);
        });
        ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> events.post(new Events.ChunkLoad(chunk)));
        ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> events.post(new Events.ChunkUnload(chunk)));
        WorldRenderEvents.END_MAIN.register(context -> renderWorld());
        WearLayer.register();
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> stop());
        started = true;
        UnityClient.LOG.info("Unity Client is ready");
    }

    public boolean started() {
        return started;
    }

    private void tick(Minecraft mc) {
        if (mc.level != lastLevel) {
            lastLevel = mc.level;
            events.post(new Events.WorldChange(mc.level));
        }
        if (mc.player != lastBody) {
            lastBody = mc.player;
            if (lastBody != null) events.post(new Events.NewBody());
        }
        if (mc.level != null && mc.player != null) events.post(new Events.Tick());
        config.tick();
        OwnPictures.tick();
    }

    private void renderWorld() {
        Minecraft mc = UnityClient.mc();
        if (mc.level == null || mc.player == null || !events.hasListeners(Events.WorldRender.class)) return;
        WorldCanvas canvas = WorldCanvas.get();
        canvas.begin(mc.gameRenderer.getMainCamera());
        events.post(new Events.WorldRender(canvas, mc.getDeltaTracker().getGameTimeDeltaPartialTick(true)));
        canvas.end();
    }

    private void stop() {
        config.save(true);
        players.save(true);
        waypoints.save(true);
        underground.save(true);
        world.close();
        workers.close();
    }
}
