package cn.satori.mahjong.client;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
//? if >=1.21.11 {
/*import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
*///?} else {
import net.minecraft.client.renderer.RenderType;
//?}
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class RenderCompat {
    public static final int FULL_BRIGHT = 0x00F000F0;
    static final int TILE_STUDIO_LIGHT = 0x00D000D0;
    //? if >=1.21.11 {
    /*private static final java.util.function.Function<ResourceLocation, RenderType> ORDERED_GLASS =
            net.minecraft.Util.memoize(tex -> {
                var setup = net.minecraft.client.renderer.rendertype.RenderSetup.builder(
                        net.minecraft.client.renderer.RenderPipelines.ENTITY_TRANSLUCENT_EMISSIVE)
                        .withTexture("Sampler0", tex).useOverlay().affectsCrumbling();
                //? if >=26.3 {
                /^setup.setOitPipelines(net.minecraft.client.renderer.RenderPipelines.OIT_ENTITY_EMISSIVE);
                ^///?}
                return RenderType.create("satori_ordered_glass", setup.createRenderSetup());
            });
    *///?}

    private RenderCompat() {}

    static int tableTileLight(int packedLight) {
        int block = Math.max(packedLight & 0xFFFF, TILE_STUDIO_LIGHT & 0xFFFF);
        int sky = Math.max(packedLight >>> 16, TILE_STUDIO_LIGHT >>> 16);
        return sky << 16 | block;
    }

    public static RenderType entitySolid(ResourceLocation tex) {
        //? if >=1.21.11 {
        /*return RenderTypes.entitySolid(tex);
        *///?} else {
        return RenderType.entitySolid(tex);
        //?}
    }

    public static RenderType entityCutout(ResourceLocation tex) {
        //? if >=1.21.11 {
        /*return RenderTypes.entityCutout(tex);
        *///?} else {
        return RenderType.entityCutout(tex);
        //?}
    }

    public static RenderType entityCutoutNoCull(ResourceLocation tex) {
        //? if >=26.1 {
        /*return RenderTypes.entityCutout(tex);
        *///?} else if >=1.21.11 {
        /*return RenderTypes.entityCutoutNoCull(tex);
        *///?} else {
        return RenderType.entityCutoutNoCull(tex);
        //?}
    }

    public static RenderType entityTranslucent(ResourceLocation tex) {
        //? if >=1.21.11 {
        /*return RenderTypes.entityTranslucent(tex);
        *///?} else {
        return RenderType.entityTranslucent(tex);
        //?}
    }

    /** Studio tint is carried on the vertices. The print layer keeps the entity depth writes. */
    public static RenderType tileGlassInner(ResourceLocation tex) {
        return entitySolid(tex);
    }

    /** Blended glass over the depth-tested inner face. The emissive pipeline writes color only. */
    public static RenderType tileGlassShell(ResourceLocation tex) {
        //? if >=1.21.11 {
        /*// Preserve submission order when the buffer is uploaded.
        return ORDERED_GLASS.apply(tex);
        *///?} else {
        return RenderType.entityTranslucentEmissive(tex, false);
        //?}
    }

    public static RenderType lines() {
        //? if >=1.21.11 {
        /*return RenderTypes.lines();
        *///?} else {
        return RenderType.lines();
        //?}
    }

    public static RenderType lightning() {
        //? if >=1.21.11 {
        /*return RenderTypes.lightning();
        *///?} else {
        return RenderType.lightning();
        //?}
    }

    public static RenderType crumbling(ResourceLocation tex) {
        //? if >=1.21.11 {
        /*return RenderTypes.crumbling(tex);
        *///?} else {
        return RenderType.crumbling(tex);
        //?}
    }

    public static Vec3 camPos(Camera cam) {
        //? if >=1.21.11 {
        /*return cam.position();
        *///?} else {
        return cam.getPosition();
        //?}
    }

    public static float camYRot(Camera cam) {
        //? if >=1.21.11 {
        /*return cam.yRot();
        *///?} else {
        return cam.getYRot();
        //?}
    }

    public static float camXRot(Camera cam) {
        //? if >=1.21.11 {
        /*return cam.xRot();
        *///?} else {
        return cam.getXRot();
        //?}
    }

    public static Quaternionf camRot(Camera cam) {
        //? if >=1.21.11 {
        /*return new Quaternionf(cam.rotation());
        *///?} else {
        return new Quaternionf(cam.rotation());
        //?}
    }

    public static Vector3f camLook(Camera cam) {
        //? if >=1.21.11 {
        /*return new Vector3f(cam.forwardVector());
        *///?} else {
        return cam.getLookVector();
        //?}
    }

    public static Camera mainCamera(Minecraft mc) {
        //? if >=26.2 {
        /*return mc.gameRenderer.mainCamera();
        *///?} else {
        return mc.gameRenderer.getMainCamera();
        //?}
    }

    public static Screen getScreen(Minecraft mc) {
        //? if >=26.2 {
        /*return mc.gui.screen();
        *///?} else {
        return mc.screen;
        //?}
    }

    public static void setScreen(Minecraft mc, Screen screen) {
        //? if >=26.2 {
        /*mc.gui.setScreen(screen);
        *///?} else {
        mc.setScreen(screen);
        //?}
    }

    public static boolean isHudHidden(Minecraft mc) {
        //? if >=26.2 {
        /*return mc.gui.hud.isHidden();
        *///?} else {
        return mc.options.hideGui;
        //?}
    }

    public static void setHudHidden(Minecraft mc, boolean hidden) {
        //? if >=26.2 {
        /*if (mc.gui.hud.isHidden() != hidden) mc.gui.hud.toggle();
        *///?} else {
        mc.options.hideGui = hidden;
        //?}
    }

    public static void rotate(com.mojang.blaze3d.vertex.PoseStack pose, Quaternionf q) {
        //? if >=26.3 {
        /*pose.rotate(q);
        *///?} else {
        pose.mulPose(q);
        //?}
    }

    public static org.joml.Matrix4f projectionMatrix(Minecraft mc, float fovDegrees, float aspect) {
        //? if >=26.1 {
        /*return new org.joml.Matrix4f().perspective((float) Math.toRadians(fovDegrees), aspect, 0.05f, 1024f);
        *///?} else {
        return mc.gameRenderer.getProjectionMatrix(fovDegrees);
        //?}
    }

    public static boolean isEncrypted(net.minecraft.network.Connection connection) {
        //? if >=26.2 {
        /*return !connection.isMemoryConnection();
        *///?} else {
        return connection.isEncrypted();
        //?}
    }
}
