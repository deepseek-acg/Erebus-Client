package dev.erebus.client;

import dev.erebus.client.module.Module;
import dev.erebus.client.module.ModuleManager;
import dev.erebus.client.module.combat.AutoClicker;
import dev.erebus.client.util.Chat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * 1.8 combat mode: the switch on Auto Clicker that fits the whole client to a server that fights the 1.8 way — no
 * attack cooldown, no shields, no end crystals, no totems, no elytra.
 *
 * <p>The game this client runs is 1.21, and its attack cooldown is still there locally even when the server it talks
 * to has none (a 1.8 server reached through a protocol translator, or a modern one that runs 1.8 combat). The charge
 * the client shows is only a local thing then: a click that waited for it spent time a 1.8 player would have spent
 * clicking, and all the damage was on the server's side anyway. In 1.8 mode every module that waits for the charge
 * reads it as full ({@link #charge(Player)}), so Trigger Bot, Auto P Crit, Hit Select, W Tap and Auto Pearl click on
 * their own timing instead of the client's.
 *
 * <p>Modules that need something a 1.8 server doesn't have are switched off and kept off while the mode is on (see
 * {@link Module#modernOnly()}): Shield Breaker, Crystal Aura, Crystal Guard, Auto Hit Crystal, Anchor Aura, Auto Safe
 * Anchor, Auto Totem, Anti D-Tap and Elytra Fly. The ones that were on are remembered, and switch back on when 1.8
 * mode is turned off; a saved config that has them on keeps them on for that too.
 */
public final class CombatMode {
    private static final Minecraft mc = Minecraft.getInstance();
    /** The Auto Clicker whose switch this is, looked up once the modules are registered. */
    private static AutoClicker clicker;
    /** Whether a restore couldn't finish (no world, no elytra) and should be tried again when you next join. */
    private static boolean retry;
    /** The player the last settle saw, so a join — not every tick — is what triggers the retry. */
    private static LocalPlayer seenPlayer;

    private CombatMode() {
    }

    /** Whether Auto Clicker's 1.8 mode is on: its switch, applied to the whole client. */
    public static boolean onePointEight() {
        AutoClicker c = clicker;
        if (c == null) {
            ModuleManager modules = Erebus.modules();
            c = modules == null ? null : modules.get(AutoClicker.class);
            if (c == null) return false; // not registered yet: don't remember the miss
            clicker = c;
        }
        return c.onePointEight();
    }

    /**
     * The attack charge a click gets: the client's own scale, or the whole of it in 1.8 mode. A 1.8 server has no
     * cooldown, so a click there is a full hit however long the client's charge has been filling.
     */
    public static float charge(Player player) {
        return CombatRules.charge(onePointEight(), player.getAttackStrengthScale(0.5f));
    }

    /** Why {@code module} can't run right now, or null: 1.8 mode is on and it needs something newer. */
    public static String blocked(Module module) {
        String why = module.modernOnly();
        return CombatRules.blocked(onePointEight(), why != null) ? why : null;
    }

    /** A module-list status with the mode's name in front while it is on, so the mode is visible in game. */
    public static String mark(String status) {
        if (!onePointEight()) return status;
        return status == null ? "1.8" : "1.8 · " + status;
    }

    /**
     * Makes the client match the mode: switches off the modules a 1.8 server can't use (and remembers them), or puts
     * back the ones it switched off. Called when the switch changes, after a config or share is loaded, and from
     * {@link #settle()} for a restore that couldn't finish at the time.
     */
    public static void apply(boolean announce) {
        ModuleManager modules = Erebus.modules();
        if (modules == null) return;
        if (onePointEight()) {
            retry = false;
            List<String> off = new ArrayList<>();
            for (Module m : modules.all()) {
                if (m.modernOnly() == null || !m.isEnabled()) continue;
                if (m.savedEnabled()) m.suspend(true); // a borrowed Crystal Aura isn't the player's on to bring back
                m.setEnabled(false, false); // the mode did it, not the player: no toast, and the config keeps them on
                off.add(m.name);
            }
            if (announce && mc.player != null) {
                Chat.info("1.8 mode", off.isEmpty()
                        ? "On: every click counts as a full hit, and the modules that need something newer than 1.8 stay off."
                        : "Switched off for a 1.8 server: " + String.join(", ", off)
                                + " (there is nothing there for them). They come back when 1.8 mode is off.");
            }
            return;
        }
        retry = false;
        List<String> back = new ArrayList<>();
        for (Module m : modules.all()) {
            if (!m.suspended()) continue;
            if (!m.isEnabled()) m.setEnabled(true, false);
            if (m.isEnabled()) {
                m.suspend(false);
                back.add(m.name);
            } else {
                retry = true; // it couldn't come back yet (no world, or no elytra): try again on the next join
            }
        }
        if (announce && !back.isEmpty() && mc.player != null) {
            Chat.info("1.8 mode", "Off again: " + String.join(", ", back) + " back on.");
        }
    }

    /**
     * Retries a restore that couldn't finish when 1.8 mode was turned off, once you are in a world: a module that needs
     * a player (or an elytra in hand) can't come back from the main menu. Called every client tick; it only compares
     * the player, so nothing else runs until you join.
     */
    public static void settle() {
        if (mc.player == null || mc.level == null) {
            // out of a world: let go of the last player, which would otherwise keep its whole level loaded in memory
            // until the next join (the player holds its level, and the level its chunks)
            seenPlayer = null;
            return;
        }
        if (mc.player == seenPlayer) return;
        seenPlayer = mc.player; // a world the restore couldn't use doesn't count: the next join tries again
        if (retry && !onePointEight()) apply(false);
    }
}
