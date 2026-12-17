package dev.erebus.client.module.movement;

import dev.erebus.client.input.InputSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.render.Freecam;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.NumberSetting;
import net.minecraft.client.KeyMapping;

/**
 * Keeps you sprinting by holding the sprint key for you, exactly as if you held it: the game still decides when a
 * sprint can start (moving forward, enough food, not using an item, not sneaking or blind) and stops it the same way,
 * so it never sprints where you couldn't. With the game's toggle sprint option on, it switches the toggle on instead.
 *
 * <p>Letting go of the key only stops a sprint from starting: a sprint already running carries on until you stop
 * moving forward, as it does when you let go of the key yourself. And it doesn't replace W Tap: after your sprint hit
 * the held key turns the sprint straight back on within the same tick, so the server never sees it stop, while the
 * server has stopped it on its side; a tap is what makes the next hit a sprint hit again.
 */
public final class AutoSprint extends Module {
    private static AutoSprint instance;

    private final BoolSetting swim;
    private final NumberSetting saveFood;

    /** Whether the sprint key is down because of this module (so it is let go of when it stops). */
    private boolean pressed;
    private String why;

    public AutoSprint() {
        super("Auto Sprint", "Holds the sprint key for you, so you sprint whenever the game would let you: moving forward with "
                + "enough food. The game's own rules still decide. Works with toggle sprint too. After a sprint hit, W Tap is "
                + "still what makes your next hit a sprint hit on the server.", Category.MOVEMENT);
        swim = add(new BoolSetting("Swim", "Also hold sprint in water, so you start swimming. Off: let go of it in water (a swim "
                + "already going carries on).", true));
        saveFood = add(new NumberSetting("Save food at", "Don't start sprinting when your food is at or below this, to make it last. "
                + "6 is the game's own limit, so it does nothing more there.", 6, 6, 20, 1));
        instance = this;
    }

    /** Whether the sprint key is being held by Auto Sprint, so other modules don't let go of it under it. */
    public static boolean holding() {
        AutoSprint m = instance;
        return m != null && m.isEnabled() && m.pressed;
    }

    @Override
    protected void onEnable() {
        pressed = false;
        why = null;
    }

    @Override
    protected void onDisable() {
        release();
        why = null;
    }

    @Override
    public String suffix() {
        return why;
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null) {
            pressed = false;
            return;
        }
        if (mc.screen != null) {
            // a screen lets go of every key and it's pressed again once you're back in game; a toggle stays ours, since
            // the game switches it back on by itself when the screen closes
            if (!toggleSprint()) pressed = false;
            return;
        }
        why = blockedWhy();
        KeyMapping sprint = mc.options.keySprint;
        if (why == null) {
            if (!sprint.isDown()) {
                sprint.setDown(true); // with toggle sprint, this switches the toggle on
                pressed = true;
            } else if (!pressed && !InputSim.heldPhysically(sprint) && !toggleSprint()) {
                pressed = true; // down for another reason (W Tap's restore): keep it down as ours
            }
        } else {
            release();
        }
    }

    /** Why it isn't holding sprint right now, or null when it should. */
    private String blockedWhy() {
        if (Freecam.active() != null) return "freecam";
        if (!swim.get() && (mc.player.isInWater() || mc.player.isSwimming())) return "in water";
        int food = saveFood.intValue();
        if (food > 6 && !mc.player.getAbilities().mayfly && mc.player.getFoodData().getFoodLevel() <= food) return "saving food";
        return null;
    }

    /** Lets go of the sprint key if this module pressed it, putting back what you're doing with it yourself. */
    private void release() {
        if (!pressed) return;
        pressed = false;
        if (mc.player == null) return;
        KeyMapping sprint = mc.options.keySprint;
        if (mc.screen != null) {
            // the screen already let go of it; with toggle sprint the game would switch it back on when the screen
            // closes, so take that back (asking clears it)
            if (sprint instanceof net.minecraft.client.ToggleKeyMapping t) t.shouldRestoreStateOnScreenClosed();
            return;
        }
        if (toggleSprint()) {
            if (sprint.isDown()) sprint.setDown(true); // a toggle: pressing it again switches it off
        } else {
            sprint.setDown(InputSim.heldPhysically(sprint));
        }
    }

    private boolean toggleSprint() {
        return mc.options.toggleSprint().get();
    }
}
