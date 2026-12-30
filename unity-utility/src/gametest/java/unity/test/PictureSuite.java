package unity.test;

import static unity.test.Driver.unity;

import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import unity.UnityClient;

/** Every page and the HUD, to look at. */
@SuppressWarnings("UnstableApiUsage")
final class PictureSuite {
    private PictureSuite() {}

    static void run(Driver d) {
        try (TestSingleplayerContext world = Worlds.normal(d, "4242")) {
            world.getClientWorld().waitForChunksRender(4800);
            d.enable("chunk-sleuth", "ore-watch", "cave-mapper", "terrain-anomalies", "deep-scan", "radar", "keystrokes", "active-modules", "world-information");
            d.game.waitTicks(100);
            d.tell(() -> UnityClient.mc().options.menuBackgroundBlurriness().set(3));
            d.game.getInput().resizeWindow(1920, 1080);
            d.shot("hud");
            for (String page : unity.gui.clickgui.UnityScreen.pages()) {
                d.open(page);
                d.shot("page-" + page);
            }
            d.tell(() -> UnityClient.mc().setScreen(new unity.hud.editor.HudEditorScreen(null)));
            d.settle();
            d.shot("hud-editor");
            d.close();
        }
    }
}
