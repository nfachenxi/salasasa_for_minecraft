package cn.satori.mahjong.client;

import cn.satori.mahjong.SatoriMahjong;
import cn.satori.mahjong.protocol.PlayTiming;
import cn.satori.mahjong.protocol.VoiceCharacters;
import com.google.gson.*;

import java.nio.file.*;
import java.util.List;
import java.util.Set;

/** Client-side gameplay preferences aligned with Open Mahjong Unity ConfigManager. */
final class PlayPreferences {
    enum DeskProjection {
        ON, OFF;

        boolean showsDesk(boolean roomAllowsProjection) {
            return this == ON && roomAllowsProjection;
        }

        String label() {
            return net.minecraft.client.resources.language.I18n.get(
                    this == ON ? "salasasa.pref.desk_projection.on" : "salasasa.pref.desk_projection.off");
        }

        DeskProjection next() {
            return this == ON ? OFF : ON;
        }

        static DeskProjection read(JsonElement value) {
            if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) return ON;
            String mode = value.getAsString();
            // Preserve the desktop setting for old installs, including HUD-only.
            return "OFF".equalsIgnoreCase(mode) || "HUD".equalsIgnoreCase(mode) ? OFF : ON;
        }
    }

    enum ClaimStyle {
        MAJSOUL("salasasa.pref.claim.majsoul"),
        TENHOU("salasasa.pref.claim.tenhou");

        final String key;

        ClaimStyle(String key) {
            this.key = key;
        }

        String label() {
            return net.minecraft.client.resources.language.I18n.get(key);
        }

        ClaimStyle next() {
            return this == MAJSOUL ? TENHOU : MAJSOUL;
        }
    }

    enum AuraStyle {
        CHAMPAGNE_GOLD("salasasa.pref.aura.champagne", 0),
        ICE_BLUE("salasasa.pref.aura.ice_blue", 1),
        AMBER_WISPS("salasasa.pref.aura.amber", 2),
        MINIMALIST_GLOW("salasasa.pref.aura.minimal", 3);

        final String key;
        final int variantId;

        AuraStyle(String key, int variantId) {
            this.key = key;
            this.variantId = variantId;
        }

        String label() {
            return net.minecraft.client.resources.language.I18n.get(key);
        }

        AuraStyle next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    enum MouseShortcut {
        DOUBLE_CLICK("salasasa.pref.shortcut.double_click"),
        RIGHT_CLICK("salasasa.pref.shortcut.right_click"),
        NONE("salasasa.pref.shortcut.none");

        final String key;

        MouseShortcut(String key) {
            this.key = key;
        }

        String label() {
            return net.minecraft.client.resources.language.I18n.get(key);
        }

        /** Unity MoqieShortcutMode order: 0 双击, 1 右键, 2 无. */
        MouseShortcut nextMoqie() {
            return switch (this) {
                case DOUBLE_CLICK -> RIGHT_CLICK;
                case RIGHT_CLICK -> NONE;
                case NONE -> DOUBLE_CLICK;
            };
        }

        /** Unity AskOtherPassShortcutMode order: 0 右键, 1 双击, 2 无. */
        MouseShortcut nextPass() {
            return switch (this) {
                case RIGHT_CLICK -> DOUBLE_CLICK;
                case DOUBLE_CLICK -> NONE;
                case NONE -> RIGHT_CLICK;
            };
        }

        static MouseShortcut parse(String raw, MouseShortcut fallback) {
            if (raw == null) return fallback;
            for (var v : values()) if (v.name().equalsIgnoreCase(raw)) return v;
            return fallback;
        }
    }

    private static final Path FILE =
            SatoriMahjong.configPath().resolve("salasasa-play-prefs.json");
    private static ClaimStyle claimStyle = ClaimStyle.MAJSOUL;
    private static DeskProjection deskProjection = DeskProjection.ON;
    private static AuraStyle auraStyle = AuraStyle.CHAMPAGNE_GOLD;
    private static MouseShortcut moqieShortcut = MouseShortcut.DOUBLE_CLICK;
    private static MouseShortcut passShortcut = MouseShortcut.RIGHT_CLICK;
    private static boolean showGiveUpButton = false;
    private static boolean replayDoraHints;
    private static boolean confirmDiscard;
    private static String voiceCharacter = VoiceCharacters.DEFAULT;
    private static boolean genericCallVoices;
    private static boolean voiceYakuAnnouncer = true;
    private static boolean washizuCameraShake = true;
    private static float animationSpeed = PlayTiming.DEFAULT_ANIMATION_SPEED;
    private static int voiceGapMs = PlayTiming.DEFAULT_VOICE_GAP_MS;
    private static boolean loaded;

    private static final float[] ANIMATION_SPEED_STEPS = {.5f, .75f, 1f, 1.25f, 1.5f, 2f};
    private static final int[] VOICE_GAP_STEPS = {0, 40, 80, 120, 160, 240, 320, 500};

    private PlayPreferences() {}

    private static void ensureLoaded() {
        if (loaded) return;
        loaded = true;
        if (Files.exists(FILE)) {
            try {
                JsonObject o = JsonParser.parseString(Files.readString(FILE)).getAsJsonObject();
                deskProjection = DeskProjection.read(o.get(o.has("washizu_desk_projection")
                        ? "washizu_desk_projection" : "washizu_glass_display"));
                if (o.has("claim_style")) {
                    String s = o.get("claim_style").getAsString();
                    claimStyle = "TENHOU".equalsIgnoreCase(s) ? ClaimStyle.TENHOU : ClaimStyle.MAJSOUL;
                }
                if (o.has("aura_style")) {
                    String s = o.get("aura_style").getAsString();
                    for (var style : AuraStyle.values()) if (style.name().equalsIgnoreCase(s)) auraStyle = style;
                }
                if (o.has("moqie_shortcut")) {
                    moqieShortcut = MouseShortcut.parse(o.get("moqie_shortcut").getAsString(), MouseShortcut.DOUBLE_CLICK);
                }
                if (o.has("pass_shortcut")) {
                    passShortcut = MouseShortcut.parse(o.get("pass_shortcut").getAsString(), MouseShortcut.RIGHT_CLICK);
                }
                if (o.has("show_give_up_button")) {
                    showGiveUpButton = o.get("show_give_up_button").getAsBoolean();
                }
                if (o.has("replay_dora_hints")) replayDoraHints = o.get("replay_dora_hints").getAsBoolean();
                if (o.has("confirm_discard")) confirmDiscard = o.get("confirm_discard").getAsBoolean();
                voiceCharacter = VoiceCharacters.read(o.get("voice_character"));
                if (o.has("generic_call_voices")) genericCallVoices = o.get("generic_call_voices").getAsBoolean();
                if (o.has("washizu_camera_shake")) washizuCameraShake = o.get("washizu_camera_shake").getAsBoolean();
                if (o.has("voice_yaku_announcer")) voiceYakuAnnouncer = o.get("voice_yaku_announcer").getAsBoolean();
                if (o.has("animation_speed") && o.get("animation_speed").isJsonPrimitive()
                        && o.get("animation_speed").getAsJsonPrimitive().isNumber())
                    animationSpeed = PlayTiming.clampAnimationSpeed(o.get("animation_speed").getAsFloat());
                if (o.has("voice_gap_ms") && o.get("voice_gap_ms").isJsonPrimitive()
                        && o.get("voice_gap_ms").getAsJsonPrimitive().isNumber())
                    voiceGapMs = PlayTiming.clampVoiceGapMs(o.get("voice_gap_ms").getAsInt());
            } catch (Exception ignored) {}
        }
        ReactionTileAura.activeVariant = auraStyle.variantId;
    }

    private static void save() {
        try {
            Files.createDirectories(FILE.getParent());
            JsonObject o = new JsonObject();
            o.addProperty("claim_style", claimStyle.name());
            o.addProperty("washizu_desk_projection", deskProjection.name());
            o.addProperty("aura_style", auraStyle.name());
            o.addProperty("moqie_shortcut", moqieShortcut.name());
            o.addProperty("pass_shortcut", passShortcut.name());
            o.addProperty("show_give_up_button", showGiveUpButton);
            o.addProperty("replay_dora_hints", replayDoraHints);
            o.addProperty("confirm_discard", confirmDiscard);
            o.addProperty("voice_character", voiceCharacter);
            o.addProperty("generic_call_voices", genericCallVoices);
            o.addProperty("voice_yaku_announcer", voiceYakuAnnouncer);
            o.addProperty("washizu_camera_shake", washizuCameraShake);
            o.addProperty("animation_speed", animationSpeed);
            o.addProperty("voice_gap_ms", voiceGapMs);
            Files.writeString(FILE, new GsonBuilder().setPrettyPrinting().create().toJson(o) + "\n");
        } catch (Exception ignored) {}
    }

    static DeskProjection deskProjection() {
        ensureLoaded();
        return deskProjection;
    }

    static void toggleDeskProjection() {
        deskProjection = deskProjection().next();
        save();
    }

    static String voiceCharacter() {
        ensureLoaded();
        return voiceCharacter;
    }

    static void cycleVoiceCharacter(Set<String> available) {
        ensureLoaded();
        var ids = List.copyOf(available);
        voiceCharacter = ids.get((ids.indexOf(voiceCharacter) + 1) % ids.size());
        save();
    }

    static boolean genericCallVoices() {
        ensureLoaded();
        return genericCallVoices;
    }

    static void toggleGenericCallVoices() {
        ensureLoaded();
        genericCallVoices = !genericCallVoices;
        save();
    }

    static boolean voiceYakuAnnouncer() {
        ensureLoaded();
        return voiceYakuAnnouncer;
    }

    static void toggleVoiceYakuAnnouncer() {
        ensureLoaded();
        voiceYakuAnnouncer = !voiceYakuAnnouncer;
        save();
    }

    static boolean washizuCameraShake() {
        ensureLoaded();
        return washizuCameraShake;
    }

    static void toggleWashizuCameraShake() {
        washizuCameraShake = !washizuCameraShake();
        save();
    }

    static float animationSpeed() {
        ensureLoaded();
        return animationSpeed;
    }

    static void setAnimationSpeed(float speed) {
        ensureLoaded();
        animationSpeed = PlayTiming.clampAnimationSpeed(speed);
        save();
    }

    static void cycleAnimationSpeed() {
        ensureLoaded();
        for (float step : ANIMATION_SPEED_STEPS) {
            if (step > animationSpeed + .001f) {
                animationSpeed = step;
                save();
                return;
            }
        }
        animationSpeed = ANIMATION_SPEED_STEPS[0];
        save();
    }

    static String animationSpeedLabel() {
        return String.format(java.util.Locale.ROOT, "%.2fx", animationSpeed());
    }

    static int voiceGapMs() {
        ensureLoaded();
        return voiceGapMs;
    }

    static void setVoiceGapMs(int gap) {
        ensureLoaded();
        voiceGapMs = PlayTiming.clampVoiceGapMs(gap);
        save();
    }

    static void cycleVoiceGapMs() {
        ensureLoaded();
        for (int step : VOICE_GAP_STEPS) {
            if (step > voiceGapMs) {
                voiceGapMs = step;
                save();
                return;
            }
        }
        voiceGapMs = VOICE_GAP_STEPS[0];
        save();
    }

    static String voiceGapLabel() {
        return voiceGapMs() + "ms";
    }

    static ClaimStyle claimStyle() {
        ensureLoaded();
        return claimStyle;
    }

    static void toggleClaimStyle() {
        ensureLoaded();
        claimStyle = claimStyle.next();
        save();
    }

    static void setClaimStyle(ClaimStyle style) {
        ensureLoaded();
        if (style == null) return;
        claimStyle = style;
        save();
    }

    static AuraStyle auraStyle() {
        ensureLoaded();
        return auraStyle;
    }

    static void toggleAuraStyle() {
        ensureLoaded();
        auraStyle = auraStyle.next();
        ReactionTileAura.activeVariant = auraStyle.variantId;
        save();
    }

    static MouseShortcut moqieShortcut() {
        ensureLoaded();
        return moqieShortcut;
    }

    static void cycleMoqieShortcut() {
        ensureLoaded();
        moqieShortcut = moqieShortcut.nextMoqie();
        save();
    }

    static MouseShortcut passShortcut() {
        ensureLoaded();
        return passShortcut;
    }

    static void cyclePassShortcut() {
        ensureLoaded();
        passShortcut = passShortcut.nextPass();
        save();
    }

    static boolean showGiveUpButton() {
        ensureLoaded();
        return showGiveUpButton;
    }

    static void toggleShowGiveUpButton() {
        ensureLoaded();
        showGiveUpButton = !showGiveUpButton;
        save();
    }

    static boolean replayDoraHints() {
        ensureLoaded();
        return replayDoraHints;
    }

    static boolean confirmDiscard() {
        ensureLoaded();
        return confirmDiscard;
    }

    static void toggleConfirmDiscard() {
        ensureLoaded();
        confirmDiscard = !confirmDiscard;
        save();
    }

    static void toggleReplayDoraHints() {
        ensureLoaded();
        replayDoraHints = !replayDoraHints;
        save();
    }
}
