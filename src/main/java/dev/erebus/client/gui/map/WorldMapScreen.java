package dev.erebus.client.gui.map;

import com.mojang.blaze3d.platform.InputConstants;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.Erebus;
import dev.erebus.client.gui.Touch;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.UiScreen;
import dev.erebus.client.gui.widget.Button;
import dev.erebus.client.gui.widget.ContextMenu;
import dev.erebus.client.gui.widget.Drawable;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.gui.widget.TextBlock;
import dev.erebus.client.gui.widget.TextField;
import dev.erebus.client.gui.widget.Widget;
import dev.erebus.client.map.ElytraPlan;
import dev.erebus.client.map.MapRenderer;
import dev.erebus.client.map.MapStore;
import dev.erebus.client.map.Waypoints;
import dev.erebus.client.module.basefinding.BaseFinds;
import dev.erebus.client.module.movement.ElytraFly;
import dev.erebus.client.module.movement.elytra.AreaSweep;
import dev.erebus.client.module.movement.elytra.Route;
import dev.erebus.client.module.world.MapModule;
import dev.erebus.client.notify.Notifications;
import dev.erebus.client.render.Render2D;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.util.Anim;
import dev.erebus.client.util.Colors;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The full-screen map. Drag to move, scroll to zoom (towards the cursor), right-click for actions, Space to jump
 * back to you. The sidebar lists everything found (bases, stashes, structures), your waypoints and the elytra route,
 * which is drawn here and flown by Elytra Fly.
 */
public final class WorldMapScreen extends UiScreen {
    private static final int TOP = 26;
    private static final int BOTTOM = 16;
    private static final int SIDE_MAX = 186;
    private static final double MIN_SCALE = 1 / 8192.0;
    private static final double MAX_SCALE = 12;

    private static double savedScale = 1;
    private static boolean sidebarOpen = true;
    private static boolean sidebarChosen;
    private static int tab;
    private static boolean grid;
    /** Whether a click on the map adds to the elytra plan (the Draw chip in the top bar). */
    private static boolean routeDraw;
    /** The lane preview for the area, rebuilt only when the area or the lane spacing changes. */
    private Route lanePreview;
    private ElytraPlan.Point laneA, laneB;
    private double laneSpacing = -1;
    private boolean laneAlongX;

    private final Screen parent;
    private final MapRenderer.Layers layers;
    private final List<MapRenderer.Drawn> drawn = new ArrayList<>();
    private final Anim zoom;
    private final Anim travel = new Anim(1f, 12f);
    private double cx;
    private double cz;
    private double fromX, fromZ, toX, toZ;
    private boolean follow = true;
    private double anchorSx = Double.NaN, anchorSy, anchorWx, anchorWz;
    private boolean dragging;
    private double lastX, lastY;
    private MapRenderer.Drawn hover;
    private int listSignature;
    private long lastListBuild;
    /** Closes the map on the next frame: a route button started the flight and the map is in the way. */
    private boolean closeAfterRender;
    private final long openedAt = System.currentTimeMillis();

    public WorldMapScreen(Screen parent) {
        super(Component.literal("Map"));
        this.parent = parent;
        MapModule m = MapModule.get();
        layers = m != null ? m.layers() : new MapRenderer.Layers();
        layers.chunkGrid = grid;
        zoom = new Anim((float) Math.log(savedScale), 16f);
        if (mc().player != null) {
            cx = mc().player.getX();
            cz = mc().player.getZ();
        }
    }

    private static net.minecraft.client.Minecraft mc() {
        return net.minecraft.client.Minecraft.getInstance();
    }

    @Override
    protected boolean fullWindow() {
        return true;
    }

    @Override
    protected int designWidth() {
        return width;
    }

    @Override
    protected int designHeight() {
        return height;
    }

    private double scale() {
        return Math.exp(zoom.get());
    }

    private int side() {
        return Math.min(SIDE_MAX, Math.max(150, width * 2 / 5));
    }


    private int mapW() {
        return width - (sidebarOpen ? side() : 0);
    }

    private int mapH() {
        return height - TOP - BOTTOM;
    }

    private double toWorldX(double sx) {
        return cx + (sx - mapW() / 2.0) / scale();
    }

    private double toWorldZ(double sy) {
        return cz + (sy - (TOP + mapH() / 2.0)) / scale();
    }

    // ------------------------------------------------------------------------------------------------ layout

