//? if neoforge {
/*package cn.satori.mahjong.neoforge;

import cn.satori.mahjong.HostedPackets;
import cn.satori.mahjong.SatoriMahjong;
import cn.satori.mahjong.TablePackets;
import cn.satori.mahjong.platform.SatoriPlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.nio.file.Path;
import java.util.function.BiFunction;
import java.util.function.Consumer;

@Mod(SatoriMahjong.MOD_ID)
public final class NeoForgeSatoriMod {
    public static volatile Consumer<HostedPackets.State> clientHostedStateHandler = p -> {};
    public static volatile Consumer<TablePackets.Open> clientOpenHandler = p -> {};
    public static volatile Consumer<TablePackets.Lobby> clientLobbyHandler = p -> {};
    public static volatile Consumer<TablePackets.Linked> clientLinkedHandler = p -> {};
    public static volatile Consumer<PayloadRegistrar> clientExtraPayloads = r -> {};

    public NeoForgeSatoriMod(IEventBus modBus) {
        SatoriPlatform.init(new SatoriPlatform() {
            @Override
            public Path configDir() {
                return FMLPaths.CONFIGDIR.get();
            }

            @Override
            public String modVersion() {
                return ModList.get().getModContainerById(SatoriMahjong.MOD_ID)
                        .map(c -> c.getModInfo().getVersion().toString()).orElse("0.0.0");
            }

            @Override
            public String loaderName() {
                return "neoforge";
            }

            @Override
            public void sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
                PacketDistributor.sendToPlayer(player, payload);
            }

            @Override
            public <T extends BlockEntity> BlockEntityType<T> createBlockEntityType(
                    BiFunction<BlockPos, BlockState, T> factory, Block... blocks) {
                //? if >=1.21.2 {
                /^return new BlockEntityType<>(factory::apply, blocks);
                ^///?} else {
                return BlockEntityType.Builder.of(factory::apply, blocks).build(null);
                //?}
            }
        });

        modBus.addListener(NeoForgeSatoriMod::onRegister);
        modBus.addListener(NeoForgeSatoriMod::onRegisterPayloads);
        modBus.addListener(NeoForgeSatoriMod::onBuildCreativeTab);

        NeoForge.EVENT_BUS.addListener(NeoForgeSatoriMod::onRightClickBlock);
        NeoForge.EVENT_BUS.addListener(NeoForgeSatoriMod::onServerStopped);
        NeoForge.EVENT_BUS.addListener(NeoForgeSatoriMod::onServerTickPost);
    }

    private static void onRegister(RegisterEvent event) {
        if (event.getRegistryKey().equals(Registries.BLOCK)) {
            SatoriMahjong.registerAll();
        }
    }

    private static void onBuildCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().equals(CreativeModeTabs.FUNCTIONAL_BLOCKS)) {
            event.accept(SatoriMahjong.TABLE);
            event.accept(SatoriMahjong.SATORI_TABLE);
        }
    }

    private static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(HostedPackets.Request.TYPE, HostedPackets.Request.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) SatoriMahjong.handleHostedRequest(sp, payload);
                }));
        registrar.playToClient(HostedPackets.State.TYPE, HostedPackets.State.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> clientHostedStateHandler.accept(payload)));
        registrar.configurationToClient(HostedPackets.ClientSupport.TYPE, HostedPackets.ClientSupport.CODEC,
                (payload, ctx) -> {});
        registrar.playToClient(TablePackets.Lobby.TYPE, TablePackets.Lobby.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> clientLobbyHandler.accept(payload)));
        registrar.playToServer(TablePackets.Presence.TYPE, TablePackets.Presence.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) SatoriMahjong.handlePresence(sp, payload);
                }));
        registrar.playToClient(TablePackets.Open.TYPE, TablePackets.Open.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> clientOpenHandler.accept(payload)));
        registrar.playToClient(TablePackets.Linked.TYPE, TablePackets.Linked.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> clientLinkedHandler.accept(payload)));
        registrar.playToServer(TablePackets.Link.TYPE, TablePackets.Link.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) SatoriMahjong.handleLink(sp, payload);
                }));
        registrar.playToServer(TablePackets.Leave.TYPE, TablePackets.Leave.CODEC, (payload, ctx) ->
                ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) SatoriMahjong.handleLeave(sp);
                }));
        clientExtraPayloads.accept(registrar);
    }

    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        InteractionResult res = SatoriMahjong.onUseBlock(event.getEntity(), event.getLevel(), event.getHand(), event.getPos());
        if (res != InteractionResult.PASS) {
            event.setCancellationResult(res);
            event.setCanceled(true);
        }
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        SatoriMahjong.onServerStopped(event.getServer());
    }

    private static void onServerTickPost(ServerTickEvent.Post event) {
        SatoriMahjong.onEndServerTick(event.getServer());
    }
}
*///?}
