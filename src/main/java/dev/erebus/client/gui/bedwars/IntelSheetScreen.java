package dev.erebus.client.gui.bedwars;

import static dev.erebus.client.gui.bedwars.IntelGraphics.ACCENT;
import static dev.erebus.client.gui.bedwars.IntelGraphics.ACCENT_2;
import static dev.erebus.client.gui.bedwars.IntelGraphics.BORDER;
import static dev.erebus.client.gui.bedwars.IntelGraphics.BORDER_SOFT;
import static dev.erebus.client.gui.bedwars.IntelGraphics.DANGER;
import static dev.erebus.client.gui.bedwars.IntelGraphics.DIAMOND;
import static dev.erebus.client.gui.bedwars.IntelGraphics.EMERALD;
import static dev.erebus.client.gui.bedwars.IntelGraphics.FAINT;
import static dev.erebus.client.gui.bedwars.IntelGraphics.GOLD;
import static dev.erebus.client.gui.bedwars.IntelGraphics.GOOD;
import static dev.erebus.client.gui.bedwars.IntelGraphics.INSET;
import static dev.erebus.client.gui.bedwars.IntelGraphics.MUTED;
import static dev.erebus.client.gui.bedwars.IntelGraphics.PANEL;
import static dev.erebus.client.gui.bedwars.IntelGraphics.TEXT;
import static dev.erebus.client.gui.bedwars.IntelGraphics.WARN;
import static dev.erebus.client.gui.bedwars.IntelGraphics.ageShort;
import static dev.erebus.client.gui.bedwars.IntelGraphics.ago;
import static dev.erebus.client.gui.bedwars.IntelGraphics.alpha;
import static dev.erebus.client.gui.bedwars.IntelGraphics.armourIcon;
import static dev.erebus.client.gui.bedwars.IntelGraphics.bar;
import static dev.erebus.client.gui.bedwars.IntelGraphics.item;
import static dev.erebus.client.gui.bedwars.IntelGraphics.itemScaled;
import static dev.erebus.client.gui.bedwars.IntelGraphics.lifeColor;
import static dev.erebus.client.gui.bedwars.IntelGraphics.lifeText;
import static dev.erebus.client.gui.bedwars.IntelGraphics.panel;
import static dev.erebus.client.gui.bedwars.IntelGraphics.stack;
import static dev.erebus.client.gui.bedwars.IntelGraphics.swordIcon;
import static dev.erebus.client.gui.bedwars.IntelGraphics.swordText;
import static dev.erebus.client.gui.bedwars.IntelGraphics.team;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.UiScreen;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.gui.widget.Widget;
import dev.erebus.client.module.combat.FireballDeflect;
import dev.erebus.client.module.misc.BedwarsIntel;
import dev.erebus.client.module.misc.bedwars.BedwarsTexts;
import dev.erebus.client.module.misc.bedwars.Fact;
import dev.erebus.client.module.misc.bedwars.GearReader;
import dev.erebus.client.module.misc.bedwars.GeneratorIntel;
import dev.erebus.client.module.misc.bedwars.IntelModel;
import dev.erebus.client.module.misc.bedwars.IntelText;
import dev.erebus.client.module.misc.bedwars.PlayerIntel;
import dev.erebus.client.module.misc.bedwars.SheetCloseRules;
import dev.erebus.client.module.misc.bedwars.TeamColors;
import dev.erebus.client.module.misc.bedwars.TeamIntel;
import dev.erebus.client.module.misc.bedwars.ThreatRules;
import dev.erebus.client.module.movement.AntiVoid;
import dev.erebus.client.module.render.bedesp.BedEspRules;
import dev.erebus.client.render.Render2D;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.util.Colors;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/**
 * The Bedwars Intel board: a full-window command view of the current match. A large tactical map fills the left and
 * centre, showing beds, diamond and emerald generators, every player in view and yourself; the right column holds a
 * threat readout and a live roster of every team and player, and a dossier opens for the selected player. The bottom
 * of the map carries the live event feed. Clicking a player on the map or in the roster shows everything observed of
 * them: gear, held items, purchases, pickups, kills and where they were last seen. The board closes on I or Esc, and
 * by itself when Fireball Deflect or Anti Void needs the camera or the collector is turned off.
 */
public final class IntelSheetScreen extends UiScreen {
    private static final int HEADER = 42;
    private static final int FOOTER = 20;
    private static final int MARGIN = 8;
    private static final int GAP = 8;
    private static final int ROW_H = 34;

    private int mapX, mapY, mapW, mapH, mapViewH, feedH;
    private int sideX, sideY, sideW, sideH, summaryH, rosterY, rosterH;
    private IntelMapPanel map;
    private ScrollPanel rosterScroll;
    private RosterView roster;
    private String selectedPlayer;
    private final Set<String> collapsedTeams = new HashSet<>();
    private int[] dossierRect;
    private int[] dossierCloseRect;

    public IntelSheetScreen() {
        super(Component.literal("Bedwars Intel"));
    }

    String selectedPlayer() {
        return selectedPlayer;
    }

