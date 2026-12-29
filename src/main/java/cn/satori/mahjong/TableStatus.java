package cn.satori.mahjong;

import cn.salasasa.platform.RuleCatalog;
import com.google.gson.JsonObject;
import java.util.*;

/** Only public facts belong here. Never forward a room, player record or binding to the block. */
public record TableStatus(String phase, String mode, String tier, String rule, String sub,
                          int occupied, int capacity, int hands, int bots) {
    public static final int NONE = 0, ASK = 1, PENDING = 2, SHOWN = 3, LOCKED = 4,
            REMOVE = 5, SEAT_ONLY = 6, EMPTY = 7;
    static final int ALL_LOCKED = 0x4444;
    static final TableStatus LOBBY = new TableStatus("lobby", "personal", "", "", "", -1, 0, 0, 0);

    static int put(int packed, int seat, int value) {
        int shift = 4 * seat;
        return (packed & ~(15 << shift)) | (value << shift);
    }

    static int get(int packed, int seat) { return packed >>> (seat * 4) & 15; }

    private static String text(JsonObject j, String key) {
        var v = j.get(key);
        return v != null && v.isJsonPrimitive() && v.getAsJsonPrimitive().isString()
                && v.getAsString().length() <= 60 ? v.getAsString() : "";
    }

    private static int number(JsonObject j, String key, int fallback) {
        var v = j.get(key);
        if (v == null || !v.isJsonPrimitive() || !v.getAsJsonPrimitive().isNumber()) return fallback;
        try { return v.getAsBigDecimal().intValueExact(); }
        catch (RuntimeException invalid) { return fallback; }
    }

    static TableStatus parse(JsonObject j, boolean platform) {
        String phase = text(j, "phase"), mode = text(j, "mode");
        if (!Set.of("queue", "playing", "waiting").contains(phase)) return LOBBY;
        String tier = text(j, "tier"), rule = text(j, "room_rule"), sub = text(j, "sub_rule");
        int size = number(j, "capacity", 0);
        if (size < 2 || size > 4) size = 0;
        int count = number(j, "occupied", -1);
        if (count < 0 || count > size) count = -1;
        int hands = 0, bots = 0;
        if (platform && j.has("hands") && j.get("hands").isJsonArray()) {
            var values = j.getAsJsonArray("hands");
            for (int i = 0; i < Math.min(4, values.size()); i++) {
                if (!values.get(i).isJsonPrimitive()) continue;
                hands = put(hands, i, switch (values.get(i).getAsString()) {
                    case "ask" -> ASK;
                    case "pending" -> PENDING;
                    case "shown" -> SHOWN;
                    default -> NONE;
                });
            }
        }
        if (platform && j.has("bots") && j.get("bots").isJsonArray()) {
            var values = j.getAsJsonArray("bots");
            for (int i = 0; i < Math.min(size, values.size()); i++) {
                if (!values.get(i).isJsonPrimitive()) continue;
                bots = put(bots, i, switch (values.get(i).getAsString()) {
                    case "0" -> 1;
                    case "2" -> 2;
                    case "3" -> 3;
                    default -> 0;
                });
            }
        }
        return new TableStatus(phase, mode, tier, rule, sub, count, size, hands, bots);
    }

    static String family(String rule, String sub, int count) {
        return switch (rule) {
            case "guobiao", "GB" -> "国标麻将";
            case "riichi" -> count == 3 || sub.equals("riichi/sanma") ? "三人立直" : "立直麻将";
            case "sichuan" -> "四川麻将";
            case "qingque" -> "青雀";
            case "hongque" -> "虹雀";
            case "classical" -> "古典麻将";
            case "zhongyong" -> "中庸麻将";
            case "hongzhong" -> "红中麻将";
            case "nanchang" -> "南昌麻将";
            case "beijing" -> "北京麻将";
            case "shanghai" -> "上海麻将";
            case "shanxi" -> "山西扣点";
            case "wuhan" -> "武汉麻将";
            default -> "";
        };
    }

    private static String variant(String sub) {
        return switch (sub) {
            case "sichuan/doubles" -> "血战双打";
            case "sichuan/xueliu_exchange" -> "血流换三张";
            case "sichuan/xuezhan_exchange" -> "换三张";
            case "sichuan/standard" -> "血战到底";
            case RuleCatalog.NANCHANG_STANDARD -> "标准";
            case "nanchang/mil2026" -> "地方规";
            case "riichi/washizu" -> "鹫巢麻将";
            default -> "";
        };
    }

    static String local(String preset, boolean casual, boolean playing, int count) {
        var spec = RuleCatalog.requirePreset(preset);
        String variant = switch (preset) {
            case "beginner" -> "初级场";
            case "intermediate" -> "中级场";
            case "advanced" -> "高级场";
            case "mcrpl" -> "MCRPL";
            case "majsoul", "riichi_sanma" -> "雀魂规";
            case "riichi_washizu" -> "鹫巢麻将";
            case "tenhou", "sanma_tenhou" -> "天凤规";
            case "mleague" -> "M.League";
            default -> variant(spec.subRule());
        };
        return "本地对局 · " + (casual ? "休闲模式" : "竞技模式") + "\n"
                + join(family(spec.roomRule(), spec.subRule(), spec.seatCount()), variant,
                       playing ? "对局中" : "等候中", count + "/" + spec.seatCount());
    }

    String label(String knownPreset) {
        if (phase.equals("lobby")) return "联机大厅";
        boolean queue = phase.equals("queue");
        String group = switch (mode) {
            case "events" -> "赛事";
            case "custom" -> "自定义";
            case "match" -> switch (tier) {
                case "beginner" -> "初级场";
                case "intermediate" -> "中级场";
                case "advanced" -> "高级场";
                case "mcrpl" -> "MCRPL";
                case "elo" -> "Elo";
                default -> queue ? "" : "匹配场";
            };
            default -> "";
        };
        String title = join(queue ? "联机匹配" : "联机对局", group);
        String name = family(rule, sub, capacity);
        String variant = variant(sub);
        var spec = RuleCatalog.byPreset(knownPreset).orElse(null);
        if (spec != null && (rule.isEmpty() || rule.equals(spec.roomRule()))
                && (sub.isEmpty() || sub.equals(spec.subRule()))) {
            name = family(spec.roomRule(), spec.subRule(), spec.seatCount());
            if (variant.isEmpty()) variant = switch (knownPreset) {
                case "tenhou", "sanma_tenhou" -> "天凤规";
                case "majsoul", "riichi_sanma" -> "雀魂规";
                case "mleague" -> "M.League";
                default -> variant(spec.subRule());
            };
        }
        String state = switch (phase) {
            case "playing" -> "对局中";
            case "waiting" -> "等候中";
            case "queue" -> "匹配中";
            default -> "";
        };
        String detail = join(name, variant, state, occupied < 0 || capacity == 0 || queue ? "" : occupied + "/" + capacity);
        return detail.isEmpty() ? title : title + "\n" + detail;
    }

    private static String join(String... parts) {
        var result = new StringJoiner(" · ");
        for (String part : parts) if (!part.isEmpty()) result.add(part);
        return result.toString();
    }
}
