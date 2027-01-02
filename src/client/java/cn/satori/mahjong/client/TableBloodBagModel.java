package cn.satori.mahjong.client;

import cn.satori.mahjong.SatoriMahjong;
import cn.satori.mahjong.TableSeating;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** IV stand, pressure tube and independently tinted liquid layers for each chair. */
final class TableBloodBagModel {
    static final float CRITICAL_FRACTION = 0.75f;
    /** Full liquid column height in model/block units (3.9 px / 16). */
    static final float LIQUID_HEIGHT = 3.9f / 16f;
    private static final float SEAT_RADIUS = 1.68f;
    private static final float BAG_BASE_Y = 0.66f;
    private static final float PUMP_PERIOD_MS = 360f;
    private static final int BLOOD_RED = 0xff86243c;
    private static final int CRITICAL_RED = 0xffaa1735;
    private static final DustParticleOptions BLOOD_DUST = new DustParticleOptions(
            //? if >=1.21.4 {
            /*0x97152e,
            *///?} else {
            new org.joml.Vector3f(.59f, .08f, .18f),
            //?}
            .75f);

    // Texture rows grow downward: -2000 is at row 2 and -500 at row 38. ModelPart maps
    // minY to the smaller v, so the bag is authored upside down and rotated 180 degrees
    // about X when posed; the cap keeps its upright mapping with rows 2..7 covering the red ring.
    private final ModelPart bag = ElectricTableModel.bake(
            CubeListBuilder.create().texOffs(2, 0).addBox(-10f, -36f, -1f, 20f, 36f, 2f));
    private final ModelPart cap = ElectricTableModel.bake(
            CubeListBuilder.create().texOffs(48, 0).addBox(-2f, -5f, -1f, 4f, 5f, 2f));
    private final ModelPart liquid = ElectricTableModel.bake(
            CubeListBuilder.create().texOffs(2, 38).addBox(-10f, 0f, -1f, 20f, 24f, 2f));
    private final ModelPart alert = ElectricTableModel.bake(
            CubeListBuilder.create()
                    .texOffs(0, 0).addBox(-1.6f, -.35f, -0.72f, 0.35f, 4.9f, 1.44f)
                    .texOffs(0, 0).addBox(1.25f, -.35f, -0.72f, 0.35f, 4.9f, 1.44f)
                    .texOffs(0, 0).addBox(-1.25f, 4.55f, -0.72f, 2.5f, 0.35f, 1.44f)
                    .texOffs(0, 0).addBox(-1.25f, -.35f, -0.72f, 2.5f, 0.35f, 1.44f));
    private final ModelPart stand = ElectricTableModel.bake(
            CubeListBuilder.create()
                    .texOffs(0, 0).addBox(4.6f, -16.5f, -0.4f, 0.8f, 16.5f, 0.8f)
                    .texOffs(0, 0).addBox(-0.9f, -16.9f, -0.35f, 5.7f, 0.45f, 0.7f)
                    .texOffs(0, 0).addBox(4.0f, -3.0f, -1.6f, 0.6f, 0.5f, 3.6f)
                    .texOffs(0, 0).addBox(4.0f, -2.5f, -1.6f, 0.6f, 3.0f, 0.5f)
                    .texOffs(0, 0).addBox(4.0f, -2.5f, 1.1f, 0.6f, 3.0f, 0.5f));
    private final ModelPart tube = ElectricTableModel.bake(CubeListBuilder.create()
            .texOffs(48, 9).addBox(-.16f, 7.2f, .25f, .32f, .32f, 6.95f)
            .texOffs(48, 22).addBox(-.16f, 7.2f, .25f, .32f, 3.25f, .32f)
            .texOffs(48, 27).addBox(-.27f, 7.08f, 6.9f, .54f, .54f, 1.05f));
    private final ModelPart bead = ElectricTableModel.bake(CubeListBuilder.create()
            .texOffs(48, 32).addBox(-.18f, -.18f, -.44f, .36f, .36f, .88f));
    private static final java.util.function.Function<net.minecraft.resources.ResourceLocation,
            //? if >=1.21.11 {
            /*net.minecraft.client.renderer.rendertype.RenderType
            *///?} else {
            net.minecraft.client.renderer.RenderType
            //?}
            > PLASTIC = net.minecraft.Util.memoize(RenderCompat::entityTranslucent);
    private static final net.minecraft.resources.ResourceLocation BAG_TEXTURE =
            SatoriMahjong.id("textures/block/furniture/blood_bag.png");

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

