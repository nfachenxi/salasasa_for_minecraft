package cn.satori.mahjong.client.mixin;

//? if <1.21.9 {
import cn.satori.mahjong.client.TableVisibility;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.culling.Frustum;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class TableFrustumMixin {
    @Shadow private Frustum cullingFrustum;

    @Inject(method = "prepareCullFrustum", at = @At("RETURN"))
    private void satori$prepared(CallbackInfo ci) {
        TableVisibility.prepared(this.cullingFrustum);
    }
}
//?} else {
/*import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(LevelRenderer.class)
abstract class TableFrustumMixin {
}
*///?}
