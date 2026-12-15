package cn.satori.mahjong.client.mixin;

//? if <1.21.4 {
import cn.satori.mahjong.client.platform.SatoriClientPlatform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(ItemRenderer.class)
abstract class TableItemModelMixin {
    @ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true)
    private BakedModel salasasa$tableModel(BakedModel model, ItemStack stack, ItemDisplayContext view) {
        if (view != ItemDisplayContext.GUI) return model;
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!id.getNamespace().equals("satori_mahjong")
                || !(id.getPath().equals("table") || id.getPath().equals("satori_table"))) return model;
        var manager = Minecraft.getInstance().getModelManager();
        var icon = SatoriClientPlatform.get().getModel(manager, id.withPrefix("gui/"));
        return icon == null || icon == manager.getMissingModel() ? model : icon;
    }
}
//?} else {
/*import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Minecraft.class)
abstract class TableItemModelMixin {
}
*///?}
