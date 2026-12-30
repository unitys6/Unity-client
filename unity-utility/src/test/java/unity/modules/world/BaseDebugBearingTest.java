package unity.modules.world;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class BaseDebugBearingTest {
    @Test void horizontalDistanceAndMinecraftCompass() {
        assertEquals("Here", BaseBearing.bearing(0, 0));
        assertEquals("N  8 m", BaseBearing.bearing(0, -8));
        assertEquals("E  5 m", BaseBearing.bearing(5, 0));
        assertEquals("W  7 m", BaseBearing.bearing(-7, 0));
        assertEquals("S  1 m", BaseBearing.bearing(0, 1));
        assertEquals("NE  5 m", BaseBearing.bearing(3, -4));
        assertEquals("SW  5 m", BaseBearing.bearing(-3, 4));
    }
}
