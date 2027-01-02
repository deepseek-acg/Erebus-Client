package dev.erebus.client.module.combat.crystal;

import dev.erebus.client.module.combat.TriggerBot;
import dev.erebus.client.util.ExplosionDamage;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Protect friends: what a blast meant for someone else may do to the friends and teammates standing near it. Crystal
 * Aura rates them in {@link CrystalEngine}, with the exposures it already has; the anchor modules ask here.
 */
public final class FriendBlast {
    /** Half hearts left on top of a blast: the health we know of is as old as your ping. */
    private static final float MARGIN = 2;
    /** Ticks a friend is carried on along their last step, about what a click takes to reach the server. */
    private static final double AHEAD = 3;

    private FriendBlast() {
    }

    /** Whether {@code taken} is more than {@code max}, or could kill a friend with {@code hp} health and absorption. */
    static boolean tooMuch(float taken, float hp, float max) {
        if (Float.isNaN(taken) || Float.isInfinite(taken)) return true;
        return taken > 0 && (taken > max || taken + MARGIN >= hp);
    }

    /** The friends and teammates close enough to {@code at} for a blast to matter, yourself left out. */
    static List<Player> near(Vec3 at, double range) {
        Minecraft mc = Minecraft.getInstance();
        List<Player> out = new ArrayList<>();
        if (mc.level == null) return out;
        for (Player p : mc.level.players()) {
            if (p == mc.player || !p.isAlive() || p.isDeadOrDying() || p.isSpectator() || p.isCreative()) continue;
            if (p.position().distanceToSqr(at) <= range * range && TriggerBot.spared(p)) out.add(p);
        }
        return out;
    }

    /** How far {@code p} moved over the last tick: other players' own speed is never sent to us. */
    static Vec3 step(Player p) {
        return p.position().subtract(p.xo, p.yo, p.zo);
    }

    /** Whether an anchor going off at {@code anchor} would do a friend more than {@code max}, now or a step on. */
    public static boolean anchorHurts(BlockPos anchor, float max) {
        Vec3 center = Vec3.atCenterOf(anchor);
        for (Player p : near(center, ExplosionDamage.ANCHOR_POWER * 2 + 2)) {
            ExplosionDamage.Reduction reduction = ExplosionDamage.reduction(p);
            float hp = p.getHealth() + p.getAbsorptionAmount();
            Vec3 ahead = step(p).scale(AHEAD);
            // no rays when even a blast in the open is fine for them
            float most = Math.max(ExplosionDamage.maxDamage(p, center, ExplosionDamage.ANCHOR_POWER, reduction),
                    ExplosionDamage.maxDamage(p, ahead, center, ExplosionDamage.ANCHOR_POWER, reduction));
            if (!tooMuch(most, hp, max)) continue;
            if (tooMuch(ExplosionDamage.damage(p, center, ExplosionDamage.ANCHOR_POWER, null, anchor, reduction), hp, max)
                    || tooMuch(ExplosionDamage.damage(p, ahead, center, ExplosionDamage.ANCHOR_POWER, null, anchor,
                    reduction), hp, max)) return true;
        }
        return false;
    }
}
