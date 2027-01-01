package dev.erebus.client.module.player.layout;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.player.layout.LayoutPlan.Have;
import dev.erebus.client.module.player.layout.LayoutPlan.Press;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

class LayoutPlanTest {
    private static final Set<Integer> ALL_KEYS = Set.of(0, 1, 2, 3, 4, 5, 6, 7, 8, LayoutPlan.OFFHAND);

    private static SavedStack of(String item) {
        return new SavedStack("minecraft:" + item, "");
    }

    private static Have have(String item) {
        return new Have(of(item), 1);
    }

    /** Presses the whole plan, and says how many presses that took. */
    private static int run(Map<Integer, SavedStack> want, Map<Integer, Have> have, Set<Integer> keys) {
        List<Press> plan = LayoutPlan.plan(want, have, keys);
        for (Press p : plan) {
            assertTrue(keys.contains(p.key()), "a key that can't be pressed: " + p);
            assertTrue(p.over() != p.key(), "a press that does nothing: " + p);
            Map<Integer, Have> then = LayoutPlan.after(have, p);
            have.clear();
            have.putAll(then);
        }
        assertEquals(List.of(), LayoutPlan.plan(want, have, keys), "something is left to do");
        return plan.size();
    }

    private static Map<Integer, Have> inventory(Object... slotAndItem) {
        Map<Integer, Have> out = new HashMap<>();
        for (int i = 0; i < slotAndItem.length; i += 2) {
            out.put((Integer) slotAndItem[i], have((String) slotAndItem[i + 1]));
        }
        return out;
    }

    @Test
    void nothingToDoWhenItIsAllThere() {
        assertEquals(0, run(Map.of(0, of("mace")), inventory(0, "mace", 5, "dirt"), ALL_KEYS));
    }

    @Test
    void anItemFromTheInventoryTakesOnePress() {
        Map<Integer, Have> have = inventory(0, "netherite_sword", 20, "mace");
        assertEquals(new Press(20, 0), LayoutPlan.plan(Map.of(0, of("mace")), have, ALL_KEYS).getFirst());
        assertEquals(1, run(Map.of(0, of("mace")), have, ALL_KEYS));
        assertEquals(have("netherite_sword"), have.get(20)); // what was there goes where the mace came from
    }

    @Test
    void theOffhandIsFilledWithTheSwapKey() {
        Map<Integer, Have> have = inventory(LayoutPlan.OFFHAND, "totem_of_undying", 11, "shield");
        assertEquals(new Press(11, LayoutPlan.OFFHAND),
                LayoutPlan.plan(Map.of(LayoutPlan.OFFHAND, of("shield")), have, ALL_KEYS).getFirst());
    }

    @Test
    void twoInventorySlotsSwapOverAHotbarSlotThatEndsUpAsItWas() {
        Map<Integer, Have> have = inventory(8, "dirt", 10, "arrow", 11, "ender_pearl");
        Map<Integer, SavedStack> want = Map.of(10, of("ender_pearl"), 11, of("arrow"));
        assertEquals(3, run(want, have, ALL_KEYS));
        assertEquals(inventory(8, "dirt", 10, "ender_pearl", 11, "arrow"), have);
    }

    @Test
    void aCircleThroughTheHotbarTakesOnePressLessThanItHasSlots() {
        Map<Integer, Have> have = inventory(0, "mace", 1, "elytra", 15, "wind_charge", 16, "ender_pearl");
        Map<Integer, SavedStack> want = Map.of(0, of("wind_charge"),
                15, of("ender_pearl"), 16, of("elytra"), 1, of("mace"));
        assertEquals(3, run(want, have, ALL_KEYS));
    }

    @Test
    void theHotbarIsDoneBeforeTheRest() {
        Map<Integer, Have> have = inventory(3, "dirt", 10, "arrow", 11, "ender_pearl", 30, "mace");
        Map<Integer, SavedStack> want = Map.of(10, of("ender_pearl"), 11, of("arrow"), 3, of("mace"));
        assertEquals(new Press(30, 3), LayoutPlan.plan(want, have, ALL_KEYS).getFirst());
    }

    @Test
    void somethingMissingIsSkipped() {
        Map<Integer, Have> have = inventory(0, "netherite_sword", 20, "end_crystal");
        Map<Integer, SavedStack> want = Map.of(0, of("mace"), 1, of("end_crystal"));
        assertEquals(1, run(want, have, ALL_KEYS));
        assertEquals(have("netherite_sword"), have.get(0));
        assertEquals(have("end_crystal"), have.get(1));
    }

    @Test
    void theExactOneIsPreferredAndTheRightItemIsEnough() {
        SavedStack density = new SavedStack("minecraft:mace", "density 5");
        SavedStack burst = new SavedStack("minecraft:mace", "wind_burst 3");
        Map<Integer, Have> have = new HashMap<>(Map.of(0, new Have(burst, 1), 9, new Have(density, 1)));
        assertEquals(9, LayoutPlan.sources(Map.of(0, density), have).get(0));
        have.remove(9);
        assertEquals(0, LayoutPlan.sources(Map.of(0, density), have).get(0));
    }

