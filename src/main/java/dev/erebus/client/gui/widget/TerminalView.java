package dev.erebus.client.gui.widget;

import com.mojang.blaze3d.platform.InputConstants;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import dev.erebus.client.gui.Ui;
import dev.erebus.client.terminal.Terminal;
import dev.erebus.client.util.Colors;
import net.minecraft.client.input.InputQuirks;

import java.util.ArrayList;
import java.util.List;

/**
 * The terminal: the scrollback above, a prompt below. Enter runs the line, Up and Down walk the history, Tab
 * completes (and lists the choices when there's more than one), Page Up / Page Down and the wheel scroll, Ctrl+L
 * clears, Ctrl+U clears the line. It keeps the keyboard while the page is open, so typing goes straight to it; Escape
 * still closes the menu.
 */
public final class TerminalView extends Widget {
    private static final int LINE_H = 11;
    private static final int PAD = 8;
    private static final int INPUT_H = 20;
    private static final int OK = 0xFF5BD68A;
    private static final int WARN = 0xFFFFC857;
    private static final int ERROR = 0xFFFF6B6B;

    /** The line being typed, kept between pages and menu openings like the scrollback. */
    private static String input = "";
    private static int cursor;
    /** Where Up/Down is in the history: its size means "the line being typed". */
    private static int historyAt = -1;
    /** The typed line before Up was first pressed, so Down can bring it back. */
    private static String draft = "";

    /** Scrolled up from the bottom, in pixels; 0 follows new output. */
    private int scrollUp;
    private int seenRevision = -1;
    private int laidOutWidth = -1;
    private final List<Row> rows = new ArrayList<>();
    private int inputScroll;
    private long typedAt;

    /** One drawn line: a wrapped piece of a terminal line, with its label column when it's a "label  value" row. */
    private record Row(String label, String text, Terminal.Kind kind) {
    }

    public TerminalView(int x, int y, int w, int h) {
        bounds(x, y, w, h);
    }

    private int outputHeight() {
        return height - INPUT_H - PAD;
    }

    private int labelColumn() {
        return Math.min(130, (width - 2 * PAD) / 3);
    }

    /** Wraps the scrollback to the width, again only when it or the width changed. */
    private void layout(Ui ui) {
        int rev = Terminal.revision();
        if (rev == seenRevision && laidOutWidth == width) return;
        int before = rows.size();
        rows.clear();
        int textW = width - 2 * PAD;
        int col = labelColumn();
        for (Terminal.Line l : Terminal.lines()) {
            String t = l.text();
            int tab = t.indexOf('\t');
            if (tab >= 0) {
                String label = t.substring(0, tab), value = t.substring(tab + 1);
                // a label longer than its column pushes the value along rather than overlapping it
                int indent = Math.max(col, ui.width(label) + 8);
                List<String> parts = ui.wrap(value, Math.max(40, textW - indent));
                for (int i = 0; i < parts.size(); i++) rows.add(new Row(i == 0 ? label : "", parts.get(i), l.kind()));
                if (parts.isEmpty()) rows.add(new Row(label, "", l.kind()));
            } else {
                List<String> parts = t.isEmpty() ? List.of("") : ui.wrap(t, textW);
                for (String p : parts) rows.add(new Row(null, p, l.kind()));
            }
        }
        // new output while scrolled up: keep looking at the same lines rather than having them slide away
        if (seenRevision >= 0 && scrollUp > 0 && laidOutWidth == width) scrollUp += (rows.size() - before) * LINE_H;
        seenRevision = rev;
        laidOutWidth = width;
        clampScroll();
    }

    private int maxScroll() {
        return Math.max(0, rows.size() * LINE_H - outputHeight() + 4);
    }

    private void clampScroll() {
        scrollUp = Math.max(0, Math.min(scrollUp, maxScroll()));
    }

    private int color(Ui ui, Terminal.Kind k) {
        return switch (k) {
            case INPUT -> ui.theme.dim();
            case OUT -> ui.theme.text();
            case DIM -> Colors.mulAlpha(ui.theme.dim(), 0.9f);
            case HEAD -> ui.theme.accent();
            case OK -> OK;
            case WARN -> WARN;
            case ERROR -> ERROR;
        };
    }

