package unity.networking.sense;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import unity.networking.sense.PacketRates.Measure;

class PacketRatesTest {
    private static final long T = 1_800_000_000_000L;
    private final PacketRates rates = new PacketRates();

    @Test
    void countsEachSecond() {
        for (int s = 0; s < 10; s++) for (int i = 0; i <= s; i++) rates.received(T + s * 1000 + i, PacketKind.MOVE, 100);
        // Second 10 has begun, so 0 to 9 are complete.
        float[] v = rates.of(PacketKind.MOVE, T + 10_000, 5, 1);
        assertArrayEquals(new float[] {6, 7, 8, 9, 10}, v);
        assertArrayEquals(new float[] {600, 700, 800, 900, 1000}, rates.of(Measure.BYTES_IN, T + 10_000, 5, 1));
        assertArrayEquals(new float[] {0, 0, 0, 0, 0}, rates.of(PacketKind.BLOCK, T + 10_000, 5, 1));
        assertArrayEquals(v, rates.of(PacketKind.Group.ENTITIES, T + 10_000, 5, 1));
    }

    @Test
    void averagesLongerStretchesAndTheOneBeingFilled() {
        for (int s = 0; s < 8; s++) for (int i = 0; i < 6; i++) rates.received(T + s * 1000, PacketKind.CHUNK, 0);
        // T is a round multiple of 5 s: one full stretch, then three seconds of the next.
        assertArrayEquals(new float[] {0, 6, 6}, rates.of(PacketKind.CHUNK, T + 8000, 3, 5));
        assertEquals(T / 1000 + 5, PacketRates.last(T + 8000, 5));
        assertEquals(T / 1000 + 5, PacketRates.last(T + 10_999, 5), "a new stretch starts once it has a whole second");
        assertEquals(T / 1000 + 10, PacketRates.last(T + 11_000, 5));
    }

    @Test
    void saysWhereNothingWasMeasured() {
        rates.ping(T, 80);
        rates.ping(T + 3000, 120);
        rates.trip(T + 3000, 60);
        rates.trip(T + 3000, 45);
        assertArrayEquals(new float[] {80, -1, -1, 120}, rates.of(Measure.PING, T + 4000, 4, 1));
        assertArrayEquals(new float[] {-1, -1, -1, 45}, rates.of(Measure.TRIP, T + 4000, 4, 1), "the quickest answer is closest to the way there and back");
        assertArrayEquals(new float[] {120}, rates.of(Measure.PING, T + 4000, 1, 4));
    }

    @Test
    void levelsAreNotAddedUp() {
        rates.handled(T, 300);
        rates.handled(T, 900);
        rates.handled(T + 1000, 100);
        assertArrayEquals(new float[] {1200, 100}, rates.of(Measure.HANDLED, T + 2000, 2, 1));
        assertArrayEquals(new float[] {900, 100}, rates.of(Measure.WORST, T + 2000, 2, 1));
        assertArrayEquals(new float[] {650}, rates.of(Measure.HANDLED, T + 2000, 1, 2));
        assertArrayEquals(new float[] {900}, rates.of(Measure.WORST, T + 2000, 1, 2));
    }

    @Test
    void forgetsAfterAnHourAndSurvivesTheClockGoingBack() {
        rates.received(T, PacketKind.CHUNK, 0);
        float[] v = rates.of(PacketKind.CHUNK, T + 3_599_000, 60, 60);
        float sum = 0;
        for (float f : v) sum += f * 60;
        assertEquals(1, sum, 0.01);
        v = rates.of(PacketKind.CHUNK, T + 3_700_000, 60, 60);
        for (float f : v) assertEquals(0, f);
        rates.received(T + 3_690_000, PacketKind.CHUNK, 0);
        assertEquals(1, rates.of(PacketKind.CHUNK, T + 3_701_000, 1, 1)[0], "goes to the second being filled");
    }
}
