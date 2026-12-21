package cn.satori.mahjong.client;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class RenderCompat {
    public static final int FULL_BRIGHT = 0x00F000F0;

    private RenderCompat() {}

    public static RenderType entitySolid(ResourceLocation tex) {
        return RenderType.entitySolid(tex);
    }

    public static RenderType entityCutout(ResourceLocation tex) {
        return RenderType.entityCutout(tex);
    }

    public static RenderType entityCutoutNoCull(ResourceLocation tex) {
        return RenderType.entityCutoutNoCull(tex);
    }

    public static RenderType entityTranslucent(ResourceLocation tex) {
        return RenderType.entityTranslucent(tex);
    }

    public static RenderType lines() {
        return RenderType.lines();
    }

    public static RenderType lightning() {
        return RenderType.lightning();
    }

    public static RenderType crumbling(ResourceLocation tex) {
        return RenderType.crumbling(tex);
    }

    public static Vec3 camPos(Camera cam) {
        return cam.getPosition();
    }

    public static float camYRot(Camera cam) {
        return cam.getYRot();
    }

    public static float camXRot(Camera cam) {
        return cam.getXRot();
    }

    public static Quaternionf camRot(Camera cam) {
        return new Quaternionf(cam.rotation());
    }

    public static Vector3f camLook(Camera cam) {
        return cam.getLookVector();
    }

    public static Camera mainCamera(Minecraft mc) {
        return mc.gameRenderer.getMainCamera();
    }

    public static Screen getScreen(Minecraft mc) {
        return mc.screen;
    }

    public static void setScreen(Minecraft mc, Screen screen) {
        mc.setScreen(screen);
    }

    public static boolean isHudHidden(Minecraft mc) {
        return mc.options.hideGui;
    }

    public static void setHudHidden(Minecraft mc, boolean hidden) {
        mc.options.hideGui = hidden;
    }

    public static void rotate(com.mojang.blaze3d.vertex.PoseStack pose, Quaternionf q) {
        pose.mulPose(q);
    }

    public static org.joml.Matrix4f projectionMatrix(Minecraft mc, float fovDegrees, float aspect) {
        return mc.gameRenderer.getProjectionMatrix(fovDegrees);
    }

    public static boolean isEncrypted(net.minecraft.network.Connection connection) {
        return connection.isEncrypted();
    }
}