    @Override
    protected void build() {
        if (!sidebarChosen) sidebarOpen = width >= 560; // narrow windows start with the map only
        root.add(new MapArea());

        // top bar
        root.add(new Drawable(0, 0, width, TOP, (ui, self, mx, my) -> {
            ui.rect(0, 0, width, TOP, Colors.withAlpha(ui.theme.get(dev.erebus.client.theme.ThemeColor.HEADER), 0xFF));
            ui.rect(0, TOP - 1, width, 1, ui.theme.divider());
            ui.icon(Icon.MAP, 9, 9, 8, ui.theme.accent());
            int tx = 24 + ui.textBold("Map", 24, 9, ui.theme.text());
            String where = MapStore.ready() ? MapStore.server() + "  ·  " + dimName(MapStore.dimension()) : "Not recording. Turn on the Map module.";
            ui.text(ui.ellipsize(where, Math.max(40, chipsLeft - tx - 20)), tx + 10, 9, ui.theme.dim());
        }));
        int bx = width - 8;
        Chip sideToggle = root.add(new Chip(0, 5, Icon.GRID, null, "Sidebar", () -> sidebarOpen, () -> {
            sidebarOpen = !sidebarOpen;
            sidebarChosen = true;
            rebuild();
        }));
        sideToggle.x = bx - sideToggle.width;
        bx = sideToggle.x - 10;
        Chip drawToggle = root.add(new Chip(0, 5, Icon.TARGET, null, "Draw", () -> routeDraw, () -> {
            routeDraw = !routeDraw;
            if (routeDraw) openRouteTab(); // the tools are in the Route tab: show it, so a click can say what it adds
            else rebuild();
        }));
        drawToggle.x = bx - drawToggle.width;
        bx = drawToggle.x - 6;
        Object[][] chips = {
                {"Grid", 0xFFB0B0BA}, {"Explored", MapRenderer.EXPLORED}, {"Waypoints", 0xFFFFD24A}, {"Players", MapRenderer.PLAYER},
                {"Spawners", MapRenderer.SPAWNER}, {"Storage", 0xFFFFA62B}, {"Stashes", MapRenderer.STASH}, {"Bases", MapRenderer.BASE},
                {"Structures", 0xFF2DD4BF}, {"Predicted", 0xFF94A3B8}};
        int needed = 0;
        for (Object[] c : chips) needed += dev.erebus.client.render.font.Text.width((String) c[0]) + 25;
        int titleRoom = 24 + dev.erebus.client.render.font.Text.width("Map", true) + 90;
        if (bx - needed > titleRoom) {
            for (Object[] c : chips) {
                String name = (String) c[0];
                Chip chip = root.add(new Chip(0, 5, null, (Integer) c[1], name, () -> layer(name), () -> flip(name)));
                chip.x = bx - chip.width;
                bx = chip.x - 3;
            }
        } else { // not enough room: one Layers button that opens a menu of toggles
            Chip[] holder = new Chip[1];
            holder[0] = root.add(new Chip(0, 5, Icon.EYE, null, "Layers", () -> false, () -> {
                ContextMenu menu = new ContextMenu("Show on map");
                for (int i = chips.length - 1; i >= 0; i--) {
                    String name = (String) chips[i][0];
                    menu.item(layer(name) ? Icon.CHECK : null, name, () -> flip(name));
                }
                menu.openAt(ui, holder[0].x, holder[0].bottom() + 2, width, height);
            }));
            holder[0].x = bx - holder[0].width;
            bx = holder[0].x - 3;
        }
        chipsLeft = bx;

        // bottom bar
        root.add(new Drawable(0, height - BOTTOM, width, BOTTOM, (ui, self, mx, my) -> {
            ui.rect(0, self.y, width, BOTTOM, Colors.withAlpha(ui.theme.get(dev.erebus.client.theme.ThemeColor.HEADER), 0xFF));
            ui.rect(0, self.y, width, 1, ui.theme.divider());
            int ty = self.y + 4;
            int x = 8;
            if (mx >= 0 && mx < mapW() && my > TOP && my < height - BOTTOM) {
                int wx = (int) Math.floor(toWorldX(mx)), wz = (int) Math.floor(toWorldZ(my));
                x += ui.text("X ", x, ty, ui.theme.accent());
                x += ui.text(wx + "   ", x, ty, ui.theme.text());
                x += ui.text("Z ", x, ty, ui.theme.accent());
                x += ui.text(wz + "   ", x, ty, ui.theme.text());
                String other = MapStore.dimension().endsWith("the_nether") ? "Overworld " + wx * 8 + ", " + wz * 8
                        : MapStore.dimension().endsWith("overworld") ? "Nether " + Math.floorDiv(wx, 8) + ", " + Math.floorDiv(wz, 8) : "";
                x += ui.text("chunk " + Math.floorDiv(wx, 16) + ", " + Math.floorDiv(wz, 16) + (other.isEmpty() ? "" : "   " + other), x, ty, ui.theme.dim());
            }
            double s = scale();
            String z = s >= 1 ? String.format(Locale.ROOT, "%.1f px per block", s) : String.format(Locale.ROOT, "1 px = %,.0f blocks", 1 / s);
            String hint = switch (ElytraPlan.tool()) {
                case GOAL -> "Click to set the goal";
                case PATH -> "Click to add a path point";
                case AREA -> "Click two corners for the area";
            };
            String help = Touch.on() ? routeDraw ? hint.replace("Click", "Tap")
                    : "Drag: move  ·  Tap, then the dots: actions"
                    : routeDraw ? hint + "  ·  Scroll: zoom  ·  Right-click: actions"
                    : "Drag: move  ·  Scroll: zoom  ·  Right-click: actions  ·  Space: center on you";
            int right = width - 8;
            int zw = ui.width(z);
            if (x + zw + 16 < right) ui.textRight(z, right, ty, ui.theme.dim());
            int hw = ui.width(help);
            if (x + hw + zw + 40 < right) ui.text(help, right - zw - 24 - hw, ty, Colors.mulAlpha(ui.theme.dim(), 0.8f));
        }));

        if (Touch.on()) touchButtons();
        if (sidebarOpen) buildSidebar();
    }

    /** Where the map was last pressed: the place the actions button is about, or NaN before that. */
    private double touchedX = Double.NaN, touchedY;

    /** What the wheel and a right-click do, as buttons over the corner of the map. */
    private void touchButtons() {
        int size = 24, x = mapW() - size - 8, y = TOP + mapH() - 3 * (size + 6) - 2;
        root.add(new Button(x, y, size, size, "", Button.Style.SECONDARY, () -> zoomMiddle(1.5)).icon(Icon.PLUS));
        root.add(new Button(x, y + size + 6, size, size, "−", Button.Style.SECONDARY, () -> zoomMiddle(1 / 1.5)));
        root.add(new Button(x, y + 2 * (size + 6), size, size, "", Button.Style.SECONDARY, () -> {
            boolean picked = touchedX >= 0 && touchedX < mapW();
            contextMenu((int) (picked ? touchedX : mapW() / 2.0), (int) (picked ? touchedY : TOP + mapH() / 2.0));
        }).icon(Icon.DOTS));
    }

    private void zoomMiddle(double factor) {
        zoomBy(factor, mapW() / 2.0, TOP + mapH() / 2.0);
    }

    private int chipsLeft;

