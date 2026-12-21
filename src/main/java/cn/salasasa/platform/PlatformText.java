package cn.salasasa.platform;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;

/** Localize known Salasasa protocol labels without translating player names or free text. */
public final class PlatformText {
    private record Catalog(Map<String, String> labels, Map<String, String> riichiYaku, Map<String, String> sichuanFan) {}
    private static final Catalog CATALOG = loadLabels();
    private static final Map<String, String> SOURCE_KEYS = CATALOG.labels();
    private static final Pattern MEASUREMENT = Pattern.compile("(-?\\d+(?:\\.\\d+)?)\\s*(秒|圈|枚|番|符|分)");
    private static final Pattern CLOCK = Pattern.compile("(.+) · 每步 (.+) 秒 · 每局 (.+) 秒");
    private static final List<String> TABLE_PRESETS = List.of(
            "国标初级", "国标中级", "国标高级", "立直 · 雀魂规", "立直 · 天凤规", "川麻 · 血战到底", "川麻 · 血战换三张", "山西扣点");

    private PlatformText() {}

    public static String tr(String key, Object... arguments) {
        return Component.translatable(key, arguments).getString();
    }

    /** Status lines can survive a language change while the table session stays connected. */
    public static Component statusLine(String text) {
        if (text == null || text.isEmpty()) return Component.empty();
        String key = StatusLabels.KEYS.get(text);
        return key == null ? notice(text) : Component.translatableWithFallback(key, text);
    }

    private static final class StatusLabels {
        static final Map<String,String> KEYS = load();

        private static Map<String,String> load() {
            var keys = new HashMap<String,String>();
            for (String namespace : List.of("salasasa_for_minecraft", "satori_mahjong")) {
                for (String locale : List.of("zh_cn", "en_us", "ja_jp")) {
                    String path = "/assets/" + namespace + "/lang/" + locale + ".json";
                    try (var stream = PlatformText.class.getResourceAsStream(path)) {
                        if (stream == null) continue;
                        var reader = new InputStreamReader(stream, StandardCharsets.UTF_8);
                        for (var entry : JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
                            String key = entry.getKey();
                            if (key.startsWith("salasasa.rooms.") || key.startsWith("salasasa.ui."))
                                keys.putIfAbsent(entry.getValue().getAsString(), key);
                        }
                    } catch (IOException ex) {
                        throw new UncheckedIOException(ex);
                    }
                }
            }
            return Map.copyOf(keys);
        }
    }

