package unity.players.moves;

import static unity.players.moves.Posture.*;

/** Ways to walk. Each starts from how Minecraft moves the figure. */
public enum Gait {
    USUAL {
        @Override
        void at(Step s, Posture p) {}
    },
    NINJA {
        @Override
        void at(Step s, Posture p) {
            // Bent forward, with the arms trailing behind.
            legs(s, p, 1.15f);
            p.turn(RIGHT_ARM, 1.45f + 0.05f * s.sin, 0, 0.16f).turn(LEFT_ARM, 1.45f - 0.05f * s.sin, 0, -0.16f).lean(0.48f);
            head(s, p);
        }
    },
    MARCH {
        @Override
        void at(Step s, Posture p) {
            p.turn(RIGHT_LEG, -1.35f * Math.max(0, s.sin), 0, 0).turn(LEFT_LEG, -1.35f * Math.max(0, -s.sin), 0, 0);
            p.turn(RIGHT_ARM, 1.0f * s.sin, 0, 0.03f).turn(LEFT_ARM, -1.0f * s.sin, 0, -0.03f).move(ALL, 0, -0.7f * Math.abs(s.sin), 0);
        }
    },
    ZOMBIE {
        @Override
        void at(Step s, Posture p) {
            legs(s, p, 0.55f);
            p.turn(RIGHT_ARM, -1.52f + 0.10f * s.slow, 0.05f, 0.03f).turn(LEFT_ARM, -1.38f - 0.10f * s.slow, -0.05f, -0.03f);
            p.turn(BODY, 0, 0, 0.05f * s.sin).move(ALL, 0.5f * s.sin, 0, 0);
            p.part[ALL][5] = 0.05f * s.sin;
            head(s, p);
            p.part[HEAD][5] = 0.20f + 0.06f * s.slow;
        }
    },
    ROBOT {
        @Override
        void at(Step s, Posture p) {
            // Everything in jerks.
            float jerk = Math.round(s.sin * 2) / 2f;
            p.turn(RIGHT_LEG, 0.75f * jerk, 0, 0).turn(LEFT_LEG, -0.75f * jerk, 0, 0).turn(RIGHT_ARM, -0.75f - 0.75f * jerk, 0, 0.06f).turn(LEFT_ARM, -0.75f + 0.75f * jerk, 0, -0.06f).turn(BODY, 0, 0.12f * jerk, 0);
            head(s, p);
            p.part[HEAD][4] += 0.18f * Math.round(s.slow * 1.4f);
        }
    },
    PENGUIN {
        @Override
        void at(Step s, Posture p) {
            legs(s, p, 0.42f);
            float flap = 0.10f * Math.abs(s.sin);
            p.both(RIGHT_ARM, 0.05f, 0, 0.50f + flap).both(RIGHT_LEG, 0, 0.30f, 0);
            legs(s, p, 0.42f);
            p.part[RIGHT_LEG][4] = 0.35f;
            p.part[LEFT_LEG][4] = -0.35f;
            p.move(ALL, 0, -0.5f * Math.abs(s.sin), 0);
            p.part[ALL][5] = 0.17f * s.sin;
            head(s, p);
        }
    },
    SKIP {
        @Override
        void at(Step s, Posture p) {
            legs(s, p, 1.0f);
            p.turn(RIGHT_ARM, 1.25f * s.sin, 0, 0.20f).turn(LEFT_ARM, -1.25f * s.sin, 0, -0.20f).move(ALL, 0, -4.2f * Math.abs(s.sin), 0);
            head(s, p);
            p.part[HEAD][5] = 0.14f * s.sin;
        }
    },
    TIPTOE {
        @Override
        void at(Step s, Posture p) {
            // Bent a little, hands up like paws.
            legs(s, p, 0.60f);
            p.turn(RIGHT_ARM, -1.05f + 0.30f * s.sin, -0.12f, 0.04f).turn(LEFT_ARM, -1.05f - 0.30f * s.sin, 0.12f, -0.04f).lean(0.26f).move(ALL, 0, -1.6f * Math.abs(s.sin), 0);
            head(s, p);
        }
    },
    SWAGGER {
        @Override
        void at(Step s, Posture p) {
            legs(s, p, 0.85f);
            p.turn(RIGHT_ARM, 0.75f * s.sin, 0, 0.26f).turn(LEFT_ARM, -0.35f * s.sin, 0, -0.18f).turn(BODY, 0, 0.24f * s.sin, 0).lean(-0.07f).move(ALL, 0.5f * s.sin, 0.5f * Math.abs(s.sin), 0);
            p.part[ALL][5] = 0.055f * s.sin;
            head(s, p);
            p.part[HEAD][5] = -0.10f - 0.04f * s.sin;
        }
    },
    MOONWALK {
        @Override
        void at(Step s, Posture p) {
            // One foot glides while the other stands on its toes.
            p.turn(RIGHT_LEG, -0.48f * s.sin, 0, 0).turn(LEFT_LEG, 0.48f * s.sin, 0, 0).move(RIGHT_LEG, 0, -1.4f * Math.max(0, -s.cos), 0).move(LEFT_LEG, 0, -1.4f * Math.max(0, s.cos), 0);
            p.turn(RIGHT_ARM, -0.25f - 0.30f * s.sin, 0, 0.08f).turn(LEFT_ARM, -0.25f + 0.30f * s.sin, 0, -0.08f).lean(0.12f).turn(HEAD, 0.38f, 0, 0);
        }
    },
    DIZZY {
        @Override
        void at(Step s, Posture p) {
            legs(s, p, 0.80f);
            p.turn(RIGHT_ARM, -0.45f + 0.5f * s.slow, 0, 0.45f + 0.35f * s.sin).turn(LEFT_ARM, -0.45f - 0.4f * s.slow, 0, -0.45f + 0.30f * s.cos).move(ALL, 1.6f * s.slow, 0, 0);
            p.part[ALL][5] = 0.17f * s.slow;
            head(s, p);
            p.part[HEAD][5] = -0.30f * s.slow;
        }
    };

    /**
     * Where in its steps the figure is.
     *
     * @param sin from -1 to 1, once back and forth for two steps
     * @param cos the same a quarter later
     * @param slow half as fast
     * @param pitch and yaw where the head looks */
    record Step(float sin, float cos, float slow, float pitch, float yaw) {}

    abstract void at(Step s, Posture p);

    private static void legs(Step s, Posture p, float wide) {
        p.set[RIGHT_LEG] = p.set[LEFT_LEG] = true;
        p.part[RIGHT_LEG][3] = 1.1f * wide * s.sin;
        p.part[LEFT_LEG][3] = -1.1f * wide * s.sin;
    }

    private static void head(Step s, Posture p) {
        p.set[HEAD] = true;
        p.part[HEAD][3] = s.pitch;
        p.part[HEAD][4] = s.yaw;
    }

    /** @param phase how far it has walked, in radians, and {@code pitch} and {@code yaw} where it looks */
    public Posture pose(float phase, float pitch, float yaw, Posture into) {
        at(new Step((float) Math.sin(phase), (float) Math.cos(phase), (float) Math.sin(phase / 2), pitch, yaw), into.clear());
        return into;
    }
}
