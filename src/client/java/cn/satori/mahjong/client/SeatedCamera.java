package cn.satori.mahjong.client;

import cn.satori.mahjong.*;
import cn.satori.mahjong.protocol.TableCameraFraming;

import net.minecraft.client.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;

/** Client-only camera entity. Never spawned, saved or sent to the server. */
public final class SeatedCamera {
    private static SatoriSeatPage pausedPage;

    static void pause(SatoriSeatPage page) {
        pausedPage = page;
        RenderCompat.setScreen(Minecraft.getInstance(), new net.minecraft.client.gui.screens.PauseScreen(true));
    }

    private static Marker camera;
    private static TableSeatEntity seat;
    private static BlockPos focus;
    private static int facing;
    private static TableSeatEntity departing;
    private static Vec3 from;
    private static float fromYaw, fromPitch;
    private static int oldFov;
    private static boolean oldHideGui;
    private static CameraType oldPerspective;
    private static long started;
    private static long transitionNanos;
    private static double aspect;
    private static TableCameraFraming.Settings settings = TableCameraFraming.DEFAULT;

    private SeatedCamera() {}

    public static boolean active() {
        return camera != null && seat != null;
    }

    public static boolean isLocalView(Minecraft mc) {
        return active() && mc.getCameraEntity() == camera;
    }

    public static boolean isSeated(Minecraft mc) {
        return mc.player != null && mc.player.getVehicle() instanceof TableSeatEntity;
    }

    public static boolean blocksCameraChange(Minecraft mc, Entity requested) {
        return isSeated(mc) && camera != null && requested != camera
                && mc.player.getVehicle() != departing;
    }

    public static int direction() {
        return facing;
    }

    public static BlockPos center() {
        if (!active()) throw new IllegalStateException("No seated camera");
        return seat.center();
    }

    public static TableCameraFraming.Settings settings() {
        return settings;
    }

    public static void settings(TableCameraFraming.Settings next) {
        if (settings.equals(next)) return;
        settings = next;
        if (active()) transition(220_000_000L);
    }

    public static void zoom(double steps) {
        settings(settings.withCoverage(settings.coverage() + steps * .02));
    }

    private static void transition(long duration) {
        var current = RenderCompat.mainCamera(Minecraft.getInstance());
        from = RenderCompat.camPos(current);
        fromYaw = RenderCompat.camYRot(current);
        fromPitch = RenderCompat.camXRot(current);
        started = System.nanoTime();
        transitionNanos = duration;
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        boolean wasSeated = active();
        var next = mc.player != null && mc.player.getVehicle() instanceof TableSeatEntity chair ? chair : null;
        if (mc.player == null || mc.level == null || next == null) {
            departing = null;
            reset();
            if (mc.player != null
                    && mc.level != null
                    && (RenderCompat.getScreen(mc) instanceof SeatedTableScreen
                            || RenderCompat.getScreen(mc) instanceof CameraSettingsScreen
                            || wasSeated
                                    && RenderCompat.getScreen(mc) instanceof TablePage page
                                    && page.controller().hosted != null)) RenderCompat.setScreen(mc, null);
            return;
        }
        // The server owns dismounting; do not re-enter while its passenger update is in flight.
        if (next != null && next == departing) return;
        departing = null;
        BlockPos center = next.center();
        int direction = next.direction();
        if (next != seat || !center.equals(focus) || direction != facing) {
            reset();
            seat = next;
            focus = center;
            facing = direction;
            oldFov = mc.options.fov().get();
            oldHideGui = RenderCompat.isHudHidden(mc);
            oldPerspective = mc.options.getCameraType();
            transition(650_000_000L);
            // Player dimensions keep Camera's eye-height interpolation continuous at entry.
            //? if >=26.2 {
            /*camera = new Marker(EntityTypes.PLAYER, mc.level);
            *///?} else {
            camera = new Marker(EntityType.PLAYER, mc.level);
            //?}
            camera.setPos(from.x, from.y - camera.getEyeHeight(), from.z);
            camera.setYRot(fromYaw);
            camera.setXRot(fromPitch);
            camera.setOldPosAndRot();
            aspect = (double) mc.getWindow().getWidth() / mc.getWindow().getHeight();
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.options.fov().set((int) TableCameraFraming.FOV);
            RenderCompat.setHudHidden(mc, true);
            mc.setCameraEntity(camera);
        }
        if (pausedPage != null && (RenderCompat.getScreen(mc) == null || RenderCompat.getScreen(mc) instanceof TablePage)) {
            var page = pausedPage;
            pausedPage = null;
            if (RenderCompat.getScreen(mc) == null && page.controller().seated()) RenderCompat.setScreen(mc, page);
        }
        if (mc.getCameraEntity() != camera) mc.setCameraEntity(camera);
        if (mc.options.getCameraType() != CameraType.FIRST_PERSON)
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        if (mc.getWindow().getWidth() <= 0 || mc.getWindow().getHeight() <= 0) return;
        double nextAspect = (double) mc.getWindow().getWidth() / mc.getWindow().getHeight();
        if (nextAspect != aspect) {
            aspect = nextAspect;
            transition(220_000_000L);
        }
        float t = Math.clamp((System.nanoTime() - started) / (float) transitionNanos, 0, 1);
        float eased = t * t * (3 - 2 * t);
        var pose = TableCameraFraming.fit(settings, direction, aspect);
        Vec3 target =
                new Vec3(
                        center.getX() + .5 + pose.eye().x(),
                        center.getY() + pose.eye().y(),
                        center.getZ() + .5 + pose.eye().z());
        Vec3 eye = from.lerp(target, eased);
        float yaw = (float) pose.yaw();
        camera.setOldPosAndRot();
        camera.setPos(eye.x, eye.y - camera.getEyeHeight(), eye.z);
        camera.setYRot(fromYaw + net.minecraft.util.Mth.wrapDegrees(yaw - fromYaw) * eased);
        camera.setXRot(fromPitch + ((float) pose.pitch() - fromPitch) * eased);
    }

    public static void reset() {
        pausedPage = null;
        if (camera == null) return;
        Minecraft mc = Minecraft.getInstance();
        var previous = camera;
        camera = null;
        if (mc.getCameraEntity() == previous) mc.setCameraEntity(mc.player);
        mc.options.fov().set(oldFov);
        RenderCompat.setHudHidden(mc, oldHideGui);
        mc.options.setCameraType(oldPerspective);
        seat = null;
        focus = null;
        facing = 0;
    }

    /** Restore the native camera before Screen.onClose recaptures mouse input. */
    public static boolean leave() {
        var mc = Minecraft.getInstance();
        boolean send =
                mc.player != null
                        && mc.player.getVehicle() instanceof TableSeatEntity next
                        && next != departing;
        if (send) departing = (TableSeatEntity) mc.player.getVehicle();
        reset();
        RenderCompat.setScreen(mc, null);
        return send;
    }
}
