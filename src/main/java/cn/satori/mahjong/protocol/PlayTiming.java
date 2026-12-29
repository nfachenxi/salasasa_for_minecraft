package cn.satori.mahjong.protocol;

/** Shared timing clamps for client animation speed and settlement voice spacing. */
public final class PlayTiming {
    public static final float DEFAULT_ANIMATION_SPEED = 1.0f;
    public static final float MIN_ANIMATION_SPEED = 0.5f;
    public static final float MAX_ANIMATION_SPEED = 2.0f;
    public static final int DEFAULT_VOICE_GAP_MS = 80;
    public static final int MIN_VOICE_GAP_MS = 0;
    public static final int MAX_VOICE_GAP_MS = 500;

    private PlayTiming() {}

    public static float clampAnimationSpeed(float value) {
        if (Float.isNaN(value)) return DEFAULT_ANIMATION_SPEED;
        return Math.clamp(value, MIN_ANIMATION_SPEED, MAX_ANIMATION_SPEED);
    }

    public static int clampVoiceGapMs(int value) {
        return Math.clamp(value, MIN_VOICE_GAP_MS, MAX_VOICE_GAP_MS);
    }

    public static float scaledSeconds(float seconds, float animationSpeed) {
        return seconds / clampAnimationSpeed(animationSpeed);
    }

    public static long scaledNanos(long nanos, float animationSpeed) {
        if (nanos <= 0) return nanos;
        return Math.round(nanos / (double) clampAnimationSpeed(animationSpeed));
    }
}
