package unity.players.moves;

import static unity.players.moves.Posture.*;

/** Something the figure can do. Those with a length end by themselves, the others go on until you move. */
public enum Emote {
    WAVE("hand", 2.4f, false) {
        @Override
        void at(float t, Posture p) {
            p.turn(RIGHT_ARM, 0, 0, 2.55f + 0.38f * wave(t, 2.1f)).turn(HEAD, 0, -0.10f, 0.10f);
        }
    },
    SALUTE("shield-check", 2.2f, false) {
        @Override
        void at(float t, Posture p) {
            // Up to the brow, still for a moment, and down with a flick.
            float flick = ramp(t, 1.65f, 1.85f);
            p.turn(RIGHT_ARM, -2.15f + 0.5f * flick, -0.72f + 0.55f * flick, 0.12f).turn(LEFT_ARM, 0, 0, -0.04f).turn(HEAD, -0.06f, 0, 0);
        }
    },
    BOW("arrow-down", 2.6f, true) {
        @Override
        void at(float t, Posture p) {
            float down = ramp(t, 0.1f, 0.75f) * (1 - ramp(t, 1.55f, 2.3f));
            p.turn(HEAD, 0.55f * down, 0, 0).turn(RIGHT_ARM, -0.55f * down, -1.0f * down, 0.1f).turn(LEFT_ARM, 0.75f * down, 0, -0.35f * down).both(RIGHT_LEG, 0, 0, 0.01f).lean(0.85f * down);
        }
    },
    CLAP("party-popper", 2.6f, false) {
        @Override
        void at(float t, Posture p) {
            float open = 0.5f + 0.5f * wave(t, 3.4f);
            p.both(RIGHT_ARM, -1.35f, -0.52f + 0.42f * open, 0).turn(HEAD, 0.05f * open, 0, 0);
        }
    },
    CHEER("crown", 2.4f, true) {
        @Override
        void at(float t, Posture p) {
            float hop = Math.abs(wave(t, 1.25f));
            p.both(RIGHT_ARM, 0.12f * wave(t, 5), 0, 2.60f + 0.22f * wave(t, 2.5f)).move(ALL, 0, -5.5f * hop, 0).turn(HEAD, -0.25f, 0, 0.08f * wave(t, 1.25f)).both(RIGHT_LEG, -0.12f * hop, 0, 0.14f * hop);
        }
    },
    SHRUG("circle-help", 1.9f, false) {
        @Override
        void at(float t, Posture p) {
            float up = ramp(t, 0.05f, 0.35f) * (1 - ramp(t, 1.4f, 1.8f));
            p.both(RIGHT_ARM, -0.55f * up, 0.55f * up, 0.55f * up).move(RIGHT_ARM, 0, -1.1f * up, 0).move(LEFT_ARM, 0, -1.1f * up, 0).turn(HEAD, 0.05f, 0, 0.24f * up);
        }
    },
    FACEPALM("frown", 2.6f, false) {
        @Override
        void at(float t, Posture p) {
            p.turn(RIGHT_ARM, -2.15f, -0.55f, 0).turn(LEFT_ARM, 0, 0, -0.03f).turn(HEAD, 0.42f, 0.20f * wave(t, 1.3f) * ramp(t, 0.7f, 1.0f), 0);
        }
    },
    DAB("zap", 1.7f, false) {
        @Override
        void at(float t, Posture p) {
            p.turn(RIGHT_ARM, -1.75f, -0.95f, 0.05f).turn(LEFT_ARM, 0, 0, -2.10f).turn(HEAD, 0.55f, 0.62f, 0).turn(BODY, 0, 0.12f, 0);
        }
    },
    DANCE("music", 0, true) {
        @Override
        void at(float t, Posture p) {
            // Four bars of eight beats: arms up and down, side to side, and a turn at the end.
            float beat = t * 2.05f, bar = beat % 16, bounce = Math.abs((float) Math.sin(beat * Math.PI)), sway = (float) Math.sin(beat * Math.PI / 2);
            p.move(ALL, 1.3f * sway, 1.5f * bounce, 0).both(RIGHT_LEG, 0, 0.12f, 0.06f + 0.05f * bounce);
            p.part[RIGHT_LEG][3] = -0.42f * Math.max(0, sway) * bounce;
            p.part[LEFT_LEG][3] = -0.42f * Math.max(0, -sway) * bounce;
            p.part[ALL][5] = 0.09f * sway;
            p.turn(HEAD, 0.16f * bounce, 0.30f * sway, -0.10f * sway).turn(BODY, 0, 0.14f * sway, 0);
            if (bar < 8) p.turn(RIGHT_ARM, -0.5f - 1.0f * (0.5f + 0.5f * sway), -0.25f, 0.25f).turn(LEFT_ARM, -0.5f - 1.0f * (0.5f - 0.5f * sway), 0.25f, -0.25f);
            else p.both(RIGHT_ARM, 0.2f * sway, 0, 2.35f + 0.35f * (float) Math.sin(beat * Math.PI));
            if (bar >= 14) p.part[ALL][4] = (float) (2 * Math.PI) * smooth((bar - 14) / 2);
        }
    },
    FLOSS("repeat", 0, true) {
        @Override
        void at(float t, Posture p) {
            // Both arms to one side, in front and behind in turns, and the hips to the other.
            float beat = t * 1.75f, side = (float) Math.sin(beat * 2 * Math.PI), front = Math.floorMod((int) Math.floor(beat + 0.25f), 2) == 0 ? 1 : -1;
            p.turn(RIGHT_ARM, -0.42f * front, 0, 0.95f * side + 0.08f).turn(LEFT_ARM, 0.42f * front, 0, 0.95f * side - 0.08f);
            p.turn(BODY, 0, 0, 0.13f * side).move(ALL, -0.6f * side, 0, 0).turn(HEAD, 0, 0, 0.05f * side);
            p.turn(RIGHT_LEG, 0, 0, 0.05f - 0.13f * side).turn(LEFT_LEG, 0, 0, -0.05f - 0.13f * side).move(RIGHT_LEG, -1.5f * side, 0, 0).move(LEFT_LEG, -1.5f * side, 0, 0);
        }
    },
    SIT("armchair", 0, true) {
        @Override
        void at(float t, Posture p) {
            p.move(ALL, 0, 10, 0).both(RIGHT_LEG, -1.50f, 0.24f, 0.03f).both(RIGHT_ARM, 0.38f, 0.1f, 0.22f).lean(-0.10f).turn(HEAD, 0.02f + 0.03f * wave(t, 0.25f), 0.10f * wave(t, 0.09f), 0);
        }
    },
    MEDITATE("moon", 0, true) {
        @Override
        void at(float t, Posture p) {
            // Legs crossed, hands on the knees, and a little above the ground.
            p.move(ALL, 0, 5.5f + 1.3f * wave(t, 0.28f), 0).turn(RIGHT_LEG, -1.42f, -0.62f, 0).turn(LEFT_LEG, -1.50f, 0.62f, 0).both(RIGHT_ARM, -0.62f, 0.05f, 0.30f).turn(HEAD, 0.20f + 0.03f * wave(t, 0.28f), 0, 0);
        }
    };

    /** The icon in the wheel. */
    public final String icon;
    /** In seconds, or 0 if it goes on. */
    public final float length;
    /** Whether it needs the whole figure, so that walking ends it. */
    public final boolean whole;

    Emote(String icon, float length, boolean whole) {
        this.icon = icon;
        this.length = length;
        this.whole = whole;
    }

    abstract void at(float t, Posture p);

    /** How the figure stands so many seconds after the start. */
    public Posture pose(float t, Posture into) {
        at(t, into.clear());
        return into;
    }

    private static float wave(float t, float perSecond) {
        return (float) Math.sin(t * perSecond * 2 * Math.PI);
    }

    private static float ramp(float t, float from, float to) {
        return smooth((t - from) / (to - from));
    }

    private static float smooth(float t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
