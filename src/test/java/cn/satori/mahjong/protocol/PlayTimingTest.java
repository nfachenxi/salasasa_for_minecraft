package cn.satori.mahjong.protocol;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("loader")
class PlayTimingTest {
    @Test
    void animationSpeedAndVoiceGapClampInvalidValues() {
        assertEquals(PlayTiming.DEFAULT_ANIMATION_SPEED, PlayTiming.clampAnimationSpeed(Float.NaN));
        assertEquals(PlayTiming.MIN_ANIMATION_SPEED, PlayTiming.clampAnimationSpeed(0f));
        assertEquals(PlayTiming.MIN_ANIMATION_SPEED, PlayTiming.clampAnimationSpeed(-4f));
        assertEquals(PlayTiming.MAX_ANIMATION_SPEED, PlayTiming.clampAnimationSpeed(99f));
        assertEquals(PlayTiming.MAX_ANIMATION_SPEED, PlayTiming.clampAnimationSpeed(Float.POSITIVE_INFINITY));
        assertEquals(PlayTiming.MIN_ANIMATION_SPEED, PlayTiming.clampAnimationSpeed(Float.NEGATIVE_INFINITY));
        assertEquals(.75f, PlayTiming.clampAnimationSpeed(.75f));

        assertEquals(PlayTiming.MIN_VOICE_GAP_MS, PlayTiming.clampVoiceGapMs(-30));
        assertEquals(PlayTiming.DEFAULT_VOICE_GAP_MS, PlayTiming.clampVoiceGapMs(80));
        assertEquals(PlayTiming.MAX_VOICE_GAP_MS, PlayTiming.clampVoiceGapMs(9_999));
    }

    @Test
    void scalingNeverDividesByZeroOrNaN() {
        assertEquals(1f, PlayTiming.scaledSeconds(2f, 2f), .0001f);
        assertEquals(4f, PlayTiming.scaledSeconds(2f, .5f), .0001f);
        assertEquals(4f, PlayTiming.scaledSeconds(2f, 0f), .0001f);
        assertEquals(2f, PlayTiming.scaledSeconds(2f, Float.NaN), .0001f);
        assertEquals(1_000_000_000L, PlayTiming.scaledNanos(1_000_000_000L, 1f));
        assertEquals(2_000_000_000L, PlayTiming.scaledNanos(1_000_000_000L, .5f));
        assertEquals(500_000_000L, PlayTiming.scaledNanos(1_000_000_000L, 2f));
        assertEquals(0L, PlayTiming.scaledNanos(0L, 0f));
    }
}
