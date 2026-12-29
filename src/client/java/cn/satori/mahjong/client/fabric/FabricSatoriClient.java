//? if fabric {
package cn.satori.mahjong.client.fabric;

//? if >=26.1 {
/*import static net.fabricmc.fabric.api.client.command.v2.ClientCommands.literal;
*///?} else {
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;
//?}

import cn.satori.mahjong.HostedPackets;
import cn.satori.mahjong.SatoriMahjong;
import cn.satori.mahjong.client.SatoriClient;
import cn.satori.mahjong.client.TableRenderer;
import cn.satori.mahjong.client.platform.SatoriClientPlatform;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
//? if <1.21.4 {
import net.fabricmc.fabric.api.client.model.loading.v1.FabricBakedModelManager;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.resources.ResourceLocation;
//?}
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
//? if >=26.1 {
/*import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
*///?} else {
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
//?}
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class FabricSatoriClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        SatoriClientPlatform.init(new SatoriClientPlatform() {
            @Override
            public void sendToServer(CustomPacketPayload payload) {
                ClientPlayNetworking.send(payload);
            }

            @Override
            public boolean canSendToServer(CustomPacketPayload.Type<?> type) {
                return ClientPlayNetworking.canSend(type);
            }

            //? if <1.21.4 {
            @Override
            public BakedModel getModel(ModelManager manager, ResourceLocation modelId) {
                return ((FabricBakedModelManager) manager).getModel(modelId);
            }
            //?}
        });

        //? if <1.21.4 {
        ModelLoadingPlugin.register(context -> context.addModels(SatoriClient.EXTRA_MODEL_IDS));
        //?}

        ClientConfigurationNetworking.registerGlobalReceiver(HostedPackets.ClientSupport.TYPE, (packet, context) -> {});
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            if (!ClientPlayNetworking.canSend(HostedPackets.Request.TYPE)) {
                handler.getConnection().disconnect(
                        Component.translatable("salasasa.connection.server_channel_missing", SatoriClient.release()));
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(HostedPackets.State.TYPE, (packet, context) ->
                SatoriClient.handleHostedState(packet));

        EntityRendererRegistry.register(SatoriMahjong.seatEntityType(), NoopRenderer::new);
        BlockEntityRenderers.register(SatoriMahjong.tableEntityType(), TableRenderer::new);

        ClientTickEvents.START_CLIENT_TICK.register(SatoriClient::onStartClientTick);
        ClientTickEvents.END_CLIENT_TICK.register(SatoriClient::onEndClientTick);

        //? if >=26.1 {
        /*HudElementRegistry.addLast(SatoriMahjong.id("hud"), (graphics, tickCounter) -> SatoriClient.onRenderHud(graphics));
        *///?} else {
        HudRenderCallback.EVENT.register((graphics, tickCounter) -> SatoriClient.onRenderHud(graphics));
        //?}

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> SatoriClient.onDisconnect());
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> SatoriClient.onClientStopping());

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, access) ->
                dispatcher.register(literal("salasasa").executes(ctx -> SatoriClient.executeSalasasaCommand())));
    }
}
//?}
