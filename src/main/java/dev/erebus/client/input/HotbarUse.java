package dev.erebus.client.input;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

/**
 * How much you use each item in your hotbar: every time it's taken in hand counts, and so does the time it stays there.
 * Auto Pot asks it which slot you'd miss the least. It counts items rather than slots, so moving your kit around, or a
 * potion passing through a slot, doesn't mix up what belongs to what. A module's picks count too: an item a module
 * reaches for is one that has to stay where it is. Kept for as long as the game runs, never saved.
 */
public final class HotbarUse {
    /** Ticks in hand that count as much as being taken in hand once more. */
    static final int HELD_WORTH = 100;

    private static final Counter<Item> ITEMS = new Counter<>();

    private HotbarUse() {
    }

    /** Notes the item in hand; once a client tick. */
    static void tick() {
        var p = Minecraft.getInstance().player;
        if (p == null) return;
        ItemStack held = p.getMainHandItem();
        ITEMS.held(held.isEmpty() ? null : held.getItem());
    }

    /** How much this item has been used: 0 when it hasn't been in hand yet. */
    public static double of(ItemStack s) {
        return s.isEmpty() ? 0 : ITEMS.of(s.getItem());
    }

    /** The counting itself, for any kind of item. */
    static final class Counter<K> {
        private final Map<K, Integer> taken = new HashMap<>();
        private final Map<K, Integer> ticks = new HashMap<>();
        private K last;

        /** One tick with this in hand (null: nothing). */
        void held(K item) {
            if (item != null) {
                if (!item.equals(last)) taken.merge(item, 1, Integer::sum);
                ticks.merge(item, 1, Integer::sum);
            }
            last = item;
        }

        double of(K item) {
            return taken.getOrDefault(item, 0) + ticks.getOrDefault(item, 0) / (double) HELD_WORTH;
        }
    }
}
