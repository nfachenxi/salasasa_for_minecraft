//? if <1.21.9 {
package cn.satori.mahjong.client;

import cn.satori.mahjong.protocol.TileGlass;
import com.mojang.blaze3d.shaders.Uniform;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL31;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/** GL 3.2 shell pass. Each instance emits its rear and side geometry before its near face. */
final class TableGlassInstances implements AutoCloseable {
    static final int CAPACITY = 64;
    private static final int POSE_BYTES = 128;
    private static final int VISIBILITY_BYTES = 6 * 32;
    private static final int VERTEX_FLOATS = 11; // position, normal, UV, roughness/coating, side/orientation (packed)

    private static final String VERTEX = """
            #version 150
            #define CAPACITY %d
            struct Pose { mat4 model; mat4 normal; };
            struct FaceVisibility { vec4 ambient; vec4 direct; };
            layout(std140) uniform Poses { Pose poses[CAPACITY]; };
            layout(std140) uniform Visibility { FaceVisibility visibility[CAPACITY * 6]; };
            uniform mat4 ModelViewMat, ProjMat;
            uniform vec3 EntityLight0, EntityLight1;
            in vec3 Position, Normal;
            in vec2 UV, Material;
            in float Face;
            out vec4 shellColor;
            out float distanceToEye;

            float sampleFace(vec4 values, vec2 uv) {
                return mix(mix(values.z, values.w, uv.x), mix(values.x, values.y, uv.x), uv.y);
            }

            vec3 resin(vec3 color, float facing, float ambient, float direct) {
                vec3 albedo = mix(color / 12.92, pow((color + .055) / 1.055, vec3(2.4)),
                        step(vec3(.04045), color));
                float a2 = ambient * ambient;
                float factor = 2.0404 * a2 - 4.7951 * ambient + 2.7552;
                float neutral = -.3324 * a2 + .6417 * ambient + .6903;
                vec3 indirect = clamp((albedo * factor + neutral) * ambient, ambient, 1.0);
                vec3 linear = albedo * (.610 * indirect + .130 * smoothstep(0.0, .85, facing) * direct);
                vec3 srgb = mix(12.92 * linear, 1.055 * pow(linear, vec3(1.0 / 2.4)) - .055,
                        step(vec3(.0031308), linear));
                return floor(srgb * 255.0 + .5) / 255.0;
            }

            void main() {
                int face = int(Face);
                int side = face / 3;
                int orientation = face - side * 3 - 1;
                Pose pose = poses[gl_InstanceID];
                if (float(orientation) * pose.normal[3].w < 0.0) {
                    gl_Position = vec4(2.0, 0.0, 0.0, 1.0);
                    distanceToEye = 0.0;
                    shellColor = vec4(0.0);
                    return;
                }
                vec4 point = pose.model * vec4(Position, 1.0);
                vec4 eyePoint = ModelViewMat * point;
                gl_Position = ProjMat * eyePoint;
                distanceToEye = length(eyePoint.xyz);
                vec3 normal = normalize(mat3(pose.normal) * Normal);
                vec3 view = -point.xyz;
                bool atEye = dot(view, view) <= 1e-8;
                if (!atEye) view = normalize(view);
                float nDotV = atEye ? 1.0 : dot(normal, view);
                vec3 up = vec3(pose.normal[0].w, pose.normal[1].w, pose.normal[2].w);
                float reflectedUp = 2.0 * nDotV * dot(normal, up) - dot(view, up);
                float roughness = Material.x;
                float variance = .060 + roughness * roughness * .30;
                float highlight = (.192 / variance) * exp((reflectedUp - 1.0) / variance);
                float grazing = 1.0 - clamp(abs(nDotV), 0.0, 1.0);
                float fresnel = grazing * grazing;
                float reflection = clamp(Material.y * (fresnel * (1.0 - .45 * roughness)
                        + .12 * roughness * grazing + highlight * (.12 + .36 * fresnel)), 0.0, 1.0);
                bool edge = side < 4;
                float alpha = edge ? (nDotV < 0.0 ? 0.0 : .45 + .13 * reflection) : .16 + .02 * reflection;
                float ice = edge ? .5 + .5 * reflection : reflection;
                vec3 tint = vec3(floor(194.0 + 49.0 * ice + .5), floor(225.0 + 23.0 * ice + .5), 255.0) / 255.0;
                FaceVisibility faceLight = visibility[gl_InstanceID * 6 + side];
                float facing = dot(normal, normalize(pose.normal[3].xyz - point.xyz));
                vec3 color = resin(tint, facing, sampleFace(faceLight.ambient, UV), sampleFace(faceLight.direct, UV));
                // Match the emissive entity pass's directional diffuse multiplier.
                vec3 packedNormal = trunc(clamp(normal, -1.0, 1.0) * 127.0) / 127.0;
                float diffuse = min(1.0, .4 + .6 * (max(0.0, dot(EntityLight0, packedNormal))
                        + max(0.0, dot(EntityLight1, packedNormal))));
                shellColor = vec4(color * diffuse, floor(alpha * 255.0 + .5) / 255.0);
            }
            """.formatted(CAPACITY);

