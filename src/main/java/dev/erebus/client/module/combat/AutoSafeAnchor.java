package dev.erebus.client.module.combat;

import dev.erebus.client.input.Crosshair;
import dev.erebus.client.module.Category;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * One press, one anchor: place a respawn anchor where you look, charge it, shield the blast, detonate, then turn
 * off. Ported from Mist's AutoSafeAnchor. The sequence itself (and every way it can be tuned) lives in
 * {@link AnchorSequence}; this module only decides where it starts and when it repeats.
 */
public final class AutoSafeAnchor extends AnchorSequence {
    private final BoolSetting useExisting;
    private final BoolSetting repeatWhileHeld;
    private final NumberSetting repeatDelay;
    private int cooldown;

    public AutoSafeAnchor() {
        super("Auto Safe Anchor", "One press: places a respawn anchor where you look, charges it, shields the blast and detonates it. "
                + "An anchor above you is detonated without a shield. "
                + "Done entirely with simulated mouse and key input, never with crafted packets.", Category.COMBAT);
        group("General");
        useExisting = add(new BoolSetting("Use existing", "If you look at an anchor that's already there, charge and detonate that one.", true));
        repeatWhileHeld = add(new BoolSetting("Repeat while held", "Keep running sequences while the keybind is held down, instead of one per press.", false));
        repeatDelay = add(new NumberSetting("Repeat delay", "Ticks between sequences while the key is held.", 2, 0, 40, 1).visibleWhen(repeatWhileHeld::get));
        addSequenceSettings();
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
    protected boolean deferRestore() {
        // while held, a sequence is followed by another: keep the pre-sequence slot and view for the final look back
        return repeatWhileHeld.get();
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
        if (mc.player == null || mc.level == null) { // e.g. restored from the config at startup
            setEnabled(false, false);
            return;
        }
        startFromLook();
    }

    @Override
    protected void idleTick() {
        if (repeatWhileHeld.get() && keyHeld()) {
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
        return repeatWhileHeld.get() && !keyHeld(); // let go of the key: stop where it is
    }

    @Override
    protected void onSequenceEnd(boolean completed) {
        if (repeatWhileHeld.get() && keyHeld() && completed) {
            cooldown = delay(repeatDelay);
            return;
        }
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
