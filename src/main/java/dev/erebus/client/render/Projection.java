package dev.erebus.client.render;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector4f;

/**
 * Projects world positions onto the screen, using the camera of the last rendered frame. Lets the client draw
 * world labels as crisp 2D text on the HUD instead of in-world text.
 */
public final class Projection {
    private static final Matrix4f VIEW_PROJ = new Matrix4f();
    private static final FrustumIntersection FRUSTUM = new FrustumIntersection();
    private static Vec3 camera = Vec3.ZERO;
    private static boolean valid;
    private static float lastDistance;

    private Projection() {
    }

    /** Called once per frame from world rendering. The view matrix works on camera-relative positions. */
    public static void update(Matrix4fc view, Matrix4fc projection, Vec3 cameraPos) {
        VIEW_PROJ.set(projection).mul(view);
        FRUSTUM.set(VIEW_PROJ);
        camera = cameraPos;
        valid = true;
    }

    /**
     * Whether any of this world box is inside the view of the frame being drawn (true before the first frame). World
     * outlines are never culled by the game: every one is built and drawn even behind you, so the modules that draw
     * many skip the ones out of view here.
     */
    public static boolean visible(net.minecraft.world.phys.AABB b) {
        if (!valid) return true;
        return FRUSTUM.testAab((float) (b.minX - camera.x), (float) (b.minY - camera.y), (float) (b.minZ - camera.z),
                (float) (b.maxX - camera.x), (float) (b.maxY - camera.y), (float) (b.maxZ - camera.z));
    }

    /** Screen position in GUI units, or null when the point is behind the camera. */
    public static float[] toScreen(Vec3 world) {
        if (!valid) return null;
        lastDistance = (float) world.distanceTo(camera);
        Vector4f v = new Vector4f((float) (world.x - camera.x), (float) (world.y - camera.y), (float) (world.z - camera.z), 1f);
        VIEW_PROJ.transform(v);
        if (v.w <= 0.05f) return null;
        float nx = v.x / v.w, ny = v.y / v.w;
        var window = Minecraft.getInstance().getWindow();
        float sx = (nx * 0.5f + 0.5f) * window.getGuiScaledWidth();
        float sy = (1f - (ny * 0.5f + 0.5f)) * window.getGuiScaledHeight();
        return new float[]{sx, sy};
    }

    /** How far from the camera the point of the last {@link #toScreen} call was (world labels shrink with it). */
    public static float lastDistance() {
        return lastDistance;
    }

    public static Vec3 camera() {
        return camera;
    }
}
