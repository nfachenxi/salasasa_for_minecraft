package cn.satori.mahjong.client.mixin;

import org.spongepowered.asm.mixin.Mixin;

//? if >=1.21.11 && <26.3 {
/*import cn.satori.mahjong.client.SubmitBufferSource.GlassShellGeometry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeCollector.CustomGeometryRenderer;
import net.minecraft.client.renderer.feature.CustomFeatureRenderer;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(CustomFeatureRenderer.class)
abstract class GlassShellBatchMixin {
    @Redirect(method = "render", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/SubmitNodeCollector$CustomGeometryRenderer;render(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;)V"))
    private void satori$renderShell(CustomGeometryRenderer geometry, PoseStack.Pose pose, VertexConsumer out,
                                   SubmitNodeCollection submits, MultiBufferSource.BufferSource buffers) {
        if (geometry instanceof GlassShellGeometry shell) {
            // The vanilla consumer can span orders or be reused for several submits in one order.
            // Reacquire it after every flush. Quad sorting stays inside this single shell layer.
            shell.render(pose, buffers.getBuffer(shell.type()));
            buffers.endBatch(shell.type());
        } else geometry.render(pose, out);
    }
}
*///?} else {
@Mixin(net.minecraft.client.renderer.GameRenderer.class)
abstract class GlassShellBatchMixin {}
//?}
