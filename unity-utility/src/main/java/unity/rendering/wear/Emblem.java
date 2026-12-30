package unity.rendering.wear;

import static unity.rendering.wear.Shapes.*;

/** Signs for a cape, each as a distance: how far inside of its shape a place is. x and y go from -1 to 1, y down. */
public enum Emblem {
    NONE {
        @Override
        float inside(float x, float y) {
            return -9;
        }
    },
    MOON {
        @Override
        float inside(float x, float y) {
            return Math.min(0.92f - length(x, y), length(x - 0.42f, y + 0.22f) - 0.76f);
        }
    },
    STAR {
        @Override
        float inside(float x, float y) {
            return star(x, y + 0.04f, 5, 0.98f, 0.40f);
        }
    },
    STAR_OF_DAVID {
        @Override
        float inside(float x, float y) {
            // Two outlined triangles, each going over the other in turns.
            float up = triangle(x, y), down = triangle(x, -y), a = band(up), b = band(down);
            double turn = Math.atan2(y, x) / (Math.PI / 3);
            boolean over = Math.floorMod((int) Math.floor(turn + 0.5), 2) == 0;
            float gap = 0.055f;
            return over ? Math.max(a, Math.min(b, -a - gap)) : Math.max(b, Math.min(a, -b - gap));
        }
    },
    LIGHTNING {
        @Override
        float inside(float x, float y) {
            return polygon(x, y, BOLT);
        }
    },
    CROWN {
        @Override
        float inside(float x, float y) {
            float points = Math.max(0.12f - length(x + 0.90f, y + 0.42f), Math.max(0.13f - length(x, y + 0.72f), 0.12f - length(x - 0.90f, y + 0.42f)));
            return Math.max(points, Math.max(polygon(x, y, PRONGS), box(x, y - 0.66f, 0.68f, 0.10f)));
        }
    },
    HEART {
        @Override
        float inside(float x, float y) {
            float ax = Math.abs(x), lobes = 0.50f - length(ax - 0.44f, y + 0.34f);
            return Math.max(lobes, polygon(x, y, POINT));
        }
    },
    SKULL {
        @Override
        float inside(float x, float y) {
            float ax = Math.abs(x), head = 0.70f - length(x, (y + 0.24f) * 1.06f), jaw = box(x, y - 0.52f, 0.40f, 0.28f) + 0.06f;
            float eyes = 0.205f - length(ax - 0.29f, y + 0.12f), nose = polygon(x, y, NOSE), teeth = Math.min(0.030f - Math.min(Math.abs(ax - 0.13f), Math.abs(ax - 0.39f)), y - 0.50f);
            return Math.min(Math.max(head, jaw), -Math.max(eyes, Math.max(nose, teeth)));
        }
    },
    SWORDS {
        @Override
        float inside(float x, float y) {
            float a = sword((x + y) * HALF, (y - x) * HALF), b = sword((y - x) * HALF, (x + y) * HALF);
            return Math.max(a, Math.min(b, -a - 0.05f));
        }
    },
    FLAME {
        @Override
        float inside(float x, float y) {
            return Math.min(polygon(x, y, FIRE) + 0.05f, -polygon(x, y, HEARTH) - 0.02f);
        }
    },
    SNOWFLAKE {
        @Override
        float inside(float x, float y) {
            // One arm, six times.
            double turn = Math.atan2(x, -y), step = Math.PI / 3, a = turn - Math.round(turn / step) * step;
            float r = length(x, y), px = Math.abs((float) Math.sin(a) * r), py = (float) Math.cos(a) * r;
            float arm = Math.min(0.055f - px, 0.95f - py), first = twig(px, py, 0.62f, 0.26f), second = twig(px, py, 0.32f, 0.20f);
            return Math.max(arm, Math.max(first, second));
        }
    },
    EYE {
        @Override
        float inside(float x, float y) {
            float lid = Math.min(1.16f - length(x, y - 0.62f), 1.16f - length(x, y + 0.62f)), ball = 0.36f - length(x, y);
            return Math.max(Math.min(lid, 0.105f - lid), Math.min(ball, length(x + 0.11f, y + 0.12f) - 0.11f));
        }
    };

    private static final float HALF = 0.70710678f;
    private static final float[] BOLT = {0.22f, -0.98f, -0.58f, 0.14f, -0.06f, 0.14f, -0.24f, 0.98f, 0.60f, -0.24f, 0.08f, -0.24f};
    private static final float[] PRONGS = {-0.88f, -0.40f, -0.70f, 0.50f, 0.70f, 0.50f, 0.88f, -0.40f, 0.40f, 0.06f, 0, -0.68f, -0.40f, 0.06f};
    private static final float[] POINT = {-0.868f, -0.08f, 0, 0.92f, 0.868f, -0.08f, 0.44f, -0.34f, 0, -0.20f, -0.44f, -0.34f};
    /** A flame and the hollow in it, going round from the bottom. */
    private static final float[] FIRE = curve(0, 0.95f, -0.46f, 0.82f, -0.66f, 0.42f, -0.55f, 0.02f, -0.36f, -0.20f, -0.30f, 0.06f, -0.16f, -0.02f, -0.14f, -0.44f, 0.06f, -0.92f, 0.16f, -0.52f, 0.46f, -0.16f, 0.66f, 0.30f, 0.50f, 0.78f);
    private static final float[] HEARTH = curve(0, 0.84f, -0.26f, 0.68f, -0.24f, 0.42f, -0.02f, 0.10f, 0.10f, 0.32f, 0.27f, 0.52f, 0.22f, 0.76f);
    private static final float[] NOSE = {0, 0.10f, -0.10f, 0.32f, 0.10f, 0.32f};

    /** Positive inside, negative outside. */
    abstract float inside(float x, float y);

    private static float box(float x, float y, float w, float h) {
        return Math.min(w - Math.abs(x), h - Math.abs(y));
    }

    private static float triangle(float x, float y) {
        return Math.min(0.47f - y, 0.47f - Math.abs(x) * 0.8660254f + y * 0.5f);
    }

    private static float band(float triangle) {
        return Math.min(triangle, 0.155f - triangle);
    }

    private static float twig(float px, float py, float from, float length) {
        float dx = px, dy = py - from, along = Math.clamp((dx + dy) * HALF, 0, length);
        return 0.048f - length(dx - along * HALF, dy - along * HALF);
    }

    /** Standing upright, the point up. */
    private static float sword(float x, float y) {
        float blade = Math.min(0.095f - Math.abs(x) - Math.max(0, -0.82f - y), Math.min(0.42f - y, y + 0.97f)), guard = box(x, y - 0.47f, 0.30f, 0.055f), grip = box(x, y - 0.68f, 0.055f, 0.18f);
        return Math.max(blade, Math.max(guard, Math.max(grip, 0.095f - length(x, y - 0.90f))));
    }

    private static float star(float x, float y, int points, float outer, float inner) {
        double step = Math.PI / points, turn = Math.atan2(x, -y), a = Math.abs(turn - Math.round(turn / (2 * step)) * 2 * step);
        float r = length(x, y), px = (float) Math.sin(a) * r, py = (float) Math.cos(a) * r;
        float ex = inner * (float) Math.sin(step), ey = inner * (float) Math.cos(step) - outer, l = length(ex, ey);
        return -(px * -ey + (py - outer) * ex) / l;
    }
}
