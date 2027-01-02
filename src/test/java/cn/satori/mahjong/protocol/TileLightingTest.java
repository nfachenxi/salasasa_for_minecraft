package cn.satori.mahjong.protocol;

import static org.junit.jupiter.api.Assertions.*;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class TileLightingTest {
    @Test
    void resinLookupMatchesReferenceToWithinOneColorByte() {
        for (int channel = 0; channel < 256; channel++) {
            int color = 0x71_000000 | channel * 0x010101;
            for (float printed : new float[]{0, .8f, 1})
                for (int a = 0; a <= 20; a++)
                    for (float direct : new float[]{0, .25f, .75f, 1})
                        for (float facing : new float[]{-.6f, 0, .15f, .43f, .85f, 1}) {
                            float ambient = a / 20f;
                            int expected = referenceShade(channel, printed, facing, ambient, direct);
                            int actual = TileLighting.resinTint(color, printed, facing, ambient, direct);
                            assertEquals(0x71, actual >>> 24);
                            assertEquals(actual & 255, actual >>> 8 & 255);
                            assertEquals(actual & 255, actual >>> 16 & 255);
                            assertEquals(expected, actual & 255, 1);
                        }
        }
    }

    @Test
    void reflectionLookupMatchesTheContinuousLobeAcrossSurfaceRoughness() {
        for (int material = 0; material <= 255; material++) {
            float roughness = material / 255f;
            float variance = .060f + roughness * roughness * .30f;
            for (int angle = -200; angle <= 200; angle++) {
                float reflectedUp = angle / 100f;
                float expected = (.192f / variance) * (float) Math.exp((reflectedUp - 1) / variance);
                assertEquals(expected, TileLighting.studioReflection(reflectedUp, roughness),
                        Math.max(1e-12f, expected * 5e-6f));
            }
        }
    }

    private static int referenceShade(int channel, float printed, float facing, float ambient, float direct) {
        float face = smooth((printed - .65f) / .33f);
        float bounce = .610f + .210f * face;
        float lit = .740f + .160f * face;
        float key = (lit - bounce) * smooth(facing / .85f) * direct;
        float a2 = ambient * ambient;
        float a = 2.0404f * a2 - 4.7951f * ambient + 2.7552f;
        float b = -.3324f * a2 + .6417f * ambient + .6903f;
        double srgb = channel / 255.0;
        double albedo = srgb <= .04045 ? srgb / 12.92 : Math.pow((srgb + .055) / 1.055, 2.4);
        double shaded = albedo * (bounce * Math.clamp((albedo * a + b) * ambient, ambient, 1) + key);
        return (int) Math.round(255 * (shaded <= .0031308 ? shaded * 12.92
                : 1.055 * Math.pow(shaded, 1 / 2.4) - .055));
    }

    private static float smooth(float value) {
        float t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }

    @Test
    void tableLampUsesTheSharedTileWidthAndMovesWithItsOwnTable() {
        assertEquals(18 * TileGeometry.WIDTH, TileLighting.height(), 1e-6);
        var lamp = new Vector3f(0, 1.003f + TileLighting.height(), 0);
        var a = new Matrix4f().translate(-5, 2, -8).rotateY(.6f);
        var b = new Matrix4f().translate(7, 2, -8).rotateY(-.4f);
        var la = a.transformPosition(new Vector3f(lamp));
        var lb = b.transformPosition(new Vector3f(lamp));
        assertEquals(12, lb.x - la.x, 1e-6);
        assertEquals(la.y, lb.y, 1e-6);
        assertEquals(la.z, lb.z, 1e-6);
    }

    @Test
    void packedInstanceLampAndLensNeverChangeTheNormalBlock() {
        var model = new Matrix4f().translate(2, 1, -4).rotateXYZ(.4f, .8f, -.2f).scale(.7f);
        var lens = new TileLens(2.3f, 8.6f);
        var lamp = new Vector3f(-4, 5, -9);
        var packed = TileLighting.instanceNormal(model, lens, lamp, new Vector3f(0, 1, 0));
        assertEquals(new Matrix3f(new Matrix4f(model).invert().transpose()), new Matrix3f(packed));
        assertEquals(lamp, packed.getTranslation(new Vector3f()));
        assertEquals(lens.zoom(), packed.m03());
        assertEquals(lens.distance(), packed.m13());
        assertEquals(
                new Vector3f(0, 1, 0),
                TileLighting.decodeDirection(new org.joml.Vector2f(packed.m23(), packed.m33())));
    }

    @Test
    void studioUpSurvivesBothOctahedralHemispheres() {
        for (var n :
                new Vector3f[] {
                    new Vector3f(1, 2, 3),
                    new Vector3f(-2, 1, -3),
                    new Vector3f(0, -1, 0),
                    new Vector3f(0, 0, -1)
                })
            assertTrue(
                    new Vector3f(n)
                                    .normalize()
                                    .distance(
                                            TileLighting.decodeDirection(
                                                    TileLighting.encodeDirection(n)))
                            < 1e-6);
    }

    @Test
    void stickLightCoordinatesPreserveSignedCameraRelativePositions() {
        for (var p :
                new Vector3f[] {
                    new Vector3f(-12.35f, 3.14f, -27.68f), new Vector3f(10000, -7000, 6000)
                }) {
            int xy = TileLighting.packedOverlay(p),
                    z = TileLighting.packedLight(p, new Vector3f(0, 1, 0));
            var actual =
                    new Vector3f(
                            Float.float16ToFloat((short) xy),
                            Float.float16ToFloat((short) (xy >>> 16)),
                            Float.float16ToFloat((short) z));
            assertTrue(actual.distance(p) <= .028f);
            int packed = TileLighting.packedLight(p, new Vector3f(.2f, -.5f, -.8f));
            var up =
                    TileLighting.decodeDirection(
                            new org.joml.Vector2f(
                                    ((packed >>> 16) & 255) / 255f * 2 - 1,
                                    ((packed >>> 24) & 255) / 255f * 2 - 1));
            assertTrue(up.distance(new Vector3f(.2f, -.5f, -.8f).normalize()) < .02f);
        }
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        TileLighting.packedLight(
                                new Vector3f(0, 0, Float.NaN), new Vector3f(0, 1, 0)));
    }
}
