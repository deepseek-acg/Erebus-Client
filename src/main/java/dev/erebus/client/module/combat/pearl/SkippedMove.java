package dev.erebus.client.module.combat.pearl;

/**
 * Whether the server is about to throw one of your movement packets away.
 *
 * <p>Paper and the servers built on it do that once after every teleport, a pearl landing included: the first move
 * that starts from another place or view than the last one it told plugins about is dropped, and with it goes the mark
 * the teleport left. Turning and using an item in the same tick is such a move, since the use brings the new view
 * ahead of the movement packet. The next packet then counts as two ticks of movement, and a wind charge thrown right
 * after it leaves with twice your speed, far off the pearl.
 *
 * <p>This follows the same few numbers the server keeps ({@code lastPosX}, {@code justTeleported}), from the packets
 * that go out. Vanilla servers drop nothing.
 */
public final class SkippedMove {
    /** The server tells plugins about a move only past this, in blocks squared or degrees. */
    private static final double TOLD_SQR = 1 / 256.0;
    private static final float TOLD_TURN = 10;

    /** The connection's own, fed from the packets as they leave. */
    public static final SkippedMove OWN = new SkippedMove();

    private double x, y, z, toldX, toldY, toldZ;
    private float yaw, pitch, toldYaw, toldPitch;
    private boolean teleported;

    /** The server put you here. */
    public synchronized void teleported(double x, double y, double z, float yaw, float pitch) {
        this.x = toldX = x;
        this.y = toldY = y;
        this.z = toldZ = z;
        this.yaw = toldYaw = wrap(yaw);
        this.pitch = toldPitch = pitch;
        teleported = true;
    }

    /** An item was used, which hands the server the view ahead of the movement packet. */
    public synchronized void used(float yaw, float pitch) {
        this.yaw = wrap(yaw);
        this.pitch = pitch;
    }

    /** A movement packet went out; what it doesn't carry is NaN. Returns whether the server drops it. */
    public synchronized boolean moved(double x, double y, double z, float yaw, float pitch) {
        double nx = Double.isNaN(x) ? this.x : x, ny = Double.isNaN(x) ? this.y : y, nz = Double.isNaN(x) ? this.z : z;
        boolean turned = !Float.isNaN(yaw);
        float nYaw = turned ? yaw : this.yaw, nPitch = turned ? pitch : this.pitch;
        double dx = nx - toldX, dy = ny - toldY, dz = nz - toldZ;
        if (dx * dx + dy * dy + dz * dz > TOLD_SQR
                || Math.abs(nYaw - toldYaw) + Math.abs(nPitch - toldPitch) > TOLD_TURN) {
            boolean elsewhere = toldX != this.x || toldY != this.y || toldZ != this.z || toldYaw != this.yaw
                    || toldPitch != this.pitch;
            toldX = nx;
            toldY = ny;
            toldZ = nz;
            toldYaw = nYaw;
            toldPitch = nPitch;
            if (elsewhere && teleported) {
                teleported = false;
                return true;
            }
        }
        this.x = nx;
        this.y = ny;
        this.z = nz;
        this.yaw = wrap(nYaw);
        this.pitch = nPitch;
        return false;
    }

    /** Whether using an item with a new view now would cost the move after it. */
    public synchronized boolean due() {
        return teleported;
    }

    private static float wrap(float degrees) {
        float d = degrees % 360;
        return d >= 180 ? d - 360 : d < -180 ? d + 360 : d;
    }
}
