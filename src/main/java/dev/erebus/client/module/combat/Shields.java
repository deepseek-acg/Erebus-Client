package dev.erebus.client.module.combat;

import dev.erebus.client.Erebus;
import dev.erebus.client.module.combat.crystal.Protection;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Weapon;

/** What a raised shield does to your hits: one answer for Trigger Bot, Silent Aura and W Tap. */
final class Shields {
    private Shields() {
    }

    /**
     * Whether their shield takes a hit of yours sent now: raised for long enough to block, and facing you. A hit in the
     * back goes past it (MC LivingEntity.applyItemBlocking).
     */
    static boolean blocksYou(Entity target) {
        Player you = Minecraft.getInstance().player;
        return you != null && target instanceof Player p && p.getItemBlockingWith() != null
                && Protection.shieldFaces(p.getYHeadRot(), you.position(), p.position());
    }

    /** Whether a hit of yours would be spent on their shield for nothing: it blocks you, and nothing takes it down. */
    static boolean wastes(LivingEntity target) {
        return blocksYou(target) && !beaten(target);
    }

    /** Your own weapon, Shield Breaker with an axe, a stun slam or an Auto Mace smash with an axe takes it down. */
    private static boolean beaten(LivingEntity target) {
        if (disables(Minecraft.getInstance().player.getMainHandItem())) return true;
        var modules = Erebus.modules();
        ShieldBreaker breaker = modules == null ? null : modules.get(ShieldBreaker.class);
        if (breaker != null && breaker.isEnabled() && axeInHotbar()) return true;
        if (AutoStunSlam.handles(target)) return true;
        return AutoMace.smashComing() && axeInHotbar();
    }

    /**
     * Whether a hit with this puts a raised shield down for a while: its weapon component says how long for, the rule
     * the game reads in LivingEntity.getSecondsToDisableBlocking. Axes have it.
     */
    static boolean disables(ItemStack stack) {
        Weapon weapon = stack.get(DataComponents.WEAPON);
        return weapon != null && weapon.disableBlockingForSeconds() > 0;
    }

    private static boolean axeInHotbar() {
        var inventory = Minecraft.getInstance().player.getInventory();
        for (int i = 0; i < 9; i++) if (inventory.getItem(i).is(ItemTags.AXES)) return true;
        return false;
    }
}
