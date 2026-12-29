package cn.satori.mahjong;

import static org.junit.jupiter.api.Assertions.*;

import cn.salasasa.local.RoundCheckpoint;
import com.google.gson.JsonObject;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.CompoundTag;
//? if >=1.21.6 {
/*import net.minecraft.core.RegistryAccess;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
*///?}
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("loader")
class TableSaveDataTest {
    private TableSnapshot savedTable(String preset) {
        var ids = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        var seats = new ArrayList<RoundCheckpoint.Seat>();
        var chairs = new HashMap<UUID, Integer>();
        for (int i = 0; i < 4; i++) {
            seats.add(new RoundCheckpoint.Seat(ids.get(i), 101 + i, "座位" + i,
                    i == 3 ? 2 : -1, i, 100, 5, List.of(), List.of(), 0, false));
            chairs.put(ids.get(i), 3 - i);
        }
        var round = new RoundCheckpoint("match", preset, new JsonObject(), BigInteger.TEN,
                2, 3, 0, 1, 0, 12, seats, List.of(), -1, 0, null);
        return new TableSnapshot(round, ids.getFirst(), chairs, ids,
                Map.of(0, new TableSession.Bot(ids.getLast(), 2)), List.of(), 3, true, new JsonObject());
    }

    @Test void ownershipPreflightIsRepeatableAndFailedMountNeverOpensTheSession() {
        var saved = savedTable("majsoul");
        var data = new TableSaveData();
        data.pendingMatchSnapshot = saved.encode();
        UUID owner = saved.originalMatchSeats().getFirst();
        var inspection = TableSnapshot.inspect(data.pendingMatchSnapshot);
        assertEquals(TableSnapshot.Status.RESTORABLE, inspection.status());
        assertThrows(IllegalArgumentException.class,
                () -> inspection.snapshot().requireSeat(UUID.randomUUID(), 3));
        assertThrows(IllegalArgumentException.class,
                () -> inspection.snapshot().requireSeat(owner, 2));
        assertDoesNotThrow(() -> inspection.snapshot().requireSeat(owner, 3));

        var mounted = new HashSet<UUID>();
        assertFalse(TableSeating.mountAndOpen(() -> false,
                () -> fail("拒绝骑乘后不得启动引擎或申请区块保活"), () -> mounted.remove(owner)));
        assertThrows(IllegalStateException.class, () -> TableSeating.mountAndOpen(
                () -> mounted.add(owner), () -> { throw new IllegalStateException("无法打开牌桌"); },
                () -> mounted.remove(owner)));
        assertTrue(mounted.isEmpty());
        assertEquals(saved, TableSnapshot.inspect(data.pendingMatchSnapshot).snapshot());
    }

    @Test void washizuCheckpointIsRestorableAndKeepsRedOpaqueOption() {
        var ids = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        var seats = new ArrayList<RoundCheckpoint.Seat>();
        var chairs = new HashMap<UUID, Integer>();
        for (int i = 0; i < 4; i++) {
            seats.add(new RoundCheckpoint.Seat(ids.get(i), 101 + i, "座位" + i, -1, i, 25000, 5,
                    List.of(), List.of(), 0, false));
            chairs.put(ids.get(i), i);
        }
        var options = new JsonObject();
        options.addProperty("washizu_red_opaque", false);
        var round = new RoundCheckpoint("match", "riichi_washizu", options, BigInteger.TEN,
                1, 1, 0, 0, 0, 0, seats, List.of(), -1, 0, null);
        var saved = new TableSnapshot(round, ids.getFirst(), chairs, ids, Map.of(), List.of(), 0, true, options,
                Set.of(ids.getFirst()));
        var inspected = TableSnapshot.inspect(saved.encode());
        assertEquals(TableSnapshot.Status.RESTORABLE, inspected.status());
        assertFalse(inspected.snapshot().options().get("washizu_red_opaque").getAsBoolean());
        assertFalse(inspected.snapshot().round().options().get("washizu_red_opaque").getAsBoolean());
        assertEquals(Set.of(ids.getFirst()), inspected.snapshot().bloodExecutions());
    }

