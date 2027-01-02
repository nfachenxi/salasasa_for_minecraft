package cn.satori.mahjong.client.mixin;

import java.util.List;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PostChain.class)
interface WashizuPostChainAccess {
    @Accessor("passes")
    List<PostPass> satori$passes();
}
