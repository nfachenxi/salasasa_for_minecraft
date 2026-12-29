package cn.satori.mahjong.client.mixin;

import cn.satori.mahjong.SatoriMahjong;
import cn.satori.mahjong.client.WashizuBloodHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.PostChain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

//? if <1.21.9 {
import cn.satori.mahjong.client.TableTilePass;
import cn.satori.mahjong.client.TableVisibility;
import com.mojang.logging.LogUtils;
import java.io.IOException;
//?} else {
/*import com.mojang.blaze3d.resource.CrossFrameResourcePool;
import java.util.Set;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
//? if >=26.3 {
/^import com.mojang.blaze3d.pipeline.RenderTarget;
^///?}
*///?}

@Mixin(GameRenderer.class)
abstract class TableTilePassMixin {
    //? if <1.21.9 {
    @Unique private PostChain satori$grayscale;
    @Unique private boolean satori$grayscaleFailed;

    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void satori$beginTiles(CallbackInfo ci) {
        TableVisibility.beginFrame();
        TableTilePass.beginFrame();
    }

    @Inject(
            method = "renderLevel",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V",
                            shift = At.Shift.AFTER))
    private void satori$drawTiles(CallbackInfo ci) {
        TableTilePass.render();
    }

    @Inject(method = "resize", at = @At("TAIL"))
    private void satori$resizeGrayscale(int width, int height, CallbackInfo ci) {
        if (satori$grayscale != null) satori$grayscale.resize(width, height);
    }

    @Inject(method = "reloadShaders", at = @At("HEAD"))
    private void satori$reloadGrayscale(CallbackInfo ci) {
        satori$closeGrayscale();
        satori$grayscaleFailed = false;
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void satori$closeTiles(CallbackInfo ci) {
        TableTilePass.close();
        satori$closeGrayscale();
    }

    @Unique
    private void satori$closeGrayscale() {
        if (satori$grayscale != null) satori$grayscale.close();
        satori$grayscale = null;
    }
    //?} else {
    /*@Shadow @Final private CrossFrameResourcePool resourcePool;
    //? if >=26.3 {
    /^@Shadow @Final private RenderTarget mainRenderTarget;
    ^///?}
    *///?}

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void satori$washizuCriticalView(CallbackInfo ci) {
        var mc = Minecraft.getInstance();
        if (!WashizuBloodHud.appliesTo(mc)) return;
        //? if <1.21.9 {
        if (satori$grayscaleFailed) return;
        var target = mc.getMainRenderTarget();
        if (satori$grayscale == null) {
            try {
                satori$grayscale = new PostChain(mc.getTextureManager(), mc.getResourceManager(), target,
                        SatoriMahjong.id("shaders/post/washizu_grayscale.json"));
                satori$grayscale.resize(target.width, target.height);
            } catch (IOException | RuntimeException failure) {
                satori$closeGrayscale();
                satori$grayscaleFailed = true;
                LogUtils.getLogger().error("Could not load the Washizu grayscale post chain", failure);
                return;
            }
        }
        try {
            satori$grayscale.process(0f);
        } finally {
            target.bindWrite(true);
        }
        //?} else {
        /*var chain = mc.getShaderManager().getPostChain(SatoriMahjong.id("washizu_grayscale"),
                Set.of(PostChain.MAIN_TARGET_ID));
        //? if >=26.3 {
        /^if (chain != null) chain.process(mainRenderTarget, resourcePool);
        ^///?} else {
        if (chain != null) chain.process(mc.getMainRenderTarget(), resourcePool);
        //?}
        *///?}
    }
}
