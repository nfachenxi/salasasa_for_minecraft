package cn.satori.mahjong.protocol;

import com.google.gson.JsonParser;

import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/** A table-local ceiling source; presentation cameras never move the lamp. */
public final class TileLighting {
    private static final float HEIGHT = readHeight();
    private static final int COLOR_STEPS = 16384;
    private static final double[] FROM_SRGB = new double[256];
    private static final double[] TO_SRGB = new double[COLOR_STEPS + 1];
    private static final int EXP_STEPS = 256;
    private static final int EXP_MIN = -40;
    private static final int EXP_MAX = 18;
    private static final float[] REFLECTION_EXP = new float[(EXP_MAX - EXP_MIN) * EXP_STEPS + 1];

    static {
        for (int i = 0; i < FROM_SRGB.length; i++) {
            double srgb = i / 255.0;
            FROM_SRGB[i] = srgb <= .04045 ? srgb / 12.92 : Math.pow((srgb + .055) / 1.055, 2.4);
        }
        for (int i = 0; i <= COLOR_STEPS; i++) {
            double linear = i / (double) COLOR_STEPS;
            TO_SRGB[i] = 255 * (linear <= .0031308 ? linear * 12.92 : 1.055 * Math.pow(linear, 1 / 2.4) - .055);
        }
        for (int i = 0; i < REFLECTION_EXP.length; i++)
            REFLECTION_EXP[i] = (float) Math.exp(EXP_MIN + i / (double) EXP_STEPS);
    }

    private TileLighting() {}

    private static float readHeight() {
        try (var input =
                TileLighting.class.getResourceAsStream(
                        "/assets/satori_mahjong/models/tile_appearance.json")) {
            if (input == null) throw new IllegalStateException("Missing tile lighting source");
            return JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8))
                    .getAsJsonObject()
                    .getAsJsonObject("lighting")
                    .get("height")
                    .getAsFloat();
        } catch (java.io.IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    public static float height() {
        return TileGeometry.WIDTH * HEIGHT;
    }

    /** Vertex tint for the buffered entity passes, using the resin shader's studio lamp and AO. */
    public static int resinTint(int color, float printed, float facing, float ambient, float direct) {
        return resinTint(color, printed, facing, ambient, direct, 0f);
    }

    static int resinTint(int color, float printed, float facing, float ambient, float direct, float fill) {
        float face = smoothstep((printed - .65f) / .33f);
        float bounce = .610f + .210f * face;
        float lit = .740f + .160f * face;
        float key = (lit - bounce) * smoothstep(facing / .85f) * direct;
        float a2 = ambient * ambient;
        float albedoFactor = 2.0404f * a2 - 4.7951f * ambient + 2.7552f;
        float neutral = -.3324f * a2 + .6417f * ambient + .6903f;
        int r = shade(color >> 16 & 255, ambient, bounce + fill, key, albedoFactor, neutral);
        int g = shade(color >> 8 & 255, ambient, bounce + fill, key, albedoFactor, neutral);
        int b = shade(color & 255, ambient, bounce + fill, key, albedoFactor, neutral);
        return color & 0xFF000000 | r << 16 | g << 8 | b;
    }

    private static int shade(int channel, float ambient, float bounce, float key, float a, float b) {
        double albedo = FROM_SRGB[channel];
        double indirect = Math.clamp((albedo * a + b) * ambient, ambient, 1);
        double shaded = albedo * (bounce * indirect + key);
        double index = Math.clamp(shaded, 0, 1) * COLOR_STEPS;
        int lower = Math.min((int) index, COLOR_STEPS - 1);
        return (int) Math.round(TO_SRGB[lower] + (index - lower) * (TO_SRGB[lower + 1] - TO_SRGB[lower]));
    }

    private static float smoothstep(float value) {
        float t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }

    public static float studioReflection(float reflectedUp, float roughness) {
        float variance = .060f + roughness * roughness * .30f;
        // Unit view/up/normal vectors bound the lobe. The near-zero view fallback
        // can reach reflectedUp=2; the upper end includes that case.
        float power = (reflectedUp - 1) / variance;
        if (power <= EXP_MIN) return 0;
        double index = (Math.min(power, EXP_MAX) - (double) EXP_MIN) * EXP_STEPS;
        int lower = Math.min((int) index, REFLECTION_EXP.length - 2);
        float exp = REFLECTION_EXP[lower] + (float) (index - lower) * (REFLECTION_EXP[lower + 1] - REFLECTION_EXP[lower]);
        return (.192f / variance) * exp;
    }

    public static Vector2f encodeDirection(Vector3f direction) {
        if (!Float.isFinite(direction.x)
                || !Float.isFinite(direction.y)
                || !Float.isFinite(direction.z)
                || direction.lengthSquared() == 0)
            throw new IllegalArgumentException("Invalid studio direction");
        var n = new Vector3f(direction).normalize();
        n.div(Math.abs(n.x) + Math.abs(n.y) + Math.abs(n.z));
        if (n.z < 0) {
            float x = n.x;
            n.x = (1 - Math.abs(n.y)) * Math.copySign(1, x);
            n.y = (1 - Math.abs(x)) * Math.copySign(1, n.y);
        }
        return new Vector2f(n.x, n.y);
    }

    public static Vector3f decodeDirection(Vector2f encoded) {
        var n = new Vector3f(encoded.x, encoded.y, 1 - Math.abs(encoded.x) - Math.abs(encoded.y));
        float t = Math.max(-n.z, 0);
        n.x += n.x >= 0 ? -t : t;
        n.y += n.y >= 0 ? -t : t;
        return n.normalize();
    }

    public static Matrix4f instanceNormal(
            Matrix4f modelView, TileLens lens, Vector3f lamp, Vector3f up) {
        // mat3 reads only the normal block. Unused row/column carry optics and the lamp.
        var sky = encodeDirection(up);
        return new Matrix4f(modelView)
                .invert()
                .transpose()
                .m03(lens.zoom())
                .m13(lens.distance())
                .m23(sky.x)
                .m33(sky.y)
                .m30(lamp.x)
                .m31(lamp.y)
                .m32(lamp.z);
    }

    private static int coordinate(float value) {
        short encoded = Float.floatToFloat16(value);
        if (!Float.isFinite(value) || !Float.isFinite(Float.float16ToFloat(encoded)))
            throw new IllegalArgumentException("Invalid table light coordinate");
        return encoded & 0xffff;
    }

    // Native stick cubes already provide two unused short UV channels; no new vertex stream.
    public static int packedOverlay(Vector3f lamp) {
        return coordinate(lamp.x) | (coordinate(lamp.y) << 16);
    }

    public static int packedLight(Vector3f lamp, Vector3f up) {
        var v = encodeDirection(up);
        int a = Math.round((v.x * .5f + .5f) * 255), b = Math.round((v.y * .5f + .5f) * 255);
        return coordinate(lamp.z) | (a << 16) | (b << 24);
    }
}
