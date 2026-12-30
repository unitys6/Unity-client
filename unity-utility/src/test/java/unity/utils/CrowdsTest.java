package unity.utils;

import static org.junit.jupiter.api.Assertions.*;

import it.unimi.dsi.fastutil.ints.IntSet;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class CrowdsTest {
    private static List<Crowds.One> pit(String kind, int from, int n, double x) {
        List<Crowds.One> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(new Crowds.One(from + i, kind, x + i % 7, 5, 3, false));
        return out;
    }

    @Test
    void aFewAreNoCrowd() {
        List<Crowds.One> all = pit("cow", 0, 10, 0);
        all.addAll(pit("pig", 100, 10, 0));
        all.addAll(pit("cow", 200, 10, 80));
        assertTrue(Crowds.tooMany(all, 10).isEmpty());
    }

    @Test
    void ofACrowdTheSameOnesStay() {
        List<Crowds.One> all = pit("cow", 0, 200, 0);
        IntSet out = Crowds.tooMany(all, 16);
        assertEquals(184, out.size());
        Collections.shuffle(all);
        assertEquals(out, Crowds.tooMany(all, 16));
    }

    @Test
    void thoseNearYouAreAlwaysDrawn() {
        List<Crowds.One> all = pit("cow", 0, 100, 0);
        for (int i = 500; i < 530; i++) all.add(new Crowds.One(i, "cow", 4, 5, 4, true));
        IntSet out = Crowds.tooMany(all, 16);
        assertEquals(100, out.size());
        for (int i = 500; i < 530; i++) assertFalse(out.contains(i));
    }
}
