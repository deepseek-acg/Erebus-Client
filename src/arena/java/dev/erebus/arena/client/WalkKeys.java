package dev.erebus.arena.client;

import dev.erebus.client.input.HeldViewKeys;

/** Which movement keys walk towards a point while the camera looks wherever a module needs it. */
final class WalkKeys {
    private WalkKeys() {
    }

    /**
     * Forward and left, each -1, 0 or 1: the key combination that walks closest to a point {@code dx}, {@code dz} away
     * when the keys mean {@code playerYaw}.
     */
    static int[] towards(double dx, double dz, float playerYaw) {
        if (dx * dx + dz * dz < 1e-6) return new int[]{0, 0};
        float to = (float) Math.toDegrees(Math.atan2(-dx, dz));
        return HeldViewKeys.translate(1, 0, playerYaw, to);
    }
}