    @Test
    void theHotbarGetsAStandInBeforeTheInventoryKeepsItsExactOne() {
        SavedStack best = new SavedStack("minecraft:netherite_sword", "sharpness 5"), spare = of("diamond_sword");
        Map<Integer, Integer> from = LayoutPlan.sources(Map.of(0, best, 20, spare), inventory(20, "diamond_sword"));
        assertEquals(Map.of(0, 20), from);
    }

    @Test
    void theBiggestStackComesToTheHotbar() {
        Map<Integer, Have> have = new HashMap<>(Map.of(12, new Have(of("end_crystal"), 3),
                13, new Have(of("end_crystal"), 64)));
        assertEquals(13, LayoutPlan.sources(Map.of(4, of("end_crystal")), have).get(4));
    }

    @Test
    void equalStacksStayWhereTheyAre() {
        Map<Integer, SavedStack> want = new HashMap<>();
        for (int i = 10; i < 18; i++) want.put(i, of("totem_of_undying"));
        Map<Integer, Have> have = inventory(10, "totem_of_undying", 12, "totem_of_undying", 17, "totem_of_undying");
        assertEquals(0, run(want, have, ALL_KEYS));
    }

    @Test
    void withoutAKeyASlotIsStillReachedByHoveringIt() {
        Map<Integer, Have> have = inventory(0, "dirt", 20, "mace", 7, "stone");
        assertEquals(3, run(Map.of(0, of("mace")), have, Set.of(7)));
        assertEquals(inventory(0, "mace", 20, "dirt", 7, "stone"), have);
        assertEquals(List.of(), LayoutPlan.plan(Map.of(1, of("mace")), have, Set.of()));
    }

    @Test
    void theOffhandKeepsItsTotemWhileThereIsAnother() {
        Map<Integer, Have> have = inventory(LayoutPlan.OFFHAND, "totem_of_undying", 30, "totem_of_undying");
        assertEquals(30, LayoutPlan.sources(Map.of(7, of("totem_of_undying")), have).get(7));
    }

    @Test
    void theOffhandIsNotLentForASwap() {
        Map<Integer, Have> have = inventory(10, "arrow", 11, "ender_pearl");
        for (int i = 0; i < 9; i++) have.put(i, have("stone"));
        for (Press p : LayoutPlan.plan(Map.of(10, of("ender_pearl"), 11, of("arrow")), have, ALL_KEYS)) {
            assertTrue(p.key() != LayoutPlan.OFFHAND, "through the offhand: " + p);
        }
    }

    @Test
    void anythingCanBeTurnedIntoAnythingAndNothingIsLost() {
        Random r = new Random(7);
        String[] items = {"mace", "elytra", "end_crystal", "obsidian", "golden_apple", "ender_pearl", "netherite_sword",
                "diamond_sword", "totem_of_undying", "shield", "respawn_anchor", "glowstone"};
        for (int round = 0; round < 400; round++) {
            Map<Integer, SavedStack> want = new HashMap<>();
            Map<Integer, Have> have = new HashMap<>();
            for (int s = 0; s <= LayoutPlan.OFFHAND; s = s == 35 ? LayoutPlan.OFFHAND : s + 1) {
                if (r.nextInt(4) > 0) want.put(s, of(items[r.nextInt(items.length)]));
                if (r.nextInt(4) > 0) have.put(s, new Have(of(items[r.nextInt(items.length)]), 1 + r.nextInt(64)));
            }
            Map<Have, Integer> before = count(have);
            int filled = LayoutPlan.sources(want, have).size();
            int presses = run(want, have, ALL_KEYS);
            assertEquals(before, count(have));
            assertEquals(filled, LayoutPlan.sources(want, have).size(), "as many places filled as foreseen");
            LayoutPlan.sources(want, have).forEach((to, from) -> assertEquals(to, from));
            assertTrue(presses <= 56, presses + " presses"); // 37 places, and a hub for every pair at the very worst
        }
    }

    private static final int FEET = 36, CHEST = 38, HEAD = 39;
    private static final String[] WORN = {"boots", "leggings", "chestplate", "helmet"};

    /** What the game lets into an armor place. */
    private static boolean fits(SavedStack stack, int place) {
        return stack.item().endsWith(WORN[place - FEET]) || place == CHEST && stack.equals(of("elytra"));
    }

    /** {@link #run}, with the game's refusal to put something in an armor place that isn't worn there. */
    private static int wear(Map<Integer, SavedStack> want, Map<Integer, Have> have, Set<Integer> keys) {
        Map<Integer, Have> at = new HashMap<>(have);
        for (Press p : LayoutPlan.plan(want, have, keys)) {
            at = LayoutPlan.after(at, p);
            for (int place = FEET; place <= HEAD; place++) {
                Have on = at.get(place);
                assertTrue(on == null || fits(on.stack(), place), on + " can't be worn: " + p);
            }
        }
        return run(want, have, keys);
    }

