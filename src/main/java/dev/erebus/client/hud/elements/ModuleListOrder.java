package dev.erebus.client.hud.elements;

import java.util.Comparator;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/**
 * The order of the module list's lines. By name alone it holds still: what a module shows next to it (its target, a
 * distance, a count) changes many times a second. By the whole line the list's edge steps in evenly, but a line moves
 * whenever that text gets longer or shorter. The player picks which (the list's Dynamic setting).
 */
final class ModuleListOrder {
    private ModuleListOrder() {
    }

    /** The widest first when {@code byWidth}, lines of the same width by the alphabet; else just by the alphabet. */
    static <T> Comparator<T> of(boolean byWidth, ToIntFunction<T> width, Function<T, String> name) {
        Comparator<T> alphabet = Comparator.comparing(name, String.CASE_INSENSITIVE_ORDER);
        return byWidth ? Comparator.comparingInt(width).reversed().thenComparing(alphabet) : alphabet;
    }
}
