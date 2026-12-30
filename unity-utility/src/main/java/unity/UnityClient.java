package unity;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import unity.core.ClientManager;

/** Fabric entry point. Everything else hangs off {@link ClientManager}. */
public final class UnityClient implements ClientModInitializer {
    public static final String ID = "unityutility";
    public static final Logger LOG = LoggerFactory.getLogger("Unity Client");
    private static final String VERSION = FabricLoader.getInstance().getModContainer(ID).map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("dev");
    private static ClientManager client;

    @Override
    public void onInitializeClient() {
        client = new ClientManager();
        client.start();
    }

    public static ClientManager get() {
        return client;
    }

    /** Whether start-up has finished: mixins can run before it has. */
    public static boolean ready() {
        return client != null && client.started();
    }

    public static String version() {
        return VERSION;
    }

    public static Minecraft mc() {
        return Minecraft.getInstance();
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(ID, path);
    }
}