    void selectPlayer(String name) {
        if (name != null) selectedPlayer = name;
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

    @Override
    protected void build() {
        mapX = MARGIN;
        mapY = HEADER;
        mapH = Math.max(80, height - HEADER - FOOTER - 2);
        int avail = Math.max(200, width - MARGIN * 2 - GAP);
        sideW = Math.max(width >= 420 ? 170 : 140, Math.min(330, Math.round(width * 0.33f)));
        int minMap = Math.min(250, Math.max(120, avail / 2));
        if (avail - sideW < minMap) sideW = Math.max(110, avail - minMap);
        sideX = width - MARGIN - sideW;
        sideY = mapY;
        sideH = mapH;
        mapW = Math.max(100, sideX - GAP - mapX);
        feedH = Math.min(66, Math.max(34, mapH / 5));
        mapViewH = Math.max(40, mapH - feedH);
        summaryH = sideH >= 430 ? 150 : sideH >= 330 ? 124 : sideH >= 280 ? 114 : sideH >= 220 ? 100 : 78;
        rosterY = sideY + summaryH + 6;
        rosterH = Math.max(20, sideH - summaryH - 6);

        map = root.add(new IntelMapPanel(this, mapX + 1, mapY + 1, mapW - 2, mapViewH - 1));
        rosterScroll = root.add(new ScrollPanel(sideX, rosterY, sideW, rosterH).key("intel-roster"));
        rosterScroll.paddingBottom = 10;
        roster = rosterScroll.add(new RosterView(sideX, rosterY, sideW - 2, rosterScroll));
        root.add(new CloseButton(width - MARGIN - 20, 11, 20, 20));
    }

    @Override
    protected void renderFrame(Ui ui, int mx, int my) {
        long now = System.currentTimeMillis();
        IntelModel model = BedwarsIntel.model();
        Render2D.gradientV(ui.g, 0, 0, width, height, 0xFF0A111D, 0xFF05080E);
        drawHeader(ui, model, now);
        drawSidebarPanels(ui, model, now);
        drawMapBackdrop(ui, model, now);
        drawFooter(ui);
    }

    // ------------------------------------------------------------------------------------------------ header

    private void drawHeader(Ui ui, IntelModel model, long now) {
        Render2D.gradientV(ui.g, 0, 0, width, HEADER, 0xFF0C1626, 0xFF070C15);
        Render2D.gradientH(ui.g, 0, HEADER - 1, width, 1, alpha(ACCENT, 0xAA), alpha(ACCENT_2, 0x12));
        panel(ui, 10, 8, 26, 26, 8, alpha(ACCENT, 0x1E), alpha(ACCENT, 0x70));
        ui.icon(Icon.RADAR, 17, 15, 12, ACCENT);
        ui.textBold("Bedwars Intel", 44, 8, TEXT);
        boolean live = BedwarsIntel.inMatch();
        ui.text(live ? "Live match board" : "Waiting for BedWars data", 44, 21, live ? MUTED : FAINT);

        int pillX = 44 + ui.widthBold("Bedwars Intel") + 10;
        String state = live ? "LIVE" : "WAITING";
        int pillW = ui.width(state) + 22;
        int stateColor = live ? GOOD : GOLD;
        panel(ui, pillX, 9, pillW, 16, 8, alpha(stateColor, 0x20), alpha(stateColor, live ? 0x90 : 0x50));
        int pulse = live ? (int) Math.round(150 + 90 * (0.5 + 0.5 * Math.sin(now / 280.0))) : 140;
        Render2D.circle(ui.g, pillX + 8, 17, 3, alpha(stateColor, pulse));
        ui.text(state, pillX + 14, 13, live ? GOOD : MUTED);

        int right = width - MARGIN - 20 - 10;
        if (model != null && model.nextEvent != null) {
            BedwarsTexts.NextEvent ev = model.nextEvent.value();
            String countdown = IntelText.countdown(ev, model.nextEvent.seenAt(), now);
            int color = eventColor(ev.name());
            String label = ev.name();
            int w = Math.min(200, 28 + ui.width(label) + 12 + ui.widthBold(countdown) + 10);
            int ex = right - w, ey = 8;
            if (ex > pillX + pillW + 12) {
                panel(ui, ex, ey, w, 26, 8, 0xD90B1421, BORDER);
                item(ui, stack(eventItem(ev.name())), ex + 6, ey + 5);
                ui.text(ui.ellipsize(label, w - 28 - ui.widthBold(countdown) - 12), ex + 26, ey + 9, TEXT);
                ui.textRight(countdown, ex + w - 8, ey + 9, color);
                right = ex - 10;
            }
        }
        if (model != null) {
            int teams = model.teams().size();
            int known = model.allPlayers().size();
            int beds = 0, gens = model.generators.size();
            for (TeamIntel t : model.teams()) {
                if (t.bedPos != null) beds++;
            }
            String stats = teams + " teams  ·  " + known + " players  ·  " + beds + " beds  ·  " + gens + " gens";
            int sw = ui.width(stats);
            if (right - sw > pillX + pillW + 14) ui.textRight(stats, right, 16, MUTED);
        }
    }

    private static String eventItem(String name) {
        if (name.startsWith("Diamond")) return "minecraft:diamond";
        if (name.startsWith("Emerald")) return "minecraft:emerald";
        if (name.startsWith("Bed")) return "minecraft:red_bed";
        return "";
    }

    private static int eventColor(String name) {
        if (name.startsWith("Diamond")) return DIAMOND;
        if (name.startsWith("Emerald")) return EMERALD;
        if (name.startsWith("Bed")) return DANGER;
        return GOLD;
    }

    private void drawFooter(Ui ui) {
        int y = height - FOOTER;
        ui.rect(0, y, width, FOOTER, 0xF2070B12);
        ui.g.fill(0, y, width, y + 1, BORDER_SOFT);
        String hints = "I / Esc close   ·   Drag pan   ·   Scroll zoom   ·   Click a player for details   ·   "
                + "F fit   ·   + / - zoom";
        ui.text(ui.ellipsize(hints, width - 20), 10, y + 6, MUTED);
    }

    // ------------------------------------------------------------------------------------------------ sidebar

    private void drawSidebarPanels(Ui ui, IntelModel model, long now) {
        panel(ui, sideX, sideY, sideW, summaryH, 8, PANEL, BORDER);
        panel(ui, sideX, rosterY - 2, sideW, rosterH + 2, 8, 0xE60A121D, BORDER);
        drawSummary(ui, model, now);
    }

    private void drawSummary(Ui ui, IntelModel model, long now) {
        int pad = 10;
        int x = sideX + pad;
        int right = sideX + sideW - pad;
        int y = sideY + 8;
        ui.textBold("Threat readout", x, y, TEXT);
        if (model == null) {
            ui.text("Bedwars Intel is off", x, y + 18, MUTED);
            return;
        }
        if (model.teams().isEmpty()) {
            ui.text("No teams seen yet", x, y + 20, TEXT);
            List<String> lines = ui.wrap("Team lines from the sidebar fill the readout, the roster and the map.",
                    sideW - pad * 2);
            int ly = y + 32;
            for (String line : lines) {
                if (ly + 9 > sideY + summaryH - 6) break;
                ui.text(line, x, ly, MUTED);
                ly += 11;
            }
            return;
        }
        TeamIntel yours = model.yourTeam();
        Vec3 yourBed = yours != null && yours.bedPos != null ? Vec3.atCenterOf(yours.bedPos.value()) : null;
        List<ThreatRules.Score> scores = new ArrayList<>();
        ThreatRules.Score biggest = null;
        for (TeamIntel t : model.teams()) {
            ThreatRules.Score s = ThreatRules.score(t, yours, yourBed, now);
            scores.add(s);
            if (t.yours) continue;
            if (biggest == null || s.threat() > biggest.threat()) biggest = s;
        }
        int y2 = y + 15;
        if (biggest != null && biggest.threat() > 0) {
            int color = scoreColor(biggest.threat());
            ui.text("Biggest threat", x, y2, MUTED);
            String score = String.format(Locale.ROOT, "%.2f", biggest.threat());
            ui.textRight(score, right, y2, color);
            ui.textBold(ui.ellipsize(biggest.team(), sideW - pad * 2 - ui.width(score) - 8), x, y2 + 10,
                    teamColorOf(model, biggest.team()));
            bar(ui, x, y2 + 21, sideW - pad * 2, 4, biggest.threat(), color);
            ui.text("confidence " + Math.round(biggest.confidence() * 100) + "%", x, y2 + 28, FAINT);
        } else {
            ui.text("No enemy threat read yet", x, y2, MUTED);
            ui.text("More sightings raise confidence.", x, y2 + 12, FAINT);
        }
        int sepY = sideY + 63;
        ui.g.fill(x, sepY, right, sepY + 1, BORDER_SOFT);
        List<ThreatRules.Suggestion> suggestions = ThreatRules.suggest(scores, yours, model, now);
        int base = sepY + 5;
        int room = sideY + summaryH - base - 4;
        int count = room >= 24 ? Math.min(suggestions.size(), Math.max(1, room / 25)) : 0;
        for (int i = 0; i < count; i++) {
            ThreatRules.Suggestion s = suggestions.get(i);
            int color = suggestionColor(s.action());
            int sy = base + i * 25;
            String action = ui.ellipsize(s.action(), sideW - pad * 2 - 12);
            int aw = ui.width(action) + 12;
            panel(ui, x, sy, aw, 15, 7, alpha(color, 0x24), alpha(color, 0x70));
            ui.textBold(action, x + 6, sy + 3, color);
            String reason = ui.ellipsize(s.reason(), sideW - pad * 2 - 2);
            ui.text(reason, x, sy + 15, MUTED);
        }
        int fy = base + count * 25;
        if (count < 3 && yours != null && fy + 10 <= sideY + summaryH - 4) {
            String up = yours.upgrades.isEmpty() ? "none seen" : String.join(", ", yours.upgrades.keySet());
            ui.text(ui.ellipsize("Your upgrades: " + up, sideW - pad * 2), x, fy + 2, FAINT);
        }
    }

    private static int teamColorOf(IntelModel model, String name) {
        TeamIntel t = model.team(name);
        return t != null ? team(t) : TeamColors.of(name);
    }

    private static int scoreColor(double threat) {
        return threat >= 0.6 ? DANGER : threat >= 0.3 ? WARN : ACCENT;
    }

    private static int suggestionColor(String action) {
        if (action.startsWith("Defend")) return DANGER;
        if (action.startsWith("Rush")) return ACCENT;
        if (action.startsWith("Hunt")) return GOLD;
        if (action.startsWith("Upgrade")) return GOOD;
        return MUTED;
    }

    // ------------------------------------------------------------------------------------------------ map frame

    private void drawMapBackdrop(Ui ui, IntelModel model, long now) {
        panel(ui, mapX, mapY, mapW, mapH, 8, PANEL, BORDER);
        int fy = mapY + mapViewH;
        int fh = mapH - mapViewH;
        int fx = mapX + 1, fw = mapW - 2;
        Render2D.roundRect(ui.g, fx, fy, fw, fh - 1, 8, 0xF20B1320);
        ui.g.fill(fx, fy, fx + fw, fy + 1, BORDER);
        ui.g.fill(fx + 1, fy + 1, fx + fw - 1, fy + fh - 2, 0xF20B1320);
        int hx = fx + 10, hy = fy + 6;
        ui.icon(Icon.DOTS, hx, hy, 7, ACCENT);
        ui.textBold("Live feed", hx + 12, hy, TEXT);
        ui.textRight("newest first", fx + fw - 10, hy, FAINT);
        List<IntelModel.Timed> events = model == null ? List.of() : model.recentEvents(4);
        int rows = Math.max(1, (fh - 22) / 13);
        if (events.isEmpty()) {
            ui.text("No events seen yet", hx, fy + 21, MUTED);
            return;
        }
        int from = Math.max(0, events.size() - rows);
        int row = 0;
        for (int i = events.size() - 1; i >= from; i--, row++) {
            IntelModel.Timed te = events.get(i);
            int rowY = fy + 20 + row * 13;
            int color = feedColor(te.event());
            Render2D.circle(ui.g, hx + 3, rowY + 5, 3, color);
            String when = ago(te.at(), now);
            int lineW = fw - 28 - ui.width(when) - 12;
            String line = ui.ellipsize(IntelText.event(te.event()), Math.max(30, lineW));
            ui.text(line, hx + 11, rowY, row == 0 ? TEXT : MUTED);
            ui.textRight(when, fx + fw - 10, rowY, FAINT);
        }
    }

    private static int feedColor(BedwarsTexts.Event e) {
        if (e instanceof BedwarsTexts.Event.BedBroken) return GOLD;
        if (e instanceof BedwarsTexts.Event.Kill k) return k.fin() ? DANGER : WARN;
        if (e instanceof BedwarsTexts.Event.TeamOut) return DANGER;
        if (e instanceof BedwarsTexts.Event.Pickup) return GOOD;
        if (e instanceof BedwarsTexts.Event.Upgrade) return ACCENT;
        if (e instanceof BedwarsTexts.Event.GeneratorTier) return DIAMOND;
        if (e instanceof BedwarsTexts.Event.Trap) return WARN;
        return MUTED;
    }

    // ------------------------------------------------------------------------------------------------ overlay

    @Override
    protected void renderOverlay(Ui ui, int mx, int my) {
        long now = System.currentTimeMillis();
        IntelModel model = BedwarsIntel.model();
        Render2D.roundRectBorder(ui.g, mapX, mapY, mapW, mapH, 8, BORDER);
        dossierRect = null;
        dossierCloseRect = null;
        if (selectedPlayer != null && model != null) {
            PlayerIntel p = model.player(selectedPlayer);
            if (p == null) {
                selectedPlayer = null;
            } else {
                drawDossier(ui, model, p, mx, my, now);
            }
        }
        if (map != null && map.hover() != null && !inside(mx, my, dossierRect)) {
            drawHoverCard(ui, map.hover(), mx, my);
        }
    }

    private void drawHoverCard(Ui ui, IntelMapPanel.MapHover h, int mx, int my) {
        int maxW = 250;
        List<String> lines = new ArrayList<>();
        for (String l : h.lines()) {
            for (String wrapped : ui.wrap(l, maxW - 22)) {
                if (!wrapped.isBlank()) lines.add(wrapped);
            }
        }
        int w = ui.widthBold(h.title()) + 24;
        w = Math.max(w, ui.width(h.subtitle()) + 22);
        for (String l : lines) w = Math.max(w, ui.width(l) + 22);
        if (h.playerName() != null) w = Math.max(w, ui.width("Click for dossier") + 22);
        w = Math.min(280, Math.max(140, w));
        int extra = h.playerName() != null ? 12 : 0;
        int cardH = 10 + 11 + 11 + lines.size() * 11 + extra + 8;
        int x = mx + 14, y = my + 14;
        if (x + w > width - 6) x = mx - w - 10;
        if (y + cardH > height - 6) y = my - cardH - 10;
        x = Math.max(4, Math.min(width - w - 4, x));
        y = Math.max(4, Math.min(height - cardH - 4, y));
        Render2D.shadow(ui.g, x, y, w, cardH, 7, 4, 0x80000000);
        panel(ui, x, y, w, cardH, 7, 0xF70A121E, alpha(h.color(), 0x90));
        Render2D.roundRect(ui.g, x + 1, y + 6, 3, cardH - 12, 1, h.color());
        ui.textBold(ui.ellipsize(h.title(), w - 22), x + 11, y + 7, TEXT);
        ui.text(ui.ellipsize(h.subtitle(), w - 22), x + 11, y + 18, h.color());
        int ly = y + 30;
        for (String line : lines) {
            ui.text(line, x + 11, ly, MUTED);
            ly += 11;
        }
        if (h.playerName() != null) ui.text("Click for dossier", x + 11, ly + 1, FAINT);
    }

    private void drawDossier(Ui ui, IntelModel model, PlayerIntel p, int mx, int my, long now) {
        int color = p.team != null ? teamColorOf(model, p.team) : TeamColors.UNKNOWN;
        int w = Math.min(278, Math.max(150, mapW - 20));
        String gearLine = gearLine(p);
        String carryingLine = carryingLine(p);
        String seenLine = seenItemsLine(p, now);
        List<String> lootLines = lootLines(p, now);
        String statsLine = statsLine(p);
        String placeLine = placeLine(p, now);
        int bodyLines = (gearLine.isEmpty() ? 0 : 1) + (carryingLine.isEmpty() ? 0 : 1)
                + (seenLine.isEmpty() ? 0 : 1) + lootLines.size()
                + (statsLine.isEmpty() ? 0 : 1) + (placeLine.isEmpty() ? 0 : 1);
        int wantedH = 33 + 6 + (p.health != null ? 14 : 0) + 23 + bodyLines * 11 + 8;
        int h = Math.min(wantedH, Math.max(44, mapViewH - 16));
        int x = mapX + 10, y = mapY + mapViewH - h - 10;
        dossierRect = new int[]{x, y, w, h};
        Render2D.shadow(ui.g, x, y, w, h, 8, 5, 0x90000000);
        panel(ui, x, y, w, h, 8, 0xF70B1421, alpha(color, 0x99));
        Render2D.roundRect(ui.g, x + 1, y + 7, 3, h - 14, 1, color);
        int badgeY = y + 9;
        Render2D.roundRect(ui.g, x + 10, badgeY, 20, 20, 6, alpha(color, 0x30));
        Render2D.roundRectBorder(ui.g, x + 10, badgeY, 20, 20, 6, alpha(color, 0x99));
        String initial = TeamColors.initial(p.name);
        ui.textBold(initial, x + 20 - ui.widthBold(initial) / 2, badgeY + 6, color);
        int nameX = x + 36;
        int closeX = x + w - 22, closeY = y + 8;
        dossierCloseRect = new int[]{closeX, closeY, 16, 16};
        boolean closeHot = inside(mx, my, dossierCloseRect);
        if (closeHot) panel(ui, closeX, closeY, 16, 16, 5, alpha(TEXT, 0x1E), BORDER);
        ui.icon(Icon.CLOSE, closeX + 4, closeY + 4, 8, closeHot ? TEXT : MUTED);
        ui.textBold(ui.ellipsize(p.name, w - 38 - 28), nameX, y + 8, TEXT);
        String teamName = p.team == null ? "No team" : p.team;
        int tw = ui.text(teamName, nameX, y + 19, color);
        ui.text(" · " + lifeText(p), nameX + tw, y + 19, lifeColor(p));
        int divider = y + 33;
        ui.g.fill(x + 10, divider, x + w - 10, divider + 1, BORDER_SOFT);
        int cy = divider + 6;
        if (cy + 9 <= y + h - 4) {
            drawHealthLine(ui, p, x + 12, cy, w - 24);
            cy += 14;
        }
        if (cy + 19 <= y + h - 4) {
            drawEquipment(ui, p, x + 12, cy, mx, my);
            cy += 23;
        }
        if (!gearLine.isEmpty() && cy + 9 <= y + h - 4) {
            ui.text(ui.ellipsize(gearLine, w - 24), x + 12, cy, TEXT);
            cy += 11;
        }
        if (!carryingLine.isEmpty() && cy + 9 <= y + h - 4) {
            ui.text(ui.ellipsize(carryingLine, w - 24), x + 12, cy, MUTED);
            cy += 11;
        }
        if (!seenLine.isEmpty() && cy + 9 <= y + h - 4) {
            ui.text(ui.ellipsize(seenLine, w - 24), x + 12, cy, FAINT);
            cy += 11;
        }
        for (String line : lootLines) {
            if (cy + 9 > y + h - 4) break;
            ui.text(ui.ellipsize(line, w - 24), x + 12, cy, MUTED);
            cy += 11;
        }
        if (!statsLine.isEmpty() && cy + 9 <= y + h - 4) {
            ui.text(ui.ellipsize(statsLine, w - 24), x + 12, cy, MUTED);
            cy += 11;
        }
        if (!placeLine.isEmpty() && cy + 9 <= y + h - 4) {
            ui.text(ui.ellipsize(placeLine, w - 24), x + 12, cy, FAINT);
        }
        if (closeHot) ui.tooltip("dossier-close", "Close dossier");
    }

    private void drawHealthLine(Ui ui, PlayerIntel p, int x, int y, int w) {
        if (p.health == null) {
            ui.text("Health not seen", x, y, MUTED);
            return;
        }
        float hp = p.health.value();
        int color = hp > 12 ? GOOD : hp > 6 ? WARN : DANGER;
        ui.text("HP", x, y, MUTED);
        int barW = Math.max(24, w - 58);
        bar(ui, x + 16, y + 2, barW, 5, hp / 20.0, color);
        String value = String.format(Locale.ROOT, "%.1f", hp);
        ui.textRight(value, x + w, y, TEXT);
    }

    private void drawEquipment(Ui ui, PlayerIntel p, int x, int y, int mx, int my) {
        GearReader.Seen worn = p.worn != null ? p.worn.value() : null;
        String[] ids = worn == null ? new String[6]
                : new String[]{worn.helmet(), worn.chest(), worn.legs(), worn.boots(), worn.mainHand(),
                worn.offHand()};
        String[] labels = {"Head", "Chest", "Legs", "Feet", "Main hand", "Off hand"};
        int sx = x;
        for (int i = 0; i < 6; i++) {
            if (i == 4) sx += 6;
            boolean hot = mx >= sx && mx < sx + 18 && my >= y && my < y + 18;
            panel(ui, sx, y, 18, 18, 4, hot ? 0xE0162232 : INSET, hot ? alpha(ACCENT, 0x90) : BORDER_SOFT);
            String id = ids[i];
            if (id != null && !id.isEmpty()) {
                item(ui, stack(id), sx + 1, y + 1);
                if (hot) ui.tooltip("dossier-slot-" + i, GearReader.itemName(id) + " · " + labels[i]);
            } else if (hot) {
                ui.tooltip("dossier-slot-" + i, labels[i] + ": nothing seen");
            }
            sx += 20;
        }
    }

    private static String gearLine(PlayerIntel p) {
        if (p.gear == null) {
            if (p.life != null && p.life.value() == PlayerIntel.Life.FINAL) {
                return "Final kill · carried items are gone";
            }
            if (p.life != null && p.life.value() == PlayerIntel.Life.DEAD) return "Dead · no gear seen";
            return p.listed != null ? "In tab list only · not seen in the world yet" : "";
        }
        GearReader.Gear g = p.gear.value();
        StringBuilder sb = new StringBuilder();
        String armour = GearReader.armourName(g.armour());
        sb.append(Character.toUpperCase(armour.charAt(0))).append(armour.substring(1)).append(" armour · ")
                .append(swordText(p, g));
        if (g.sharpness() > 0) sb.append(" · Sharp ").append(IntelText.roman(g.sharpness()));
        if (g.protection() > 0) sb.append(" · Prot ").append(IntelText.roman(g.protection()));
        if (g.invisible()) sb.append(" · invisible");
        return sb.toString();
    }

    private static String carryingLine(PlayerIntel p) {
        Set<String> items = new LinkedHashSet<>();
        Set<String> keys = new HashSet<>();
        if (p.worn != null) {
            GearReader.Seen s = p.worn.value();
            addItem(items, keys, s.mainHand().isEmpty() ? "" : GearReader.itemName(s.mainHand()));
            addItem(items, keys, s.offHand().isEmpty() ? "" : GearReader.itemName(s.offHand()));
        }
        if (p.gear != null) {
            for (String tool : p.gear.value().tools()) addItem(items, keys, tool);
            for (String special : p.gear.value().specials()) addItem(items, keys, special);
        }
        if (items.isEmpty()) return "";
        return "Seen with: " + String.join(", ", items);
    }

    private static void addItem(Set<String> items, Set<String> keys, String label) {
        if (label == null || label.isEmpty() || label.equals("?")) return;
        if (keys.add(label.toLowerCase(Locale.ROOT))) items.add(label);
    }

    /** Every item ever seen in their hands or armour, newest first, so dropped gear is still remembered. */
    private static String seenItemsLine(PlayerIntel p, long now) {
        if (p.seen.isEmpty()) return "";
        String names = recentNames(p.seen, 3, now);
        if (p.seen.size() > 3) names += " +" + (p.seen.size() - 3);
        return "Seen items: " + names;
    }

    /** Latest purchases and pickups, each on its own line with its age. */
    private static List<String> lootLines(PlayerIntel p, long now) {
        List<String> parts = new ArrayList<>();
        if (!p.bought.isEmpty()) parts.add("Bought: " + recentNames(p.bought, 2, now));
        if (!p.collected.isEmpty()) parts.add("Collected: " + recentNames(p.collected, 2, now));
        return parts;
    }

    private static String recentNames(Map<String, Fact<String>> map, int max, long now) {
        List<Map.Entry<String, Fact<String>>> list = new ArrayList<>(map.entrySet());
        list.sort((a, b) -> Long.compare(b.getValue().seenAt(), a.getValue().seenAt()));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(max, list.size()); i++) {
            if (i > 0) sb.append(", ");
            Map.Entry<String, Fact<String>> e = list.get(i);
            sb.append(e.getKey()).append(" (").append(ageShort(e.getValue().seenAt(), now)).append(")");
        }
        return sb.toString();
    }

