package dev.erebus.client.gui.bedwars;

import static dev.erebus.client.gui.bedwars.IntelGraphics.ACCENT;
import static dev.erebus.client.gui.bedwars.IntelGraphics.BORDER;
import static dev.erebus.client.gui.bedwars.IntelGraphics.DIAMOND;
import static dev.erebus.client.gui.bedwars.IntelGraphics.EMERALD;
import static dev.erebus.client.gui.bedwars.IntelGraphics.FAINT;
import static dev.erebus.client.gui.bedwars.IntelGraphics.GOLD;
import static dev.erebus.client.gui.bedwars.IntelGraphics.GOOD;
import static dev.erebus.client.gui.bedwars.IntelGraphics.MAP_BG;
import static dev.erebus.client.gui.bedwars.IntelGraphics.MAP_BG_2;
import static dev.erebus.client.gui.bedwars.IntelGraphics.MUTED;
import static dev.erebus.client.gui.bedwars.IntelGraphics.TEXT;
import static dev.erebus.client.gui.bedwars.IntelGraphics.ago;
import static dev.erebus.client.gui.bedwars.IntelGraphics.alpha;
import static dev.erebus.client.gui.bedwars.IntelGraphics.lifeText;
import static dev.erebus.client.gui.bedwars.IntelGraphics.panel;
import static dev.erebus.client.gui.bedwars.IntelGraphics.stack;
import static dev.erebus.client.gui.bedwars.IntelGraphics.swordText;
import static dev.erebus.client.gui.bedwars.IntelGraphics.team;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.widget.Widget;
import dev.erebus.client.map.MapRenderer;
import dev.erebus.client.map.MapStore;
import dev.erebus.client.module.misc.BedwarsIntel;
import dev.erebus.client.module.misc.bedwars.BedwarsTexts;
import dev.erebus.client.module.misc.bedwars.GearReader;
import dev.erebus.client.module.misc.bedwars.GeneratorIntel;
import dev.erebus.client.module.misc.bedwars.IntelModel;
import dev.erebus.client.module.misc.bedwars.IntelText;
import dev.erebus.client.module.misc.bedwars.PlayerIntel;
import dev.erebus.client.module.misc.bedwars.PlayerSkill;
import dev.erebus.client.module.misc.bedwars.TeamAnalysis;
import dev.erebus.client.module.misc.bedwars.TeamColors;
import dev.erebus.client.module.misc.bedwars.TeamIntel;
import dev.erebus.client.module.render.bedesp.BedEspRules;
import dev.erebus.client.render.Render2D;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.util.Colors;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * The tactical map of the Bedwars Intel board. Frames every known bed, generator, player and yourself, lets the
 * reader drag to pan and scroll to zoom around the cursor, and draws the recorded world map underneath when the Map
 * module has terrain for the area. Layer chips and zoom buttons sit inside the map; hovering a marker shows its
 * details, clicking a player opens their dossier, and clicking a bed opens its full defence readout.
 */
public final class IntelMapPanel extends Widget {
    private static final int KIND_PLAYER = 0;
    private static final int KIND_BED = 1;
    private static final int KIND_GEN = 2;

    /** Hover details for the screen's floating card; clickHint is null when the marker has no click action. */
    public record MapHover(String title, String subtitle, List<String> lines, int color, String clickHint) {
    }

    private record Hit(int kind, String name, double sx, double sy, int color) {
    }

    private record Chip(String key, int x, int y, int w, int h) {
    }

    private record BedMark(TeamIntel team, double wx, double wz, double sx, double sy, int color, boolean alive) {
    }

    private record GenMark(GeneratorIntel gen, String key, double wx, double wz, double sx, double sy, int color) {
    }

    private record PlayerMark(PlayerIntel p, double wx, double wz, double sx, double sy, int color, boolean stale,
                              boolean dead) {
    }

    private final IntelSheetScreen owner;
    private boolean showBeds = true;
    private boolean showGenerators = true;
    private boolean showPlayers = true;
    private boolean showGrid = true;
    private double zoom = 1;
    private double panX;
    private double panY;
    private TacticalMapView.Base base;
    private boolean dragging;
    private boolean moved;
    private double pressX, pressY, lastX, lastY;
    private long lastClickAt;
    private double lastClickX, lastClickY;
    private final List<Hit> hits = new ArrayList<>();
    private final List<Chip> chips = new ArrayList<>();
    private int[] plusRect, minusRect, fitRect;
    private MapHover hover;

    public IntelMapPanel(IntelSheetScreen owner, int x, int y, int w, int h) {
        this.owner = owner;
        bounds(x, y, Math.max(1, w), Math.max(1, h));
    }

    public MapHover hover() {
        return hover;
    }

    /** Fits the view to everything known again. */
    public void resetView() {
        zoom = 1;
        panX = 0;
        panY = 0;
    }

    /** Zooms in or out around the middle of the map, for the keyboard shortcuts. */
    public void zoomStep(double factor) {
        zoomBy(factor, x + width / 2.0, y + height / 2.0);
    }

    // ------------------------------------------------------------------------------------------------ render

