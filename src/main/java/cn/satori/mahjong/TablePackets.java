package cn.satori.mahjong;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class TablePackets {
    private TablePackets() {}

    public record Leave() implements CustomPacketPayload {
        public static final Type<Leave> TYPE = new Type<>(SatoriMahjong.id("leave_seat"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Leave> CODEC =
                StreamCodec.unit(new Leave());

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
