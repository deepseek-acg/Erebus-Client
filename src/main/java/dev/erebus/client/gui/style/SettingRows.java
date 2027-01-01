package dev.erebus.client.gui.style;

import dev.erebus.client.gui.MenuState;
import dev.erebus.client.gui.dashboard.PageScreen;
import dev.erebus.client.gui.widget.Button;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.SettingsBuilder;
import dev.erebus.client.gui.widget.TextBlock;
import dev.erebus.client.module.Module;

/** Everything there is to set about a module, as rows. */
public final class SettingRows {
    private SettingRows() {
    }

    /**
     * Adds the module's warning, buttons, settings and key at (x, y), {@code w} wide, and returns the y below them.
     *
     * @param favorite whether to add a switch that makes it a favorite
     */
    public static int build(PageScreen screen, Container into, Module m, int x, int y, int w, boolean favorite) {
        if (m.shownWarning() != null) {
            TextBlock note = into.add(new TextBlock(x, y, w, m.shownWarning(), TextBlock.Tone.DIM));
            y = note.bottom() + 6;
        }
        for (Module.Action a : m.actions()) {
            into.add(new Button(x, y, w, 16, a.label(), Button.Style.SECONDARY, () -> {
                screen.onClose();
                a.run().run();
            }));
            y += 20;
        }
        if (favorite) {
            y = SettingsBuilder.toggle(into, "Favorite", x, y, w, () -> MenuState.favorite(m.name), on -> {
                MenuState.toggleFavorite(m.name);
                screen.rebuild();
            }) + 6;
        }
        y = SettingsBuilder.build(into, m.settings(), x, y, w, screen.roomW(), screen.roomH(), screen::rebuild);
        return SettingsBuilder.row(into, m.keybind, x, y, w, screen.roomW(), screen.roomH(), screen::rebuild);
    }
}
