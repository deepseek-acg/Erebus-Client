package dev.erebus.client.gui.style;

import dev.erebus.client.gui.UiScreen;
import dev.erebus.client.gui.dashboard.DashboardScreen;
import dev.erebus.client.gui.dropdown.DropdownScreen;

import java.util.Arrays;
import java.util.function.Supplier;

/** The menus to pick from. They all reach the same modules, settings and pages, each laid out in a way of its own. */
public enum MenuStyle {
    CLASSIC("Classic", "Every category side by side, every module in sight. A right-click opens its settings in the "
            + "middle.", ClassicScreen::new),
    VAPE("Vape", "A small list of categories that open as panels beside it, with settings under each module.",
            DropdownScreen::new),
    WINDOW("Window", "One window with a sidebar: modules on the left, the settings of the picked one on the right.",
            DashboardScreen::new),
    SLOP("Slop", "Gradients, glass, glow and a hero banner. An AI definitely made this, and it's gorgeous.",
            SlopScreen::new),
    CONSOLE("Console", "A text screen for the keyboard: type to filter, arrows to move, Enter to switch.",
            ConsoleScreen::new);

    /** The one everybody has who never picked. */
    public static final MenuStyle DEFAULT = VAPE;

    public final String label;
    public final String description;
    private final Supplier<UiScreen> open;

    MenuStyle(String label, String description, Supplier<UiScreen> open) {
        this.label = label;
        this.description = description;
        this.open = open;
    }

    public static String[] labels() {
        return Arrays.stream(values()).map(s -> s.label).toArray(String[]::new);
    }

    /** The menu with this name, or the default one. */
    public static MenuStyle byLabel(String label) {
        for (MenuStyle s : values()) if (s.label.equals(label)) return s;
        return DEFAULT;
    }

    public UiScreen create() {
        return open.get();
    }

    /** The menu as a picture of itself (see {@link UiScreen#asPreview}), showing what it is like in use. */
    UiScreen preview() {
        UiScreen s = create();
        s.asPreview();
        if (s instanceof StyleScreen own) own.pose();
        return s;
    }
}
