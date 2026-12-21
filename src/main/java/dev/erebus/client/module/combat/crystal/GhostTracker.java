package dev.erebus.client.module.combat.crystal;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Crystals that Remove on hit took out of the client world, until the server confirms them (design §4.7). A crystal the
 * server still has after we removed it locally is a <i>ghost</i>: crystals get no position updates
 * ({@code updateInterval = Integer.MAX_VALUE}, MC EntityType.java:418-426), so the client never gets it back on its own,
 * and the module restores it once. Pure bookkeeping: it never touches the world.
 */
public final class GhostTracker {
    /** How long an abandoned ghost's box keeps blocking its area. */
    public static final int PHANTOM_TICKS = 100;
    private static final int MAX_RESTORED_IDS = 64;

    /**
     * One local removal.
     *
     * @param pos          the crystal's position (its feet) when removed
     * @param base         the block it stood on
     * @param removedTick  the client tick of the removal
     * @param restoredOnce this id was restored before: a second ghost on it is abandoned, not restored
     */
    public record Pending(int id, UUID uuid, Vec3 pos, BlockPos base, int removedTick, boolean restoredOnce) {
    }

    private record Phantom(AABB box, int until) {
    }

    private record Strike(int id, int tick) {
    }

    // insertion order is removal order, so expired() comes out oldest first without sorting in the common case
    private final Map<Integer, Pending> pending = new LinkedHashMap<>();
    // ids restored and back in the world: not unconfirmed removals any more, but remembered so a second removal of the
    // same id is known to be a repeat
    private final Set<Integer> restored = new LinkedHashSet<>();
    private final List<Phantom> phantoms = new ArrayList<>();
    private final Deque<Strike> strikes = new ArrayDeque<>();
    // bumped whenever the phantom list gains or loses boxes other than by expiry, so per-tick caches of it can tell
    private int version;

    /** Forget everything (world change, disable after restoring). */
    public void clear() {
        pending.clear();
        restored.clear();
        phantoms.clear();
        strikes.clear();
        version++;
    }

    /** Record a local removal (Remove on hit). A record for an id restored before keeps {@code restoredOnce = true}. */
    public void removed(int id, UUID uuid, Vec3 pos, BlockPos base, int tick) {
        Pending old = pending.remove(id);
        boolean again = restored.remove(id) || (old != null && old.restoredOnce());
        pending.put(id, new Pending(id, uuid, pos, base.immutable(), tick, again));
    }

    /** The server's remove for this id arrived: returns the delay ({@code now − removedTick}) to sample, or −1 if not pending. */
    public int serverRemoved(int id, int now) {
        restored.remove(id);
        Pending p = pending.remove(id);
        return p == null ? -1 : now - p.removedTick();
    }

    /** A new crystal spawned on this base: any pending record there is confirmed (the old crystal was in its column). */
    public void spawnedOn(BlockPos base) {
        pending.values().removeIf(p -> p.base().equals(base));
    }

    /** The entity is in the level again (re-sent by the server): drop the record. */
    public void resolved(int id) {
        pending.remove(id);
    }

    /** The unconfirmed record on this base, or null. */
    public Pending pendingAt(BlockPos base) {
        for (Pending p : pending.values()) if (p.base().equals(base)) return p;
        return null;
    }

    /** Every unconfirmed record, oldest first (for restoring them all on disable). */
    public List<Pending> all() {
        List<Pending> out = new ArrayList<>(pending.values());
        out.sort(Comparator.comparingInt(Pending::removedTick));
        return out;
    }

    /** Unconfirmed records older than {@code timeout} ticks, oldest first. */
    public List<Pending> expired(int now, int timeout) {
        List<Pending> out = new ArrayList<>();
        for (Pending p : pending.values()) if (now - p.removedTick() > timeout) out.add(p);
        out.sort(Comparator.comparingInt(Pending::removedTick));
        return out;
    }

    /**
     * Whether an overdue ghost must keep waiting because its base is the spot being worked and the place click that
     * replaced it is still on its way. Putting the old crystal back then would make the spot break it again before
     * the server's new crystal arrives, at ping, and count a failed break that landed. Pure, for tests.
     */
    public static boolean waitsForPlace(Pending p, BlockPos workingBase, boolean placeInFlight) {
        return placeInFlight && p != null && workingBase != null && p.base().equals(workingBase);
    }

    /** What to do with a ghost whose answer is overdue ({@link #expired}). */
    public enum Expiry {
        /** A crystal now stands on its base: the server has the base and the old crystal is gone. */
        ANSWERED,
        /** Never put back: restore it once. */
        RESTORE,
        /** Put back once and ghosted again: leave it hidden and keep away from its base. */
        ABANDON
    }

    /**
     * The decision for one overdue ghost. A crystal standing on its base answers the record: the break landed and the
     * next crystal took its place, or the server re-sent this one under another id. Restoring it would put two crystals
     * on one base, and abandoning it would park a base that works and count a strike for a break that landed — and at
     * ping the place after a break can land after the spot was let go of, so this is a common way out, not a rare one.
     */
    public static Expiry expiry(Pending p, boolean crystalOnBase) {
        if (crystalOnBase) return Expiry.ANSWERED;
        return p.restoredOnce() ? Expiry.ABANDON : Expiry.RESTORE;
    }

    /**
     * After a restore: the crystal is back in the client world, so the record stops being an unconfirmed removal
     * ({@link #pendingAt} and {@link #expired} skip it), but the id is remembered as restored, and removing it again
     * starts a record with {@code restoredOnce = true}. Counts a strike.
     */
    public void markRestored(int id) {
        Pending p = pending.remove(id);
        restored.add(id);
        if (restored.size() > MAX_RESTORED_IDS) {
            Iterator<Integer> it = restored.iterator();
            it.next();
            it.remove();
        }
        // markRestored has no tick argument: the removal tick dates the strike closely enough, since a restore follows
        // its removal by at most timeout + 2 ticks
        if (p != null) strikes.addLast(new Strike(id, p.removedTick()));
    }

    /** Give up on a second ghost: drop the record, start a 100-tick phantom box at its crystal box, count a strike. */
    public void abandon(int id, int now) {
        Pending p = pending.remove(id);
        restored.remove(id);
        if (p != null) {
            phantoms.add(new Phantom(PlaceRules.crystalBox(p.base()), now + PHANTOM_TICKS));
            version++;
            strikes.addLast(new Strike(id, now));
        }
    }

    /** Changes whenever {@link #phantoms} could give a different list for the same tick. */
    int version() {
        return version;
    }

    /** Boxes of abandoned ghosts that still stand on the server, as far as we know. */
    public List<AABB> phantoms(int now) {
        phantoms.removeIf(ph -> ph.until() <= now);
        if (phantoms.isEmpty()) return List.of();
        List<AABB> out = new ArrayList<>(phantoms.size());
        for (Phantom ph : phantoms) out.add(ph.box());
        return out;
    }

    /**
     * Ghost strikes (restores and abandons) within the last {@code window} ticks. One crystal that ghosts twice is a
     * restore and an abandon, two strikes; the module suspends Remove on hit at three, i.e. when a second crystal ghosts.
     */
    public int strikes(int now, int window) {
        while (!strikes.isEmpty() && now - strikes.peekFirst().tick() > Math.max(window, 600)) strikes.removeFirst();
        int n = 0;
        for (Strike s : strikes) if (now - s.tick() <= window) n++;
        return n;
    }
}
