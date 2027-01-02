package dev.erebus.client.gui;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * How the player arranged the menus, saved in menu.json: the favorite modules, and which of the dropdown menu's panels
 * are open, where they were dragged and which are folded. Panels of the other menus have the menu's name and a colon
 * before their id. Modules are kept by {@link dev.erebus.client.module.Module#name}.
 */
public final class MenuState {
    /** Where a dropdown panel was dragged, in the menu's own units. */
    public record Spot(int x, int y) {
    }

    private static final Set<String> FAVORITES = new LinkedHashSet<>();
    private static final Map<String, Spot> SPOTS = new HashMap<>();
    /** Folded panels and groups, by id. */
    private static final Set<String> FOLDED = new LinkedHashSet<>();
    /** The dropdown menu's open panels, in the order they were opened. A new menu starts with the first category. */
    private static final Set<String> OPEN = new LinkedHashSet<>(Set.of("combat"));
    /** Whether the player has picked a menu, so they aren't asked to. */
    private static boolean picked;

    private MenuState() {
    }

    public static boolean favorite(String module) {
        return FAVORITES.contains(module);
    }

    public static void toggleFavorite(String module) {
        if (!FAVORITES.remove(module)) FAVORITES.add(module);
    }

    /** Where the panel was dragged, or null while it is still in its own place. */
    public static Spot spot(String panel) {
        return SPOTS.get(panel);
    }

    public static void spot(String panel, int x, int y) {
        SPOTS.put(panel, new Spot(x, y));
    }

    public static boolean moved() {
        return SPOTS.keySet().stream().anyMatch(id -> id.indexOf(':') < 0);
    }

    /** Puts every dropdown panel back in its own place. */
    public static void tidy() {
        SPOTS.keySet().removeIf(id -> id.indexOf(':') < 0);
    }

    /** Whether a panel of this menu was dragged. */
    public static boolean moved(String menu) {
        return SPOTS.keySet().stream().anyMatch(id -> id.startsWith(menu + ":"));
    }

    /** Puts every panel of this menu back in its own place. */
    public static void tidy(String menu) {
        SPOTS.keySet().removeIf(id -> id.startsWith(menu + ":"));
    }

    public static boolean picked() {
        return picked;
    }

    /** The player picked a menu. */
    public static void pick() {
        picked = true;
    }

    public static boolean folded(String id) {
        return FOLDED.contains(id);
    }

    public static void toggleFolded(String id) {
        if (!FOLDED.remove(id)) FOLDED.add(id);
    }

    /** The open panels, the one opened last at the end. */
    public static List<String> open() {
        return List.copyOf(OPEN);
    }

    public static void toggleOpen(String panel) {
        if (!OPEN.remove(panel)) OPEN.add(panel);
    }

    public static JsonObject save() {
        JsonObject o = new JsonObject();
        o.add("favorites", array(FAVORITES));
        o.add("folded", array(FOLDED));
        o.add("open", array(OPEN));
        JsonObject panels = new JsonObject();
        SPOTS.forEach((id, s) -> {
            JsonObject p = new JsonObject();
            p.addProperty("x", s.x());
            p.addProperty("y", s.y());
            panels.add(id, p);
        });
        o.add("panels", panels);
        o.addProperty("picked", picked);
        return o;
    }

    /**
     * Reads what {@link #save} wrote, leaving out whatever a hand-edited file got wrong. {@code current} gives the name
     * a module goes by now, for one that was starred under an older name.
     */
    public static void load(JsonObject o, UnaryOperator<String> current) {
        FAVORITES.clear();
        FOLDED.clear();
        SPOTS.clear();
        Set<String> starred = new LinkedHashSet<>();
        strings(o.get("favorites"), starred);
        for (String name : starred) FAVORITES.add(current.apply(name));
        strings(o.get("folded"), FOLDED);
        OPEN.clear();
        if (o.has("open")) strings(o.get("open"), OPEN);
        else OPEN.add("combat"); // saved before panels could be closed
        picked = o.get("picked") instanceof JsonPrimitive p && p.isBoolean() && p.getAsBoolean();
        if (!(o.get("panels") instanceof JsonObject panels)) return;
        for (Map.Entry<String, JsonElement> e : panels.entrySet()) {
            if (e.getValue() instanceof JsonObject p && number(p.get("x")) && number(p.get("y"))) {
                SPOTS.put(e.getKey(), new Spot(p.get("x").getAsInt(), p.get("y").getAsInt()));
            }
        }
    }

    private static JsonArray array(Set<String> values) {
        JsonArray a = new JsonArray();
        values.forEach(a::add);
        return a;
    }

    private static void strings(JsonElement from, Set<String> into) {
        if (!(from instanceof JsonArray a)) return;
        for (JsonElement e : a) if (e.isJsonPrimitive()) into.add(e.getAsString());
    }

    private static boolean number(JsonElement e) {
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber();
    }
}
