package cn.satori.mahjong.protocol;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static java.util.Map.entry;

/** Maps riichi settlement yaku names to language-independent voice event keys. */
public final class VoiceYakuEvents {
    private static final String WIND_ORDER = "东南西北";
    private static final String[] WINDS = {"dong", "nan", "xi", "bei"};
    private static final Map<String, String> YAKU = Map.ofEntries(
            entry("枪杠", "qianggang"),
            entry("岭上开花", "lingshang"),
            entry("海底捞月", "haidi"),
            entry("河底捞鱼", "hedi"),
            entry("役牌·中", "zhong"),
            entry("役牌·白", "bai"),
            entry("役牌·发", "fa"),
            entry("断幺九", "duanyao"),
            entry("一杯口", "yibeikou"),
            entry("平和", "pinghu"),
            entry("混全带幺九", "hunquandaiyaojiu"),
            entry("一气通贯", "yiqitongguan"),
            entry("三色同顺", "sansetongshun"),
            entry("三色同刻", "sansetongke"),
            entry("三杠子", "sangangzi"),
            entry("对对和", "duiduihu"),
            entry("三暗刻", "sananke"),
            entry("小三元", "xiaosanyuan"),
            entry("混老头", "hunlaotou"),
            entry("七对子", "qiduizi"),
            entry("纯全带幺九", "chunquandaiyaojiu"),
            entry("混一色", "hunyise"),
            entry("二杯口", "erbeikou"),
            entry("清一色", "qingyise"),
            entry("立直", "rich"),
            entry("双立直", "drich"),
            entry("门前清自摸和", "tumo"),
            entry("一发", "yifa"),
            entry("天和", "tianhu"),
            entry("地和", "dihu"),
            entry("大三元", "dasanyuan"),
            entry("四暗刻", "sianke"),
            entry("四暗刻单骑", "siankedanqi"),
            entry("字一色", "ziyise"),
            entry("绿一色", "lvyise"),
            entry("清老头", "qinglaotou"),
            entry("国士无双", "guoshiwushuang"),
            entry("国士无双十三面", "guoshishisanmian"),
            entry("大四喜", "dasixi"),
            entry("小四喜", "xiaosixi"),
            entry("四杠子", "sigangzi"),
            entry("九莲宝灯", "jiulianbaodeng"),
            entry("纯正九莲宝灯", "chunzhengjiulianbaodeng"),
            entry("流局满贯", "liujumanguan"),
            // Local rules can supply these events in an external pack.
            entry("燕返", "yanfan"),
            entry("杠振", "gangzhen"),
            entry("五门齐", "wumenqi"),
            entry("一色三同顺", "yisesantongshun"),
            entry("三连刻", "sanlianke"),
            entry("十二落抬", "shierluotai"),
            entry("大车轮", "dachelun"));

    private VoiceYakuEvents() {}

    private static int wind(String name) {
        if (name.length() == 4 && (name.startsWith("自风·") || name.startsWith("场风·")))
            return WIND_ORDER.indexOf(name.charAt(3));
        return -1;
    }

    private static boolean doraName(String name) {
        return name.startsWith("宝牌*") || name.startsWith("里宝牌*")
                || name.startsWith("赤宝牌*") || name.startsWith("拔北宝牌*");
    }

    private static String yakuEvent(String name) {
        if (name.endsWith("（门清）") || name.endsWith("（食下）"))
            name = name.substring(0, name.length() - 4);
        String id = YAKU.get(name);
        return id == null ? "" : "fan_" + id;
    }

    /** Voice events in spoken order; dora is announced once after all named yaku. */
    public static List<String> events(List<String> names, long dora) {
        if (names == null || names.isEmpty()) {
            return dora > 0 ? List.of("fan_dora" + Math.min(13, dora)) : List.of();
        }
        Set<String> allNames = new HashSet<>(names);
        Set<Integer> announcedWinds = new HashSet<>();
        var result = new ArrayList<String>();
        for (String name : names) {
            if (name == null) continue;
            int wind = wind(name);
            if (wind >= 0) {
                if (!announcedWinds.add(wind)) continue;
                char face = WIND_ORDER.charAt(wind);
                boolean doubleWind = allNames.contains("自风·" + face) && allNames.contains("场风·" + face);
                result.add("fan_" + (doubleWind ? "double" : "") + WINDS[wind]);
                continue;
            }
            String event = yakuEvent(name);
            if (!event.isEmpty()) result.add(event);
        }
        if (dora > 0) result.add("fan_dora" + Math.min(13, dora));
        return List.copyOf(result);
    }

    /** One event per fan name ("" when that fan has no own voice); dora is attached to the last dora fan. */
    public static List<String> aligned(List<String> names, long dora) {
        if (names == null || names.isEmpty()) return List.of();
        Set<String> allNames = new HashSet<>(names);
        Set<Integer> announcedWinds = new HashSet<>();
        var result = new ArrayList<String>(Collections.nCopies(names.size(), ""));
        int lastDora = -1;
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            if (name == null) continue;
            if (doraName(name)) {
                lastDora = i;
                continue;
            }
            int wind = wind(name);
            if (wind >= 0) {
                if (!announcedWinds.add(wind)) continue;
                char face = WIND_ORDER.charAt(wind);
                boolean doubleWind = allNames.contains("自风·" + face) && allNames.contains("场风·" + face);
                result.set(i, "fan_" + (doubleWind ? "double" : "") + WINDS[wind]);
                continue;
            }
            result.set(i, yakuEvent(name));
        }
        if (dora > 0) {
            String doraEvent = "fan_dora" + Math.min(13, dora);
            if (lastDora >= 0) result.set(lastDora, doraEvent);
            else {
                // Legacy payloads without dora rows still keep the dora voice aligned to the last free slot.
                for (int i = result.size() - 1; i >= 0; i--) {
                    if (result.get(i).isEmpty()) {
                        result.set(i, doraEvent);
                        break;
                    }
                }
            }
        }
        return List.copyOf(result);
    }

    /** Total dora count encoded in fan names, used when matching legacy packets to spoken events. */
    public static long doraCount(List<String> names) {
        if (names == null) return 0;
        long total = 0;
        for (String name : names) {
            if (name == null || !doraName(name)) continue;
            int star = name.indexOf('*');
            if (star < 0 || star + 1 >= name.length()) continue;
            try {
                total += Math.max(0, Integer.parseInt(name.substring(star + 1).trim()));
            } catch (NumberFormatException ignored) {}
        }
        return total;
    }

    /** Aligns fan rows to the events actually present in a legacy payload. */
    public static List<String> alignToFans(List<String> fanNames, List<String> voiceYaku) {
        if (fanNames == null || fanNames.isEmpty()) return List.of();
        if (voiceYaku == null || voiceYaku.isEmpty())
            return List.copyOf(Collections.nCopies(fanNames.size(), ""));
        var candidates = new ArrayList<>(aligned(fanNames, doraCount(fanNames)));
        var remaining = new ArrayList<>(voiceYaku);
        for (int i = 0; i < candidates.size(); i++) {
            String event = candidates.get(i);
            if (!event.isEmpty() && remaining.remove(event)) continue;
            candidates.set(i, "");
        }
        return candidates;
    }
}
