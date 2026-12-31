package dev.erebus.client.module.combat;

import dev.erebus.client.module.combat.crystal.PlaceRules;
import dev.erebus.client.util.Attacks;
import dev.erebus.client.util.ExplosionDamage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * When the inventory may be opened just to put a spare totem in the hotbar, for Auto Totem's Keep hotbar slot and Anti
 * D-Tap's Totem slot alike. An open inventory stops everything you do, so it waits while you attack and while an
 * opponent stands where you could crystal them. The rest of a fight is fine. Auto Totem's visit for the offhand asks
 * nothing here: the inventory is open then anyway, and the spare goes in with it.
 */
final class SpareTotem {
    /** What {@link #next} returns for the offhand, and for nothing left to do. */
    static final int OFFHAND = 9, NONE = -1;
    /** Damage (half hearts) that makes a spot good: Crystal Aura's own Min damage, as it comes. */
    private static final float GOOD_DAMAGE = 6;
    /** How often to look for a good spot, and how long one counts after it's gone: people step in and out of them. */
    private static final long LOOK_MS = 100, KEEP_MS = 500;

    private static long lookedAt, spotAt;

    private SpareTotem() {
    }

    /** Whether nothing you're doing, or could do to an opponent right now, would be cut short by the inventory. */
    static boolean mayRefill() {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me == null || me.isUsingItem() || me.isHandsBusy()) return false;
        // not mid-jump, mid-fall or gliding, where the keys matter most: walking touches the ground often enough
        if (!me.onGround() && !me.isInWater() && !me.isPassenger()) return false;
        if (Attacks.running() || AutoSafeAnchor.holdingAnchors() || CrystalAura.hasSpot()) return false;
        long now = System.currentTimeMillis();
        if (now - lookedAt >= LOOK_MS) {
            lookedAt = now;
            if (goodSpot()) spotAt = now;
        }
        return now - spotAt >= KEEP_MS;
    }

    /**
     * What to fetch next in an inventory that's open: the offhand's totem first, then the empty Keep hotbar slot, then
     * Anti D-Tap's. {@code keep} and {@code tap} are the hotbar slots (0-8) that need one, or {@link #NONE}. Each is
     * tried once a visit ({@code tried} has a bit for each): a server that takes the totem back must not keep it open.
     */
    static int next(boolean offhand, int keep, int tap, int tried) {
        if (offhand && (tried & 1 << OFFHAND) == 0) return OFFHAND;
        if (keep >= 0 && (tried & 1 << keep) == 0) return keep;
        if (tap >= 0 && (tried & 1 << tap) == 0) return tap;
        return NONE;
    }

    /**
     * Whether you have crystals at hand and an opponent is where one would really hurt them: on obsidian or bedrock you
     * can reach and see, or already standing. Crystal Aura knows better while it runs; this is for crystalling by hand.
     */
    private static boolean goodSpot() {
        Minecraft mc = Minecraft.getInstance();
        Player me = mc.player;
        if (!crystals(me)) return false;
        double reach = me.blockInteractionRange();
        List<LivingEntity> foes = Targets.find(reach + 6, false, false, false, "").list();
        if (foes.isEmpty()) return false;
        List<ExplosionDamage.Reduction> armor = foes.stream().map(ExplosionDamage::reduction).toList();
        Vec3 eye = me.getEyePosition();
        double hit = me.entityInteractionRange();
        for (EndCrystal c : mc.level.getEntitiesOfClass(EndCrystal.class, me.getBoundingBox().inflate(reach),
                Entity::isAlive)) {
            if (c.getBoundingBox().distanceToSqr(eye) <= hit * hit && hurts(foes, armor, c.position())) return true;
        }
        List<Entity> entities = null;
        int r = (int) Math.ceil(reach);
        BlockPos at = BlockPos.containing(eye);
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, -r, -r), at.offset(r, r, r))) {
            if (!PlaceRules.isBase(mc.level.getBlockState(p)) || !mc.level.getBlockState(p.above()).isAir()) continue;
            if (new AABB(p).distanceToSqr(eye) > reach * reach) continue;
            Vec3 blast = new Vec3(p.getX() + 0.5, p.getY() + 1, p.getZ() + 0.5);
            if (!hurts(foes, armor, blast) || !seen(mc, eye, p, blast)) continue;
            if (entities == null) {
                entities = mc.level.getEntities((Entity) null, me.getBoundingBox().inflate(reach + 3),
                        e -> !e.isSpectator() && !e.isRemoved());
            }
            if (PlaceRules.crystalFits(mc.level, p, entities, null, List.of())) return true;
        }
        return false;
    }

    private static boolean crystals(Player me) {
        if (me.getOffhandItem().is(Items.END_CRYSTAL)) return true;
        for (int i = 0; i < 9; i++) if (me.getInventory().getItem(i).is(Items.END_CRYSTAL)) return true;
        return false;
    }

    private static boolean hurts(List<LivingEntity> foes, List<ExplosionDamage.Reduction> armor, Vec3 blast) {
        float power = ExplosionDamage.CRYSTAL_POWER;
        for (int i = 0; i < foes.size(); i++) {
            LivingEntity e = foes.get(i);
            ExplosionDamage.Reduction red = armor.get(i);
            // the most it could ever do first: the exact rating casts rays
            if (ExplosionDamage.maxDamage(e, blast, power, red) >= GOOD_DAMAGE
                    && ExplosionDamage.damage(e, blast, power, null, null, red) >= GOOD_DAMAGE) return true;
        }
        return false;
    }

    /** Whether your crosshair could be on this block: its middle or the middle of its top is in sight. */
    private static boolean seen(Minecraft mc, Vec3 eye, BlockPos p, Vec3 top) {
        for (Vec3 to : new Vec3[]{Vec3.atCenterOf(p), top.subtract(0, 0.01, 0)}) {
            var hit = mc.level.clip(new ClipContext(eye, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE,
                    mc.player));
            if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(p)) return true;
        }
        return false;
    }
}