    private static Catalog loadLabels() {
        var result = new HashMap<String, String>();
        var riichi = new HashMap<String, String>();
        var sichuan = new HashMap<String, String>();
        try (var stream = PlatformText.class.getResourceAsStream("/assets/satori_mahjong/lang/zh_cn.json")) {
            if (stream == null) return new Catalog(Map.of(), Map.of(), Map.of());
            var source = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            for (var entry : source.entrySet()) {
                String key = entry.getKey();
                String value = entry.getValue().getAsString();
                if (key.startsWith("salasasa.")) result.putIfAbsent(value, key);
                if (key.startsWith("salasasa.riichi.yaku.")) riichi.put(value, key);
                if (key.startsWith("salasasa.sichuan.fan.")) sichuan.put(value, key);
            }
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
        return new Catalog(Map.copyOf(result), Map.copyOf(riichi), Map.copyOf(sichuan));
    }

    public static Component component(String source) {
        if (source == null) return Component.empty();
        String key = SOURCE_KEYS.get(source);
        return key == null ? Component.literal(source) : Component.translatableWithFallback(key, source);
    }

    /** Keep the translation key in server-to-client chat; resolve it in the recipient's language. */
    public static Component notice(String source) {
        if (source == null || SOURCE_KEYS.containsKey(source)) return component(source);
        int split = source.indexOf('：');
        if (split > 0) {
            String prefix = source.substring(0, split + 1);
            if (SOURCE_KEYS.containsKey(prefix)) return component(prefix).copy().append(component(source.substring(split + 1)));
        }
        return Component.literal(source);
    }

    public static String label(String source) {
        return component(source).getString();
    }

    public static String handPattern(String rule, String name) {
        int count = name.lastIndexOf('*');
        if (count > 0 && name.length() > count + 1 && name.substring(count + 1).chars().allMatch(Character::isDigit))
            return handPattern(rule, name.substring(0, count)) + " ×" + name.substring(count + 1);
        String key = switch (rule) {
            case "riichi" -> CATALOG.riichiYaku().get(name);
            case "sichuan", "SBR" -> CATALOG.sichuanFan().get(name);
            default -> null;
        };
        return key == null ? label(name) : tr(key);
    }

    /** The three built-in platform robot IDs have localized display names. Human names are opaque. */
    public static String playerName(int uid, String name) {
        String key = switch (uid) {
            case 0 -> "salasasa.ui.mahjong_robert";
            case 2 -> "salasasa.ui.tile_efficiency_robert";
            case 3 -> "salasasa.ui.high_performance_robert";
            default -> null;
        };
        return key == null ? name : tr(key);
    }

    public static String ruleFamily(String rule) {
        return Component.translatableWithFallback("salasasa.rule." + rule, label(rule)).getString();
    }

    public static String value(String source) {
        if (source == null) return "";
        if (source.equals("开启")) return tr("salasasa.rule.enabled");
        if (source.equals("关闭")) return tr("salasasa.rule.disabled");
        if (SOURCE_KEYS.containsKey(source)) return label(source);
        var match = MEASUREMENT.matcher(source);
        if (!match.matches()) return source;
        String unit = switch (match.group(2)) {
            case "秒" -> "seconds";
            case "圈" -> "rounds";
            case "枚" -> "tiles";
            case "番" -> "fan";
            case "符" -> "fu";
            default -> "points";
        };
        return Component.translatableWithFallback("salasasa.value." + unit, source, match.group(1)).getString();
    }

    private static final Map<String, String> DISPLAY = Map.ofEntries(
            Map.entry("等待入座", "salasasa.display.waiting"),
            Map.entry("本地对局", "salasasa.display.local"),
            Map.entry("休闲模式", "salasasa.display.casual"),
            Map.entry("竞技模式", "salasasa.display.competitive"),
            Map.entry("等候中", "salasasa.display.waiting_room"),
            Map.entry("对局中", "salasasa.display.playing"),
            Map.entry("联机大厅", "salasasa.display.lobby"),
            Map.entry("联机对局", "salasasa.display.online"),
            Map.entry("联机匹配", "salasasa.display.matching"),
            Map.entry("匹配中", "salasasa.display.queue"),
            Map.entry("自定义", "salasasa.display.custom"),
            Map.entry("赛事", "salasasa.display.events"),
            Map.entry("匹配场", "salasasa.display.ranked"),
            Map.entry("初级场", "salasasa.display.beginner"),
            Map.entry("中级场", "salasasa.display.intermediate"),
            Map.entry("高级场", "salasasa.display.advanced"),
            Map.entry("国标麻将", "salasasa.display.guobiao"),
            Map.entry("立直麻将", "salasasa.display.riichi"),
            Map.entry("三人立直", "salasasa.display.sanma"),
            Map.entry("四川麻将", "salasasa.display.sichuan"),
            Map.entry("青雀", "salasasa.display.qingque"),
            Map.entry("虹雀", "salasasa.display.hongque"),
            Map.entry("古典麻将", "salasasa.display.classical"),
            Map.entry("中庸麻将", "salasasa.display.zhongyong"),
            Map.entry("红中麻将", "salasasa.display.hongzhong"),
            Map.entry("南昌麻将", "salasasa.display.nanchang"),
            Map.entry("北京麻将", "salasasa.display.beijing"),
            Map.entry("上海麻将", "salasasa.display.shanghai"),
            Map.entry("山西扣点", "salasasa.rule.shanxi"),
            Map.entry("武汉麻将", "salasasa.display.wuhan"),
            Map.entry("血战双打", "salasasa.display.doubles"),
            Map.entry("换三张", "salasasa.display.exchange"),
            Map.entry("血流换三张", "salasasa.display.xueliu"),
            Map.entry("血战到底", "salasasa.display.xuezhan"),
            Map.entry("标准", "salasasa.display.standard"),
            Map.entry("地方规", "salasasa.display.regional"),
            Map.entry("天凤规", "salasasa.display.tenhou"),
            Map.entry("雀魂规", "salasasa.display.majsoul"));

    /** Older saved worlds store Chinese text on the block entity. Only translate the rules in it. */
    public static String tableLine(String line, int number) {
        String[] fields = line.split(" · ");
        if (DISPLAY.containsKey(fields[0])) {
            for (int i = 0; i < fields.length; i++) {
                String key = DISPLAY.get(fields[i]);
                if (key != null) fields[i] = tr(key);
            }
            return String.join(" · ", fields);
        }
        if (number == 0) {
            String live = "◎ 实时观战 · ", online = "在线房间 · ";
            if (line.startsWith(live)) return tr("salasasa.table.live", tableLine(line.substring(live.length()), 0));
            if (line.startsWith(online)) return tr("salasasa.table.public", tableLine(line.substring(online.length()), 0));
            for (String preset : TABLE_PRESETS) {
                if (line.equals(preset) || line.startsWith(preset + " · ")) return label(preset) + line.substring(preset.length());
            }
            return line;
        }
        if (number == 1) {
            var clock = CLOCK.matcher(line);
            return clock.matches() ? tr("salasasa.table.clock", value(clock.group(1)), clock.group(2), clock.group(3)) : line;
        }
        String[] pairs = line.split("　", -1);
        for (int i = 0; i < pairs.length; i++) {
            int space = pairs[i].indexOf(' ');
            if (space > 0) pairs[i] = label(pairs[i].substring(0, space)) + " " + value(pairs[i].substring(space + 1));
        }
        return String.join("　", pairs);
    }
}
