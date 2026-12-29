package cn.satori.mahjong;

import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;

import java.util.UUID;

/** World metadata for a local table. Only the server persists round boundaries. */
public final class TableBlockEntity extends BlockEntity {
    public final TableSession session = new TableSession(this);
    private final TableSaveData data = new TableSaveData();

    String pendingMatchSnapshot() { return data.pendingMatchSnapshot; }

    void checkpoint(TableSnapshot snapshot) {
        data.pendingMatchSnapshot = snapshot.encode();
        data.gameId = "salasasa:local";
        setChanged();
    }

    void clearMatch() {
        data.clearMatch();
        sync();
    }

    private void sync() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    public int chairAction(int chair) { return TableStatus.get(data.chairActions, chair); }
    public String seatLabel(int chair) { return data.seatLabels[chair]; }

    void updateChairs(int actions, String[] labels) {
        if (actions == data.chairActions && java.util.Arrays.equals(labels, data.seatLabels)) return;
        data.chairActions = actions;
        System.arraycopy(labels, 0, data.seatLabels, 0, 4);
        sync();
    }

    public TableBlockEntity(BlockPos pos, BlockState state) {
        super(SatoriMahjong.tableEntityType(), pos, state);
    }

    public String gameId() {
        return data.gameId;
    }

    public String roomLabel() { return data.roomLabel; }

    public String feltColor() {
        return data.feltColor;
    }

    public void setFeltColor(String color) {
        String next = color == null ? "" : color;
        if (data.feltColor.equals(next)) return;
        data.feltColor = next;
        sync();
    }

    public int botSeats() {
        return data.botSeats;
    }

    public int botTier(int chair) {
        return (data.botSeats >>> (chair * 4)) & 0xF;
    }

    void setBotSeats(int packed) {
        if (data.botSeats == packed) return;
        data.botSeats = packed;
        sync();
    }

    void label(String text) {
        if (data.roomLabel.equals(text)) return;
        data.roomLabel = text;
        sync();
    }

    @Override
    public void setRemoved() {
        if (level instanceof net.minecraft.server.level.ServerLevel)
            session.unload();
        super.setRemoved();
    }

    public void setBuilder(UUID id) {
        data.builder = id.toString();
        setChanged();
    }

    public boolean canEdit(UUID id) {
        return data.builder.equals(id.toString());
    }

    public void link(String id) {
        data.gameId = id;
        sync();
    }

    //? if >=1.21.6 {
    /*@Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        data.save(output);
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        data.load(input);
    }
    *///?} else {
    @Override
    protected void saveAdditional(CompoundTag output, HolderLookup.Provider registries) {
        super.saveAdditional(output, registries);
        data.save(output);
    }

    @Override
    protected void loadAdditional(CompoundTag input, HolderLookup.Provider registries) {
        super.loadAdditional(input, registries);
        data.load(input);
    }
    //?}

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        data.writeVisible(tag);
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
