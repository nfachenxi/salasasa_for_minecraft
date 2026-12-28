package cn.salasasa.local;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class RiichiVoiceYakuTest {
    @Test
    void namesMatchEveryBundledYakuVoice() throws Exception {
        var pairs = """
                枪杠 qianggang
                岭上开花 lingshang
                海底捞月 haidi
                河底捞鱼 hedi
                自风·东 dong
                场风·南 nan
                自风·西 xi
                场风·北 bei
                役牌·中 zhong
                役牌·白 bai
                役牌·发 fa
                断幺九 duanyao
                一杯口 yibeikou
                平和 pinghu
                混全带幺九（门清） hunquandaiyaojiu
                一气通贯（食下） yiqitongguan
                三色同顺（门清） sansetongshun
                三色同刻 sansetongke
                三杠子 sangangzi
                对对和 duiduihu
                三暗刻 sananke
                小三元 xiaosanyuan
                混老头 hunlaotou
                七对子 qiduizi
                纯全带幺九（食下） chunquandaiyaojiu
                混一色（门清） hunyise
                二杯口 erbeikou
                清一色（食下） qingyise
                立直 rich
                双立直 drich
                门前清自摸和 tumo
                一发 yifa
                天和 tianhu
                地和 dihu
                大三元 dasanyuan
                四暗刻 sianke
                四暗刻单骑 siankedanqi
                字一色 ziyise
                绿一色 lvyise
                清老头 qinglaotou
                国士无双 guoshiwushuang
                国士无双十三面 guoshishisanmian
                大四喜 dasixi
                小四喜 xiaosixi
                四杠子 sigangzi
                九莲宝灯 jiulianbaodeng
                纯正九莲宝灯 chunzhengjiulianbaodeng
                流局满贯 liujumanguan
                """;
        Set<String> covered = new HashSet<>();
        for (String pair : pairs.split("\n")) {
            var parts = pair.split(" ");
            assertEquals(List.of("fan_" + parts[1]), events(0, parts[0]), parts[0]);
            covered.add("ichihime.fan_" + parts[1]);
        }
        for (String pair : List.of("东 dong", "南 nan", "西 xi", "北 bei")) {
            var parts = pair.split(" ");
            String voice = "fan_double" + parts[1];
            assertEquals(List.of(voice), events(0, "场风·" + parts[0], "自风·" + parts[0]));
            covered.add("ichihime." + voice);
        }
        for (int count = 1; count <= 13; count++) {
            String voice = "fan_dora" + count;
            assertEquals(List.of(voice), events(count));
            covered.add("ichihime." + voice);
        }
        assertEquals(List.of("fan_drich", "fan_dora13"), events(22, "双立直"));
        assertEquals(List.of("fan_dong", "fan_nan"), events(0, "自风·东", "场风·南"));
        assertEquals(List.of("fan_yanfan", "fan_gangzhen", "fan_wumenqi", "fan_yisesantongshun",
                        "fan_sanlianke", "fan_shierluotai", "fan_dachelun"),
                events(0, "燕返", "杠振", "五门齐", "一色三同顺", "三连刻", "十二落抬", "大车轮"));
        try (var resource = getClass().getResourceAsStream("/assets/mahjong_voices/sounds.json")) {
            assertNotNull(resource);
            var sounds = JsonParser.parseReader(new InputStreamReader(resource, StandardCharsets.UTF_8)).getAsJsonObject();
            assertEquals(65, covered.size());
            assertEquals(covered, new HashSet<>(sounds.keySet().stream()
                    .filter(key -> key.startsWith("ichihime.fan_")).toList()));
        }
    }

    private static List<String> events(long dora, String... names) {
        var json = new JsonArray();
        for (String name : names) json.add(name);
        return RiichiVoiceYaku.events(json, dora).asList().stream().map(JsonElement::getAsString).toList();
    }
}