    private void buildSidebar() {
        int sx = width - side();
        int top = TOP;
        int h = height - TOP - BOTTOM;
        root.add(new Drawable(sx, top, side(), h, (ui, self, mx, my) -> {
            ui.rect(self.x, self.y, self.width, self.height, Colors.withAlpha(ui.theme.get(dev.erebus.client.theme.ThemeColor.BACKGROUND), 0xFF));
            ui.rect(self.x, self.y, 1, self.height, ui.theme.divider());
        }));
        int tw = (side() - 18) / 3;
        List<MapStore.Mark> finds = finds();
        root.add(new Tab(sx + 6, top + 6, tw, "Finds", finds.size(), 0));
        root.add(new Tab(sx + 9 + tw, top + 6, tw, "Waypoints", Waypoints.all().size(), 1));
        root.add(new Tab(sx + 12 + tw * 2, top + 6, tw, "Route", planCount(), 2));

        int listTop = top + 30;
        if (tab == 2) { // what a click on the map adds: a goal, path points, or the corners of an area
            int t3 = (side() - 18) / 3;
            root.add(new ToolChip(sx + 6, top + 32, t3, ElytraPlan.Tool.GOAL));
            root.add(new ToolChip(sx + 9 + t3, top + 32, t3, ElytraPlan.Tool.PATH));
            root.add(new ToolChip(sx + 12 + t3 * 2, top + 32, t3, ElytraPlan.Tool.AREA));
            listTop = top + 52;
        }
        int listBottom = top + h - (tab == 0 ? 6 : 30);
        ScrollPanel list = root.add(new ScrollPanel(sx + 1, listTop, side() - 1, listBottom - listTop)).key("map-sidebar");
        int ry = listTop + 2;
        if (tab == 0) {
            if (finds.isEmpty()) {
                list.add(new dev.erebus.client.gui.widget.TextBlock(sx + 10, ry + 4, side() - 22,
                        "Nothing found yet. Turn on Storage ESP and Player Blocks under Basefinding. Structures you pass are detected automatically.",
                        dev.erebus.client.gui.widget.TextBlock.Tone.DIM));
            }
            for (MapStore.Mark m : finds) {
                list.add(new FindRow(sx + 5, ry, side() - 12, m));
                ry += 30;
            }
        } else if (tab == 1) {
            List<Waypoints.Waypoint> wps = Waypoints.all();
            if (wps.isEmpty()) {
                list.add(new dev.erebus.client.gui.widget.TextBlock(sx + 10, ry + 4, side() - 22,
                        "No waypoints yet. " + (Touch.on() ? "Hold" : "Right-click")
                                + " the map and choose Add waypoint, or use the button below.",
                        dev.erebus.client.gui.widget.TextBlock.Tone.DIM));
            }
            for (Waypoints.Waypoint w : wps) {
                list.add(new WaypointRow(sx + 5, ry, side() - 12, w));
                ry += 24;
            }
            root.add(new Button(sx + 8, listBottom + 6, side() - 16, 18, "Add waypoint at your position", Button.Style.PRIMARY, () -> {
                if (mc().player == null) return;
                Waypoints.add(Waypoints.nextName(), (int) Math.floor(mc().player.getX()), (int) Math.floor(mc().player.getY()),
                        (int) Math.floor(mc().player.getZ()));
                rebuild();
            }));
        } else {
            buildRouteRows(list, sx, ry);
            int bw = (side() - 22) / 2;
            root.add(new Button(sx + 8, listBottom + 6, bw, 18, "Fly it", Button.Style.PRIMARY, this::flyPlan));
            root.add(new Button(sx + 12 + bw, listBottom + 6, side() - 20 - bw, 18, "Clear", Button.Style.GHOST, () -> {
                ElytraPlan.clearAll();
                rebuild();
            }));
        }
        listSignature = signature();
        lastListBuild = System.currentTimeMillis();
    }

    /** Bases, stashes and structures on this map, unexplored first, then by distance. */
    private List<MapStore.Mark> finds() {
        List<MapStore.Mark> out = new ArrayList<>();
        for (MapStore.Mark m : MapStore.alerts()) {
            if (m.explored() && layers.hideExplored) continue;
            out.add(m);
        }
        double px = mc().player != null ? mc().player.getX() : cx, pz = mc().player != null ? mc().player.getZ() : cz;
        out.sort(Comparator.comparing(MapStore.Mark::explored)
                .thenComparingDouble(m -> (m.x() - px) * (m.x() - px) + (m.z() - pz) * (m.z() - pz)));
        return out;
    }

    private int signature() {
        int s = MapStore.alerts().size() * 31 + Waypoints.all().size() + ElytraPlan.revision() * 131
                + ElytraPlan.tool().ordinal() + (routeDraw ? 7 : 0);
        for (MapStore.Mark m : MapStore.alerts()) if (m.explored()) s += 7;
        return s;
    }

    /** Everything the Route tab lists: the goal, each path point and each area corner. */
    private static int planCount() {
        return (ElytraPlan.goal() != null ? 1 : 0) + ElytraPlan.path().size() + ElytraPlan.area().size();
    }

    /** The Route tab's list of the plan, each point with a delete and a click to centre the map. */
    private void buildRouteRows(ScrollPanel list, int sx, int ry) {
        if (routeDraw) {
            String hint = switch (ElytraPlan.tool()) {
                case GOAL -> "Click the map to set the goal.";
                case PATH -> "Click the map to add a point to the path.";
                case AREA -> ElytraPlan.area().size() >= 2 ? "Click the map to start a new area."
                        : "Click two corners to mark the area.";
            };
            list.add(new TextBlock(sx + 10, ry + 2, side() - 22, hint, TextBlock.Tone.DIM));
            ry += 28;
        } else {
            list.add(new TextBlock(sx + 10, ry + 2, side() - 22,
                    "Draw is off. Turn on Draw in the top bar, then click the map to plan a flight.", TextBlock.Tone.DIM));
            ry += 38;
        }
        ElytraPlan.Point goal = ElytraPlan.goal();
        List<ElytraPlan.Point> path = ElytraPlan.path();
        List<ElytraPlan.Point> area = ElytraPlan.area();
        if (goal == null && path.isEmpty() && area.isEmpty()) {
            list.add(new TextBlock(sx + 10, ry + 2, side() - 22,
                    "Nothing planned yet. A goal is one destination. A path is flown in click order. An area is swept back and forth.",
                    TextBlock.Tone.DIM));
            return;
        }
        if (goal != null) {
            list.add(new PlanRow(sx + 5, ry, side() - 12, "Goal", place(goal), ElytraPlan.GOAL_COLOR, Icon.TARGET,
                    goal.x(), goal.z(), () -> {
                        ElytraPlan.clearGoal();
                        rebuild();
                    }));
            ry += 22;
        }
        for (int i = 0; i < path.size(); i++) {
            ElytraPlan.Point p = path.get(i);
            int at = i;
            list.add(new PlanRow(sx + 5, ry, side() - 12, "Point " + (i + 1), place(p), ElytraPlan.PATH_COLOR, Icon.PLUS,
                    p.x(), p.z(), () -> {
                        ElytraPlan.removePathPoint(at);
                        rebuild();
                    }));
            ry += 22;
        }
        for (int i = 0; i < area.size(); i++) {
            ElytraPlan.Point p = area.get(i);
            list.add(new PlanRow(sx + 5, ry, side() - 12, i == 0 ? "Corner A" : "Corner B", place(p),
                    ElytraPlan.AREA_COLOR, Icon.GRID, p.x(), p.z(), () -> {
                        ElytraPlan.clearArea();
                        rebuild();
                    }));
            ry += 22;
        }
    }

    private static String place(ElytraPlan.Point p) {
        return Math.round(p.x()) + ", " + Math.round(p.z());
    }

    /** Starts Elytra Fly on the tool the Route tab has picked, then closes the map so the flight is visible. */
    private void flyPlan() {
        ElytraPlan.Tool tool = ElytraPlan.tool();
        boolean planned = switch (tool) {
            case GOAL -> ElytraPlan.goal() != null;
            case PATH -> ElytraPlan.path().size() >= 2;
            case AREA -> ElytraPlan.area().size() >= 2;
        };
        if (!planned) { // the module has its own reasons for not starting (no elytra), and says them itself
            Notifications.info("Elytra Fly", switch (tool) {
                case GOAL -> "No goal yet. Click the map with the Goal tool.";
                case PATH -> "A path needs at least two points.";
                case AREA -> "An area needs two corners.";
            });
            return;
        }
        if (ElytraFly.fly(tool)) closeAfterRender = true;
    }

