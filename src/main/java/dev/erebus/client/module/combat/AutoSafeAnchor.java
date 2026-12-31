package dev.erebus.client.module.combat;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.input.HeldView;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.WorldRender;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.HashSet;
import java.util.Set;

/**
 * One press, one anchor: place a respawn anchor where you look, charge it, shield the blast, detonate, then turn
 * off. Held down (with Spam while held), anchors go back to back with no shield, no Anti suicide check and no camera
 * movement until the key is let go, wherever the player's own crosshair is. With Finish every anchor, one that slips
 * out from under the crosshair as the blasts dig down is still charged and set off, by a turn only the server sees.
 *
 * <p>A tap and the start of a hold look the same at first, so the first anchor of a press is placed and charged and
 * then waits, camera untouched, until the key is let go (a tap: shield it) or has been down for Held after (a hold:
 * set it off). {@link KeyPress} measures that so that a laggy client doesn't take a tap for a hold and blow the anchor
 * up unshielded in the player's face. Ported from Mist's AutoSafeAnchor. The sequence itself (and every way it can be
 * tuned) lives in {@link AnchorSequence}; this module only decides where it starts, when it repeats and whether it
 * spams, and tells Anchor Aura when a held key has the hands.
 */
public final class AutoSafeAnchor extends AnchorSequence {
    /** The one Safe Anchor, for the modules that yield to its held key. */
    private static AutoSafeAnchor instance;
    private final BoolSetting useExisting;
    private final BoolSetting spamWhileHeld;
    private final BoolSetting finishEvery;
    private final NumberSetting heldAfter;
    private final BoolSetting repeatWhileHeld;
    private final NumberSetting repeatDelay;
    private final BoolSetting yieldToMouse;
    private final NumberSetting yieldAmount;
    private int cooldown;
    /** This press: a tap, a hold (the spam), or not known yet. A hold lasts until a sequence ends with the key up. */
    private final KeyPress press = new KeyPress();
    /** The warnings shown during this press, so a failure retried every few ticks isn't shown every time. */
    private final Set<String> warned = new HashSet<>();

    public AutoSafeAnchor() {
        super("Safe Anchor", "Places, charges, shields and blows up a respawn anchor with a single key press. Hold "
                + "the key to spam anchors without a shield, but be careful, as those can kill you.", Category.COMBAT);
        group("General");
        useExisting = add(new BoolSetting("Use existing", "If you look at an anchor that is already there, charge and detonate it.", true));
        spamWhileHeld = add(new BoolSetting("Spam while held", "Hold the key to spam anchors wherever you look. This "
                + "places no shield, ignores Anti suicide and never moves your camera, so the blasts can kill you. "
                + "Tapping the key still places one safe anchor.", true));
        finishEvery = add(new BoolSetting("Finish every anchor", "When the blasts drop you and your crosshair slips "
                + "off an anchor, turn your player to it to set it off instead of leaving it behind. Your screen "
                + "doesn't move.", false).visibleWhen(spamWhileHeld::get));
        heldAfter = add(new NumberSetting("Held after", "How long you have to hold the key before it starts to spam.",
                200, 100, 500, 10).unit(" ms").visibleWhen(spamWhileHeld::get));
        repeatWhileHeld = add(new BoolSetting("Repeat while held", "Keep placing safe, shielded anchors for as long "
                + "as you hold the key.", false).visibleWhen(() -> !spamWhileHeld.get()));
        repeatDelay = add(new NumberSetting("Repeat delay", "Ticks between anchors while the key is held.", 2, 0, 40, 1)
                .visibleWhen(() -> spamWhileHeld.get() || repeatWhileHeld.get()));
        yieldToMouse = add(new BoolSetting("Yield to mouse",
                "Flick your mouse away from the spot to cancel it.", true));
        yieldAmount = add(new NumberSetting("Yield above", "How far you have to flick away to cancel, in degrees.",
                20, 5, 90, 1).unit("°").visibleWhen(yieldToMouse::get));
        addSequenceSettings();
        instance = this;
        advanced("Held after", "Repeat delay", "Yield above");
    }

    /**
     * Whether holding its key is running anchors back to back right now (Spam while held, or Repeat while held), a
     * sequence from such a hold is still finishing, or the look back after it is still turning. Anchor Aura yields the
     * hands instead of starting its own.
     */
    public static boolean holdingAnchors() {
        AutoSafeAnchor a = instance;
        if (a == null) return false;
        // the held streak's look back is still the camera's, or the player is still turning back onto their view
        if (MouseSim.returningFor(a) || HeldView.owner() == a) return true;
        if (!a.isEnabled()) return false;
        if (a.press.kind() == KeyPress.Kind.HOLD) return true;
        return a.keyHeld() && (a.spamWhileHeld.get() || a.repeatWhileHeld.get());
    }

