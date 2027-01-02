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
import java.util.function.Consumer;

public final class SubmitBufferSource implements RenderBuffers {
    private record GlassFrame(SubmitNodeCollector collector, List<TableTilePass.GlassTile> tiles) {}
    private static final ThreadLocal<GlassFrame> WORLD_GLASS = new ThreadLocal<>();

    private record TextDraw(Matrix4f pose, Component text, float x, float y, int color,
                            boolean dropShadow, Font.DisplayMode mode, int bgColor, int light) {}

    private final Map<RenderType, RecordingConsumer> consumers = new LinkedHashMap<>();
    private record GlassDraw(RenderType type, Consumer<VertexConsumer> emit) {}
    private final List<GlassDraw> glassInners = new ArrayList<>();
    private final List<GlassDraw> glassShells = new ArrayList<>();
    private final List<TextDraw> texts = new ArrayList<>();
    private List<TableTilePass.GlassTile> glassTiles = List.of();

    public static void collectWorldGlass(SubmitNodeCollector collector, Runnable submitBlockEntities) {
        var previous = WORLD_GLASS.get();
        var frame = new GlassFrame(collector, new ArrayList<>());
        WORLD_GLASS.set(frame);
        try {
            submitBlockEntities.run();
        } finally {
            if (previous == null) WORLD_GLASS.remove();
            else WORLD_GLASS.set(previous);
        }
        if (frame.tiles().isEmpty()) return;
        var glass = new SubmitBufferSource();
        TableTilePass.recordGlassTiles(glass, frame.tiles());
        glass.flushGlass(collector);
    }

    void collectGlass(List<TableTilePass.GlassTile> tiles) {
        glassTiles = tiles;
    }

    @Override
    public VertexConsumer getBuffer(RenderType renderType) {
        return consumers.computeIfAbsent(renderType, k -> new RecordingConsumer());
    }

    @Override
    public void submitGlass(RenderType type, boolean shell, Consumer<VertexConsumer> emit) {
        (shell ? glassShells : glassInners).add(new GlassDraw(type, emit));
    }

    @Override
    public void drawText(PoseStack pose, Component text, float x, float y, int color, boolean dropShadow,
                         Font.DisplayMode mode, int bgColor, int light) {
        texts.add(new TextDraw(new Matrix4f(pose.last().pose()), text, x, y, color, dropShadow, mode, bgColor, light));
    }

    public void flush(SubmitNodeCollector collector) {
        flushGeometry(collector, consumers);
        if (!glassTiles.isEmpty()) {
            var frame = WORLD_GLASS.get();
            if (frame != null && frame.collector() == collector) frame.tiles().addAll(glassTiles);
            else TableTilePass.recordGlassTiles(this, new ArrayList<>(glassTiles));
        }
        flushGlass(collector);
        for (TextDraw td : texts) {
            PoseStack ps = new PoseStack();
            ps.last().pose().set(td.pose);
            collector.submitText(ps, td.x, td.y, td.text.getVisualOrderText(),
                    td.dropShadow, td.mode, td.light, td.color, td.bgColor, 0);
        }
    }

    private void flushGlass(SubmitNodeCollector collector) {
        if (!glassInners.isEmpty()) flushGlass(collector.order(1), glassInners);
        if (!glassShells.isEmpty()) flushGlass(collector.order(2), glassShells);
    }

    private static void flushGeometry(
            OrderedSubmitNodeCollector collector, Map<RenderType, RecordingConsumer> buffers) {
        PoseStack identity = new PoseStack();
        for (var entry : buffers.entrySet()) {
            List<Vertex> verts = entry.getValue().vertices;
            if (verts.isEmpty()) continue;
            SubmitNodeCollector.CustomGeometryRenderer geometry = (pose, out) -> {
                for (Vertex vertex : verts) vertex.emit(out);
            };
            collector.submitCustomGeometry(identity, entry.getKey(), geometry);
        }
    }

    private static void flushGlass(OrderedSubmitNodeCollector collector, List<GlassDraw> draws) {
        var identity = new PoseStack();
        for (var draw : draws) {
            collector.submitCustomGeometry(identity, draw.type(), (pose, out) -> draw.emit().accept(out));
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
