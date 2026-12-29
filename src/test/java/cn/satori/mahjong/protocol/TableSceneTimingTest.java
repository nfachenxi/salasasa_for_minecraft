package cn.satori.mahjong.protocol;

import static org.junit.jupiter.api.Assertions.*;

import cn.salasasa.platform.TableActionCatalog;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("loader")
class TableSceneTimingTest {
    private static BoardFixture view(long version) {
        JsonObject raw = ProtocolTest.projection(0);
        raw.addProperty("view_version", version);
        return new BoardFixture(raw, UUID.fromString(raw.get("game_id").getAsString()), 0);
    }

    private static JsonArray events(String json) {
        return JsonParser.parseString(json).getAsJsonArray();
    }

    @Test
    void backlogThresholdScalesWithClampedAnimationSpeed() {
        var scene = new TableScene();
        assertEquals(2_200_000_000L, scene.backlogLimitNs());
        scene.setAnimationSpeed(2f);
        assertEquals(1_100_000_000L, scene.backlogLimitNs());
        scene.setAnimationSpeed(.5f);
        assertEquals(4_400_000_000L, scene.backlogLimitNs());
        scene.setAnimationSpeed(0f);
        assertEquals(4_400_000_000L, scene.backlogLimitNs());
        scene.setAnimationSpeed(-1f);
        assertEquals(4_400_000_000L, scene.backlogLimitNs());
        scene.setAnimationSpeed(100f);
        assertEquals(1_100_000_000L, scene.backlogLimitNs());
        scene.setAnimationSpeed(Float.NaN);
        assertEquals(2_200_000_000L, scene.backlogLimitNs());
    }

    @Test
    void catchUpCompressesTheTimelineWithoutDroppingPendingSoundsOrAnnouncements() {
        var scene = new TableScene();
        long now = 30_000_000L;
        scene.update(view(1), new JsonArray(), 0);
        var pon = events("""
                [{"type":"pon","actor":1,"target":0,"announcement":"PENG","voice":"call.pon"}]
                """);
        for (int i = 2; i <= 10; i++) scene.append(view(i), pon, now);
        assertTrue(scene.animating(now));
        scene.catchUpLive(now);
        assertFalse(scene.animating(now), "Stale backlog completes the table transition");
        assertEquals(TableScene.layout(view(10)), scene.sample(now));
        var sounds = scene.sounds(0, now);
        assertEquals(9, sounds.size(), "Every queued call voice survives the fast-forward");
        assertTrue(sounds.stream().allMatch(sound -> sound.name().equals("call.pon") && sound.at() == now));
        var calls = scene.announcements(now);
        assertEquals(1, calls.size(), "The latest call per seat stays visible");
        assertEquals(now, calls.getFirst().at());
        assertEquals(TableActionCatalog.PENG, calls.getFirst().action());
    }

    @Test
    void prepareSettlementNeverReturnsANegativeTail() {
        var scene = new TableScene();
        long start = 10_000_000_000L;
        scene.update(view(1), new JsonArray(), 0);
        scene.append(view(2), events("[{\"type\":\"dahai\",\"actor\":0}]"), start);
        long tail = scene.prepareSettlement(start + 5_000_000_000L);
        assertEquals(0L, tail);
        assertFalse(scene.animating(start + 5_000_000_000L));
    }

    @Test
    void prepareSettlementFoldsStaleAudioAndReturnsRealTailForRecentMotion() {
        var scene = new TableScene();
        long now = 5_000_000_000L;
        scene.update(view(1), new JsonArray(), 0);
        var pon = events("""
                [{"type":"pon","actor":2,"target":0,"announcement":"PENG","voice":"call.pon"}]
                """);
        for (int i = 2; i <= 8; i++) scene.append(view(i), pon, now);
        assertEquals(0L, scene.prepareSettlement(now));
        assertFalse(scene.animating(now));
        var sounds = scene.sounds(0, now);
        assertEquals(7, sounds.size());
        assertTrue(sounds.stream().allMatch(sound -> sound.at() == now));
        assertEquals(1, scene.announcements(now).size());

        var recent = new TableScene();
        long start = 10_000_000_000L;
        recent.update(view(1), new JsonArray(), 0);
        recent.append(view(2), events("[{\"type\":\"tsumo\",\"actor\":0}]"), start);
        long tail = recent.prepareSettlement(start + 50_000_000L);
        assertEquals(150_000_000L - 50_000_000L, tail, 2_000L);
        assertTrue(recent.animating(start + 50_000_000L));
        assertEquals(start + 120_000_000L, recent.sounds(0, start + 120_000_000L).getFirst().at(), 2_000L);
    }

    @Test
    void sceneTransitionsUseScaledDurations() {
        var scene = new TableScene();
        long start = 10_000_000_000L;
        scene.setAnimationSpeed(2f);
        scene.update(view(1), new JsonArray(), 0);
        scene.append(view(2), events("[{\"type\":\"dahai\",\"actor\":0}]"), start);
        // .144s discard + .26s tidy hand reflow, both halved at 2x speed -> 202ms total.
        assertTrue(scene.animating(start + 201_000_000L));
        assertFalse(scene.animating(start + 203_000_000L));
        assertEquals(TableScene.layout(view(2)), scene.sample(start + 203_000_000L));
    }
}
