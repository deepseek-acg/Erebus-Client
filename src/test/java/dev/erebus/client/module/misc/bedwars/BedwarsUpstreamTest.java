package dev.erebus.client.module.misc.bedwars;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.erebus.client.module.misc.bedwars.BedwarsTexts.Event;
import dev.erebus.client.module.misc.bedwars.BedwarsTexts.Status;
import dev.erebus.client.util.Sidebar;
import java.util.List;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.FixedFormat;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.ScoreAccess;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import org.junit.jupiter.api.Test;

/**
 * BedWars1058's own default lines ({@code language/English.java}), filled in as the plugin does and with the colour
 * codes in them. The names hold characters that mean something in a pattern: Bedrock players joining through Geyser
 * have a dot or a star in front, and a server may let anything through.
 */
class BedwarsUpstreamTest {
    private static final String ODD = "*S.t(e)v+e$1";
    private static final String DOT = ".Alex[2]";
    private static final Set<String> KNOWN = Set.of(ODD, DOT, "Sam", "Sam2");
    private static final String FINAL = " &b&lFINAL KILL!";

    /** The event a template gives, the same whether its colours arrive as codes in the text or as styles. */
    private static Event chat(String template) {
        String codes = template.replace('&', '\u00a7');
        Event e = BedwarsTexts.chat(codes, KNOWN);
        assertEquals(e, BedwarsTexts.chat(codes.replaceAll("\u00a7.", ""), KNOWN), template);
        return e;
    }

    private static void broken(String template, String team, String by) {
        assertEquals(new Event.BedBroken(team, by), chat(template), template);
    }

    /** Both forms of a death line: the regular one and the one that ends a player's match. */
    private static void death(String template, String victim, String killer, String cause) {
        assertEquals(new Event.Kill(victim, killer, cause, false), chat(template), template);
        assertEquals(new Event.Kill(victim, killer, cause, true), chat(template + FINAL), template + FINAL);
    }

    @Test
    void defaultBedLinesAreRead() {
        for (String name : KNOWN) {
            broken("\n&f&lBED DESTRUCTION > &cRed Bed &7was deep fried by &9" + name + "&7!\n", "Red", name);
            broken("&f&lBED DESTRUCTION > &7Your bed was iced by &9" + name + "&7!", null, name);
        }
        // the wording is the server owner's to change, a phrase with "by" in it too
        broken("&cRed Bed &7was hit by a train, driven by &9Sam2&7!", "Red", "Sam2");
        broken("&cRed Bed &7was iced by &6[VIP] &9" + ODD + "&7!", "Red", ODD);
        // someone the tab list does not show still broke it
        broken("&cRed Bed &7was iced by &9Gone&7!", "Red", "Gone");
        assertNull(chat("&cRed Bed &7is no more"));
        assertNull(chat("&c&lAll beds have been destroyed!"));
    }

    @Test
    void defaultDeathLinesAreRead() {
        String who = "&c" + ODD + " &7";
        death(who + "fell into the void.", ODD, null, "void");
        death(who + "was knocked into the void by &9" + DOT + "&7.", ODD, DOT, "knock");
        death(who + "disconnected while fighting with &9" + DOT + "&7.", ODD, DOT, "disconnected");
        death(who + "was pushed by &9" + DOT + "&7.", ODD, DOT, "pushed");
        death(who + "was hit off by a love bomb from &9" + DOT + "&7.", ODD, DOT, "love bomb");
        death(who + "was hit off by a bomb.", ODD, null, "bomb");
        death(who + "was killed by &9" + DOT + "&7.", ODD, DOT, "killed");
        death(who + "died.", ODD, null, "died");
        death(who + "was shoot by &9" + DOT + "&7!", ODD, DOT, "shot");
        death(who + "was killed by &9Blue's &7BedBug!", ODD, "Blue's BedBug", "bedbug");
        death(who + "was killed by &9Blue's &7Iron Golem!", ODD, "Blue's Iron Golem", "golem");
        death("&cSam2 &7disconnected while fighting with &9Sam&7.", "Sam2", "Sam", "disconnected");
    }

