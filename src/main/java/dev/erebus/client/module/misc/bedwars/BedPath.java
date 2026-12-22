package dev.erebus.client.module.misc.bedwars;

import java.util.Arrays;
import java.util.PriorityQueue;
import net.minecraft.core.BlockPos;

/** The quickest way through a bed's cover: how long the blocks take that have to go before the bed can be reached. */
public final class BedPath {
    /** A block that can't be broken. */
    public static final int NEVER = Integer.MAX_VALUE;
    /** How deep under the bed the way may lead: digging in from below is a way in too. */
    private static final int BELOW = 2;

    private BedPath() {
    }

    /** The ticks a block takes to break; 0 for one that isn't in the way, {@link #NEVER} for one that won't break. */
    public interface Cost {
        int ticks(int x, int y, int z);
    }

    /**
     * The ticks of mining on the quickest way from the open air {@code range} blocks away to the bed, moving through
     * the sides of blocks; 0 when the bed is open and -1 when no way was found.
     */
    public static int ticks(BlockPos foot, BlockPos head, Cost cost, int range) {
        int x0 = Math.min(foot.getX(), head.getX()) - range, z0 = Math.min(foot.getZ(), head.getZ()) - range;
        int y0 = foot.getY() - BELOW;
        int nx = Math.abs(foot.getX() - head.getX()) + 2 * range + 1;
        int nz = Math.abs(foot.getZ() - head.getZ()) + 2 * range + 1;
        int ny = BELOW + range + 1;
        int[] best = new int[nx * ny * nz];
        Arrays.fill(best, NEVER);
        PriorityQueue<int[]> open = new PriorityQueue<>((a, b) -> Integer.compare(a[0], b[0])); // {ticks, x, y, z}
        for (BlockPos bed : new BlockPos[]{foot, head}) {
            int x = bed.getX() - x0, y = bed.getY() - y0, z = bed.getZ() - z0;
            best[(y * nz + z) * nx + x] = 0;
            open.add(new int[]{0, x, y, z});
        }
        int[][] sides = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!open.isEmpty()) {
            int[] c = open.poll();
            int x = c[1], y = c[2], z = c[3];
            if (c[0] > best[(y * nz + z) * nx + x]) continue;
            boolean edge = x == 0 || z == 0 || x == nx - 1 || z == nz - 1 || y == ny - 1;
            if (edge && cost.ticks(x + x0, y + y0, z + z0) == 0) return c[0];
            for (int[] s : sides) {
                int ax = x + s[0], ay = y + s[1], az = z + s[2];
                if (ax < 0 || ay < 0 || az < 0 || ax >= nx || ay >= ny || az >= nz) continue;
                int t = cost.ticks(ax + x0, ay + y0, az + z0);
                if (t == NEVER) continue;
                int i = (ay * nz + az) * nx + ax;
                if (c[0] + t >= best[i]) continue;
                best[i] = c[0] + t;
                open.add(new int[]{c[0] + t, ax, ay, az});
            }
        }
        return -1;
    }
}
