package dev.erebus.client.theme;

/** Animated backdrops drawn behind the client's menus, colored from the theme. */
public enum MenuBackdrop {
    NONE("none", "None"),
    FLOW("flow", "Flow"),
    PULSE("pulse", "Pulse"),
    AURORA("aurora", "Aurora"),
    SPARKS("sparks", "Sparks"),
    GRID("grid", "Grid");

    public final String id;
    public final String label;

    MenuBackdrop(String id, String label) {
        this.id = id;
        this.label = label;
    }

    public static MenuBackdrop byId(String id) {
        for (MenuBackdrop b : values()) {
            if (b.id.equals(id)) return b;
        }
        return FLOW;
    }
}
