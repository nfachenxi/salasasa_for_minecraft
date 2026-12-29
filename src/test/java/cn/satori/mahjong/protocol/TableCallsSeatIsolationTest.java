package cn.satori.mahjong.protocol;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("loader")
class TableCallsSeatIsolationTest {
    @Test
    void voicesAreTrackedPerSeatWithoutOverwritingOtherActors() {
        var slots = new VoiceSlots<String>();
        slots.put(0, "seat0");
        slots.put(1, "seat1");
        assertEquals("seat0", slots.get(0));
        assertEquals("seat1", slots.get(1));
        assertTrue(slots.anyActive(voice -> voice.equals("seat0")));
        assertTrue(slots.anyActive(voice -> voice.equals("seat1")));

        slots.put(1, "seat1-new");
        assertEquals("seat0", slots.get(0), "A fast second actor must not overwrite seat 0");
        assertFalse(slots.anyActive("seat1"::equals));
        assertTrue(slots.anyActive("seat1-new"::equals));
        assertEquals(2, slots.all().size());
    }

    @Test
    void sharedAndOutOfRangeActorsUseOneSeparateSlotAndClearRemovesEverything() {
        var slots = new VoiceSlots<String>();
        slots.put(-1, "system");
        assertEquals("system", slots.get(99));
        slots.put(0, "seat0");
        slots.put(5, "replacement");
        assertEquals("replacement", slots.get(-5));
        assertEquals(2, slots.all().size());
        slots.put(-1, null);
        assertNull(slots.get(2));
        assertTrue(slots.anyActive("seat0"::equals));
        slots.clear();
        assertFalse(slots.anyActive(voice -> true));
        assertTrue(slots.all().isEmpty());
    }
}
