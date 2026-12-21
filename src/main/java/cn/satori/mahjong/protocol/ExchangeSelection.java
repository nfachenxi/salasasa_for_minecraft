package cn.satori.mahjong.protocol;

import com.google.gson.*;
import java.util.*;

/** Maps selections of physical tiles to a legal exchange for the current decision. */
public final class ExchangeSelection {
    public interface Choices {
        String decisionId();
        List<Action> actions();
        Map<String, String> handSlots();
    }

    public record Action(
            String decisionId, String actionId, String type, String tile, JsonObject display) {
        public Action consumeSlots(Collection<String> slots) {
            var next = display.deepCopy();
            var selected = new JsonArray();
            slots.forEach(selected::add);
            next.add("consume_slot_ids", selected);
            return new Action(decisionId, actionId, type, tile, next);
        }
    }

    public static List<Integer> actionTiles(Action action) {
        List<Integer> result = new ArrayList<>();
        var event = action.display().getAsJsonObject("event");
        if (event == null) return List.of();
        if (event.has("consumed") && !action.type().equals("kakan"))
            event.getAsJsonArray("consumed").forEach(v -> result.add(TableLayout.tileId(v.getAsString())));
        else if (event.has("pai")) result.add(TableLayout.tileId(event.get("pai").getAsString()));
        return List.copyOf(result);
    }

    private String decisionId = "";
    private final LinkedHashMap<String, Integer> selected = new LinkedHashMap<>();

    public void synchronize(Choices view) {
        String id = view.decisionId();
        if (!id.equals(decisionId)) {
            selected.clear();
            decisionId = id;
        }
    }

    public boolean active(Choices view) {
        return view.actions().stream().anyMatch(a -> a.type().equals("exchange_three"));
    }

    private static List<Integer> tiles(Action action) {
        return actionTiles(action).stream().sorted().toList();
    }

    private static boolean contains(List<Integer> available, Collection<Integer> picked) {
        var remaining = new ArrayList<>(available);
        for (int tile : picked) if (!remaining.remove((Integer) tile)) return false;
        return true;
    }

    public boolean canToggle(Choices view, String key, int face) {
        if (selected.containsKey(key)) return true;
        var next = new ArrayList<>(selected.values());
        next.add(face);
        return view.actions().stream()
                .filter(a -> a.type().equals("exchange_three"))
                .anyMatch(a -> contains(tiles(a), next));
    }

    public void toggle(Choices view, String key, int face) {
        if (selected.containsKey(key)) selected.remove(key);
        else if (canToggle(view, key, face)) selected.put(key, face);
    }

    public Optional<Action> action(Choices view) {
        if (selected.size() != 3) return Optional.empty();
        var picked = selected.values().stream().sorted().toList();
        return view.actions().stream()
                .filter(a -> a.type().equals("exchange_three"))
                .filter(a -> tiles(a).equals(picked))
                .findFirst().map(a -> {
                    var slots = view.handSlots();
                    return a.consumeSlots(selected.keySet().stream().map(key -> Objects.requireNonNull(slots.get(key), "selected_hand_slot_missing")).toList());
                });
    }

    public boolean selected(String key) {
        return selected.containsKey(key);
    }

    public int size() {
        return selected.size();
    }
}