    /** Shows the Route tab, opening the sidebar if it was hidden: it's where the plan is edited. */
    private void openRouteTab() {
        tab = 2;
        sidebarOpen = true;
        sidebarChosen = true;
        rebuild();
    }

    // ------------------------------------------------------------------------------------------------ layers

    private boolean layer(String name) {
        return switch (name) {
            case "Structures" -> layers.structures;
            case "Predicted" -> layers.predicted;
            case "Bases" -> layers.bases;
            case "Stashes" -> layers.stashes;
            case "Storage" -> layers.storage;
            case "Spawners" -> layers.spawners;
            case "Players" -> layers.players;
            case "Waypoints" -> layers.waypoints;
            case "Grid" -> layers.chunkGrid;
            default -> !layers.hideExplored;
        };
    }

    private void flip(String name) {
        switch (name) {
            case "Structures" -> layers.structures = !layers.structures;
            case "Predicted" -> layers.predicted = !layers.predicted;
            case "Bases" -> layers.bases = !layers.bases;
            case "Stashes" -> layers.stashes = !layers.stashes;
            case "Storage" -> layers.storage = !layers.storage;
            case "Spawners" -> layers.spawners = !layers.spawners;
            case "Players" -> layers.players = !layers.players;
            case "Waypoints" -> layers.waypoints = !layers.waypoints;
            case "Grid" -> {
                layers.chunkGrid = !layers.chunkGrid;
                grid = layers.chunkGrid;
            }
            default -> {
                layers.hideExplored = !layers.hideExplored;
                rebuild();
            }
        }
    }

    private static String dimName(String id) {
        if (id.endsWith("the_nether")) return "Nether";
        if (id.endsWith("the_end")) return "End";
        if (id.endsWith("overworld")) return "Overworld";
        return id;
    }

