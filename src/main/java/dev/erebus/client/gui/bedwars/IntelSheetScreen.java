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
import static dev.erebus.client.gui.bedwars.IntelGraphics.lifeColor;
import static dev.erebus.client.gui.bedwars.IntelGraphics.lifeText;
import static dev.erebus.client.gui.bedwars.IntelGraphics.panel;
import static dev.erebus.client.gui.bedwars.IntelGraphics.stack;
import static dev.erebus.client.gui.bedwars.IntelGraphics.swordIcon;
import static dev.erebus.client.gui.bedwars.IntelGraphics.swordText;
import static dev.erebus.client.gui.bedwars.IntelGraphics.team;
import static dev.erebus.client.gui.bedwars.SheetCover.inside;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.Erebus;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.UiScreen;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.gui.widget.Widget;
import dev.erebus.client.module.combat.FireballDeflect;
import dev.erebus.client.module.misc.BedwarsIntel;
import dev.erebus.client.module.misc.bedwars.BedDefence;
import dev.erebus.client.module.misc.bedwars.BedwarsTexts;
import dev.erebus.client.module.misc.bedwars.GearReader;
import dev.erebus.client.module.misc.bedwars.IntelModel;
import dev.erebus.client.module.misc.bedwars.PlayerInventory;
import dev.erebus.client.module.misc.bedwars.PlayerSkill;
import dev.erebus.client.module.misc.bedwars.TeamAnalysis;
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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/**
 * The Bedwars Intel board: a full-window command view of the current match. A large tactical map fills the left and
 * centre, showing beds, diamond and emerald generators, every player in view and yourself; the right column holds a
 * threat readout and a live roster of every team and player, and a dossier opens for the selected player. The bottom
 * of the map carries the live event feed. Clicking a player on the map or in the roster shows everything observed of
 * them: gear, held items, purchases, pickups, kills and where they were last seen; the dossier can expand to a
 * full-screen view with every known habit and the entire known inventory. Clicking a bed on the map or a team's bed
 * badge in the roster shows its full measured defence layer by layer. The board closes on the key that opens it (I
 * unless rebound), on Esc after any open detail closes, and by itself when Fireball Deflect or Anti Void needs the
 * camera or the collector is turned off.
 */
public final class IntelSheetScreen extends UiScreen {
    private static final int HEADER = 42;
    private static final int FOOTER = 20;
    private static final int MARGIN = 8;
    private static final int GAP = 8;
    private static final int ROW_H = 34;
    private static final int INV_ROW = 18;

    private int mapX, mapY, mapW, mapH, mapViewH, feedH;
    private int sideX, sideY, sideW, sideH, summaryH, rosterY, rosterH;
    private IntelMapPanel map;
    private ScrollPanel rosterScroll;
    private RosterView roster;
    private String selectedPlayer;
    private String selectedTeam;
    private String selectedBed;
    private boolean dossierExpanded;
    private final Set<String> collapsedTeams = new HashSet<>();
    private int[] dossierRect;
    private int[] dossierCloseRect;
    private int[] dossierTeamRect;
    private int[] dossierExpandRect;
    private int dossierScroll;
    private int dossierMaxScroll;
    private int dossierExpandedScroll;
    private int dossierExpandedMaxScroll;
    private int[] expandedRect;
    private int[] expandedCloseRect;
    private int[] expandedCollapseRect;
    private int[] expandedTeamRect;
    private int[] teamOverlayRect;
    private int[] teamCloseRect;
    private int teamScroll;
    private int teamMaxScroll;
    private int[] bedOverlayRect;
    private int[] bedCloseRect;
    private int bedScroll;
    private int bedMaxScroll;
    private final Map<String, int[]> teamMemberRects = new LinkedHashMap<>();
    private List<ThreatRules.Score> frameScores = List.of();
    private String detailCacheKey;
    private long detailCacheAt;
    private PlayerSkill.Assessment detailSkill;
    private PlayerInventory.Report detailInv;
    private TeamAnalysis.TeamAssessment detailTeam;
    private TeamAnalysis.AttackAdvice detailAdvice;

    public IntelSheetScreen() {
        super(Component.literal("Bedwars Intel"));
    }

    String selectedPlayer() {
        return selectedPlayer;
    }

    String selectedBed() {
        return selectedBed;
    }

    void selectPlayer(String name) {
        if (name == null) return;
        selectedPlayer = name;
        selectedTeam = null;
        selectedBed = null;
        dossierExpanded = false;
        dossierScroll = 0;
        dossierExpandedScroll = 0;
        teamScroll = 0;
    }

    void selectTeam(String name) {
        if (name == null) return;
        selectedTeam = name;
        selectedPlayer = null;
        selectedBed = null;
        dossierExpanded = false;
        dossierScroll = 0;
        dossierExpandedScroll = 0;
        teamScroll = 0;
    }

    void selectBed(String name) {
        if (name == null) return;
        selectedBed = name;
        selectedPlayer = null;
        selectedTeam = null;
        dossierExpanded = false;
        dossierScroll = 0;
        dossierExpandedScroll = 0;
        teamScroll = 0;
        bedScroll = 0;
    }

    /** Whether a player dossier, full-screen player view, team review or bed defence covers the map. */
    boolean detailOpen() {
        return selectedPlayer != null || selectedTeam != null || selectedBed != null;
    }

    /** The map, the roster and the close button get no hover or tooltip through a view that is over them. */
    @Override
    protected boolean covered(int mx, int my) {
        return SheetCover.covers(mx, my, dossierRect, expandedRect, teamOverlayRect, bedOverlayRect);
    }

    private void closeDetail() {
        selectedPlayer = null;
        selectedTeam = null;
        selectedBed = null;
        dossierExpanded = false;
        dossierScroll = 0;
        dossierExpandedScroll = 0;
        teamScroll = 0;
        bedScroll = 0;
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
        summaryH = sideH >= 430 ? 150 : sideH >= 330 ? 128 : sideH >= 280 ? 118 : sideH >= 220 ? 108 : 96;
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
        frameScores = computeScores(model, now);
        Render2D.gradientV(ui.g, 0, 0, width, height, 0xFF0A111D, 0xFF05080E);
        drawHeader(ui, model, now);
        drawSidebarPanels(ui, model, now);
        drawMapBackdrop(ui, model, now);
        drawFooter(ui);
    }