    @Override
    public void render(Ui ui, int mx, int my) {
        long now = System.currentTimeMillis();
        IntelModel model = BedwarsIntel.model();
        Minecraft mc = Minecraft.getInstance();
        Vec3 ownPos = mc.player != null ? mc.player.position() : null;
        String ownName = mc.player != null ? mc.player.getGameProfile().name() : null;
        float ownYaw = mc.player != null ? mc.player.getYRot() : 0f;
        hits.clear();
        chips.clear();
        plusRect = minusRect = fitRect = null;
        hover = null;

        List<TacticalMapView.Point> points = new ArrayList<>();
        if (ownPos != null) points.add(new TacticalMapView.Point(ownPos.x, ownPos.z));
        if (model != null) {
            for (TeamIntel t : model.teams()) {
                if (t.bedPos != null) {
                    BlockPos bp = t.bedPos.value();
                    points.add(new TacticalMapView.Point(bp.getX() + 0.5, bp.getZ() + 0.5));
                }
            }
            for (GeneratorIntel g : model.generators.values()) {
                points.add(new TacticalMapView.Point(g.pos.getX() + 0.5, g.pos.getZ() + 0.5));
            }
            for (PlayerIntel p : model.allPlayers()) {
                if (p.pos != null && plotted(p) && !p.name.equalsIgnoreCase(ownName)) {
                    points.add(new TacticalMapView.Point(p.pos.value().x, p.pos.value().z));
                }
            }
        }
        base = TacticalMapView.fit(points, width, height, 46, 64);
        double scale = base.scale() * zoom;
        TacticalMapView.Point center = TacticalMapView.worldAt(base, x + width / 2.0, y + height / 2.0,
                x, y, width, height, panX, panY, zoom);

        boolean terrain = MapStore.ready();
        if (terrain) {
            MapRenderer.Layers none = new MapRenderer.Layers();
            none.bases = false;
            none.stashes = false;
            none.storage = false;
            none.spawners = false;
            none.players = false;
            none.structures = false;
            none.waypoints = false;
            none.predicted = false;
            none.chunkGrid = false;
            MapRenderer.draw(ui.g, x, y, width, height, center.x(), center.z(), scale, 0, none, null);
            ui.g.fill(x, y, x + width, y + height, 0x99060C15);
        } else {
            ui.g.fillGradient(x, y, x + width, y + height, MAP_BG, MAP_BG_2);
        }
        ui.g.enableScissor(x, y, x + width, y + height);
        if (showGrid) drawGrid(ui, center.x(), center.z(), scale, terrain);

        List<BedMark> beds = new ArrayList<>();
        if (model != null && showBeds) {
            for (TeamIntel t : model.teams()) {
                if (t.bedPos == null) continue;
                BlockPos bp = t.bedPos.value();
                double wx = bp.getX() + 0.5, wz = bp.getZ() + 0.5;
                double sx = toSx(wx), sy = toSy(wz);
                int color = team(t);
                boolean alive = t.bed == null || t.bed.value() == BedwarsTexts.Status.BED;
                beds.add(new BedMark(t, wx, wz, sx, sy, color, alive));
            }
        }
        List<GenMark> gens = new ArrayList<>();
        if (model != null && showGenerators) {
            for (Map.Entry<String, GeneratorIntel> e : model.generators.entrySet()) {
                GeneratorIntel g = e.getValue();
                double wx = g.pos.getX() + 0.5, wz = g.pos.getZ() + 0.5;
                int color = g.type.startsWith("Emerald") ? EMERALD : DIAMOND;
                gens.add(new GenMark(g, e.getKey(), wx, wz, toSx(wx), toSy(wz), color));
            }
        }
        List<PlayerMark> players = new ArrayList<>();
        if (model != null && showPlayers) {
            for (PlayerIntel p : model.allPlayers()) {
                if (p.pos == null || !plotted(p) || p.name.equalsIgnoreCase(ownName)) continue;
                Vec3 pos = p.pos.value();
                int color = p.team != null && model.team(p.team) != null ? team(model.team(p.team))
                        : TeamColors.of(p.team);
                boolean stale = now - p.pos.seenAt() > 15_000;
                boolean dead = p.life != null && p.life.value() != PlayerIntel.Life.ALIVE;
                players.add(new PlayerMark(p, pos.x, pos.z, toSx(pos.x), toSy(pos.z), color, stale, dead));
            }
        }

        // player hits first, so a player standing on a bed or generator wins the pointer
        for (PlayerMark m : players) hits.add(new Hit(KIND_PLAYER, m.p.name, m.sx, m.sy, m.color));
        for (BedMark m : beds) hits.add(new Hit(KIND_BED, m.team.name, m.sx, m.sy, m.color));
        for (GenMark m : gens) hits.add(new Hit(KIND_GEN, m.key, m.sx, m.sy, m.color));

        Hit hovered = null;
        if (contains(mx, my) && !dragging) {
            double best = 13;
            for (Hit h : hits) {
                double d = Math.hypot(h.sx - mx, h.sy - my);
                if (d <= best) {
                    best = d;
                    hovered = h;
                }
            }
        }
        if (hovered != null && model != null) hover = describe(hovered, model, now, ownPos);

        // links from players to their team's bed, then soft glows under the bed markers
        if (model != null) {
            for (PlayerMark m : players) {
                if (m.dead || m.p.team == null) continue;
                TeamIntel t = model.team(m.p.team);
                if (t == null || t.bedPos == null || !t.bedAlive()) continue;
                BedMark bed = findBed(beds, t.name);
                if (bed != null) drawLine(ui.g, m.sx, m.sy, bed.sx, bed.sy, alpha(m.color, 0x24), 1);
            }
        }
        for (BedMark m : beds) {
            Render2D.circle(ui.g, (int) Math.round(m.sx), (int) Math.round(m.sy), 24, alpha(m.color, 0x10));
            Render2D.circle(ui.g, (int) Math.round(m.sx), (int) Math.round(m.sy), 15, alpha(m.color, 0x18));
        }

        List<int[]> claimed = new ArrayList<>();
        // First reserve every marker body so no label covers an icon; then place "You" before the rest so the
        // other labels move aside for it.
        double ownSx = 0, ownSy = 0;
        boolean ownNear = false;
        if (ownPos != null) {
            ownSx = toSx(ownPos.x);
            ownSy = toSy(ownPos.z);
            ownNear = nearView(ownSx, ownSy, 30);
            if (ownNear) claimed.add(markerBox(ownSx, ownSy, 10));
        }
        for (BedMark m : beds) claimed.add(markerBox(m.sx, m.sy, 9));
        for (GenMark m : gens) claimed.add(markerBox(m.sx, m.sy, 8));
        for (PlayerMark m : players) claimed.add(markerBox(m.sx, m.sy, 4));
        boolean anyData = model != null && (!model.generators.isEmpty() || !model.teams().isEmpty());
        if (model != null && !anyData) {
            for (PlayerIntel p : model.allPlayers()) {
                if (p.pos != null && plotted(p)) anyData = true;
            }
        }
        drawEmptyState(ui, model, ownPos, !anyData);

        // markers under all labels: beds, generators, players, then you with pulsing rings and view arrow
        for (BedMark m : beds) {
            if (nearView(m.sx, m.sy, 22)) drawBedMarker(ui, m);
        }
        for (GenMark m : gens) {
            if (nearView(m.sx, m.sy, 22)) drawGenMarker(ui, m, now);
        }
        for (PlayerMark m : players) {
            if (!nearView(m.sx, m.sy, 20)) continue;
            drawPlayerMarker(ui, m, isSelected(m.p.name), hovered != null && hovered.kind == KIND_PLAYER
                    && hovered.name.equalsIgnoreCase(m.p.name));
        }
        if (ownNear) {
            double phase = (now % 1900) / 1900.0;
            for (int i = 0; i < 2; i++) {
                double p = (phase + i * 0.5) % 1.0;
                int r = (int) Math.round(11 + p * 16);
                Render2D.roundRectBorder(ui.g, (int) Math.round(ownSx) - r, (int) Math.round(ownSy) - r, r * 2,
                        r * 2, r, alpha(ACCENT, (int) Math.round(90 * (1 - p))));
            }
            drawOwnMarker(ui, ownSx, ownSy, ownYaw);
        }

        // labels: you first, then generators, beds and players
        String wanted = owner.selectedPlayer();
        boolean selfSelected = wanted != null && ownName != null && wanted.equalsIgnoreCase(ownName);
        if (ownNear && !selfSelected) {
            if (!drawLabelNear(ui, "You", ownSx, ownSy, 13, ACCENT, TEXT, claimed, false)) {
                drawLabel(ui, "You", ownSx, ownSy + 13, ACCENT, TEXT, claimed, true);
            }
        }
        for (GenMark m : gens) {
            if (!nearView(m.sx, m.sy, 22) || isHovered(hovered, KIND_GEN, m.key)) continue;
            drawLabelNear(ui, IntelText.generator(m.gen, now), m.sx, m.sy, 14, m.color, TEXT, claimed, false);
        }
        for (BedMark m : beds) {
            if (!nearView(m.sx, m.sy, 22) || isHovered(hovered, KIND_BED, m.team.name)
                    || isSelectedBed(m.team.name)) {
                continue;
            }
            drawLabelNear(ui, bedLabel(m), m.sx, m.sy, 15, m.color, m.alive ? TEXT : MUTED, claimed, false);
        }
        boolean nameAll = players.size() <= 10;
        if (nameAll) {
            for (PlayerMark m : players) {
                if (isSelected(m.p.name) || isHovered(hovered, KIND_PLAYER, m.p.name) || !nearView(m.sx, m.sy, 20)) {
                    continue;
                }
                String name = m.p.name;
                if (m.dead && m.p.life != null) {
                    name += switch (m.p.life.value()) {
                        case FINAL -> " · final";
                        case RESPAWNING -> " · respawning";
                        default -> " · dead";
                    };
                }
                drawLabelNear(ui, name, m.sx, m.sy, 10, m.color, m.dead ? FAINT : m.stale ? MUTED : TEXT,
                        claimed, false);
            }
        }

        // selected player's ring, then the hovered marker's ring and label on top of everything
        PlayerMark selected = null;
        boolean selfOnMap = selfSelected && ownPos != null && nearView(toSx(ownPos.x), toSy(ownPos.z), 24);
        if (selfOnMap) {
            double ox = toSx(ownPos.x), oy = toSy(ownPos.z);
            drawSelectionRing(ui, ox, oy, now);
            drawLabel(ui, "You", ox, oy - 24, ACCENT, TEXT, claimed, true);
        } else if (wanted != null && model != null) {
            PlayerIntel p = model.player(wanted);
            if (p != null && p.pos != null && plotted(p)) {
                for (PlayerMark m : players) {
                    if (m.p.name.equalsIgnoreCase(wanted)) selected = m;
                }
            }
        }
        if (selected != null && nearView(selected.sx, selected.sy, 24)) {
            drawSelectionRing(ui, selected.sx, selected.sy, now);
            drawLabel(ui, selected.p.name, selected.sx, selected.sy - 24, ACCENT, TEXT, claimed, true);
        }
        String wantedBed = owner.selectedBed();
        if (wantedBed != null) {
            for (BedMark m : beds) {
                if (!m.team.name.equalsIgnoreCase(wantedBed) || !nearView(m.sx, m.sy, 24)) continue;
                drawSelectionRing(ui, m.sx, m.sy, now);
                drawLabel(ui, bedLabel(m), m.sx, m.sy - 26, ACCENT, TEXT, claimed, true);
            }
        }
        if (hovered != null && nearView(hovered.sx, hovered.sy, 46)) {
            int r = 14;
            Render2D.roundRectBorder(ui.g, (int) Math.round(hovered.sx) - r, (int) Math.round(hovered.sy) - r,
                    r * 2, r * 2, r, alpha(hovered.color, 0xE0));
            String title = hover == null ? "" : hover.title();
            if (!title.isEmpty()) drawLabel(ui, title, hovered.sx, hovered.sy - 25, hovered.color, TEXT, claimed, true);
        }

        drawControls(ui, scale, mx, my);
        drawCompass(ui);
        if (width >= 360) drawScale(ui, scale);
        drawCoords(ui, mx, my, ownPos);
        ui.g.disableScissor();
        if (contains(mx, my)) ui.cursor(hover != null ? CursorTypes.POINTING_HAND
                : dragging ? CursorTypes.RESIZE_ALL : CursorTypes.ARROW);
    }