    // ------------------------------------------------------------------------------------------------ frame

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY();
        float delta = g.partialTicks();
        // the map covers the screen
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX(), mouseY = g.mouseY();
        float delta = g.partialTicks();
        if (closeAfterRender) { // a route button started the flight: get out of the way so it can be seen
            closeAfterRender = false;
            onClose();
            return;
        }
        double before = scale();
        zoom.update(ui.dt);
        double s = scale();
        if (!Double.isNaN(anchorSx) && before != s) { // keep the world point under the cursor still while zooming
            cx = anchorWx - (anchorSx - mapW() / 2.0) / s;
            cz = anchorWz - (anchorSy - (TOP + mapH() / 2.0)) / s;
        }
        if (zoom.get() == zoom.target()) anchorSx = Double.NaN;
        if (travel.get() < 1f) {
            float t = travel.update(ui.dt);
            cx = fromX + (toX - fromX) * t;
            cz = fromZ + (toZ - fromZ) * t;
        }
        if (follow && mc().player != null) {
            cx = mc().player.getX();
            cz = mc().player.getZ();
        }
        long now = System.currentTimeMillis();
        if (sidebarOpen && ui.focused() == null && ui.captured() == null && ui.popover() == null
                && (signature() != listSignature || now - lastListBuild > 4000)) {
            rebuild();
        }
        super.extractRenderState(g);
    }

    @Override
    protected void renderOverlay(Ui ui, int mx, int my) {
        if (hover == null || ui.popover() != null) return;
        String title = hover.title();
        String detail = hover.detail();
        int w = Math.max(ui.width(title), ui.width(detail)) + 22;
        int h = 30;
        int x = mx + 12, y = my + 10;
        if (x + w > width - 4) x = mx - w - 8;
        if (y + h > height - BOTTOM - 2) y = my - h - 6;
        Render2D.shadow(ui.g, x, y, w, h, ui.smallRadius(), 4, 0x80000000);
        ui.round(x, y, w, h, ui.smallRadius(), Colors.withAlpha(ui.theme.get(dev.erebus.client.theme.ThemeColor.BACKGROUND), 0xF5));
        ui.border(x, y, w, h, ui.smallRadius(), ui.theme.border());
        ui.round(x + 7, y + 7, 6, 6, 3, hover.color() | 0xFF000000);
        ui.text(title, x + 17, y + 5, ui.theme.text());
        ui.text(detail, x + 7, y + 17, ui.theme.dim());
    }

    // ------------------------------------------------------------------------------------------------ route

    /** Adds a point to the elytra plan with the Route tab's tool, at the block under the cursor. */
    private void addPlanPoint(int wx, int wz) {
        ElytraPlan.Point p = new ElytraPlan.Point(wx + 0.5, surfaceY(wx, wz), wz + 0.5);
        switch (ElytraPlan.tool()) {
            case GOAL -> ElytraPlan.setGoal(p);
            case PATH -> ElytraPlan.addPathPoint(p);
            case AREA -> ElytraPlan.addAreaCorner(p);
        }
        tab = 2;
        rebuild();
    }

    /** Draws the elytra plan over the map: the area, then the path, then the goal. */
    private void drawPlan(Ui ui) {
        if (!MapStore.ready() || mapW() <= 0 || mapH() <= 0) return;
        List<ElytraPlan.Point> area = ElytraPlan.area();
        List<ElytraPlan.Point> path = ElytraPlan.path();
        ElytraPlan.Point goal = ElytraPlan.goal();
        if (area.isEmpty() && path.isEmpty() && goal == null) return;
        GuiGraphicsExtractor g = ui.g;
        g.enableScissor(0, TOP, mapW(), TOP + mapH());
        if (area.size() == 2) {
            drawArea(g, area.get(0), area.get(1));
        } else if (area.size() == 1) {
            float[] c = planScreen(area.get(0).x(), area.get(0).z());
            marker(g, c[0], c[1], ElytraPlan.AREA_COLOR, 3);
        }
        if (path.size() >= 2) {
            for (int i = 1; i < path.size(); i++) {
                float[] a = planScreen(path.get(i - 1).x(), path.get(i - 1).z());
                float[] b = planScreen(path.get(i).x(), path.get(i).z());
                if (offMap(a, b)) continue; // most of a long route is off screen at high zoom
                line(g, a[0], a[1], b[0], b[1], 0x90000000, 3); // a dark halo keeps the line readable over any terrain
                line(g, a[0], a[1], b[0], b[1], ElytraPlan.PATH_COLOR, 1);
            }
        }
        for (ElytraPlan.Point p : path) {
            float[] s = planScreen(p.x(), p.z());
            marker(g, s[0], s[1], ElytraPlan.PATH_COLOR, 2);
        }
        if (!path.isEmpty()) { // where the path starts, so the order is clear
            float[] s = planScreen(path.getFirst().x(), path.getFirst().z());
            int px = Math.round(s[0]), py = Math.round(s[1]);
            Render2D.roundRectBorder(g, px - 5, py - 5, 10, 10, 5, 0xE0000000);
            Render2D.roundRectBorder(g, px - 4, py - 4, 8, 8, 4, ElytraPlan.PATH_COLOR);
        }
        if (goal != null) {
            float[] s = planScreen(goal.x(), goal.z());
            int px = Math.round(s[0]), py = Math.round(s[1]);
            Render2D.roundRectBorder(g, px - 7, py - 7, 14, 14, 7, 0xB0000000);
            Render2D.roundRectBorder(g, px - 6, py - 6, 12, 12, 6, ElytraPlan.GOAL_COLOR);
            Render2D.line(g, px - 4, py + 0.5, px + 5, py + 0.5, ElytraPlan.GOAL_COLOR, 1.5);
            Render2D.line(g, px + 0.5, py - 4, px + 0.5, py + 5, ElytraPlan.GOAL_COLOR, 1.5);
        }
        g.disableScissor();
    }

    /** The area's rectangle, with a faint preview of the lanes Elytra Fly will sweep. */
    private void drawArea(GuiGraphicsExtractor g, ElytraPlan.Point a, ElytraPlan.Point b) {
        float[] pa = planScreen(a.x(), a.z()), pb = planScreen(b.x(), b.z());
        int x0 = Math.round(Math.min(pa[0], pb[0])), x1 = Math.round(Math.max(pa[0], pb[0]));
        int y0 = Math.round(Math.min(pa[1], pb[1])), y1 = Math.round(Math.max(pa[1], pb[1]));
        if (x1 - x0 < 1) x1 = x0 + 1;
        if (y1 - y0 < 1) y1 = y0 + 1;
        g.fill(x0, y0, x1, y1, 0x16B98CFF);
        ElytraFly fly = ElytraFly.get();
        double spacing = Math.max(4, fly != null ? fly.laneSpacing() : 32);
        boolean alongX = fly == null || fly.lanesAlongX();
        double across = alongX ? Math.abs(a.z() - b.z()) : Math.abs(a.x() - b.x());
        if (across / spacing <= 160) { // a huge area at fine spacing would be a mess of lines, not a preview
            List<Route.Node> nodes = lanes(a, b, spacing, alongX).nodes();
            for (int i = 1; i < nodes.size(); i++) {
                float[] s1 = planScreen(nodes.get(i - 1).x(), nodes.get(i - 1).z());
                float[] s2 = planScreen(nodes.get(i).x(), nodes.get(i).z());
                if (offMap(s1, s2)) continue;
                line(g, s1[0], s1[1], s2[0], s2[1], 0x40B98CFF, 1);
            }
        }
        g.fill(x0, y0, x1, y0 + 1, ElytraPlan.AREA_COLOR);
        g.fill(x0, y1 - 1, x1, y1, ElytraPlan.AREA_COLOR);
        g.fill(x0, y0, x0 + 1, y1, ElytraPlan.AREA_COLOR);
        g.fill(x1 - 1, y0, x1, y1, ElytraPlan.AREA_COLOR);
    }

    /** The sweep the area would be flown as, rebuilt only when the area or the spacing changes. */
    private Route lanes(ElytraPlan.Point a, ElytraPlan.Point b, double spacing, boolean alongX) {
        if (lanePreview == null || !a.equals(laneA) || !b.equals(laneB) || spacing != laneSpacing || alongX != laneAlongX) {
            laneA = a;
            laneB = b;
            laneSpacing = spacing;
            laneAlongX = alongX;
            lanePreview = AreaSweep.rectangle(a.x(), a.z(), b.x(), b.z(), spacing,
                    alongX ? AreaSweep.Axis.ALONG_X : AreaSweep.Axis.ALONG_Z, 0, a.x(), a.z());
        }
        return lanePreview;
    }

    /** World to screen for the map area, whose middle is the world point (cx, cz). */
    private float[] planScreen(double wx, double wz) {
        return MapRenderer.toScreen(wx, wz, cx, cz, scale(), 1, 0, mapW() / 2f, TOP + mapH() / 2f);
    }

    /** Whether a segment is entirely off the map area, so drawing it would only cost time. */
    private boolean offMap(float[] a, float[] b) {
        float left = Math.min(a[0], b[0]), right = Math.max(a[0], b[0]);
        float top = Math.min(a[1], b[1]), bottom = Math.max(a[1], b[1]);
        return right < -2 || left > mapW() + 2 || bottom < TOP - 2 || top > TOP + mapH() + 2;
    }

    /** An anti-aliased line in screen space, used for routes and sweep lanes. */
    private static void line(GuiGraphicsExtractor g, float x1, float y1, float x2, float y2, int color, int thickness) {
        Render2D.line(g, x1, y1, x2, y2, color, thickness);
    }

    /** A round marker with a dark edge, legible over bright and dark terrain alike. */
    private static void marker(GuiGraphicsExtractor g, float sx, float sy, int color, int r) {
        int px = Math.round(sx), py = Math.round(sy);
        Render2D.circle(g, px, py, r + 1, 0xB0000000);
        Render2D.circle(g, px, py, r, color);
    }

    // ------------------------------------------------------------------------------------------------ navigation

    private void goTo(double x, double z) {
        follow = false;
        anchorSx = Double.NaN;
        fromX = cx;
        fromZ = cz;
        toX = x;
        toZ = z;
        travel.snap(0f);
        travel.target(1f);
    }

    private void zoomBy(double factor, double sx, double sy) {
        double target = Math.max(MIN_SCALE, Math.min(MAX_SCALE, Math.exp(zoom.target()) * factor));
        if (!follow) {
            anchorSx = sx;
            anchorSy = sy;
            anchorWx = toWorldX(sx);
            anchorWz = toWorldZ(sy);
        }
        zoom.target((float) Math.log(target));
    }

    private void contextMenu(int mx, int my) {
        MapRenderer.Drawn d = MapRenderer.hovered(drawn, mx, my);
        ContextMenu menu;
        if (d != null && d.mark() != null) {
            MapStore.Mark m = d.mark();
            menu = markMenu(m);
        } else if (d != null && d.waypoint() != null) {
            Waypoints.Waypoint w = d.waypoint();
            menu = new ContextMenu(w.name())
                    .item(Icon.COPY, "Copy coordinates", () -> copy(w.x(), w.y(), w.z()))
                    .danger(Icon.TRASH, "Delete waypoint", () -> {
                        Waypoints.remove(w);
                        rebuild();
                    });
        } else {
            int wx = (int) Math.floor(toWorldX(mx)), wz = (int) Math.floor(toWorldZ(my));
            int wy = surfaceY(wx, wz);
            ElytraPlan.Point at = new ElytraPlan.Point(wx + 0.5, wy, wz + 0.5);
            menu = new ContextMenu(wx + ", " + wz)
                    .item(Icon.FLAG, "Add waypoint here", () -> {
                        Waypoints.Waypoint w = Waypoints.add(Waypoints.nextName(), wx, wy, wz);
                        if (w != null) Notifications.success(w.name(), "Added at " + wx + " " + wz);
                        tab = 1;
                        rebuild();
                    })
                    .item(Icon.TARGET, "Center here", () -> goTo(wx + 0.5, wz + 0.5))
                    .item(Icon.COPY, "Copy coordinates", () -> copy(wx, wy, wz))
                    .item(Icon.MOVEMENT, "Fly here", () -> {
                        ElytraPlan.setGoal(at);
                        ElytraPlan.setTool(ElytraPlan.Tool.GOAL);
                        if (ElytraFly.fly(ElytraPlan.Tool.GOAL)) closeAfterRender = true;
                    })
                    .item(Icon.PIN, "Set elytra goal here", () -> {
                        ElytraPlan.setGoal(at);
                        ElytraPlan.setTool(ElytraPlan.Tool.GOAL);
                        openRouteTab();
                    })
                    .item(Icon.PLUS, "Add route point", () -> {
                        ElytraPlan.addPathPoint(at);
                        ElytraPlan.setTool(ElytraPlan.Tool.PATH);
                        openRouteTab();
                    })
                    .item(Icon.GRID, "Mark area corner", () -> {
                        ElytraPlan.addAreaCorner(at);
                        ElytraPlan.setTool(ElytraPlan.Tool.AREA);
                        openRouteTab();
                    });
        }
        menu.openAt(ui, mx, my, width, height);
    }

    private ContextMenu markMenu(MapStore.Mark m) {
        boolean lit = BaseFinds.isHighlighted(m);
        return new ContextMenu(m.label())
                .item(Icon.EYE, lit ? "Stop highlighting" : "Highlight in the world", () -> {
                    boolean on = BaseFinds.toggleHighlight(m);
                    Notifications.info(shortName(m), on ? "Highlighted in the world" : "Highlight off");
                })
                .item(Icon.CHECK, m.explored() ? "Mark not explored" : "Mark explored", () -> {
                    MapStore.setExplored(m, !m.explored());
                    rebuild();
                })
                .item(Icon.TARGET, "Center on it", () -> goTo(m.x() + 0.5, m.z() + 0.5))
                .item(Icon.COPY, "Copy coordinates", () -> copy(m.x(), m.y(), m.z()))
                .danger(Icon.TRASH, "Forget it", () -> {
                    MapStore.removeAlert(m);
                    rebuild();
                });
    }

    private static String shortName(MapStore.Mark m) {
        if (m.kind().equals("structure")) return m.label();
        return m.kind().equals("base") ? "Base" : "Stash";
    }

    /** Ground height at a spot if its chunk is loaded with terrain, otherwise your own height. */
    private int surfaceY(int x, int z) {
        int fallback = mc().player != null ? (int) Math.floor(mc().player.getY()) : 64;
        int h = MapModule.surfaceY(x, z);
        return h != Integer.MIN_VALUE ? h : fallback;
    }

    private void copy(int x, int y, int z) {
        mc().keyboardHandler.setClipboard(x + " " + y + " " + z);
        Notifications.info("Coordinates", "Copied " + x + " " + y + " " + z);
    }

    @Override
    protected boolean onKey(int key, int modifiers) {
        if (ui.focused() instanceof TextField) return false;
        if (key == InputConstants.KEY_SPACE) {
            follow = true;
            travel.snap(1f);
            return true;
        }
        if (key == InputConstants.KEY_TAB) {
            sidebarOpen = !sidebarOpen;
            sidebarChosen = true;
            rebuild();
            return true;
        }
        if (key == InputConstants.KEY_G) {
            flip("Grid");
            return true;
        }
        int dx = key == InputConstants.KEY_LEFT || key == InputConstants.KEY_A ? -1 : key == InputConstants.KEY_RIGHT || key == InputConstants.KEY_D ? 1 : 0;
        int dz = key == InputConstants.KEY_UP || key == InputConstants.KEY_W ? -1 : key == InputConstants.KEY_DOWN || key == InputConstants.KEY_S ? 1 : 0;
        if (dx != 0 || dz != 0) {
            double step = 80 / scale() * ((modifiers & InputConstants.MOD_SHIFT) != 0 ? 4 : 1);
            goTo(cx + dx * step, cz + dz * step);
            return true;
        }
        if (key == InputConstants.KEY_EQUALS || key == InputConstants.KEY_ADD) {
            zoomMiddle(1.5);
            return true;
        }
        if (key == InputConstants.KEY_MINUS || key == org.lwjgl.sdl.SDLScancode.SDL_SCANCODE_KP_MINUS) {
            zoomMiddle(1 / 1.5);
            return true;
        }
        var mapKey = Erebus.mapKey();
        if (mapKey != null && KeybindSetting.isBindable(key)
                && KeyMappingHelper.getBoundKeyOf(mapKey).getValue() == key
                && System.currentTimeMillis() - openedAt > 250) {
            onClose();
            return true;
        }
        return false;
    }

    @Override
    public void onClose() {
        savedScale = Math.exp(zoom.target());
        minecraft.gui.setScreen(parent);
    }

    // ------------------------------------------------------------------------------------------------ widgets

    /** The map itself: drag to pan, scroll to zoom, right-click for the context menu. */
    private final class MapArea extends Widget {
        MapArea() {
            bounds(0, TOP, mapW(), mapH());
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            drawn.clear();
            MapRenderer.draw(ui.g, x, y, width, height, cx, cz, scale(), 0, layers, drawn);
            drawPlan(ui);
            boolean inside = contains(mx, my);
            hover = inside && !dragging ? MapRenderer.hovered(drawn, mx, my) : null;
            if (inside) ui.cursor(routeDraw ? CursorTypes.CROSSHAIR
                    : dragging ? CursorTypes.RESIZE_ALL : hover != null ? CursorTypes.POINTING_HAND : CursorTypes.ARROW);
            if (!MapStore.ready()) {
                ui.textCentered("The Map module is off. Nothing is being recorded.", x + width / 2, y + height / 2 - 10, ui.theme.text());
                ui.textCentered("Turn it on under World > Map in the dashboard, then come back.", x + width / 2, y + height / 2 + 4, ui.theme.dim());
            } else if (!follow) {
                String back = "Space: center on you";
                int bw = ui.width(back) + 16;
                ui.round(x + width / 2 - bw / 2, y + 8, bw, 16, 8, 0xC0101014);
                ui.textCentered(back, x + width / 2, y + 12, ui.theme.text());
            }
        }

        @Override
        public boolean drags(double mx, double my, boolean sideways) {
            return contains(mx, my);
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (!contains(mx, my)) return false;
            touchedX = mx;
            touchedY = my;
            if (button == 1) {
                contextMenu((int) mx, (int) my);
                return true;
            }
            if (button == 0) {
                MapRenderer.Drawn d = MapRenderer.hovered(drawn, mx, my);
                if (!routeDraw && d != null && d.mark() != null && (System.currentTimeMillis() - lastClick) < 300) {
                    goTo(d.mark().x() + 0.5, d.mark().z() + 0.5);
                }
                lastClick = System.currentTimeMillis();
                dragging = true;
                lastX = mx;
                lastY = my;
                pressX = mx;
                pressY = my;
                movedSincePress = false;
                ui.capture(this);
                return true;
            }
            return false;
        }

        private long lastClick;
        private double pressX, pressY;
        private boolean movedSincePress;

        @Override
        public void mouseDragged(Ui ui, double mx, double my, int button) {
            if (!dragging) return;
            if (Math.hypot(mx - pressX, my - pressY) > 3) movedSincePress = true;
            if (mx != lastX || my != lastY) {
                follow = false;
                travel.snap(1f);
                anchorSx = Double.NaN;
                cx -= (mx - lastX) / scale();
                cz -= (my - lastY) / scale();
            }
            lastX = mx;
            lastY = my;
        }

        @Override
        public void mouseReleased(Ui ui, double mx, double my, int button) {
            dragging = false;
            // a click (not a drag) with Draw on adds to the plan, at the block under the cursor
            if (button == 0 && !movedSincePress && routeDraw && contains(mx, my)) {
                addPlanPoint((int) Math.floor(toWorldX(mx)), (int) Math.floor(toWorldZ(my)));
            }
        }

        @Override
        public boolean mouseScrolled(Ui ui, double mx, double my, double amount) {
            if (!contains(mx, my)) return false;
            zoomBy(amount > 0 ? 1.35 : 1 / 1.35, mx, my);
            return true;
        }
    }

    /** A toggle in the top bar with a colour dot (or icon). */
    private final class Chip extends Widget {
        private final Icon icon;
        private final Integer color;
        private final String label;
        private final java.util.function.BooleanSupplier on;
        private final Runnable click;

        Chip(int x, int y, Icon icon, Integer color, String label, java.util.function.BooleanSupplier on, Runnable click) {
            this.icon = icon;
            this.color = color;
            this.label = label;
            this.on = on;
            this.click = click;
            bounds(x, y, dev.erebus.client.render.font.Text.width(label) + 22, 16);
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            boolean hot = contains(mx, my);
            boolean active = on.getAsBoolean();
            if (hot) ui.cursor(CursorTypes.POINTING_HAND);
            int bg = active ? ui.theme.selected() : hot ? ui.theme.hover() : 0x14FFFFFF;
            ui.round(x, y, width, height, 8, bg);
            if (active) ui.border(x, y, width, height, 8, Colors.withAlpha(ui.theme.accent(), 0x60));
            if (icon != null) ui.icon(icon, x + 6, y + 4, 8, active ? ui.theme.accent() : ui.theme.dim());
            else ui.round(x + 7, y + 6, 5, 5, 2, active ? color | 0xFF000000 : 0xFF55555E);
            ui.text(label, x + 16, y + 4, active ? ui.theme.text() : ui.theme.dim());
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (button != 0 || !contains(mx, my)) return false;
            click.run();
            return true;
        }
    }

    /** Sidebar tab. */
    private final class Tab extends Widget {
        private final String label;
        private final int count;
        private final int index;

        Tab(int x, int y, int w, String label, int count, int index) {
            bounds(x, y, w, 18);
            this.label = label;
            this.count = count;
            this.index = index;
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            boolean active = tab == index;
            boolean hot = contains(mx, my);
            if (hot) ui.cursor(CursorTypes.POINTING_HAND);
            ui.round(x, y, width, height, ui.smallRadius(), active ? ui.theme.selected() : hot ? ui.theme.hover() : 0x10FFFFFF);
            String c = String.valueOf(count);
            int cw = ui.width(c);
            int room = Math.max(8, width - 12 - cw); // three tabs: the longest label can run out of room
            String shown = ui.width(label) <= room ? label : ui.ellipsize(label, room);
            int tw = ui.width(shown) + 6 + cw;
            int tx = x + Math.max(4, (width - tw) / 2);
            tx += ui.text(shown, tx, y + 5, active ? ui.theme.text() : ui.theme.dim()) + 6;
            ui.text(c, tx, y + 5, active ? ui.theme.accent() : Colors.mulAlpha(ui.theme.dim(), 0.8f));
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (button != 0 || !contains(mx, my)) return false;
            tab = index;
            rebuild();
            return true;
        }
    }

    /** One of the Route tab's tools, under the tabs: what a click on the map adds. */
    private final class ToolChip extends Widget {
        private final ElytraPlan.Tool tool;

        ToolChip(int x, int y, int w, ElytraPlan.Tool tool) {
            bounds(x, y, w, 16);
            this.tool = tool;
        }

        private int color() {
            return switch (tool) {
                case GOAL -> ElytraPlan.GOAL_COLOR;
                case PATH -> ElytraPlan.PATH_COLOR;
                case AREA -> ElytraPlan.AREA_COLOR;
            };
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            boolean active = ElytraPlan.tool() == tool;
            boolean hot = contains(mx, my);
            if (hot) ui.cursor(CursorTypes.POINTING_HAND);
            ui.round(x, y, width, height, ui.smallRadius(), active ? ui.theme.selected() : hot ? ui.theme.hover() : 0x10FFFFFF);
            if (active) ui.border(x, y, width, height, ui.smallRadius(), Colors.withAlpha(color(), 0x80));
            int tw = ui.width(tool.label) + 9;
            int tx = x + Math.max(4, (width - tw) / 2);
            ui.round(tx, y + 6, 4, 4, 2, active ? color() : Colors.mulAlpha(color(), 0.55f));
            ui.text(tool.label, tx + 9, y + 4, active ? ui.theme.text() : ui.theme.dim());
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (button != 0 || !contains(mx, my)) return false;
            ElytraPlan.setTool(tool);
            routeDraw = true; // picking what to draw is asking to draw: the next click on the map adds it
            rebuild();
            return true;
        }
    }

    /** A point of the elytra plan in the Route tab: click to centre the map on it, trash to remove it. */
    private final class PlanRow extends Widget {
        private final String label, where;
        private final int color;
        private final Icon icon;
        private final double wx, wz;
        private final Runnable remove;

        PlanRow(int x, int y, int w, String label, String where, int color, Icon icon, double wx, double wz, Runnable remove) {
            bounds(x, y, w, 20);
            this.label = label;
            this.where = where;
            this.color = color;
            this.icon = icon;
            this.wx = wx;
            this.wz = wz;
            this.remove = remove;
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            boolean hot = contains(mx, my);
            boolean trashHot = hot && mx >= right() - 20;
            if (hot) ui.cursor(CursorTypes.POINTING_HAND);
            if (hot) ui.round(x, y, width, height, ui.smallRadius(), ui.theme.hover());
            ui.icon(icon, x + 6, y + 6, 8, color);
            int whereW = ui.width(where);
            ui.text(ui.ellipsize(label, Math.max(10, width - 44 - whereW)), x + 19, y + 6, ui.theme.text());
            ui.textRight(where, right() - 22, y + 6, Colors.mulAlpha(ui.theme.dim(), 0.85f));
            ui.icon(Icon.TRASH, right() - 14, y + 6, 8, trashHot ? 0xFFFF8A95 : Colors.mulAlpha(ui.theme.dim(), 0.7f));
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (!contains(mx, my)) return false;
            if (mx >= right() - 20) remove.run();
            else goTo(wx, wz);
            return true;
        }
    }

    /** A base, stash or structure in the sidebar. Click: center on it. Right-click: actions. */
    private final class FindRow extends Widget {
        private final MapStore.Mark mark;

        FindRow(int x, int y, int w, MapStore.Mark mark) {
            bounds(x, y, w, 28);
            this.mark = mark;
        }

        private int color() {
            if (mark.explored()) return MapRenderer.EXPLORED;
            return switch (mark.kind()) {
                case "base" -> MapRenderer.BASE;
                case "stash" -> MapRenderer.STASH;
                default -> mark.color() | 0xFF000000;
            };
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            boolean hot = contains(mx, my);
            boolean lit = BaseFinds.isHighlighted(mark);
            if (hot) ui.cursor(CursorTypes.POINTING_HAND);
            if (hot || lit) ui.round(x, y, width, height, ui.smallRadius(), lit ? ui.theme.selected() : ui.theme.hover());
            int c = color();
            Icon icon = switch (mark.kind()) {
                case "base" -> Icon.RADAR;
                case "stash" -> Icon.GRID;
                default -> Icon.PIN;
            };
            ui.round(x + 5, y + 6, 16, 16, 4, Colors.withAlpha(c, 0x30));
            ui.icon(icon, x + 9, y + 10, 8, c);
            String title = mark.kind().equals("structure") ? mark.label() : (mark.kind().equals("base") ? "Base" : "Stash");
            String sub = mark.kind().equals("structure") ? "" : mark.label().replaceFirst("^(Base|Stash): ", "");
            int dist = mc().player != null ? (int) Math.sqrt(Math.pow(mark.x() - mc().player.getX(), 2) + Math.pow(mark.z() - mc().player.getZ(), 2)) : 0;
            String distText = dist >= 1000 ? String.format(Locale.ROOT, "%.1fk", dist / 1000.0) : dist + "m";
            int right = right() - 6;
            ui.textRight(distText, right, y + 5, ui.theme.dim());
            ui.text(ui.ellipsize(title, width - 36 - ui.width(distText) - 8), x + 27, y + 5, mark.explored() ? ui.theme.dim() : ui.theme.text());
            String second = (sub.isEmpty() ? "" : sub + " · ") + mark.x() + " " + mark.z() + (mark.explored() ? " · explored" : "");
            ui.text(ui.ellipsize(second, width - 34), x + 27, y + 16, Colors.mulAlpha(ui.theme.dim(), 0.85f));
            if (lit) ui.icon(Icon.EYE, right - 9, y + 16, 7, ui.theme.accent());
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (!contains(mx, my)) return false;
            if (button == 0) goTo(mark.x() + 0.5, mark.z() + 0.5);
            else if (button == 1) markMenu(mark).openAt(ui, (int) mx, (int) (my - ui.offsetY), width(), height());
            return true;
        }

        private int width() {
            return WorldMapScreen.this.width;
        }

        private int height() {
            return WorldMapScreen.this.height;
        }
    }

    /** A waypoint in the sidebar: rename in place, click the flag to center, trash to delete. */
    private final class WaypointRow extends Widget {
        private Waypoints.Waypoint wp;
        private final TextField name;

        WaypointRow(int x, int y, int w, Waypoints.Waypoint wp) {
            bounds(x, y, w, 22);
            this.wp = wp;
            this.name = new TextField(x + 24, y + 3, w - 80, 16, wp.name(), "Name", 32).noBackground()
                    .onChange(s -> this.wp = Waypoints.rename(this.wp, s));
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            boolean hot = contains(mx, my);
            if (hot || ui.isFocused(name)) ui.round(x, y, width, height, ui.smallRadius(), ui.theme.hover());
            boolean flagHot = mx >= x && mx < x + 22 && my >= y && my < bottom();
            if (flagHot) ui.cursor(CursorTypes.POINTING_HAND);
            ui.icon(Icon.FLAG, x + 8, y + 7, 8, wp.color());
            name.render(ui, mx, my);
            int dist = mc().player != null ? (int) Math.sqrt(Math.pow(wp.x() - mc().player.getX(), 2) + Math.pow(wp.z() - mc().player.getZ(), 2)) : 0;
            String d = dist >= 1000 ? String.format(Locale.ROOT, "%.1fk", dist / 1000.0) : dist + "m";
            ui.textRight(d, right() - 22, y + 7, ui.theme.dim());
            boolean trashHot = mx >= right() - 18 && mx < right() && my >= y && my < bottom();
            if (trashHot) ui.cursor(CursorTypes.POINTING_HAND);
            ui.icon(Icon.TRASH, right() - 14, y + 7, 8, trashHot ? 0xFFFF8A95 : Colors.mulAlpha(ui.theme.dim(), 0.7f));
            if (flagHot) ui.tooltip(this, "Center the map on " + wp.name() + " (" + wp.x() + " " + wp.y() + " " + wp.z() + ")");
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (!contains(mx, my)) return false;
            if (mx >= right() - 18) {
                Waypoints.remove(wp);
                rebuild();
                return true;
            }
            if (name.mouseClicked(ui, mx, my, button)) return true;
            goTo(wp.x() + 0.5, wp.z() + 0.5);
            return true;
        }

        @Override
        public boolean keyPressed(Ui ui, int key, int modifiers) {
            return name.keyPressed(ui, key, modifiers);
        }
    }
}
