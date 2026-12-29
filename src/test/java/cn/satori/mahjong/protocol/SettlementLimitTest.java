package cn.satori.mahjong.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

class SettlementLimitTest {
    private static JsonObject packet() {
        return new JsonObject();
    }

    private static void assertValue(SettlementLimit.Value value, SettlementLimit.Rank rank, int multiplier) {
        assertEquals(rank, value.rank());
        assertEquals(multiplier, value.multiplier());
    }

    @Test
    void parsesEveryKnownLimitToken() {
        assertValue(SettlementLimit.resolve("riichi", packetWith("limit", "manguan")),
                SettlementLimit.Rank.MANGAN, 1);
        assertValue(SettlementLimit.resolve("riichi", packetWith("limit", "tiaoman")),
                SettlementLimit.Rank.HANEMAN, 1);
        assertValue(SettlementLimit.resolve("riichi", packetWith("limit", "beiman")),
                SettlementLimit.Rank.BAIMAN, 1);
        assertValue(SettlementLimit.resolve("riichi", packetWith("limit", "sanbeiman")),
                SettlementLimit.Rank.SANBAIMAN, 1);
        var kazoe = SettlementLimit.resolve("riichi", packetWith("limit", "leijiyiman"));
        assertValue(kazoe, SettlementLimit.Rank.KAZOE_YAKUMAN, 1);
        assertTrue(kazoe.isYakuman());
        assertFalse(kazoe.isMultipleYakuman());
        assertEquals("salasasa.ui.leijiyiman", kazoe.labelKey());
        for (int units = 1; units <= 6; units++) {
            var value = SettlementLimit.resolve("riichi", packetWith("limit", "yiman" + units));
            assertValue(value, SettlementLimit.Rank.YAKUMAN, units);
            assertTrue(value.isYakuman());
            assertEquals(units > 1, value.isMultipleYakuman());
            assertEquals(units == 1 ? "salasasa.ui.yakuman"
                    : units == 2 ? "salasasa.ui.yakuman_double" : "salasasa.ui.yakuman_multiple",
                    value.labelKey());
            assertEquals(units >= 3, value.labelUsesMultiplier());
        }
    }

    @Test
    void nagashiManganUsesItsDistributedManganLimitWithoutWinGong() {
        var packet = packetWith("limit", "manguan");
        packet.addProperty("hu_class", "ryuukyoku");
        packet.add("nagashi_mangan_winners", new com.google.gson.JsonArray());
        packet.getAsJsonArray("nagashi_mangan_winners").add(0);
        var value = SettlementLimit.resolve("riichi", packet);
        assertEquals(SettlementLimit.Rank.MANGAN, value.rank());
        assertFalse(SettlementLimit.triggersWinGong(value));
    }

    @Test
    void explicitLimitWinsOverStaleSupportingFields() {
        var packet = packetWith("limit", "sanbeiman");
        packet.addProperty("yakuman_multiplier", 3);
        packet.addProperty("han", 13);
        packet.addProperty("fu", 30);
        packet.addProperty("hu_score", 8000);
        assertEquals(SettlementLimit.Rank.SANBAIMAN, SettlementLimit.resolve("riichi", packet).rank());
    }

    @Test
    void yakumanMultiplierCoversMissingLimitAndClampsOutOfRangeValues() {
        for (int units = 1; units <= 6; units++) {
            var packet = packet();
            packet.addProperty("yakuman_multiplier", units);
            assertValue(SettlementLimit.resolve("riichi", packet), SettlementLimit.Rank.YAKUMAN, units);
        }
        var over = packet();
        over.addProperty("yakuman_multiplier", 9);
        assertValue(SettlementLimit.resolve("riichi", over), SettlementLimit.Rank.YAKUMAN, 6);
        var under = packet();
        under.addProperty("yakuman_multiplier", -2);
        under.addProperty("han", 5);
        under.addProperty("fu", 20);
        assertEquals(SettlementLimit.Rank.MANGAN, SettlementLimit.resolve("riichi", under).rank());
        var zero = packet();
        zero.addProperty("yakuman_multiplier", 0);
        assertNull(SettlementLimit.resolve("riichi", zero));
    }

