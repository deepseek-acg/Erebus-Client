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
 * so it never sprints where you couldn't. After your own sprint hit, the held key starts the sprint again on the next
 * tick, the same as holding it yourself. With the game's toggle sprint option on, it switches the toggle on instead.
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
                + "enough food. The game's own rules still decide, and it starts again right after your sprint hits. Works "
                + "with toggle sprint too.", Category.MOVEMENT);
        swim = add(new BoolSetting("Swim", "Also hold sprint in water, which makes you swim. Off: let go of it in water.", true));
        saveFood = add(new NumberSetting("Save food below", "Stop sprinting when your food is at or below this, to make it last (the game "
                + "stops sprinting at 6 itself). 0 turns it off.", 0, 0, 20, 1));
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
        if (mc.screen != null) { // a screen lets go of every key; it's pressed again once you're back in game
            pressed = false;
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
        if (food > 0 && !mc.player.getAbilities().mayfly && mc.player.getFoodData().getFoodLevel() <= food) return "saving food";
        return null;
    }

    /** Lets go of the sprint key if this module pressed it, putting back what you're doing with it yourself. */
    private void release() {
        if (!pressed) return;
        pressed = false;
        if (mc.player == null || mc.screen != null) return;
        KeyMapping sprint = mc.options.keySprint;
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