    @Test
    void otherDefaultLinesAreRead() {
        assertEquals(new Event.TeamOut("Red"), chat("\n&f&lTEAM ELIMINATED > &cRed Team &chas been eliminated!\n"));
        assertEquals(new Event.Upgrade(ODD, "Reinforced Armor II"),
                chat("&a" + ODD + " purchased &6Reinforced Armor II"));
        assertEquals(new Event.GeneratorTier("Diamond", 2),
                chat("&b&lDiamond Generators &ehave been upgraded to Tier &cII"));
        assertEquals(new Event.Trap("Alarm trap", DOT, "Red"),
                chat("&c&lAlarm trap set off by &7&l" + DOT + " &c&lfrom &c&lRed &c&lteam!"));
        assertEquals(new Event.Trap("It's a trap!", null, null), chat("&c&lIt's a trap! was set off!"));
    }

    @Test
    void aPlayerNamedLikeATeamHidesNoLine() {
        Set<String> known = Set.of("Red", "Sam");
        assertEquals(new Event.BedBroken("Red", "Sam"),
                BedwarsTexts.chat("\u00a7cRed Bed \u00a77was iced by \u00a79Sam\u00a77!", known));
        assertEquals(new Event.TeamOut("Red"),
                BedwarsTexts.chat("\u00a7cRed Team \u00a7chas been eliminated!", known));
        assertEquals(new Event.Kill("Sam", "Red's BedBug", "bedbug", false),
                BedwarsTexts.chat("\u00a7cSam \u00a77was killed by \u00a7cRed's \u00a77BedBug!", known));
        assertNull(BedwarsTexts.chat("Sam: red team has been eliminated", known));
    }

    @Test
    void whatPlayersTypeIsNoEvent() {
        // the plugin sends player chat as system messages, in these formats
        String[] formats = {"&7[1] &7" + ODD + ": ", "&7[1] &6[SHOUT] &c[Red] &7Sam&f: ", "&f&c[Red]&7 Sam ",
                "&7Sam &8» &f"};
        String[] typed = {"I bought a bow", "red team has been eliminated", "Sam2 died", "he died",
                "Sam2 was killed by lag", "the trap was triggered by Sam2", "I got triggered by lag",
                "Sam2 purchased Wool", "he disconnected while fighting with me", "gg FINAL KILL!"};
        for (String format : formats) {
            for (String text : typed) {
                assertNull(chat(format + text), format + text);
            }
        }
        assertNull(chat("&7Sam&f: bed was gone by now"));
        // the same words about somebody nobody knows
        assertNull(chat("&cStranger &7died."));
        assertNull(chat("&aStranger purchased &6Wool"));
    }

    /** The plugin writes display names, where a rank plugin puts its tags; the codes around them are its own. */
    @Test
    void aRankAroundANameIsReadOver() {
        String[] ranked = {"&6[VIP] &f%s", "%s &6[VIP]", "&6[VIP] &f%s &d(Bee)", "&b[MVP&c++&b] %s", "[Head Admin]%s",
                "{Owner} [VIP] %s", "&8[&6\u2726&8] %s"};
        for (String name : KNOWN) {
            for (String form : ranked) {
                String shown = form.formatted(name);
                String other = name.equals("Sam") ? DOT : "Sam";
                death("&c" + shown + " &7was killed by &9" + other + "&7.", name, other, "killed");
                death("&c" + other + " &7was killed by &9" + shown + "&7.", other, name, "killed");
                death("&c" + shown + " &7was knocked into the void by &9" + form.formatted(other) + "&7.", name, other,
                        "knock");
                death("&c" + shown + " &7fell into the void.", name, null, "void");
                assertEquals(new Event.Upgrade(name, "Wool"), chat("&a" + shown + " &epurchased &6Wool"), shown);
                assertEquals(new Event.Pickup(name, "2 Diamonds"), chat(shown + " picked up 2 Diamonds"), shown);
            }
        }
    }

    /** The plugin's four chat formats (English.java) around whole event lines, the sender known or nicknamed. */
    @Test
    void theChatFormatsGiveNoEvent() {
        String[] formats = {"%s&7%s%s: ", // lobby and waiting
                "%s&6[SHOUT] &c[RED] &7%s&f%s: ", "%s&f&c[RED]&7 %s%s ", "%s&7[SPECTATOR] %s%s: "};
        String[] typed = {"died.", "Sam died.", "Sam died. FINAL KILL!", "[VIP] Sam2 was killed by " + DOT + ".",
                "fell into the void.", "was killed by Sam2.", "purchased Wool", "Sam purchased Wool", "found a bow"};
        for (String format : formats) {
            for (String level : new String[]{"&7[1\u2729] ", "&7[1] ", "&7[1\u2729] &6[VIP] "}) {
                for (String sender : new String[]{"Sam", ODD, "Nick"}) {
                    for (String suffix : new String[]{"", " &d[Bee]"}) {
                        for (String text : typed) {
                            String line = format.formatted(level, sender, suffix) + text;
                            assertNull(chat(line), line);
                        }
                    }
                }
            }
        }
        // levels off: the team or channel tag still tells
        assertNull(chat("&f&c[RED]&7 Sam died."));
        assertNull(chat("&f[LIGHT BLUE] Sam purchased Wool"));
        assertNull(chat("&7[SPECTATOR] Sam died."));
    }