    @Test
    void kazoeLimitFallbackTokensStayCompatibleWithScoringOptions() {
        // kazoe_limit=sanbaiman scoring emits the sanbeiman token; packet parser must keep it as sanbaiman.
        assertValue(SettlementLimit.resolve("riichi", packetWith("limit", "sanbeiman")),
                SettlementLimit.Rank.SANBAIMAN, 1);
        var legacy = packet();
        legacy.addProperty("han", 13);
        legacy.addProperty("fu", 30);
        assertValue(SettlementLimit.resolve("riichi", legacy), SettlementLimit.Rank.KAZOE_YAKUMAN, 1);
        assertTrue(SettlementLimit.triggersWinGong(SettlementLimit.resolve("riichi", legacy)));
        var oldCounted = packet();
        oldCounted.addProperty("han", 13);
        oldCounted.addProperty("fu", 20);
        assertValue(SettlementLimit.resolve("riichi", oldCounted), SettlementLimit.Rank.KAZOE_YAKUMAN, 1);
    }

    @Test
    void oldPacketWithoutLimitFallsBackToHanAndFu() {
        assertLimit(5, 20, SettlementLimit.Rank.MANGAN, 1);
        assertLimit(6, 20, SettlementLimit.Rank.HANEMAN, 1);
        assertLimit(8, 20, SettlementLimit.Rank.BAIMAN, 1);
        assertLimit(11, 20, SettlementLimit.Rank.SANBAIMAN, 1);
        assertLimit(13, 20, SettlementLimit.Rank.KAZOE_YAKUMAN, 1);
        assertLimit(3, 70, SettlementLimit.Rank.MANGAN, 1);
        assertLimit(4, 40, SettlementLimit.Rank.MANGAN, 1);
    }

    @Test
    void ordinaryHandsBelowManganReturnNoLimit() {
        assertLimit(3, 60, null, 0);
        assertLimit(4, 30, null, 0);
        assertLimit(2, 80, null, 0);
        assertLimit(1, 30, null, 0);
        var packet = packet();
        packet.addProperty("han", 4);
        packet.addProperty("fu", 30);
        packet.addProperty("hu_score", 1920);
        assertNull(SettlementLimit.resolve("riichi", packet));
    }

    @Test
    void oldPacketFallsBackToBaseScoreIncludingKiriageMangan() {
        assertScore(2000, SettlementLimit.Rank.MANGAN, 1);
        assertScore(3000, SettlementLimit.Rank.HANEMAN, 1);
        assertScore(4000, SettlementLimit.Rank.BAIMAN, 1);
        assertScore(6000, SettlementLimit.Rank.SANBAIMAN, 1);
        assertScore(8000, SettlementLimit.Rank.YAKUMAN, 1);
        assertScore(16000, SettlementLimit.Rank.YAKUMAN, 2);
        assertScore(48000, SettlementLimit.Rank.YAKUMAN, 6);
        assertScore(64000, SettlementLimit.Rank.YAKUMAN, 6);
        assertScore(1920, null, 0);
        var kiriage = packet();
        kiriage.addProperty("han", 4);
        kiriage.addProperty("fu", 30);
        kiriage.addProperty("hu_score", 2000);
        assertEquals(SettlementLimit.Rank.MANGAN, SettlementLimit.resolve("riichi", kiriage).rank());
    }

