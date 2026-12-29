package cn.satori.mahjong.protocol;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

/** Resolves the riichi hand-limit title included in settlement payloads. */
public final class SettlementLimit {
    public static final int MAX_YAKUMAN_MULTIPLIER = 6;

    public enum Rank {
        MANGAN,
        HANEMAN,
        BAIMAN,
        SANBAIMAN,
        KAZOE_YAKUMAN,
        YAKUMAN
    }

    public record Value(Rank rank, int multiplier) {
        public boolean isYakuman() {
            return rank == Rank.KAZOE_YAKUMAN || rank == Rank.YAKUMAN;
        }

        public boolean isMultipleYakuman() {
            return rank == Rank.YAKUMAN && multiplier > 1;
        }

        public String labelKey() {
            return switch (rank) {
                case MANGAN -> "salasasa.ui.mangan";
                case HANEMAN -> "salasasa.ui.haneman";
                case BAIMAN -> "salasasa.ui.baiman";
                case SANBAIMAN -> "salasasa.ui.sanbaiman";
                case KAZOE_YAKUMAN -> "salasasa.ui.leijiyiman";
                case YAKUMAN -> multiplier >= 3
                        ? "salasasa.ui.yakuman_multiple"
                        : multiplier == 2 ? "salasasa.ui.yakuman_double" : "salasasa.ui.yakuman";
            };
        }

        public boolean labelUsesMultiplier() {
            return rank == Rank.YAKUMAN && multiplier >= 3;
        }
    }

    private SettlementLimit() {}

    /**
     * Resolves only riichi settlement limits. Missing, blank, or unknown tokens fall back to {@code
     * yakuman_multiplier}, then {@code han}/{@code fu}, then the riichi base score in {@code hu_score}.
     */
    public static Value resolve(String channel, JsonObject packet) {
        if (!"riichi".equals(channel) || packet == null) return null;
        var explicit = parseToken(text(packet, "limit"));
        if (explicit != null) return explicit;
        int units = number(packet, "yakuman_multiplier");
        if (units > 0) return new Value(Rank.YAKUMAN, Math.min(MAX_YAKUMAN_MULTIPLIER, units));
        var derived = fromHanFu(number(packet, "han"), number(packet, "fu"));
        if (derived != null) return derived;
        return fromBaseScore(number(packet, "hu_score"));
    }

    public static boolean triggersWinGong(Value value) {
        return value != null && value.isYakuman();
    }

    static Value parseToken(String token) {
        if (token == null) return null;
        String normalized = token.trim();
        return switch (normalized) {
            case "manguan" -> new Value(Rank.MANGAN, 1);
            case "tiaoman" -> new Value(Rank.HANEMAN, 1);
            case "beiman" -> new Value(Rank.BAIMAN, 1);
            case "sanbeiman" -> new Value(Rank.SANBAIMAN, 1);
            case "leijiyiman" -> new Value(Rank.KAZOE_YAKUMAN, 1);
            default -> parseYakumanToken(normalized);
        };
    }

    private static Value parseYakumanToken(String token) {
        if (!token.startsWith("yiman")) return null;
        String suffix = token.substring("yiman".length());
        if (suffix.isEmpty() || suffix.length() > 1) return null;
        char digit = suffix.charAt(0);
        if (digit < '1' || digit > '0' + MAX_YAKUMAN_MULTIPLIER) return null;
        return new Value(Rank.YAKUMAN, digit - '0');
    }

    static Value fromHanFu(int han, int fu) {
        if (han >= 13) return new Value(Rank.KAZOE_YAKUMAN, 1);
        if (han >= 11) return new Value(Rank.SANBAIMAN, 1);
        if (han >= 8) return new Value(Rank.BAIMAN, 1);
        if (han >= 6) return new Value(Rank.HANEMAN, 1);
        if (han >= 5) return new Value(Rank.MANGAN, 1);
        if (han == 4 && fu >= 40) return new Value(Rank.MANGAN, 1);
        if (han == 3 && fu >= 70) return new Value(Rank.MANGAN, 1);
        return null;
    }

    static Value fromBaseScore(int score) {
        if (score >= 8000) {
            int units = Math.max(1, Math.min(MAX_YAKUMAN_MULTIPLIER, Math.round(score / 8000f)));
            return new Value(Rank.YAKUMAN, units);
        }
        if (score >= 6000) return new Value(Rank.SANBAIMAN, 1);
        if (score >= 4000) return new Value(Rank.BAIMAN, 1);
        if (score >= 3000) return new Value(Rank.HANEMAN, 1);
        if (score >= 2000) return new Value(Rank.MANGAN, 1);
        return null;
    }

    private static String text(JsonObject packet, String key) {
        JsonElement value = packet.get(key);
        if (value == null || value.isJsonNull() || !value.isJsonPrimitive()) return "";
        JsonPrimitive primitive = value.getAsJsonPrimitive();
        return primitive.isString() ? primitive.getAsString() : "";
    }

    private static int number(JsonObject packet, String key) {
        JsonElement value = packet.get(key);
        if (value == null || value.isJsonNull() || !value.isJsonPrimitive()) return 0;
        JsonPrimitive primitive = value.getAsJsonPrimitive();
        if (!primitive.isNumber() && !primitive.isString()) return 0;
        try {
            return (int) Double.parseDouble(primitive.getAsString());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }
}
