package cn.satori.mahjong.client.mixin;

import cn.satori.mahjong.client.SeatedCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Prevents the local player's own head/torso from obstructing their mahjong hand tiles
 * while seated at the table, without hiding them from other players or broadcast cameras.
 */
@Mixin(EntityRenderDispatcher.class)
abstract class SeatedLocalPlayerMixin {
    //? if >=26.3 {
    /*@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private <E extends Entity> void satori$hideSelfWhenSeated(E entity, Frustum frustum,
                                                              double camX, double camY, double camZ, float partialTick,
                                                              CallbackInfoReturnable<Boolean> cir) {
        Minecraft mc = Minecraft.getInstance();
        if (entity == mc.player && SeatedCamera.isLocalView(mc)) {
            cir.setReturnValue(false);
        }
    }
    *///?} else {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private <E extends Entity> void satori$hideSelfWhenSeated(E entity, Frustum frustum,
                                                              double camX, double camY, double camZ,
                                                              CallbackInfoReturnable<Boolean> cir) {
        Minecraft mc = Minecraft.getInstance();
        if (entity == mc.player && SeatedCamera.isLocalView(mc)) {
            cir.setReturnValue(false);
        }
    }
    //?}
}
