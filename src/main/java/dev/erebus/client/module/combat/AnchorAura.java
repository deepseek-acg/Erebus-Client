package dev.erebus.client.module.combat;

import com.mojang.blaze3d.platform.InputConstants;
import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.InputSim;
import dev.erebus.client.input.Jitter;
import dev.erebus.client.mixin.KeyMappingAccess;
import dev.erebus.client.module.Category;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.TextSetting;
import dev.erebus.client.util.ExplosionDamage;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Safe Anchor's sequence, started by itself at whichever nearby spot hurts an opponent most. Ported from
 * Mist's AnchorAura.
 *
 * <p>A spot is a candidate if an anchor there could be placed (free or replaceable, outside every entity's
 * hitbox, the opponent's included) or already stands there (charged or not), is in reach, has a face the crosshair
 * can actually click, and is worth it: at least Min damage to them, at most Max self damage to you (a spot that
 * kills them may cost more, with Lethal override), and never lethal to you. Candidates are scored by damage dealt
 * minus a weighted share of the damage taken. Damage is estimated with the anchor's block treated as air (it's gone
 * when the blast happens) and without the shield the sequence adds, so it errs towards not firing when you'd be
 * standing in the blast.
 *
 * <p>Like Safe Anchor, it only ever presses keys and moves the mouse.
 */
public final class AnchorAura extends AnchorSequence {
    private static final int STAND_DOWN_TICKS = 60;
    /** How long a spot that just failed a sequence is skipped for (milliseconds). */
    private static final long FAILED_SPOT_MS = 500;
    /** The one Anchor Aura, for the attack mixin that ends a stand-down. */
    private static AnchorAura instance;

    private record Spot(BlockPos pos, float dealt, float taken, double score) {
    }

    /** The target picked and, with Most damage, the spot the pick already searched for. */
    private record Choice(LivingEntity target, Spot spot) {
    }

    // activation
    private final BoolSetting waitForHit;
    // targeting
    private final NumberSetting targetRange;
    private final NumberSetting placeRange;
    private final ModeSetting priority;
    private final BoolSetting ignoreNaked;
    private final TextSetting ignoreNames;
    private final BoolSetting targetMobs;
    // damage
    private final NumberSetting minDamage;
    private final NumberSetting maxSelfDamage;
    private final NumberSetting selfWeight;
    private final BoolSetting lethalOverride;
    private final NumberSetting facePlaceHealth;
    private final NumberSetting facePlaceDamage;
    // pacing
    private final NumberSetting rearmDelay;
    private final NumberSetting rearmRandom;
    private final NumberSetting spotCooldown;
    private final NumberSetting searchInterval;
    private final NumberSetting restoreAfter;
    private final BoolSetting stickToSpot;
    private final NumberSetting keepAbove;
    private final NumberSetting switchGain;
    private final NumberSetting maxAngle;
    private BlockPos lastSpot;
    private int idleTicks;
    /** Counts idle streaks, so Restore after is jittered once per streak ({@link Jitter.Held}). */
    private int idleStreak;
    private final Jitter.Held restoreRoll = new Jitter.Held();
    private final KeybindSetting holdKey;
    // variation
    private final NumberSetting varyChance;
    private final NumberSetting varyWindow;

