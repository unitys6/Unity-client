package unity.players;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import unity.world.sound.SoundKind;
import unity.world.sound.SoundTrace.By;
import unity.world.sound.SoundTrace.Heard;

class ActivityWindowTest {
    private static Heard signal(long time, boolean step, double x, By source, boolean far) {
        return new Heard(time, step ? "block.stone.step" : "block.chest.open",
            step ? SoundKind.PLAYER : SoundKind.USE, "", source, null, x, -56, 2, far);
    }

    @Test void needsDifferentActionsNearbyAndRecent() {
        var w = new ActivityWindow();
        assertFalse(w.matches(signal(0,true,0,By.SOMEBODY,false)));
        assertFalse(w.matches(signal(50,false,0,By.SOMEBODY,false)));
        w.clear();
        assertFalse(w.matches(signal(300,true,0,By.SOMEBODY,false)));
        assertFalse(w.matches(signal(700,true,1,By.SOMEBODY,false)));
        assertFalse(w.matches(signal(800,false,20,By.SOMEBODY,false)));
        assertTrue(w.matches(signal(1100,false,1,By.SOMEBODY,false)));
        assertFalse(w.matches(signal(8000,true,1,By.SOMEBODY,false)));
    }

    @Test void excludesLocalIdentifiedAndUnknownPositions() {
        var w = new ActivityWindow();
        for (var by : By.values()) if (by != By.SOMEBODY) assertFalse(w.matches(signal(0,true,0,by,false)));
        assertFalse(w.matches(signal(0,true,0,By.SOMEBODY,true)));
        assertFalse(w.matches(signal(0,true,Double.NaN,By.SOMEBODY,false)));
        assertFalse(w.matches(signal(1000,false,0,By.SOMEBODY,false)));
        w.clear();
        assertFalse(w.matches(signal(1500,true,0,By.SOMEBODY,false)));
    }
}
