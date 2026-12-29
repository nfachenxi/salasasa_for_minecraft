package cn.satori.mahjong.protocol;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.jupiter.api.Test;

import java.util.*;

class OpeningDiceHudTest {
    private static JsonArray events(String json) {
        return JsonParser.parseString(json).getAsJsonArray();
    }

    private static BoardFixture view(long version) {
        JsonObject raw = ProtocolTest.projection(0);
        raw.addProperty("view_version", version);
        return new BoardFixture(raw, UUID.fromString(raw.get("game_id").getAsString()), 0);
    }

    @Test
    void doubleThrowHudShowsFirstThenBothThenTotalAndFades() {
        var rolls = List.of(List.of(2, 3), List.of(5, 6));
        assertFalse(OpeningDiceHud.sample(rolls, 1.44f).visible());
        var first = OpeningDiceHud.sample(rolls, 2.5f);
        assertTrue(first.visible());
        assertEquals(2, first.throwsCount());
        assertEquals(List.of(2, 3), first.first());
        assertTrue(first.second().isEmpty());
        assertEquals(5, first.total());
        assertFalse(first.totalReady());
        assertEquals(1f, first.alpha(), .0001f);
        var rollingSecond = OpeningDiceHud.sample(rolls, TableDice.SECOND_ROLL_START + .1f);
        assertTrue(rollingSecond.hasSecond());
        assertFalse(rollingSecond.totalReady(), "Total waits until the second throw settles");
        var second = OpeningDiceHud.sample(rolls, 4.1f);
        assertTrue(second.visible());
        assertEquals(List.of(2, 3), second.first());
        assertEquals(List.of(5, 6), second.second());
        assertEquals(16, second.total());
        assertTrue(second.totalReady());
        assertTrue(second.alpha() > .99f);
        var fading = OpeningDiceHud.sample(rolls, TableDice.DOUBLE_DEAL_START + TableDice.FADE_TIME / 2);
        assertTrue(fading.visible());
        assertTrue(fading.alpha() > .2f && fading.alpha() < .8f);
        assertFalse(OpeningDiceHud.sample(rolls,
                TableDice.DOUBLE_DEAL_START + TableDice.FADE_TIME + .001f).visible());
    }

    @Test
    void singleThrowHudStaysReadableUntilItsOwnDealAndFadeWindow() {
        var rolls = List.of(List.of(3, 4));
        assertFalse(OpeningDiceHud.sample(rolls, TableDice.ROLL_START - .001f).visible());
        var rolling = OpeningDiceHud.sample(rolls, TableDice.ROLL_START + .1f);
        assertTrue(rolling.visible());
        assertTrue(rolling.alpha() > .4f && rolling.alpha() < .6f);
        assertFalse(rolling.totalReady(), "Total waits until the single throw settles");
        var settled = OpeningDiceHud.sample(rolls, TableDice.SINGLE_DEAL_START - .01f);
        assertTrue(settled.visible());
        assertEquals(1, settled.throwsCount());
        assertEquals(List.of(3, 4), settled.first());
        assertTrue(settled.second().isEmpty());
        assertEquals(7, settled.total());
        assertTrue(settled.totalReady());
        assertEquals(1f, settled.alpha(), .0001f);
        assertFalse(OpeningDiceHud.sample(rolls,
                TableDice.SINGLE_DEAL_START + TableDice.FADE_TIME + .01f).visible());
    }

    @Test
    void malformedOrEmptyDiceListsHideTheHud() {
        assertFalse(OpeningDiceHud.sample((List<List<Integer>>) null, 2f).visible());
        assertFalse(OpeningDiceHud.sample(List.of(), 2f).visible());
        assertFalse(OpeningDiceHud.sample(List.of(List.of(0, 7)), 2f).visible());
        assertFalse(OpeningDiceHud.sample(List.of(List.of(2)), 2f).visible());
        assertFalse(OpeningDiceHud.sample(
                List.of(List.of(1, 2), List.of(3, 4), List.of(5, 6)), 2f).visible());
        assertFalse(OpeningDiceHud.sample(List.of(List.of(1, 2)), Float.NaN).visible());
    }

    @Test
    void sceneHudAppearsOnlyDuringTheOpeningAndClearsOnSnapshotReset() {
        var scene = new TableScene();
        scene.update(view(1), events("[{\"type\":\"start_kyoku\"}]"), 0);
        long end = TableDice.openingMillis(1) * 1_000_000L;
        assertFalse(scene.openingDiceHud(1_000_000_000L).visible());
        var settled = scene.openingDiceHud(2_500_000_000L);
        assertTrue(settled.visible());
        assertEquals(List.of(3, 2), settled.first());
        assertEquals(5, settled.total());
        assertTrue(scene.openingDealPending(2_500_000_000L));
        assertFalse(scene.openingDiceHud(5_000_000_000L).visible());
        assertFalse(scene.openingDiceHud(end).visible());
        assertFalse(scene.openingDealPending(end));
        scene.update(view(2), new JsonArray(), end + 1_000_000L);
        assertFalse(scene.openingDiceHud(end + 1_000_000L).visible());
    }

    @Test
    void countedWallForNonRiichiRulesNeverShowsADiceHud() {
        var wall = TableWall.projected(List.of(0, 1, 2), 2, 4, false);
        var scene = new TableScene();
        scene.updateProjected(UUID.randomUUID(), 1, List.of(), null, null, wall,
                events("[{\"type\":\"start_kyoku\"}]"), 0, true);
        assertTrue(scene.openingDealPending(2_000_000_000L));
        assertTrue(scene.dice(2_500_000_000L).isEmpty());
        assertFalse(scene.openingDiceHud(2_500_000_000L).visible());
        assertFalse(scene.openingDiceHud(TableDice.openingMillis(0) * 1_000_000L + 1).visible());
    }
}
