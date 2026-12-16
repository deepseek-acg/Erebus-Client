package dev.erebus.client.module.combat.cpvptweaks;

import dev.erebus.client.Erebus;
import dev.erebus.client.input.MouseSim;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.RangeSetting;
import dev.erebus.client.setting.Setting;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.concurrent.ThreadLocalRandom;

/**
 * CPvP Tweaks: a module with two submodules for crystal and pot PvP.
 *
 * <p>Auto Regear watches your supplies in a fight. When your totems or healing splash potions are low, you are
 * standing on fire, and your inventory holds a regear shulker, it looks down by simulated mouse movement, opens
 * your inventory, moves the cursor over the shulker, presses your drop key on it, and closes the inventory again.
 * The dropped shulker burns in the fire at your feet and spills its items for you to pick up. Everything is real
 * input; the camera goes back to the view you had afterwards.
 *
 * <p>Turtle Master watches your totem count. When it falls below the threshold and you carry a Turtle Master splash
 * potion, it borrows your least used hotbar slot: a potion in your inventory is swapped into that slot with the
 * hotbar key over it in your inventory, then the slot is picked, the camera looks down, and the potion is thrown
 * with a use click. Afterwards the original item goes back into the slot, your selection and view return, and the
 * potion stack that was not used goes back where it came from. A potion already in the hotbar is used in place.
 *
 * <p>Which hotbar slot counts as least used comes from your own slot picks by hand ({@link
 * dev.erebus.client.input.PlayerActs}); module slot picks never count. Ties go to the last hotbar slot.
 */
public final class CPvPTweaks extends Module {
    /** How quickly camera turns close in, matching Auto Pot. */
    private static final float EASE = 28f;

    private final AutoRegear autoRegear;
    private final TurtleMaster turtleMaster;
    private final NumberSetting lookDown;
    private final RangeSetting turnSpeed;
    private final NumberSetting cursorTime;
    private final RangeSetting openPause;
    private final RangeSetting closePause;

    public CPvPTweaks() {
        super("CPvP Tweaks", "Two CPvP submodules. Auto Regear drops a regear shulker into fire at your feet when "
                + "supplies are low in a fight. Turtle Master throws a Turtle Master splash potion when your totems "
                + "fall below a threshold, borrowing your least used hotbar slot and putting it back afterwards.",
                Category.COMBAT);
        group("Auto Regear");
        autoRegear = new AutoRegear(this);
        group("Turtle Master");
        turtleMaster = new TurtleMaster(this);
        group("Camera");
        lookDown = add(new NumberSetting("Look down", "Pitch to look down to, in degrees (90 is straight down). "
                + "Auto Regear looks slightly further down so the shulker lands in the fire block.", 89, 80, 90, 0.5)
                .unit("°").visibleWhen(this::anySubmoduleOn));
        turnSpeed = add(new RangeSetting("Turn speed", "Camera turn speed for looking down and back to your view, in "
                + "degrees per second, from low to high end.", 150, 800, 25, 2000, 5)
                .unit("°/s").logScale().visibleWhen(this::anySubmoduleOn));
        group("Inventory");
        openPause = add(new RangeSetting("Open pause", "Delay after opening the inventory before moving the cursor, "
                + "in milliseconds.", 30, 90, 0, 500, 5).unit(" ms").visibleWhen(this::anySubmoduleOn));
        cursorTime = add(new NumberSetting("Cursor time", "Time for the cursor to reach the slot, in milliseconds.",
                80, 0, 400, 10).unit(" ms").visibleWhen(this::anySubmoduleOn));
        closePause = add(new RangeSetting("Close pause", "Delay before closing the inventory after pressing a key, "
                + "in milliseconds.", 40, 110, 0, 500, 5).unit(" ms").visibleWhen(this::anySubmoduleOn));
    }

    @Override
    public String modernOnly() {
        return "1.8 servers have no shulker boxes or Turtle Master potions.";
    }

    @Override
    protected void onEnable() {
        autoRegear.onEnable();
        turtleMaster.onEnable();
    }

    @Override
    protected void onDisable() {
        autoRegear.disable();
        turtleMaster.disable();
    }

    @Override
    public void onPreTick() {
        if (mc.player == null || mc.level == null || mc.gameMode == null) {
            autoRegear.reset();
            turtleMaster.reset();
            return;
        }
        try {
            autoRegear.tick();
            turtleMaster.tick();
        } catch (Throwable t) {
            // one bad tick must not leave the hands, the cursor or the view locked
            autoRegear.reset();
            turtleMaster.reset();
            throw t;
        }
    }

    @Override
    public String suffix() {
        if (mc.player == null) return null;
        String a = autoRegear.status();
        String t = turtleMaster.status();
        if (a != null && t != null) return a + " · " + t;
        return a != null ? a : t;
    }

    /** Called when the game has sent an attack, so Auto Regear knows you are fighting. */
    public static void attacked(Player player, Entity target) {
        CPvPTweaks module = Erebus.modules().get(CPvPTweaks.class);
        if (module != null) module.autoRegear.attacked(player, target);
    }

    private boolean anySubmoduleOn() {
        return autoRegear.isOn() || turtleMaster.isOn();
    }

    /** Adds a submodule's setting to this module's settings under the current section. */
    <S extends Setting<?>> S addSub(S setting) {
        return add(setting);
    }

    NumberSetting lookDown() {
        return lookDown;
    }

    NumberSetting cursorTime() {
        return cursorTime;
    }

    RangeSetting openPause() {
        return openPause;
    }

    RangeSetting closePause() {
        return closePause;
    }

    /** A turn profile at the configured speed, varied a little per go like Auto Pot's turns. */
    MouseSim.Profile buildTurnProfile() {
        double vary = 1 + Math.max(-0.25, Math.min(0.25, ThreadLocalRandom.current().nextGaussian() * 0.1));
        float top = (float) Math.min(turnSpeed.high(), Math.max(turnSpeed.low(), turnSpeed.high() * vary));
        return new MouseSim.Profile(top, turnSpeed.lowFloat(), EASE, 0.1f, 0f, 0f, 1e9f);
    }
}