    @Override
    public void render(Ui ui, int mx, int my) {
        if (ui.focused() == null) {
            // the terminal is this page's whole keyboard: a click on its frame clears the focus, and the next character
            // must not end up in the dashboard's search field
            ui.focus(this);
            typedAt = System.currentTimeMillis();
        }
        layout(ui);
        boolean focused = ui.isFocused(this);
        int r = ui.smallRadius();
        ui.round(x, y, width, height, r, 0x59000000); // a shade darker than the window, like a terminal
        ui.round(x, y, width, height, r, ui.theme.inset());
        ui.border(x, y, width, height, r, focused ? Colors.mulAlpha(ui.theme.accent(), 0.6f) : ui.theme.border());
        if (contains(mx, my)) ui.cursor(CursorTypes.IBEAM);

        // scrollback, bottom-aligned like a real terminal
        int top = y + PAD / 2, bottom = y + outputHeight();
        int col = labelColumn();
        ui.g.enableScissor(x + 1, top, x + width - 1, bottom);
        int rowY = bottom - 2 - rows.size() * LINE_H + scrollUp;
        for (Row row : rows) {
            if (rowY + LINE_H >= top && rowY <= bottom) {
                int c = color(ui, row.kind());
                int tx = x + PAD;
                if (row.label() != null) {
                    if (!row.label().isEmpty()) ui.text(row.label(), tx, rowY, ui.theme.dim());
                    tx += Math.max(col, ui.width(row.label()) + 8);
                }
                if (row.kind() == Terminal.Kind.INPUT && row.text().startsWith("> ")) {
                    int pw = ui.text("> ", tx, rowY, ui.theme.accent());
                    ui.text(row.text().substring(2), tx + pw, rowY, ui.theme.text());
                } else {
                    ui.text(row.text(), tx, rowY, c);
                }
            }
            rowY += LINE_H;
        }
        ui.g.disableScissor();
        if (scrollUp > 0) { // a hint that there's more below, and how to get back
            String more = "New lines below · End";
            int w = ui.width(more) + 10;
            ui.round(x + width - w - PAD, bottom - 14, w, 12, 3, ui.theme.header());
            ui.text(more, x + width - w - PAD + 5, bottom - 12, ui.theme.dim());
        }

        // the prompt
        int iy = y + height - INPUT_H - 2;
        ui.rect(x + PAD, iy - 3, width - 2 * PAD, 1, ui.theme.divider());
        int ty = Ui.centerY(iy, INPUT_H);
        int px = x + PAD;
        int promptW = ui.text("> ", px, ty, ui.theme.accent());
        int innerX = px + promptW, innerW = width - 2 * PAD - promptW;
        int caretPx = ui.width(input.substring(0, cursor));
        if (caretPx - inputScroll > innerW - 2) inputScroll = caretPx - innerW + 2;
        if (caretPx - inputScroll < 0) inputScroll = caretPx;
        ui.g.enableScissor(innerX, iy, innerX + innerW, iy + INPUT_H);
        if (input.isEmpty() && !focused) {
            ui.text("Type a command here, or run help for the list.", innerX, ty, Colors.mulAlpha(ui.theme.dim(), 0.7f));
        } else {
            ui.text(input, innerX - inputScroll, ty, ui.theme.text());
        }
        if (focused && ((System.currentTimeMillis() - typedAt) / 530) % 2 == 0) {
            ui.rect(innerX + caretPx - inputScroll, ty - 1, 1, 10, ui.theme.accent());
        }
        ui.g.disableScissor();
    }

    @Override
    public boolean mouseClicked(Ui ui, double mx, double my, int button) {
        if (!contains(mx, my)) return false;
        ui.focus(this);
        typedAt = System.currentTimeMillis();
        return true;
    }

    @Override
    public boolean mouseScrolled(Ui ui, double mx, double my, double amount) {
        if (!contains(mx, my)) return false;
        scrollUp += (int) Math.round(amount * LINE_H * 3);
        clampScroll();
        return true;
    }

    @Override
    public boolean charTyped(Ui ui, String chars) {
        insert(chars);
        return true;
    }

