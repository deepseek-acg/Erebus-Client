package dev.erebus.client.module.player.layout;

import dev.erebus.client.module.player.layout.SavedStack.Match;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Works out how to get from the inventory you have to a saved one with the fewest key presses. It knows nothing of the
 * game: places are inventory indices (0-8 the hotbar, 9-35 the rest, 36-39 what you wear, {@link #OFFHAND}), and an
 * empty place has no entry.
 *
 * <p>The one move there is, is the game's own: with the cursor over a place, a hotbar key or the swap-hands key
 * swaps it with that hotbar slot or the offhand. So every move has a hotbar slot or the offhand at one end, which is
 * what the plan below is about.
 *
 * <p>An armor place only takes what is worn there, and a press that would put anything else in it does nothing. So
 * what goes on comes to a hotbar slot first, and is swapped on from there.
 */
public final class LayoutPlan {
    /** The offhand's inventory index. */
    public static final int OFFHAND = 40;

    private static final List<Integer> HANDS = List.of(OFFHAND, 0, 1, 2, 3, 4, 5, 6, 7, 8);
    private static final List<Integer> ARMOR = List.of(38, 39, 37, 36); // the chest first: the elytra or its armor
    private static final List<Integer> BACK = IntStream.range(9, 36).boxed().toList();
    /** Where a stack is looked for: the offhand last, as what is in it (a totem) is in use. */
    private static final List<Integer> SEARCHED = IntStream.concat(IntStream.range(0, 36), IntStream.of(OFFHAND))
            .boxed().toList();
    /** Every place, what you wear and the hands first. */
    private static final List<Integer> ALL = Stream.of(ARMOR, HANDS, BACK).flatMap(List::stream).toList();

    private LayoutPlan() {
    }

    /**
     * A stack you have.
     *
     * @param worth which of two equal ones is better to have at hand: how many there are, or how good the gear is
     */
    public record Have(SavedStack stack, int worth) {
    }

    /** A press of the key of hotbar slot {@code key} (or the offhand) with the cursor over place {@code over}. */
    public record Press(int over, int key) {
    }

    /** Whether this is the index of a place a layout can have something in. */
    public static boolean isPlace(int index) {
        return ALL.contains(index);
    }

    /** Whether it is a place for something you wear. */
    public static boolean isArmor(int place) {
        return ARMOR.contains(place);
    }

    /** Whether it is one of the 27 places behind the hotbar. */
    public static boolean isBack(int place) {
        return BACK.contains(place);
    }

    /**
     * Where the stack for each place comes from, for every place something was found for. What you wear comes off only
     * for something else to wear there: a layout that wants it elsewhere doesn't leave you without.
     */
    public static Map<Integer, Integer> sources(Map<Integer, SavedStack> want, Map<Integer, Have> have) {
        Map<Integer, Integer> from = new HashMap<>();
        Set<Integer> used = new HashSet<>();
        List<Integer> searched = new ArrayList<>(SEARCHED);
        // the hands before the rest: a stand-in there is worth more than the exact item in the back of the inventory
        for (List<Integer> places : List.of(ARMOR, HANDS, BACK)) {
            for (Match match : Match.values()) {
                // what is there already stays: that is a press saved
                for (int to : places) {
                    if (!from.containsKey(to) && !used.contains(to) && does(want.get(to), have.get(to), match)) {
                        from.put(to, to);
                        used.add(to);
                    }
                }
                for (int to : places) {
                    if (from.containsKey(to)) continue;
                    int best = -1;
                    for (int at : searched) {
                        if (used.contains(at) || !does(want.get(to), have.get(at), match)) continue;
                        if (best < 0 || have.get(at).worth > have.get(best).worth) best = at;
                    }
                    if (best < 0) continue;
                    from.put(to, best);
                    used.add(best);
                }
            }
            if (places == ARMOR) ARMOR.stream().filter(a -> !a.equals(from.getOrDefault(a, a))).forEach(searched::add);
        }
        return from;
    }

    private static boolean does(SavedStack wanted, Have there, Match match) {
        return wanted != null && there != null && wanted.match(there.stack) == match;
    }

    /**
     * Every press it takes, in order, the armor and the hands first: cut short, what you fight with is already there.
     *
     * @param keys the hotbar slots (and the offhand) whose key is bound, so that it can be pressed
     */
    public static List<Press> plan(Map<Integer, SavedStack> want, Map<Integer, Have> have, Set<Integer> keys) {
        List<Press> out = new ArrayList<>();
        if (keys.isEmpty()) return out;
        Map<Integer, Integer> from = moves(sources(want, have));
        for (int place : ARMOR) if (from.containsKey(place)) wear(place, from, have, keys, out);
        for (int start : ALL) {
            if (!from.containsKey(start)) continue;
            List<Integer> circle = new ArrayList<>();
            for (int at = start; circle.isEmpty() || at != start; at = from.get(at)) circle.add(at);
            from.keySet().removeAll(circle);
            if (circle.stream().noneMatch(p -> HANDS.contains(p) && keys.contains(p))) {
                // none of them has a key: one outside lends its place, and joins to have its own item back at the end
                int lender = lender(have, keys, circle);
                out.add(new Press(start, lender));
                circle.addFirst(lender);
            }
            finish(circle, keys, out);
        }
        return out;
    }

    /**
     * Puts on what belongs in an armor place, and takes that place out of its circle. From a hotbar slot with a key
     * that is one press; what is anywhere else comes to one first.
     */
    private static void wear(int place, Map<Integer, Integer> from, Map<Integer, Have> have, Set<Integer> keys,
                             List<Press> out) {
        int source = from.get(place);
        if (!HANDS.contains(source) || !keys.contains(source)) {
            List<Integer> circle = new ArrayList<>();
            for (int at = source; at != place; at = from.get(at)) circle.add(at);
            int hub = circle.stream().filter(p -> HANDS.contains(p) && keys.contains(p)).sorted().findFirst()
                    .orElseGet(() -> lender(have, keys, List.of()));
            press(new Press(source, hub), from, out);
            source = hub;
        }
        press(new Press(place, source), from, out);
    }

    /** Presses it, and has whatever was to come from either of the two places come from the other one. */
    private static void press(Press press, Map<Integer, Integer> from, List<Press> out) {
        out.add(press);
        from.putIfAbsent(press.key, press.key); // one outside the circle joins, to have its own item back at the end
        from.replaceAll((to, at) -> at == press.over ? press.key : at == press.key ? press.over : at);
        from.entrySet().removeIf(e -> e.getKey().equals(e.getValue()));
    }

    /** Presses a circle of which at least one place has a key until every place has what it takes from the next one. */
    private static void finish(List<Integer> circle, Set<Integer> keys, List<Press> out) {
        while (circle.size() > 1) {
            List<Integer> hubs = HANDS.stream().filter(h -> circle.contains(h) && keys.contains(h)).toList();
            int hub = hubs.getFirst();
            if (circle.size() == 2 || hubs.size() > 1) {
                // its own item straight into it, as the rest can still be finished without it
                int source = circle.get((circle.indexOf(hub) + 1) % circle.size());
                out.add(new Press(source, hub));
                circle.remove((Integer) hub);
            } else {
                // what it holds goes where that belongs, and it stays in the circle to the last press
                int home = before(circle, hub);
                out.add(new Press(home, hub));
                circle.remove((Integer) home);
            }
        }
    }

    /** The place that takes what {@code hub} holds: the one before it, as each place takes from the one after it. */
    private static int before(List<Integer> circle, int hub) {
        int i = circle.indexOf(hub);
        return circle.get(i == 0 ? circle.size() - 1 : i - 1);
    }

    /**
     * A place with a key to swap others over: an empty hotbar slot if there is one, else the one furthest from the
     * first, where the weapon usually is, and the offhand only for want of any.
     */
    private static int lender(Map<Integer, Have> have, Set<Integer> keys, List<Integer> circle) {
        List<Integer> free = Stream.of(8, 7, 6, 5, 4, 3, 2, 1, 0, OFFHAND)
                .filter(h -> keys.contains(h) && !circle.contains(h)).toList();
        return free.stream().filter(h -> h != OFFHAND && !have.containsKey(h)).findFirst().orElse(free.getFirst());
    }

    /**
     * The moves as closed circles: every place that changes, and where its new stack comes from. What is pushed out of
     * a place goes to the one that was emptied for it, which closes the circle and leaves everything else alone.
     */
    private static Map<Integer, Integer> moves(Map<Integer, Integer> sources) {
        Map<Integer, Integer> from = new HashMap<>(sources);
        from.entrySet().removeIf(e -> e.getKey().equals(e.getValue()));
        Map<Integer, Integer> to = new HashMap<>();
        from.forEach((place, source) -> to.put(source, place));
        for (int emptied : List.copyOf(to.keySet())) {
            if (from.containsKey(emptied)) continue;
            int end = emptied;
            while (to.containsKey(end)) end = to.get(end);
            from.put(emptied, end);
        }
        return from;
    }

    /** What you have once the press has gone out. */
    public static Map<Integer, Have> after(Map<Integer, Have> have, Press press) {
        Map<Integer, Have> then = new HashMap<>(have);
        Have over = then.remove(press.over), at = then.remove(press.key);
        if (at != null) then.put(press.over, at);
        if (over != null) then.put(press.key, over);
        return then;
    }
}
