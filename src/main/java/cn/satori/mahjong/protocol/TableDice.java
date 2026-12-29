package cn.satori.mahjong.protocol;

import java.util.*;

/** Deterministic presentation of the authoritative throws. */
public final class TableDice {
    public record Die(int top, float x, float y, float z, float pitch, float yaw, float roll, float scale) {
        public Die(int top, float x, float y, float z, float pitch, float yaw, float roll) {
            this(top, x, y, z, pitch, yaw, roll, 1f);
        }
    }

    /** Dice launch delay after the lift starts. */
    public static final float ROLL_START = 1.45f;

    /** Time for a throw to travel, bounce and settle. */
    public static final float ROLL_TIME = .55f;

    /** Stable display window after the first throw settles before switching to the second. */
    public static final float FIRST_HOLD = 1.45f;

    /** Stable display window after the final throw settles before dealing from the wall. */
    public static final float FINAL_HOLD = 1.85f;

    /** Smooth scale-out window when dealing begins. */
    public static final float FADE_TIME = .30f;

    /** Time reserved after the deal starts, covering all packets and the dealer's 14th draw. */
    public static final float OPENING_TAIL = 1.75f;

    public static final float FIRST_ROLL_SETTLE = ROLL_START + ROLL_TIME;
    public static final float SECOND_ROLL_START = FIRST_ROLL_SETTLE + FIRST_HOLD;
    public static final float SECOND_ROLL_SETTLE = SECOND_ROLL_START + ROLL_TIME;
    public static final float SINGLE_DEAL_START = FIRST_ROLL_SETTLE + FINAL_HOLD;
    public static final float DOUBLE_DEAL_START = SECOND_ROLL_SETTLE + FINAL_HOLD;
    public static final float EXTRA_ROLL_SECONDS = SECOND_ROLL_START - ROLL_START;

    private static final float SPREAD = .19f;

    private TableDice() {}

    public static long openingMillis(int throwsCount) {
        return Math.round((dealStartSeconds(throwsCount) + OPENING_TAIL) * 1000f);
    }

    public static long dealStartMillis(int throwsCount) {
        return Math.round(dealStartSeconds(throwsCount) * 1000f);
    }

    /** Single-throw timeline origin, shifted by {@link #EXTRA_ROLL_SECONDS} for a double throw. */
    public static float dealStartSeconds(int throwsCount) {
        return throwsCount == 2 ? DOUBLE_DEAL_START : SINGLE_DEAL_START;
    }

    public static float openingFade(int throwsCount, float time) {
        float dealStart = dealStartSeconds(throwsCount);
        if (time <= dealStart) return 1f;
        return Math.max(0f, 1f - TableTransition.ease((time - dealStart) / FADE_TIME));
    }

    static List<Die> sample(TableWall wall, float time) {
        if (wall == null || wall.counted || wall.openingDice.isEmpty()) return List.of();
        int throwsCount = wall.openingDice.size() == 2 ? 2 : 1;
        float total = openingMillis(throwsCount) / 1000f;
        if (time < ROLL_START || time >= total) return List.of();
        float fade = openingFade(throwsCount, time);
        if (fade <= .001f) return List.of();
        if (throwsCount == 2 && time < SECOND_ROLL_START) {
            var first = wall.openingDice.getFirst();
            // The server has already rotated the seats, so count back to the provisional dealer.
            int provisional = Math.floorMod(1 - first.getFirst() - first.getLast(), wall.deal.size() / 13);
            return sample(wall.displaySeat(provisional), first, time,
                    ROLL_START, SECOND_ROLL_START, .64f, fade);
        }
        float start = throwsCount == 2 ? SECOND_ROLL_START : ROLL_START;
        return sample(wall.displaySeat(wall.roller), wall.dice, time, start, total, .50f, fade);
    }

    public static List<Die> sample(int roller, List<Integer> values, float time) {
        return sample(roller, values, time, ROLL_START, 3.9f, .50f, 1f);
    }

    private static List<Die> sample(int roller, List<Integer> values, float time,
                                    float start, float end, float landing, float scale) {
        if (time < start || time >= end || values == null || values.size() < 2) return List.of();
        float raw = Math.clamp((time - start) / ROLL_TIME, 0, 1);
        float t = TableTransition.ease(raw);
        float angle = (float) (-roller * Math.PI / 2);
        var result = new ArrayList<Die>(2);
        for (int i = 0; i < 2; i++) {
            int top = values.get(i);
            float x = (i == 0 ? -SPREAD : SPREAD) + (i == 0 ? -.09f : .07f) * t;
            float z = 1.14f + (landing + i * .025f - 1.14f) * t;
            float pitch =
                    switch (top) {
                        case 2 -> -90;
                        case 5 -> 90;
                        case 6 -> 180;
                        default -> 0;
                    };
            float roll =
                    switch (top) {
                        case 3 -> 90;
                        case 4 -> -90;
                        default -> 0;
                    };
            result.add(
                    new Die(
                            top,
                            x * (float) Math.cos(angle) - z * (float) Math.sin(angle),
                            1.055f + (float) Math.sin(raw * Math.PI) * .21f,
                            x * (float) Math.sin(angle) + z * (float) Math.cos(angle),
                            pitch + (1 - t) * 720,
                            roller * 90 + (i == 0 ? -12 : 19),
                            roll + (1 - t) * (i == 0 ? 540 : -540),
                            scale));
        }
        return List.copyOf(result);
    }
}
