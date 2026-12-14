package cn.satori.mahjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.player.Player;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Client-only avatar. No synthetic player, collision, tab list entry or skin request. */
final class RemotePlayerModel {
    private static PlayerModel<Player> normal, slim;
    static void draw(WorldLocalBoards.Ghost ghost, PoseStack pose, MultiBufferSource buffers, int light) {
        var skin = DefaultPlayerSkin.get(UUID.nameUUIDFromBytes(ghost.name().getBytes(StandardCharsets.UTF_8)));
        if (normal == null) {
            var models = Minecraft.getInstance().getEntityModels();
            normal = new PlayerModel<>(models.bakeLayer(ModelLayers.PLAYER), false);
            slim = new PlayerModel<>(models.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        }
        var model = skin.model().id().equals("slim") ? slim : normal;
        // These models bypass LivingEntityRenderer, which normally selects adult proportions.
        model.young = false;
        float t = Math.clamp((System.nanoTime() - ghost.started()) / 420_000_000f, 0f, 1f);
        float reach = (float)Math.sin(t * Math.PI);
        model.head.xRot = .17f + (ghost.discard() ? 0 : reach * .27f);
        model.hat.copyFrom(model.head);
        model.leftLeg.xRot = model.rightLeg.xRot = -1.45f;
        model.leftLeg.yRot = -.28f;
        model.rightLeg.yRot = .28f;
        model.rightArm.xRot = -.72f - (ghost.discard() ? reach * .87f : 0);
        model.leftArm.xRot = -.72f;
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftPants.copyFrom(model.leftLeg);
        model.rightPants.copyFrom(model.rightLeg);
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-90f * ghost.chair()));
        pose.translate(0, cn.satori.mahjong.TableSeatEntity.CUSHION_TOP + .75 * .9375, 2.0);
        pose.scale(.9375f, -.9375f, .9375f);
        model.renderToBuffer(pose, buffers.getBuffer(RenderType.entityTranslucent(skin.texture())), light,
                OverlayTexture.NO_OVERLAY, 0xbfffffff);
        pose.popPose();
    }
}
