package dev.erebus.client.module.combat;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Target helpers shared by the combat modules: who Crystal Aura and Anchor Aura may go for, and, when that's nobody,
 * why (the nearest candidate is named with the reason it was left out, so "nobody in range" never hides an obvious
 * opponent), plus the small pieces Aim Assist, Trigger Bot and the auras all need: name lists, line of sight and the
 * angle from the crosshair.
 */
public final class Targets {
    private Targets() {
    }

    /** The candidates (unsorted), and when there are none, why. */
    record Found(List<LivingEntity> list, String whyNone) {
    }

    static Found find(double range, boolean mobs, boolean creative, boolean ignoreNaked, String ignoreNames) {
        Minecraft mc = Minecraft.getInstance();
        Set<String> ignored = names(ignoreNames);
        List<LivingEntity> found = new ArrayList<>();
        String nearestWhy = null;
        double nearestDist = Double.MAX_VALUE;
        // players only (the usual case) is a short list; every loaded entity is walked only when mobs count too
        Iterable<? extends Entity> pool = mobs ? mc.level.entitiesForRendering() : mc.level.players();
        for (Entity e : pool) {
            if (!(e instanceof LivingEntity le) || e == mc.player || !le.isAlive() || le.isDeadOrDying()) continue;
            if (!(le instanceof Player) && !(mobs && le instanceof Enemy)) continue;
            double dist = mc.player.distanceTo(le);
            if (!skipped(le, dist, range, creative, ignoreNaked, ignored)) {
                found.add(le);
            } else if (dist < nearestDist) {
                // only the closest one gets a message, and building one costs several strings and a format
                nearestDist = dist;
                nearestWhy = describe(le, dist, range, creative, ignoreNaked, ignored);
            }
        }
        String whyNone = null;
        if (found.isEmpty()) whyNone = nearestWhy != null ? nearestWhy : nobody(mobs);
        return new Found(found, whyNone);
    }

    /** A name list (Friends, Ignore names), parsed once per distinct setting value instead of once per scan. */
    static Set<String> names(String list) {
        String key = list == null ? "" : list;
        Set<String> cached = NAMES.get(key);
        if (cached != null) return cached;
        Set<String> parsed = Arrays.stream(key.split(","))
                .map(s -> s.trim().toLowerCase(Locale.ROOT)).filter(s -> !s.isEmpty()).collect(Collectors.toSet());
        if (NAMES.size() >= 32) NAMES.clear(); // edits while typing leave old values behind
        NAMES.put(key, parsed);
        return parsed;
    }

    /** One entry per list (Friends and each module's Ignore names), so they don't keep re-parsing each other's. */
    private static final java.util.Map<String, Set<String>> NAMES = new java.util.HashMap<>();

    /** Whether this player is on the list. */
    static boolean named(String list, Player p) {
        return names(list).contains(p.getGameProfile().name().toLowerCase(Locale.ROOT));
    }

    /** Whether this is a melee weapon: sword, axe, spear, mace or trident. */
    public static boolean weapon(ItemStack s) {
        return s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES) || s.is(ItemTags.SPEARS) || s.is(Items.MACE) || s.is(Items.TRIDENT);
    }

    /** Whether any of the head, middle or feet can be seen from your eyes. */
    static boolean visible(LivingEntity le) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 eye = mc.player.getEyePosition();
        AABB b = le.getBoundingBox();
        double cx = (b.minX + b.maxX) / 2, cz = (b.minZ + b.maxZ) / 2;
        for (double f : new double[]{0.9, 0.5, 0.1}) {
            Vec3 p = new Vec3(cx, b.minY + (b.maxY - b.minY) * f, cz);
            if (mc.level.clip(new ClipContext(eye, p, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player)).getType()
                    == HitResult.Type.MISS) {
                return true;
            }
        }
        return false;
    }

    /** Degrees between where you look and the target's middle. */
    static double angleTo(LivingEntity le) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 eye = mc.player.getEyePosition();
        Vec3 to = le.getBoundingBox().getCenter().subtract(eye).normalize();
        Vec3 look = mc.player.getViewVector(1f);
        return Math.toDegrees(Math.acos(Math.clamp(to.dot(look), -1, 1)));
    }

    /** Whether this one isn't a target, with no message built. */
    private static boolean skipped(LivingEntity le, double dist, double range, boolean creative, boolean ignoreNaked, Set<String> ignored) {
        if (le.isSpectator()) return true;
        if (le instanceof Player p) {
            if (p.isCreative() && !creative) return true;
            if (!ignored.isEmpty() && ignored.contains(p.getGameProfile().name().toLowerCase(Locale.ROOT))) return true;
            if (Friends.is(p)) return true;
        }
        if (ignoreNaked && naked(le)) return true;
        return dist > range;
    }

    /** Why this one isn't a target. Only called for the one nearest candidate that wasn't one. */
    private static String describe(LivingEntity le, double dist, double range, boolean creative, boolean ignoreNaked, Set<String> ignored) {
        String name = le.getName().getString();
        if (le.isSpectator()) return name + " is in spectator mode";
        if (le instanceof Player p) {
            if (p.isCreative() && !creative) return name + " is in creative mode, so explosions can't hurt them";
            if (ignored.contains(p.getGameProfile().name().toLowerCase(Locale.ROOT))) return name + " is on your ignore list";
            if (Friends.is(p)) return name + " is on a Friends list";
        }
        if (ignoreNaked && naked(le)) return name + " has no armor and Ignore naked is on";
        if (dist > range) return String.format(Locale.ROOT, "%s is %.1f blocks away, past the %.1f block range", name, dist, range);
        return null;
    }

    static boolean naked(LivingEntity p) {
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            if (!p.getItemBySlot(slot).isEmpty()) return false;
        }
        return true;
    }

    /**
     * When there's nobody at all. In singleplayer there are never other players, so without Target mobs it can't do
     * anything: say so rather than sit there quietly.
     */
    private static String nobody(boolean mobs) {
        Minecraft mc = Minecraft.getInstance();
        if (!mobs && mc.getSingleplayerServer() != null && mc.level.players().size() <= 1) return "No players here. Turn on Target mobs.";
        return mobs ? "No player or hostile mob nearby." : "No player nearby.";
    }

    /** A one-time hint when an aura is turned on where it can't find anyone (singleplayer, players only). */
    static void singleplayerHint(dev.erebus.client.module.Module m, boolean mobs) {
        Minecraft mc = Minecraft.getInstance();
        if (mobs || mc.getSingleplayerServer() == null || mc.level == null || mc.level.players().size() > 1) return;
        dev.erebus.client.util.Chat.info(m.name, "Only targets other players, and there are none in singleplayer. Turn on Target mobs "
                + "to try it on hostile mobs. A zombie works well as a dummy.");
    }
}
