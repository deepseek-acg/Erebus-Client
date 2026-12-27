package dev.erebus.client.gui.dashboard;

import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.SettingsBuilder;

import java.util.List;

/** One page of the menu besides the module lists. Pages keep their selection state between rebuilds. */
public abstract class Page {
    protected final PageScreen screen;

    protected Page(PageScreen screen) {
        this.screen = screen;
    }

    public abstract String id();

    public abstract String label();

    /** Small text at the right of the sidebar item, or null. */
    public String badge() {
        return null;
    }

    /**
     * Called when the menu switches to this page (not on every rebuild), so a page can reset one-shot view state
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

    /** Says this page found nothing to list. Reset by the menu before every build. */
    protected void emptyContent(boolean empty) {
        emptyContent = empty;
    }

    /** Clears the empty flag before a build, so a page that lists something again isn't treated as empty. */
    public void clearEmptyContent() {
        emptyContent = false;
    }

    /** Adds a section's rows at (x, y), {@code w} wide, and returns the y below them. */
    public interface Rows {
        int build(Container into, int x, int y, int w);
    }

    /**
     * A titled part of a page's settings. The window lists them under each other; the dropdown menu gives each a row
     * that opens it, in a panel too narrow for the note, which is on the row as a tooltip there.
     *
     * @param note what is worth knowing about it, or null
     */
    public record Section(String title, String note, Rows rows) {
        public int build(Container into, int x, int y, int w) {
            return rows.build(into, x, y, w);
        }
    }

    /** The page's settings in parts, for a page that is made of settings alone. */
    public List<Section> sections() {
        return List.of();
    }

    /** All of {@link #sections()} under each other, with their titles and notes. Returns the y below. */
    protected int buildSections(Container into, int x, int y, int w) {
        for (Section s : sections()) {
            y = SettingsBuilder.section(into, s.title(), x, y, w);
            y = s.build(into, x, y, w);
            y = s.note() == null ? y + 8 : screen.paragraph(into, x, y + 2, w, s.note());
        }
        return y;
    }

    /** Adds this page's widgets for the content area (list column + settings pane). */
    public abstract void build(Container root, int x, int y, int w, int h);
}
