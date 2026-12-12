package cn.satori.mahjong.client.mixin;

import cn.satori.mahjong.client.SeatedCamera;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Freecam changes player input as well as camera entity, so block its toggle before either changes. */
@Pseudo
@Mixin(targets = "net.xolt.freecam.Freecam", remap = false)
abstract class FreecamSeatMixin {
    @Unique private static boolean salasasa$closingFreecam;

    @Shadow public static boolean isEnabled() { throw new AssertionError(); }
    @Shadow public static void toggle() { throw new AssertionError(); }

    @Inject(method = {"toggle", "toggleTripod"}, at = @At("HEAD"), cancellable = true, require = 0)
    private static void salasasa$blockWhileSeated(CallbackInfo ci) {
        if (!salasasa$closingFreecam && SeatedCamera.isSeated(Minecraft.getInstance())) ci.cancel();
    }

    @Inject(method = "preTick", at = @At("HEAD"), require = 0)
    private static void salasasa$closeOnSit(CallbackInfo ci) {
        if (!SeatedCamera.isSeated(Minecraft.getInstance()) || !isEnabled()) return;
        salasasa$closingFreecam = true;
        try {
            toggle();
        } finally {
            salasasa$closingFreecam = false;
        }
    }
}
