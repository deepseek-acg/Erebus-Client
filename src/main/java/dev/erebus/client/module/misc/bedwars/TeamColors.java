package dev.erebus.client.module.misc.bedwars;

import java.util.Locale;

/**
 * Team colours and bed colours by team name. BedWars servers name teams by colour, with a few usual aliases:
 * Aqua is also called Light Blue or Cyan, Green uses lime beds, and Silver or Grey is the gray team. An unknown name
 * gets a neutral colour and no bed colour, never a guessed team colour.
 */
public final class TeamColors {
    /** Colour used for a team whose name is not a known colour. */
    public static final int UNKNOWN = 0xFF9FB2CC;

    private TeamColors() {
    }

    /** The bright UI colour for a team name, or {@link #UNKNOWN}. */
    public static int of(String teamName) {
        String id = key(teamName);
        return switch (id) {
            case "red" -> 0xFFFF5563;
            case "blue" -> 0xFF5B8CFF;
            case "green", "lime" -> 0xFF4BD473;
            case "yellow" -> 0xFFF6C84C;
            case "aqua", "lightblue", "cyan" -> 0xFF3ED3E0;
            case "white" -> 0xFFE7EDF6;
            case "pink" -> 0xFFF786BA;
            case "gray", "grey", "silver" -> 0xFF9AA6BC;
            case "orange" -> 0xFFFF9A4D;
            case "purple" -> 0xFFB07DFF;
            case "magenta" -> 0xFFE06BE0;
            case "black" -> 0xFF6B7280;
            case "brown" -> 0xFFB07B57;
            case "lightgray" -> 0xFFB9C0CC;
            default -> UNKNOWN;
        };
    }

    /**
     * The dye name of the bed that matches a team, or null when the name is not a team colour. {@code "Aqua"} is
     * {@code "light_blue"}, {@code "Green"} is {@code "lime"}, {@code "Silver"} and {@code "Grey"} are {@code "gray"}.
     */
    public static String bedDye(String teamName) {
        String id = key(teamName);
        return switch (id) {
            case "red", "blue", "lime", "yellow", "pink", "gray", "orange", "purple", "magenta", "black", "brown",
                 "cyan", "white" -> id;
            case "green" -> "lime";
            case "aqua", "lightblue" -> "light_blue";
            case "grey", "silver" -> "gray";
            case "lightgray" -> "light_gray";
            default -> null;
        };
    }

    /** One letter for a badge: the first letter or digit of the name, upper case, or "?" when empty. */
    public static String initial(String name) {
        if (name != null) {
            for (int i = 0; i < name.length(); i++) {
                char c = name.charAt(i);
                if (Character.isLetterOrDigit(c)) return String.valueOf(Character.toUpperCase(c));
            }
        }
        return "?";
    }

    private static String key(String name) {
        if (name == null) return "";
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
