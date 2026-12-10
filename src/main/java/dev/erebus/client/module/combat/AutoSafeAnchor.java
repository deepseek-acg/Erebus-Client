package dev.erebus.client.module.combat;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * One press, one anchor: place a respawn anchor where you look, charge it, shield the blast, detonate, then turn
 * off. Held down (with Spam while held), anchors go back to back with no shield and no Anti suicide check until the
 * key is let go. Ported from Mist's AutoSafeAnchor. The sequence itself (and every way it can be tuned) lives in
 * {@link AnchorSequence}; this module only decides where it starts, when it repeats and whether it spams, and tells
 * Anchor Aura when a held key has the hands.
 */
public final class AutoSafeAnchor extends AnchorSequence {
    /** The one Auto Safe Anchor, for the modules that yield to its held key. */
    private static AutoSafeAnchor instance;
    private final BoolSetting useExisting;
    private final BoolSetting spamWhileHeld;
    private final NumberSetting holdTime;
    private final BoolSetting repeatWhileHeld;
    private final NumberSetting repeatDelay;
    private final BoolSetting yieldToMouse;
    private final NumberSetting yieldAmount;
    private int cooldown;
    /** Ticks the keybind has been down without a break (0 while up). */
    private int heldTicks;
    /** Spamming: the key was held past Hold time. Lasts until a sequence ends with the key up. */
    private boolean spamming;
    /** The last warning shown during this spam, so a failure retried every few ticks isn't shown every time. */
    private String lastWarning;

    public AutoSafeAnchor() {
        super("Auto Safe Anchor", "One press: places a respawn anchor where you look, charges it, shields the blast and detonates it. "
                + "An anchor above you is detonated without a shield. Hold the key to spam anchors instead: no shield, and Anti "
                + "suicide is ignored. Done entirely with simulated mouse and key input, never with crafted packets.", Category.COMBAT);
        group("General");
        useExisting = add(new BoolSetting("Use existing", "If you look at an anchor that's already there, charge and detonate that one.", true));
        spamWhileHeld = add(new BoolSetting("Spam while held", "Hold the keybind to place and blow up anchors back to back where you look, "
                + "with no shield and Anti suicide ignored, until you let go. A tap still runs one shielded, checked anchor. "
                + "The blasts can kill you.", true));
        holdTime = add(new NumberSetting("Hold time", "How long (ticks) the key has to stay down to count as held rather than a tap. "
                + "A tap waits for at most this long before shielding.", 4, 1, 10, 1).visibleWhen(spamWhileHeld::get));
        repeatWhileHeld = add(new BoolSetting("Repeat while held", "Keep running safe sequences (shielded, checked) while the keybind is held "
                + "down, instead of one per press.", false).visibleWhen(() -> !spamWhileHeld.get()));
        repeatDelay = add(new NumberSetting("Repeat delay", "Ticks between anchors while the key is held.", 2, 0, 40, 1)
                .visibleWhen(() -> spamWhileHeld.get() || repeatWhileHeld.get()));
        yieldToMouse = add(new BoolSetting("Yield to mouse", "Flick the mouse away from the spot and it lets go of it where "
                + "it is: no more turning back to the anchor, and no look back afterwards, so your view stays where you "
                + "moved it. With the key held, the next anchor goes where you look now.", true));
        yieldAmount = add(new NumberSetting("Yield above", "How far you have to turn away from the spot (in 150 ms) for it "
                + "to let go. Turning towards the spot never counts.", 20, 5, 90, 1).unit("°").visibleWhen(yieldToMouse::get));
        addSequenceSettings();
        instance = this;
    }

    /**
     * Whether holding its key is running anchors back to back right now (Spam while held, or Repeat while held), a
     * sequence from such a hold is still finishing, or the look back after it is still turning. Anchor Aura yields the
     * hands instead of starting its own.
     */
    public static boolean holdingAnchors() {
        AutoSafeAnchor a = instance;
        if (a == null) return false;
        if (MouseSim.returningFor(a)) return true; // the held streak's look back is still the camera's
        if (!a.isEnabled()) return false;
        if (a.spamming) return true;
        return a.keyHeld() && (a.spamWhileHeld.get() || a.repeatWhileHeld.get());
    }

    @Override
    protected boolean startedByPlayer() {
        return true;
    }

    @Override
    protected boolean announcesToggle() {
        return false;
    }

    @Override
    protected boolean shieldHelps() {
        if (anchorPos == null) return true;
        // Only an anchor at or below your feet leaves a cell between the blast and you for a shield to go in. An
        // anchor above your feet blasts down at you: for one over you or at head height the cells in the blast's way
        // are your own body and the air above your head, so the search can only turn the camera, spend the click and
        // cancel. The rule is vertical on purpose, with no horizontal allowance: an anchor above you is detonated
        // straight away even when it is further out and a cell might exist, because the shield search for an anchor
        // above you is what kept the sequence aiming and placing instead of detonating.
        return anchorPos.getY() <= Mth.floor(mc.player.getY());
    }

