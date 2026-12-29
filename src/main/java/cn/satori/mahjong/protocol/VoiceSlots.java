package cn.satori.mahjong.protocol;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

/** Per-seat voice bookkeeping so concurrent table calls never overwrite another seat's voice. */
public final class VoiceSlots<T> {
    private static final int SEATS = 4;
    private final Object[] slots = new Object[SEATS + 1];

    public static int slot(int actor) {
        return actor >= 0 && actor < SEATS ? actor : SEATS;
    }

    /** Stores a seat voice and returns the previous one so callers can stop it explicitly. */
    public T put(int actor, T voice) {
        int index = slot(actor);
        @SuppressWarnings("unchecked")
        T previous = (T) slots[index];
        slots[index] = voice;
        return previous;
    }

    @SuppressWarnings("unchecked")
    public T get(int actor) {
        return (T) slots[slot(actor)];
    }

    public boolean anyActive(Predicate<T> active) {
        for (Object slot : slots) {
            if (slot == null) continue;
            @SuppressWarnings("unchecked")
            T voice = (T) slot;
            if (active.test(voice)) return true;
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    public List<T> all() {
        var voices = new ArrayList<T>(SEATS + 1);
        for (Object slot : slots) if (slot != null) voices.add((T) slot);
        return List.copyOf(voices);
    }

    public void clear() {
        Arrays.fill(slots, null);
    }
}