    private void drawSelectionRing(Ui ui, double sx, double sy, long now) {
        double pulse = 0.5 + 0.5 * Math.sin(now / 180.0);
        int r = (int) Math.round(12 + pulse * 3);
        Render2D.roundRectBorder(ui.g, (int) Math.round(sx) - r, (int) Math.round(sy) - r, r * 2, r * 2, r,
                0xE010141C);
        Render2D.roundRectBorder(ui.g, (int) Math.round(sx) - r + 1, (int) Math.round(sy) - r + 1, r * 2 - 2,
                r * 2 - 2, r - 1, ACCENT);
    }

    private void drawGrid(Ui ui, double cx, double cz, double scale, boolean terrain) {
        double step = 16;
        while (step * scale < 40) step *= 2;
        while (step * scale > 140 && step > 16) step /= 2;
        double left = cx - (width / 2.0) / scale, right = cx + (width / 2.0) / scale;
        double top = cz - (height / 2.0) / scale, bottom = cz + (height / 2.0) / scale;
        int faint = terrain ? 0x14A8D8FF : 0x18A8D8FF;
        int bright = terrain ? 0x24A8D8FF : 0x2CA8D8FF;
        long n0 = Math.round(Math.ceil(left / step));
        for (double wx = Math.ceil(left / step) * step; wx <= right; wx += step, n0++) {
            int sx = (int) Math.round(toSx(wx));
            ui.g.fill(sx, y, sx + 1, y + height, n0 % 4 == 0 ? bright : faint);
        }
        long m0 = Math.round(Math.ceil(top / step));
        for (double wz = Math.ceil(top / step) * step; wz <= bottom; wz += step, m0++) {
            int sy = (int) Math.round(toSy(wz));
            ui.g.fill(x, sy, x + width, sy + 1, m0 % 4 == 0 ? bright : faint);
        }
    }

