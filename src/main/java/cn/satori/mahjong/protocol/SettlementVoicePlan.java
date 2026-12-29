package cn.satori.mahjong.protocol;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Aligns per-fan voice slots with the settlement timeline without assuming equal fan and voice counts. */
public final class SettlementVoicePlan {
    private SettlementVoicePlan() {}

    /**
     * Returns one slot per fan row, then any leftover yaku clips, then a final limit slot. Empty slots mean
     * the row has no own voice clip and use the timeline's short transition step.
     */
    public static List<String> eventSlots(List<String> fanEvents, List<String> voiceYaku, String limit) {
        var remaining = new LinkedHashMap<String, Integer>();
        var ordered = new ArrayList<String>();
        if (voiceYaku != null)
            for (String event : voiceYaku) {
                if (event == null || event.isEmpty()) continue;
                ordered.add(event);
                remaining.merge(event, 1, Integer::sum);
            }
        var slots = new ArrayList<String>();
        if (fanEvents != null)
            for (String event : fanEvents) {
                if (event != null && !event.isEmpty() && remaining.getOrDefault(event, 0) > 0) {
                    slots.add(event);
                    remaining.merge(event, -1, Integer::sum);
                } else slots.add("");
            }
        for (String event : ordered)
            if (remaining.merge(event, -1, Integer::sum) >= 0) slots.add(event);
        slots.add(limit == null || limit.isEmpty() ? "" : "gameend." + limit);
        return List.copyOf(slots);
    }
}
