//? if >=1.21.9 {
/*package cn.satori.mahjong.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
//? if >=1.21.11 {
/^import net.minecraft.client.renderer.rendertype.RenderType;
^///?} else {
import net.minecraft.client.renderer.RenderType;
//?}
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class SubmitBufferSource implements RenderBuffers {
    private record TextDraw(Matrix4f pose, Component text, float x, float y, int color,
                            boolean dropShadow, Font.DisplayMode mode, int bgColor, int light) {}

    private final Map<RenderType, RecordingConsumer> consumers = new LinkedHashMap<>();
    private final Map<RenderType, RecordingConsumer> glassShells = new LinkedHashMap<>();
    private final Map<RenderType, RecordingConsumer> glassBacks = new LinkedHashMap<>();
    private final Map<RenderType, RecordingConsumer> glassInners = new LinkedHashMap<>();
    private final Map<RenderType, RecordingConsumer> glassFronts = new LinkedHashMap<>();
    private final List<TextDraw> texts = new ArrayList<>();

    @Override
    public VertexConsumer getBuffer(RenderType renderType) {
        return consumers.computeIfAbsent(renderType, k -> new RecordingConsumer());
    }

    @Override
    public VertexConsumer getGlassShellBuffer(RenderType renderType) {
        return glassShells.computeIfAbsent(renderType, k -> new RecordingConsumer());
    }

    @Override
    public VertexConsumer getGlassBackBuffer(RenderType renderType) {
        return glassBacks.computeIfAbsent(renderType, k -> new RecordingConsumer());
    }

    @Override
    public VertexConsumer getGlassInnerBuffer(RenderType renderType) {
        return glassInners.computeIfAbsent(renderType, k -> new RecordingConsumer());
    }

    @Override
    public VertexConsumer getGlassFrontBuffer(RenderType renderType) {
        return glassFronts.computeIfAbsent(renderType, k -> new RecordingConsumer());
    }

    @Override
    public void drawText(PoseStack pose, Component text, float x, float y, int color, boolean dropShadow,
                         Font.DisplayMode mode, int bgColor, int light) {
        texts.add(new TextDraw(new Matrix4f(pose.last().pose()), text, x, y, color, dropShadow, mode, bgColor, light));
    }

    public void flush(SubmitNodeCollector collector) {
        flushGeometry(collector, consumers);
        // Fixed submit layers keep back shell, translucent embedded face and front shell in
        // compositing order regardless of RenderType grouping inside one submit node.
        if (!glassShells.isEmpty()) flushGeometry(collector.order(1), glassShells);
        if (!glassBacks.isEmpty()) flushGeometry(collector.order(1), glassBacks);
        if (!glassInners.isEmpty()) flushGeometry(collector.order(2), glassInners);
        if (!glassFronts.isEmpty()) flushGeometry(collector.order(3), glassFronts);
        for (TextDraw td : texts) {
            PoseStack ps = new PoseStack();
            ps.last().pose().set(td.pose);
            collector.submitText(ps, td.x, td.y, td.text.getVisualOrderText(),
                    td.dropShadow, td.mode, td.light, td.color, td.bgColor, 0);
        }
    }

    private static void flushGeometry(
            OrderedSubmitNodeCollector collector, Map<RenderType, RecordingConsumer> buffers) {
        PoseStack identity = new PoseStack();
        for (var entry : buffers.entrySet()) {
            List<Vertex> verts = entry.getValue().vertices;
            if (verts.isEmpty()) continue;
            collector.submitCustomGeometry(identity, entry.getKey(), (pose, out) -> {
                for (Vertex vertex : verts) vertex.emit(out);
            });
        }
    }

    private static final class Vertex {
        final float x, y, z;
        boolean hasColor;
        int r, g, b, a;
        boolean hasUv;
        float u, v;
        boolean hasUv1;
        int u1, v1;
        boolean hasUv2;
        int u2, v2;
        boolean hasUv3;
        float u3, v3;
        boolean hasNormal;
        float nx, ny, nz;
        boolean hasLineWidth;
        float lineWidth;

        Vertex(float x, float y, float z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        void emit(VertexConsumer out) {
            out.addVertex(x, y, z);
            if (hasColor) out.setColor(r, g, b, a);
            if (hasUv) out.setUv(u, v);
            if (hasUv1) out.setUv1(u1, v1);
            if (hasUv2) out.setUv2(u2, v2);
            //? if >=26.3 {
            /^if (hasUv3) out.setUv3(u3, v3);
            ^///?}
            if (hasNormal) out.setNormal(nx, ny, nz);
            if (hasLineWidth) out.setLineWidth(lineWidth);
        }
    }

    private static final class RecordingConsumer implements VertexConsumer {
        final List<Vertex> vertices = new ArrayList<>();
        private Vertex current;

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            current = new Vertex(x, y, z);
            vertices.add(current);
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            if (current != null) {
                current.hasColor = true;
                current.r = r;
                current.g = g;
                current.b = b;
                current.a = a;
            }
            return this;
        }

        @Override
        public VertexConsumer setColor(int argb) {
            return setColor((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF, (argb >>> 24) & 0xFF);
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            if (current != null) {
                current.hasUv = true;
                current.u = u;
                current.v = v;
            }
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            if (current != null) {
                current.hasUv1 = true;
                current.u1 = u;
                current.v1 = v;
            }
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            if (current != null) {
                current.hasUv2 = true;
                current.u2 = u;
                current.v2 = v;
            }
            return this;
        }

        //? if >=26.3 {
        /^@Override
        public VertexConsumer setUv3(float u, float v) {
            if (current != null) {
                current.hasUv3 = true;
                current.u3 = u;
                current.v3 = v;
            }
            return this;
        }
        ^///?}

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            if (current != null) {
                current.hasNormal = true;
                current.nx = x;
                current.ny = y;
                current.nz = z;
            }
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            if (current != null) {
                current.hasLineWidth = true;
                current.lineWidth = width;
            }
            return this;
        }
    }
}
*///?}
