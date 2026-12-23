package dev.erebus.client.module.misc.bedwars;

import java.util.Arrays;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;

/** How many layers a bed is covered with, and which blocks belong to that cover. */
public final class BedCover {
    /** The most layers counted, and how far from a block its bed is looked for. */
    public static final int RANGE = 6;
    /** This many open blocks in a row end the cover: one alone is a hole somebody blew or dug in it. */
    private static final int OPEN = 2;
    /** Of the eight ways out of a bed, the one whose layers count: three may be thicker, and four dug open. */
    private static final int COUNTED = 3;

    private BedCover() {
    }

    /** Whether there is a block there that has to be broken to get past. */
    public interface Solid {
        boolean at(int x, int y, int z);
    }

    /** The layers on each way straight out of the bed, up and to every side of both halves, the thickest first. */
    static int[] ways(BlockPos foot, BlockPos head, Solid solid) {
        int[] out = new int[10];
        int n = 0;
        for (BlockPos half : new BlockPos[]{foot, head}) {
            BlockPos other = half == foot ? head : foot;
            for (Direction d : Direction.values()) {
                if (d == Direction.DOWN || half.relative(d).equals(other)) continue;
                int layers = 0, open = 0;
                for (int i = 1; i <= RANGE && open < OPEN; i++) {
                    boolean there = solid.at(half.getX() + d.getStepX() * i, half.getY() + d.getStepY() * i,
                            half.getZ() + d.getStepZ() * i);
                    if (there) layers++;
                    open = there ? 0 : open + 1;
                }
                out[n++] = -layers;
            }
        }
        int[] ways = Arrays.copyOf(out, n);
        Arrays.sort(ways);
        for (int i = 0; i < n; i++) ways[i] = -ways[i];
        return ways;
    }

    /**
     * The layers a bed is covered with. A cover built as a box and one built as a pyramid count the same, a wall beside
     * the bed adds nothing, and the tunnel you dig takes nothing away.
     */
    public static int layers(BlockPos foot, BlockPos head, Solid solid) {
        return ways(foot, head, solid)[COUNTED];
    }

    /**
     * Whether a block at {@code at} is part of the cover of this bed, judged by its thickest side. Blocks lower than
     * the bed are its floor, and only count with {@code below}: while you mine them they are a way in too.
     */
    public static boolean covers(BlockPos at, BlockPos foot, BlockPos head, int thickest, boolean below) {
        int k = Math.min(away(at, foot), away(at, head));
        return k <= Math.max(1, thickest) && (below || at.getY() >= foot.getY());
    }

    private static int away(BlockPos a, BlockPos b) {
        return Math.max(Math.abs(a.getY() - b.getY()),
                Math.max(Math.abs(a.getX() - b.getX()), Math.abs(a.getZ() - b.getZ())));
    }

    // ------------------------------------------------------------------------------------------------ in the world

    /** The bed block nearest to {@code at} that {@code wanted} accepts, or null when there is none in range. */
    public static BlockPos nearest(BlockGetter level, BlockPos at, Predicate<BedBlock> wanted) {
        BlockPos bed = null;
        double best = Double.MAX_VALUE;
        for (BlockPos b : BlockPos.betweenClosed(at.offset(-RANGE, -RANGE, -RANGE), at.offset(RANGE, RANGE, RANGE))) {
            if (!(level.getBlockState(b).getBlock() instanceof BedBlock block) || !wanted.test(block)) continue;
            double d = b.distSqr(at);
            if (d >= best) continue;
            best = d;
            bed = b.immutable();
        }
        return bed;
    }

    /** The layers the bed with a half at {@code bed} is covered with. */
    public static int layers(BlockGetter level, BlockPos bed) {
        return layers(bed, otherHalf(level, bed), solid(level));
    }

    /** Whether {@code at} is a bed or part of the cover of one. */
    public static boolean covers(BlockGetter level, BlockPos at, boolean below) {
        if (level.getBlockState(at).getBlock() instanceof BedBlock) return true;
        BlockPos bed = nearest(level, at, b -> true);
        if (bed == null) return false;
        BlockPos other = otherHalf(level, bed);
        return covers(at, bed, other, ways(bed, other, solid(level))[0], below);
    }

    private static BlockPos otherHalf(BlockGetter level, BlockPos bed) {
        BlockState s = level.getBlockState(bed);
        return s.getBlock() instanceof BedBlock ? bed.relative(BedBlock.getConnectedDirection(s)) : bed;
    }

    private static Solid solid(BlockGetter level) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        return (x, y, z) -> {
            BlockState s = level.getBlockState(pos.set(x, y, z));
            return !s.canBeReplaced() && !(s.getBlock() instanceof BedBlock);
        };
    }
}