    private static String statsLine(PlayerIntel p) {
        if (p.kills + p.finals + p.deaths + p.bedBreaks + p.trapsTriggered == 0) return "";
        return "K " + p.kills + "  ·  FK " + p.finals + "  ·  D " + p.deaths + "  ·  Beds " + p.bedBreaks
                + (p.trapsTriggered > 0 ? "  ·  Traps " + p.trapsTriggered : "");
    }

    private static String placeLine(PlayerIntel p, long now) {
        if (p.pos != null) {
            Vec3 pos = p.pos.value();
            double dist = -1;
            if (net.minecraft.client.Minecraft.getInstance().player != null) {
                dist = net.minecraft.client.Minecraft.getInstance().player.position().distanceTo(pos);
            }
            return "X " + Math.round(pos.x) + " Y " + Math.round(pos.y) + " Z " + Math.round(pos.z)
                    + (dist >= 0 ? " · " + IntelText.distance(dist) + " away" : "") + " · seen "
                    + ago(p.pos.seenAt(), now);
        }
        if (p.listed != null) return "In tab list · no world sighting yet";
        return "";
    }

    private static boolean inside(int mx, int my, int[] r) {
        return r != null && mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3];
    }

    // ------------------------------------------------------------------------------------------------ input

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        if (SheetCloseRules.shouldClose(FireballDeflect.threatened(), AntiVoid.needs(), BedwarsIntel.model() == null)) {
            close();
            return;
        }
        super.render(g, mouseX, mouseY, delta);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        g.fill(0, 0, width, height, 0xFF060A11);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = toLocalX(event.x()), my = toLocalY(event.y());
        if (event.button() == 0 && inside((int) mx, (int) my, dossierRect)) {
            if (inside((int) mx, (int) my, dossierCloseRect)) selectedPlayer = null;
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    protected boolean onKey(int key, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_I) {
            close();
            return true;
        }
        if (map != null && (key == GLFW.GLFW_KEY_F || key == GLFW.GLFW_KEY_SPACE)) {
            map.resetView();
            return true;
        }
        if (map != null && (key == GLFW.GLFW_KEY_EQUAL || key == GLFW.GLFW_KEY_KP_ADD)) {
            map.zoomStep(1.25);
            return true;
        }
        if (map != null && (key == GLFW.GLFW_KEY_MINUS || key == GLFW.GLFW_KEY_KP_SUBTRACT)) {
            map.zoomStep(1 / 1.25);
            return true;
        }
        return false;
    }

    private void close() {
        if (minecraft != null) minecraft.setScreen(null);
    }

    /** The header's close button; the screen also closes on I and Esc. */
    private final class CloseButton extends Widget {
        CloseButton(int x, int y, int w, int h) {
            bounds(x, y, w, h);
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            boolean hot = contains(mx, my);
            if (hot) ui.cursor(CursorTypes.POINTING_HAND);
            panel(ui, x, y, width, height, 6, hot ? alpha(TEXT, 0x20) : 0x14FFFFFF,
                    hot ? alpha(ACCENT, 0xA0) : BORDER);
            ui.icon(Icon.CLOSE, x + width / 2f - 4, y + height / 2f - 4, 8, hot ? TEXT : MUTED);
            if (hot) ui.tooltip("close-board", "Close (I / Esc)");
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (button != 0 || !contains(mx, my)) return false;
            close();
            return true;
        }
    }

    // ------------------------------------------------------------------------------------------------ roster

    private record RowHit(int x, int y, int w, int h, String teamKey, String playerName) {
    }

    /** Scrollable list of team cards and their players, drawn live from the model. */
    private final class RosterView extends Widget {
        private final ScrollPanel scroll;
        private final List<RowHit> rows = new ArrayList<>();

        RosterView(int x, int y, int w, ScrollPanel scroll) {
            this.scroll = scroll;
            bounds(x, y, w, 1);
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            long now = System.currentTimeMillis();
            IntelModel model = BedwarsIntel.model();
            rows.clear();
            int left = x + 4, w = width - 8;
            int y = this.y + 3;
            if (model == null) {
                ui.text("Bedwars Intel is off", left + 4, y, MUTED);
                height = Math.max(1, y - this.y + 10);
                return;
            }
            ui.textBold("Teams & players", left + 4, y, TEXT);
            int count = model.teams().size();
            String countText = count + (count == 1 ? " team" : " teams");
            ui.textRight(countText, left + w - 4, y + 1, MUTED);
            y += 15;
            if (model.teams().isEmpty() && model.unassignedPlayers().isEmpty()) {
                List<String> hint = ui.wrap("No players seen yet. Team lines and tab-list names fill this list as "
                        + "they are read.", w - 8);
                for (String line : hint) {
                    ui.text(line, left + 4, y, MUTED);
                    y += 11;
                }
                height = Math.max(1, y - this.y + 6);
                return;
            }
            for (TeamIntel t : model.teams()) {
                y = drawTeam(ui, model, t, left, y, w, now, mx, my);
            }
            List<PlayerIntel> loose = model.unassignedPlayers();
            if (!loose.isEmpty()) y = drawUnassigned(ui, model, loose, left, y, w, now, mx, my);
            height = Math.max(1, y - this.y + 4);
        }

        private int drawTeam(Ui ui, IntelModel model, TeamIntel t, int x, int y, int w, long now, int mx, int my) {
            int color = team(t);
            String key = "team:" + t.name.toLowerCase(Locale.ROOT);
            boolean collapsed = collapsedTeams.contains(key);
            String upgrades = String.join(", ", t.upgrades.keySet());
            int headerH = upgrades.isEmpty() ? 40 : 53;
            int playerCount = t.players.size();
            int bodyH = playerCount == 0 ? 18 : playerCount * ROW_H + 4;
            int totalH = headerH + (collapsed ? 0 : bodyH);
            panel(ui, x, y, w, totalH, 6, 0x9A0A121D, alpha(color, 0x48));
            Render2D.roundRect(ui.g, x, y, w, headerH, 6, alpha(color, 0x16), true, collapsed);
            Render2D.roundRect(ui.g, x, y + 4, 3, headerH - 8, 1, color);
            boolean hot = mx >= x && mx < x + w && my >= y && my < y + headerH;
            if (hot) ui.cursor(CursorTypes.POINTING_HAND);
            Render2D.roundRect(ui.g, x + 8, y + 9, 20, 20, 6, color);
            String letter = t.letter == null || t.letter.isEmpty() ? TeamColors.initial(t.name) : t.letter;
            ui.textBold(letter, x + 18 - ui.widthBold(letter) / 2, y + 15, Colors.contrastText(color));

            int chevronX = x + w - 15;
            ui.icon(collapsed ? Icon.CHEVRON_RIGHT : Icon.CHEVRON_DOWN, chevronX, y + 10, 8, MUTED);
            int bedX = drawBedPill(ui, t, chevronX - 5, y + 6);
            int nameX = x + 34;
            int nameRoom = Math.max(20, bedX - nameX - 4);
            int youW = t.yours ? ui.width("YOU") + 8 : 0;
            String shown = ui.ellipsize(t.name, Math.max(16, nameRoom - youW - 4));
            int nameW = ui.textBold(shown, nameX, y + 7, TEXT);
            if (t.yours) {
                int yx = nameX + nameW + 5;
                panel(ui, yx, y + 6, youW, 12, 6, alpha(ACCENT, 0x26), alpha(ACCENT, 0x80));
                ui.textCentered("YOU", yx + youW / 2, y + 8, ACCENT);
            }
            ThreatRules.Score score = null;
            if (!t.yours) {
                TeamIntel yours = model.yourTeam();
                Vec3 bed = yours != null && yours.bedPos != null ? Vec3.atCenterOf(yours.bedPos.value()) : null;
                score = ThreatRules.score(t, yours, bed, now);
            }
            int sx = nameX;
            String threatText;
            int threatColor;
            if (t.yours) {
                threatText = "Your team";
                threatColor = ACCENT;
            } else if (score != null) {
                threatText = "Threat " + String.format(Locale.ROOT, "%.2f", score.threat());
                threatColor = scoreColor(score.threat());
            } else {
                threatText = "Threat ?";
                threatColor = MUTED;
            }
            ui.text(threatText, sx, y + 26, threatColor);
            sx += ui.width(threatText) + 5;
            if (!t.yours && score != null) {
                bar(ui, sx, y + 30, 36, 3, score.threat(), threatColor);
                sx += 42;
            }
            int layers = t.defence == null ? -1 : BedEspRules.defenceLayers(t.defence.value().layers());
            String rest = (layers < 0 ? "defence ?" : layers == 0 ? "no defence" : layers + " defence")
                    + (score == null ? "" : " · " + Math.round(score.confidence() * 100) + "% read");
            ui.text(ui.ellipsize(rest, Math.max(10, x + w - 7 - sx)), sx, y + 26, MUTED);
            if (!upgrades.isEmpty()) {
                ui.text(ui.ellipsize("Upgrades: " + upgrades, w - 44), x + 34, y + 38, FAINT);
            }
            rows.add(new RowHit(x, y, w, headerH, key, null));
            if (collapsed) return y + totalH + 5;

            int py = y + headerH + 1;
            if (playerCount == 0) {
                ui.text("No players seen yet", x + 10, py + 2, MUTED);
                py += 15;
            } else {
                for (PlayerIntel p : t.players.values()) {
                    drawPlayerRow(ui, p, color, x, py, w, now, mx, my, key);
                    py += ROW_H;
                }
            }
            return y + Math.max(totalH, py - y + 4) + 5;
        }

        private int drawUnassigned(Ui ui, IntelModel model, List<PlayerIntel> loose, int x, int y, int w, long now,
                                   int mx, int my) {
            int color = TeamColors.UNKNOWN;
            String key = "team:__unassigned";
            boolean collapsed = collapsedTeams.contains(key);
            int headerH = 40;
            int totalH = headerH + (collapsed ? 0 : loose.size() * ROW_H + 4);
            panel(ui, x, y, w, totalH, 6, 0x9A0A121D, alpha(color, 0x40));
            Render2D.roundRect(ui.g, x, y, w, headerH, 6, alpha(color, 0x14), true, collapsed);
            Render2D.roundRect(ui.g, x, y + 4, 3, headerH - 8, 1, color);
            Render2D.roundRect(ui.g, x + 8, y + 9, 20, 20, 6, alpha(color, 0x60));
            ui.textBold("?", x + 18 - ui.widthBold("?") / 2, y + 15, TEXT);
            ui.icon(collapsed ? Icon.CHEVRON_RIGHT : Icon.CHEVRON_DOWN, x + w - 15, y + 10, 8, MUTED);
            ui.textBold(ui.ellipsize("Unassigned", w - 58), x + 34, y + 7, TEXT);
            ui.text(ui.ellipsize("No team known yet", w - 44), x + 34, y + 26, MUTED);
            rows.add(new RowHit(x, y, w, headerH, key, null));
            if (collapsed) return y + totalH + 5;
            int py = y + headerH + 1;
            for (PlayerIntel p : loose) {
                drawPlayerRow(ui, p, color, x, py, w, now, mx, my, key);
                py += ROW_H;
            }
            return y + Math.max(totalH, py - y + 4) + 5;
        }

        /** The small bed-state badge at the right of a team header: returns its left edge. */
        private int drawBedPill(Ui ui, TeamIntel t, int right, int y) {
            String label;
            int color;
            if (t.bed == null) {
                label = "?";
                color = MUTED;
            } else {
                switch (t.bed.value()) {
                    case BED -> {
                        label = "BED";
                        color = GOOD;
                    }
                    case NO_BED -> {
                        label = t.playersLeft > 0 ? t.playersLeft + " LEFT" : "NO BED";
                        color = WARN;
                    }
                    default -> {
                        label = "OUT";
                        color = DANGER;
                    }
                }
            }
            int w = ui.width(label) + (label.equals("?") ? 10 : 16);
            int x = right - w;
            panel(ui, x, y, w, 13, 6, alpha(color, 0x22), alpha(color, 0x70));
            if (!label.equals("?")) Render2D.circle(ui.g, x + 7, y + 6, 2, color);
            ui.text(label, x + (label.equals("?") ? 5 : 11), y + 2, color);
            return x;
        }

        private void drawPlayerRow(Ui ui, PlayerIntel p, int teamColor, int x, int y, int w, long now, int mx,
                                   int my, String teamKey) {
            boolean selected = selectedPlayer != null && selectedPlayer.equalsIgnoreCase(p.name);
            boolean hot = mx >= x && mx < x + w && my >= y && my < y + ROW_H - 2;
            if (hot) ui.cursor(CursorTypes.POINTING_HAND);
            if (selected || hot) {
                panel(ui, x, y, w, ROW_H - 2, 5, selected ? alpha(ACCENT, 0x24) : alpha(TEXT, 0x12),
                        selected ? alpha(ACCENT, 0x90) : BORDER_SOFT);
            }
            int lc = lifeColor(p);
            Render2D.circle(ui.g, x + 9, y + 9, 3, lc);
            if (selected) Render2D.roundRectBorder(ui.g, x + 5, y + 5, 9, 9, 5, ACCENT);
            int ageW = 26;
            boolean dead = p.life != null && (p.life.value() == PlayerIntel.Life.DEAD
                    || p.life.value() == PlayerIntel.Life.FINAL);
            int nameX = x + 18;
            String name = ui.ellipsize(p.name, Math.max(30, w - 18 - ageW - 6));
            int nw = ui.textBold(name, nameX, y + 4, dead ? MUTED : TEXT);
            String life = lifeText(p);
            if (nameX + nw + 4 + ui.width(life) < x + w - 6) {
                ui.text(life, nameX + nw + 5, y + 4, lc);
            }
            long seenAt = p.pos != null ? p.pos.seenAt() : p.lastSeen();
            ui.textRight(seenAt == 0 ? "?" : ageShort(seenAt, now), x + w - 6, y + 4, FAINT);

            String gearText;
            ItemStack icon = ItemStack.EMPTY;
            if (p.gear != null) {
                GearReader.Gear g = p.gear.value();
                String armour = GearReader.armourName(g.armour());
                StringBuilder sb = new StringBuilder();
                sb.append(Character.toUpperCase(armour.charAt(0))).append(armour.substring(1)).append(" armour");
                if (g.sword() > 0) sb.append(" · ").append(GearReader.swordName(g.sword()));
                if (p.health != null) sb.append(" · ").append(String.format(Locale.ROOT, "%.1f hp", p.health.value()));
                if (p.worn != null) {
                    GearReader.Seen s = p.worn.value();
                    if (!s.mainHand().isEmpty()) {
                        icon = stack(s.mainHand());
                        String held = GearReader.itemName(s.mainHand());
                        if (!held.endsWith("Sword") && !held.equals("?")) sb.append(" · ").append(held);
                    }
                }
                if (icon.isEmpty()) icon = swordIcon(g.sword());
                if (icon.isEmpty()) icon = armourIcon(g.armour());
                gearText = sb.toString();
            } else if (p.worn != null) {
                gearText = "Items seen";
            } else if (p.life != null && p.life.value() == PlayerIntel.Life.FINAL) {
                gearText = "Final kill · carried items gone";
            } else if (p.life != null && p.life.value() == PlayerIntel.Life.DEAD) {
                gearText = "Dead · no gear seen";
            } else if (!p.bought.isEmpty() || !p.collected.isEmpty()) {
                gearText = "Activity seen · no world sighting";
            } else if (p.listed != null) {
                gearText = "In tab list · not seen in world yet";
            } else {
                gearText = "No gear seen";
            }
            int textW = w - 18 - (icon.isEmpty() ? 6 : 22);
            ui.text(ui.ellipsize(gearText, Math.max(30, textW)), nameX, y + 16, MUTED);
            if (!icon.isEmpty()) itemScaled(ui, icon, x + w - 19, y + 16, 0.8f);
            rows.add(new RowHit(x, y, w, ROW_H - 2, null, p.name));
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (button != 0) return false;
            for (int i = rows.size() - 1; i >= 0; i--) {
                RowHit r = rows.get(i);
                if (mx < r.x || mx >= r.x + r.w || my < r.y || my >= r.y + r.h) continue;
                if (r.playerName != null) {
                    selectPlayer(r.playerName);
                } else if (r.teamKey != null && !collapsedTeams.add(r.teamKey)) {
                    collapsedTeams.remove(r.teamKey);
                }
                return true;
            }
            return false;
        }
    }
}
