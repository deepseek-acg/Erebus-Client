package dev.erebus.client.module.combat;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Collection;
import java.util.List;

/**
 * Who a spear stab hits. The stab's packet names nobody: the server looks along your view itself and hits everyone in
 * the spear's range ({@code PiercingWeapon.attack}). The entity under the crosshair isn't always one of them: the game
 * falls back to the plain reach for it, which also finds someone too close for the spear.
 */
public final class SpearHits {
    private SpearHits() {
    }

    /** The nearest living entity a stab by {@code p} hits right now, found the way the server does, or null. */
    public static LivingEntity target(Player p) {
        Collection<EntityHitResult> hits = ProjectileUtil.getHitEntitiesAlong(p, p.getAttackRangeWith(p.getMainHandItem()),
                e -> PiercingWeapon.canHitEntity(p, e), ClipContext.Block.COLLIDER).map(block -> List.of(), c -> c);
        Vec3 eye = p.getEyePosition();
        LivingEntity nearest = null;
        double best = Double.MAX_VALUE;
        for (EntityHitResult hit : hits) {
            Entity e = hit.getEntity();
            double d = eye.distanceToSqr(hit.getLocation());
            if (d >= best || !(e instanceof LivingEntity le)) continue;
            best = d;
            nearest = le;
        }
        return nearest;
    }
}
