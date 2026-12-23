package dev.erebus.client.gui.dropdown;

import java.util.Arrays;

/** Where the dropdown menu puts panels that were never dragged, free of game state so it can be tested. */
final class DropLayout {
    private DropLayout() {
    }

    /** The column of each panel: one each while there are columns left, then under the shortest one. */
    static int[] columns(int[] heights, int count) {
        int[] column = new int[heights.length], bottom = new int[count];
        for (int i = 0; i < heights.length; i++) {
            int into = i;
            if (i >= count) {
                into = 0;
                for (int c = 1; c < count; c++) if (bottom[c] < bottom[into]) into = c;
            }
            column[i] = into;
            bottom[into] += heights[i];
        }
        return column;
    }

    /**
     * The heights of the panels in one column that is {@code room} tall. A panel that wants more than there is gets
     * what the ones below it can spare, each of which keeps at least {@code least} (or all it wants, if that is less).
     */
    static int[] heights(int[] wanted, int room, int gap, int least) {
        int[] out = new int[wanted.length];
        for (int i = 0; i < wanted.length; i++) {
            int below = Arrays.stream(wanted, i + 1, wanted.length).map(h -> Math.min(h, least) + gap).sum();
            out[i] = Math.min(wanted[i], Math.max(Math.min(wanted[i], least), room - below));
            room -= out[i] + gap;
        }
        return out;
    }
}