    @Test
    void unknownBlankAndMalformedTokensAreIgnoredSafely() {
        var unknown = packetWith("limit", "not-a-limit");
        unknown.addProperty("han", 5);
        unknown.addProperty("fu", 20);
        assertEquals(SettlementLimit.Rank.MANGAN, SettlementLimit.resolve("riichi", unknown).rank());

        var blank = packetWith("limit", "  ");
        blank.addProperty("yakuman_multiplier", 2);
        assertValue(SettlementLimit.resolve("riichi", blank), SettlementLimit.Rank.YAKUMAN, 2);

        var badYakuman = packetWith("limit", "yiman7");
        badYakuman.addProperty("yakuman_multiplier", 3);
        assertValue(SettlementLimit.resolve("riichi", badYakuman), SettlementLimit.Rank.YAKUMAN, 3);

        var wrongType = packet();
        wrongType.addProperty("limit", 5);
        wrongType.addProperty("yakuman_multiplier", "oops");
        wrongType.addProperty("han", "x");
        assertNull(SettlementLimit.resolve("riichi", wrongType));

        var nulls = packet();
        nulls.add("limit", com.google.gson.JsonNull.INSTANCE);
        nulls.add("hu_score", com.google.gson.JsonNull.INSTANCE);
        assertNull(SettlementLimit.resolve("riichi", nulls));
        assertNull(SettlementLimit.resolve("riichi", null));
    }

    @Test
    void nonRiichiChannelsNeverExposeALimitOrTriggerWinGong() {
        for (String channel : new String[]{"sichuan", "shanxi", "GB", "guobiao", "qingque", "hongque", ""}) {
            var packet = packetWith("limit", "yiman2");
            packet.addProperty("yakuman_multiplier", 3);
            packet.addProperty("han", 13);
            packet.addProperty("fu", 30);
            packet.addProperty("hu_score", 16000);
            assertNull(SettlementLimit.resolve(channel, packet), channel);
            assertNull(SettlementLimit.resolve(null, packet), channel);
            assertFalse(SettlementLimit.triggersWinGong(SettlementLimit.resolve(channel, packet)), channel);
        }
    }

    @Test
    void winGongFollowsResolvedYakumanLimitsOnly() {
        assertTrue(winGong(packetWith("limit", "leijiyiman")));
        for (int units = 1; units <= 6; units++)
            assertTrue(winGong(packetWith("limit", "yiman" + units)), "yiman" + units);
        var multiplier = packet();
        multiplier.addProperty("yakuman_multiplier", 2);
        assertTrue(winGong(multiplier));
        var counted = packet();
        counted.addProperty("han", 13);
        counted.addProperty("fu", 30);
        assertTrue(winGong(counted));
        assertFalse(winGong(packetWith("limit", "manguan")));
        assertFalse(winGong(packetWith("limit", "tiaoman")));
        assertFalse(winGong(packetWith("limit", "beiman")));
        assertFalse(winGong(packetWith("limit", "sanbeiman")));
        assertFalse(winGong(packet()));
        assertFalse(SettlementLimit.triggersWinGong(null));
    }

    private static boolean winGong(JsonObject packet) {
        return SettlementLimit.triggersWinGong(SettlementLimit.resolve("riichi", packet));
    }

    private static JsonObject packetWith(String key, String value) {
        var packet = packet();
        packet.addProperty(key, value);
        return packet;
    }

    private static void assertLimit(int han, int fu, SettlementLimit.Rank rank, int multiplier) {
        var packet = packet();
        packet.addProperty("han", han);
        packet.addProperty("fu", fu);
        var value = SettlementLimit.resolve("riichi", packet);
        if (rank == null) {
            assertNull(value, han + " han " + fu + " fu");
            return;
        }
        assertValue(value, rank, multiplier);
    }

    private static void assertScore(int score, SettlementLimit.Rank rank, int multiplier) {
        var packet = packet();
        packet.addProperty("hu_score", score);
        var value = SettlementLimit.resolve("riichi", packet);
        if (rank == null) {
            assertNull(value, score + " base score");
            return;
        }
        assertValue(value, rank, multiplier);
    }
}
