package cn.satori.mahjong.client;

import cn.satori.mahjong.protocol.TableScene;
import cn.satori.mahjong.protocol.TileGeometry;
import cn.satori.mahjong.protocol.TileOutline;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.List;

/** World-space outline: self-hidden edges are omitted, other occluders use the depth buffer. */
record HandTileOutline(TableScene.Tile tile, List<TileOutline.Edge> edges) {
    static HandTileOutline from(TableScene.Tile tile, BlockPos table, float rotation, Vec3 camera) {
        var eye = new Vector3f((float) (camera.x - table.getX()),
                (float) (camera.y - table.getY()), (float) (camera.z - table.getZ()));
        TileGeometry.transform(tile, rotation).invert().transformPosition(eye);
        return new HandTileOutline(tile, TileOutline.visibleEdges(eye));
    }

    void submit(PoseStack pose, RenderBuffers buffers) {
        pose.pushPose();
        pose.mulPose(TileGeometry.localTransform(tile));
        var matrix = pose.last();
        var vertices = buffers.getBuffer(RenderCompat.lines());
        for (var edge : edges) {
            var a = TileOutline.corner(edge.from());
            var b = TileOutline.corner(edge.to());
            var direction = new Vector3f(b).sub(a).normalize();
            for (var point : List.of(a, b)) {
                var vertex = vertices.addVertex(matrix, point)
                        .setColor(0xFFEBD4A2)
                        .setNormal(matrix, direction.x, direction.y, direction.z);
                //? if >=1.21.9 {
                /*vertex.setLineWidth(2);
                *///?}
            }
        }
        pose.popPose();
    }
}
