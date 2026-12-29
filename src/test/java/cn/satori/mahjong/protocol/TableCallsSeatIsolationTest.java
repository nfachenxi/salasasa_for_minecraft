package cn.satori.mahjong.protocol;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("loader")
class TableCallsSeatIsolationTest {
    @Test
    void concurrentSeatCallsStayLiveTogetherAndReplacingOneSeatKeepsTheOthers() {
        var slots = new VoiceSlots<String>();
        assertNull(slots.put(0, "seat0-pon"));
        assertNull(slots.put(1, "seat1-chi"));
        assertNull(slots.put(2, "seat2-kan"));
        assertEquals(3, slots.all().size());
        assertTrue(slots.anyActive("seat0-pon"::equals));
        assertTrue(slots.anyActive("seat1-chi"::equals));
        assertTrue(slots.anyActive("seat2-kan"::equals));

        var replaced = slots.put(1, "seat1-ron");
        assertEquals("seat1-chi", replaced, "TableCalls stops the replaced voice for this seat only");
        assertEquals("seat0-pon", slots.get(0));
        assertEquals("seat1-ron", slots.get(1));
        assertEquals("seat2-kan", slots.get(2));
        assertFalse(slots.anyActive("seat1-chi"::equals));
        assertTrue(slots.anyActive("seat0-pon"::equals));
        assertTrue(slots.anyActive("seat2-kan"::equals));
    }

    @Test
    void removingOneSeatDoesNotDropOtherSeatsAndClearRemovesEverything() {
        var slots = new VoiceSlots<String>();
        slots.put(0, "seat0");
        slots.put(1, "seat1");
        slots.put(2, "seat2");
        assertEquals("seat1", slots.put(1, null));
        assertNull(slots.get(1));
        assertEquals("seat0", slots.get(0));
        assertEquals("seat2", slots.get(2));
        assertEquals(2, slots.all().size());

        slots.clear();
        assertFalse(slots.anyActive(voice -> true));
        assertTrue(slots.all().isEmpty());
    }

    @Test
    void sharedAndOutOfRangeActorsUseOneSeparateSlot() {
        var slots = new VoiceSlots<String>();
        slots.put(-1, "system");
        assertEquals("system", slots.get(99));
        slots.put(0, "seat0");
        assertEquals("system", slots.put(5, "replacement"));
        assertEquals("replacement", slots.get(-5));
        assertEquals("seat0", slots.get(0));
        assertEquals(2, slots.all().size());
        assertTrue(slots.anyActive("seat0"::equals));
    }
}
