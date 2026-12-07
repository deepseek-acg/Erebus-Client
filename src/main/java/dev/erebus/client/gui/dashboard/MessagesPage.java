package dev.erebus.client.gui.dashboard;

import dev.erebus.client.gui.widget.Button;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.Drawable;
import dev.erebus.client.gui.widget.ListRow;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.gui.widget.SettingsBuilder;
import dev.erebus.client.notify.Notifications;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.render.font.Text;
import dev.erebus.client.theme.Theme;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Everything the client told you this session (finds, alerts, seeds), newest first, with their buttons (Copy seed...). */
public final class MessagesPage extends Page {
    private static final int LINE_H = 11;
    /** Which source is shown (null = all of them). */
    private String source = DashboardScreen.PICKED.get("messages");
    private boolean revealedSelection;

    public MessagesPage(DashboardScreen screen) {
        super(screen);
    }

    @Override
    public String id() {
        return "messages";
    }

    @Override
    public String label() {
        return "Messages";
    }

    @Override
    public String badge() {
        int n = Notifications.unread();
        return n > 0 ? String.valueOf(n) : null;
    }

    @Override
    public void onShown() {
        revealedSelection = false;
    }

    @Override
    public void build(Container root, int x, int y, int w, int h) {
        Notifications.markRead();
        List<Notifications.Entry> all = Notifications.history();
        Map<String, Integer> sources = new LinkedHashMap<>();
        for (Notifications.Entry e : all) sources.merge(e.title, 1, Integer::sum);
        if (source != null && !sources.containsKey(source)) source = null;
        if (source == null) DashboardScreen.PICKED.remove("messages");
        else DashboardScreen.PICKED.put("messages", source);

        int lx = DashboardScreen.cardX(x);
        int lw = DashboardScreen.cardWidth();
        // a small action in the list's header gutter (like a filter button), not a full-width pill
        root.add(new Button(lx + lw - 22, y + 8, 22, 22, "", Button.Style.GHOST, () -> {
            Notifications.clearHistory();
            source = null;
            screen.rebuild();
        }).icon(Icon.TRASH).tooltip("Clear all messages"));
        // every module that ever notified adds a row here, so keep the source list scrollable inside the window
        ScrollPanel list = screen.cardList(root, x, y + 36, h - 38, "messages-list");
        int ry = y + 38;
        ry = SettingsBuilder.section(list, "From", lx, ry, lw);
        int selectedY = -1;
        ry = row(list, lx, ry, lw, "Everything", null, all.size());
        for (Map.Entry<String, Integer> s : sources.entrySet()) {
            if (s.getKey().equals(source)) selectedY = ry;
            ry = row(list, lx, ry, lw, s.getKey(), s.getKey(), s.getValue());
        }
        // a remembered filter near the bottom of a long list should be visible when the page opens, but the
        // "Everything" row sits at the top and must not pull a restored scroll position back there
        if (!revealedSelection) {
            if (selectedY >= 0) list.ensureVisible(selectedY, ListRow.CARD_HEIGHT);
            revealedSelection = true;
        }

        int paneX = x + DashboardScreen.LIST + 1;
        int paneW = w - DashboardScreen.LIST - 2;
        ScrollPanel pane = screen.listPanel(root, paneX, y + 1, paneW, h - 2).key("messages:" + source);
        int px = paneX + 12;
        int pw = pane.width - 24;
        int py = y + 12;
        py = screen.paneHeader(pane, px, py, pw, source == null ? "Messages" : source, () -> "This session", null, null);
        List<Notifications.Entry> shown = new ArrayList<>();
        for (Notifications.Entry e : all) if (source == null || source.equals(e.title)) shown.add(e);
        if (shown.isEmpty()) {
            screen.emptyState(pane, px, py, pw, h - (py - y) - 20, dev.erebus.client.render.font.Icon.INFO, "Nothing yet",
                    "Finds, alerts, seeds and everything else the modules have to tell you show up here, as well as in the "
                            + "notifications in the corner. None of it goes to chat.");
            return;
        }
        for (Notifications.Entry e : shown) py = card(pane, px, py, pw, e);
    }

    private int row(Container root, int x, int y, int w, String label, String key, int count) {
        root.add(new ListRow(x, y, w, ListRow.CARD_HEIGHT, label, () -> java.util.Objects.equals(source, key), null, () -> {
            source = key;
            screen.rebuild();
        }, null).icon(Icon.INFO).trailing(() -> String.valueOf(count)));
        return y + ListRow.CARD_PITCH;
    }

    /** One message: when and from whom, its text, and its buttons. */
    private int card(Container into, int x, int y, int w, Notifications.Entry e) {
        // the body starts past the coloured dot, so wrap inside the card's own inset (plus one for safety)
        List<String> lines = Text.wrap(e.body, w - 30);
        int textH = lines.size() * LINE_H;
        int h = 8 + 12 + textH + 24; // the last row holds the message's buttons
        into.add(new Drawable(x, y, w, h, (ui, self, mx, my) -> {
            int r = ui.rowRadius();
            int accent = switch (e.kind) {
                case SUCCESS, ENABLED -> Theme.GOOD;
                case WARNING -> Theme.WARN;
                case DISABLED -> Theme.BAD;
                default -> ui.theme.accent();
            };
            ui.round(self.x, self.y, self.width, self.height, r, ui.theme.surface());
            ui.border(self.x, self.y, self.width, self.height, r, ui.theme.surfaceBorder());
            int tx = self.x + 10;
            int ty = self.y + 6;
            ui.round(tx, ty + 2, 4, 4, 2, accent);
            tx += 9;
            String ago = ago(System.currentTimeMillis() - e.created);
            int titleRoom = Math.max(10, self.width - (tx - self.x) - ui.width(ago) - 18);
            ui.textBold(ui.ellipsize(e.title, titleRoom), tx, ty, accent);
            ui.text(ago, self.x + self.width - 10 - ui.width(ago), ty, ui.theme.dim());
            int ly = ty + 13;
            for (String line : lines) {
                ui.text(line, tx, ly, ui.theme.text());
                ly += LINE_H;
            }
        }));
        int bx = x + 8, by = y + 8 + 12 + textH + 3;
        List<Notifications.Action> actions = new ArrayList<>(e.actions);
        actions.add(new Notifications.Action("Copy", () -> {
            Minecraft.getInstance().keyboardHandler.setClipboard(e.body);
            Notifications.success("Copied", "the message");
        }));
        for (Notifications.Action a : actions) {
            int bw = Text.width(a.label()) + 20;
            into.add(new Button(bx, by, bw, 16, a.label(), a.label().equals("Copy") ? Button.Style.GHOST : Button.Style.SECONDARY, a.run()));
            bx += bw + 4;
        }
        return y + h + 6;
    }

    private static String ago(long ms) {
        long s = ms / 1000;
        if (s < 60) return s + "s ago";
        long m = s / 60;
        if (m < 60) return m + "m ago";
        return (m / 60) + "h " + (m % 60) + "m ago";
    }
}
