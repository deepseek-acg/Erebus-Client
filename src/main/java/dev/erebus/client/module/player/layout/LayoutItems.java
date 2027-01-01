package dev.erebus.client.module.player.layout;

import dev.erebus.client.module.player.layout.LayoutPlan.Have;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Between the game's stacks and what a layout remembers of them. */
public final class LayoutItems {
    /** Between an item's id and what's in it. */
    private static final char INSIDE = '|';

    private LayoutItems() {
    }

    /** What to remember of a stack; null for an empty one. */
    public static SavedStack saved(ItemStack stack) {
        if (stack.isEmpty()) return null;
        String item = id(stack.typeHolder());
        PotionContents potion = stack.get(DataComponents.POTION_CONTENTS);
        if (potion != null && potion.potion().isPresent()) item += INSIDE + id(potion.potion().get());
        List<String> stored = levels(stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY));
        if (!stored.isEmpty()) item += INSIDE + String.join(", ", stored); // a book is the enchantment on it
        List<String> variant = levels(stack.getEnchantments());
        if (stack.has(DataComponents.CUSTOM_NAME)) variant.add('"' + stack.getHoverName().getString() + '"');
        return new SavedStack(item, String.join(", ", variant));
    }

    private static List<String> levels(ItemEnchantments enchantments) {
        List<String> out = new ArrayList<>();
        for (Holder<Enchantment> e : enchantments.keySet()) out.add(id(e) + " " + enchantments.getLevel(e));
        Collections.sort(out); // the game keeps them in the order they were put on
        return out;
    }

    private static String id(Holder<?> of) {
        return of.unwrapKey().map(key -> key.identifier().toString()).orElse("?");
    }

    /** Everything in the hotbar, the inventory and the offhand, and what you wear, by place. */
    public static Map<Integer, Have> have(Inventory inventory) {
        Map<Integer, Have> out = new HashMap<>();
        for (int i = 0; i <= LayoutPlan.OFFHAND; i++) {
            ItemStack stack = inventory.getItem(i);
            SavedStack saved = saved(stack);
            if (saved != null) out.put(i, new Have(saved, worth(stack)));
        }
        return out;
    }

    /** Whether what you wear in this place is cursed to stay on. */
    public static boolean stuck(Inventory inventory, int place) {
        return LayoutPlan.isArmor(place)
                && EnchantmentHelper.has(inventory.getItem(place), EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE);
    }

    /** More of it is better, and of two pieces of gear the sturdier and better enchanted one. */
    private static int worth(ItemStack stack) {
        if (stack.isStackable()) return stack.getCount();
        int levels = 0;
        ItemEnchantments enchantments = stack.getEnchantments();
        for (Holder<Enchantment> e : enchantments.keySet()) levels += enchantments.getLevel(e);
        return stack.getMaxDamage() + 100 * levels;
    }

    /** A stack that looks like the saved one, for showing it. Empty for an item this version doesn't have. */
    public static ItemStack icon(SavedStack saved) {
        String[] parts = saved.item().split("\\" + INSIDE, 2);
        Identifier id = Identifier.tryParse(parts[0]);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) return ItemStack.EMPTY;
        ItemStack out = new ItemStack(BuiltInRegistries.ITEM.getValue(id));
        Identifier inside = parts.length > 1 ? Identifier.tryParse(parts[1]) : null;
        if (inside != null) {
            BuiltInRegistries.POTION.get(inside)
                    .ifPresent(p -> out.set(DataComponents.POTION_CONTENTS, new PotionContents(p)));
        }
        // enchantments come with a world, and the menu opens without one: the glint stands for them
        if (!saved.variant().isEmpty() && saved.variant().charAt(0) != '"') {
            out.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        }
        return out;
    }

    /** The saved item's name as the game shows it. */
    public static String name(SavedStack saved) {
        ItemStack icon = icon(saved);
        return icon.isEmpty() ? saved.item() : icon.getHoverName().getString();
    }
}