    /** Scores every team once per frame with the arena team size read from the rosters. */
    private static List<ThreatRules.Score> computeScores(IntelModel model, long now) {
        if (model == null) return List.of();
        TeamIntel yours = model.yourTeam();
        Vec3 bed = yours != null && yours.bedPos != null ? Vec3.atCenterOf(yours.bedPos.value()) : null;
        int size = model.teamSize();
        List<ThreatRules.Score> out = new ArrayList<>();
        for (TeamIntel t : model.teams()) out.add(ThreatRules.score(t, yours, bed, now, size));
        return out;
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
            String mode = IntelText.modeName(model.teamSize(), model.knownTeamSize());
            String stats = (mode.isEmpty() ? "" : mode + "  ·  ") + teams + " teams  ·  " + known + " players  ·  "
                    + beds + " beds  ·  " + gens + " gens";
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
        String hints = dossierExpanded && selectedPlayer != null
                ? "Esc back  ·  " + sheetKeyHint(" close board  ·  ") + "Scroll for full player data"
                : sheetKeyHint(" / ") + "Esc close  ·  Drag pan  ·  Scroll zoom  ·  Click a team, player or bed  ·  "
                + "F fit  ·  + / - zoom";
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
        int y = sideY + 6;
        ui.textBold("Threat readout", x, y, TEXT);
        if (model == null) {
            ui.text("Bedwars Intel is off", x, y + 18, MUTED);
            return;
        }
        if (model.teams().isEmpty()) {
            ui.text("No teams seen yet", x, y + 18, TEXT);
            List<String> lines = ui.wrap("Team lines from the sidebar fill the readout, the roster and the map.",
                    sideW - pad * 2);
            int ly = y + 30;
            for (String line : lines) {
                if (ly + 9 > sideY + summaryH - 6) break;
                ui.text(line, x, ly, MUTED);
                ly += 11;
            }
            return;
        }
        TeamIntel yours = model.yourTeam();
        List<ThreatRules.Score> scores = frameScores;
        ThreatRules.Score biggest = null;
        for (ThreatRules.Score s : scores) {
            TeamIntel st = model.team(s.team());
            if (st != null && st.yours) continue;
            if (biggest == null || s.threat() > biggest.threat()) biggest = s;
        }
        int y2 = y + 13;
        if (biggest != null) {
            int color = scoreColor(biggest.threat());
            ui.text("Biggest threat", x, y2, MUTED);
            String score = String.format(Locale.ROOT, "%.2f", biggest.threat());
            ui.textRight(score, right, y2, color);
            String read = Math.round(biggest.confidence() * 100) + "% read";
            ui.textBold(ui.ellipsize(biggest.team(), sideW - pad * 2 - ui.width(read) - 8), x, y2 + 10,
                    teamColorOf(model, biggest.team()));
            ui.textRight(read, right, y2 + 10, FAINT);
            bar(ui, x, y2 + 21, sideW - pad * 2, 4, biggest.threat(), color);
        } else {
            ui.text("No enemy teams listed yet", x, y2, MUTED);
            ui.text("Team lines and tab list names fill this readout.", x, y2 + 12, FAINT);
        }
        int sepY = sideY + 50;
        ui.g.fill(x, sepY, right, sepY + 1, BORDER_SOFT);
        List<ThreatRules.Suggestion> suggestions = ThreatRules.suggest(scores, yours, model, now);
        int base = sepY + 4;
        int room = sideY + summaryH - base - 4;
        int count = room >= 20 ? Math.min(suggestions.size(), Math.max(1, room / 25)) : 0;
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
        if (action.startsWith("Scout")) return ACCENT_2;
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
        dossierTeamRect = null;
        dossierExpandRect = null;
        expandedRect = null;
        expandedCloseRect = null;
        expandedCollapseRect = null;
        expandedTeamRect = null;
        teamOverlayRect = null;
        teamCloseRect = null;
        bedOverlayRect = null;
        bedCloseRect = null;
        teamMemberRects.clear();
        if (model != null && selectedTeam != null) {
            TeamIntel t = model.team(selectedTeam);
            if (t == null) {
                selectedTeam = null;
            } else {
                drawTeamReview(ui, model, t, mx, my, now);
            }
        } else if (model != null && selectedBed != null) {
            TeamIntel t = model.team(selectedBed);
            if (t == null) {
                selectedBed = null;
            } else {
                drawBedDefence(ui, t, mx, my, now);
            }
        } else if (model != null && selectedPlayer != null) {
            PlayerIntel p = model.player(selectedPlayer);
            if (p == null) {
                selectedPlayer = null;
            } else if (dossierExpanded) {
                drawPlayerFull(ui, model, p, mx, my, now);
            } else {
                drawDossier(ui, model, p, mx, my, now);
            }
        }
        if (map != null && map.hover() != null && !detailOpen()) {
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
        if (h.clickHint() != null) w = Math.max(w, ui.width(h.clickHint()) + 22);
        w = Math.min(280, Math.max(140, w));
        int extra = h.clickHint() != null ? 12 : 0;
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
        if (h.clickHint() != null) ui.text(h.clickHint(), x + 11, ly + 1, FAINT);
    }

    /** A small mutable y cursor for wrapped lists that draw into a clipped column. */
    private static final class YCursor {
        int y;

        YCursor(int y) {
            this.y = y;
        }
    }

    private void drawDossier(Ui ui, IntelModel model, PlayerIntel p, int mx, int my, long now) {
        int color = p.team != null ? teamColorOf(model, p.team) : TeamColors.UNKNOWN;
        int w = Math.max(140, Math.min(580, mapW - 20));
        int h = Math.max(44, mapViewH - 16);
        int x = mapX + 10, y = mapY + mapViewH - h - 10;
        dossierRect = new int[]{x, y, w, h};
        refreshPlayerDetail(p, now);
        PlayerSkill.Assessment skill = detailSkill;
        PlayerInventory.Report inv = detailInv;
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
        dossierTeamRect = null;
        dossierExpandRect = null;
        int actionRight = closeX - 6;
        String expandLabel = "Expand";
        int ew = ui.width(expandLabel) + 12;
        int ex = actionRight - ew;
        if (ex > nameX + 24) {
            dossierExpandRect = new int[]{ex, y + 9, ew, 15};
            drawActionButton(ui, ex, y + 9, ew, expandLabel, mx, my, "dossier-expand",
                    "Open full-screen player data");
            actionRight = ex - 5;
        }
        if (p.team != null) {
            String label = "View team";
            int tw = ui.width(label) + 12;
            int tx = actionRight - tw;
            if (tx > nameX + 24) {
                dossierTeamRect = new int[]{tx, y + 9, tw, 15};
                drawActionButton(ui, tx, y + 9, tw, label, mx, my, "dossier-team", "Review " + p.team);
            }
        }
        int nameRight = dossierTeamRect != null ? dossierTeamRect[0] - 6
                : dossierExpandRect != null ? dossierExpandRect[0] - 6 : closeX - 4;
        ui.textBold(ui.ellipsize(p.name, Math.max(20, nameRight - nameX)), nameX, y + 8, TEXT);
        String teamName = p.team == null ? "No team" : p.team;
        int tw = ui.text(ui.ellipsize(teamName, Math.max(20, nameRight - nameX)), nameX, y + 19, color);
        String life = " · " + lifeText(p);
        if (nameX + tw + ui.width(life) <= nameRight) ui.text(life, nameX + tw, y + 19, lifeColor(p));
        ui.g.fill(x + 10, y + 33, x + w - 10, y + 34, BORDER_SOFT);
        int bodyTop = y + 39, bodyBottom = y + h - 7;
        int bodyH = Math.max(1, bodyBottom - bodyTop);
        boolean twoCol = w >= 420 && bodyH >= 160;
        int leftX = x + 12, leftW = twoCol ? (w - 36) / 2 : w - 24;
        int rightX = twoCol ? leftX + leftW + 12 : leftX;
        int rightW = twoCol ? w - 36 - leftW : w - 24;
        int ly = bodyTop;
        if (ly + 9 <= bodyBottom) {
            drawHealthLine(ui, p, leftX, ly, leftW);
            ly += 14;
        }
        if (ly + 19 <= bodyBottom) {
                drawEquipment(ui, p, leftX, ly, mx, my, bodyTop, bodyBottom);
            ly += 23;
        }
        String gearLine = gearLine(p);
        if (!gearLine.isEmpty() && ly + 9 <= bodyBottom) {
            ui.text(ui.ellipsize(gearLine, leftW), leftX, ly, TEXT);
            ly += 11;
        }
        String carryingLine = carryingLine(p);
        if (!carryingLine.isEmpty() && ly + 9 <= bodyBottom) {
            ui.text(ui.ellipsize(carryingLine, leftW), leftX, ly, MUTED);
            ly += 11;
        }
        if (ly + 12 <= bodyBottom) ly = sectionHeader(ui, "SKILL READ", leftX, ly + 2, leftW);
        if (ly + 24 <= bodyBottom) {
            int sc = skillColor(skill.overall());
            String score = String.valueOf(skill.overall());
            ui.textBold(score, leftX, ly, sc);
            int nw = ui.widthBold(score);
            ui.text("/100", leftX + nw + 2, ly + 3, FAINT);
            String tier = skill.tier() + " · " + Math.round(skill.confidence() * 100) + "% read";
            ui.textRight(ui.ellipsize(tier, Math.max(30, leftW - nw - 34)), leftX + leftW, ly + 2, sc);
            bar(ui, leftX, ly + 13, leftW, 4, skill.overall() / 100.0, sc);
            ly += 21;
            ly = drawSkillMetric(ui, "Gather", skill.gathering(), leftX, ly, leftW);
            ly = drawSkillMetric(ui, "Fight", skill.fighting(), leftX, ly, leftW);
            ly = drawSkillMetric(ui, "Bridge", skill.bridging(), leftX, ly, leftW);
            ly = drawSkillMetric(ui, "Survive", skill.survival(), leftX, ly, leftW);
            ly = drawSkillMetric(ui, "Gear", skill.gear(), leftX, ly, leftW);
            if (!skill.bridgingText().isEmpty() && ly + 9 <= bodyBottom) {
                ui.text(ui.ellipsize("Bridge: " + skill.bridgingText(), leftW), leftX, ly, FAINT);
                ly += 11;
            }
        }
        if (ly + 12 <= bodyBottom) ly = sectionHeader(ui, "HABITS", leftX, ly + 1, leftW);
        if (ly + 9 <= bodyBottom) {
            List<String> allHabits = skill.habits();
            boolean more = allHabits.size() > 3;
            String habits = allHabits.isEmpty() ? "No clear habits seen yet"
                    : String.join(" · ", more ? allHabits.subList(0, 3) : allHabits)
                    + (more ? " · +" + (allHabits.size() - 3) + " more" : "");
            for (String line : ui.wrap(habits, leftW)) {
                if (ly + 9 > bodyBottom) break;
                ui.text(line, leftX, ly, allHabits.isEmpty() ? FAINT : ACCENT);
                ly += 11;
            }
            if (more && ly + 9 <= bodyBottom) {
                ui.text("Expand for all habits and inventory", leftX, ly, FAINT);
                ly += 11;
            }
        }
        if (!skill.evidence().isEmpty() && ly + 12 <= bodyBottom) {
            ly = sectionHeader(ui, "EVIDENCE", leftX, ly + 1, leftW);
            for (String e : skill.evidence()) {
                if (ly + 9 > bodyBottom) break;
                ui.text(ui.ellipsize(e, leftW), leftX, ly, MUTED);
                ly += 11;
            }
        }
        String statsLine = statsLine(p);
        if (!statsLine.isEmpty() && ly + 10 <= bodyBottom) {
            ly += 2;
            ui.text(ui.ellipsize(statsLine, leftW), leftX, ly, TEXT);
            ly += 11;
        }
        String placeLine = placeLine(p, now);
        if (!placeLine.isEmpty() && ly + 9 <= bodyBottom) {
            ui.text(ui.ellipsize(placeLine, leftW), leftX, ly, FAINT);
        }
        if (twoCol) {
            panel(ui, rightX - 5, bodyTop - 4, rightW + 10, bodyH + 6, 6, 0x55060C14, BORDER_SOFT);
            int rx = rightX, ry = bodyTop;
            ry = sectionHeader(ui, "INVENTORY GUESS", rx, ry, rightW);
            if (!hasResourceRows(inv)) {
                for (String line : ui.wrap(resourceLead(inv), rightW)) {
                    if (ry + 9 > bodyBottom) break;
                    boolean faint = inv.lines().isEmpty() || inv.resourceLine().startsWith("No ");
                    ui.text(line, rx, ry, faint ? FAINT : DIAMOND);
                    ry += 11;
                }
            }
            ry += 2;
            int listH = bodyBottom - ry;
            if (listH > 8) {
                List<PlayerInventory.Line> lines = inv.lines();
                dossierMaxScroll = Math.max(0, lines.size() * INV_ROW - listH);
                dossierScroll = Math.max(0, Math.min(dossierMaxScroll, dossierScroll));
                ui.g.enableScissor(rx, ry, rx + rightW, ry + listH);
                int base = ry - dossierScroll;
                for (int i = 0; i < lines.size(); i++) {
                    int rowY = base + i * INV_ROW;
                    if (rowY + INV_ROW < ry || rowY > ry + listH) continue;
                    drawInventoryRow(ui, lines.get(i), rx, rowY, rightW);
                }
                ui.g.disableScissor();
                drawScrollbar(ui, rx + rightW - 3, ry, listH, dossierScroll, dossierMaxScroll,
                        alpha(TEXT, 0x40));
            }
        } else {
            dossierMaxScroll = 0;
            dossierScroll = 0;
            if (ly + 24 <= bodyBottom) {
                ly = sectionHeader(ui, "INVENTORY GUESS", leftX, ly + 2, leftW);
                if (!hasResourceRows(inv)) {
                    for (String line : ui.wrap(resourceLead(inv), leftW)) {
                        if (ly + 9 > bodyBottom) break;
                        ui.text(line, leftX, ly, inv.lines().isEmpty() || inv.resourceLine().startsWith("No ")
                                ? FAINT : DIAMOND);
                        ly += 11;
                    }
                }
                List<PlayerInventory.Line> lines = inv.lines();
                int shown = 0;
                for (PlayerInventory.Line line : lines) {
                    if (ly + 10 > bodyBottom || shown >= 6) break;
                    String text = line.group() + ": " + line.label() + " " + line.detail();
                    ui.text(ui.ellipsize(text, leftW), leftX, ly, MUTED);
                    ly += 11;
                    shown++;
                }
            }
        }
        if (closeHot) ui.tooltip("dossier-close", "Close dossier");
    }

    private void refreshPlayerDetail(PlayerIntel p, long now) {
        String cacheKey = "p:" + p.name;
        if (!cacheKey.equals(detailCacheKey) || now - detailCacheAt > 200) {
            detailSkill = PlayerSkill.assess(p, now);
            detailInv = PlayerInventory.of(p, now);
            detailCacheKey = cacheKey;
            detailCacheAt = now;
        }
    }

    private void drawPlayerFull(Ui ui, IntelModel model, PlayerIntel p, int mx, int my, long now) {
        int color = p.team != null ? teamColorOf(model, p.team) : TeamColors.UNKNOWN;
        refreshPlayerDetail(p, now);
        PlayerSkill.Assessment skill = detailSkill;
        PlayerInventory.Report inv = detailInv;
        int x = MARGIN, y = MARGIN;
        int w = Math.max(1, width - MARGIN * 2);
        int h = Math.max(1, height - MARGIN * 2);
        expandedRect = new int[]{0, 0, width, height};
        if (inside(mx, my, expandedRect)) ui.cursor(CursorTypes.ARROW);
        ui.g.fill(0, 0, width, height, 0xFF060A11);
        Render2D.shadow(ui.g, x, y, w, h, 8, 5, 0x90000000);
        panel(ui, x, y, w, h, 8, 0xFA0B1421, alpha(color, 0xCC));
        Render2D.roundRect(ui.g, x + 1, y + 8, 3, h - 16, 1, color);

        int badgeY = y + 10;
        Render2D.roundRect(ui.g, x + 12, badgeY, 26, 26, 7, alpha(color, 0x30));
        Render2D.roundRectBorder(ui.g, x + 12, badgeY, 26, 26, 7, alpha(color, 0xAA));
        String initial = TeamColors.initial(p.name);
        ui.textBold(initial, x + 25 - ui.widthBold(initial) / 2, badgeY + 8, color);

        int closeX = x + w - 26, closeY = y + 10;
        expandedCloseRect = new int[]{closeX, closeY, 16, 16};
        boolean closeHot = inside(mx, my, expandedCloseRect);
        if (closeHot) {
            ui.cursor(CursorTypes.POINTING_HAND);
            panel(ui, closeX, closeY, 16, 16, 5, alpha(TEXT, 0x1E), BORDER);
        }
        ui.icon(Icon.CLOSE, closeX + 4, closeY + 4, 8, closeHot ? TEXT : MUTED);
        expandedTeamRect = null;
        int actionRight = closeX - 8;
        if (p.team != null) {
            String label = "View team";
            int tw = ui.width(label) + 12;
            int tx = actionRight - tw;
            if (tx > x + 170) {
                expandedTeamRect = new int[]{tx, y + 11, tw, 15};
                drawActionButton(ui, tx, y + 11, tw, label, mx, my, "expanded-team",
                        "Review " + p.team);
                actionRight = tx - 6;
            }
        }
        String collapse = "Collapse";
        int cw = ui.width(collapse) + 12;
        int cx = actionRight - cw;
        expandedCollapseRect = new int[]{cx, y + 11, cw, 15};
        drawActionButton(ui, cx, y + 11, cw, collapse, mx, my, "expanded-collapse",
                "Back to compact dossier");

        int nameX = x + 46;
        int nameRight = expandedCollapseRect[0] - 8;
        ui.textBold(ui.ellipsize(p.name, Math.max(20, nameRight - nameX)), nameX, y + 9, TEXT);
        String sub = (p.team == null ? "No team" : p.team) + "  ·  " + lifeText(p) + "  ·  Skill "
                + skill.overall() + "/100 " + skill.tier() + "  ·  "
                + Math.round(skill.confidence() * 100) + "% read";
        ui.text(ui.ellipsize(sub, Math.max(20, nameRight - nameX)), nameX, y + 22, color);
        ui.g.fill(x + 12, y + 41, x + w - 12, y + 42, BORDER_SOFT);

        int bodyTop = y + 48, bodyBottom = Math.max(bodyTop + 1, y + h - 24);
        int bodyH = Math.max(1, bodyBottom - bodyTop);
        int leftX = x + 16;
        int bodyW = Math.max(40, w - 44);
        boolean twoCol = bodyW >= 560 && bodyH >= 200;
        int gap = 20;
        int leftW = twoCol ? Math.max(260, Math.round((bodyW - gap) * 0.4f)) : bodyW;
        int rightX = twoCol ? leftX + leftW + gap : leftX;
        int rightW = twoCol ? bodyW - leftW - gap : bodyW;
        if (twoCol) panel(ui, rightX - 8, bodyTop - 5, rightW + 16, bodyH + 10, 6, 0x55060C14, BORDER_SOFT);
        int scroll = Math.max(0, Math.min(dossierExpandedMaxScroll, dossierExpandedScroll));
        dossierExpandedScroll = scroll;
        ui.g.enableScissor(leftX, bodyTop, leftX + bodyW, bodyBottom);
        int contentTop = bodyTop - scroll;
        int ly = contentTop;
        drawHealthLine(ui, p, leftX, ly, leftW);
        ly += 16;
        drawEquipment(ui, p, leftX, ly, mx, my, bodyTop, bodyBottom);
        ly += 25;
        String gear = gearLine(p);
        if (!gear.isEmpty()) {
            for (String line : ui.wrap(gear, leftW)) {
                ui.text(line, leftX, ly, TEXT);
                ly += 11;
            }
        }
        String carrying = carryingLine(p);
        if (!carrying.isEmpty()) {
            for (String line : ui.wrap(carrying, leftW)) {
                ui.text(line, leftX, ly, MUTED);
                ly += 11;
            }
        }
        ly = sectionHeader(ui, "SKILL READ", leftX, ly + 3, leftW);
        int sc = skillColor(skill.overall());
        String score = String.valueOf(skill.overall());
        ui.textBold(score, leftX, ly, sc);
        int nw = ui.widthBold(score);
        ui.text("/100", leftX + nw + 2, ly + 3, FAINT);
        String tier = skill.tier() + " · " + Math.round(skill.confidence() * 100) + "% read";
        ui.textRight(ui.ellipsize(tier, Math.max(30, leftW - nw - 34)), leftX + leftW, ly + 2, sc);
        bar(ui, leftX, ly + 13, leftW, 4, skill.overall() / 100.0, sc);
        ly += 21;
        ly = drawSkillMetric(ui, "Gather", skill.gathering(), leftX, ly, leftW);
        ly = drawSkillMetric(ui, "Fight", skill.fighting(), leftX, ly, leftW);
        ly = drawSkillMetric(ui, "Bridge", skill.bridging(), leftX, ly, leftW);
        ly = drawSkillMetric(ui, "Survive", skill.survival(), leftX, ly, leftW);
        ly = drawSkillMetric(ui, "Gear", skill.gear(), leftX, ly, leftW);
        if (!skill.bridgingText().isEmpty()) {
            for (String line : ui.wrap("Bridge: " + skill.bridgingText(), leftW)) {
                ui.text(line, leftX, ly, FAINT);
                ly += 11;
            }
        }
        ly = sectionHeader(ui, "KNOWN HABITS", leftX, ly + 2, leftW);
        if (skill.habits().isEmpty()) {
            ui.text("No clear habits seen yet", leftX, ly, FAINT);
            ly += 12;
        } else {
            for (String line : ui.wrap(String.join("  ·  ", skill.habits()), leftW)) {
                ui.text(line, leftX, ly, ACCENT);
                ly += 11;
            }
        }
        ly += 2;
        ly = sectionHeader(ui, "EVIDENCE", leftX, ly, leftW);
        if (skill.evidence().isEmpty()) {
            ui.text("No evidence lines yet", leftX, ly, FAINT);
            ly += 12;
        } else {
            for (String e : skill.evidence()) {
                for (String line : ui.wrap("· " + e, leftW)) {
                    ui.text(line, leftX, ly, MUTED);
                    ly += 11;
                }
            }
        }
        ly += 2;
        String stats = statsLine(p);
        if (!stats.isEmpty()) {
            for (String line : ui.wrap(stats, leftW)) {
                ui.text(line, leftX, ly, TEXT);
                ly += 11;
            }
        }
        String place = placeLine(p, now);
        if (!place.isEmpty()) {
            for (String line : ui.wrap(place, leftW)) {
                ui.text(line, leftX, ly, FAINT);
                ly += 11;
            }
        }
        int inventoryY;
        if (twoCol) {
            inventoryY = drawFullInventory(ui, inv, rightX, contentTop, rightW);
        } else {
            int sy = Math.max(ly, contentTop) + 6;
            ui.g.fill(leftX, sy - 5, leftX + bodyW, sy - 4, BORDER_SOFT);
            inventoryY = drawFullInventory(ui, inv, leftX, sy, bodyW);
        }
        ui.g.disableScissor();
        int contentBottom = Math.max(ly, inventoryY) + scroll - bodyTop;
        dossierExpandedMaxScroll = Math.max(0, contentBottom - bodyH + 6);
        dossierExpandedScroll = Math.min(dossierExpandedScroll, dossierExpandedMaxScroll);
        drawScrollbar(ui, x + w - 14, bodyTop, bodyH, scroll, dossierExpandedMaxScroll, alpha(TEXT, 0x55));
        String hint = "Esc or Collapse: back to dossier  ·  Scroll: move through all player data";
        ui.text(ui.ellipsize(hint, Math.max(20, w - 32)), x + 16, y + h - 15, FAINT);
        if (closeHot) ui.tooltip("expanded-close", "Close dossier");
    }

    /** Draws every known-inventory row and returns the y just below the last row. */
    private static int drawFullInventory(Ui ui, PlayerInventory.Report inv, int x, int y, int w) {
        int cy = sectionHeader(ui, "INVENTORY GUESS (" + inv.lines().size() + ")", x, y, w);
        if (!hasResourceRows(inv)) {
            for (String line : ui.wrap(resourceLead(inv), w)) {
                ui.text(line, x, cy, inv.lines().isEmpty() || inv.resourceLine().startsWith("No ")
                        ? FAINT : DIAMOND);
                cy += 11;
            }
        }
        cy += 4;
        for (PlayerInventory.Line line : inv.lines()) {
            drawInventoryRow(ui, line, x, cy, w);
            cy += INV_ROW;
        }
        return cy;
    }

    private void drawBedDefence(Ui ui, TeamIntel t, int mx, int my, long now) {
        int color = team(t);
        int w = Math.max(1, Math.min(660, mapW - 20));
        int h = Math.max(64, Math.min(mapViewH - 16, mapH - 4));
        int x = mapX + 10, y = mapY + Math.max(0, Math.min(mapH - h, mapViewH - h - 10));
        bedOverlayRect = new int[]{x, y, w, h};
        if (inside(mx, my, bedOverlayRect)) ui.cursor(CursorTypes.ARROW);
        Render2D.shadow(ui.g, x, y, w, h, 8, 5, 0x90000000);
        panel(ui, x, y, w, h, 8, 0xF70B1421, alpha(color, 0xAA));
        Render2D.roundRect(ui.g, x + 1, y + 7, 3, h - 14, 1, color);
        int badgeY = y + 9;
        Render2D.roundRect(ui.g, x + 10, badgeY, 20, 20, 6, color);
        String letter = t.letter == null || t.letter.isEmpty() ? TeamColors.initial(t.name) : t.letter;
        ui.textBold(letter, x + 20 - ui.widthBold(letter) / 2, badgeY + 6, Colors.contrastText(color));
        int nameX = x + 36;
        int closeX = x + w - 22, closeY = y + 8;
        bedCloseRect = new int[]{closeX, closeY, 16, 16};
        boolean closeHot = inside(mx, my, bedCloseRect);
        if (closeHot) {
            ui.cursor(CursorTypes.POINTING_HAND);
            panel(ui, closeX, closeY, 16, 16, 5, alpha(TEXT, 0x1E), BORDER);
        }
        ui.icon(Icon.CLOSE, closeX + 4, closeY + 4, 8, closeHot ? TEXT : MUTED);
        int nameRight = closeX - 6;
        ui.textBold(ui.ellipsize(t.name + " bed defence", Math.max(20, nameRight - nameX)), nameX, y + 8, TEXT);
        String state = bedState(t);
        String sub = state + (t.defence == null ? "" : " · measured " + ago(t.defence.seenAt(), now));
        ui.text(ui.ellipsize(sub, Math.max(20, nameRight - nameX)), nameX, y + 19, MUTED);
        ui.g.fill(x + 10, y + 33, x + w - 10, y + 34, BORDER_SOFT);

        int bodyTop = y + 39, bodyBottom = y + h - 7;
        int cx = x + 12;
        int cw = Math.max(40, w - 28);
        int scroll = Math.max(0, Math.min(bedMaxScroll, bedScroll));
        bedScroll = scroll;
        ui.g.enableScissor(cx, bodyTop, cx + cw, bodyBottom);
        int cy = bodyTop - scroll;
        if (t.bedPos != null) {
            BlockPos bp = t.bedPos.value();
            ui.text("Bed at X " + bp.getX() + " Y " + bp.getY() + " Z " + bp.getZ() + " · seen "
                    + ago(t.bedPos.seenAt(), now), cx, cy, TEXT);
            cy += 13;
        }
        if (t.bed != null && t.bed.value() == BedwarsTexts.Status.NO_BED && t.brokenBy != null) {
            ui.text("Broken by " + t.brokenBy + (t.brokenAt > 0 ? " · " + ago(t.brokenAt, now) : ""),
                    cx, cy, MUTED);
            cy += 13;
        }
        if (t.defence == null) {
            cy += 4;
            ui.text("Defence not measured yet", cx, cy, TEXT);
            cy += 13;
            for (String line : ui.wrap("Bedwars Intel measures block layers when the bed is in loaded chunks.",
                    cw)) {
                ui.text(line, cx, cy, FAINT);
                cy += 11;
            }
            ui.g.disableScissor();
            bedMaxScroll = 0;
            bedScroll = 0;
            if (closeHot) ui.tooltip("bed-close", "Close bed defence");
            return;
        }
        BedDefence.Report report = BedDefence.report(t.defence.value());
        String countWord = report.layerCount() == 1 ? " layer measured" : " layers measured";
        String summary = report.layerCount() + countWord + " · " + report.filledLayers() + " with blocks · "
                + report.totalBlocks() + " blocks · " + report.totalGaps() + " gaps";
        for (String line : ui.wrap(summary, cw)) {
            ui.text(line, cx, cy, TEXT);
            cy += 11;
        }
        cy += 3;
        int fillColor = report.totalGaps() == 0 && report.totalBlocks() > 0 ? GOOD : ACCENT;
        bar(ui, cx, cy, cw, 4, report.fill(), fillColor);
        cy += 9;
        ui.text(Math.round(report.fill() * 100) + "% filled · " + report.totalCells() + " cells checked",
                cx, cy, FAINT);
        cy += 14;
        if (!report.materials().isEmpty()) {
            StringBuilder mats = new StringBuilder("Materials: ");
            for (int i = 0; i < report.materials().size(); i++) {
                BedDefence.BlockCount b = report.materials().get(i);
                if (i > 0) mats.append(" · ");
                mats.append(b.name()).append(" ×").append(b.count());
            }
            for (String line : ui.wrap(mats.toString(), cw)) {
                ui.text(line, cx, cy, MUTED);
                cy += 11;
            }
            cy += 3;
        }
        if (t.bed != null && t.bed.value() != BedwarsTexts.Status.BED) {
            ui.text("Bed is gone; this is the last measured defence.", cx, cy, FAINT);
            cy += 13;
        }
        cy = sectionHeader(ui, "LAYERS (" + report.layers().size() + ")", cx, cy, cw);
        if (report.layers().isEmpty()) {
            ui.text("No layers measured", cx, cy, FAINT);
            cy += 12;
        }
        for (BedDefence.LayerRow layer : report.layers()) {
            int layerColor = layer.blocks() == 0 ? FAINT : layer.gaps() == 0 ? GOOD : WARN;
            ui.textBold("Layer " + layer.index(), cx, cy, layerColor);
            String counts = layer.blocks() + (layer.blocks() == 1 ? " block" : " blocks") + " · "
                    + layer.gaps() + (layer.gaps() == 1 ? " gap" : " gaps");
            ui.textRight(counts, cx + cw, cy, layer.blocks() == 0 ? FAINT : MUTED);
            cy += 11;
            bar(ui, cx, cy, cw, 3, layer.fill(), layerColor);
            cy += 7;
            if (layer.blocksById().isEmpty()) {
                ui.text("No blocks in this layer", cx + 2, cy, FAINT);
                cy += 12;
            } else {
                for (BedDefence.BlockCount block : layer.blocksById()) {
                    item(ui, stack(block.id()), cx + 2, cy + 1);
                    ui.text(ui.ellipsize(block.name(), Math.max(20, cw - 46)), cx + 21, cy + 4, TEXT);
                    ui.textRight("×" + block.count(), cx + cw, cy + 4, MUTED);
                    cy += 18;
                }
            }
            cy += 6;
        }
        ui.g.disableScissor();
        bedMaxScroll = Math.max(0, cy + scroll + 4 - bodyBottom);
        bedScroll = Math.min(bedScroll, bedMaxScroll);
        drawScrollbar(ui, x + w - 10, bodyTop, bodyBottom - bodyTop, scroll, bedMaxScroll,
                alpha(TEXT, 0x40));
        if (closeHot) ui.tooltip("bed-close", "Close bed defence");
    }

    private static String bedState(TeamIntel t) {
        if (t.bed == null) return "Bed state unknown";
        return switch (t.bed.value()) {
            case BED -> "Bed standing";
            case NO_BED -> "Bed broken";
            case OUT -> "Team eliminated";
        };
    }

    /** A section title with a thin rule filling the rest of the column. */
    private static int sectionHeader(Ui ui, String title, int x, int y, int w) {
        int tw = ui.textBold(title, x, y, ACCENT_2);
        ui.g.fill(x + tw + 6, y + 4, x + w, y + 5, BORDER_SOFT);
        return y + 12;
    }

    private static int drawSkillMetric(Ui ui, String label, PlayerSkill.Metric m, int x, int y, int w) {
        int color = m.known() ? skillColor(m.score()) : FAINT;
        ui.text(label, x, y, MUTED);
        int labelW = 48;
        int barX = x + labelW;
        int valueW = 24;
        int barW = Math.max(16, w - labelW - valueW - 4);
        if (m.known()) bar(ui, barX, y + 2, barW, 4, m.score() / 100.0, color);
        else Render2D.roundRect(ui.g, barX, y + 2, barW, 4, 2, 0x18FFFFFF);
        ui.textRight(m.known() ? String.valueOf(m.score()) : "?", x + w, y, color);
        return y + 11;
    }

    private static int skillColor(int score) {
        if (score >= 72) return GOOD;
        if (score >= 52) return ACCENT;
        if (score >= 36) return WARN;
        return DANGER;
    }

    private static void drawInventoryRow(Ui ui, PlayerInventory.Line line, int x, int y, int w) {
        int color = inventoryColor(line.group());
        item(ui, stack(line.iconId()), x, y + 1);
        int gx = x + 19;
        ui.text(shortGroup(line.group()), gx, y + 4, color);
        int labelX = gx + 36;
        String detail = ui.ellipsize(line.detail(), Math.max(36, w / 2));
        int detailW = ui.width(detail);
        int avail = x + w - 4 - labelX - detailW - 6;
        if (avail < 28) {
            detail = ui.ellipsize(line.detail(), Math.max(24, w / 3));
            detailW = ui.width(detail);
            avail = x + w - 4 - labelX - detailW - 6;
        }
        ui.text(ui.ellipsize(line.label(), Math.max(20, avail)), labelX, y + 4, TEXT);
        ui.textRight(detail, x + w - 4, y + 4, FAINT);
    }

    /** True when the scrollable rows already show each resource with its icon and basis. */
    private static boolean hasResourceRows(PlayerInventory.Report inv) {
        for (PlayerInventory.Line line : inv.lines()) {
            if (line.group().equals("Resources")) return true;
        }
        return false;
    }

    private static String resourceLead(PlayerInventory.Report inv) {
        return inv.lines().isEmpty() ? inv.resourceLine() : "Resources (guess): " + inv.resourceLine();
    }

    private static String shortGroup(String group) {
        return switch (group) {
            case "Equipped" -> "Equip";
            case "Held" -> "Held";
            case "Tools" -> "Tool";
            case "Combat" -> "Fight";
            case "Resources" -> "Res";
            case "Blocks" -> "Block";
            case "Gear" -> "Gear";
            default -> "Item";
        };
    }

    private static int inventoryColor(String group) {
        return switch (group) {
            case "Equipped" -> ACCENT_2;
            case "Held" -> GOOD;
            case "Tools" -> GOLD;
            case "Combat" -> WARN;
            case "Resources" -> EMERALD;
            case "Blocks" -> ACCENT;
            case "Gear" -> ACCENT_2;
            default -> MUTED;
        };
    }

    private void drawTeamReview(Ui ui, IntelModel model, TeamIntel t, int mx, int my, long now) {
        int color = team(t);
        int w = Math.max(140, Math.min(640, mapW - 20));
        int h = Math.max(44, mapViewH - 16);
        int x = mapX + 10, y = mapY + mapViewH - h - 10;
        teamOverlayRect = new int[]{x, y, w, h};
        String cacheKey = "t:" + t.name;
        if (!cacheKey.equals(detailCacheKey) || now - detailCacheAt > 200) {
            detailTeam = TeamAnalysis.assess(t, model, now);
            detailAdvice = t.yours ? null : TeamAnalysis.advise(t, model.yourTeam(), model, now);
            detailCacheKey = cacheKey;
            detailCacheAt = now;
        }
        TeamAnalysis.TeamAssessment a = detailTeam;
        TeamAnalysis.AttackAdvice advice = detailAdvice;
        Render2D.shadow(ui.g, x, y, w, h, 8, 5, 0x90000000);
        panel(ui, x, y, w, h, 8, 0xF70B1421, alpha(color, 0xAA));
        Render2D.roundRect(ui.g, x + 1, y + 7, 3, h - 14, 1, color);
        int badgeY = y + 9;
        Render2D.roundRect(ui.g, x + 10, badgeY, 20, 20, 6, color);
        String letter = t.letter == null || t.letter.isEmpty() ? TeamColors.initial(t.name) : t.letter;
        ui.textBold(letter, x + 20 - ui.widthBold(letter) / 2, badgeY + 6, Colors.contrastText(color));
        int nameX = x + 36;
        int closeX = x + w - 22, closeY = y + 8;
        teamCloseRect = new int[]{closeX, closeY, 16, 16};
        boolean closeHot = inside(mx, my, teamCloseRect);
        if (closeHot) panel(ui, closeX, closeY, 16, 16, 5, alpha(TEXT, 0x1E), BORDER);
        ui.icon(Icon.CLOSE, closeX + 4, closeY + 4, 8, closeHot ? TEXT : MUTED);
        int nameRight = closeX - 6;
        int nameW = ui.textBold(ui.ellipsize(t.name, Math.max(20, nameRight - nameX - 44)), nameX, y + 8, TEXT);
        if (t.yours) {
            int youW = ui.width("YOU") + 8;
            int yx = Math.min(nameRight - youW, nameX + nameW + 5);
            panel(ui, yx, y + 7, youW, 12, 6, alpha(ACCENT, 0x26), alpha(ACCENT, 0x80));
            ui.textCentered("YOU", yx + youW / 2, y + 9, ACCENT);
        }
        String mode = IntelText.modeName(model.teamSize(), model.knownTeamSize());
        String sub = "Team review" + (mode.isEmpty() ? "" : " · " + mode) + " · " + aliveSummary(a) + " · "
                + bedShort(t);
        ui.text(ui.ellipsize(sub, Math.max(20, nameRight - nameX)), nameX, y + 19, MUTED);
        ui.g.fill(x + 10, y + 33, x + w - 10, y + 34, BORDER_SOFT);
        int bodyTop = y + 39, bodyBottom = y + h - 7;
        int bodyH = Math.max(1, bodyBottom - bodyTop);
        boolean twoCol = w >= 480 && bodyH >= 170;
        int leftX = x + 12, leftW = twoCol ? (w - 36) / 2 : w - 24;
        int rightX = twoCol ? leftX + leftW + 12 : leftX;
        int rightW = twoCol ? w - 36 - leftW : w - 24;
        if (twoCol) {
            drawTeamLeft(ui, a, leftX, bodyTop, leftW, bodyBottom);
            drawTeamRight(ui, t, a, advice, rightX, bodyTop, rightW, bodyTop, bodyBottom, mx, my);
        } else {
            int ly = drawTeamLeft(ui, a, leftX, bodyTop, leftW, bodyBottom);
            if (advice != null && ly + 40 <= bodyBottom) {
                YCursor c = new YCursor(ly + 2);
                drawAdviceCard(ui, advice, leftX, c, leftW);
                ly = c.y;
            }
            if (ly + 22 <= bodyBottom) {
                ly = sectionHeader(ui, "MEMBERS", leftX, ly + 2, leftW);
                for (TeamAnalysis.Member m : a.members()) {
                    if (ly + 11 > bodyBottom) break;
                    String line = m.player().name + " · " + lifeText(m.player()) + " · " + briefGear(m.player());
                    ui.text(ui.ellipsize(line, Math.max(20, leftW - 52)), leftX, ly, TEXT);
                    ui.textRight(m.skill().overall() + " " + m.skill().tier(), leftX + leftW, ly,
                            skillColor(m.skill().overall()));
                    teamMemberRects.put(m.player().name, new int[]{leftX, ly - 1, leftW, 12});
                    ly += 11;
                }
            }
            teamMaxScroll = 0;
            teamScroll = 0;
        }
        if (closeHot) ui.tooltip("team-close", "Close team review");
    }

    private static int drawTeamLeft(Ui ui, TeamAnalysis.TeamAssessment a, int x, int y, int w, int bottom) {
        int ly = sectionHeader(ui, "TEAM SKILL", x, y, w);
        if (ly + 24 > bottom) return ly;
        int sc = skillColor(a.overall());
        String score = String.valueOf(a.overall());
        ui.textBold(score, x, ly, sc);
        int nw = ui.widthBold(score);
        ui.text("/100", x + nw + 2, ly + 3, FAINT);
        String tier = a.tier() + " · " + Math.round(a.confidence() * 100) + "% read";
        ui.textRight(ui.ellipsize(tier, Math.max(30, w - nw - 34)), x + w, ly + 2, sc);
        bar(ui, x, ly + 13, w, 4, a.overall() / 100.0, sc);
        ly += 21;
        ly = drawSkillMetric(ui, "Gather", a.gathering(), x, ly, w);
        ly = drawSkillMetric(ui, "Fight", a.fighting(), x, ly, w);
        ly = drawSkillMetric(ui, "Bridge", a.bridging(), x, ly, w);
        ly = drawSkillMetric(ui, "Survive", a.survival(), x, ly, w);
        ly = drawSkillMetric(ui, "Gear", a.gear(), x, ly, w);
        if (ly + 12 <= bottom) ly = sectionHeader(ui, "HABITS", x, ly + 1, w);
        if (ly + 9 <= bottom) {
            String habits = a.habits().isEmpty() ? "No clear habits seen yet" : String.join(" · ", a.habits());
            for (String line : ui.wrap(habits, w)) {
                if (ly + 9 > bottom) break;
                ui.text(line, x, ly, a.habits().isEmpty() ? FAINT : ACCENT);
                ly += 11;
            }
        }
        ly = drawTextSection(ui, "STRENGTHS", a.strengths(), x, ly + 1, w, bottom);
        return drawTextSection(ui, "WEAKNESSES", a.weaknesses(), x, ly + 1, w, bottom);
    }

    private static int drawTextSection(Ui ui, String title, List<String> items, int x, int y, int w, int bottom) {
        if (y + 12 > bottom) return y;
        int ly = sectionHeader(ui, title, x, y, w);
        for (String item : items) {
            if (ly + 9 > bottom) break;
            ui.text(ui.ellipsize("· " + item, w), x, ly, MUTED);
            ly += 11;
        }
        return ly;
    }

    private void drawTeamRight(Ui ui, TeamIntel t, TeamAnalysis.TeamAssessment a,
                               TeamAnalysis.AttackAdvice advice, int x, int top, int w, int clipTop, int bottom,
                               int mx, int my) {
        panel(ui, x - 5, clipTop - 4, w + 10, bottom - clipTop + 6, 6, 0x55060C14, BORDER_SOFT);
        int scroll = Math.max(0, Math.min(teamMaxScroll, teamScroll));
        teamScroll = scroll;
        ui.g.enableScissor(x, clipTop, x + w, bottom);
        YCursor c = new YCursor(clipTop - scroll);
        if (advice != null) drawAdviceCard(ui, advice, x, c, w);
        else drawOwnTeamCard(ui, a, x, c, w);
        headerInCursor(ui, "MEMBERS (" + a.members().size() + ")", x, c, w);
        if (a.members().isEmpty()) {
            ui.text("No players seen yet", x, c.y, FAINT);
            c.y += 12;
        } else {
            int tc = team(t);
            for (TeamAnalysis.Member m : a.members()) {
                PlayerIntel p = m.player();
                PlayerSkill.Assessment sk = m.skill();
                int rowY = c.y;
                boolean visible = rowY >= clipTop && rowY + 24 <= bottom;
                boolean hot = visible && mx >= x && mx < x + w && my >= rowY && my < rowY + 24;
                if (hot) panel(ui, x, rowY, w - 2, 24, 4, alpha(ACCENT, 0x1C), alpha(ACCENT, 0x70));
                Render2D.circle(ui.g, x + 9, rowY + 12, 6, alpha(tc, 0x90));
                String initial = TeamColors.initial(p.name);
                ui.textBold(initial, x + 9 - ui.widthBold(initial) / 2, rowY + 8, Colors.contrastText(tc));
                ui.textBold(ui.ellipsize(p.name, Math.max(24, w / 2)), x + 20, rowY + 2, TEXT);
                ui.text(lifeText(p), x + 20, rowY + 13, lifeColor(p));
                int rightW = Math.max(40, w / 2 - 8);
                ui.textRight(ui.ellipsize(sk.overall() + " " + sk.tier(), rightW), x + w - 6, rowY + 2,
                        skillColor(sk.overall()));
                ui.textRight(ui.ellipsize(briefGear(p), rightW), x + w - 6, rowY + 13, MUTED);
                if (visible) teamMemberRects.put(p.name, new int[]{x, rowY, w - 2, 24});
                c.y += 26;
            }
        }
        c.y += 2;
        headerInCursor(ui, "GEAR & RESOURCES", x, c, w);
        String upgrades = t.upgrades.isEmpty() ? "none seen" : String.join(", ", t.upgrades.keySet());
        wrapped(ui, "Upgrades: " + upgrades, x, c, w, MUTED);
        String gearText = a.knownGear() == 0 ? "Gear: not seen"
                : "Gear: average " + GearReader.armourName(a.avgArmour()) + " armour · "
                + GearReader.swordName(a.avgSword()) + " (" + a.knownGear() + " seen)";
        wrapped(ui, gearText, x, c, w, MUTED);
        if (a.specials() > 0) wrapped(ui, "Fire charges / TNT / pearls held: " + a.specials(), x, c, w, MUTED);
        String resources = a.resources().isEmpty() ? "no resource pickups seen" : joinCounts(a.resources(), 5);
        wrapped(ui, "Resources: " + resources, x, c, w, a.resources().isEmpty() ? FAINT : DIAMOND);
        String bought = a.purchases().isEmpty() ? "nothing seen" : joinCounts(a.purchases(), 5);
        wrapped(ui, "Bought: " + bought, x, c, w, MUTED);
        if (a.teamKills() + a.teamFinals() + a.teamDeaths() + a.bedBreaks() > 0) {
            wrapped(ui, "Record: " + a.teamKills() + " K · " + a.teamFinals() + " FK · " + a.teamDeaths()
                    + " D · " + a.bedBreaks() + " beds", x, c, w, MUTED);
        }
        ui.g.disableScissor();
        int contentBottom = c.y + scroll + 4;
        teamMaxScroll = Math.max(0, contentBottom - bottom);
        drawScrollbar(ui, x + w - 3, clipTop, bottom - clipTop, scroll, teamMaxScroll,
                alpha(TEXT, 0x40));
    }

    private static void drawAdviceCard(Ui ui, TeamAnalysis.AttackAdvice advice, int x, YCursor c, int w) {
        int color = verdictColor(advice.verdict());
        List<String> lines = new ArrayList<>();
        for (String reason : advice.reasons()) {
            for (String l : ui.wrap("· " + reason, w - 20)) {
                if (!l.isBlank()) lines.add(l);
            }
        }
        int cardH = 39 + lines.size() * 11 + 6;
        panel(ui, x, c.y, w, cardH, 6, 0xE60A121D, alpha(color, 0x88));
        Render2D.roundRect(ui.g, x + 1, c.y + 5, 3, cardH - 10, 1, color);
        ui.textBold(ui.ellipsize(advice.verdict(), Math.max(20, w - 76)), x + 10, c.y + 7, color);
        ui.textRight(advice.score() + "/100", x + w - 8, c.y + 7, TEXT);
        String sub = advice.summary() + " · " + Math.round(advice.confidence() * 100) + "% read";
        ui.text(ui.ellipsize(sub, w - 20), x + 10, c.y + 19, MUTED);
        bar(ui, x + 10, c.y + 31, w - 20, 4, advice.score() / 100.0, color);
        int ly = c.y + 39;
        for (String l : lines) {
            ui.text(l, x + 10, ly, MUTED);
            ly += 11;
        }
        c.y += cardH + 6;
    }

    private static void drawOwnTeamCard(Ui ui, TeamAnalysis.TeamAssessment a, int x, YCursor c, int w) {
        int cardH = 52;
        panel(ui, x, c.y, w, cardH, 6, 0xE60A121D, alpha(ACCENT, 0x80));
        Render2D.roundRect(ui.g, x + 1, c.y + 5, 3, cardH - 10, 1, ACCENT);
        ui.textBold("YOUR TEAM", x + 10, c.y + 7, ACCENT);
        ui.textRight(a.overall() + "/100 · " + Math.round(a.confidence() * 100) + "% read", x + w - 8, c.y + 7,
                TEXT);
        ui.text(ui.ellipsize(a.tier() + " · " + aliveSummary(a), w - 20), x + 10, c.y + 19, MUTED);
        bar(ui, x + 10, c.y + 31, w - 20, 4, a.overall() / 100.0, ACCENT);
        ui.text(ui.ellipsize("Open an enemy team to see attack advice", w - 20), x + 10, c.y + 40, FAINT);
        c.y += cardH + 6;
    }

    private static void headerInCursor(Ui ui, String title, int x, YCursor c, int w) {
        c.y = sectionHeader(ui, title, x, c.y, w) + 1;
    }

    private static void wrapped(Ui ui, String text, int x, YCursor c, int w, int color) {
        for (String line : ui.wrap(text, w)) {
            if (line.isBlank()) continue;
            ui.text(line, x, c.y, color);
            c.y += 11;
        }
    }

    private static int verdictColor(String verdict) {
        if (verdict.startsWith("Good")) return GOOD;
        if (verdict.startsWith("Even")) return WARN;
        if (verdict.startsWith("Risky")) return GOLD;
        if (verdict.startsWith("Avoid")) return DANGER;
        if (verdict.startsWith("Scout")) return ACCENT_2;
        return MUTED;
    }

    private static String aliveSummary(TeamAnalysis.TeamAssessment a) {
        if (!a.aliveKnown()) return "alive count unknown";
        int down = Math.max(0, a.knownLife() - a.alive());
        return a.alive() + " of " + a.capacity() + " alive" + (down > 0 ? " · " + down + " down" : "");
    }

    private static String bedShort(TeamIntel t) {
        if (t.bed == null) return "bed unknown";
        return switch (t.bed.value()) {
            case BED -> "bed alive";
            case NO_BED -> "no bed";
            case OUT -> "eliminated";
        };
    }

    private static String briefGear(PlayerIntel p) {
        if (p.gear == null) return "no gear seen";
        GearReader.Gear g = p.gear.value();
        return GearReader.armourName(g.armour()) + " · " + swordText(p, g);
    }

    private static String joinCounts(Map<String, Integer> map, int max) {
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (Map.Entry<String, Integer> e : map.entrySet()) {
            if (n >= max) {
                sb.append(" +").append(map.size() - max);
                break;
            }
            if (n > 0) sb.append(" · ");
            sb.append(e.getKey()).append(" ×").append(e.getValue());
            n++;
        }
        return sb.toString();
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

    private void drawEquipment(Ui ui, PlayerIntel p, int x, int y, int mx, int my, int clipTop,
                               int clipBottom) {
        GearReader.Seen worn = p.worn != null ? p.worn.value() : null;
        String[] ids = worn == null ? new String[6]
                : new String[]{worn.helmet(), worn.chest(), worn.legs(), worn.boots(), worn.mainHand(),
                worn.offHand()};
        String[] labels = {"Head", "Chest", "Legs", "Feet", "Main hand", "Off hand"};
        int sx = x;
        for (int i = 0; i < 6; i++) {
            if (i == 4) sx += 6;
            boolean hot = my >= clipTop && my < clipBottom && mx >= sx && mx < sx + 18 && my >= y
                    && my < y + 18;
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

    private static void drawScrollbar(Ui ui, int x, int y, int h, int scroll, int maxScroll, int color) {
        if (maxScroll <= 0 || h <= 4) return;
        int trackH = h - 4;
        int barH = Math.min(trackH,
                Math.max(12, Math.round(trackH * (h / (float) (h + maxScroll)))));
        float ratio = Math.max(0f, Math.min(1f, scroll / (float) maxScroll));
        int barY = y + 2 + Math.round((trackH - barH) * ratio);
        Render2D.roundRect(ui.g, x, barY, 3, barH, 1, color);
    }

    private static void drawActionButton(Ui ui, int x, int y, int w, String label, int mx, int my,
                                         String tipKey, String tip) {
        boolean hot = mx >= x && mx < x + w && my >= y && my < y + 15;
        panel(ui, x, y, w, 15, 7, hot ? alpha(ACCENT, 0x30) : alpha(ACCENT, 0x14),
                alpha(ACCENT, hot ? 0xA0 : 0x55));
        ui.text(label, x + 6, y + 4, ACCENT);
        if (hot) {
            ui.cursor(CursorTypes.POINTING_HAND);
            ui.tooltip(tipKey, tip);
        }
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
        // the sheet's key can be a mouse button; the left one stays the board's own
        if (event.button() != 0 && Erebus.sheetKey() != null && Erebus.sheetKey().matchesMouse(event)) {
            close();
            return true;
        }
        double mx = toLocalX(event.x()), my = toLocalY(event.y());
        int ix = (int) Math.floor(mx), iy = (int) Math.floor(my);
        if (event.button() == 0 && dossierExpanded && inside(ix, iy, expandedRect)) {
            if (inside(ix, iy, expandedCloseRect)) {
                closeDetail();
            } else if (inside(ix, iy, expandedCollapseRect)) {
                dossierExpanded = false;
                dossierExpandedScroll = 0;
            } else if (inside(ix, iy, expandedTeamRect) && selectedPlayer != null
                    && BedwarsIntel.model() != null) {
                PlayerIntel p = BedwarsIntel.model().player(selectedPlayer);
                if (p != null && p.team != null) selectTeam(p.team);
            }
            return true;
        }
        if (event.button() == 0 && inside(ix, iy, teamOverlayRect)) {
            if (inside(ix, iy, teamCloseRect)) {
                closeDetail();
            } else {
                for (Map.Entry<String, int[]> e : teamMemberRects.entrySet()) {
                    if (inside(ix, iy, e.getValue())) {
                        selectPlayer(e.getKey());
                        break;
                    }
                }
            }
            return true;
        }
        if (event.button() == 0 && inside(ix, iy, bedOverlayRect)) {
            if (inside(ix, iy, bedCloseRect)) closeDetail();
            return true;
        }
        if (event.button() == 0 && inside(ix, iy, dossierRect)) {
            if (inside(ix, iy, dossierCloseRect)) {
                closeDetail();
            } else if (inside(ix, iy, dossierExpandRect) && selectedPlayer != null) {
                dossierExpanded = true;
                dossierExpandedScroll = 0;
            } else if (inside(ix, iy, dossierTeamRect) && selectedPlayer != null
                    && BedwarsIntel.model() != null) {
                PlayerIntel p = BedwarsIntel.model().player(selectedPlayer);
                if (p != null && p.team != null) selectTeam(p.team);
            }
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        double mx = toLocalX(x), my = toLocalY(y);
        int ix = (int) Math.floor(mx), iy = (int) Math.floor(my);
        int step = (int) Math.round(scrollY * 18);
        if (dossierExpanded && inside(ix, iy, expandedRect)) {
            dossierExpandedScroll = Math.max(0,
                    Math.min(dossierExpandedMaxScroll, dossierExpandedScroll - step));
            return true;
        }
        if (inside(ix, iy, teamOverlayRect)) {
            teamScroll = Math.max(0, Math.min(teamMaxScroll, teamScroll - step));
            return true;
        }
        if (inside(ix, iy, bedOverlayRect)) {
            bedScroll = Math.max(0, Math.min(bedMaxScroll, bedScroll - step));
            return true;
        }
        if (inside(ix, iy, dossierRect)) {
            dossierScroll = Math.max(0, Math.min(dossierMaxScroll, dossierScroll - step));
            return true;
        }
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    /** The key that opened the sheet closes it, whatever it is bound to. */
    @Override
    public boolean keyPressed(KeyEvent event) {
        KeyMapping sheetKey = Erebus.sheetKey();
        if (sheetKey != null && sheetKey.matches(event)) {
            close();
            return true;
        }
        return super.keyPressed(event);
    }

    /** What the sheet's key is called and {@code then}, for the hints; nothing when it has no key. */
    private static String sheetKeyHint(String then) {
        KeyMapping sheetKey = Erebus.sheetKey();
        if (sheetKey == null || sheetKey.isUnbound()) return "";
        return sheetKey.getTranslatedKeyMessage().getString() + then;
    }

    @Override
    protected boolean onKey(int key, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (dossierExpanded) {
                dossierExpanded = false;
                dossierExpandedScroll = 0;
            } else if (detailOpen()) {
                closeDetail();
            } else {
                close();
            }
            return true;
        }
        if (dossierExpanded) return false;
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

    /** The header's close button; the screen also closes on its own key and Esc. */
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
            if (hot) ui.tooltip("close-board", "Close (" + sheetKeyHint(" / ") + "Esc)");
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (button != 0 || !contains(mx, my)) return false;
            close();
            return true;
        }
    }

    // ------------------------------------------------------------------------------------------------ roster

    private record RowHit(int x, int y, int w, int h, String teamKey, String playerName, boolean fold) {
    }

    private record BedHit(int x, int y, int w, int h, String team) {
    }

    /** Scrollable list of team cards and their players, drawn live from the model. */
    private final class RosterView extends Widget {
        private final ScrollPanel scroll;
        private final List<RowHit> rows = new ArrayList<>();
        private final List<BedHit> bedHits = new ArrayList<>();

        RosterView(int x, int y, int w, ScrollPanel scroll) {
            this.scroll = scroll;
            bounds(x, y, w, 1);
        }

        @Override
        public void render(Ui ui, int mx, int my) {
            long now = System.currentTimeMillis();
            IntelModel model = BedwarsIntel.model();
            rows.clear();
            bedHits.clear();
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
            boolean chevronHot = mx >= chevronX - 4 && mx < chevronX + 14 && my >= y + 2 && my < y + 26;
            ui.icon(collapsed ? Icon.CHEVRON_RIGHT : Icon.CHEVRON_DOWN, chevronX, y + 10, 8,
                    chevronHot ? TEXT : MUTED);
            int[] bedRect = drawBedPill(ui, t, chevronX - 5, y + 6);
            boolean bedHot = mx >= bedRect[0] && mx < bedRect[0] + bedRect[2] && my >= bedRect[1]
                    && my < bedRect[1] + bedRect[3];
            if (hot) {
                if (chevronHot) ui.tooltip("roster-team-" + key, "Fold or open this team");
                else if (bedHot) ui.tooltip("roster-bed-" + key, "Open " + t.name + " bed defence");
                else ui.tooltip("roster-team-" + key, "Open team review");
            }
            int bedX = bedRect[0];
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
                for (ThreatRules.Score fs : frameScores) {
                    if (fs.team().equalsIgnoreCase(t.name)) {
                        score = fs;
                        break;
                    }
                }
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
            String roster = playerCount == 0 ? "" : playerCount + (playerCount == 1 ? " player · " : " players · ");
            String rest = roster + (layers < 0 ? "defence ?" : layers == 0 ? "no defence" : layers + " defence")
                    + (score == null ? "" : " · " + Math.round(score.confidence() * 100) + "% read");
            ui.text(ui.ellipsize(rest, Math.max(10, x + w - 7 - sx)), sx, y + 26, MUTED);
            if (!upgrades.isEmpty()) {
                ui.text(ui.ellipsize("Upgrades: " + upgrades, w - 44), x + 34, y + 38, FAINT);
            }
            rows.add(new RowHit(chevronX - 4, y + 4, 22, 22, key, null, true));
            rows.add(new RowHit(x, y, w, headerH, key, null, false));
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
            rows.add(new RowHit(x, y, w, headerH, key, null, false));
            if (collapsed) return y + totalH + 5;
            int py = y + headerH + 1;
            for (PlayerIntel p : loose) {
                drawPlayerRow(ui, p, color, x, py, w, now, mx, my, key);
                py += ROW_H;
            }
            return y + Math.max(totalH, py - y + 4) + 5;
        }

        /** The small bed-state badge at the right of a team header: returns its hit box {x, y, w, h}. */
        private int[] drawBedPill(Ui ui, TeamIntel t, int right, int y) {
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
            bedHits.add(new BedHit(x, y, w, 13, t.name));
            return new int[]{x, y, w, 13};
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
            if (!icon.isEmpty()) item(ui, icon, x + w - 18, y + 15);
            rows.add(new RowHit(x, y, w, ROW_H - 2, null, p.name, false));
        }

        @Override
        public boolean mouseClicked(Ui ui, double mx, double my, int button) {
            if (button != 0) return false;
            // Bed badges sit inside team headers too: a bed click opens defence, not the team review.
            for (int i = bedHits.size() - 1; i >= 0; i--) {
                BedHit b = bedHits.get(i);
                if (mx < b.x || mx >= b.x + b.w || my < b.y || my >= b.y + b.h) continue;
                selectBed(b.team);
                return true;
            }
            // Fold hit boxes sit inside team headers, so test them before the header rows.
            for (int pass = 0; pass < 2; pass++) {
                for (int i = rows.size() - 1; i >= 0; i--) {
                    RowHit r = rows.get(i);
                    if ((pass == 0) != r.fold) continue;
                    if (mx < r.x || mx >= r.x + r.w || my < r.y || my >= r.y + r.h) continue;
                    if (r.playerName != null) {
                        selectPlayer(r.playerName);
                    } else if (r.teamKey != null) {
                        boolean unassigned = r.teamKey.equals("team:__unassigned");
                        if (r.fold || unassigned) {
                            if (!collapsedTeams.add(r.teamKey)) collapsedTeams.remove(r.teamKey);
                        } else {
                            selectTeam(r.teamKey.substring("team:".length()));
                        }
                    }
                    return true;
                }
            }
            return false;
        }
    }
}
