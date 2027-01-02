package dev.erebus.client.module;

import dev.erebus.client.module.basefinding.OldChunks;
import dev.erebus.client.module.basefinding.PlayerBlocks;
import dev.erebus.client.module.basefinding.StashESP;
import dev.erebus.client.module.render.LogoutSpots;
import dev.erebus.client.module.world.MapModule;

/** Every module that ships with the client. */
public final class Modules {
    private Modules() {
    }

    public static void registerAll(ModuleManager modules) {
        modules.register(new MapModule());
        modules.register(new dev.erebus.client.module.world.SeedCracker());
        modules.register(new StashESP());
        modules.register(new PlayerBlocks());
        modules.register(new OldChunks());
        modules.register(new dev.erebus.client.module.basefinding.LightFinder());
        modules.register(new dev.erebus.client.module.basefinding.ActivityRadar());
        modules.register(new LogoutSpots());
        modules.register(new dev.erebus.client.module.render.Freecam());
        modules.register(new dev.erebus.client.module.render.Fullbright());
        modules.register(new dev.erebus.client.module.render.Cape());
        modules.register(new dev.erebus.client.module.render.PlayerESP());
        modules.register(new dev.erebus.client.module.render.BedESP());
        modules.register(new dev.erebus.client.module.render.Trajectory());
        modules.register(new dev.erebus.client.module.render.XRay());
        modules.register(new dev.erebus.client.module.combat.AutoSafeAnchor());
        modules.register(new dev.erebus.client.module.combat.AnchorAura());
        modules.register(new dev.erebus.client.module.movement.BlockClutch()); // before Auto MLG: staying on the bridge beats any landing
        modules.register(new dev.erebus.client.module.movement.AutoBridge()); // after Block Clutch: its bridge guard gives way to it
        modules.register(new dev.erebus.client.module.movement.AutoClutch()); // first of the defences: a fall that would kill can't wait for the hands
        modules.register(new dev.erebus.client.module.movement.AntiVoid()); // after Auto MLG, before the pearl catchers: only when nothing else saves the fall
        // after Block Clutch and Auto MLG: a fall rescue claims the hands first in a tick
        modules.register(new dev.erebus.client.module.combat.FireballDeflect());
        modules.register(new dev.erebus.client.module.combat.CrystalGuard()); // before Crystal Aura: a defence claims the hands first
        modules.register(new dev.erebus.client.module.combat.AutoShield()); // a defence too: it claims the hands before the attacking modules
        modules.register(new dev.erebus.client.module.movement.AntiWeb()); // after the defences, before everything that attacks: a hit can wait, being stuck can't
        // as Anti Web: lava on you can't wait for a hit
        modules.register(new dev.erebus.client.module.player.AutoDrain());
        modules.register(new dev.erebus.client.module.player.AntiFire()); // as Auto Drain: burning can't wait for a hit
        modules.register(new dev.erebus.client.module.combat.CrystalAura());
        modules.register(new dev.erebus.client.module.combat.AimAssist());
        modules.register(new dev.erebus.client.module.combat.AutoTotem());
        modules.register(new dev.erebus.client.module.combat.AntiDTap()); // after Auto Totem (its swap goes first); before the click modules, which see the slot it picked
        modules.register(new dev.erebus.client.module.combat.AutoPot()); // after Auto Totem: a totem swap goes first, a heal waits for it
        modules.register(new dev.erebus.client.module.combat.cpvptweaks.CPvPTweaks()); // after Auto Pot: its inventory work and hands go first
        modules.register(new dev.erebus.client.module.combat.AutoPCrit()); // before the click modules, so its lock stops a double swing
        // before Auto Stun Slam: whose fall onto a shield it is is settled first, so the two never share one
        modules.register(new dev.erebus.client.module.combat.ShieldNuker());
        modules.register(new dev.erebus.client.module.combat.AutoStunSlam()); // before Auto Mace: it takes the hands for the slam before Auto Mace's smash
        modules.register(new dev.erebus.client.module.combat.AutoMace()); // after Auto P Crit: its smash takes the hands before the click modules can
        modules.register(new dev.erebus.client.module.combat.AttributeSwap()); // after Auto Mace: before the click modules, so they see the hands it takes for its swap
        // after Auto Mace (its smash keeps the hands), before the click modules: a web or a pour waits for no swing
        modules.register(new dev.erebus.client.module.combat.AutoWeb());
        modules.register(new dev.erebus.client.module.combat.AutoLava()); // after Auto Web: a webbed opponent is best
        modules.register(new dev.erebus.client.module.combat.AutoPearl()); // after Crystal Aura (its hand-off is read next tick), before the click modules (its lock holds them)
        modules.register(new dev.erebus.client.module.combat.AutoPearlCatch()); // after Auto Pearl: one-press pearl sequences; before Auto Hit Crystal, which skips pearls thrown while the hands are held
        // after Auto Pearl: pearls of its mace drops are skipped; before the click modules (its lock holds them)
        modules.register(new dev.erebus.client.module.combat.AutoHitCrystal());
        modules.register(new dev.erebus.client.module.combat.ShieldBreaker()); // before Trigger Bot: it reads the break this tick
        modules.register(new dev.erebus.client.module.combat.LegacyHeal()); // 1.8 side: after Auto Pot, before everything that clicks: a heal takes the hands first
        modules.register(new dev.erebus.client.module.combat.LegacyRod()); // after Auto Heal, before the sword: a throw takes the hands from the click modules
        modules.register(new dev.erebus.client.module.combat.HitSelect()); // before Trigger Bot: its tick count is this tick's
        modules.register(new dev.erebus.client.module.combat.HitFlick()); // before Silent Aura: it can take the click Silent Aura was ready to send
        modules.register(new dev.erebus.client.module.combat.SilentAura()); // after Hit Flick, before Block Hit and the click modules
        modules.register(new dev.erebus.client.module.combat.BlockHit()); // after Silent Aura: its end-of-tick shield lock follows Silent Aura's click; before Trigger Bot
        modules.register(new dev.erebus.client.module.combat.Backtrack()); // holds incoming target updates; no hands and no tick-order dependency
        modules.register(new dev.erebus.client.module.combat.FakeLag()); // delays outgoing gameplay packets; no hands
        modules.register(new dev.erebus.client.module.combat.KnockbackDelay()); // holds the knockback your hits deal; no hands
        modules.register(new dev.erebus.client.module.combat.Blink()); // chokes outgoing (and optionally incoming) packets; no hands
        modules.register(new dev.erebus.client.module.combat.TriggerBot());
        modules.register(new dev.erebus.client.module.combat.WTap());
        modules.register(new dev.erebus.client.module.combat.Velocity());
        modules.register(new dev.erebus.client.module.combat.WindJump()); // after Velocity: both tap the jump key, this one for a wind charge
        modules.register(new dev.erebus.client.module.combat.AutoClicker()); // after Trigger Bot, so its pause reads this tick's target
        modules.register(new dev.erebus.client.module.combat.SwordBlock()); // before the 1.8 Auto Clicker: it lowers the sword the tick before its hit
        modules.register(new dev.erebus.client.module.combat.LegacyClicker()); // after Auto Block and Auto Rod: it sees whether the hands and the sword are free
        modules.register(new dev.erebus.client.module.combat.LegacyCombo()); // after the 1.8 Auto Clicker: its tap yields to a sword that is up
        modules.register(new dev.erebus.client.module.combat.SpearSwap()); // after the click modules: it sees every attack click queued this tick
        modules.register(new dev.erebus.client.module.misc.BedwarsIntel()); // reads scoreboard, chat and world only
        modules.register(new dev.erebus.client.module.misc.Greyscale()); // drawing only
        modules.register(new dev.erebus.client.module.player.AutoBurrow()); // after everything that defends or attacks: they take the hands first
        modules.register(new dev.erebus.client.module.player.AutoTool()); // after Auto Burrow, which gives the tool's slot back before this looks at it
        // after everything that takes the hands: a layout can wait
        modules.register(new dev.erebus.client.module.player.InventoryManager());
        modules.register(new dev.erebus.client.module.player.FastPlace()); // after everything that takes the hands, before Auto Mend, whose own throwing pace wins
        modules.register(new dev.erebus.client.module.player.XpOptimizer());
        modules.register(new dev.erebus.client.module.movement.AutoSprint());
        modules.register(new dev.erebus.client.module.movement.ElytraFly()); // after the click modules: while it flies it holds the camera
        // Blatant: warned about and confirmed one at a time, and turned off whenever the server changes (BlatantMode)
        modules.register(new dev.erebus.client.module.blatant.HardLock());
        modules.register(new dev.erebus.client.module.blatant.Flight());
        modules.register(new dev.erebus.client.module.blatant.NoFall());
        modules.register(new dev.erebus.client.module.blatant.Speed());
        modules.register(new dev.erebus.client.module.blatant.HighJump());
    }
}
