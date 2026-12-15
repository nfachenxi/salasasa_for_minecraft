//? if neoforge {
/*package cn.satori.mahjong.client.neoforge;

import cn.satori.mahjong.SatoriMahjong;
import cn.satori.mahjong.client.GateClient;
import cn.satori.mahjong.client.SatoriClient;
import cn.satori.mahjong.client.TableRenderer;
import cn.satori.mahjong.client.platform.SatoriClientPlatform;
import cn.satori.mahjong.neoforge.NeoForgeSatoriMod;
import net.minecraft.client.Minecraft;
//? if <1.21.4 {
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.ModelEvent;
//?}
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.commands.Commands;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
//? if >=26.4 {
/^import net.minecraft.client.core.registries.ClientRegistries;
import net.neoforged.neoforge.client.event.RenderHudEvent;
import net.neoforged.neoforge.registries.RegisterEvent;
^///?} else {
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
//?}
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

@Mod(value = SatoriMahjong.MOD_ID, dist = Dist.CLIENT)
public final class NeoForgeSatoriClient {
    public NeoForgeSatoriClient(IEventBus modBus) {
        SatoriClientPlatform.init(new SatoriClientPlatform() {
            @Override
            public void sendToServer(CustomPacketPayload payload) {
                //? if >=1.21.5 {
                /^net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(payload);
                ^///?} else {
                PacketDistributor.sendToServer(payload);
                //?}
            }

            @Override
            public boolean canSendToServer(CustomPacketPayload.Type<?> type) {
                var conn = Minecraft.getInstance().getConnection();
                return conn != null && conn.hasChannel(type);
            }

            //? if <1.21.4 {
            @Override
            public BakedModel getModel(ModelManager manager, ResourceLocation modelId) {
                return manager.getModel(ModelResourceLocation.standalone(modelId));
            }
            //?}
        });

        NeoForgeSatoriMod.clientHostedStateHandler = SatoriClient::handleHostedState;
        NeoForgeSatoriMod.clientOpenHandler = SatoriClient.TABLES::open;
        NeoForgeSatoriMod.clientLobbyHandler = SatoriClient.TABLES::lobby;
        NeoForgeSatoriMod.clientLinkedHandler = SatoriClient.TABLES::linked;
        NeoForgeSatoriMod.clientExtraPayloads = GateClient::registerNeoForge;

        //? if <1.21.4 {
        modBus.addListener(NeoForgeSatoriClient::onRegisterAdditionalModels);
        //?}
        //? if >=26.4 {
        /^modBus.addListener(NeoForgeSatoriClient::onRegisterClient);
        ^///?} else {
        modBus.addListener(NeoForgeSatoriClient::onRegisterRenderers);
        //?}

        NeoForge.EVENT_BUS.addListener(NeoForgeSatoriClient::onClientTickPre);
        NeoForge.EVENT_BUS.addListener(NeoForgeSatoriClient::onClientTickPost);
        //? if >=26.4 {
        /^NeoForge.EVENT_BUS.addListener(NeoForgeSatoriClient::onRenderHud);
        ^///?} else {
        NeoForge.EVENT_BUS.addListener(NeoForgeSatoriClient::onRenderGui);
        //?}
        NeoForge.EVENT_BUS.addListener(NeoForgeSatoriClient::onDisconnect);
        NeoForge.EVENT_BUS.addListener(NeoForgeSatoriClient::onRegisterCommands);
    }

    //? if <1.21.4 {
    private static void onRegisterAdditionalModels(ModelEvent.RegisterAdditional event) {
        for (ResourceLocation id : SatoriClient.EXTRA_MODEL_IDS) {
            event.register(ModelResourceLocation.standalone(id));
        }
    }
    //?}

    //? if >=26.4 {
    /^private static void onRegisterClient(RegisterEvent event) {
        event.register(ClientRegistries.ENTITY_RENDERER, helper ->
                helper.register(SatoriMahjong.id("seat"),
                        (net.minecraft.client.renderer.entity.EntityRendererProvider<cn.satori.mahjong.TableSeatEntity>) NoopRenderer::new));
        event.register(ClientRegistries.BLOCK_ENTITY_RENDERER, helper ->
                helper.register(SatoriMahjong.id("table"),
                        (net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider<cn.satori.mahjong.TableBlockEntity, TableRenderer.State>) TableRenderer::new));
    }

    private static void onRenderHud(RenderHudEvent.Post event) {
        SatoriClient.onRenderHud(event.getGuiGraphics());
    }
    ^///?} else {
    private static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(SatoriMahjong.seatEntityType(), NoopRenderer::new);
        event.registerBlockEntityRenderer(SatoriMahjong.tableEntityType(), TableRenderer::new);
    }

    private static void onRenderGui(RenderGuiEvent.Post event) {
        SatoriClient.onRenderHud(event.getGuiGraphics());
    }
    //?}

    private static void onClientTickPre(ClientTickEvent.Pre event) {
        SatoriClient.onStartClientTick(Minecraft.getInstance());
    }

    private static void onClientTickPost(ClientTickEvent.Post event) {
        SatoriClient.onEndClientTick(Minecraft.getInstance());
    }

    private static void onDisconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        SatoriClient.onDisconnect();
    }

    private static void onRegisterCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("salasasa").executes(ctx -> SatoriClient.executeSalasasaCommand()));
    }
}
*///?}
