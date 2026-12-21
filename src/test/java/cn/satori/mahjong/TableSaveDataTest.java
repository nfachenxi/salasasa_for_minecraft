package cn.satori.mahjong;

import static org.junit.jupiter.api.Assertions.*;

import cn.salasasa.local.RoundCheckpoint;
import com.google.gson.JsonObject;
import java.math.BigInteger;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

class TableSaveDataTest {
    @Test void persistentTagHasPrivateBoundaryAndDismantlingClearsOnlyMatchFields() {
        var ids = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        var seats = new ArrayList<RoundCheckpoint.Seat>();
        var chairs = new HashMap<UUID, Integer>();
        for (int i = 0; i < 4; i++) {
            seats.add(new RoundCheckpoint.Seat(ids.get(i), 101 + i, "座位" + i,
                    i == 3 ? 2 : -1, i, 100, 5, List.of(), List.of(), 0, false));
            chairs.put(ids.get(i), 3 - i);
        }
        var round = new RoundCheckpoint("match", "beginner", new JsonObject(), BigInteger.TEN,
                2, 3, 0, 1, 0, 12, seats, List.of(), -1, 0, null);
        var snapshot = new TableSnapshot(round, ids.getFirst(), chairs, ids,
                Map.of(0, new TableSession.Bot(ids.getLast(), 2)), List.of(), 3, true, new JsonObject());
        var data = new TableSaveData();
        data.pendingMatchSnapshot = snapshot.encode();
        data.gameId = "salasasa:local";
        data.builder = ids.getFirst().toString();
        data.feltColor = "blue";
        data.botSeats = 2;
        data.chairActions = 0x1234;
        data.roomLabel = "对局中";
        for (int i = 0; i < 4; i++) data.seatLabels[i] = "玩家" + i;
        var visible = new CompoundTag();
        data.writeVisible(visible);
        assertFalse(visible.contains("round_checkpoint"));
        var tag = new CompoundTag();
        data.save(tag);
        var loaded = new TableSaveData();
        loaded.load(tag);
        assertEquals(data.gameId, loaded.gameId);
        assertEquals(data.roomLabel, loaded.roomLabel);
        assertEquals(data.botSeats, loaded.botSeats);
        assertEquals(data.chairActions, loaded.chairActions);
        assertArrayEquals(data.seatLabels, loaded.seatLabels);
        var restored = TableSnapshot.decode(loaded.pendingMatchSnapshot);
        assertEquals(snapshot, restored);
        assertTrue(restored.owns(ids.get(1), 2));
        assertFalse(restored.owns(ids.get(1), 1));
        assertFalse(restored.owns(UUID.randomUUID(), 2));
        assertFalse(restored.owns(ids.getLast(), 0));
        loaded.clearMatch();
        loaded.save(tag);
        assertFalse(tag.contains("round_checkpoint"));
        assertEquals("", tag.getString("game_id"));
        assertEquals(0, tag.getInt("bot_seats"));
        assertEquals(0, tag.getInt("chair_actions"));
        assertEquals(data.builder, tag.getString("builder"));
        assertEquals(data.feltColor, tag.getString("felt_color"));
    }
}
