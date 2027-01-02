package cn.satori.mahjong.client.mixin;

import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;

//? if >=1.21.9 {
/*import cn.satori.mahjong.client.SubmitBufferSource;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
//? if >=26.3 {
/^import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.LevelRenderState;
^///?} else {
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.state.LevelRenderState;
//?}
*///?}

@Mixin(LevelRenderer.class)
abstract class WorldGlassSubmitMixin {
    //? if >=1.21.9 {
    /*@WrapMethod(method = "submitBlockEntities")
    private void satori$collectWorldGlass(PoseStack pose, LevelRenderState state,
            //? if >=26.3 {
            /^SubmitNodeCollector collector,
            ^///?} else {
            SubmitNodeStorage collector,
            //?}
            Operation<Void> original) {
        SubmitBufferSource.collectWorldGlass(collector, () -> original.call(pose, state, collector));
    }
    *///?}
}
