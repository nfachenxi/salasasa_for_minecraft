package cn.satori.mahjong.protocol;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("loader")
class RoundResultVoiceTimingTest {
    @Test
    void fanRevealStepsFollowEachVoiceDurationAndConfiguredGap() {
        var timeline = new SettlementTimeline(2, List.of(1.2, .4), 80, 1f);
        assertEquals(1_280_000_000L, timeline.fanRevealAtNs(0));
        assertEquals(1_780_000_000L, timeline.fanRevealAtNs(1));
        assertEquals(2_280_000_000L, timeline.summaryAtNs());
        assertEquals(2_280_000_000L, timeline.revealFinishedNs());
        assertEquals(0, timeline.visibleFans(1_279_000_000L));
        assertEquals(1, timeline.visibleFans(1_280_000_000L));
        assertEquals(2, timeline.visibleFans(1_780_000_000L));
        assertEquals(2, timeline.visibleFans(5_000_000_000L));

        var widerGap = new SettlementTimeline(2, List.of(1.2, .4), 300, 1f);
        assertEquals(1_500_000_000L, widerGap.fanRevealAtNs(0));
        assertEquals(2_200_000_000L, widerGap.fanRevealAtNs(1));
    }

    @Test
    void animationSpeedScalesBaseStepsAndNeverShortensVoiceBoundSteps() {
        var fast = new SettlementTimeline(3, List.of(.4, 0.0, Double.NaN), 80, 2f);
        assertEquals(480_000_000L, fast.fanRevealAtNs(0), "Voice clip 0.4s + 80ms still leads a fast panel");
        assertEquals(730_000_000L, fast.fanRevealAtNs(1), "Missing audio uses the scaled 250ms base step");
        assertEquals(980_000_000L, fast.fanRevealAtNs(2), "Invalid audio duration also falls back safely");
        assertEquals(1_230_000_000L, fast.summaryAtNs());

        var slow = new SettlementTimeline(2, List.of(), 80, .5f);
        assertEquals(1_000_000_000L, slow.baseStepNs());
        assertEquals(1_000_000_000L, slow.fanRevealAtNs(0));
        assertEquals(2_000_000_000L, slow.fanRevealAtNs(1));
        assertEquals(3_000_000_000L, slow.summaryAtNs());
    }

    @Test
    void limitVoiceAndInvalidConfigurationStayBounded() {
        var withLimit = new SettlementTimeline(1, List.of(.5, 1.1), 80, 1f);
        assertEquals(580_000_000L, withLimit.fanRevealAtNs(0));
        assertEquals(1_180_000_000L, withLimit.extraStepNs());
        assertEquals(1_760_000_000L, withLimit.summaryAtNs());

        var emptyFans = new SettlementTimeline(0, Arrays.asList(0.0), 80, 1f);
        assertEquals(500_000_000L, emptyFans.summaryAtNs());
        assertEquals(1_000_000_000L, emptyFans.skipAnimationNs());

        var hostile = new SettlementTimeline(1, Arrays.asList(Double.POSITIVE_INFINITY, 1e9), 99_999, Float.NaN);
        assertEquals(500_000_000L, hostile.fanRevealAtNs(0));
        assertEquals(500_000_000L, hostile.extraStepNs());
        assertEquals(1_000_000_000L, hostile.summaryAtNs());

        var clampedSpeed = new SettlementTimeline(1, List.of(), 80, 0f);
        assertEquals(1_000_000_000L, clampedSpeed.baseStepNs());
        assertEquals(1_000_000_000L, clampedSpeed.rowRevealAtNs(0));
        assertEquals(2_000_000_000L, clampedSpeed.rowRevealAtNs(1));
    }
}