    /**
     * Whether a held key is spamming anchors: the camera is the player's alone then, also between two anchors, when
     * nobody has the hands. Crystal Aura stays out of it. A press that may still be a tap counts only between two
     * tries: while its anchor is worked the hands are ours, and a tap is no reason for the aura to leave its spot.
     */
    public static boolean spammingAnchors() {
        AutoSafeAnchor a = instance;
        if (a == null) return false;
        if (HeldView.owner() == a) return true;
        if (!a.isEnabled()) return false;
        return a.press.kind() == KeyPress.Kind.HOLD || a.mayBeSpam() && !a.sequenceActive();
    }

    @Override
    public String[] formerNames() {
        return new String[]{"Auto Safe Anchor"};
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
    protected boolean finishesAnchors() {
        return finishEvery.get();
    }

    @Override
    protected KeyPress.Kind press() {
        return press.kind();
    }

    @Override
    public void onRenderWorld(WorldRender ctx) {
        press.frame(System.nanoTime(), keyHeld(), heldAfter.intValue() * 1_000_000L);
        super.onRenderWorld(ctx);
    }

    @Override
    public void onPreTick() {
        press.tick(keyHeld());
        super.onPreTick();
    }

    @Override
    protected boolean shouldWarn(String reason) {
        // a held key retries every Repeat delay: its failure (still not looking at a block) is shown once
        return !heldStreak() || warned.add(reason);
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
        if (spamWhileHeld.get() && keyHeld()) press.press(System.nanoTime());
        else press.none();
        warned.clear();
        if (mc.player == null || mc.level == null) { // e.g. restored from the config at startup
            setEnabled(false, false);
            return;
        }
        startFromLook();
    }

    /** Whether a held key runs anchors back to back: the spam, a press that may become one, or the safe repeat. */
    private boolean heldStreak() {
        return keyHeld() && (mayBeSpam() || safeRepeat());
    }

    /** A hold, or a press that may still turn out to be one. */
    private boolean mayBeSpam() {
        return press.kind() != KeyPress.Kind.TAP;
    }

    private boolean safeRepeat() {
        return repeatWhileHeld.get() && !spamWhileHeld.get();
    }

    @Override
    protected void idleTick() {
        // the same streak onSequenceEnd kept the module on for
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
        // safe repeat: let go of the key and it stops where it is. A spammed anchor that is down already is finished
        // instead: leaving it charged in front of you would hand it to the opponent
        if (keyHeld()) return false;
        return safeRepeat() || press.kind() == KeyPress.Kind.HOLD && stage == Stage.PLACE;
    }

    @Override
    protected void onSequenceEnd(boolean completed) {
        // a held key is the streak, however far this sequence got (the first one can end on "not looking at a block"):
        // it retries until the key is let go
        boolean spam = mayBeSpam();
        boolean stocked = findItemSlot(Items.RESPAWN_ANCHOR) != -1 && findItemSlot(Items.GLOWSTONE) != -1;
        if (heldStreak() && (completed || spam && stocked)) {
            cooldown = delay(repeatDelay); // a spammed anchor that failed (blasted floor, nothing to place on) tries the next look
            return;
        }
        press.none();
        if (owedRestore()) return;
        setEnabled(false, false);
    }

    private void startFromLook() {
        Spot spot = spotUnderCrosshair();
        if (spot == null) abort(NOT_LOOKING);
        else beginAt(spot.anchor(), spot.look());
    }

    @Override
    protected Spot spotUnderCrosshair() {
        // with Keep view the crosshair the player sees is the held view's, not their body's
        HitResult look = HeldView.engaged() ? Crosshair.predict(HeldView.yaw(), HeldView.pitch()) : Crosshair.current();
        if (!(look instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return null;
        BlockPos looked = hit.getBlockPos();
        BlockState state = mc.level.getBlockState(looked);
        BlockPos anchor;
        if (state.is(Blocks.RESPAWN_ANCHOR) && useExisting.get()) anchor = looked;
        else anchor = state.canBeReplaced() ? looked : looked.relative(hit.getDirection());
        return new Spot(anchor, hit);
    }
}
