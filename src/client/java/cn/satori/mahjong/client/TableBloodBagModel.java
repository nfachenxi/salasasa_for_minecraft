package cn.satori.mahjong.client;

import cn.satori.mahjong.TableSeating;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.renderer.texture.OverlayTexture;

/**
 * Compact 3D IV blood bag, stand and tube beside each Washizu seat. Liquid height tracks
 * blood_cc / blood_limit_cc and turns into a pulsing full-bright warning at >= 75%.
 * Only submitted while the table is Washizu with blood rules enabled.
 */
final class TableBloodBagModel {
    static final float CRITICAL_FRACTION = 0.75f;
    /** Full liquid column height in model/block units (3.9 px / 16). */
    static final float LIQUID_HEIGHT = 3.9f / 16f;
    private static final float SEAT_RADIUS = 1.68f;
    private static final float BAG_BASE_Y = 0.66f;

    private final ModelPart bag = ElectricTableModel.bake(
            CubeListBuilder.create().texOffs(0, 0).addBox(-1.2f, -4.2f, -0.6f, 2.4f, 4.2f, 1.2f));
    private final ModelPart cap = ElectricTableModel.bake(
            CubeListBuilder.create().texOffs(0, 0).addBox(-0.5f, -4.7f, -0.3f, 1.0f, 0.5f, 0.6f));
    private final ModelPart liquid = ElectricTableModel.bake(
            CubeListBuilder.create().texOffs(0, 0).addBox(-1.0f, -3.9f, -0.65f, 2.0f, 3.9f, 1.3f));
    private final ModelPart alert = ElectricTableModel.bake(
            CubeListBuilder.create()
                    .texOffs(0, 0).addBox(-1.6f, -4.6f, -0.72f, 0.35f, 4.9f, 1.44f)
                    .texOffs(0, 0).addBox(1.25f, -4.6f, -0.72f, 0.35f, 4.9f, 1.44f)
                    .texOffs(0, 0).addBox(-1.25f, -4.95f, -0.72f, 2.5f, 0.35f, 1.44f)
                    .texOffs(0, 0).addBox(-1.25f, 0.0f, -0.72f, 2.5f, 0.35f, 1.44f));
    private final ModelPart stand = ElectricTableModel.bake(
            CubeListBuilder.create()
                    .texOffs(0, 0).addBox(4.6f, -16.5f, -0.4f, 0.8f, 16.5f, 0.8f)
                    .texOffs(0, 0).addBox(-0.9f, -16.9f, -0.35f, 5.7f, 0.45f, 0.7f)
                    .texOffs(0, 0).addBox(4.0f, -3.0f, -1.6f, 0.6f, 0.5f, 3.6f)
                    .texOffs(0, 0).addBox(4.0f, -2.5f, -1.6f, 0.6f, 3.0f, 0.5f)
                    .texOffs(0, 0).addBox(4.0f, -2.5f, 1.1f, 0.6f, 3.0f, 0.5f));
    private final ModelPart tube = ElectricTableModel.bake(
            CubeListBuilder.create()
                    .texOffs(0, 0).addBox(-1.9f, -11.2f, -0.35f, 0.7f, 11.2f, 0.7f)
                    .texOffs(0, 0).addBox(-2.6f, -11.7f, -0.45f, 1.8f, 0.6f, 0.9f));

    static boolean enabled(boolean washizu, boolean bloodRules) {
        return washizu && bloodRules;
    }

    static float level(int bloodCc, int limit) {
        if (limit <= 0) return 0f;
        return Math.clamp(bloodCc / (float) limit, 0f, 1f);
    }

    static boolean critical(int bloodCc, int limit) {
        return limit > 0 && bloodCc * 4L >= limit * 3L;
    }

    static float liquidHeight(int bloodCc, int limit) {
        return LIQUID_HEIGHT * level(bloodCc, limit);
    }

    void submit(PoseStack pose, RenderBuffers buffers, int light, float time, int limit, int[] bloodCc) {
        if (limit <= 0 || bloodCc == null || bloodCc.length < 4) return;
        for (int seat = 0; seat < 4; seat++) {
            var dir = TableSeating.outward(seat);
            float blood = bloodCc[seat];
            float fraction = level((int) blood, limit);
            boolean critical = critical((int) blood, limit);
            pose.pushPose();
            pose.translate(dir.getStepX() * SEAT_RADIUS, 0f, dir.getStepZ() * SEAT_RADIUS);
            pose.mulPose(Axis.YP.rotationDegrees(-seat * 90));
            draw(stand, "steel", pose, buffers, light);
            draw(tube, "red", pose, buffers, critical ? RenderCompat.FULL_BRIGHT : light);
            pose.pushPose();
            pose.translate(0f, BAG_BASE_Y, 0f);
            draw(bag, "ivory", pose, buffers, light);
            draw(cap, "steel", pose, buffers, light);
            if (fraction > 0.001f) {
                pose.pushPose();
                pose.scale(1f, fraction, 1f);
                draw(liquid, "red", pose, buffers, critical ? RenderCompat.FULL_BRIGHT : light);
                pose.popPose();
            }
            if (critical) {
                float pulse = 0.88f + 0.12f * (float) Math.sin(time * 5.2f);
                pose.pushPose();
                pose.scale(pulse, pulse, pulse);
                draw(alert, "red", pose, buffers, RenderCompat.FULL_BRIGHT);
                pose.popPose();
            }
            pose.popPose();
            pose.popPose();
        }
    }

    private static void draw(ModelPart part, String material, PoseStack pose, RenderBuffers buffers, int light) {
        part.render(pose, buffers.getBuffer(TableTileMaterial.furniture(material)), light, OverlayTexture.NO_OVERLAY);
    }
}
