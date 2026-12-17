package dev.erebus.client.map;

import org.slf4j.LoggerFactory;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The elytra flight plan drawn on the full map: a goal to fly to, a path to follow, or two corners of an area to
 * sweep. Kept per server and dimension next to the map tiles (elytra.txt), so each world has its own.
 *
 * <p>The map screen edits it (its Route tab and right-click menu); Elytra Fly reads it. A point's y is the ground
 * height the map knows there, not the height to fly at: the module adds its own clearance.
 */
public final class ElytraPlan {
    /** What a click on the map adds while a tool is picked. */
    public enum Tool {
        GOAL("Goal"), PATH("Path"), AREA("Area");

        public final String label;

        Tool(String label) {
            this.label = label;
        }
    }

    /** One point of the plan, in world coordinates. */
    public record Point(double x, double y, double z) {
    }

    public static final int PATH_COLOR = 0xFF7CE7FF;
    public static final int GOAL_COLOR = 0xFFFFD24A;
    public static final int AREA_COLOR = 0xFFB98CFF;

    private static final List<Point> PATH = new ArrayList<>();
    private static final List<Point> AREA = new ArrayList<>(2);
    private static Point goal;
    /** The map's current drawing tool; a view preference, not saved. */
    private static Tool tool = Tool.GOAL;
    private static int revision;
    private static File loadedFrom;

    private ElytraPlan() {
    }

    /** The goal, or null. */
    public static Point goal() {
        sync();
        return goal;
    }

    /** The path, in the order it was drawn. */
    public static List<Point> path() {
        sync();
        return Collections.unmodifiableList(new ArrayList<>(PATH));
    }

    /** The two corners of the area, or fewer while it is still being marked. */
    public static List<Point> area() {
        sync();
        return Collections.unmodifiableList(new ArrayList<>(AREA));
    }

    /** What a click on the map adds. */
    public static Tool tool() {
        return tool;
    }

    public static void setTool(Tool t) {
        tool = t == null ? Tool.GOAL : t;
    }

    /** Bumped on every change (and when another server's or dimension's plan is loaded), so views can notice. */
    public static int revision() {
        return revision;
    }

    public static void setGoal(Point p) {
        if (!usable(p)) return;
        sync();
        goal = p;
        changed();
    }

    public static void clearGoal() {
        sync();
        if (goal == null) return;
        goal = null;
        changed();
    }

    public static void addPathPoint(Point p) {
        if (!usable(p)) return;
        sync();
        PATH.add(p);
        changed();
    }

    public static void removePathPoint(int index) {
        sync();
        if (index >= 0 && index < PATH.size()) {
            PATH.remove(index);
            changed();
        }
    }

    /**
     * Marks an area corner: the first click sets the first corner, the second the other one, and a click once both
     * are set starts a new area (so a third click doesn't move a corner you already chose).
     */
    public static void addAreaCorner(Point p) {
        if (!usable(p)) return;
        sync();
        if (AREA.size() >= 2) AREA.clear();
        AREA.add(p);
        changed();
    }

    /** A point from a file that was hand-edited or cut short must not reach the flight. */
    private static boolean usable(Point p) {
        return p != null && Double.isFinite(p.x()) && Double.isFinite(p.y()) && Double.isFinite(p.z());
    }

    public static void clearArea() {
        sync();
        if (AREA.isEmpty()) return;
        AREA.clear();
        changed();
    }

    public static void clearAll() {
        sync();
        goal = null;
        PATH.clear();
        AREA.clear();
        changed();
    }

    private static void changed() {
        revision++;
        save();
    }

    /** Reloads when the map's folder (server and dimension) changes; an unrecorded world has an empty plan. */
    private static void sync() {
        File dir = MapStore.ready() ? MapStore.folder() : null;
        if (dir == null) {
            if (loadedFrom != null) {
                PATH.clear();
                AREA.clear();
                goal = null;
                revision++;
            }
            loadedFrom = null;
            return;
        }
        if (dir.equals(loadedFrom)) return;
        loadedFrom = dir;
        PATH.clear();
        AREA.clear();
        goal = null;
        revision++;
        File f = new File(dir, "elytra.txt");
        if (!f.exists()) return;
        try {
            for (String line : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
                try {
                    String[] p = line.split("\\|", 4);
                    if (p.length < 4) continue;
                    Point at = new Point(Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]));
                    if (!usable(at)) continue;
                    switch (p[0]) {
                        case "goal" -> goal = at;
                        case "point" -> PATH.add(at);
                        case "area" -> {
                            if (AREA.size() < 2) AREA.add(at);
                        }
                        default -> {
                        }
                    }
                } catch (RuntimeException ignored) {
                    // a hand-edited or cut-short line: drop that point, keep the rest of the plan
                }
            }
        } catch (Exception e) {
            LoggerFactory.getLogger("Erebus").warn("Couldn't read the elytra plan", e);
        }
    }

    private static void save() {
        if (loadedFrom == null) return;
        StringBuilder sb = new StringBuilder();
        if (goal != null) sb.append("goal|").append(fmt(goal)).append('\n');
        for (Point p : PATH) sb.append("point|").append(fmt(p)).append('\n');
        for (Point p : AREA) sb.append("area|").append(fmt(p)).append('\n');
        try {
            loadedFrom.mkdirs();
            Files.writeString(new File(loadedFrom, "elytra.txt").toPath(), sb.toString(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            LoggerFactory.getLogger("Erebus").warn("Couldn't save the elytra plan", e);
        }
    }

    private static String fmt(Point p) {
        return p.x() + "|" + p.y() + "|" + p.z();
    }
}