    private static final String FRAGMENT = """
            #version 150
            uniform float FogStart, FogEnd;
            in vec4 shellColor;
            in float distanceToEye;
            out vec4 fragColor;
            void main() {
                float fog = distanceToEye <= FogStart ? 1.0
                        : distanceToEye >= FogEnd ? 0.0 : 1.0 - smoothstep(FogStart, FogEnd, distanceToEye);
                fragColor = shellColor * fog;
            }
            """;

    private final int program, vao, vbo, ebo, indexCount;
    private final int modelView, projection, light0, light1, fogStart, fogEnd;
    private final int poses, visibility;
    private final ByteBuffer poseData;
    private final ByteBuffer visibilityData;
    private final FloatBuffer matrixData;
    private final Matrix4f packedNormal = new Matrix4f();
    private final Resources resources;

    static TableGlassInstances create() {
        return Resources.initialize(TableGlassInstances::new);
    }

    private TableGlassInstances(Resources resources) {
        this.resources = resources;
        program = resources.own(TableTileInstances.compileProgram(
                VERTEX, FRAGMENT, "Position", "Normal", "UV", "Material", "Face"), GL20::glDeleteProgram);
        modelView = GL20.glGetUniformLocation(program, "ModelViewMat");
        projection = GL20.glGetUniformLocation(program, "ProjMat");
        light0 = GL20.glGetUniformLocation(program, "EntityLight0");
        light1 = GL20.glGetUniformLocation(program, "EntityLight1");
        fogStart = GL20.glGetUniformLocation(program, "FogStart");
        fogEnd = GL20.glGetUniformLocation(program, "FogEnd");
        poses = uniformBuffer("Poses", 0, CAPACITY * POSE_BYTES);
        visibility = uniformBuffer("Visibility", 1, CAPACITY * VISIBILITY_BYTES);

        vao = resources.own(GL30.glGenVertexArrays(), GL30::glDeleteVertexArrays);
        vbo = resources.own(GL15.glGenBuffers(), GL15::glDeleteBuffers);
        ebo = resources.own(GL15.glGenBuffers(), GL15::glDeleteBuffers);
        GL30.glBindVertexArray(vao);
        indexCount = uploadMesh();
        int offset = 0;
        int[] attributes = {3, 3, 2, 2, 1};
        for (int i = 0; i < attributes.length; i++) {
            GL20.glEnableVertexAttribArray(i);
            GL20.glVertexAttribPointer(i, attributes[i], GL11.GL_FLOAT, false,
                    VERTEX_FLOATS * Float.BYTES, offset * (long) Float.BYTES);
            offset += attributes[i];
        }
        poseData = resources.own(MemoryUtil.memAlloc(CAPACITY * POSE_BYTES), MemoryUtil::memFree);
        visibilityData = resources.own(MemoryUtil.memAlloc(CAPACITY * VISIBILITY_BYTES), MemoryUtil::memFree);
        matrixData = resources.own(MemoryUtil.memAllocFloat(16), MemoryUtil::memFree);
    }

