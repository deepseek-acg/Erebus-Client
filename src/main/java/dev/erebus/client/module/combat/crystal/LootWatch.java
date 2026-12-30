package dev.erebus.client.module.combat.crystal;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Where players died lately and which of the items on the ground fell there, for Protect loot in Crystal Aura, Anchor
 * Aura and Safe Anchor. It runs whether or not one of them is on, since the kill can come before the switch. An item
 * stops counting the moment it is picked up, and a death is forgotten after {@link #MEMORY}.
 */
public final class LootWatch {
    /** Ticks a death is remembered: the most Loot time can ask for. */
    public static final int MEMORY = 120 * 20;
    /** Ticks in which more word of the same player's death is the same death. */
    private static final int SAME_DEATH = 40;

    private record Death(UUID who, Vec3 at, int tick) {
    }

    private static final List<Death> DEATHS = new ArrayList<>();
    /** Dropped items that are someone's loot, by entity id, with the tick of the death they fell at. */
    private static final Map<Integer, Integer> LOOT = new HashMap<>();
    /** Players lying dead right now, so one who stays on the death screen isn't counted again and again. */
    private static final Set<UUID> LYING = new HashSet<>();
    private static ClientLevel level;
    private static int ticks;

    private LootWatch() {
    }

    /** The server says this player died: some servers hide their health, and an instant respawn hides it as well. */
    public static void died(Player p) {
        if (p.level() != level) return;
        UUID who = p.getUUID();
        for (Death d : DEATHS) if (d.who().equals(who) && ticks - d.tick() < SAME_DEATH) return;
        DEATHS.add(new Death(who, p.position(), ticks));
    }

    /** Once a client tick, before the modules. */
    public static void tick() {
        ticks++;
        ClientLevel now = Minecraft.getInstance().level;
        if (now != level) {
            level = now;
            DEATHS.clear();
            LOOT.clear();
            LYING.clear();
        }
        if (now == null) return;
        for (Player p : now.players()) {
            if (!p.isDeadOrDying()) LYING.remove(p.getUUID());
            else if (LYING.add(p.getUUID())) died(p);
        }
        if (DEATHS.isEmpty()) return;
        DEATHS.removeIf(d -> ticks - d.tick() > MEMORY);
        LOOT.entrySet().removeIf(e -> ticks - e.getValue() > MEMORY || !(now.getEntity(e.getKey()) instanceof ItemEntity));
        for (Death d : DEATHS) {
            if (ticks - d.tick() <= LootRules.DROP_WINDOW) collect(now, d);
        }
    }

    private static void collect(ClientLevel level, Death d) {
        AABB around = new AABB(d.at(), d.at()).inflate(LootRules.DROP_RADIUS);
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, around)) {
            int seen = ticks - item.tickCount;
            if (!LootRules.dropped(seen - d.tick(), Math.sqrt(item.distanceToSqr(d.at())))) continue;
            if (keeps(item.getItem())) LOOT.putIfAbsent(item.getId(), d.tick());
        }
    }

    /** Whether a blast would cost anything here: not rubble, and not a nether star, which no blast can hurt. */
    private static boolean keeps(ItemStack stack) {
        return LootRules.worthKeeping(stack.getItem() instanceof BlockItem, stack.getCount(), stack.getMaxStackSize())
                && stack.canBeHurtBy(level.damageSources().explosion(null));
    }

    /**
     * Whether a blast of {@code power} at {@code center} reaches loot from a death within the last {@code keep} ticks,
     * or the spot of one whose items aren't here yet.
     */
    public static boolean inReach(Vec3 center, float power, int keep) {
        if (DEATHS.isEmpty()) return false;
        for (Death d : DEATHS) {
            if (LootRules.spotCounts(ticks - d.tick(), keep) && LootRules.reaches(d.at().distanceToSqr(center), power)) return true;
        }
        for (Map.Entry<Integer, Integer> e : LOOT.entrySet()) {
            if (ticks - e.getValue() > keep) continue;
            Entity item = level.getEntity(e.getKey());
            if (item != null && LootRules.reaches(item.distanceToSqr(center), power)) return true;
        }
        return false;
    }
}