    @Override
    protected double yieldAbove() {
        return yieldToMouse.get() ? yieldAmount.get() : 0;
    }

    @Override
    protected boolean deferRestore() {
        // while held, a sequence is followed by another: keep the pre-sequence slot and view for the final look back
        return repeating();
    }

    /** Whether holding the key runs more sequences (spam, or the safe repeat). */
    private boolean repeating() {
        return spamWhileHeld.get() || repeatWhileHeld.get();
    }

    @Override
    public void onPreTick() {
        if (mc.player != null) heldTicks = keyHeld() ? heldTicks + 1 : 0;
        super.onPreTick();
    }

    @Override
    protected boolean holdShieldDecision() {
        // still down but not yet for Hold time: a tap or the start of a hold? Wait to see (a tap lets go within a few ticks)
        return spamWhileHeld.get() && !spamming && keyHeld() && heldTicks < holdTime.intValue();
    }

    @Override
    protected boolean reckless() {
        if (!spamming && spamWhileHeld.get() && keyHeld() && heldTicks >= holdTime.intValue()) {
            spamming = true;
            lastWarning = null;
        }
        return spamming;
    }

    @Override
    protected boolean shouldWarn(String reason) {
        // a held key retries every Repeat delay: its failure (still not looking at a block) is shown once
        if (!heldStreak()) return true;
        if (reason.equals(lastWarning)) return false;
        lastWarning = reason;
        return true;
    }

    @Override
    protected void onDisable() {
        super.onDisable();
        restoreView(); // look back / swap back now that the sequence (or the whole held streak) is over
    }

    @Override
    protected void onEnable() {
        super.onEnable();
        cooldown = 0;
        heldTicks = 0;
        spamming = false;
        lastWarning = null; // a new press: its first warning is shown even if the last streak ended on the same one
        if (mc.player == null || mc.level == null) { // e.g. restored from the config at startup
            setEnabled(false, false);
            return;
        }
        startFromLook();
    }

    /**
     * Whether a held key is running anchors back to back: spamming, about to (Spam while held, the key still down
     * before its first shield decision), or the safe repeat.
     */
    private boolean heldStreak() {
        return keyHeld() && (spamming || repeating());
    }

    @Override
    protected void idleTick() {
        // the same streak onSequenceEnd kept the module on for: a first anchor that failed before its shield decision
        // (not looking at a block yet) is retried while the key is down, not dropped on the next tick
        if (heldStreak()) {
            if (cooldown > 0) {
                cooldown--;
                return;
            }
            startFromLook();
            return;
        }
        if (owedRestore()) return; // another module has the hands: stay on until the look back can go out
        setEnabled(false, false);
    }

    /**
     * Whether the swap back and look back are still owed and can't go out yet (another module has the hands). Turning
     * off now would lose them, so the module stays on and {@link #idleTick} retries.
     */
    private boolean owedRestore() {
        if (!restorePending()) return false;
        restoreView();
        return restorePending();
    }

    @Override
    protected boolean shouldStop() {
        // safe repeat: let go of the key and it stops where it is. A spammed anchor is finished instead: leaving it
        // charged in front of you would hand it to the opponent
        return repeatWhileHeld.get() && !spamWhileHeld.get() && !keyHeld();
    }

    @Override
    protected void onSequenceEnd(boolean completed) {
        // a held key is the streak, whether or not this sequence got as far as a shield (the first one can abort on
        // "not looking at a block"): it retries until the key is let go
        boolean spam = spamming || spamWhileHeld.get() && keyHeld();
        boolean more = spam || repeatWhileHeld.get() && !spamWhileHeld.get();
        boolean stocked = findItemSlot(Items.RESPAWN_ANCHOR) != -1 && findItemSlot(Items.GLOWSTONE) != -1;
        if (more && keyHeld() && (completed || spam && stocked)) {
            cooldown = delay(repeatDelay); // a spammed anchor that failed (blasted floor, nothing to place on) tries the next look
            return;
        }
        spamming = false;
        if (owedRestore()) return;
        setEnabled(false, false);
    }

    private void startFromLook() {
        HitResult look = Crosshair.current();
        if (!(look instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            abort("you aren't looking at a block");
            return;
        }
        BlockPos looked = hit.getBlockPos();
        BlockState state = mc.level.getBlockState(looked);
        BlockPos anchor;
        if (state.is(Blocks.RESPAWN_ANCHOR) && useExisting.get()) anchor = looked;
        else anchor = state.canBeReplaced() ? looked : looked.relative(hit.getDirection());
        beginAt(anchor, hit);
    }
}