    @Test
    void theElytraAndTheChestplateTradePlacesInOnePress() {
        Map<Integer, Have> have = inventory(CHEST, "netherite_chestplate", 6, "elytra");
        assertEquals(1, wear(Map.of(CHEST, of("elytra"), 6, of("netherite_chestplate")), have, ALL_KEYS));
        assertEquals(inventory(CHEST, "elytra", 6, "netherite_chestplate"), have);
    }

    @Test
    void armorFromTheBackGoesOnByWayOfAHotbarSlotThatEndsUpAsItWas() {
        Map<Integer, Have> have = inventory(CHEST, "netherite_chestplate", 20, "elytra", 8, "dirt");
        for (int i = 0; i < 8; i++) have.put(i, have("stone"));
        assertEquals(3, wear(Map.of(CHEST, of("elytra")), have, ALL_KEYS));
        assertEquals(have("elytra"), have.get(CHEST));
        assertEquals(have("netherite_chestplate"), have.get(20));
        assertEquals(have("dirt"), have.get(8));
    }

    @Test
    void whatComesOffGoesStraightToItsHotbarSlot() {
        Map<Integer, Have> have = inventory(CHEST, "netherite_chestplate", 20, "elytra", 6, "mace", 0, "dirt");
        Map<Integer, SavedStack> want = Map.of(CHEST, of("elytra"), 6, of("netherite_chestplate"), 0, of("mace"));
        assertEquals(3, wear(want, have, ALL_KEYS)); // four places in one circle
        assertEquals(inventory(CHEST, "elytra", 6, "netherite_chestplate", 0, "mace", 20, "dirt"), have);
    }

    @Test
    void armorTheLayoutSaysNothingAboutStaysOn() {
        Map<Integer, Have> have = inventory(CHEST, "netherite_chestplate", 0, "mace");
        assertEquals(0, wear(Map.of(0, of("netherite_chestplate")), have, ALL_KEYS));
    }

    @Test
    void armorStaysOnWhenWhatShouldReplaceItIsGone() {
        Map<Integer, Have> have = inventory(CHEST, "netherite_chestplate", 0, "mace");
        assertEquals(0, wear(Map.of(CHEST, of("elytra"), 0, of("netherite_chestplate")), have, ALL_KEYS));
    }

    @Test
    void armorGoesOnWhereThereIsNone() {
        Map<Integer, Have> have = inventory(3, "diamond_helmet");
        assertEquals(1, wear(Map.of(HEAD, of("netherite_helmet")), have, ALL_KEYS));
        assertEquals(inventory(HEAD, "diamond_helmet"), have);
    }

    @Test
    void onlyWhatIsWornThereEverGoesInAnArmorPlace() {
        Random r = new Random(11);
        String[] items = {"mace", "elytra", "netherite_chestplate", "diamond_chestplate", "netherite_helmet",
                "diamond_helmet", "netherite_boots", "netherite_leggings", "totem_of_undying", "end_crystal"};
        for (int round = 0; round < 600; round++) {
            Map<Integer, SavedStack> want = new HashMap<>();
            Map<Integer, Have> have = new HashMap<>();
            for (int s = 0; s <= LayoutPlan.OFFHAND; s++) {
                SavedStack wanted = of(items[r.nextInt(items.length)]), there = of(items[r.nextInt(items.length)]);
                boolean worn = s >= FEET && s <= HEAD;
                if (r.nextInt(3) > 0 && (!worn || fits(wanted, s))) want.put(s, wanted);
                if (r.nextInt(3) > 0 && (!worn || fits(there, s))) have.put(s, new Have(there, 1));
            }
            Set<Integer> keys = new HashSet<>(ALL_KEYS);
            if (r.nextInt(3) == 0) keys.removeIf(k -> r.nextInt(3) > 0);
            if (keys.isEmpty()) keys.add(4);
            Map<Have, Integer> before = count(have);
            int filled = LayoutPlan.sources(want, have).size();
            wear(want, have, keys);
            assertEquals(before, count(have));
            assertEquals(filled, LayoutPlan.sources(want, have).size(), "as many places filled as foreseen");
        }
    }

    private static Map<Have, Integer> count(Map<Integer, Have> have) {
        Map<Have, Integer> out = new HashMap<>();
        for (Have h : new HashSet<>(have.values())) {
            out.put(h, (int) have.values().stream().filter(h::equals).count());
        }
        return out;
    }

    @Test
    void afterAPressTheTwoSlotsHaveSwapped() {
        Map<Integer, Have> then = LayoutPlan.after(inventory(0, "mace"), new Press(20, 0));
        assertNotNull(then.get(20));
        assertNull(then.get(0));
    }
}
