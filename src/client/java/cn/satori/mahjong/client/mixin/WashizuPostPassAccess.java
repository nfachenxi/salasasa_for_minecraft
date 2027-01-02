package cn.satori.mahjong.client.mixin;

import net.minecraft.client.renderer.PostPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
//? if <1.21.9 {
import net.minecraft.client.renderer.EffectInstance;
//?} else {
/*import java.util.Map;
//? if >=26.3 {
/^import com.mojang.renderpearl.api.buffers.GpuBuffer;
^///?} else {
import com.mojang.blaze3d.buffers.GpuBuffer;
//?}
*///?}

@Mixin(PostPass.class)
interface WashizuPostPassAccess {
    //? if <1.21.9 {
    @Accessor("effect")
    EffectInstance satori$effect();
    //?} else {
    /*@Accessor("customUniforms")
    Map<String, GpuBuffer> satori$uniforms();
    *///?}
}
