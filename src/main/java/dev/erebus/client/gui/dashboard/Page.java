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

    private boolean emptyContent;

    /** Whether this page found nothing to list: its empty state may span the content area, with no list divider. */
    public boolean emptyContent() {
        return emptyContent;
    }

    /** Says this page found nothing to list. Reset by the dashboard before every build. */
    protected void emptyContent(boolean empty) {
        emptyContent = empty;
    }

    /** Clears the empty flag before a build, so a page that lists something again isn't treated as empty. */
    void clearEmptyContent() {
        emptyContent = false;
    }

    /** Adds this page's widgets for the content area (list column + settings pane). */
    public abstract void build(Container root, int x, int y, int w, int h);
}