    private void drawEmptyState(Ui ui, IntelModel model, Vec3 ownPos, boolean empty) {
        if (!empty) return;
        int w = Math.min(292, width - 24);
        List<String> lines = ui.wrap("Teams, beds, players and generators appear here as they are seen. "
                + "Turn Bedwars Intel on and join a match.", w - 24);
        int h = 44 + lines.size() * 11;
        int bx = x + (width - w) / 2, by = y + (height - h) / 2;
        Render2D.roundRect(ui.g, bx, by, w, h, 10, 0xDD0B1420);
        Render2D.roundRectBorder(ui.g, bx, by, w, h, 10, BORDER);
        ui.icon(Icon.RADAR, bx + 12, by + 11, 12, ACCENT);
        ui.textBold(model == null ? "Bedwars Intel is off" : "Waiting for a match", bx + 30, by + 12, TEXT);
        int ly = by + 28;
        for (String line : lines) {
            ui.textCentered(line, bx + w / 2, ly, MUTED);
            ly += 11;
        }
        if (ownPos != null && model != null) {
            ui.textCentered("You are mapped at " + Math.round(ownPos.x) + ", " + Math.round(ownPos.z),
                    bx + w / 2, by + h - 12, FAINT);
        }
    }

    private static String bedLabel(BedMark m) {
        boolean out = m.team.bed != null && m.team.bed.value() == BedwarsTexts.Status.OUT;
        return m.team.name + (m.alive ? " bed" : out ? " · out" : " · broken");
    }

    private void drawBedMarker(Ui ui, BedMark m) {
        int sx = (int) Math.round(m.sx), sy = (int) Math.round(m.sy);
        Render2D.circle(ui.g, sx, sy, 12, 0xEE0A121D);
        Render2D.roundRectBorder(ui.g, sx - 12, sy - 12, 24, 24, 12, alpha(m.color, m.alive ? 0xFF : 0x80));
        String dye = TeamColors.bedDye(m.team.name);
        ItemStack item = dye == null ? ItemStack.EMPTY : stack("minecraft:" + dye + "_bed");
        if (!item.isEmpty()) {
            IntelGraphics.item(ui, item, sx - 8, sy - 8);
            if (!m.alive) {
                drawLine(ui.g, sx - 8, sy - 8, sx + 8, sy + 8, 0xE0080C12, 4);
                drawLine(ui.g, sx - 8, sy - 8, sx + 8, sy + 8, Colors.contrastText(m.color), 2);
            }
        } else {
            String letter = TeamColors.initial(m.team.name);
            ui.textBold(letter, sx - ui.widthBold(letter) / 2, sy - 4, m.color);
        }
        if (!m.alive) {
            Render2D.circle(ui.g, sx + 8, sy - 8, 4, 0xFF16202D);
            drawLine(ui.g, sx + 6, sy - 10, sx + 10, sy - 6, Colors.contrastText(m.color), 1);
            drawLine(ui.g, sx + 6, sy - 6, sx + 10, sy - 10, Colors.contrastText(m.color), 1);
        }
    }

