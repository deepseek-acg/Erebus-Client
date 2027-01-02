package dev.erebus.arena;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;

/** What both players start with: a usual crystal PvP kit, with few totems so a match doesn't take forever. */
final class Kit {
    private Kit() {
    }

    /** Clears the inventory and hands out the kit with this many totems: offhand first, then slot 9, then the rest. */
    static void give(ServerPlayer p, int totems) {
        Inventory inv = p.getInventory();
        inv.clearContent();
        armor(p, EquipmentSlot.HEAD, Items.NETHERITE_HELMET, Enchantments.PROTECTION);
        armor(p, EquipmentSlot.CHEST, Items.NETHERITE_CHESTPLATE, Enchantments.PROTECTION);
        // two pieces of Blast Protection IV, the usual kit: each takes 60% off a blast's push, two take all of it
        armor(p, EquipmentSlot.LEGS, Items.NETHERITE_LEGGINGS, Enchantments.BLAST_PROTECTION);
        armor(p, EquipmentSlot.FEET, Items.NETHERITE_BOOTS, Enchantments.BLAST_PROTECTION);
        // every usual kit has it, and a pearl's landing is fall damage: 1 half heart with it, 3.4 without
        enchant(p, p.getItemBySlot(EquipmentSlot.FEET), Enchantments.FEATHER_FALLING, 4);
        ItemStack sword = new ItemStack(Items.NETHERITE_SWORD);
        enchant(p, sword, Enchantments.SHARPNESS, 5);
        enchant(p, sword, Enchantments.KNOCKBACK, 1);
        inv.setItem(0, sword);
        inv.setItem(1, new ItemStack(Items.END_CRYSTAL, 64));
        inv.setItem(2, new ItemStack(Items.OBSIDIAN, 64));
        inv.setItem(3, new ItemStack(Items.RESPAWN_ANCHOR, 64));
        inv.setItem(4, new ItemStack(Items.GLOWSTONE, 64));
        inv.setItem(5, new ItemStack(Items.ENDER_PEARL, 16));
        inv.setItem(6, new ItemStack(Items.GOLDEN_APPLE, 64));
        inv.setItem(7, new ItemStack(Items.NETHERITE_PICKAXE));
        if (totems > 0) p.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        if (totems > 1) inv.setItem(8, new ItemStack(Items.TOTEM_OF_UNDYING));
        inv.setItem(9, new ItemStack(Items.END_CRYSTAL, 64));
        inv.setItem(10, new ItemStack(Items.END_CRYSTAL, 64));
        for (int i = 2; i < totems && i + 9 < Inventory.INVENTORY_SIZE; i++) {
            inv.setItem(i + 9, new ItemStack(Items.TOTEM_OF_UNDYING));
        }
        p.containerMenu.broadcastChanges();
    }

    private static void armor(ServerPlayer p, EquipmentSlot slot, Item item, ResourceKey<Enchantment> protection) {
        ItemStack stack = new ItemStack(item);
        enchant(p, stack, protection, 4);
        stack.set(DataComponents.UNBREAKABLE, Unit.INSTANCE);
        p.setItemSlot(slot, stack);
    }

    private static void enchant(ServerPlayer p, ItemStack stack, ResourceKey<Enchantment> what, int level) {
        stack.enchant(p.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(what), level);
    }
}
