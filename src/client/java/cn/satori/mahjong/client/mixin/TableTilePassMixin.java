package cn.satori.mahjong.client.mixin;

import cn.satori.mahjong.SatoriMahjong;
import cn.satori.mahjong.client.WashizuBloodHud;
import cn.satori.mahjong.client.SeatedCamera;
import com.mojang.blaze3d.vertex.PoseStack;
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
import com.mojang.blaze3d.systems.RenderSystem;
import org.lwjgl.system.MemoryStack;
import java.util.Set;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
//? if >=26.3 {
/^import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
^///?} else {
import com.mojang.blaze3d.buffers.GpuBuffer;
//?}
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
    @Unique private static final Set<net.minecraft.resources.ResourceLocation> SATORI_BLOOD_TARGETS =
            Set.of(PostChain.MAIN_TARGET_ID);
    @Unique private static final net.minecraft.resources.ResourceLocation SATORI_BLOOD_EFFECT =
            SatoriMahjong.id("washizu_grayscale");
    //? if >=26.3 {
    /^@Shadow @Final private RenderTarget mainRenderTarget;
    ^///?}
    *///?}

    @Inject(method = "bobHurt", at = @At("RETURN"))
    //? if >=26.3 {
    /*private void satori$washizuShake(CameraRenderState camera, PoseStack pose, CallbackInfo ci) {
    *///?} else {
    private void satori$washizuShake(PoseStack pose, float partialTick, CallbackInfo ci) {
    //?}
        SeatedCamera.applyBloodShake(pose);
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void satori$washizuBloodView(CallbackInfo ci) {
        var mc = Minecraft.getInstance();
        if (!WashizuBloodHud.appliesTo(mc)) return;
        long now = System.nanoTime();
        float desaturation = WashizuBloodHud.worldDesaturation(now);
        float shock = WashizuBloodHud.worldShock(now);
        if (desaturation <= 0f && shock <= 0f) return;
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
            var pass = ((WashizuPostChainAccess) satori$grayscale).satori$passes().getFirst();
            var effect = ((WashizuPostPassAccess) pass).satori$effect();
            effect.safeGetUniform("Desaturation").set(desaturation);
            effect.safeGetUniform("Shock").set(shock);
            satori$grayscale.process(0f);
        } finally {
            target.bindWrite(true);
        }
        //?} else {
        /*var chain = mc.getShaderManager().getPostChain(SATORI_BLOOD_EFFECT, SATORI_BLOOD_TARGETS);
        if (chain == null) return;
        var pass = ((WashizuPostChainAccess) chain).satori$passes().getFirst();
        var uniforms = ((WashizuPostPassAccess) pass).satori$uniforms();
        var buffer = uniforms.get("WashizuConfig");
        if (buffer == null) return;
        // Vanilla's static block has no COPY_DST flag. The post pass owns and closes the replacement.
        if ((buffer.usage() & GpuBuffer.USAGE_COPY_DST) == 0) {
            var writable = RenderSystem.getDevice().createBuffer(() -> "Washizu blood grading",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 16L);
            uniforms.put("WashizuConfig", writable);
            buffer.close();
            buffer = writable;
        }
        try (var stack = MemoryStack.stackPush()) {
            var values = stack.malloc(16);
            values.putFloat(desaturation).putFloat(shock).putFloat(0f).putFloat(0f).flip();
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(buffer.slice(), values);
        }
        //? if >=26.3 {
        /^chain.process(mainRenderTarget, resourcePool);
        ^///?} else {
        chain.process(mc.getMainRenderTarget(), resourcePool);
        //?}
        *///?}
    }
}
