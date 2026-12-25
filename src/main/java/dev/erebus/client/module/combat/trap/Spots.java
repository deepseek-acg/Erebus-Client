package dev.erebus.client.module.combat.trap;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Where around an opponent a web or lava would catch them: the cells their body will be in, as the ground lies and as
 * they move, each with its chance, and a point to aim at that places there.
 */
public final class Spots {
    private static final Minecraft mc = Minecraft.getInstance();
    /** How far above the ground an opponent may be and still count as on it: a jump's height. */
    public static final double AIR_HEIGHT = 1.3;
    /** Cells tried for a point to aim at, best first. */
    private static final int SOLVED = 3;

    private Spots() {
    }

    /** A cell to place in, how likely it catches them, the point to aim at that places there, and how good it is. */
    public record Spot(BlockPos cell, double chance, Vec3 point, double score) {
    }

    /**
     * The best spot around {@code target} whose chance is at least {@code minChance} (0 to 1), or null.
     *
     * @param v       their speed, x and z in blocks per tick
     * @param lead    ticks until a placement would be in place (see {@link TrapMath#leadTicks})
     * @param window  ticks after that in which walking in still counts
     * @param fits    whether the thing can go in a cell at all (it is empty enough, it is safe for you)
     * @param click   ticks until the click goes out (the turn and a tick): a block's view has to stay clear of their
     *                body that long, as only a block placed by the crosshair can be taken by it
     */
    public static Spot best(LocalPlayer p, Entity target, double[] v, int lead, int window, double minChance,
                            Placing.Kind kind, Predicate<BlockPos> fits, int click) {
        Placing.Body body = kind == Placing.Kind.BLOCK ? ahead(target, v, click) : null;
        Integer ground = groundY(target);
        if (ground == null) return null;
        int moving = Math.min(lead, TrapMath.COAST_TICKS);
        double px = target.getX() + v[0] * moving, pz = target.getZ() + v[1] * moving;
        List<Spot> cells = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int cx = Mth.floor(px) + dx, cz = Mth.floor(pz) + dz;
                double chance = TrapMath.chance(target.getX(), target.getZ(), v[0], v[1], TrapMath.HALF_WIDTH, cx, cz,
                        lead, window);
                if (chance < minChance) continue;
                // the feet first, and the cell above when the feet can't take it: lava over their head still runs down
                for (int y = ground; y <= ground + 1; y++) {
                    BlockPos cell = new BlockPos(cx, y, cz);
                    if (!Placing.nearEnough(p, cell) || !fits.test(cell)) continue;
                    double gap = TrapMath.flatDistance(p.getX(), p.getZ(), cx, cz);
                    cells.add(new Spot(cell, chance, null, TrapMath.preference(chance, gap, y - ground)));
                    break;
                }
            }
        }
        cells.sort(Comparator.comparingDouble(Spot::score).reversed());
        for (int i = 0; i < Math.min(SOLVED, cells.size()); i++) {
            Spot s = cells.get(i);
            Vec3 point = Placing.solve(p, s.cell(), kind, body);
            if (point != null) return new Spot(s.cell(), s.chance(), point, s.score());
        }
        return null;
    }

    /** Where an opponent's body will be every other tick up to {@code ticks} from now, at their speed. */
    public static Placing.Body ahead(Entity e, double[] v, int ticks) {
        List<AABB> boxes = new ArrayList<>();
        for (int t = 2; t <= Math.max(2, ticks); t += 2) {
            int moving = Math.min(t, TrapMath.COAST_TICKS);
            boxes.add(e.getBoundingBox().move(v[0] * moving, 0, v[1] * moving));
        }
        return new Placing.Body(e, boxes);
    }

    /**
     * The y of the cell an opponent's feet are in or will land in: where they stand, or the ground under them when
     * they are no higher than a jump over it. Null when they are higher (falling from far, flying).
     */
    public static Integer groundY(Entity e) {
        if (e.onGround()) return Mth.floor(e.getY() + 1e-3);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int x = Mth.floor(e.getX()), z = Mth.floor(e.getZ());
        int top = Mth.floor(e.getY());
        for (int y = top; y >= Mth.floor(e.getY() - AIR_HEIGHT - 1); y--) {
            pos.set(x, y - 1, z);
            BlockState below = mc.level.getBlockState(pos);
            if (!below.getCollisionShape(mc.level, pos).isEmpty()) {
                double floor = y - 1 + below.getCollisionShape(mc.level, pos).max(Direction.Axis.Y);
                return e.getY() - floor <= AIR_HEIGHT ? Mth.floor(floor + 1e-3) : null;
            }
        }
        return null;
    }

    /** Whether they are stuck in a cobweb: one touches their body. */
    public static boolean webbed(Entity e) {
        AABB b = e.getBoundingBox().deflate(1e-3);
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(b.minX, b.minY, b.minZ),
                BlockPos.containing(b.maxX, b.maxY, b.maxZ))) {
            if (mc.level.getBlockState(pos).is(Blocks.COBWEB)) return true;
        }
        return false;
    }

    /** Whether there is water in the cell or right next to it (above or to a side), which would quench lava. */
    public static boolean waterNear(BlockPos cell) {
        if (mc.level.getFluidState(cell).is(FluidTags.WATER)) return true;
        for (Direction d : Direction.values()) {
            if (d != Direction.DOWN && mc.level.getFluidState(cell.relative(d)).is(FluidTags.WATER)) return true;
        }
        return false;
    }

    /** Whether your body, now or over the next few ticks at your speed, would be in the cell. */
    public static boolean inYourWay(LocalPlayer p, BlockPos cell, int ticks, double margin) {
        AABB c = new AABB(cell).inflate(margin, 0, margin);
        AABB body = p.getBoundingBox();
        double vx = p.getDeltaMovement().x, vz = p.getDeltaMovement().z;
        for (int t = 0; t <= ticks; t++) {
            if (body.move(vx * t, 0, vz * t).intersects(c)) return true;
        }
        return false;
    }
}
