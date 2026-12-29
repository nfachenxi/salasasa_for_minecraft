package cn.satori.mahjong.protocol;

import static org.junit.jupiter.api.Assertions.*;

import cn.salasasa.platform.TableActionCatalog;
import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("loader")
class TableTransitionTimingTest {
    private static JsonArray events(String json) {
        return JsonParser.parseString(json).getAsJsonArray();
    }

    @Test
    void tileContactsUseTheMotionEndpointAndCallsWaitForTheirActionBeat() {
        assertEquals(.120f, TableTransition.TILE_CONTACT_DELAY);
        for (String type : List.of("chi", "pon", "daiminkan", "ankan", "kakan", "reach", "hu", "hora", "ryukyoku"))
            assertTrue(TableTransition.actionDelaySeconds(type) > 0, type);
        assertEquals(0f, TableTransition.actionDelaySeconds("dahai"));

        long start = 1_000_000_000L;
        var motion = new TableTransition(List.of(), List.of(),
                events("[{\"type\":\"dahai\",\"actor\":0},{\"type\":\"chi\",\"actor\":1,\"target\":0},"
                        + "{\"type\":\"reach\",\"actor\":2,\"target\":-1}]"),
                start, ProtocolTest.wall());
        var sounds = motion.sounds();
        assertEquals(List.of("tile.discard", "call.chi", "call.reach"),
                sounds.stream().map(TableScene.Sound::name).toList());
        assertEquals(start + 120_000_000L, sounds.get(0).at(), 2_000L);
        assertEquals(start + 144_000_000L + 200_000_000L, sounds.get(1).at(), 2_000L);
        assertEquals(start + 864_000_000L + 140_000_000L, sounds.get(2).at(), 2_000L);
        assertTrue(sounds.get(1).at() > start + 144_000_000L, "Call voice must not race ahead of its motion");
    }

    @Test
    void animationSpeedScalesMotionDurationsAndSoundOffsetsTogether() {
        long start = 1_000_000_000L;
        var fast = new TableTransition(List.of(), List.of(),
                events("[{\"type\":\"dahai\",\"actor\":0},{\"type\":\"chi\",\"actor\":1,\"target\":0},"
                        + "{\"type\":\"reach\",\"actor\":2,\"target\":-1}]"),
                start, ProtocolTest.wall(), 2f);
        var normal = new TableTransition(List.of(), List.of(),
                events("[{\"type\":\"dahai\",\"actor\":0},{\"type\":\"chi\",\"actor\":1,\"target\":0},"
                        + "{\"type\":\"reach\",\"actor\":2,\"target\":-1}]"),
                start, ProtocolTest.wall());
        assertEquals(start + 1_284_000_000L, normal.endsAt(), 2_000L);
        assertEquals(start + 642_000_000L, fast.endsAt(), 2_000L);
        var fastSounds = fast.sounds();
        assertEquals(start + 60_000_000L, fastSounds.get(0).at(), 2_000L);
        assertEquals(start + 72_000_000L + 100_000_000L, fastSounds.get(1).at(), 2_000L);
        assertEquals(start + 432_000_000L + 70_000_000L, fastSounds.get(2).at(), 2_000L);

        for (float bad : new float[] {0f, -3f}) {
            var safe = new TableTransition(List.of(), List.of(),
                    events("[{\"type\":\"dahai\",\"actor\":0}]"), start, ProtocolTest.wall(), bad);
            assertEquals(start + 288_000_000L, safe.endsAt(), 2_000L);
            assertEquals(start + 240_000_000L, safe.sounds().getFirst().at(), 2_000L);
        }
        var nanSpeed = new TableTransition(List.of(), List.of(),
                events("[{\"type\":\"dahai\",\"actor\":0}]"), start, ProtocolTest.wall(), Float.NaN);
        assertEquals(start + 150_000_000L, nanSpeed.endsAt(), 2_000L);
        assertEquals(start + 120_000_000L, nanSpeed.sounds().getFirst().at(), 2_000L);
        var slow = new TableTransition(List.of(), List.of(),
                events("[{\"type\":\"dahai\",\"actor\":0}]"), start, ProtocolTest.wall(), .5f);
        assertEquals(start + 288_000_000L, slow.endsAt(), 2_000L);
        assertEquals(start + 240_000_000L, slow.sounds().getFirst().at(), 2_000L);
    }

    @Test
    void openingTimelineStaysAlignedWithServerOpeningMillisAtAnySpeed() {
        long start = 2_000_000_000L;
        var wall = ProtocolTest.wall();
        var motion = new TableTransition(List.of(), List.of(),
                events("[{\"type\":\"start_kyoku\"}]"), start, wall, 2f);
        assertEquals(start + TableDice.openingMillis(wall.openingDice.size()) * 1_000_000L, motion.endsAt());
        assertTrue(motion.isOpening());
        assertFalse(motion.sounds().isEmpty());
        assertTrue(motion.sounds().stream().allMatch(sound -> sound.at() >= start));
    }

    @Test
    void announcementsSpeedUpAndKeepTheirFadeBeats() {
        long start = 5_000_000_000L;
        var transition = new TableTransition(List.of(), List.of(),
                events("[{\"type\":\"pon\",\"actor\":1,\"target\":0,\"announcement\":\"PENG\"}]"),
                start, ProtocolTest.wall(), 2f);
        var call = transition.announcements().getFirst();
        assertEquals(1, call.actor());
        assertEquals(TableActionCatalog.PENG, call.action());
        assertEquals(675_000_000L, call.durationNanos());
        assertEquals(.5f, call.opacity(start + 30_000_000L), .001f);
        assertEquals(0f, call.opacity(start + 675_000_000L));

        var normal = new TableAnnouncements.Call(1, TableActionCatalog.PENG, start);
        assertEquals(TableAnnouncements.DURATION, normal.durationNanos());
        assertEquals(.5f, normal.opacity(start + 60_000_000L), .001f);
    }
}
