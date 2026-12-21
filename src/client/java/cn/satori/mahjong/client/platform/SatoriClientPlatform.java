package cn.satori.mahjong.client.platform;

import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public interface SatoriClientPlatform {
    final class Holder {
        private static SatoriClientPlatform instance;
        private Holder() {}
    }

    static void init(SatoriClientPlatform platform) {
        Holder.instance = platform;
    }

    static SatoriClientPlatform get() {
        if (Holder.instance == null) {
            throw new IllegalStateException("SatoriClientPlatform not initialized");
        }
        return Holder.instance;
    }

    void sendToServer(CustomPacketPayload payload);

    boolean canSendToServer(CustomPacketPayload.Type<?> type);

    BakedModel getModel(ModelManager manager, ResourceLocation modelId);
}
