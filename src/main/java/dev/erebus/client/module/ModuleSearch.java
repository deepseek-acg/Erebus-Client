package dev.erebus.client.module;

import java.util.Locale;

/** How well a module fits what was typed in a search box, free of game state so it can be tested. */
public final class ModuleSearch {
    private ModuleSearch() {
    }

    /**
     * The module's place in the results, lower first, or -1 when it doesn't fit: its name, then its initials ("ca" for
     * Crystal Aura), then a name it used to have, then its group and category, then its description.
     */
    static int rank(String name, String[] former, String group, String category, String description, String query) {
        String q = low(query).trim(), n = low(name);
        if (n.startsWith(q)) return 0;
        if (initials(n).equals(q)) return 1;
        if (n.contains(" " + q)) return 2;
        if (!q.isEmpty() && initials(n).startsWith(q)) return 3;
        if (n.contains(q) || compact(n).contains(compact(q)) && !compact(q).isEmpty()) return 4;
        for (String f : former) if (low(f).contains(q)) return 5;
        if (group != null && low(group).contains(q) || low(category).contains(q)) return 6;
        // only from the start of a word: a letter or two is in the middle of some word of nearly every description
        return (" " + low(description)).contains(" " + q) ? 7 : -1;
    }

    static int rank(Module m, String query) {
        ModuleGroup g = m.listGroup();
        return rank(m.label(), m.formerNames(), g == null ? null : g.label, m.category.label, m.description, query);
    }

    /** Whether the module fits what was typed at all. */
    public static boolean matches(Module m, String query) {
        return rank(m, query) >= 0;
    }

    private static String low(String s) {
        return s.toLowerCase(Locale.ROOT);
    }

    private static String compact(String s) {
        return s.replaceAll("[^a-z0-9]", "");
    }

    private static String initials(String name) {
        StringBuilder b = new StringBuilder();
        for (String word : name.split("[^a-z0-9]+")) if (!word.isEmpty()) b.append(word.charAt(0));
        return b.toString();
    }
}
