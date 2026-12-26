package dev.erebus.client.module.combat;

import dev.erebus.client.setting.TextSetting;
import net.minecraft.world.entity.player.Player;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Who your friends are, for every module at once. Several modules have a Friends (or Ignore names) list of their own on
 * their page, and each used to read only its own: a friend put on Trigger Bot's list was still hit by Silent Aura and
 * blown up by Crystal Aura. Every such list is registered here ({@link #list}), and a name on any of them is a friend
 * everywhere.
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

    /** Whether this player is on any module's Friends or Ignore names list. */
    public static boolean is(Player p) {
        if (p == null) return false;
        String name = p.getGameProfile().name().toLowerCase(Locale.ROOT);
        for (TextSetting names : LISTS) {
            if (Targets.names(names.get()).contains(name)) return true;
        }
        return false;
    }
}