    private void drawGenMarker(Ui ui, GenMark m, long now) {
        int sx = (int) Math.round(m.sx), sy = (int) Math.round(m.sy);
        boolean soon = m.gen.seconds >= 0 && m.gen.fresh(now, 15_000) && m.gen.remaining(now) <= 5;
        if (soon) {
            double pulse = (now % 900) / 900.0;
            int r = (int) Math.round(12 + pulse * 8);
            Render2D.roundRectBorder(ui.g, sx - r, sy - r, r * 2, r * 2, r, alpha(m.color, (int) (140 * (1 - pulse))));
        }
        Render2D.circle(ui.g, sx, sy, 11, 0xEE0A121D);
        Render2D.roundRectBorder(ui.g, sx - 11, sy - 11, 22, 22, 11, alpha(m.color, 0xE0));
        ItemStack item = stack(m.gen.type.startsWith("Emerald") ? "minecraft:emerald" : "minecraft:diamond");
        if (!item.isEmpty()) {
            IntelGraphics.item(ui, item, sx - 8, sy - 8);
        } else {
            String letter = m.gen.type.substring(0, 1);
            ui.textBold(letter, sx - ui.widthBold(letter) / 2, sy - 4, m.color);
        }
    }

    private void drawPlayerMarker(Ui ui, PlayerMark m, boolean selected, boolean hovered) {
        int sx = (int) Math.round(m.sx), sy = (int) Math.round(m.sy);
        int fill = m.dead ? alpha(m.color, 0x70) : m.stale ? alpha(m.color, 0xB0) : m.color;
        Render2D.circle(ui.g, sx, sy, 8, m.dead ? 0x99081018 : m.stale ? 0xA0081018 : 0xEE080F18);
        Render2D.circle(ui.g, sx, sy, 6, fill);
        if (selected || hovered) Render2D.roundRectBorder(ui.g, sx - 9, sy - 9, 18, 18, 9, alpha(TEXT, 0xD0));
        String letter = TeamColors.initial(m.p.name);
        ui.textBold(letter, sx - ui.widthBold(letter) / 2, sy - 4,
                m.dead ? alpha(Colors.contrastText(m.color), 0xB0) : Colors.contrastText(m.color));
        if (!m.dead && m.p.yaw != null) drawFacing(ui, m.sx, m.sy, m.p.yaw.value(), fill, 6, 4);
        if (m.dead) {
            Render2D.circle(ui.g, sx + 6, sy - 6, 4, 0xFF16202D);
            drawLine(ui.g, sx + 4, sy - 8, sx + 8, sy - 4, 0xFFEAF2FA, 1);
            drawLine(ui.g, sx + 4, sy - 4, sx + 8, sy - 8, 0xFFEAF2FA, 1);
        }
    }

    private void drawOwnMarker(Ui ui, double ox, double oy, float yaw) {
        int sx = (int) Math.round(ox), sy = (int) Math.round(oy);
        Render2D.circle(ui.g, sx, sy, 10, 0xF0081220);
        Render2D.roundRectBorder(ui.g, sx - 10, sy - 10, 20, 20, 10, ACCENT);
        drawFacing(ui, ox, oy, yaw, ACCENT, 4, 8);
    }

    /** A short pointer out from a marker in the way the player faces (Minecraft yaw 0 is +Z, south/down). */
    private void drawFacing(Ui ui, double sx, double sy, float yaw, int color, double from, double reach) {
        double rad = Math.toRadians(yaw);
        double dx = -Math.sin(rad), dy = Math.cos(rad);
        double px = -dy, py = dx;
        double tail = from, tip = from + reach;
        double tx = sx + dx * tip, ty = sy + dy * tip;
        drawLine(ui.g, sx + dx * tail, sy + dy * tail, tx, ty, 0xE0060A11, 4);
        drawLine(ui.g, sx + dx * tail, sy + dy * tail, tx, ty, color, 2);
        double bx1 = tx - dx * 4 + px * 3.5, by1 = ty - dy * 4 + py * 3.5;
        double bx2 = tx - dx * 4 - px * 3.5, by2 = ty - dy * 4 - py * 3.5;
        drawLine(ui.g, bx1, by1, tx, ty, 0xD0060A11, 3);
        drawLine(ui.g, bx2, by2, tx, ty, 0xD0060A11, 3);
        drawLine(ui.g, bx1, by1, tx, ty, color, 1);
        drawLine(ui.g, bx2, by2, tx, ty, color, 1);
    }

    private void drawControls(Ui ui, double scale, int mx, int my) {
        int controlY = y + 10;
        int right = x + width - 10;
        int pct = (int) Math.round(zoom * 100);
        String pctLabel = pct + "%";
        int pw = Math.max(38, ui.width(pctLabel) + 10);
        fitRect = new int[]{right - 18, controlY, 18, 18};
        int pctX = fitRect[0] - 4 - pw;
        plusRect = new int[]{pctX - 4 - 18, controlY, 18, 18};
        minusRect = new int[]{plusRect[0] - 4 - 18, controlY, 18, 18};
        int controlsLeft = minusRect[0];

        boolean below = width < 400;
        int cy = below ? controlY + 24 : controlY;
        int cx = x + 10;
        int chipsRight = below ? right : controlsLeft - 6;
        Object[][] defs = {{"beds", "Beds", showBeds, GOLD}, {"gens", "Generators", showGenerators, ACCENT},
                {"players", "Players", showPlayers, GOOD}, {"grid", "Grid", showGrid, MUTED}};
        for (Object[] d : defs) {
            String key = (String) d[0], label = (String) d[1];
            boolean on = (Boolean) d[2];
            int color = (Integer) d[3];
            int w = ui.width(label) + 21;
            if (cx + w > chipsRight && cx > x + 10) {
                cx = x + 10;
                cy += 20;
            }
            boolean hot = mx >= cx && mx < cx + w && my >= cy && my < cy + 16;
            int fill = on ? alpha(ACCENT, 0x2C) : hot ? 0xE0182434 : 0xC00A121D;
            int border = on ? alpha(ACCENT, 0x78) : BORDER;
            Render2D.roundRect(ui.g, cx, cy, w, 16, 8, fill);
            Render2D.roundRectBorder(ui.g, cx, cy, w, 16, 8, border);
            Render2D.circle(ui.g, cx + 9, cy + 8, 3, on ? color : alpha(color, 0x70));
            ui.text(label, cx + 15, cy + 4, on ? TEXT : MUTED);
            chips.add(new Chip(key, cx, cy, w, 16));
            cx += w + 5;
        }

        drawSmallButton(ui, mx, my, fitRect, Icon.TARGET, "Fit the map to everything known");
        drawSmallButton(ui, mx, my, plusRect, Icon.PLUS, "Zoom in");
        drawMinusButton(ui, mx, my, minusRect, "Zoom out");
        panel(ui, pctX, controlY, pw, 18, 6, 0xD20A121D, BORDER);
        ui.textCentered(pctLabel, pctX + pw / 2, controlY + 5, MUTED);
    }

