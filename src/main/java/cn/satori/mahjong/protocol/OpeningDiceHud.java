package cn.satori.mahjong.protocol;

import java.util.List;

/** Pure readout state for the local opening dice HUD, aligned with the table timeline. */
public final class OpeningDiceHud {
    public record State(
            List<Integer> first,
            List<Integer> second,
            int total,
            int throwsCount,
            float alpha,
            boolean visible,
            boolean totalReady) {
        public boolean hasSecond() { return !second.isEmpty(); }
    }

    public static final State HIDDEN = new State(List.of(), List.of(), 0, 0, 0f, false, false);

    private static final float FADE_IN = .20f;

    private OpeningDiceHud() {}

    public static State sample(TableWall wall, float time) {
        return sample(wall == null ? List.of() : wall.openingDice, time);
    }

    public static State sample(List<List<Integer>> rolls, float time) {
        if (rolls == null || rolls.isEmpty() || rolls.size() > 2 || !Float.isFinite(time)) return HIDDEN;
        for (var roll : rolls)
            if (roll == null || roll.size() != 2
                    || roll.get(0) == null || roll.get(1) == null
                    || roll.get(0) < 1 || roll.get(0) > 6
                    || roll.get(1) < 1 || roll.get(1) > 6) return HIDDEN;
        int throwsCount = rolls.size() == 2 ? 2 : 1;
        float total = TableDice.openingMillis(throwsCount) / 1000f;
        if (time < TableDice.ROLL_START || time >= total) return HIDDEN;
        float alpha = 1f;
        if (time < TableDice.ROLL_START + FADE_IN)
            alpha = TableTransition.ease((time - TableDice.ROLL_START) / FADE_IN);
        alpha *= TableDice.openingFade(throwsCount, time);
        if (alpha <= .001f) return HIDDEN;
        var first = List.copyOf(rolls.getFirst());
        if (throwsCount == 1) {
            return new State(first, List.of(), sum(first), 1, alpha, true,
                    time >= TableDice.FIRST_ROLL_SETTLE);
        }
        if (time < TableDice.SECOND_ROLL_START) {
            return new State(first, List.of(), sum(first), 2, alpha, true, false);
        }
        var second = List.copyOf(rolls.get(1));
        return new State(first, second, sum(first) + sum(second), 2, alpha, true,
                time >= TableDice.SECOND_ROLL_SETTLE);
    }

    private static int sum(List<Integer> values) {
        return values.get(0) + values.get(1);
    }
}
