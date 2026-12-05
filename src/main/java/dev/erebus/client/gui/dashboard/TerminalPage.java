package dev.erebus.client.gui.dashboard;

import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.TerminalView;
import dev.erebus.client.render.font.Icon;

/**
 * Client &gt; Terminal: commands for checking and debugging the client (see {@link dev.erebus.client.terminal.Terminal}).
 * The terminal takes the whole content area; what it printed and the line being typed stay while the menu is closed.
 */
public final class TerminalPage extends Page {
    public TerminalPage(DashboardScreen screen) {
        super(screen);
    }

    @Override
    public String id() {
        return "terminal";
    }

    @Override
    public String label() {
        return "Terminal";
    }

    @Override
    public Icon icon() {
        return Icon.CHEVRON_RIGHT;
    }

    @Override
    public boolean fullWidth() {
        return true;
    }

    @Override
    public void build(Container root, int x, int y, int w, int h) {
        root.add(new TerminalView(x + 8, y + 8, w - 16, h - 16));
    }
}