    private void drawSmallButton(Ui ui, int mx, int my, int[] r, Icon icon, String tip) {
        boolean hot = mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
        panel(ui, r[0], r[1], r[2], r[3], 6, hot ? 0xE0182434 : 0xD20A121D, hot ? alpha(ACCENT, 0xA0) : BORDER);
        ui.icon(icon, r[0] + r[2] / 2f - 4, r[1] + r[3] / 2f - 4, 8, hot ? ACCENT : MUTED);
        if (hot) ui.tooltip(this, tip);
    }

    private void drawMinusButton(Ui ui, int mx, int my, int[] r, String tip) {
        boolean hot = mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
        panel(ui, r[0], r[1], r[2], r[3], 6, hot ? 0xE0182434 : 0xD20A121D, hot ? alpha(ACCENT, 0xA0) : BORDER);
        int cx = r[0] + r[2] / 2, cy = r[1] + r[3] / 2;
        ui.g.fill(cx - 4, cy, cx + 4, cy + 2, hot ? ACCENT : MUTED);
        if (hot) ui.tooltip(this, tip);
    }

    private void drawCompass(Ui ui) {
        int cx = x + width - 28, cy = y + 68;
        Render2D.circle(ui.g, cx, cy, 14, 0xCC08111C);
        Render2D.roundRectBorder(ui.g, cx - 14, cy - 14, 28, 28, 14, BORDER);
        ui.textBold("N", cx - ui.widthBold("N") / 2, cy - 11, ACCENT);
        ui.g.fill(cx, cy - 3, cx + 1, cy + 8, alpha(ACCENT, 0xB0));
        ui.g.fill(cx - 3, cy + 4, cx + 4, cy + 5, alpha(ACCENT, 0x80));
    }

    private void drawScale(Ui ui, double scale) {
        double blocks = 8;
        while (blocks * scale < 40) blocks *= 2;
        while (blocks * scale > 110 && blocks > 8) blocks /= 2;
        int px = Math.max(8, (int) Math.round(blocks * scale));
        String label = (int) blocks + " blocks";
        int w = px + ui.width(label) + 30;
        int bx = x + width - w - 10, by = y + height - 22;
        panel(ui, bx, by, w, 16, 6, 0xD20A121D, BORDER);
        int ly = by + 8;
        ui.g.fill(bx + 8, ly, bx + 8 + px, ly + 1, TEXT);
        ui.g.fill(bx + 8, ly - 3, bx + 9, ly + 4, TEXT);
        ui.g.fill(bx + 8 + px - 1, ly - 3, bx + 8 + px, ly + 4, TEXT);
        ui.text(label, bx + 8 + px + 8, by + 4, MUTED);
    }

    private void drawCoords(Ui ui, int mx, int my, Vec3 ownPos) {
        if (owner.detailOpen()) return; // the dossier or team review takes this corner
        if (base == null) return;
        String text;
        if (contains(mx, my)) {
            TacticalMapView.Point p = TacticalMapView.worldAt(base, mx, my, x, y, width, height, panX, panY, zoom);
            text = "X " + Math.round(p.x()) + "  ·  Z " + Math.round(p.z());
        } else if (ownPos != null) {
            text = "You  " + Math.round(ownPos.x) + ", " + Math.round(ownPos.y) + ", " + Math.round(ownPos.z);
        } else {
            return;
        }
        int w = ui.width(text) + 14;
        int bx = x + 10, by = y + height - 22;
        panel(ui, bx, by, w, 16, 6, 0xD20A121D, BORDER);
        ui.text(text, bx + 7, by + 4, TEXT);
    }

    private static boolean isHovered(Hit hovered, int kind, String name) {
        return hovered != null && hovered.kind == kind && hovered.name.equalsIgnoreCase(name);
    }

    private static int[] markerBox(double sx, double sy, int r) {
        int cx = (int) Math.round(sx), cy = (int) Math.round(sy);
        return new int[]{cx - r, cy - r, cx + r, cy + r};
    }

    private boolean drawLabel(Ui ui, String text, double cx, double top, int color, int textColor,
                              List<int[]> claimed, boolean force) {
        String shown = ui.ellipsize(text, Math.max(30, width - 24));
        int w = ui.width(shown) + 10;
        return drawLabelAt(ui, shown, w, (int) Math.round(cx - w / 2.0), (int) Math.round(top), color, textColor,
                claimed, force);
    }

