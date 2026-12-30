package unity.modules.movement;

import unity.UnityClient;
import unity.events.Events;
import unity.modules.Category;
import unity.modules.Module;
import unity.modules.ModuleInfo;
import unity.setting.*;
import unity.utils.*;

@ModuleInfo(id = "sprint", name = "Sprint", category = Category.MOVEMENT, icon = "zap", description = "Holds the sprint key for you whenever you walk forwards.")
public final class Sprint extends Module {
    private final BoolSetting food = add(new BoolSetting("Save food", "Stops at three and a half drumsticks, just before you couldn't sprint anyway.", false));
    private final BoolSetting sneaking = add(new BoolSetting("Pause while using items", "Lets go while you eat, block or draw a bow.", true));
    private boolean pressed;

    public Sprint() {
        on(Events.Tick.class, e -> {
            boolean want = Keys.held(mc.options.keyUp) || mc.options.keyUp.isDown();
            if (food.get() && mc.player.getFoodData().getFoodLevel() <= 7) want = false;
            if (sneaking.get() && mc.player.isUsingItem()) want = false;
            if (want) Keys.set(mc.options.keySprint, pressed = true);
            else release();
        });
    }

    private void release() {
        if (pressed && !Keys.held(mc.options.keySprint)) Keys.set(mc.options.keySprint, false);
        pressed = false;
    }

    @Override
    protected void onDisable() {
        release();
    }
}
