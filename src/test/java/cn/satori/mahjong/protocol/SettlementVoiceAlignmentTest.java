package cn.satori.mahjong.protocol;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("loader")
class SettlementVoiceAlignmentTest {
    @Test
    void doraAndDuplicateWindsAlignToTheirRealFanRows() {
        var names = List.of("立直", "平和", "宝牌*2", "里宝牌*1");
        assertEquals(List.of("fan_rich", "fan_pinghu", "fan_dora3"), VoiceYakuEvents.events(names, 3));
        assertEquals(List.of("fan_rich", "fan_pinghu", "", "fan_dora3"),
                VoiceYakuEvents.aligned(names, 3));
        assertEquals(3, VoiceYakuEvents.doraCount(names));

        var doubleWind = List.of("自风·东", "场风·东", "立直");
        assertEquals(List.of("fan_doubledong", "fan_rich"), VoiceYakuEvents.events(doubleWind, 0));
        assertEquals(List.of("fan_doubledong", "", "fan_rich"),
                VoiceYakuEvents.aligned(doubleWind, 0));

        long dora = VoiceYakuEvents.doraCount(List.of("宝牌*5", "里宝牌*6", "赤宝牌*3"));
        assertEquals(14, dora);
        assertEquals(List.of("fan_dora13"), VoiceYakuEvents.events(List.of("双立直"), dora).subList(1, 2));
    }

    @Test
    void slotsPlaceUnmatchedVoiceClipsAndLimitAfterAlignedFans() {
        var slots = SettlementVoicePlan.eventSlots(
                List.of("fan_rich", "fan_pinghu", "", "fan_dora3"),
                List.of("fan_rich", "fan_pinghu", "fan_dora3"), "manguan");
        assertEquals(List.of("fan_rich", "fan_pinghu", "", "fan_dora3", "gameend.manguan"), slots);

        // Nagashi mangan has no hu_fan rows: its yaku voice and limit voice occupy the extra sequence.
        assertEquals(List.of("fan_liujumanguan", "gameend.manguan"),
                SettlementVoicePlan.eventSlots(List.of(), List.of("fan_liujumanguan"), "manguan"));

        // No limit voice still contributes a short transition slot instead of an out-of-range lookup.
        assertEquals(List.of("fan_rich", ""),
                SettlementVoicePlan.eventSlots(List.of("fan_rich"), List.of("fan_rich"), ""));
        assertEquals(List.of("gameend.manguan"),
                SettlementVoicePlan.eventSlots(null, null, "manguan"));
    }

    @Test
    void legacyPacketsAlignByFanNamesAndIgnoreMissingVoiceEvents() {
        var fans = List.of("立直", "平和", "宝牌*2", "里宝牌*1");
        assertEquals(List.of("fan_rich", "fan_pinghu", "", "fan_dora3"),
                VoiceYakuEvents.alignToFans(fans, List.of("fan_rich", "fan_pinghu", "fan_dora3")));
        assertEquals(List.of("fan_rich", "", "", "fan_dora3"),
                VoiceYakuEvents.alignToFans(fans, List.of("fan_rich", "fan_dora3")));
        assertEquals(List.of("", "", "", ""), VoiceYakuEvents.alignToFans(fans, List.of()));
    }

    @Test
    void timelineBoundsEmptyFansAndConsumesExtraStepsSafely() {
        var empty = new SettlementTimeline(0, List.of(), 80, 1f);
        assertEquals(0L, empty.fanRevealAtNs(-1));
        assertEquals(0L, empty.fanRevealAtNs(5));
        assertEquals(500_000_000L, empty.summaryAtNs());

        var nagashi = new SettlementTimeline(0, List.of(.8, 1.2), 80, 1f);
        assertEquals(0L, nagashi.fanRevealAtNs(0));
        assertEquals(880_000_000L + 1_280_000_000L, nagashi.extraStepNs());
        assertEquals(2_160_000_000L, nagashi.summaryAtNs());

        var aligned = new SettlementTimeline(4, List.of(.5, .6, 0.0, .7, .9), 80, 1f);
        assertEquals(580_000_000L, aligned.fanRevealAtNs(0));
        assertEquals(1_260_000_000L, aligned.fanRevealAtNs(1));
        assertEquals(1_760_000_000L, aligned.fanRevealAtNs(2));
        assertEquals(2_540_000_000L, aligned.fanRevealAtNs(3));
        assertEquals(980_000_000L, aligned.extraStepNs());
        assertEquals(3_520_000_000L, aligned.summaryAtNs());
    }
}
