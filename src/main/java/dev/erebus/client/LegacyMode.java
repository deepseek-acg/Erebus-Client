package dev.erebus.client;

import com.google.gson.JsonObject;
import dev.erebus.client.module.Category;
import dev.erebus.client.module.Module;
import dev.erebus.client.module.ModuleManager;
import dev.erebus.client.util.Chat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Legacy mode: the 1.8 side of the client, opened from the dashboard's Legacy mode button under Client.
 *
 * <p>It is a side, not a module: the dashboard is drawn as its own square, 1.8-era interface, the legacy combat
 * modules are the ones that exist there, and every click is treated as a full hit. The game this client runs is 1.21,
 * and its attack cooldown is still there locally even when the server it talks to has none (a 1.8 server reached
 * through a protocol translator, or a modern one that runs 1.8 combat). The charge the client shows is only a local
 * thing then: a click that waited for it spent time a 1.8 player would have spent clicking, and all the damage was on
 * the server's side anyway. On the legacy side every module that waits for the charge reads it as full
 * ({@link #charge(Player)}), so Trigger Bot, Auto P-Crit, Hit Select, W Tap and Auto Pearl click on their own timing
 * instead of the client's. The side also follows 1.8 hit rules: Hit Select and Trigger Bot hold a normal hit out of a
 * hurt window they opened that would still be running when the click arrives, then let it go at the window's edge with
 * the low end of the round trip measured and rounded down (a click a tick early does nothing, one a tick late still
 * lands), a held
 * click still swings the arm, W Tap taps every sprint hit that can land, and Auto Pot keeps potting under pressure (see
 * {@link dev.erebus.client.module.combat.legacy.LegacyCombat}).
 *
 * <p>Only combat is different on the legacy side. Modules that need something a 1.8 server doesn't have are kept off
 * and out of its list while it is on (see {@link Module#modernOnly()}): Shield Breaker, Auto Stun Slam, Crystal Aura,
 * Anti Crystal, Pearl Catch, Auto Hit Crystal, Anchor Aura, Safe Anchor, Auto Totem, Anti D-Tap, Auto Shield,
 * Auto Mace, Wind Jump, Attribute Swap and Spear Swap. The ones that were on are remembered, and
 * switch back on when the modern side is opened again; a saved config that has them on keeps them on for that too.
 * Movement, render, player, world and basefinding modules are the same modules on both sides and are never touched.
 */
public final class LegacyMode {
    private static final Minecraft mc = Minecraft.getInstance();
    /** Whether a restore couldn't finish (no world yet) and should be tried again when you next join. */
    private static boolean retry;
    /** The player the last settle saw, so a join — not every tick — is what triggers the retry. */
    private static LocalPlayer seenPlayer;
    /** A side change waiting to be written, so the dashboard's cut doesn't save configs on its render frame. */
    private static boolean savePending;

    private LegacyMode() {
    }

    /** Whether the client is on its legacy (1.8) side right now. */
    public static boolean active() {
        return Erebus.client().legacyMode.get();
    }

    /**
     * The attack charge a click gets: the client's own scale, or the whole of it on the legacy side. A 1.8 server has
     * no cooldown, so a click there is a full hit however long the client's charge has been filling.
     */
    public static float charge(Player player) {
        return CombatRules.charge(active(), player.getAttackStrengthScale(0.5f));
    }

    /**
     * Why {@code module} can't run right now, or null: it is a combat module that belongs to the other side only. Only
     * combat modules are ever ruled out; the rest of the client is the same on both sides.
     */
    public static String blocked(Module module) {
        return blocked(module, active());
    }

    /** Why {@code module} can't run on the given side, or null (see {@link #blocked(Module)}). */
    public static String blocked(Module module, boolean legacy) {
        String modern = module.modernOnly(), old = module.legacyOnly();
        return CombatRules.blocked(legacy, module.category == Category.COMBAT, modern != null, old != null)
                ? legacy ? modern : old : null;
    }

    /** A module-list status with the side's name in front while it is on, so the side is visible in game. */
    public static String mark(String status) {
        if (!active()) return status;
        return status == null ? "legacy" : "legacy · " + status;
    }

    /**
     * Switches sides: the button on the dashboard (which finishes its cinematic first), and a loaded config.
     * {@code announce} = tell the player what changed and why; a config load is silent.
     */
    public static void set(boolean legacy, boolean announce) {
        Erebus.client().legacyMode.set(legacy);
        apply(announce);
        // the dashboard calls this from its render, at the cut: write the side with the rest of the config on the next
        // client tick instead of hitching the cinematic. A close or quit saves it too if the tick never comes.
        savePending = true;
    }

    /**
     * Makes the client match the side: switches off the combat modules that belong to the other one (and remembers
     * them), and puts back the ones this side has again. Called when the side changes, after a config or share is
     * loaded, and from {@link #settle()} for a restore that couldn't finish at the time.
     */
    public static void apply(boolean announce) {
        ModuleManager modules = Erebus.modules();
        if (modules == null) return;
        retry = false;
        List<String> off = new ArrayList<>(), back = new ArrayList<>();
        for (Module m : modules.all()) {
            if (m.category != Category.COMBAT) { // a side of the client, not of its movement or rendering
                // an older version could leave a mark on a movement module, which is off since: turn it back on
                if (m.suspended() && active()) m.suspend(false);
                else restore(m, back);
            } else if (blocked(m) == null) {
                restore(m, back);
            } else if (m.isEnabled()) {
                if (m.savedEnabled()) m.suspend(true); // a borrowed Crystal Aura isn't the player's on to bring back
                m.setEnabled(false, false); // the side did it, not the player: no toast, and the config keeps them on
                off.add(m.name);
            }
        }
        if (!announce || mc.player == null) return;
        String text = active() ? "On. Every click counts as a full hit, and combat has its own 1.8 modules."
                : back.isEmpty() && off.isEmpty() ? null : "Back on the modern side.";
        if (text == null) return;
        if (!off.isEmpty()) text += " Turned off: " + String.join(", ", off) + ". They return with their side.";
        if (!back.isEmpty()) text += " Turned back on: " + String.join(", ", back) + ".";
        Chat.info("Legacy mode", text);
    }

    /** Turns a module its side had switched off back on, or leaves it marked for the next join when it can't yet. */
    private static void restore(Module m, List<String> back) {
        if (!m.suspended()) return;
        if (!m.isEnabled()) m.setEnabled(true, false);
        if (m.isEnabled()) {
            m.suspend(false);
            back.add(m.name);
        } else {
            retry = true; // it couldn't come back yet (no world yet): try again on the next join
        }
    }

    /**
     * Retries a restore that couldn't finish when the side was opened, once you are in a world: a combat module
     * that needs a player can't come back from the main menu. Called every client tick; it only compares the player, so
     * nothing else runs until you join.
     */
    public static void settle() {
        if (savePending) {
            savePending = false;
            Erebus.config().save();
        }
        if (mc.player == null || mc.level == null) {
            // out of a world: let go of the last player, which would otherwise keep its whole level loaded in memory
            // until the next join (the player holds its level, and the level its chunks)
            seenPlayer = null;
            return;
        }
        if (mc.player == seenPlayer) return;
        seenPlayer = mc.player; // a world the restore couldn't use doesn't count: the next join tries again
        if (retry) apply(false);
    }

    /**
     * Takes the side from an Auto Clicker "1.8 mode" switch saved before the side existed, so someone who already
     * played that way opens the dashboard on the legacy side instead of having to find the new button. A config that
     * has the side already (client.json) wins; only the first load after updating migrates.
     */
    public static void migrate(JsonObject modules) {
        if (CombatRules.oldLegacySwitch(modules)) Erebus.client().legacyMode.set(true);
    }
}
