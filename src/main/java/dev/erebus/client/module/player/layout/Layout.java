package dev.erebus.client.module.player.layout;

import java.util.Map;
import java.util.stream.Collectors;

/** A saved inventory: what belongs in each place ({@link LayoutPlan}'s numbers). One without an entry is left alone. */
public record Layout(Map<Integer, SavedStack> stacks) {
    public static final Layout EMPTY = new Layout(Map.of());

    public Layout {
        stacks = Map.copyOf(stacks);
    }

    public boolean isEmpty() {
        return stacks.isEmpty();
    }

    /** Only the hotbar, the offhand and the armor of it. */
    public Layout hands() {
        return new Layout(stacks.entrySet().stream().filter(e -> !LayoutPlan.isBack(e.getKey()))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)));
    }

    /** It without what belongs in {@code place}. */
    public Layout without(int place) {
        return new Layout(stacks.entrySet().stream().filter(e -> e.getKey() != place)
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue)));
    }

    @Override
    public String toString() {
        return isEmpty() ? "(empty)" : stacks.size() == 1 ? "1 item saved" : stacks.size() + " items saved";
    }
}
