package dev.erebus.client.sets;

import dev.erebus.client.module.combat.crystal.WeaponMath;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;

import java.util.EnumSet;
import java.util.Set;

/** Reads which PvP kit items a player carries: the whole inventory, the hotbar, the offhand and what they wear. */
public final class KitScanner {
    private KitScanner() {
    }

    public static Set<Material> scan(Player p) {
        Set<Material> out = EnumSet.noneOf(Material.class);
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            Material m = of(inv.getItem(i));
            if (m != null) out.add(m);
        }
        return out;
    }

    /** The kit item a stack is, or null for anything else. */
    static Material of(ItemStack s) {
        if (s.isEmpty()) return null;
        if (s.is(Items.END_CRYSTAL)) return Material.CRYSTAL;
        if (s.is(Items.OBSIDIAN)) return Material.OBSIDIAN;
        if (s.is(Items.RESPAWN_ANCHOR)) return Material.ANCHOR;
        if (s.is(Items.GLOWSTONE)) return Material.GLOWSTONE;
        if (s.is(Items.TOTEM_OF_UNDYING)) return Material.TOTEM;
        if (s.is(Items.ENDER_PEARL)) return Material.PEARL;
        if (s.is(Items.WIND_CHARGE)) return Material.WIND_CHARGE;
        if (s.is(Items.MACE)) return Material.MACE;
        if (WeaponMath.spear(s)) return Material.SPEAR; // before swords: a spear is no sword, but read it first all the same
        if (s.is(ItemTags.SWORDS)) return Material.SWORD;
        if (s.is(ItemTags.AXES)) return Material.AXE;
        if (s.is(Items.SHIELD)) return Material.SHIELD;
        if (s.is(Items.BOW) || s.is(Items.CROSSBOW)) return Material.BOW;
        if (s.is(Items.SPLASH_POTION) || s.is(Items.LINGERING_POTION)) return healing(s) ? Material.HEAL_SPLASH : Material.BUFF_SPLASH;
        if (s.is(Items.GOLDEN_APPLE) || s.is(Items.ENCHANTED_GOLDEN_APPLE)) return Material.GAPPLE;
        if (s.is(Items.EXPERIENCE_BOTTLE)) return Material.XP;
        if (s.is(Items.LAVA_BUCKET)) return Material.LAVA;
        if (s.is(Items.COBWEB)) return Material.COBWEB;
        if (s.is(Items.ELYTRA)) return Material.ELYTRA;
        if (s.is(Items.NETHERITE_HELMET) || s.is(Items.NETHERITE_CHESTPLATE) || s.is(Items.NETHERITE_LEGGINGS)
                || s.is(Items.NETHERITE_BOOTS)) return Material.NETHERITE;
        return null;
    }

    private static boolean healing(ItemStack s) {
        PotionContents c = s.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        for (MobEffectInstance fx : c.getAllEffects()) {
            if (fx.is(MobEffects.INSTANT_HEALTH)) return true;
        }
        return false;
    }
}
