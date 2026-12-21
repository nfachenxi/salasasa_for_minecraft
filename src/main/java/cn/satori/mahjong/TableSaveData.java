package cn.satori.mahjong;

import net.minecraft.nbt.CompoundTag;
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
}