    /** Tries the label below, above, right, then left of a marker, taking the first place that does not overlap. */
    private boolean drawLabelNear(Ui ui, String text, double cx, double cy, int gap, int color, int textColor,
                                  List<int[]> claimed, boolean force) {
        String shown = ui.ellipsize(text, Math.max(30, width - 24));
        int w = ui.width(shown) + 10;
        int lx = (int) Math.round(cx - w / 2.0);
        int h = 12;
        if (drawLabelAt(ui, shown, w, lx, (int) Math.round(cy + gap), color, textColor, claimed, force)) return true;
        if (drawLabelAt(ui, shown, w, lx, (int) Math.round(cy - gap - h), color, textColor, claimed, force)) {
            return true;
        }
        int sideY = (int) Math.round(cy - h / 2.0);
        if (drawLabelAt(ui, shown, w, (int) Math.round(cx + gap), sideY, color, textColor, claimed, force)) {
            return true;
        }
        return drawLabelAt(ui, shown, w, (int) Math.round(cx - gap - w), sideY, color, textColor, claimed, force);
    }

    private boolean drawLabelAt(Ui ui, String shown, int w, int lx, int ly, int color, int textColor,
                                List<int[]> claimed, boolean force) {
        int h = 12;
        lx = Math.max(x + 2, Math.min(x + width - w - 2, lx));
        if (ly < y + 2 || ly + h > y + height - 2) return false;
        if (!force) {
            for (int[] r : claimed) {
                if (lx - 2 < r[2] && lx + w + 2 > r[0] && ly - 2 < r[3] && ly + h + 2 > r[1]) return false;
            }
        }
        claimed.add(new int[]{lx - 2, ly - 2, lx + w + 2, ly + h + 2});
        Render2D.roundRect(ui.g, lx, ly, w, h, 6, 0xD80A121E);
        Render2D.roundRectBorder(ui.g, lx, ly, w, h, 6, alpha(color, 0x70));
        ui.textCentered(shown, lx + w / 2, ly + 2, textColor);
        return true;
    }

    private MapHover describe(Hit hit, IntelModel model, long now, Vec3 ownPos) {
        List<String> lines = new ArrayList<>();
        if (hit.kind == KIND_PLAYER) {
            PlayerIntel p = model.player(hit.name);
            if (p == null) return null;
            String teamName = p.team == null ? "No team" : p.team;
            if (p.gear != null) {
                GearReader.Gear g = p.gear.value();
                StringBuilder sb = new StringBuilder();
                sb.append(Character.toUpperCase(GearReader.armourName(g.armour()).charAt(0)))
                        .append(GearReader.armourName(g.armour()).substring(1)).append(" armour · ")
                        .append(swordText(p, g));
                if (g.sharpness() > 0) sb.append(" (Sharp ").append(g.sharpness()).append(")");
                if (g.protection() > 0) sb.append(" (Prot ").append(g.protection()).append(")");
                lines.add(sb.toString());
            } else if (p.life != null && p.life.value() == PlayerIntel.Life.FINAL) {
                lines.add("Final kill · carried items gone");
            } else if (p.life != null && p.life.value() == PlayerIntel.Life.DEAD) {
                lines.add("Dead · no gear seen");
            } else if (p.listed != null) {
                lines.add("Not seen in the world yet");
            }
            if (p.worn != null) {
                GearReader.Seen s = p.worn.value();
                String main = GearReader.itemName(s.mainHand()), off = GearReader.itemName(s.offHand());
                if (!main.equals("?") || !off.equals("?")) {
                    lines.add("Holding " + (main.equals("?") ? "nothing" : main)
                            + (off.equals("?") ? "" : " · off hand " + off));
                }
            }
            if (p.health != null) lines.add(String.format(Locale.ROOT, "%.1f HP", p.health.value()));
            if (p.kills + p.finals + p.deaths + p.bedBreaks > 0) {
                lines.add("K " + p.kills + " · FK " + p.finals + " · D " + p.deaths + " · Beds " + p.bedBreaks);
            }
            PlayerSkill.Assessment skill = PlayerSkill.assess(p, now);
            if (skill.confidence() > 0.05) {
                String habit = skill.habits().isEmpty() ? "" : " · " + skill.habits().get(0);
                lines.add("Skill " + skill.overall() + " " + skill.tier() + " · "
                        + Math.round(skill.confidence() * 100) + "% read" + habit);
            }
            if (p.pos != null) {
                Vec3 pos = p.pos.value();
                double dist = ownPos == null ? -1 : ownPos.distanceTo(pos);
                lines.add("X " + Math.round(pos.x) + " Y " + Math.round(pos.y) + " Z " + Math.round(pos.z)
                        + (dist >= 0 ? " · " + IntelText.distance(dist) : "") + " · seen "
                        + ago(p.pos.seenAt(), now));
            }
            return new MapHover(p.name, teamName + " · " + lifeText(p), lines, hit.color,
                    "Click for dossier");
        }
        if (hit.kind == KIND_BED) {
            TeamIntel t = model.team(hit.name);
            if (t == null) return null;
            String state = "Bed state unknown";
            if (t.bed != null) {
                state = switch (t.bed.value()) {
                    case BED -> "Bed standing";
                    case NO_BED -> t.brokenBy == null ? "Bed broken" : "Broken by " + t.brokenBy;
                    case OUT -> "Team eliminated";
                };
            }
            if (t.defence != null) {
                int layers = BedEspRules.defenceLayers(t.defence.value().layers());
                lines.add((layers == 0 ? "No measured defence" : layers + " defence layers") + " · seen "
                        + ago(t.defence.seenAt(), now));
            } else {
                lines.add("Defence not measured");
            }
            if (t.bedPos != null) {
                BlockPos bp = t.bedPos.value();
                lines.add("X " + bp.getX() + " Y " + bp.getY() + " Z " + bp.getZ() + " · seen "
                        + ago(t.bedPos.seenAt(), now));
            }
            if (t.playersLeft > 0 && t.bed != null && t.bed.value() == BedwarsTexts.Status.NO_BED) {
                lines.add(t.playersLeft + " players left");
            }
            if (!t.yours) {
                TeamAnalysis.AttackAdvice advice = TeamAnalysis.advise(t, model.yourTeam(), model, now);
                if (!advice.verdict().equals("Eliminated")) {
                    lines.add("Attack read: " + advice.verdict() + " (" + advice.score() + "/100)");
                }
            }
            return new MapHover(t.name + " bed", state, lines, hit.color, "Click for full defence");
        }
        GeneratorIntel g = model.generators.get(hit.name);
        if (g == null) return null;
        String tier = g.tier > 0 ? "Tier " + IntelText.roman(g.tier) : "Tier unknown";
        lines.add(tier);
        lines.add("X " + g.pos.getX() + " Y " + g.pos.getY() + " Z " + g.pos.getZ() + " · seen "
                + ago(g.seenAt, now));
        return new MapHover(g.type + " generator", IntelText.generator(g, now), lines, hit.color, null);
    }

