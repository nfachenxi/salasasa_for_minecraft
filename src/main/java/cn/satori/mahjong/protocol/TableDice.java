package cn.satori.mahjong.protocol;

import java.util.*;

/** Deterministic presentation of the authoritative throws. */
public final class TableDice {
    public record Die(int top, float x, float y, float z, float pitch, float yaw, float roll) {}

    private TableDice() {}

    public static long openingMillis(int throwsCount) {
        return throwsCount == 2 ? 5100 : 3900;
    }

    static List<Die> sample(TableWall wall, float time) {
        if (wall == null || wall.counted) return List.of();
        float delay = wall.extraRollMillis() / 1000f;
        if (wall.openingDice.size() == 2 && time < 1.45f + delay) {
            var first = wall.openingDice.getFirst();
            // The server has already rotated the seats, so count back to the provisional dealer.
            int provisional = Math.floorMod(1 - first.getFirst() - first.getLast(), wall.deal.size() / 13);
            return sample(wall.displaySeat(provisional), first, time, 1.45f, 1.45f + delay, .64f);
        }
        return sample(wall.displaySeat(wall.roller), wall.dice, time, 1.45f + delay,
                openingMillis(wall.openingDice.size()) / 1000f, .50f);
    }

    public static List<Die> sample(int roller, List<Integer> values, float time) {
        return sample(roller, values, time, 1.45f, 3.9f, .50f);
    }

    private static List<Die> sample(int roller, List<Integer> values, float time,
                                    float start, float end, float landing) {
        if (time < start || time >= end) return List.of();
        float raw = Math.clamp((time - start) / .55f, 0, 1);
        float t = TableTransition.ease(raw);
        float angle = (float) (-roller * Math.PI / 2);
        var result = new ArrayList<Die>();
        for (int i = 0; i < 2; i++) {
            int top = values.get(i);
            float x = (i == 0 ? -.11f : .11f) + (i == 0 ? -.06f : .04f) * t;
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
                            roll + (1 - t) * (i == 0 ? 540 : -540)));
        }
        return List.copyOf(result);
    }
}
