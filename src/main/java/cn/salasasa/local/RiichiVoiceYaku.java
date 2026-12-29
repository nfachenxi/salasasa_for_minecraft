package cn.salasasa.local;

import cn.satori.mahjong.protocol.VoiceYakuEvents;
import com.google.gson.JsonArray;
import java.util.ArrayList;
import java.util.List;

/** Converts RiichiYaku settlement names to language-independent voice event keys. */
final class RiichiVoiceYaku {
    private RiichiVoiceYaku() {}

    private static List<String> names(JsonArray names) {
        var result = new ArrayList<String>(names.size());
        for (var raw : names)
            if (raw != null && raw.isJsonPrimitive() && raw.getAsJsonPrimitive().isString())
                result.add(raw.getAsString());
        return result;
    }

    static JsonArray events(JsonArray names, long dora) {
        return array(VoiceYakuEvents.events(names(names), dora));
    }

    static JsonArray aligned(JsonArray names, long dora) {
        return array(VoiceYakuEvents.aligned(names(names), dora));
    }

    private static JsonArray array(List<String> values) {
        var result = new JsonArray();
        for (String value : values) result.add(value);
        return result;
    }
}
