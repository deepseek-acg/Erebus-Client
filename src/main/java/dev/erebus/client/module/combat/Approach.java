package dev.erebus.client.module.combat;

import dev.erebus.client.module.combat.clicker.ClickerMath;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Someone predicted to come into reach, and the ticks until they do: who a clicker keeps its click for. */
record Approach(String name, double ticks) {
    /** The farthest outside reach an opponent closing on the crosshair is looked at, in blocks. */
    private static final double MAX_REACH_OUT = 6;
    /** The longest anyone is watched for before they arrive: 2 s (40 ticks). A slower approach isn't "about to" arrive. */
    private static final double WATCH_TICKS = 40;

    /**
     * The opponent who will come into reach soonest while you look at them, or null. Only someone actually closing the
     * gap counts (a strafe or a retreat never arrives), and only someone the crosshair is already on the line of, so the
     * click it is held for is one that lands (see {@link ClickerMath#arrival}).
     */
    static Approach soonest() {
        Minecraft mc = Minecraft.getInstance();
        double reach = mc.player.entityInteractionRange();
        Vec3 eye = mc.player.getEyePosition(1f);
        Vec3 view = mc.player.getViewVector(1f);
        // movement over the last tick, for both of us: a remote player's deltaMovement is not what it moves by (the
        // client moves them with its own position packets), while x - xo is exactly the step everyone took
        Vec3 ours = new Vec3(mc.player.getX() - mc.player.xo, mc.player.getY() - mc.player.yo,
                mc.player.getZ() - mc.player.zo);
        AABB around = mc.player.getBoundingBox().inflate(reach + MAX_REACH_OUT + 1);
        Approach best = null;
        for (LivingEntity le : mc.level.getEntitiesOfClass(LivingEntity.class, around,
                e -> e != mc.player && e.isAlive() && !e.isRemoved() && !e.isSpectator())) {
            Vec3 rel = new Vec3(le.getX() - le.xo, le.getY() - le.yo, le.getZ() - le.zo).subtract(ours);
            AABB pick = le.getBoundingBox().inflate(le.getPickRadius());
            double ticks = ClickerMath.arrival(pick, eye, view, reach, MAX_REACH_OUT, rel);
            if (!(ticks <= WATCH_TICKS)) continue; // not closing, not under the crosshair, or too slow to count
            if (best == null || ticks < best.ticks()) best = new Approach(le.getName().getString(), ticks);
        }
        return best;
    }
}
