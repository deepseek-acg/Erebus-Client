package dev.erebus.client.hud.elements;

import dev.erebus.client.gui.Ui;
import dev.erebus.client.gui.bedwars.IntelGraphics;
import dev.erebus.client.hud.HudElement;
import dev.erebus.client.hud.HudStyle;
import dev.erebus.client.module.misc.BedwarsIntel;
import dev.erebus.client.module.misc.bedwars.IntelModel;
import dev.erebus.client.module.misc.bedwars.LiveTable;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.theme.Theme;

import java.util.ArrayList;
import java.util.List;

/**
 * The BedWars match at a glance while you play: every team's bed, how long its cover takes to break, players left and
 * the nearest of them, from Bedwars Intel ({@link LiveTable}). It only shows in a match with that module on.
 */
public final class BedwarsElement extends HudElement {
    private static final int LINE = 10, GAP = 8;

    private final BoolSetting nearest = add(new BoolSetting("Nearest player", "Who of each team is closest to you.",
            true));
    private final BoolSetting alerts = add(new BoolSetting("Alerts", "Enemies at your bed, and when the diamond and "
            + "emerald generators drop next.", true));

    /** A line of cells and their colours: a team's row fills the columns, an alert has just the one. */
    private record Line(String[] cells, int[] colours) {
    }

    private final List<Line> lines = new ArrayList<>();
    private final int[] columns = new int[4];

    public BedwarsElement() {
        super("bedwars", "Bedwars", "Every team's bed, players left and nearest player, live. Needs Bedwars Intel on, "
                + "and only shows in a match.", true, HAnchor.LEFT, VAnchor.TOP, 4, 96);
    }

    @Override
    protected int[] measure(Ui ui, boolean preview) {
        lines.clear();
        long now = System.currentTimeMillis();
        IntelModel model = BedwarsIntel.inMatch() ? BedwarsIntel.model() : null;
        if (model != null) {
            for (LiveTable.Row r : LiveTable.rows(model, ui.mc.player == null ? null : ui.mc.player.position(), now)) {
                if (r.bed() != LiveTable.Bed.OUT) lines.add(row(ui, r));
            }
            if (alerts.get()) {
                for (LiveTable.Alert a : LiveTable.alerts(model, now)) {
                    lines.add(new Line(new String[]{a.text()}, new int[]{a.danger() ? Theme.BAD : ui.theme.dim()}));
                }
            }
        } else if (preview) {
            int text = ui.theme.text(), dim = ui.theme.dim();
            lines.add(new Line(new String[]{"Red", "4/4", "bed 9.4 s", "you"}, new int[]{0xFFFF5555, text, text, dim}));
            lines.add(new Line(new String[]{"Blue", "2/4", "no bed", "voidwalker_ 31 m"},
                    new int[]{0xFF5577FF, text, Theme.BAD, text}));
        }
        if (lines.isEmpty()) return new int[]{0, 0};
        java.util.Arrays.fill(columns, 0);
        int widest = 0;
        for (Line l : lines) {
            if (l.cells.length == 1) {
                widest = Math.max(widest, ui.width(l.cells[0]));
                continue;
            }
            for (int i = 0; i < l.cells.length; i++) {
                int w = i == 0 ? ui.widthBold(l.cells[i]) : ui.width(l.cells[i]);
                columns[i] = Math.max(columns[i], w);
            }
        }
        int table = 0;
        for (int c : columns) table += c == 0 ? 0 : c + GAP;
        return new int[]{Math.max(widest, table - GAP) + HudStyle.PAD * 2, lines.size() * LINE - 1 + HudStyle.PAD * 2};
    }

    private Line row(Ui ui, LiveTable.Row r) {
        int text = ui.theme.text(), dim = ui.theme.dim();
        String bed = switch (r.bed()) {
            case UP -> r.breakTicks() < 0 ? "bed" : r.breakTicks() == 0 ? "bed open"
                    : "bed " + LiveTable.breakTime(r.breakTicks());
            case GONE, OUT -> "no bed";
            case UNKNOWN -> "bed ?";
        };
        String near = r.yours() ? "you" : r.near() == null ? "" : r.near().inView()
                ? LiveTable.near(r.near(), 0) : "~" + r.near().distance() + " m";
        boolean close = r.near() != null && r.near().inView() && r.near().distance() < 30;
        int bedColour = r.bed() == LiveTable.Bed.GONE ? Theme.BAD : r.breakTicks() == 0 ? Theme.GOOD : text;
        return new Line(new String[]{r.team().name, r.in() < 0 ? "?" : r.in() + "/" + r.total(), bed,
                nearest.get() ? near : ""}, new int[]{IntelGraphics.team(r.team()) | 0xFF000000,
                r.down() > 0 ? Theme.WARN : text, bedColour,
                close ? Theme.BAD : r.near() != null && r.near().inView() ? text : dim});
    }

    @Override
    protected void draw(Ui ui, int x, int y, boolean preview) {
        HudStyle.panel(ui, x, y, contentWidth(), contentHeight());
        int ly = y + HudStyle.PAD;
        for (Line l : lines) {
            int cx = x + HudStyle.PAD;
            for (int i = 0; i < l.cells.length; i++) {
                if (i == 0 && l.cells.length > 1) ui.textBold(l.cells[i], cx, ly, l.colours[i]);
                else ui.text(l.cells[i], cx, ly, l.colours[i]);
                cx += columns[i] + (columns[i] == 0 ? 0 : GAP);
            }
            ly += LINE;
        }
    }
}
