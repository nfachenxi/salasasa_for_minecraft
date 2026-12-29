package cn.satori.mahjong;

import net.minecraft.nbt.CompoundTag;
//? if >=1.21.6 {
/*import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
*///?}
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Persistent table data. The client update tag must never contain the seed or the server snapshot. */
final class TableSaveData {
    String gameId = "", roomLabel = "", builder = "", feltColor = "";
    int botSeats, chairActions;
    final String[] seatLabels = {"", "", "", ""};
    String pendingMatchSnapshot = "";

    void clearMatch() {
        gameId = roomLabel = pendingMatchSnapshot = "";
        botSeats = chairActions = 0;
        Arrays.fill(seatLabels, "");
    }

    void writeVisible(CompoundTag output) {
        output.putString("room_label", roomLabel);
        output.putString("game_id", gameId);
        output.putString("felt_color", feltColor);
        output.putInt("bot_seats", botSeats);
        output.putInt("chair_actions", chairActions);
        for (int i = 0; i < 4; i++) output.putString("seat_status_" + i, seatLabels[i]);
    }

    //? if >=1.21.6 {
    /*    // ValueOutput has no byte-array writer; pack UTF-8 bytes into an int array with a length prefix.
    private static int[] packBytes(byte[] bytes) {
        int[] packed = new int[1 + (bytes.length + 3) / 4];
        packed[0] = bytes.length;
        for (int i = 0; i < bytes.length; i++)
            packed[1 + (i >> 2)] |= (bytes[i] & 0xFF) << ((i & 3) * 8);
        return packed;
    }

    private static byte[] unpackBytes(int[] packed) {
        if (packed == null || packed.length == 0) return new byte[0];
        int length = Math.max(0, Math.min(packed[0], (packed.length - 1) * 4));
        byte[] bytes = new byte[length];
        for (int i = 0; i < length; i++)
            bytes[i] = (byte) (packed[1 + (i >> 2)] >>> ((i & 3) * 8));
        return bytes;
    }

    void save(ValueOutput output) {
        output.putString("room_label", roomLabel);
        output.putString("game_id", gameId);
        output.putString("felt_color", feltColor);
        output.putInt("bot_seats", botSeats);
        output.putInt("chair_actions", chairActions);
        for (int i = 0; i < 4; i++) output.putString("seat_status_" + i, seatLabels[i]);
        output.putString("builder", builder);
        // Unlimited match histories may exceed NBT's 65535-byte string limit.
        if (!pendingMatchSnapshot.isEmpty())
            output.putIntArray("round_checkpoint", packBytes(pendingMatchSnapshot.getBytes(StandardCharsets.UTF_8)));
        else output.discard("round_checkpoint");
    }

    void load(ValueInput input) {
        roomLabel = input.getStringOr("room_label", "");
        gameId = input.getStringOr("game_id", "");
        builder = input.getStringOr("builder", "");
        feltColor = input.getStringOr("felt_color", "");
        botSeats = input.getIntOr("bot_seats", 0);
        chairActions = input.getIntOr("chair_actions", 0);
        for (int i = 0; i < 4; i++) seatLabels[i] = input.getStringOr("seat_status_" + i, "");
        pendingMatchSnapshot = new String(
                unpackBytes(input.getIntArray("round_checkpoint").orElse(new int[0])), StandardCharsets.UTF_8);
    }

    void save(CompoundTag output) {
        writeVisible(output);
        output.putString("builder", builder);
        if (!pendingMatchSnapshot.isEmpty())
            output.putByteArray("round_checkpoint", pendingMatchSnapshot.getBytes(StandardCharsets.UTF_8));
        else output.remove("round_checkpoint");
    }

    void load(CompoundTag input) {
        roomLabel = input.getString("room_label").orElse("");
        gameId = input.getString("game_id").orElse("");
        builder = input.getString("builder").orElse("");
        feltColor = input.getString("felt_color").orElse("");
        botSeats = input.getInt("bot_seats").orElse(0);
        chairActions = input.getInt("chair_actions").orElse(0);
        for (int i = 0; i < 4; i++) seatLabels[i] = input.getString("seat_status_" + i).orElse("");
        pendingMatchSnapshot = new String(
                input.getByteArray("round_checkpoint").orElse(new byte[0]), StandardCharsets.UTF_8);
    }
    *///?} else {
    void save(CompoundTag output) {
        writeVisible(output);
        output.putString("builder", builder);
        // Unlimited match histories may exceed NBT's 65535-byte string limit.
        if (!pendingMatchSnapshot.isEmpty())
            output.putByteArray("round_checkpoint", pendingMatchSnapshot.getBytes(StandardCharsets.UTF_8));
        else output.remove("round_checkpoint");
    }

    void load(CompoundTag input) {
        roomLabel = input.getString("room_label");
        gameId = input.getString("game_id");
        builder = input.getString("builder");
        feltColor = input.getString("felt_color");
        botSeats = input.getInt("bot_seats");
        chairActions = input.getInt("chair_actions");
        for (int i = 0; i < 4; i++) seatLabels[i] = input.getString("seat_status_" + i);
        pendingMatchSnapshot = new String(input.getByteArray("round_checkpoint"), StandardCharsets.UTF_8);
    }
    //?}
}