    /** Recently used spots and when each may be used again. Bounded: only the last few matter. */
    private final Map<BlockPos, Long> cooldowns = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<BlockPos, Long> eldest) {
            return size() > 16;
        }
    };

    private LivingEntity target;
    private float visualDealt, visualTaken;

    @Override
    protected LivingEntity visualTarget() {
        return target;
    }

    @Override
    protected boolean targetsOpponent() {
        return true;
    }

    @Override
    protected String visualDetail() {
        return String.format(java.util.Locale.ROOT, "%.1f to them \u00b7 %.1f to you", visualDealt, visualTaken);
    }
    private int rearm;
    private int searchWait;
    private int ticks;
    private int standDownUntil = -1;
    private int standDownFrom = -1;
    private int seenPicks;
    private int modulePick = -1;
    private int modulePickTick = -1;
    private int lastSlotSeen = -1;
    /** A tick before which a selected-slot change is the hit's own slot press, not a new weapon draw. */
    private int ignoreSlotChangeUntil = -1;
    /** Set while a sequence is being handed back, so it isn't counted as a failed spot. */
    private boolean yielding;
    /** Safe Anchor's held key has the hands; reset the re-arm once it lets go. */
    private boolean heldYielded;
    private String lastWarning;
    /** A spot that failed a sequence: skipped briefly so the next anchor can try another one at once. */
    private final Map<BlockPos, Long> failedSpots = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<BlockPos, Long> eldest) {
            return size() > 16;
        }
    };
    public AnchorAura() {
        super("Anchor Aura", "Places, charges and blows up respawn anchors on nearby opponents while shielding you "
                + "from the blast.", Category.COMBAT);
        group("Activation");
        waitForHit = add(new BoolSetting("Wait for your hit", "Leave your camera and hotbar alone after you switch to "
                + "a weapon, until you land a hit or put it away.", true));
        group("Targeting");
        targetRange = add(new NumberSetting("Target range", "How far away an opponent can be, in blocks.", 6, 2, 10, 0.5));
        placeRange = add(new NumberSetting("Place range", "How far from your eyes an anchor can be placed, in blocks. Vanilla reach is 4.5.", 4.5, 2, 5, 0.25));
        priority = add(new ModeSetting("Priority", "Which opponent to target when several are in range.", "Closest", "Closest", "Lowest health", "Most damage"));
        ignoreNaked = add(new BoolSetting("Ignore naked", "Skip players wearing no armor.", false));
        ignoreNames = add(Friends.list(new TextSetting("Ignore names", "Player names to never target, separated by "
                + "commas.", "", 256).personal()));
        targetMobs = add(new BoolSetting("Target mobs", "Also target hostile mobs.", false));

        group("Damage");
        minDamage = add(new NumberSetting("Min damage", "Minimum damage, in half hearts, an anchor must deal to the opponent.", 4, 0, 30, 0.5));
        maxSelfDamage = add(new NumberSetting("Max self damage", "The most damage an anchor can deal to you before "
                + "shielding, in half hearts. Lethal override can go above this.", 6, 0, 30, 0.5));
        selfWeight = add(new NumberSetting("Self damage weight", "How much damage to you counts against a spot when comparing spots.", 0.5, 0, 2, 0.05));
        lethalOverride = add(new BoolSetting("Lethal override", "Use a spot that would kill your opponent, even if "
                + "Min damage or Max self damage says no. Anti suicide still applies.", true));
        facePlaceHealth = add(new NumberSetting("Low health below", "Use Low health min damage instead of Min damage "
                + "when your opponent is below this health, in half hearts. 0 turns this off.", 0, 0, 36, 1));
        facePlaceDamage = add(new NumberSetting("Low health min damage", "Min damage used against a low-health opponent.", 2, 0, 20, 0.5)
                .visibleWhen(() -> facePlaceHealth.get() > 0));

        group("Pacing");
        rearmDelay = add(new NumberSetting("Re-arm delay", "Ticks between anchors.", 0, 0, 40, 1));
        rearmRandom = add(new NumberSetting("Re-arm random", "Maximum random extra ticks added to the re-arm delay.", 0, 0, 20, 1));
        spotCooldown = add(new NumberSetting("Spot cooldown", "Seconds before a used spot can be chosen again. 0 allows reusing the same spot.", 0, 0, 30, 0.5));
        searchInterval = add(new NumberSetting("Search interval", "Ticks between spot searches while idle. Higher values use less CPU.", 1, 1, 10, 1));
        restoreAfter = add(new NumberSetting("Restore after", "How many ticks to wait after the last anchor before "
                + "swapping and looking back.", 10, 0, 60, 1));
        holdKey = add(new KeybindSetting("Only while holding", "Only place anchors while you hold this key. The "
                + "module's own keybind still turns it on and off.", KeybindSetting.NONE));

        group("Spot");
        stickToSpot = add(new BoolSetting("Stick to spot", "Keep using the same spot until it stops being good, "
                + "instead of looking for a new one after every anchor.", true));
        keepAbove = add(new NumberSetting("Keep above", "Move on when the spot would deal less than this damage (half hearts).", 3, 0, 20, 0.5)
                .visibleWhen(stickToSpot::get));
        switchGain = add(new NumberSetting("Switch if better by", "Only move to another spot if it deals at least this much more damage.", 4, 0, 20, 0.5)
                .visibleWhen(stickToSpot::get));
        maxAngle = add(new NumberSetting("Max angle", "Move on when the spot is more than this many degrees from the opponent.",
                40, 5, 120, 5).visibleWhen(stickToSpot::get));

        group("Variation");
        varyChance = add(new NumberSetting("Vary spots", "Chance to choose a different spot that is nearly as good, so cycles vary.", 0, 0, 1, 0.05));
        varyWindow = add(new NumberSetting("Vary within", "How much less damage (half hearts) a varied spot may deal than the best spot.", 1.5, 0.5, 6, 0.5)
                .visibleWhen(() -> varyChance.get() > 0));

        addSequenceSettings();
        instance = this;
        advanced("Self damage weight", "Low health below", "Low health min damage", "Re-arm random", "Spot cooldown",
                "Search interval", "Restore after", "Stick to spot", "Keep above", "Switch if better by", "Max angle",
                "Vary spots", "Vary within");
    }

    @Override
    protected void onEnable() {
        super.onEnable();
        Targets.singleplayerHint(this, targetMobs.get());
        target = null;
        rearm = 0;
        lastSpot = null;
        idleTicks = 0;
        idleStreak++;
        searchWait = 0;
        ticks = 0;
        standDownUntil = -1;
        standDownFrom = -1;
        seenPicks = InputSim.pickCount();
        modulePick = -1;
        modulePickTick = -1;
        lastSlotSeen = InputSim.selectedSlot();
        ignoreSlotChangeUntil = -1;
        yielding = false;
        heldYielded = false;
        lastWarning = null;
        cooldowns.clear();
        failedSpots.clear();
    }

    @Override
    protected void onDisable() {
        super.onDisable();
        restoreView(); // swap back / look back now rather than after the idle wait
        target = null;
        info = null;
        standDownUntil = -1;
        standDownFrom = -1;
        heldYielded = false;
    }

    @Override
    protected boolean shouldStop() {
        return !holdKeyOk();
    }

    @Override
    protected boolean deferRestore() {
        return true;
    }

    @Override
    protected void onSequenceEnd(boolean completed) {
        idleTicks = 0;
        idleStreak++;
        boolean wasYielding = yielding;
        if (completed) {
            lastSpot = anchorPos;
            lastWarning = null;
        } else if (anchorPos != null && anchorPos.equals(lastSpot)) {
            lastSpot = null;
        }
        if (!completed && !wasYielding && anchorPos != null) {
            failedSpots.put(anchorPos, System.currentTimeMillis() + FAILED_SPOT_MS);
        }
        rearm = Jitter.ticks(rearmDelay.intValue() + (rearmRandom.intValue() > 0 ? ThreadLocalRandom.current().nextInt(rearmRandom.intValue() + 1) : 0));
        // a spot that failed sits out for a moment; a different one can follow at once instead of the old flat pause
        if (!completed) rearm = Math.max(rearm, wasYielding ? 10 : 2);
    }

    @Override
    protected boolean shouldWarn(String reason) {
        if (reason.equals(lastWarning)) return false; // a fast retry must not repeat the same toast
        lastWarning = reason;
        return true;
    }

    // =====================================================================================================
    // The player's own weapon: stand down until their hit
    // =====================================================================================================

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) {
            super.onPreTick();
            return;
        }
        ticks++;
        watchWeaponDraw();
        if (AutoSafeAnchor.holdingAnchors()) {
            heldYielded = true;
            if (sequenceActive()) yieldToPlayer();
            target = null; // the status says what is happening, not who was last fought
            info = "yielding to Safe Anchor";
        } else if (heldYielded) {
            heldYielded = false;
            rearm = 0; // the held key has let go: start the next anchor without waiting
        }
        super.onPreTick();
    }

    /**
     * The player is drawing a weapon to hit with: let go of the anchor, the camera and the hotbar at once, without a
     * swap back or look back, and stay out of the way until their hit. Their number key is still queued when the tick
     * starts (the game handles it later in this same tick), so the turn is let go of before this tick and their swing
     * goes exactly where they aimed it; a scroll pick shows up as the selected slot changing a tick later.
     */
    private void watchWeaponDraw() {
        if (!waitForHit.get()) {
            standDownUntil = -1;
            return;
        }
        if (InputSim.pickCount() != seenPicks) {
            seenPicks = InputSim.pickCount();
            modulePick = InputSim.pickedSlot();
            modulePickTick = ticks;
        }
        // a pick a module (or this aura) made a moment ago is not the player drawing a weapon: Swap back alone would
        // otherwise stand the aura down every time the sequence gave the slot back
        boolean byModule = modulePickTick >= 0 && ticks - modulePickTick <= 2;
        int sel = InputSim.selectedSlot();
        boolean drawn = false;
        for (int i = 0; i < 9 && !drawn; i++) {
            if (!pending(mc.options.keyHotbarSlots[i])) continue;
            if (byModule && i == modulePick && sel != modulePick) continue;
            drawn = weapon(mc.player.getInventory().getItem(i));
        }
        // the hit's own slot press can be handled a tick after the hit: that change is not a second draw
        if (ticks > ignoreSlotChangeUntil && !(byModule && sel == modulePick) && lastSlotSeen >= 0 && sel != lastSlotSeen
                && weapon(mc.player.getInventory().getItem(sel))) drawn = true;
        lastSlotSeen = sel;
        if (drawn && !standingDown()) standDown();
    }

    /** Stops at once and leaves the camera, hotbar and keys to the player until their weapon hit. */
    private void standDown() {
        standDownFrom = ticks;
        standDownUntil = ticks + STAND_DOWN_TICKS;
        if (sequenceActive()) yieldToPlayer();
        cancelRestore(); // a swap back or look back still owed from the last anchor is the player's now
        target = null;
        info = "waiting for your hit";
    }

    /**
     * Whether the aura is holding off for the player's weapon hit. It ends with that hit, when they put the weapon
     * away, or after {@link #STAND_DOWN_TICKS} of holding it without hitting.
     */
    private boolean standingDown() {
        if (standDownUntil < 0) return false;
        if (ticks > standDownUntil) {
            standDownUntil = -1;
            rearm = 0;
            return false;
        }
        // on the press's own tick the game hasn't swapped the weapon in yet: judge the hand from the next tick
        if (ticks > standDownFrom && !weapon(mc.player.getMainHandItem())) {
            standDownUntil = -1;
            rearm = 0;
            return false;
        }
        return true;
    }

    /** Hands a running sequence back to the player without a swap back or look back. */
    private void yieldToPlayer() {
        yielding = true;
        try {
            yieldSequence();
        } finally {
            yielding = false;
        }
    }

    /** The player's own weapon hit: the stand-down was waiting for it. Called from the attack mixin. */
    public static void playerAttacked(Player p, Entity target) {
        AnchorAura a = instance;
        if (a == null || !a.isEnabled() || a.mc.player != p) return;
        // a weapon hit's own slot press is not a fresh draw, whichever order the game handles them in; a pickaxe hit
        // must not hide a draw that comes right after it
        if (a.standDownUntil < 0 && !weapon(a.mc.player.getMainHandItem())) return;
        a.ignoreSlotChangeUntil = a.ticks + 2;
        if (a.standDownUntil < 0) return;
        a.standDownUntil = -1;
        a.rearm = 0; // their hit is the start of the next anchor's window: don't wait out the stand-down
    }

    private static boolean pending(KeyMapping k) {
        return ((KeyMappingAccess) k).erebus$clickCount() != 0;
    }

    /** A weapon you hit with; a pickaxe is left out, since drawing one is mining. */
    private static boolean weapon(ItemStack s) {
        return Targets.weapon(s);
    }

    private boolean holdKeyOk() {
        int key = holdKey.get();
        return key < 0 || InputConstants.isKeyDown(mc.getWindow(), key);
    }

    /**
     * Stays on with no world, as Crystal Aura does: one saved as on is ticked on the title screen first, and
     * switching off there meant it never came back on after a restart, nor after a disconnect. What belonged to the old
     * world goes: its target, its swap back and look back, and the slot last seen (the new world's first slot is no
     * weapon draw).
     */
    @Override
    protected void withoutWorld() {
        cancelRestore();
        target = null;
        lastSlotSeen = -1;
    }

    @Override
    protected void idleTick() {
        idleTicks++;
        if (AutoSafeAnchor.holdingAnchors()) {
            heldYielded = true;
            cancelRestore(); // the held key has the hands: no swap back or look back over it
            target = null;
            info = "yielding to Safe Anchor";
            return;
        }
        if (standingDown()) {
            target = null;
            info = "waiting for your hit";
            return;
        }
        if (idleTicks >= restoreRoll.ticks(restoreAfter.intValue(), idleStreak) && restorePending()) restoreView();
        if (rearm > 0) {
            rearm--;
            return;
        }
        if (mc.screen != null || mc.player.isDeadOrDying() || !holdKeyOk()) return;
        if (--searchWait > 0) return;
        searchWait = searchInterval.intValue();
        String why = cannotStart(true);
        if (why != null) {
            info = why;
            target = null;
            return;
        }
        info = null;
        Choice choice = findTarget();
        target = choice.target();
        if (target == null) {
            info = noTargetWhy;
            return;
        }
        Spot spot = choice.spot() != null ? choice.spot() : bestSpot(target);
        if (spot == null) {
            info = "no good spot";
            return;
        }
        if (beginAt(spot.pos(), null)) {
            visualDealt = spot.dealt();
            visualTaken = spot.taken();
            cooldowns.put(spot.pos(), System.currentTimeMillis() + Math.round(Jitter.ms(spotCooldown.get() * 1000)));
        }
    }

    // =====================================================================================================
    // Targets
    // =====================================================================================================

    /** Why {@link #findTarget()} last found nobody. */
    private String noTargetWhy;

    private Choice findTarget() {
        Targets.Found f = Targets.find(targetRange.get(), targetMobs.get(), false, ignoreNaked.get(), ignoreNames.get());
        // teammates are no targets, as for every module that attacks (friends are already left out)
        List<LivingEntity> found = f.list().stream()
                .filter(e -> !(e instanceof Player p && TriggerBot.spared(p))).toList();
        noTargetWhy = found.isEmpty() && !f.list().isEmpty() ? "only teammates in range" : f.whyNone();
        if (found.isEmpty()) return new Choice(null, null);
        Comparator<LivingEntity> byDistance = Comparator.comparingDouble(p -> mc.player.distanceToSqr(p));
        Spot chosen = null;
        LivingEntity target = switch (priority.get()) {
            case "Lowest health" -> found.stream().min(Comparator.<LivingEntity>comparingDouble(p -> p.getHealth() + p.getAbsorptionAmount())
                    .thenComparing(byDistance)).orElse(null);
            case "Most damage" -> {
                // one best-spot search per opponent, then the best of those: a comparator would search them again and
                // again, and each search is hundreds of exposure rays
                LivingEntity bestTarget = null;
                double bestScore = Double.NEGATIVE_INFINITY;
                for (LivingEntity p : found) {
                    Spot s = bestSpot(p);
                    double score = s == null ? -1 : s.score();
                    if (bestTarget == null || score > bestScore) {
                        bestTarget = p;
                        bestScore = score;
                        chosen = s;
                    }
                }
                yield bestTarget;
            }
            default -> found.stream().min(byDistance).orElse(null);
        };
        return new Choice(target, chosen);
    }

    // =====================================================================================================
    // Spots
    // =====================================================================================================

    /**
     * The best spot around {@code opponent}. The box searched is centred on them (that's where the damage is), from
     * two blocks below their feet to three above, so an opponent in a hole or on a ledge can still be reached. Each
     * position goes through cheap checks first (placeable, reach, upper-bound damage) and only the survivors get the
     * support search, the entity query and the exposure raycast. The reductions that only depend on who is being hit
     * are worked out once for the whole search, not again for every block.
     */
    private Spot bestSpot(LivingEntity opponent) {
        Vec3 eyes = mc.player.getEyePosition();
        double reach = placeRange.get();
        double reachSq = reach * reach;
        float hp = opponent.getHealth() + opponent.getAbsorptionAmount();
        float selfHp = mc.player.getHealth() + mc.player.getAbsorptionAmount();
        float min = facePlaceHealth.get() > 0 && hp < facePlaceHealth.get() ? facePlaceDamage.floatValue() : minDamage.floatValue();
        long now = System.currentTimeMillis();
        BlockPos origin = opponent.blockPosition();
        int r = (int) Math.ceil(reach);
        ExplosionDamage.Reduction theirs = ExplosionDamage.reduction(opponent);
        ExplosionDamage.Reduction mine = ExplosionDamage.reduction(mc.player);

        List<Spot> spots = new ArrayList<>();
        for (BlockPos cursor : BlockPos.betweenClosed(origin.offset(-r, -2, -r), origin.offset(r, 3, r))) {
            BlockPos pos = cursor.immutable();
            Vec3 center = Vec3.atCenterOf(pos);
            if (center.distanceToSqr(eyes) > reachSq) continue;
            if (!mc.level.isLoaded(pos)) continue;
            Long until = cooldowns.get(pos);
            if (until != null && now < until) continue;
            Long failed = failedSpots.get(pos);
            if (failed != null) {
                if (now < failed) continue;
                failedSpots.remove(pos); // waited out: this spot is usable again
            }
            BlockState state = mc.level.getBlockState(pos);
            // an anchor already standing there (one a cancelled or handed-back sequence left, maybe charged, or one of
            // theirs) is a spot too: the sequence charges or detonates it where it is. Skipping it left a charged
            // anchor next to the opponent for them to set off, and spent a new anchor elsewhere
            boolean existing = state.is(Blocks.RESPAWN_ANCHOR);
            if (!existing && !canPlaceBlockAt(state)) continue;
            boolean replace = !existing && state.canBeReplaced() && !state.isAir();
            if (state.is(Blocks.SNOW) && state.getValue(BlockStateProperties.LAYERS) > 1) continue; // thick snow can't be replaced
            // cheap upper bound before the support search, the entity query and the exposure raycast
            float bestCase = ExplosionDamage.maxDamage(opponent, center, ExplosionDamage.ANCHOR_POWER, theirs);
            if (bestCase < min && !(lethalOverride.get() && bestCase >= hp)) continue;
            if (!existing && !replace && supportSides(pos).isEmpty()) continue;
            if (!existing && blockedByEntity(pos)) continue;

            float dealt = ExplosionDamage.damage(opponent, center, ExplosionDamage.ANCHOR_POWER, null, pos, theirs);
            boolean lethal = lethalOverride.get() && dealt >= hp;
            if (dealt < min && !lethal) continue;
            float taken = ExplosionDamage.maxDamage(mc.player, center, ExplosionDamage.ANCHOR_POWER, mine) > 0
                    ? ExplosionDamage.damage(mc.player, center, ExplosionDamage.ANCHOR_POWER, null, pos, mine) : 0;
            // a spot that kills them is worth more than Max self damage is worth avoiding (Anti suicide still has the
            // last word): in a hole fight the trade that ends it is the point
            if (!lethal && taken > maxSelfDamage.floatValue()) continue;
            if (antiSuicide.get() && taken > 0 && taken + safetyMargin.floatValue() >= selfHp) continue;
            double score = dealt - taken * selfWeight.get() + (lethal ? 100 : 0);
            spots.add(new Spot(pos, dealt, taken, score));
        }
        if (spots.isEmpty()) return null;
        spots.sort(Comparator.comparingDouble(Spot::score).reversed());

        // a few of the best, and only ones the crosshair can actually click
        List<Spot> clickable = new ArrayList<>();
        for (Spot s : spots) {
            if (clickable.size() >= 4) break;
            if (reachable(s.pos())) clickable.add(s);
            if (clickable.isEmpty() && spots.indexOf(s) >= 12) break; // nothing in reach of the crosshair near the top
        }
        if (clickable.isEmpty()) return null;
        Spot best = clickable.get(0);
        if (stickToSpot.get() && lastSpot != null) { // keep hitting the same spot unless it's clearly not working
            for (Spot s : spots) {
                if (!s.pos().equals(lastSpot)) continue;
                boolean weak = s.dealt() < keepAbove.floatValue() && s.score() < 100;
                boolean farOff = angleBetween(Vec3.atCenterOf(s.pos()), opponent.getBoundingBox().getCenter()) > maxAngle.get();
                boolean muchBetter = best.dealt() - s.dealt() >= switchGain.floatValue() || (best.score() >= 100 && s.score() < 100);
                if (!weak && !farOff && !muchBetter && (clickable.contains(s) || reachable(s.pos()))) return s;
                break;
            }
        }
        if (clickable.size() > 1 && varyChance.get() > 0 && ThreadLocalRandom.current().nextDouble() < varyChance.get()) {
            List<Spot> near = clickable.stream().filter(s -> best.dealt() - s.dealt() <= varyWindow.get()).toList();
            if (near.size() > 1) return near.get(ThreadLocalRandom.current().nextInt(near.size()));
        }
        return best;
    }

    /** Degrees between two points as seen from the eyes. */
    static double angleBetween(Vec3 a, Vec3 b) {
        Vec3 eye = mc.player.getEyePosition();
        Vec3 u = a.subtract(eye).normalize(), v = b.subtract(eye).normalize();
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, u.dot(v)))));
    }

    /**
     * Whether the crosshair can be turned onto something that places an anchor at {@code pos}, or onto the anchor
     * already standing there.
     */
    private boolean reachable(BlockPos pos) {
        BlockState state = mc.level.getBlockState(pos);
        Crosshair.AimPoint mode = Crosshair.AimPoint.NEAREST;
        double margin = edgeMargin.get();
        if (state.is(Blocks.RESPAWN_ANCHOR)) return Crosshair.solve(pos, null, mode, margin) != null;
        if (state.canBeReplaced() && !state.isAir() && !state.getShape(mc.level, pos).isEmpty()
                && Crosshair.solve(pos, null, mode, margin) != null) return true;
        for (Direction side : supportSides(pos)) {
            if (Crosshair.solve(pos.relative(side), side.getOpposite(), mode, margin) != null) return true;
        }
        return false;
    }

    @Override
    public String suffix() {
        String stage = super.suffix();
        if (stage != null) return stage;
        return target != null ? target.getName().getString() : info; // why it's idle when there's no one
    }

}