    @Test void retiredCheckpointCannotReserveSeatsAndCanBeClearedBeforeOpeningAnotherRoom() {
        var saved = savedTable("beginner");
        var data = new TableSaveData();
        data.pendingMatchSnapshot = saved.encode();
        var inspection = TableSnapshot.inspect(data.pendingMatchSnapshot);
        assertEquals(TableSnapshot.Status.HIDDEN, inspection.status());
        assertNull(inspection.snapshot());
        assertEquals(TableSnapshot.Status.CORRUPT, TableSnapshot.inspect("{broken").status());

        data.clearMatch();
        var tag = new CompoundTag();
        data.save(tag);
        assertFalse(tag.contains("round_checkpoint"));

        UUID host = saved.originalMatchSeats().getFirst();
        var lobby = new TableLobbyState();
        assertTrue(TableSeating.mountAndOpen(() -> true, () -> lobby.createLocal(host, host),
                () -> fail("候场房间可以创建时不得回滚座位")));
        assertTrue(lobby.created());
    }

    @Test void persistentTagHasPrivateBoundaryAndDismantlingClearsOnlyMatchFields() {
        var snapshot = savedTable("majsoul");
        var ids = snapshot.originalMatchSeats();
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
        assertInstanceOf(ByteArrayTag.class, tag.get("round_checkpoint"));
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
        assertEquals("", str(tag, "game_id"));
        assertEquals(0, num(tag, "bot_seats"));
        assertEquals(0, num(tag, "chair_actions"));
        assertEquals(data.builder, str(tag, "builder"));
        assertEquals(data.feltColor, str(tag, "felt_color"));
    }

    //? if >=1.21.6 {
    /*@Test void valueStorageWritesByteArrayTagAndInteroperatesAcrossVersions() {
        var snapshot = savedTable("majsoul");
        var data = new TableSaveData();
        data.gameId = "salasasa:local";
        data.roomLabel = "对局中";
        data.builder = snapshot.originalMatchSeats().getFirst().toString();
        data.feltColor = "blue";
        data.botSeats = 2;
        data.chairActions = 0x1234;
        for (int i = 0; i < 4; i++) data.seatLabels[i] = "玩家" + i;
        data.pendingMatchSnapshot = snapshot.encode();

        var holder = RegistryAccess.EMPTY;
        var reporter = ProblemReporter.DISCARDING;
        var output = TagValueOutput.createWithContext(reporter, holder);
        data.save(output);
        var tag = output.buildResult();
        var stored = assertInstanceOf(ByteArrayTag.class, tag.get("round_checkpoint"));
        assertArrayEquals(data.pendingMatchSnapshot.getBytes(StandardCharsets.UTF_8), stored.getAsByteArray());

        var viaValueInput = new TableSaveData();
        viaValueInput.load(TagValueInput.create(reporter, holder, tag));
        assertEquals(data.gameId, viaValueInput.gameId);
        assertEquals(data.roomLabel, viaValueInput.roomLabel);
        assertEquals(data.builder, viaValueInput.builder);
        assertEquals(data.feltColor, viaValueInput.feltColor);
        assertEquals(data.botSeats, viaValueInput.botSeats);
        assertEquals(data.chairActions, viaValueInput.chairActions);
        assertArrayEquals(data.seatLabels, viaValueInput.seatLabels);
        assertEquals(data.pendingMatchSnapshot, viaValueInput.pendingMatchSnapshot);

        var viaCompound = new TableSaveData();
        viaCompound.load(tag);
        assertEquals(data.pendingMatchSnapshot, viaCompound.pendingMatchSnapshot);

        var legacy = new CompoundTag();
        legacy.putString("game_id", "salasasa:local");
        legacy.putByteArray("round_checkpoint", data.pendingMatchSnapshot.getBytes(StandardCharsets.UTF_8));
        var restoredLegacy = new TableSaveData();
        restoredLegacy.load(TagValueInput.create(reporter, holder, legacy));
        assertEquals("salasasa:local", restoredLegacy.gameId);
        assertEquals(data.pendingMatchSnapshot, restoredLegacy.pendingMatchSnapshot);

        var cleared = new TableSaveData();
        var clearOutput = TagValueOutput.createWithContext(reporter, holder);
        cleared.save(clearOutput);
        assertFalse(clearOutput.buildResult().contains("round_checkpoint"));
    }
    *///?}

    private static String str(CompoundTag tag, String key) {
        //? if >=1.21.6 {
        /*return tag.getString(key).orElse("");
        *///?} else {
        return tag.getString(key);
        //?}
    }

    private static int num(CompoundTag tag, String key) {
        //? if >=1.21.6 {
        /*return tag.getInt(key).orElse(0);
        *///?} else {
        return tag.getInt(key);
        //?}
    }
}
