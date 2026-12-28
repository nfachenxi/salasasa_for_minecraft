package cn.salasasa.local;

import com.google.gson.JsonArray;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static java.util.Map.entry;

/** Converts RiichiYaku settlement names to language-independent voice event keys. */
final class RiichiVoiceYaku {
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

    private RiichiVoiceYaku() {}

    private static int wind(String name) {
        if (name.length() == 4 && (name.startsWith("自风·") || name.startsWith("场风·")))
            return WIND_ORDER.indexOf(name.charAt(3));
        return -1;
    }

    static JsonArray events(JsonArray names, long dora) {
        Set<String> allNames = new HashSet<>();
        names.forEach(name -> allNames.add(name.getAsString()));
        Set<Integer> announcedWinds = new HashSet<>();
        var result = new JsonArray();
        for (var raw : names) {
            String name = raw.getAsString();
            int wind = wind(name);
            if (wind >= 0) {
                if (!announcedWinds.add(wind)) continue;
                char face = WIND_ORDER.charAt(wind);
                boolean doubleWind = allNames.contains("自风·" + face) && allNames.contains("场风·" + face);
                result.add("fan_" + (doubleWind ? "double" : "") + WINDS[wind]);
                continue;
            }
            if (name.endsWith("（门清）") || name.endsWith("（食下）"))
                name = name.substring(0, name.length() - 4);
            String id = YAKU.get(name);
            if (id != null) result.add("fan_" + id);
        }
        if (dora > 0) result.add("fan_dora" + Math.min(13, dora));
        return result;
    }
}
