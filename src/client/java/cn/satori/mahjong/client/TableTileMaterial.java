package cn.satori.mahjong.client;

import cn.satori.mahjong.SatoriMahjong;
//? if >=1.21.11 {
/*import net.minecraft.client.renderer.rendertype.RenderType;
*///?} else {
import net.minecraft.client.renderer.RenderType;
//?}
import net.minecraft.resources.ResourceLocation;

final class TableTileMaterial {
    private static final java.util.function.Function<String, RenderType> FURNITURE =
            net.minecraft.Util.memoize(name ->
                    type(SatoriMahjong.id("textures/block/furniture/" + name + ".png")));

    static RenderType furniture(String material) {
        return FURNITURE.apply(material);
    }

    static RenderType type(ResourceLocation texture) {
        return RenderCompat.entitySolid(texture);
    }
}
