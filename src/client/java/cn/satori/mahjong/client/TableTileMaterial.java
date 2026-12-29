package cn.satori.mahjong.client;

import cn.satori.mahjong.SatoriMahjong;
//? if >=1.21.11 {
/*import net.minecraft.client.renderer.rendertype.RenderType;
*///?} else {
import net.minecraft.client.renderer.RenderType;
//?}
import net.minecraft.resources.ResourceLocation;

final class TableTileMaterial {
    static RenderType furniture(String material) {
        return type(SatoriMahjong.id("textures/block/furniture/" + material + ".png"));
    }

    static RenderType type(ResourceLocation texture) {
        return RenderCompat.entitySolid(texture);
    }
}
