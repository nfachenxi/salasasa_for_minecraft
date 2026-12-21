package cn.salasasa.local;

import static cn.salasasa.local.Wire.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ShanxiScoringTest {
    private JsonObject evaluate(List<Integer> tiles, int winning, boolean self, String threshold) {
        return obj("hand", tiles, "winning", winning, "self", self, "riichi", true,
                "config", obj("shanxi_threshold", threshold));
    }

    @ParameterizedTest
    @CsvSource({"tier_3_6,11,false,false", "tier_3_6,12,false,false", "tier_3_6,13,true,false",
            "tier_3_6,15,true,false", "tier_3_6,16,true,true", "tier_3_6,47,true,true",
            "min_6,15,false,false", "min_6,16,true,true", "unlimited,11,true,true"})
    void gateAndReadyDeclarationUseTheWinningFace(String threshold, int tile, boolean draw, boolean ron) {
        var hand = List.of(21,22,23,24,25,26,31,32,33,37,38,39,tile);
        var context = evaluate(hand, tile, true, threshold);
        var result = LocalScoring.score("shanxi", context);
        assertEquals(draw, flag(result, "legal", false));
        assertEquals(tile >= 41 ? 10 : tile % 10, num(result, "base", 0));
        assertEquals(draw ? List.of(tile) : List.of(), ShanxiScoring.waits(hand, 0, List.of(), 0, 0,
                context.getAsJsonObject("config")));
        context.addProperty("self", false);
        assertEquals(ron, flag(LocalScoring.score("shanxi", context), "legal", false));
        context.addProperty("riichi", false);
        for (boolean self : List.of(false, true)) {
            context.addProperty("self", self);
            assertFalse(flag(LocalScoring.score("shanxi", context), "legal", false));
        }
    }

    @Test void jokerCompletesTheMissingGroupAndHintsRespectThePhysicalWallAndGate() {
        var hand = List.of(11,12,41,21,22,23,31,32,33,37,38,39,16);
        var context = evaluate(hand, 16, false, "tier_3_6");
        assertFalse(flag(LocalScoring.score("shanxi", context), "win", false));
        context.addProperty("joker", 41);
        assertTrue(flag(LocalScoring.score("shanxi", context), "legal", false));
        context.getAsJsonObject("config").addProperty("shanxi_winds", false);
        assertFalse(flag(LocalScoring.score("shanxi", context), "win", false));
        var hints = LocalScoring.hints(obj("rule", "shanxi", "fan", true, "joker", 19,
                "config", obj("shanxi_winds", false), "hand", List.of(11,12,19,21,22,23,31,32,33,37,38,39,15)));
        var rows = hints.getAsJsonArray("0").asList().stream().map(e -> e.getAsJsonObject()).toList();
        assertTrue(rows.stream().allMatch(row -> num(row, "tile", 0) < 40 && num(row, "tile", 0) % 10 >= 3));
        assertTrue(rows.stream().anyMatch(row -> num(row, "tile", 0) == 15 && str(row, "only", "").equals("tsumo")));
        assertTrue(rows.stream().anyMatch(row -> num(row, "tile", 0) == 19 && num(row, "ron", 0) > 0));
    }

    @Test void bigHandsUseHighestOrCappedProductWithoutDoubleCountingLuxuryPairs() {
        var luxury = evaluate(List.of(11,11,11,11,12,12,13,13,14,14,15,15,19), 19, true, "unlimited");
        var result = LocalScoring.score("shanxi", luxury);
        assertEquals(36, num(result, "base", 0));
        assertEquals("[\"豪华七小对\",\"清一色\"]", result.get("names").toString());
        luxury.getAsJsonObject("config").addProperty("shanxi_big_hand_stack", true);
        assertEquals(72, num(LocalScoring.score("shanxi", luxury), "base", 0));
        var straight = evaluate(List.of(11,12,13,14,15,16,17,18,19,12,13,14,16), 16, true, "unlimited");
        assertEquals(12, num(LocalScoring.score("shanxi", straight), "base", 0));
        straight.getAsJsonObject("config").addProperty("shanxi_big_hand_stack", true);
        assertEquals(24, num(LocalScoring.score("shanxi", straight), "base", 0));
        var pairs = evaluate(List.of(11,11,12,12,21,21,22,22,24,24,35,35,36), 36, true, "unlimited");
        assertEquals(2, num(LocalScoring.score("shanxi", pairs), "factor", 0));
        var orphans = evaluate(List.of(11,19,21,29,31,39,41,42,43,44,45,46,47), 47, false, "unlimited");
        assertEquals(40, num(LocalScoring.score("shanxi", orphans), "base", 0));
    }

    @ParameterizedTest
    @CsvSource({"plus_5,11", "plus_10,16", "double,12", "none,6"})
    void premiumOnlyChangesDealerSharesBeforeCombiningLiability(String bonus, int share) {
        assertArrayEquals(new int[]{3 * share,-share,-share,-share}, ShanxiScoring.payments(0, 6, 0, bonus, -1));
        assertArrayEquals(new int[]{-share,share + 12,-6,-6}, ShanxiScoring.payments(1, 6, 0, bonus, -1));
        assertArrayEquals(new int[]{0,share + 12,-share - 12,0}, ShanxiScoring.payments(1, 6, 0, bonus, 2));
    }
}
