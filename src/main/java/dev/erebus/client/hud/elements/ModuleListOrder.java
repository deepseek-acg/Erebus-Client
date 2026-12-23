package dev.erebus.client.hud.elements;

import java.util.Comparator;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/**
 * The order of the module list's lines. It only looks at the name: what a module shows next to it (its target, a
 * distance, a count) changes many times a second, and a list ordered by the whole line would shuffle every time.
 */
final class ModuleListOrder {
    private ModuleListOrder() {
    }

    /** Longest name first when {@code byWidth}, names of the same width by the alphabet; else just by the alphabet. */
    static <T> Comparator<T> of(boolean byWidth, ToIntFunction<T> nameWidth, Function<T, String> name) {
        Comparator<T> alphabet = Comparator.comparing(name, String.CASE_INSENSITIVE_ORDER);
        return byWidth ? Comparator.comparingInt(nameWidth).reversed().thenComparing(alphabet) : alphabet;
    }
}