    private int uniformBuffer(String block, int binding, int bytes) {
        GL31.glUniformBlockBinding(program, GL31.glGetUniformBlockIndex(program, block), binding);
        int buffer = resources.own(GL15.glGenBuffers(), GL15::glDeleteBuffers);
        GL15.glBindBuffer(GL31.GL_UNIFORM_BUFFER, buffer);
        GL15.glBufferData(GL31.GL_UNIFORM_BUFFER, bytes, GL15.GL_STREAM_DRAW);
        return buffer;
    }

    static int faceCode(int slot) {
        int orientation = !TileGlass.shellSlotVisible(slot, false) ? 1 : !TileGlass.shellSlotVisible(slot, true) ? -1 : 0;
        return TileGlass.shellOrder().get(slot) * 3 + orientation + 1;
    }

    private int uploadMesh() {
        var order = TileGlass.shellOrder();
        var faces = TableTilePass.GlassSurfaces.FACES;
        int vertexCount = order.stream().mapToInt(side -> faces.get(side).size()).sum();
        try (var meshData = new Resources()) {
            var vertices = meshData.own(MemoryUtil.memAllocFloat(vertexCount * VERTEX_FLOATS), MemoryUtil::memFree);
            var indices = meshData.own(MemoryUtil.memAllocShort(vertexCount / 4 * 6), MemoryUtil::memFree);
            var meshIndices = new HashMap<TableTilePass.ShellVertex, Short>();
            var quad = new short[4];
            for (int slot = 0; slot < order.size(); slot++) {
                meshIndices.clear();
                var face = faces.get(order.get(slot));
                int faceCode = faceCode(slot);
                for (int i = 0; i < face.size(); i++) {
                    var sample = face.get(i);
                    Short index = meshIndices.get(sample);
                    if (index == null) {
                        index = (short) (vertices.position() / VERTEX_FLOATS);
                        meshIndices.put(sample, index);
                        var v = sample.geometry();
                        vertices.put(v.x()).put(v.y()).put(v.z()).put(v.nx()).put(v.ny()).put(v.nz())
                                .put(v.u()).put(v.v()).put(sample.roughness()).put(sample.coating()).put(faceCode);
                    }
                    quad[i % 4] = index;
                    if (i % 4 == 3)
                        indices.put(quad[0]).put(quad[1]).put(quad[2]).put(quad[2]).put(quad[3]).put(quad[0]);
                }
            }
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, vertices.flip(), GL15.GL_STATIC_DRAW);
            GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, ebo);
            GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, indices.flip(), GL15.GL_STATIC_DRAW);
            return indices.remaining();
        }
    }

    void draw(List<TableTilePass.GlassTile> sorted) {
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(false);
        RenderSystem.colorMask(true, true, true, true);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA,
                GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD, GL14.GL_FUNC_ADD);

        GL20.glUseProgram(program);
        GL20.glUniformMatrix4fv(modelView, false, RenderSystem.getModelViewMatrix().get(matrixData));
        GL20.glUniformMatrix4fv(projection, false, RenderSystem.getProjectionMatrix().get(matrixData));
        GL20.glUniform1f(fogStart, RenderSystem.getShaderFogStart());
        GL20.glUniform1f(fogEnd, RenderSystem.getShaderFogEnd());
        var entityShader = GameRenderer.getRendertypeEntityTranslucentEmissiveShader();
        if (entityShader != null) RenderSystem.setupShaderLights(entityShader);
        uploadLight(light0, entityShader == null ? null : entityShader.LIGHT0_DIRECTION);
        uploadLight(light1, entityShader == null ? null : entityShader.LIGHT1_DIRECTION);

        GL30.glBindVertexArray(vao);
        GL30.glBindBufferBase(GL31.GL_UNIFORM_BUFFER, 0, poses);
        GL30.glBindBufferBase(GL31.GL_UNIFORM_BUFFER, 1, visibility);
        // Contiguous chunks preserve primitive order across mixed front/back views and table boundaries.
        for (int first = 0; first < sorted.size(); first += CAPACITY) {
            int count = Math.min(CAPACITY, sorted.size() - first);
            visibilityData.clear();
            for (int i = 0; i < count; i++) {
                var tile = sorted.get(first + i);
                tile.matrix.get(i * POSE_BYTES, poseData);
                packedNormal.set(tile.normalMatrix)
                        .m03(tile.up.x).m13(tile.up.y).m23(tile.up.z).m33(tile.viewedFromBack ? 1 : -1)
                        .m30(tile.lamp.x).m31(tile.lamp.y).m32(tile.lamp.z)
                        .get(i * POSE_BYTES + 64, poseData);
                for (int side = 0; side < 6; side++) {
                    var face = tile.faceValues(side);
                    for (int c = 0; c < 4; c++) visibilityData.putFloat(face == null ? 1 : face.ambient()[c]);
                    for (int c = 0; c < 4; c++) visibilityData.putFloat(face == null ? 1 : face.direct()[c]);
                }
            }
            GL15.glBindBuffer(GL31.GL_UNIFORM_BUFFER, poses);
            GL15.glBufferSubData(GL31.GL_UNIFORM_BUFFER, 0L, poseData.limit(count * POSE_BYTES));
            GL15.glBindBuffer(GL31.GL_UNIFORM_BUFFER, visibility);
            GL15.glBufferSubData(GL31.GL_UNIFORM_BUFFER, 0L, visibilityData.flip());
            GL31.glDrawElementsInstanced(GL11.GL_TRIANGLES, indexCount, GL11.GL_UNSIGNED_SHORT, 0L, count);
            poseData.clear();
        }
    }

    private static void uploadLight(int location, Uniform uniform) {
        if (uniform == null) {
            GL20.glUniform3f(location, 0, 0, 0);
            return;
        }
        var data = uniform.getFloatBuffer();
        GL20.glUniform3f(location, data.get(0), data.get(1), data.get(2));
    }

    @Override
    public void close() {
        resources.close();
    }

    /** Keeps ownership of every successful allocation, including an unfinished constructor. */
    static final class Resources implements AutoCloseable {
        private final ArrayDeque<Runnable> releases = new ArrayDeque<>();

        static <T> T initialize(Function<Resources, T> create) {
            var resources = new Resources();
            try {
                return create.apply(resources);
            } catch (RuntimeException | Error failure) {
                resources.releaseAll(failure);
                throw failure;
            }
        }

        <T> T own(T resource, Consumer<T> release) {
            try {
                releases.push(() -> release.accept(resource));
            } catch (RuntimeException | Error failure) {
                try {
                    release.accept(resource);
                } catch (RuntimeException | Error cleanup) {
                    if (cleanup != failure) failure.addSuppressed(cleanup);
                }
                throw failure;
            }
            return resource;
        }

        private Throwable releaseAll(Throwable failure) {
            Runnable release;
            while ((release = releases.poll()) != null) {
                try {
                    release.run();
                } catch (RuntimeException | Error cleanup) {
                    if (failure == null) failure = cleanup;
                    else if (failure != cleanup) failure.addSuppressed(cleanup);
                }
            }
            return failure;
        }

        @Override
        public void close() {
            var failure = releaseAll(null);
            if (failure instanceof RuntimeException error) throw error;
            if (failure instanceof Error error) throw error;
        }
    }
}
//?}