    @Override
    public boolean keyPressed(Ui ui, int key, int modifiers) {
        boolean ctrl = (modifiers & InputQuirks.EDIT_SHORTCUT_KEY_MODIFIER) != 0;
        typedAt = System.currentTimeMillis();
        switch (key) {
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                String line = input;
                setInput("");
                historyAt = -1;
                scrollUp = 0;
                Terminal.run(line);
                return true;
            }
            case InputConstants.KEY_TAB -> {
                complete();
                return true;
            }
            case InputConstants.KEY_UP -> {
                history(-1);
                return true;
            }
            case InputConstants.KEY_DOWN -> {
                history(1);
                return true;
            }
            case InputConstants.KEY_PAGEUP -> {
                scrollUp += outputHeight() - LINE_H * 2;
                clampScroll();
                return true;
            }
            case InputConstants.KEY_PAGEDOWN -> {
                scrollUp -= outputHeight() - LINE_H * 2;
                clampScroll();
                return true;
            }
            case InputConstants.KEY_BACKSPACE -> {
                if (cursor > 0) {
                    int from = ctrl ? wordStart(cursor) : cursor - 1;
                    input = input.substring(0, from) + input.substring(cursor);
                    cursor = from;
                }
                return true;
            }
            case InputConstants.KEY_DELETE -> {
                if (cursor < input.length()) input = input.substring(0, cursor) + input.substring(cursor + 1);
                return true;
            }
            case InputConstants.KEY_LEFT -> {
                cursor = ctrl ? wordStart(cursor) : Math.max(0, cursor - 1);
                return true;
            }
            case InputConstants.KEY_RIGHT -> {
                cursor = Math.min(input.length(), cursor + 1);
                return true;
            }
            case InputConstants.KEY_HOME -> {
                if (ctrl) {
                    scrollUp = maxScroll();
                } else {
                    cursor = 0;
                }
                return true;
            }
            case InputConstants.KEY_END -> {
                if (ctrl || input.isEmpty() || cursor == input.length()) scrollUp = 0; // End again: back to the newest lines
                cursor = input.length();
                return true;
            }
            default -> {
            }
        }
        if (ctrl) {
            switch (key) {
                case InputConstants.KEY_L -> {
                    Terminal.clear();
                    return true;
                }
                case InputConstants.KEY_U -> {
                    setInput("");
                    return true;
                }
                case InputConstants.KEY_V -> {
                    insert(ui.mc.keyboardHandler.getClipboard());
                    return true;
                }
                case InputConstants.KEY_C -> {
                    if (!input.isEmpty()) ui.mc.keyboardHandler.setClipboard(input);
                    return true;
                }
                case InputConstants.KEY_A -> {
                    cursor = 0;
                    return true;
                }
                case InputConstants.KEY_E -> {
                    cursor = input.length();
                    return true;
                }
                default -> {
                }
            }
        }
        // anything else (Escape, Ctrl+F...) is the menu's
        return false;
    }

    private static void setInput(String s) {
        input = s;
        cursor = s.length();
    }

    private void insert(String s) {
        StringBuilder clean = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c == '\n' || c == '\r' || c == '\t') c = ' ';
            if (c >= 32 && c != 127) clean.append(c);
        }
        if (clean.isEmpty() || input.length() + clean.length() > 500) return;
        input = input.substring(0, cursor) + clean + input.substring(cursor);
        cursor += clean.length();
    }

    private void history(int dir) {
        List<String> h = Terminal.history();
        if (h.isEmpty()) return;
        if (historyAt < 0 || historyAt > h.size()) {
            historyAt = h.size();
            draft = input;
        }
        int next = Math.max(0, Math.min(h.size(), historyAt + dir));
        if (next == historyAt) return;
        historyAt = next;
        setInput(historyAt == h.size() ? draft : h.get(historyAt));
    }

    /** Tab: one choice is filled in; several are filled in as far as they agree, and listed if that adds nothing. */
    private void complete() {
        String before = input.substring(0, cursor);
        List<String> all = Terminal.complete(before);
        if (all.isEmpty()) return;
        String common = all.get(0);
        for (String s : all) {
            int i = 0;
            while (i < common.length() && i < s.length() && Character.toLowerCase(common.charAt(i)) == Character.toLowerCase(s.charAt(i))) i++;
            common = common.substring(0, i);
        }
        if (all.size() == 1 || common.length() > before.length()) {
            String filled = all.size() == 1 ? all.get(0) : common;
            input = completeInto(input, cursor, filled);
            cursor = filled.length();
            return;
        }
        // several, and nothing more in common: show them, as the part that differs from what's typed
        int cut = before.lastIndexOf(' ') + 1;
        List<String> shown = new ArrayList<>();
        for (String s : all) shown.add(s.length() > cut ? s.substring(Math.min(cut, s.length())).strip() : s.strip());
        Terminal.print(String.join("   ", shown.subList(0, Math.min(40, shown.size())))
                + (shown.size() > 40 ? "   … " + (shown.size() - 40) + " more" : ""), Terminal.Kind.DIM);
        scrollUp = 0;
    }

    /**
     * Puts a completion in place of the word the caret is in: everything from the caret to the end of that word goes,
     * so completing mid-line doesn't leave the rest of the old word behind ("mode s|mart" -> "mode Smart").
     */
    static String completeInto(String input, int cursor, String filled) {
        int end = Math.max(0, Math.min(cursor, input.length()));
        while (end < input.length() && input.charAt(end) != ' ') end++;
        return filled + input.substring(end);
    }

    private int wordStart(int from) {
        int i = from - 1;
        while (i > 0 && input.charAt(i - 1) == ' ') i--;
        while (i > 0 && input.charAt(i - 1) != ' ') i--;
        return Math.max(0, i);
    }
}
