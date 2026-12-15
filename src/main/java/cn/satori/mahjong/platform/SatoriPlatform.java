package cn.satori.mahjong.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.nio.file.Path;
import java.util.function.BiFunction;

public interface SatoriPlatform {
    final class Holder {
        private static SatoriPlatform instance;
        private Holder() {}
    }

    static void init(SatoriPlatform platform) {
        Holder.instance = platform;
    }

    static SatoriPlatform get() {
        if (Holder.instance == null) {
            throw new IllegalStateException("SatoriPlatform not initialized");
        }
        return Holder.instance;
    }

    static Path configDirOrDefault() {
        return Holder.instance != null ? Holder.instance.configDir() : Path.of("config");
    }

    static String versionOrDefault() {
        return Holder.instance != null ? Holder.instance.modVersion() : "0.0.0";
    }

    static String loaderOrDefault() {
        return Holder.instance != null ? Holder.instance.loaderName() : "unknown";
    }

    Path configDir();

    String modVersion();

    String loaderName();

    void sendToPlayer(ServerPlayer player, CustomPacketPayload payload);

    <T extends BlockEntity> BlockEntityType<T> createBlockEntityType(
            BiFunction<BlockPos, BlockState, T> factory, Block... blocks);
}
