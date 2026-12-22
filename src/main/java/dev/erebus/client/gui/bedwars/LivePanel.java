package dev.erebus.client.gui.bedwars;

import static dev.erebus.client.gui.bedwars.IntelGraphics.*;

import dev.erebus.client.gui.Ui;
import dev.erebus.client.module.misc.bedwars.BedwarsTexts;
import dev.erebus.client.module.misc.bedwars.IntelModel;
import dev.erebus.client.module.misc.bedwars.IntelText;
import dev.erebus.client.module.misc.bedwars.LiveTable;
import dev.erebus.client.module.misc.bedwars.TeamIntel;
import dev.erebus.client.render.Render2D;
import dev.erebus.client.render.font.Icon;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;

/**
 * The panel under the map: every team as it stands this moment ({@link LiveTable}), with the attackers at your bed and
 * the generator drops along its bottom. A chip in its corner turns it into the list of past events and back.
 */
final class LivePanel {
    private static final int HEAD = 19, CAPTIONS = 11, ROW = 13, ALERTS = 15;

    private final IntelSheetScreen owner;
    private int x, y, w, h;
    private boolean events;
    private int scroll, maxScroll;
    private int[] chip;
    /** The rows drawn, as {x, y, w, h, x where the bed columns start, x where they end}. */
    private final List<int[]> rowRects = new ArrayList<>();
    private final List<LiveTable.Row> rows = new ArrayList<>();

    LivePanel(IntelSheetScreen owner) {
        this.owner = owner;
    }

    /** The height it needs for this many teams. */
    static int height(int teams) {
        return HEAD + CAPTIONS + Math.max(2, teams) * ROW + ALERTS;
    }

