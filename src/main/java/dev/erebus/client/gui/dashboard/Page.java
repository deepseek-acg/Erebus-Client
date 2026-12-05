package dev.erebus.client.gui.dashboard;

import dev.erebus.client.gui.widget.Container;

/** One sidebar destination in the dashboard. Pages keep their selection state between rebuilds. */
public abstract class Page {
    protected final DashboardScreen screen;

    protected Page(DashboardScreen screen) {
        this.screen = screen;
    }

    public abstract String id();

    public abstract String label();

    /** Sidebar icon. */
    public dev.erebus.client.render.font.Icon icon() {
        return dev.erebus.client.render.font.Icon.DOTS;
    }

    /** Small text at the right of the sidebar item, or null. */
    public String badge() {
        return null;
    }

    /**
     * Called when the dashboard switches to this page (not on every rebuild), so a page can reset one-shot view state
     * such as "bring the remembered selection into view once".
     */
    public void onShown() {
    }

    /** Whether the page uses the whole content area, with no list column (the divider between them isn't drawn). */
    public boolean fullWidth() {
        return false;
    }

    /** Adds this page's widgets for the content area (list column + settings pane). */
    public abstract void build(Container root, int x, int y, int w, int h);
}
