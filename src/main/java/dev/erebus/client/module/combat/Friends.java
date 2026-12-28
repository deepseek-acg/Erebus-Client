package dev.erebus.client.module.combat;

import dev.erebus.client.setting.TextSetting;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Who your friends are, for every module at once. Several modules have a Friends (or Ignore names) list of their own on
 * their page, and each used to read only its own: a friend put on Trigger Bot's list was still hit by Silent Aura and
 * blown up by Crystal Aura. Every such list is registered here ({@link #list}), as is the client's own one, and a name
 * on any of them is a friend everywhere.
 */
public final class Friends {
    private static final List<TextSetting> LISTS = new CopyOnWriteArrayList<>();

    private Friends() {
    }

    /** Registers a module's list of names, and returns it for the module to add to its page. */
    public static TextSetting list(TextSetting names) {
        LISTS.add(names);
        return names;
    }

    /** Every friend once, as the names were typed, in the order of the lists they are on. */
    public static List<String> all() {
        Map<String, String> found = new LinkedHashMap<>();
        for (TextSetting names : LISTS) for (String n : split(names)) found.putIfAbsent(n.toLowerCase(Locale.ROOT), n);
        return List.copyOf(found.values());
    }

    /** Puts a name (or several, separated by commas) on {@code own}; false when there is nothing new to add. */
    public static boolean add(TextSetting own, String typed) {
        List<String> names = new ArrayList<>(split(own));
        boolean added = false;
        for (String name : typed.split(",")) {
            String n = name.trim();
            if (n.isEmpty() || all().stream().anyMatch(n::equalsIgnoreCase)) continue;
            if (names.stream().anyMatch(n::equalsIgnoreCase)) continue;
            names.add(n);
            if (String.join(", ", names).length() > own.maxLength) break; // a cut-off name would be someone else's
            own.set(String.join(", ", names));
            added = true;
        }
        return added;
    }

    /** Takes a name off every list it is on: one left on a single module's would still be a friend everywhere. */
    public static void remove(String name) {
        for (TextSetting list : LISTS) {
            List<String> names = split(list);
            if (names.stream().noneMatch(name::equalsIgnoreCase)) continue;
            list.set(String.join(", ", names.stream().filter(n -> !n.equalsIgnoreCase(name)).toList()));
        }
    }

    private static List<String> split(TextSetting names) {
        return Arrays.stream(names.get().split(",")).map(String::trim).filter(n -> !n.isEmpty()).toList();
    }

    /** Whether this player is on any Friends or Ignore names list. */
    public static boolean is(Player p) {
        if (p == null) return false;
        String name = p.getGameProfile().name().toLowerCase(Locale.ROOT);
        for (TextSetting names : LISTS) {
            if (Targets.names(names.get()).contains(name)) return true;
        }
        return false;
    }
}
