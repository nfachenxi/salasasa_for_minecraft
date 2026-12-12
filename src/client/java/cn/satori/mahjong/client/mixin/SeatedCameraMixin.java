package cn.satori.mahjong.client.mixin;

import cn.satori.mahjong.client.SeatedCamera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class SeatedCameraMixin {
    @Inject(method = "setCameraEntity", at = @At("HEAD"), cancellable = true)
    private void salasasa$keepTableCamera(Entity requested, CallbackInfo ci) {
        if (SeatedCamera.blocksCameraChange((Minecraft) (Object) this, requested)) ci.cancel();
    }
}
