package dev.erebus.client.module.combat.silentaura;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The Limit to items list: Vape-style words such as {@code swords}, {@code axes}, {@code pickaxes}, {@code blocks} or
 * an exact item id, separated by commas. A word is matched against the item in hand; an empty list matches nothing.
 */
public final class SilentAuraItems {
    private SilentAuraItems() {
    }

    public static boolean matches(ItemStack stack, String list) {
        if (stack == null || stack.isEmpty() || list == null || list.isBlank()) return false;
        for (String raw : list.split(",")) {
            String token = SilentAuraMath.normalizeItemToken(raw);
            if (!token.isEmpty() && matchesToken(stack, token)) return true;
        }
        return false;
    }

    private static boolean matchesToken(ItemStack s, String token) {
        return switch (token) {
            case "*", "all", "any" -> true;
            case "sword", "swords" -> s.is(ItemTags.SWORDS);
            case "axe", "axes" -> s.is(ItemTags.AXES);
            case "pickaxe", "pickaxes" -> s.is(ItemTags.PICKAXES);
            case "shovel", "shovels" -> s.is(ItemTags.SHOVELS);
            case "hoe", "hoes" -> s.is(ItemTags.HOES);
            case "spear", "spears" -> s.is(ItemTags.SPEARS);
            case "mace", "maces" -> s.is(Items.MACE);
            case "trident", "tridents" -> s.is(Items.TRIDENT);
            case "shield", "shields" -> s.is(Items.SHIELD);
            case "bow", "bows" -> s.is(Items.BOW);
            case "crossbow", "crossbows" -> s.is(Items.CROSSBOW);
            case "weapon", "weapons" -> weapon(s);
            case "block", "blocks" -> s.getItem() instanceof BlockItem;
            case "armor", "armour", "armors", "armours" -> s.has(DataComponents.EQUIPPABLE);
            case "food" -> s.has(DataComponents.FOOD);
            case "potion", "potions" -> s.is(Items.POTION) || s.is(Items.SPLASH_POTION) || s.is(Items.LINGERING_POTION);
            case "ender_pearl", "ender_pearls", "pearl", "pearls" -> s.is(Items.ENDER_PEARL);
            case "obsidian" -> s.is(Items.OBSIDIAN);
            case "crystal", "crystals", "end_crystal" -> s.is(Items.END_CRYSTAL);
            case "totem", "totems", "totem_of_undying" -> s.is(Items.TOTEM_OF_UNDYING);
            case "glowstone" -> s.is(Items.GLOWSTONE);
            case "anchor", "respawn_anchor" -> s.is(Items.RESPAWN_ANCHOR);
            case "bucket", "buckets" -> s.is(Items.WATER_BUCKET) || s.is(Items.LAVA_BUCKET) || s.is(Items.MILK_BUCKET);
            default -> {
                Identifier id = BuiltInRegistries.ITEM.getKey(s.getItem());
                yield token.equals(id.getPath()) || token.equals(id.toString());
            }
        };
    }

    private static boolean weapon(ItemStack s) {
        return s.is(ItemTags.SWORDS) || s.is(ItemTags.AXES) || s.is(ItemTags.SPEARS)
                || s.is(Items.MACE) || s.is(Items.TRIDENT);
    }
}
