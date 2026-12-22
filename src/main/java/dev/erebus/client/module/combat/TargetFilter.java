package dev.erebus.client.module.combat;

import dev.erebus.client.LegacyMode;
import dev.erebus.client.module.combat.teams.TeamMath;
import dev.erebus.client.module.combat.teams.Teams;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.TextSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Who a click may be for: the target settings of the side's own clicking module, Trigger Bot on the modern side and
 * Clicker on the legacy one. The modules that share these rules (Aim Lock, Auto P-Crit, Rod and others) ask the side
 * that is open ({@link #current()}), so a rule is never set on a page the open side doesn't show.
 */
final class TargetFilter {
    private static final Minecraft mc = Minecraft.getInstance();
    private static TargetFilter modern, legacy;

    final BoolSetting mobs;
    final TextSetting friends;
    final BoolSetting ignoreTeam;
    final BoolSetting ignoreInvisible;
    final BoolSetting ignoreBots;
    final BoolSetting ignoreCreative;

    /** The settings of one side's clicking module; that module adds them to its page. */
    TargetFilter(boolean legacySide) {
        mobs = new BoolSetting("Target mobs", "Also target hostile mobs.", false);
        friends = new TextSetting("Friends", "Player names to never click for, separated by commas.", "", 256).personal();
        ignoreTeam = new BoolSetting("Ignore teammates", "Skip teammates, as recognized under Teams on "
                + "the Client page: a shared leather dye, a matching trimmed set or a scoreboard team. Name colors are "
                + "ignored because servers often color names by rank.", true);
        ignoreInvisible = new BoolSetting("Ignore invisible", "Skip invisible players.", false);
        ignoreBots = new BoolSetting("Ignore bots", "Skip players not shown in the tab list, such as NPCs and bots.", true);
        ignoreCreative = new BoolSetting("Ignore creative", "Skip players in creative mode.", true);
        if (legacySide) legacy = this;
        else modern = this;
    }

    /** The rules of the side that is open, or null before its module exists. */
    static TargetFilter current() {
        return LegacyMode.active() ? legacy : modern;
    }

    /** Whether they are on the Friends list of either side: a friend is one on both. */
    static boolean friend(Player p) {
        return modern != null && Targets.named(modern.friends.get(), p)
                || legacy != null && Targets.named(legacy.friends.get(), p);
    }

    /** Whether these rules skip this opponent right now (no distance, no walls). */
    boolean skips(LivingEntity le) {
        return why(le) != null;
    }

    /** Why these rules skip this opponent, for the module list, or null when they don't. */
    String why(LivingEntity le) {
        if (le instanceof Player p) {
            if (friend(p)) return "friend";
            if (ignoreCreative.get() && p.isCreative()) return "creative";
            if (ignoreBots.get() && mc.getConnection() != null
                    && mc.getConnection().getPlayerInfo(p.getUUID()) == null) return "not in tab (bot?)";
            if (ignoreTeam.get()) {
                TeamMath.Reason team = Teams.reason(p);
                if (team != TeamMath.Reason.NONE) return "teammate (" + team.text + ")";
            }
        }
        return ignoreInvisible.get() && le.isInvisibleTo(mc.player) ? "invisible" : null;
    }
}
