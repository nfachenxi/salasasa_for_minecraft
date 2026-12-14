package cn.satori.mahjong.protocol;

import static cn.salasasa.platform.ProjectedWall.Replacement.*;
import static org.junit.jupiter.api.Assertions.*;
import cn.salasasa.platform.ProjectedWall;
import cn.satori.mahjong.protocol.TableScene.Tile;
import com.google.gson.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class RinshanTest {
    private static Tile find(List<Tile> frame, String key) {
        return frame.stream().filter(t -> t.key().equals(key)).findFirst().orElseThrow();
    }

    private static List<Tile> tiles(TableWall wall) {
        return new ArrayList<>(wall.remaining.stream().map(wall::tile).toList());
    }

    @Test void firstReplacementComesFromTheLoweredTileAndNeverReappears() {
        for (var rule : List.of(RINSHAN, SANMA_RINSHAN)) {
            int count = rule == RINSHAN ? 83 : 68;
            var wall = new ProjectedWall();
            wall.restore(rule, count, 0);
            var first = wall.frame(count);
            assertEquals(0, first.rinshanSlot);
            var lowered = first.tile(0);
            assertEquals(first.tile(1).y(), lowered.y(), .00001);
            assertEquals(TileGeometry.PITCH * TileGeometry.WALL_SCALE, first.tile(1).x() - lowered.x(), .00001);
            var before = tiles(first);
            wall.draw(true);
            var next = wall.frame(count - 1);
            assertEquals(0, next.drawnSlot(0));
            var after = tiles(next);
            after.add(TableLayout.handTile("hand-0-drawn", 0, 3, 10, 1, true, false));
            var events = JsonParser.parseString("[{type:tsumo,actor:0}]").getAsJsonArray();
            var motion = new TableTransition(before, after, events, 0, next);
            var source = find(motion.sample(0), "hand-0-drawn");
            assertEquals(lowered.x(), source.x());
            assertEquals(lowered.y(), source.y());
            assertEquals(-1, source.face());
            for (int m = 0; m < 200; m += 5)
                assertFalse(motion.sample(m * 1_000_000L).stream().anyMatch(t -> t.key().equals("wall-0")));
            for (int n = 1; n <= (rule == RINSHAN ? 4 : 8); n++) {
                var restored = new ProjectedWall();
                restored.restore(rule, count - n, n);
                var frame = restored.frame(count - n);
                assertEquals(-1, frame.rinshanSlot);
                assertFalse(frame.remaining.contains(0));
                assertEquals(wall.frame(count - n).remaining, frame.remaining);
                wall.draw(true);
            }
        }
    }

    @Test void openingSlidesBeforeDroppingAndSoundsOnceWhileColdJoinIsSilent() {
        for (var rule : List.of(RINSHAN, SANMA_RINSHAN)) {
            var wall = new ProjectedWall();
            int count = rule == RINSHAN ? 84 : 69;
            wall.restore(rule, count, 0);
            var frame = wall.frame(count);
            var target = tiles(frame);
            target.replaceAll(t -> t.key().equals("wall-4") ? t.pose(t.x(), t.y(), t.z(), t.yaw(), -90, 12) : t);
            var cues = JsonParser.parseString("[{type:start_kyoku}]").getAsJsonArray();
            var animation = new TableTransition(List.of(), target, cues, 0, frame);
            assertEquals(-1, find(animation.sample(3_599_000_000L), "wall-4").face());
            var top = TableLayout.wall(0, 0);
            for (int ms = 3500; ms <= 3900; ms += 5) {
                var sample = animation.sample(ms * 1_000_000L);
                var moving = find(sample, "wall-0");
                assertEquals(-1, moving.face());
                assertEquals(90, moving.pitch());
                assertEquals(frame.tile(1), find(sample, "wall-1"));
                if (ms <= 3740) assertEquals(top.y(), moving.y(), .00001);
                else assertEquals(frame.tile(0).x(), moving.x(), .00001);
                assertEquals(1, sample.stream().filter(t -> t.key().equals("wall-0")).count());
            }
            assertEquals(List.of(Rinshan.CONTACT_NS), animation.sounds().stream()
                    .filter(s -> s.name().equals("tile.rinshan")).map(TableScene.Sound::at).toList());
            assertEquals(12, find(animation.sample(Rinshan.CONTACT_NS), "wall-4").face());
            var scene = new TableScene();
            scene.updateProjected(UUID.randomUUID(), 1, target, null, null, frame, new JsonArray(), 0, true);
            assertEquals(target, scene.sample(0));
            assertTrue(scene.sounds(0, 4_000_000_000L).isEmpty());
        }
    }

    @Test void onlyRiichiMovesAndAllWindDirectionsSlideOutward() {
        for (var rule : List.of(PAIRED_TAIL, FRONT)) {
            var wall = new ProjectedWall();
            wall.restore(rule, 73, 0);
            assertEquals(TableLayout.wall(0, 0), wall.frame(73).tile(0));
        }
        for (int slot = 0; slot < 136; slot += 2) {
            var lower = TableLayout.wall(slot + 1, 0);
            var end = Rinshan.tile(slot, 1);
            assertEquals(lower.y(), end.y(), .00001);
            assertEquals(TileGeometry.PITCH * TileGeometry.WALL_SCALE,
                    Math.hypot(end.x() - lower.x(), end.z() - lower.z()), .00001);
        }
    }
}