    void place(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    void draw(Ui ui, IntelModel model, int mx, int my, long now) {
        Render2D.roundRect(ui.g, x, y, w, h - 1, 8, 0xF20B1320);
        ui.g.fill(x, y, x + w, y + 1, BORDER);
        ui.g.fill(x + 1, y + 1, x + w - 1, y + h - 2, 0xF20B1320);
        ui.icon(events ? Icon.DOTS : Icon.RADAR, x + 10, y + 6, 7, ACCENT);
        ui.textBold(events ? "Events" : "Right now", x + 22, y + 6, TEXT);
        String other = events ? "Show live" : "Show events";
        int cw = ui.width(other) + 12;
        chip = new int[]{x + w - cw - 8, y + 3, cw, 13};
        boolean over = inside(mx, my, chip);
        panel(ui, chip[0], chip[1], cw, 13, 6, alpha(ACCENT, over ? 0x38 : 0x18), alpha(ACCENT, 0x60));
        ui.text(other, chip[0] + 6, chip[1] + 2, over ? TEXT : MUTED);
        rows.clear();
        rowRects.clear();
        if (events) drawEvents(ui, model, now);
        else drawLive(ui, model, mx, my, now);
    }

    // ------------------------------------------------------------------------------------------------ live

    private void drawLive(Ui ui, IntelModel model, int mx, int my, long now) {
        Minecraft mc = Minecraft.getInstance();
        rows.addAll(LiveTable.rows(model, mc.player == null ? null : mc.player.position(), now));
        if (rows.isEmpty()) {
            ui.text("No teams on the sidebar yet", x + 10, y + HEAD + 2, MUTED);
            return;
        }
        int name = 10, players = 36, time = 42;
        for (LiveTable.Row r : rows) name = Math.max(name, Math.min(64, ui.widthBold(r.team().name) + 20));
        int left = x + 10, right = x + w - 10;
        int inX = left + name, bedX = inX + players;
        int flex = right - bedX - time;
        int cover = Math.max(40, flex * 45 / 100);
        int timeX = bedX + cover, nearX = timeX + time;
        int top = y + HEAD;
        ui.text("In", inX, top, FAINT);
        ui.text("Bed", bedX, top, FAINT);
        ui.text("Break", timeX, top, FAINT);
        ui.text("Nearest", nearX, top, FAINT);
        int rowsY = top + CAPTIONS, rowsH = h - HEAD - CAPTIONS - ALERTS;
        maxScroll = Math.max(0, rows.size() - Math.max(1, rowsH / ROW));
        scroll = Math.min(scroll, maxScroll);
        for (int i = scroll; i < rows.size() && (i - scroll + 1) * ROW <= Math.max(ROW, rowsH); i++) {
            LiveTable.Row r = rows.get(i);
            int ry = rowsY + (i - scroll) * ROW;
            int[] rect = {x + 4, ry, w - 8, ROW, bedX, nearX};
            rowRects.add(rect);
            if (inside(mx, my, rect) && !owner.covered(mx, my)) {
                Render2D.roundRect(ui.g, rect[0], ry, rect[2], ROW, 4, 0x18FFFFFF);
            }
            boolean out = r.bed() == LiveTable.Bed.OUT;
            int colour = team(r.team());
            Render2D.circle(ui.g, left + 3, ry + 6, 3, out ? alpha(colour, 0x50) : colour);
            ui.textBold(ui.ellipsize(r.team().name, name - 14), left + 10, ry + 2, out ? FAINT : TEXT);
            String in = r.in() < 0 ? "?" : r.in() + "/" + r.total();
            ui.text(in, inX, ry + 2, out ? FAINT : r.down() > 0 ? WARN : TEXT);
            ui.text(ui.ellipsize(bed(r), cover - 6), bedX, ry + 2, bedColor(r));
            int t = r.breakTicks();
            ui.text(LiveTable.breakTime(t), timeX, ry + 2, t < 60 ? GOOD : t < 200 ? WARN : DANGER);
            String near = r.yours() ? "your team" : out ? "" : r.near() == null ? "not seen"
                    : LiveTable.near(r.near(), now);
            ui.text(ui.ellipsize(near, right - nearX), nearX, ry + 2,
                    r.near() != null && r.near().inView() ? r.near().distance() < 30 ? DANGER : TEXT : FAINT);
        }
        TeamIntel yours = model.yourTeam();
        boolean watched = yours != null && yours.bedPos != null && !yours.bedGone();
        drawAlerts(ui, LiveTable.alerts(model, now), watched, left, right);
    }

    private void drawAlerts(Ui ui, List<LiveTable.Alert> alerts, boolean watched, int left, int right) {
        int ay = y + h - ALERTS;
        ui.g.fill(left, ay, right, ay + 1, BORDER_SOFT);
        int ax = left;
        for (LiveTable.Alert a : alerts) {
            int aw = ui.width(a.text());
            if (ax + aw > right) {
                if (ax == left) ui.text(ui.ellipsize(a.text(), right - ax), ax, ay + 4, a.danger() ? DANGER : MUTED);
                return;
            }
            int c = a.danger() ? DANGER : a.text().startsWith("Diamond") ? DIAMOND : EMERALD;
            ui.text(a.text(), ax, ay + 4, c);
            ax += aw + 14;
        }
        if (alerts.isEmpty() && watched) ui.text("Nobody at your bed", left, ay + 4, FAINT);
    }

    /** What stands around the bed, or what became of it. */
    static String bed(LiveTable.Row r) {
        return switch (r.bed()) {
            case UP -> r.team().defence == null ? "up" : r.cover().isEmpty() ? "no cover" : r.cover();
            case GONE -> "broken";
            case OUT -> "out";
            case UNKNOWN -> "?";
        };
    }

    private static int bedColor(LiveTable.Row r) {
        return switch (r.bed()) {
            case UP -> r.team().defence == null ? MUTED : TEXT;
            case GONE -> DANGER;
            default -> FAINT;
        };
    }

    // ------------------------------------------------------------------------------------------------ events

    private void drawEvents(Ui ui, IntelModel model, long now) {
        List<IntelModel.Timed> all = model == null ? List.of() : model.recentEvents(Integer.MAX_VALUE);
        if (all.isEmpty()) {
            ui.text("Nothing happened yet", x + 10, y + HEAD + 2, MUTED);
            return;
        }
        int fit = Math.max(1, (h - HEAD - 4) / ROW);
        maxScroll = Math.max(0, all.size() - fit);
        scroll = Math.min(scroll, maxScroll);
        for (int row = 0; row < fit && row + scroll < all.size(); row++) {
            IntelModel.Timed e = all.get(all.size() - 1 - scroll - row); // newest first
            int ry = y + HEAD + 1 + row * ROW;
            Render2D.circle(ui.g, x + 13, ry + 5, 3, eventColor(e.event()));
            String when = ago(e.at(), now);
            ui.text(ui.ellipsize(IntelText.event(e.event()), Math.max(30, w - 40 - ui.width(when))), x + 21, ry,
                    row + scroll == 0 ? TEXT : MUTED);
            ui.textRight(when, x + w - 10, ry, FAINT);
        }
    }

    private static int eventColor(BedwarsTexts.Event e) {
        if (e instanceof BedwarsTexts.Event.BedBroken) return GOLD;
        if (e instanceof BedwarsTexts.Event.Kill k) return k.fin() ? DANGER : WARN;
        if (e instanceof BedwarsTexts.Event.TeamOut) return DANGER;
        if (e instanceof BedwarsTexts.Event.Pickup) return GOOD;
        if (e instanceof BedwarsTexts.Event.Upgrade) return ACCENT;
        if (e instanceof BedwarsTexts.Event.GeneratorTier) return DIAMOND;
        if (e instanceof BedwarsTexts.Event.Trap) return WARN;
        return MUTED;
    }

    // ------------------------------------------------------------------------------------------------ input

    /** A click on the chip, or on a row: the bed columns open its cover, the nearest player theirs, else the team. */
    boolean click(int mx, int my) {
        if (inside(mx, my, chip)) {
            events = !events;
            scroll = 0;
            return true;
        }
        for (int i = 0; i < rowRects.size(); i++) {
            int[] r = rowRects.get(i);
            if (!inside(mx, my, r)) continue;
            LiveTable.Row row = rows.get(scroll + i);
            if (mx >= r[4] && mx < r[5] && row.team().defence != null) owner.selectBed(row.team().name);
            else if (mx >= r[5] && row.near() != null) owner.selectPlayer(row.near().player().name);
            else owner.selectTeam(row.team().name);
            return true;
        }
        return false;
    }

    boolean scrolled(int mx, int my, double by) {
        if (!inside(mx, my, new int[]{x, y, w, h})) return false;
        scroll = Math.max(0, Math.min(maxScroll, scroll - (int) Math.signum(by)));
        return true;
    }

    private static boolean inside(int mx, int my, int[] r) {
        return r != null && mx >= r[0] && my >= r[1] && mx < r[0] + r[2] && my < r[1] + r[3];
    }
}
