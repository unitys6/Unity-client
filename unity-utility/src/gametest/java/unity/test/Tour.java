package unity.test;

import unity.UnityClient;
import unity.gui.clickgui.UnityScreen;
import static unity.test.Driver.unity;

/** Capture a guided tour through the real menu. Log actual widget centers for the video cursor. */
final class Tour {
    private final Driver d;
    Tour(Driver d) { this.d = d; }

    private void frames(String name, int count) {
        for (int i = 0; i < count; i++) {
            d.game.waitTick();
            d.shot("tour-" + name);
        }
    }

    private void click(String id, int button) {
        float[] box = d.find(UnityScreen.ui(), id);
        float x = box[0]+box[2]/2, y = box[1]+box[3]/2;
        d.move(x,y);
        String key = id.replaceAll("[^A-Za-z0-9]", "_");
        Driver.LOG.info("TOUR {} {} {}",key,x,y);
        d.shot("hover-" + key);
        d.game.getInput().pressMouse(button);
        frames(key, 5);
    }

    void record() {
        d.tell(() -> {
            unity().options.clicks.set(true);
            UnityClient.mc().gui.getChat().clearMessages(true);
            UnityClient.mc().player.setYRot(25);
            UnityClient.mc().player.setXRot(9);
            d.module("crosshair").settings().stream().filter(s -> s.name.equals("Shape")).findFirst()
                .orElseThrow().load(new com.google.gson.JsonPrimitive("HALO"));
        });
        d.enable("coordinates","crosshair");
        d.settle();
        frames("start", 3);
        d.tell(() -> UnityScreen.open("home"));
        frames("overview", 10);
        for (String page : new String[]{"Combat","Movement","Render","World","Player","Utility","Exploration",
                "World Intel","DeepScan","Waypoints","Builder","Configs","Screenshots","Settings"}) {
            click("nav/"+page,0);
        }
        click("settings/tabs/1",0);
        click("theme/Umbra",0);
        click("theme/Midnight",0);
        click("settings/tabs/2",0);
        click("nav/hud",0);
        d.close();
        d.open("render");
        frames("render",3);
        d.reveal("card/gui-switch");
        frames("switch",3);
        click("card/gui-switch/switch",0);
        d.settle();
        frames("dropdown",3);
        click("quick/crosshair/edit",1);
        d.settle();
        frames("inspector",3);
        d.close();
        d.tell(() -> UnityClient.mc().setScreen(new UnityScreen()));
        d.settle();
        click("quick/gui-switch",0);
        d.settle();
        d.game.getInput().typeChars("base");
        frames("search",6);
        d.close();
        frames("end",4);
    }
}