    @Test
    void aNameAmongOtherTextIsNoEvent() {
        for (String line : new String[]{"[1] [RED] Sam died. FINAL KILL!", "[RED] Sam: Sam2 died.", "Sam > Sam2 died.",
                "Nick > Sam died.", "[VIP] Nick: Sam died.", "Sam he died.", "Nick Sam died.", "<Sam> died.",
                "<Nick> Sam died.", "[Sam] died.", "[Sam2] Sam died.", "[VIP Sam died.", "[VIP] \u00bb Sam died.",
                "[] Sam died.", "[VIP]: Sam purchased Wool"}) {
            assertNull(chat(line), line);
        }
    }

    /** Teams with names of the server's own are known from the sidebar. */
    @Test
    void aTeamOfTheSidebarIsNoRank() {
        assertNull(BedwarsTexts.chat("[ROT] Sam died.", KNOWN, Set.of("Rot")));
        assertEquals(new Event.Kill("Sam", null, "died", false),
                BedwarsTexts.chat("[VIP] Sam died.", KNOWN, Set.of("Rot")));
    }

    /** Up to 1.20.2 the plugin puts a team's status in the line, from 1.20.3 on in place of the line's score. */
    @Test
    void theSidebarIsReadWholeWhenItsTextIsInTeams() {
        sidebar(false);
        sidebar(true);
    }

    private static void sidebar(boolean statusAsScore) {
        Scoreboard board = new Scoreboard();
        Objective o = board.addObjective("bw", ObjectiveCriteria.DUMMY, Component.literal("BED WARS"),
                ObjectiveCriteria.RenderType.INTEGER, false, null);
        board.setDisplayObjective(DisplaySlot.SIDEBAR, o);
        String[][] lines = {{"\u00a7fDiamond II in \u00a7a04:59", ""},
                {"\u00a7cR\u00a7f Red\u00a7f: ", "\u00a7a\u00a7l\u2713"},
                {"\u00a79B\u00a7f Blue\u00a7f: ", "\u00a7a2\u00a77 YOU"},
                {"\u00a7aG\u00a7f Green\u00a7f: ", "\u00a7c\u00a7l\u2718"}};
        for (int i = 0; i < lines.length; i++) {
            String entry = "\u00a7" + i;
            ScoreAccess score = board.getOrCreatePlayerScore(ScoreHolder.forNameOnly(entry), o);
            score.set(10 - i);
            PlayerTeam team = board.addPlayerTeam("line" + i);
            team.setPlayerPrefix(Component.literal(lines[i][0]));
            Component status = Component.literal(lines[i][1]);
            if (statusAsScore) score.numberFormatOverride(new FixedFormat(status));
            else team.setPlayerSuffix(status);
            board.addPlayerToTeam(entry, team);
        }
        IntelModel m = new IntelModel();
        for (String line : Sidebar.lines(board)) {
            m.apply(BedwarsTexts.teamLine(line), 1000);
            if (BedwarsTexts.nextEvent(line) != null) m.setNextEvent(BedwarsTexts.nextEvent(line), 1000);
        }
        assertEquals(299, m.nextEvent.value().seconds());
        assertEquals(List.of("Blue", "Red", "Green"), m.teams().stream().map(t -> t.name).toList());
        assertEquals("Blue", m.yourTeam().name);
        assertEquals(2, m.team("Blue").playersLeft);
        assertTrue(m.team("Red").bedAlive());
        assertEquals(Status.OUT, m.team("Green").bed.value());
        assertFalse(m.team("Green").yours);
    }

    @Test
    void defaultHologramIsRead() {
        BedwarsTexts.Hologram h = BedwarsTexts.hologram(List.of("\u00a7eTier \u00a7cII", "\u00a7b\u00a7lDiamond",
                "\u00a7eSpawns in \u00a7c12 \u00a7eseconds"));
        assertEquals(new BedwarsTexts.Hologram("Diamond", 2, 12),
                assertInstanceOf(BedwarsTexts.Hologram.class, h));
    }
}