    // ------------------------------------------------------------------------------------------------ input

    @Override
    public boolean drags(double mx, double my, boolean sideways) {
        return contains(mx, my);
    }

    @Override
    public boolean mouseClicked(Ui ui, double mx, double my, int button) {
        if (!contains(mx, my) || button != 0) return false;
        for (Chip c : chips) {
            if (mx >= c.x && mx < c.x + c.w && my >= c.y && my < c.y + c.h) {
                toggle(c.key);
                return true;
            }
        }
        if (hitRect(mx, my, plusRect)) {
            zoomBy(1.25, x + width / 2.0, y + height / 2.0);
            return true;
        }
        if (hitRect(mx, my, minusRect)) {
            zoomBy(1 / 1.25, x + width / 2.0, y + height / 2.0);
            return true;
        }
        if (hitRect(mx, my, fitRect)) {
            resetView();
            return true;
        }
        dragging = true;
        moved = false;
        pressX = lastX = mx;
        pressY = lastY = my;
        ui.capture(this);
        return true;
    }

    @Override
    public void mouseDragged(Ui ui, double mx, double my, int button) {
        if (!dragging) return;
        if (Math.hypot(mx - pressX, my - pressY) > 3) moved = true;
        if (moved) {
            panX += mx - lastX;
            panY += my - lastY;
            double limit = Math.max(width, height) * 3.0;
            panX = Math.max(-limit, Math.min(limit, panX));
            panY = Math.max(-limit, Math.min(limit, panY));
        }
        lastX = mx;
        lastY = my;
    }

    @Override
    public void mouseReleased(Ui ui, double mx, double my, int button) {
        if (!dragging) return;
        dragging = false;
        // pressed just beside an open view and let go over it
        if (moved || !contains(mx, my) || owner.covered((int) Math.floor(mx), (int) Math.floor(my))) return;
        Hit hit = hitAt(mx, my);
        if (hit != null && hit.kind == KIND_PLAYER) {
            owner.selectPlayer(hit.name);
            return;
        }
        if (hit != null && hit.kind == KIND_BED) {
            owner.selectBed(hit.name);
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastClickAt < 320 && Math.hypot(mx - lastClickX, my - lastClickY) < 6) {
            resetView();
        }
        lastClickAt = now;
        lastClickX = mx;
        lastClickY = my;
    }

    @Override
    public boolean mouseScrolled(Ui ui, double mx, double my, double amount) {
        if (!contains(mx, my) || base == null) return false;
        zoomBy(Math.pow(1.22, amount), mx, my);
        return true;
    }

    private void zoomBy(double factor, double cx, double cy) {
        if (base == null) return;
        double next = TacticalMapView.clampZoom(zoom * factor);
        if (next == zoom) return;
        double[] pan = TacticalMapView.zoomAround(base, cx, cy, x, y, width, height, panX, panY, zoom, next);
        zoom = next;
        panX = pan[0];
        panY = pan[1];
    }

    private void toggle(String key) {
        switch (key) {
            case "beds" -> showBeds = !showBeds;
            case "gens" -> showGenerators = !showGenerators;
            case "players" -> showPlayers = !showPlayers;
            default -> showGrid = !showGrid;
        }
    }

    private Hit hitAt(double mx, double my) {
        Hit best = null;
        double bestDist = 13;
        for (Hit h : hits) {
            double d = Math.hypot(h.sx - mx, h.sy - my);
            if (d < bestDist) {
                bestDist = d;
                best = h;
            }
        }
        return best;
    }

    private static boolean hitRect(double mx, double my, int[] r) {
        return r != null && mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
    }

    // ------------------------------------------------------------------------------------------------ helpers

    /** Any player with a last known position stays on the map; dead or respawning markers are dimmed and crossed. */
    private boolean plotted(PlayerIntel p) {
        return p.pos != null;
    }

    private boolean isSelected(String name) {
        String sel = owner.selectedPlayer();
        return sel != null && sel.equalsIgnoreCase(name);
    }

    private boolean isSelectedBed(String name) {
        String sel = owner.selectedBed();
        return sel != null && sel.equalsIgnoreCase(name);
    }

    private BedMark findBed(List<BedMark> beds, String teamName) {
        for (BedMark m : beds) {
            if (m.team.name.equalsIgnoreCase(teamName)) return m;
        }
        return null;
    }

    private double toSx(double wx) {
        return TacticalMapView.sx(base, wx, x, width, panX, zoom);
    }

    private double toSy(double wz) {
        return TacticalMapView.sy(base, wz, y, height, panY, zoom);
    }

    private boolean nearView(double sx, double sy, double margin) {
        return sx >= x - margin && sx <= x + width + margin && sy >= y - margin && sy <= y + height + margin;
    }

    /** An anti-aliased line in screen space, used for links and marker pointers. */
    private static void drawLine(GuiGraphicsExtractor g, double x1, double y1, double x2, double y2, int color, int thickness) {
        Render2D.line(g, x1, y1, x2, y2, color, thickness);
    }
}