    void submit(PoseStack pose, RenderBuffers buffers, int light, float time, WashizuBloodAnimation.Frame blood) {
        for (int chair = 0; chair < 4; chair++) {
            var dir = TableSeating.outward(chair);
            float fraction = Math.clamp(blood.cc[chair] / blood.limit, 0f, 1f);
            boolean critical = fraction >= CRITICAL_FRACTION;
            int liquidLight = critical ? RenderCompat.FULL_BRIGHT : light;
            int color = critical ? CRITICAL_RED : BLOOD_RED;
            pose.pushPose();
            pose.translate(dir.getStepX() * SEAT_RADIUS, 0f, dir.getStepZ() * SEAT_RADIUS);
            pose.mulPose(Axis.YP.rotationDegrees(-chair * 90));
            pose.pushPose();
            pose.mulPose(Axis.XP.rotationDegrees(180));
            draw(stand, "steel", pose, buffers, light);
            pose.popPose();
            var solid = buffers.getBuffer(TableTileMaterial.furniture("blood_bag"));
            tube.render(pose, solid, light, OverlayTexture.NO_OVERLAY, 0xffac757e);
            float pump = blood.pumpMs[chair];
            if (pump >= 0f) {
                drawBead(pose, solid, (pump % PUMP_PERIOD_MS) / PUMP_PERIOD_MS);
                if (pump >= 155f) drawBead(pose, solid, ((pump - 155f) % PUMP_PERIOD_MS) / PUMP_PERIOD_MS);
            }

            pose.pushPose();
            pose.translate(0f, BAG_BASE_Y, 0f);
            if (fraction > 0.001f) {
                float fill = Math.clamp(fraction + blood.slosh[chair], 0f, 1f);
                float fresh = Math.min(fill * .34f, blood.freshCc[chair] / blood.limit);
                if (blood.freshAlpha[chair] <= .01f) fresh = 0f;
                drawLiquid(pose, solid, 0f, fill - fresh, liquidLight, color);
                if (fresh > .001f) {
                    int tint = freshTint(blood.freshAlpha[chair], color);
                    drawLiquid(pose, solid, fill - fresh, fresh, liquidLight, tint);
                }
            }
            pose.pushPose();
            poseCap(pose);
            cap.render(pose, solid, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
            pose.pushPose();
            poseBag(pose);
            bag.render(pose, buffers.getBuffer(PLASTIC.apply(BAG_TEXTURE)), light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
            if (critical) {
                float pulse = 0.91f + 0.07f * (float) Math.sin(time * 5.2f);
                pose.pushPose();
                pose.scale(pulse, pulse, pulse);
                draw(alert, "red", pose, buffers, RenderCompat.FULL_BRIGHT);
                pose.popPose();
            }
            pose.popPose();
            pose.popPose();
        }
    }

    static void poseBag(PoseStack pose) {
        pose.scale(.12f, 4.2f / 36f, .66f);
        pose.mulPose(Axis.XP.rotationDegrees(180));
    }

    static void poseCap(PoseStack pose) {
        pose.scale(.12f, 4.2f / 36f, .66f);
    }

    ModelPart bagPart() {
        return bag;
    }

    ModelPart capPart() {
        return cap;
    }

    private static int freshTint(float alpha, int base) {
        int red = Math.round(net.minecraft.util.Mth.lerp(alpha, base >> 16 & 255, 255));
        int green = Math.round(net.minecraft.util.Mth.lerp(alpha, base >> 8 & 255, 82));
        int blue = Math.round(net.minecraft.util.Mth.lerp(alpha, base & 255, 100));
        return 0xff000000 | red << 16 | green << 8 | blue;
    }

    private void drawLiquid(PoseStack pose, com.mojang.blaze3d.vertex.VertexConsumer consumer, float bottom,
                            float amount, int light, int color) {
        if (amount <= 0f) return;
        pose.pushPose();
        pose.translate(0f, LIQUID_HEIGHT * bottom, 0f);
        pose.scale(.103f, 3.9f / 24f * amount, .55f);
        liquid.render(pose, consumer, light, OverlayTexture.NO_OVERLAY, color);
        pose.popPose();
    }

    private void drawBead(PoseStack pose, com.mojang.blaze3d.vertex.VertexConsumer consumer, float phase) {
        float progress = phase * phase * (3f - 2f * phase) * 10f;
        pose.pushPose();
        pose.translate(0f, (7.36f + Math.max(0f, progress - 6.7f)) / 16f,
                (7.1f - Math.min(6.7f, progress)) / 16f);
        if (progress > 6.7f) pose.mulPose(Axis.XP.rotationDegrees(90));
        bead.render(pose, consumer, RenderCompat.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0xffff5365);
        pose.popPose();
    }

    static void spawnDrawParticles(ClientLevel level, BlockPos pos, int chair, WashizuBloodAnimation.Impact impact) {
        if (level == null || pos == null) return;
        var direction = TableSeating.outward(chair);
        int count = switch (impact) {
            case LIGHT -> 2;
            case MEDIUM -> 6;
            case HEAVY -> 12;
            default -> 0;
        };
        var random = level.getRandom();
        for (int i = 0; i < count; i++) {
            double radius = i % 2 == 0 ? SEAT_RADIUS : SEAT_RADIUS + .43;
            double x = pos.getX() + .5 + direction.getStepX() * radius + (random.nextFloat() - .5) * .12;
            double z = pos.getZ() + .5 + direction.getStepZ() * radius + (random.nextFloat() - .5) * .12;
            level.addParticle(BLOOD_DUST, x, pos.getY() + (i % 2 == 0 ? .49 : .68), z,
                    (random.nextFloat() - .5) * .07, -.035 - random.nextFloat() * .045,
                    (random.nextFloat() - .5) * .07);
        }
    }

    private static void draw(ModelPart part, String material, PoseStack pose, RenderBuffers buffers, int light) {
        part.render(pose, buffers.getBuffer(TableTileMaterial.furniture(material)), light, OverlayTexture.NO_OVERLAY);
    }
}
