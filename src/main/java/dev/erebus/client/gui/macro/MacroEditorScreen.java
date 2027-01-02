package dev.erebus.client.gui.macro;

import com.mojang.blaze3d.platform.InputConstants;

import dev.erebus.client.Erebus;
import dev.erebus.client.gui.UiScreen;
import dev.erebus.client.gui.widget.Button;
import dev.erebus.client.gui.widget.Container;
import dev.erebus.client.gui.widget.ContextMenu;
import dev.erebus.client.gui.widget.CycleButton;
import dev.erebus.client.gui.widget.Drawable;
import dev.erebus.client.gui.widget.Glide;
import dev.erebus.client.gui.widget.KeybindButton;
import dev.erebus.client.gui.widget.ListRow;
import dev.erebus.client.gui.widget.ScrollPanel;
import dev.erebus.client.gui.widget.SettingsBuilder;
import dev.erebus.client.gui.widget.Slider;
import dev.erebus.client.gui.widget.Switch;
import dev.erebus.client.gui.widget.TextBlock;
import dev.erebus.client.gui.widget.TextField;
import dev.erebus.client.macro.Condition;
import dev.erebus.client.macro.Expr;
import dev.erebus.client.macro.Macro;
import dev.erebus.client.macro.Macros;
import dev.erebus.client.macro.Step;
import dev.erebus.client.notify.Notifications;
import dev.erebus.client.render.font.Icon;
import dev.erebus.client.theme.ThemeColor;
import dev.erebus.client.util.Colors;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * The full-screen macro sandbox (opened from the dashboard's Client page, like the map). The left column lists the
 * macros, the middle one their steps, and the right one edits the picked step: its kind, a wait's ticks, or an If's
 * conditions (AND/OR groups of tests) and the steps those run. Everything it saves is a macro the player's own key
 * runs: no packet is ever built here.
 */
public final class MacroEditorScreen extends UiScreen {
    private static final int TOP = 28;
    private static final int GAP = 6;

    /** Whether the middle shows the drag-and-drop graph instead of the step list (remembered while the game runs). */
    private static boolean graphView;
    /** The macro and step the editor last showed, so reopening it goes back to them. */
    private static String lastName;
    private static int lastStep = -1;

    private final Screen parent;
    private Macro macro;
    private Step step;
    /** The macro whose Delete macro was clicked once: the next click on it deletes it, so a slip can't. */
    private Macro deleteArmed;

    public MacroEditorScreen(Screen parent, Macro initial) {
        super(Component.literal("Macro Editor"));
        this.parent = parent;
        this.macro = initial;
        if (this.macro == null) this.macro = Macros.byName(lastName);
        if (this.macro == null && !Macros.all().isEmpty()) this.macro = Macros.all().get(0);
        // the remembered step only belongs to the macro it was picked in: another macro's step n is not the same step
        if (this.macro != null && this.macro.name.equals(lastName)
                && lastStep >= 0 && lastStep < this.macro.steps.size()) this.step = this.macro.steps.get(lastStep);
    }

    @Override
    protected dev.erebus.client.theme.Theme screenTheme() {
        return Eli5.on() ? Eli5.theme() : null;
    }

    @Override
    protected boolean fullWindow() {
        return true;
    }

    @Override
    protected int designWidth() {
        return width;
    }

    @Override
    protected int designHeight() {
        return height;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {
        // the editor paints the whole window itself: no vanilla menu blur or gradient behind it
    }

    @Override
    public void onClose() {
        if (macro != null) {
            renameMacro(macro.name); // unique even after typing a name without pressing Enter
            lastName = macro.name;
        }
        Erebus.config().save();
        // the dashboard picks its macro by name and may have just been handed a copy: show that pick at once
        if (parent instanceof dev.erebus.client.gui.dashboard.PageScreen menu) menu.rebuild();
        minecraft.gui.setScreen(parent);
    }

    // =====================================================================================================
    // Layout
    // =====================================================================================================

    /** Whether this build is in ELI5 mode (read once per build, so one layout never mixes the two). */
    private boolean kid;

    /** The normal editor's words, or the ELI5 mode's. */
    private String w(String grown, String eli5) {
        return kid ? eli5 : grown;
    }

    private void toggleEli5() {
        Erebus.client().eli5.toggle();
        Erebus.config().save();
        rebuild();
    }

    @Override
    protected void build() {
        kid = Eli5.on();
        if (kid) {
            buildEli5();
            return;
        }
        // the columns shrink on a narrow window rather than running off it; the pane on the right keeps enough for a
        // slider and a value even at the smallest GUI sizes
        int sideW = Math.max(96, Math.min(188, width / 4));
        int stepsW = Math.max(96, Math.min(214, width / 5));
        int rightX = GAP + sideW + GAP + stepsW + GAP;
        int rightW = Math.max(80, width - rightX - GAP);
        int h = Math.max(80, height - TOP - GAP * 2);

        root.add(new Drawable(0, 0, width, height, (ui, self, mx, my) -> ui.rect(0, 0, self.width, self.height, ui.theme.background())));
        root.add(new Drawable(0, 0, width, TOP, (ui, self, mx, my) -> {
            ui.rect(0, 0, self.width, self.height, ui.theme.header());
            ui.rect(0, self.height - 1, self.width, 1, ui.theme.divider());
            ui.icon(Icon.GRID, 9, 9, 8, ui.theme.accent());
            int tx = 24 + ui.textBold("Macro Editor", 24, 9, ui.theme.text());
            int n = Macros.all().size();
            String sub = n + (n == 1 ? " macro" : " macros") + "  ·  a trigger starts a macro, whose steps run in order";
            // up to the header buttons (Done, the view toggle and ELI5 mode) and nothing past them
            int room = self.width - (tx + 10) - (GAP + 54 + 6 + 84 + 6 + 66 + 8);
            if (room > 24) ui.text(ui.ellipsize(sub, room), tx + 10, 9, ui.theme.dim());
        }));
        root.add(new Button(width - GAP - 54, 5, 54, 18, "Done", Button.Style.SECONDARY, this::onClose));
        root.add(new Button(width - GAP - 54 - 6 - 84, 5, 84, 18, graphView ? "List view" : "Graph view", Button.Style.SECONDARY, () -> {
            graphView = !graphView;
            rebuild();
        }).icon(graphView ? Icon.GRID : Icon.SLIDERS));
        root.add(new Button(width - GAP - 54 - 6 - 84 - 6 - 66, 5, 66, 18, "ELI5 mode", Button.Style.SECONDARY, this::toggleEli5)
                .tooltip(Erebus.client().eli5.description));

        root.add(panel(GAP, TOP + GAP, sideW, h));
        macroList(GAP, TOP + GAP, sideW, h);
        if (graphView && macro != null) {
            // the graph takes the middle and some of the right: the properties keep a column wide enough for their fields
            int propsW = Math.max(150, Math.min(260, width / 3));
            int gx = GAP + sideW + GAP;
            int gw = Math.max(160, width - gx - GAP - propsW - GAP);
            int px = gx + gw + GAP;
            root.add(new MacroGraph(gx, TOP + GAP, gw, h, macro, step, this::select, picked -> {
                step = picked;
                rebuild();
            }, this::depthOfList));
            root.add(panel(px, TOP + GAP, Math.max(80, width - px - GAP), h));
            properties(px, TOP + GAP, Math.max(80, width - px - GAP), h);
            return;
        }
        root.add(panel(GAP + sideW + GAP, TOP + GAP, stepsW, h));
        root.add(panel(rightX, TOP + GAP, rightW, h));
        stepList(GAP + sideW + GAP, TOP + GAP, stepsW, h);
        properties(rightX, TOP + GAP, rightW, h);
    }

    /**
     * The ELI5 layout: a bright header, the macros on the left when the window has room (else a picker in the header),
     * the block canvas in the middle and the picked block's settings, in plain words, on the right.
     */
    private void buildEli5() {
        boolean wide = width >= 600;
        int sideW = wide ? Math.max(110, Math.min(170, width / 6)) : 0;
        int propsW = Math.max(132, Math.min(240, width / 4));
        int h = Math.max(80, height - TOP - GAP * 2);
        int cx = wide ? GAP + sideW + GAP : GAP;
        int px = width - GAP - propsW;
        int cw = Math.max(120, px - GAP - cx);

        root.add(new Drawable(0, 0, width, height, (ui, self, mx, my) -> ui.rect(0, 0, self.width, self.height, ui.theme.background())));
        int doneX = width - GAP - 48;
        int eli5X = doneX - 6 - 70;
        int pickW = wide ? 0 : Math.max(70, Math.min(140, eli5X - 6 - 24 - 6 - 132));
        int pickX = eli5X - 6 - 22 - 4 - pickW;
        root.add(new Drawable(0, 0, width, TOP, (ui, self, mx, my) -> {
            ui.rect(0, 0, self.width, self.height, ui.theme.header());
            // a crayon-box strip of every block family's color along the bottom
            Eli5.Family[] fams = Eli5.Family.values();
            int seg = (self.width + fams.length) / (fams.length + 1);
            ui.rect(0, self.height - 3, seg, 3, Eli5.WHEN);
            for (int i = 0; i < fams.length; i++) ui.rect(seg * (i + 1), self.height - 3, seg, 3, fams[i].color);
            ui.round(7, 6, 15, 15, 5, Eli5.WHEN);
            ui.icon(Icon.FLAG, 10.5f, 9.5f, 8, 0xFFFFFFFF);
            int tx = 28 + ui.textBold("Macro Editor", 28, 9, ui.theme.text());
            int end = wide ? eli5X - 8 : pickX - 8;
            String sub = "Snap blocks together to build a macro.";
            if (end - tx - 10 > 120) ui.text(ui.ellipsize(sub, end - tx - 10), tx + 10, 9, ui.theme.dim());
        }));
        root.add(new Button(doneX, 5, 48, 17, "Done", Button.Style.PRIMARY, this::onClose));
        root.add(new Button(eli5X, 5, 70, 17, "ELI5 mode", Button.Style.SECONDARY, this::toggleEli5).active(() -> true)
                .tooltip("Returns to the normal editor. Your macros stay the same."));
        if (!wide) { // no room for the list: pick the macro up here
            List<Macro> all = Macros.all();
            root.add(new CycleButton(pickX, 6, pickW, 16, () -> macro == null ? "(no macros)" : macro.displayName(), dir -> {
                if (all.isEmpty()) return;
                int i = Math.max(0, all.indexOf(macro));
                select(all.get(Math.floorMod(i + dir, all.size())));
            }));
            root.add(new Button(pickX + pickW + 4, 5, 22, 17, "", Button.Style.SECONDARY, this::createMacro).icon(Icon.PLUS)
                    .tooltip("Create a new macro"));
        }

        if (wide) {
            root.add(panel(GAP, TOP + GAP, sideW, h));
            macroList(GAP, TOP + GAP, sideW, h);
        }
        if (macro != null) {
            root.add(new BlockCanvas(cx, TOP + GAP, cw, h, macro, step, this::select, picked -> {
                step = picked;
                rebuild();
            }, this::depthOfList));
        } else {
            root.add(panel(cx, TOP + GAP, cw, h));
            root.add(new TextBlock(cx + 14, TOP + GAP + 14, cw - 28, "No macros yet. Press + "
                    + (wide ? "New macro on the left" : "New macro at the top") + " to create one.", TextBlock.Tone.DIM));
        }
        root.add(panel(px, TOP + GAP, propsW, h));
        properties(px, TOP + GAP, propsW, h);
    }

    /** The macros: pick one with a left click, turn it on or off with a right click. */
    private void macroList(int x, int y, int w, int h) {
        ScrollPanel list = root.add(new ScrollPanel(x, y, w, h)).key("macro-list");
        int lx = x + 8;
        int lw = w - 16;
        int ly = y + 8;
        list.add(heading(lx, ly, lw, w("Macros", "Your macros")));
        ly += 16;
        list.add(new Button(lx, ly, lw, 18, "New macro", Button.Style.PRIMARY, this::createMacro).icon(Icon.PLUS));
        ly += 24;
        if (macro != null) { // nothing to copy until there is a macro
            list.add(new Button(lx, ly, lw, 18, "Duplicate", Button.Style.SECONDARY, this::duplicateMacro).icon(Icon.COPY));
            ly += 24;
        }
        final int menuY = ly + 18;
        list.add(new Button(lx, ly, lw, 18, "Import / export", Button.Style.SECONDARY, () -> shareMenu(lx, menuY)).icon(Icon.DROP));
        ly += 24;
        Glide glide = list.add(new Glide("macro-glide", lx - 2, ly, lw + 4, 21));
        int selectedY = -1;
        if (Macros.all().isEmpty()) {
            TextBlock tb = list.add(new TextBlock(lx, ly + 2, lw, w("No macros yet. Press New macro, then add its steps.",
                    "No macros yet. Press New macro to create one."), TextBlock.Tone.DIM));
            ly += tb.height + 10;
        }
        for (Macro m : Macros.all()) {
            if (m == macro) {
                glide.at(ly);
                selectedY = ly;
            }
            final Macro row = m;
            list.add(new ListRow(lx - 2, ly, lw + 4, 21, m.displayName(), () -> row == macro, () -> row.enabled,
                    () -> select(row), () -> Macros.toggle(row)).glided()
                    .trailing(() -> row.key >= 0 ? dev.erebus.client.setting.KeybindSetting.keyName(row.key) : row.stepCount())
                    .tooltip(w(row.stepCount() + " · left click to edit, right click to toggle.",
                            "Left click to select, right click to switch it on or off.")));
            ly += 22;
        }
        if (selectedY >= 0) list.ensureVisible(selectedY, 21); // a remembered macro near the bottom is visible on open
        ly += 6;
        list.add(new Drawable(lx, ly, lw, 11, (ui, self, mx, my) ->
                ui.text(ui.ellipsize("Saved to config/erebus/macros.json", self.width), self.x, self.y, ui.theme.dim())));
        ly += 18;
        // the user variables every macro shares, live: what a Set step wrote, so a macro can be watched while it runs
        list.add(heading(lx, ly, lw, w("Variables", "Variables")));
        ly += 16;
        int rows = Math.max(3, Math.min(Macros.VARS_MAX, Macros.vars().size()));
        list.add(new Drawable(lx, ly, lw, rows * 11, (ui, self, mx, my) -> {
            int yy = self.y;
            if (Macros.vars().isEmpty()) {
                ui.text(ui.ellipsize(w("None yet. Add a Set variable step to create one.", "None yet. Add a Set block to create one."), self.width), self.x, yy, ui.theme.dim());
                return;
            }
            for (var e : Macros.vars().entrySet()) {
                if (yy + 11 > self.y + self.height) break;
                ui.text(ui.ellipsize(e.getKey(), self.width - 50), self.x, yy, ui.theme.text());
                ui.textRight(Expr.format(e.getValue()), self.right(), yy, ui.theme.accent());
                yy += 11;
            }
        }));
        ly += rows * 11 + 6;
        list.add(new Button(lx, ly, Math.min(lw, 110), 16, w("Reset variables", "Clear variables"), Button.Style.GHOST, () -> {
            Macros.resetVars();
            rebuild();
        }));
    }

    /** Import and export: one macro or all of them, through the clipboard or files in config/erebus/macros. */
    private void shareMenu(int atX, int atY) {
        ContextMenu menu = new ContextMenu("Import / export");
        if (macro != null) {
            menu.item(Icon.COPY, "Copy " + macro.displayName(), () -> {
                minecraft.keyboardHandler.setClipboard(Macros.exportText(macro));
                Notifications.info("Macro Editor", "Copied " + macro.displayName() + ". Paste it anywhere, or use Import from clipboard to load it.");
            });
            menu.item(Icon.DROP, "Save " + macro.displayName() + " to a file", () -> {
                try {
                    String f = Macros.exportFile(macro);
                    Notifications.info("Macro Editor", "Saved to config/erebus/macros/" + f);
                } catch (java.io.IOException e) {
                    Notifications.info("Macro Editor", "Couldn't write the file: " + e.getMessage());
                }
            });
        }
        if (!Macros.all().isEmpty()) {
            menu.item(Icon.COPY, "Copy all macros", () -> {
                minecraft.keyboardHandler.setClipboard(Macros.exportAllText());
                int n = Macros.all().size();
                Notifications.info("Macro Editor", "Copied " + n + (n == 1 ? " macro." : " macros."));
            });
        }
        menu.item(Icon.PLUS, "Import from clipboard", () -> imported(Macros.importText(minecraft.keyboardHandler.getClipboard())));
        menu.item(Icon.PLUS, "Import files in config/erebus/macros", () -> imported(Macros.importFolder()));
        // the button lives in a scrolled panel: its content-space y is not the screen y the menu opens at
        menu.openAt(ui, atX, (int) Math.round(atY - ui.offsetY), width, height);
    }

    private void imported(Macros.ImportResult r) {
        int n = r.added().size();
        String msg = n == 0 ? "Nothing imported" : "Imported " + n + (n == 1 ? " macro" : " macros") + ", turned off until you check them";
        if (r.problem() != null) msg += (n == 0 ? ": " : " (") + r.problem() + (n == 0 ? "" : ")");
        Notifications.info("Macro Editor", msg + ".");
        if (n > 0) select(r.added().get(0));
    }

    /** The picked macro's steps: the top level only; an If's body is edited in the right column. */
    private void stepList(int x, int y, int w, int h) {
        ScrollPanel list = root.add(new ScrollPanel(x, y, w, h)).key("macro-steps");
        int lx = x + 8;
        int lw = w - 16;
        int ly = y + 8;
        list.add(heading(lx, ly, lw, macro == null ? "Steps" : macro.displayName() + " · " + macro.stepCount()));
        ly += 16;
        if (macro == null) {
            list.add(new TextBlock(lx, ly, lw, "Choose a macro on the left, or press New macro.", TextBlock.Tone.DIM));
            return;
        }
        final int addY = ly + 18;
        Button add = list.add(new Button(lx, ly, lw, 18, "Add step", Button.Style.SECONDARY, () -> stepMenu(ui, lx, addY, macro.steps)));
        add.icon(Icon.PLUS);
        ly += 24;
        Glide glide = list.add(new Glide("step-glide", lx - 2, ly, lw + 4, 21));
        if (macro.steps.isEmpty()) {
            list.add(new TextBlock(lx, ly, lw, "No steps yet. Press Add step to add one.", TextBlock.Tone.DIM));
            return;
        }
        int n = 0;
        int selectedY = -1;
        for (Step s : macro.steps) {
            n++;
            if (s == step) {
                glide.at(ly);
                selectedY = ly;
            }
            final Step row = s;
            final int index = n;
            list.add(new ListRow(lx - 2, ly, lw + 4, 21, index + " · " + s.kind.label, () -> row == step, null,
                    () -> select(row), null).glided()
                    .trailing(row::summary)
                    .tooltip(s.kind.hint));
            ly += 22;
        }
        if (selectedY >= 0) list.ensureVisible(selectedY, 21); // the reopened step is scrolled into view
    }

    /** Everything about the picked macro and step: name, key, flags, and the step's own fields. */
    private void properties(int x, int y, int w, int h) {
        ScrollPanel pane = root.add(new ScrollPanel(x, y, w, h)).key("macro-props");
        int px = x + 12;
        int pw = Math.max(60, w - 24);
        int py = y + 10;
        if (macro == null) {
            pane.add(new TextBlock(px, py + 2, pw, w("Choose a macro on the left, or press New macro to create one.",
                    "Press New macro to create one."), TextBlock.Tone.DIM));
            return;
        }
        pane.add(new Drawable(px, py, pw, 16, (ui, self, mx, my) -> {
            ui.textBold(ui.ellipsize(macro.displayName(), Math.max(20, self.width - 70)), self.x, self.y, ui.theme.text());
            ui.textRight(macro.stepCount(), self.right(), self.y, ui.theme.dim());
        }));
        py += 22;

        if (kid && step != null) { // the block just clicked first: a kid won't scroll down to find it
            py = stepSection(pane, px, py, pw);
            macroSection(pane, px, py + 6, pw);
            return;
        }
        py = macroSection(pane, px, py, pw);

        if (step == null) {
            TextBlock tb = pane.add(new TextBlock(px, py, pw, macro.steps.isEmpty()
                    ? w("Add a step in the middle column to get started.",
                    "Drag blocks into the middle to get started.")
                    : w("Select a step in the middle column to edit it.", "Click a block in the middle to edit it."), TextBlock.Tone.DIM));
            return;
        }

        stepSection(pane, px, py, pw);
    }

    /** The macro's own fields: name, what starts it, its key, on/off, repeat and delete. */
    private int macroSection(ScrollPanel pane, int px, int py, int pw) {
        py = SettingsBuilder.section(pane, w("Macro", "Your macro"), px, py, pw);
        pane.add(caption(px, py, pw, "Name"));
        py += 14;
        pane.add(new TextField(px, py, pw, 18, macro.displayName(), "Macro name", Macro.NAME_MAX)
                .onChange(this::renameMacro) // unique even if the game quits with the editor still open
                .onSubmit(s -> {
                    renameMacro(s);
                    rebuild();
                }));
        py += 24;
        pane.add(caption(px, py, pw, w("Runs when", "It starts when")));
        py += 14;
        pane.add(new CycleButton(px, py, Math.min(pw, 190), 16, () -> kid ? Eli5.trigger(macro.trigger) : macro.trigger.label, dir -> {
            Macro.Trigger[] all = Macro.Trigger.values();
            macro.trigger = all[Math.floorMod(macro.trigger.ordinal() + dir, all.length)];
            if (macro.trigger == Macro.Trigger.INTERVAL && macro.triggerValue < 1) macro.triggerValue = 20;
            if (macro.trigger == Macro.Trigger.HEALTH_BELOW) macro.triggerValue = Math.max(1, Math.min(40, macro.triggerValue > 40 ? 10 : macro.triggerValue));
            rebuild();
        }));
        py += 20;
        TextBlock thint = pane.add(new TextBlock(px, py, pw, kid ? Eli5.triggerHint(macro.trigger) : macro.trigger.hint, TextBlock.Tone.DIM));
        py = thint.bottom() + 6;
        switch (macro.trigger) {
            case KEY -> {
                if (pw >= 120) {
                    pane.add(caption(px, py, pw - 100, w("Key", "The key")));
                    pane.add(new KeybindButton(px + pw - 96, py - 3, 96, 18, macro, () -> macro.key,
                            k -> macro.key = k));
                    py += 24;
                } else { // a narrow pane: the key goes under its label rather than off the panel
                    pane.add(caption(px, py, pw, "Key"));
                    pane.add(new KeybindButton(px, py + 13, pw, 18, macro, () -> macro.key, k -> macro.key = k));
                    py += 36;
                }
                // a key a vanilla control uses does both (L runs the macro and opens advancements), so say so
                final Macro forKey = macro;
                pane.add(new dev.erebus.client.gui.widget.Drawable(px, py - 4, pw, 12, (ui, self, mx, my) -> {
                    String clash = vanillaUse(forKey.key);
                    if (clash != null) ui.text(ui.ellipsize(kid ? clash + " also uses this key. Pick another."
                                    : "Also used for " + clash + " in vanilla. Pick another key.", self.width),
                            self.x, self.y, dev.erebus.client.theme.Theme.WARN);
                }));
                py += 10;
            }
            case MODULE_ON, MODULE_OFF -> py = modulePicker(pane, px, py, pw, "Module", () -> macro.triggerText, v -> macro.triggerText = v);
            case INTERVAL -> py = sliderRow(pane, px, py, pw, "Every", 1, 200, () -> macro.triggerValue,
                    v -> macro.triggerValue = Math.max(1, Math.round(v)), () -> (int) macro.triggerValue + " ticks");
            case HEALTH_BELOW -> py = sliderRow(pane, px, py, pw, "Below", 1, 40, () -> macro.triggerValue,
                    v -> macro.triggerValue = Math.max(1, Math.round(v)), () -> (int) macro.triggerValue + " HP");
            default -> {
            }
        }
        py = toggle(pane, px, py, pw, w("On", "Switched on"), () -> macro.enabled, v -> {
            if (macro.enabled != v) Macros.toggle(macro); // off means stopped, wherever it is turned off
        });
        if (macro.trigger == Macro.Trigger.KEY) {
            py = toggle(pane, px, py, pw, w("Repeat while held", "Keep going"), () -> macro.repeat, v -> macro.repeat = v);
            TextBlock note = pane.add(new TextBlock(px, py, pw, w(
                    "Runs once per press. With Repeat on, it starts again after its last step while the key is held.",
                    "Off: one press runs it once. On: it runs again and again while you hold the key."), TextBlock.Tone.DIM));
            py += note.height + 8;
        } else {
            py = toggle(pane, px, py, pw, w("Start over if it fires again", "Start over if it happens again"), () -> macro.restart, v -> macro.restart = v);
            TextBlock note = pane.add(new TextBlock(px, py, pw, w(
                    "Off: a running macro finishes first. New triggers are ignored until it ends.",
                    "Off: it finishes what it is doing first."), TextBlock.Tone.DIM));
            py += note.height + 8;
        }
        // two clicks: the first only asks, so a slip can't erase a macro the editor then saves without
        boolean armed = deleteArmed == macro;
        final Macro deleting = macro;
        pane.add(new Button(px, py, Math.min(pw, armed ? 150 : 112), 18,
                armed ? w("Click again to delete", "Click again to confirm") : w("Delete macro", "Remove macro"),
                armed ? Button.Style.PRIMARY : Button.Style.GHOST, () -> {
                    if (deleteArmed != deleting) {
                        deleteArmed = deleting;
                        rebuild();
                        return;
                    }
                    deleteArmed = null;
                    deleteMacro();
                }).icon(Icon.TRASH));
        py += 28;
        return py;
    }

    /** The picked step's fields: its kind, then what that kind needs, then moving or deleting it. */
    private int stepSection(ScrollPanel pane, int px, int py, int pw) {
        Step parentStep = parentOf(step);
        if (parentStep != null) {
            pane.add(new Button(px, py, Math.min(pw, 160), 16, kid ? "Back to parent block" : "Back to step " + path(parentStep), Button.Style.GHOST,
                    () -> select(parentStep)));
            py += 22;
        }
        py = SettingsBuilder.section(pane, kid ? "This block" : "Step " + path(step), px, py + 2, pw);
        int kindW = Math.max(24, Math.min(Math.max(44, pw - 26), pw - 28)); // never reaches the delete button
        pane.add(new CycleButton(px, py, kindW, 16, () -> kid ? Eli5.label(step.kind) : step.kind.label, dir -> {
            Step.Kind next = Step.KINDS[Math.floorMod(step.kind.ordinal() + dir, Step.KINDS.length)];
            boolean nextBody = next == Step.Kind.IF || next == Step.Kind.LOOP;
            if (nextBody && !step.hasBody() && depthOfList(ownerOf(step)) >= Macro.DEPTH_MAX) {
                Notifications.info("Macro Editor", "If and Repeat blocks can nest up to " + Macro.DEPTH_MAX + " deep.");
                return;
            }
            if (!nextBody && step.hasBody() && !step.steps.isEmpty()) {
                int n = step.steps.size();
                Notifications.info("Macro Editor", "Delete the " + n + (n == 1 ? " step" : " steps")
                        + " inside it first. Changing the kind would discard them.");
                return;
            }
            step.kind = next;
            if (!nextBody) step.steps.clear(); // it has no body any more to carry
            if (step.when == null || !step.when.group()) step.when = new Condition(Condition.Kind.AND);
            rebuild();
        }));
        pane.add(new Button(px + pw - 20, py, 20, 16, "", Button.Style.GHOST, this::deleteStep).icon(Icon.TRASH));
        py += 20;
        TextBlock hint = pane.add(new TextBlock(px, py, pw, kid ? Eli5.hint(step.kind) : step.kind.hint, TextBlock.Tone.DIM));
        py += hint.height + 8;

        switch (step.kind) {
            case SLOT -> py = sliderRow(pane, px, py, pw, "Slot", 1, 9, () -> step.slot,
                    v -> step.slot = (int) Math.round(v), () -> "Slot " + step.slot);
            case WAIT -> {
                if (step.expr != null && !step.expr.isBlank()) {
                    // the expression below is what the wait runs on: live sliders next to it would say otherwise
                    TextBlock using = pane.add(new TextBlock(px, py, pw, w("This wait uses the ticks expression below. "
                            + "The ticks, random extra and Gaussian settings are ignored while it is set.",
                            "This wait follows the expression below, not the numbers here."), TextBlock.Tone.DIM));
                    py = using.bottom() + 6;
                } else {
                    py = sliderRow(pane, px, py, pw, w("Ticks", "How long"), 0, 40, () -> step.ticks,
                            v -> step.ticks = (int) Math.round(v), () -> step.ticks + " ticks");
                    py = sliderRow(pane, px, py, pw, w("Random extra", "Random extra wait"), 0, 40, () -> step.extra,
                            v -> step.extra = (int) Math.round(v), () -> step.extra == 0 ? "exact"
                                    : step.gaussian ? "± " + step.extra + " (sd " + Expr.format(step.extra / 2.0) + ")" : "0–" + step.extra + " ticks");
                    py = toggle(pane, px, py, pw, w("Gaussian extra", "Mostly near the middle"), () -> step.gaussian, v -> step.gaussian = v);
                    TextBlock gnote = pane.add(new TextBlock(px, py, pw, w("Gaussian waits cluster around the ticks, with a few farther away. "
                            + "You can also enter an expression below, such as gauss(6, 2).",
                            "On: waits usually land near the number, with a few farther away. "
                            + "20 ticks is one second."), TextBlock.Tone.DIM));
                    py = gnote.bottom() + 6;
                }
                py = exprRow(pane, px, py, pw, w("Ticks expression (optional)", "Or type a sum (you can skip this)"), () -> step.expr,
                        v -> step.expr = v, "e.g. 4 + gauss(2, 1)");
            }
            case LOOP -> {
                py = toggle(pane, px, py, pw, w("Repeat while conditions hold", "Repeat while true"), () -> step.loopWhile, v -> {
                    step.loopWhile = v;
                    rebuild();
                });
                if (step.loopWhile) {
                    py = SettingsBuilder.section(pane, "While", px, py + 2, pw);
                    py = groupCycle(pane, px, py, pw, step.when);
                    py = conditions(pane, step.when, px, py, pw, 0);
                } else {
                    py = exprRow(pane, px, py, pw, w("Times", "How many times"), () -> step.expr, v -> step.expr = v, "e.g. 3, or randint(2, 4)");
                }
                py = body(pane, step, px, py, pw);
            }
            case WAIT_UNTIL -> {
                py = sliderRow(pane, px, py, pw, w("Give up after", "Stop waiting after"), 0, 400, () -> step.ticks,
                        v -> step.ticks = (int) Math.round(v), () -> step.ticks == 0 ? "never" : step.ticks + " ticks");
                py = SettingsBuilder.section(pane, "Until", px, py + 2, pw);
                py = groupCycle(pane, px, py, pw, step.when);
                py = conditions(pane, step.when, px, py, pw, 0);
            }
            case SET -> {
                pane.add(caption(px, py, pw, w("Variable", "The number's name")));
                py += 14;
                pane.add(new TextField(px, py, pw, 18, step.var, "name, e.g. hits", 16).onChange(v -> {
                    String n = Macros.varName(v);
                    if (n != null) step.var = n;
                }));
                py += 24;
                py = exprRow(pane, px, py, pw, w("Value", "Make it"), () -> step.expr, v -> step.expr = v, "e.g. hits + 1");
            }
            case MODULE -> {
                py = modulePicker(pane, px, py, pw, "Module", () -> step.module, v -> step.module = v);
                pane.add(new CycleButton(px, py, Math.min(pw, 160), 16,
                        () -> step.action == 0 ? "Turn it on" : step.action == 1 ? "Turn it off" : "Flip it", dir -> {
                            step.action = Math.floorMod(step.action + dir, 3);
                            rebuild();
                        }));
                py += 22;
            }
            case SETTING -> {
                py = modulePicker(pane, px, py, pw, "Module", () -> step.module, v -> {
                    step.module = v;
                    step.setting = "";
                });
                py = settingPicker(pane, px, py, pw, step);
                py = exprRow(pane, px, py, pw, "Value", () -> step.expr, v -> step.expr = v, "a number, or 1 for on and 0 for off");
            }
            case CALL -> {
                List<String> names = Macros.namesExcept(macro);
                pane.add(caption(px, py, pw, "Macro to run"));
                py += 14;
                if (names.isEmpty()) {
                    TextBlock tb = pane.add(new TextBlock(px, py, pw, "No other macros yet.", TextBlock.Tone.DIM));
                    py = tb.bottom() + 6;
                } else {
                    pane.add(new CycleButton(px, py, Math.min(pw, 190), 16,
                            () -> step.module == null || step.module.isBlank() ? "(pick one)"
                                    : names.contains(step.module) ? step.module : step.module + " (not found)", dir -> {
                                int i = names.indexOf(step.module);
                                step.module = names.get(Math.floorMod((i < 0 ? (dir > 0 ? -1 : 0) : i) + dir, names.size()));
                                rebuild();
                            }));
                    py += 22;
                }
                TextBlock tb = pane.add(new TextBlock(px, py, pw, "Its steps run here, then this macro continues. Calls can nest "
                        + Macros.CALL_DEPTH_MAX + " deep and cannot call a macro that is already running.", TextBlock.Tone.DIM));
                py = tb.bottom() + 6;
            }
            case NOTIFY -> {
                pane.add(caption(px, py, pw, w("Message", "What to say")));
                py += 14;
                pane.add(new TextField(px, py, pw, 18, step.text, "e.g. combo {hits}", 120).onChange(v -> step.text = v));
                py += 24;
            }
            case IF -> {
                py = SettingsBuilder.section(pane, w("Runs when", "Only if"), px, py + 2, pw);
                pane.add(new CycleButton(px, py, Math.min(pw, 190), 16, () -> groupLabel(step.when.kind),
                        dir -> {
                            step.when.kind = dir > 0 ? Condition.Kind.OR : Condition.Kind.AND;
                            rebuild();
                        }));
                py += 22;
                py = conditions(pane, step.when, px, py, pw, 0);
                py = body(pane, step, px, py, pw);
            }
            default -> {
            }
        }

        py += 4;
        if (pw >= 150) {
            int bw = Math.max(46, (pw - 10) / 3);
            pane.add(new Button(px, py, bw, 18, "Move up", Button.Style.SECONDARY, () -> move(-1)));
            pane.add(new Button(px + bw + 5, py, bw, 18, "Move down", Button.Style.SECONDARY, () -> move(1)));
            pane.add(new Button(px + 2 * (bw + 5), py, Math.max(46, pw - 2 * (bw + 5)), 18, w("Delete step", "Throw away"),
                    Button.Style.GHOST, this::deleteStep));
            py += 26;
        } else { // a narrow pane: one under the other rather than spilling out of it
            int bw = Math.max(40, pw);
            pane.add(new Button(px, py, bw, 18, "Move up", Button.Style.SECONDARY, () -> move(-1)));
            pane.add(new Button(px, py + 21, bw, 18, "Move down", Button.Style.SECONDARY, () -> move(1)));
            pane.add(new Button(px, py + 42, bw, 18, w("Delete step", "Throw away"), Button.Style.GHOST, this::deleteStep));
            py += 66;
        }
        return py;
    }

    // =====================================================================================================
    // The condition builder (an If's tests, or a nested group)
    // =====================================================================================================

    private int conditions(Container pane, Condition group, int x, int y, int w, int depth) {
        for (Condition c : new ArrayList<>(group.children)) y = conditionRow(pane, group, c, x, y, w, depth);
        if (group.children.isEmpty()) {
            TextBlock tb = pane.add(new TextBlock(x, y, w, kid ? (group.kind == Condition.Kind.OR
                    ? "No tests yet. This group is never true." : "No tests yet. This group is always true.")
                    : group.kind == Condition.Kind.OR
                    ? "No conditions. An empty OR group never runs." : "No conditions. An empty AND group always runs.",
                    TextBlock.Tone.DIM));
            y = tb.bottom() + 6;
        }
        int bw = Math.max(30, Math.min(122, (w - 8) / 2));
        pane.add(new Button(x, y, bw, 16, kid ? "+ Test" : "+ Condition", Button.Style.SECONDARY, () -> {
            if (group.children.size() >= 8) { // the same cap a load keeps, so a condition can't vanish on restart
                Notifications.info("Macro Editor", "A group can hold up to 8 conditions.");
                return;
            }
            group.children.add(new Condition(Condition.Kind.PLAYER_IN_REACH));
            rebuild();
        }));
        if (depth + 1 < Macro.DEPTH_MAX) { // a group added here would sit one level deeper
            pane.add(new Button(x + bw + 6, y, bw, 16, "+ Group", Button.Style.SECONDARY, () -> {
                if (group.children.size() >= 8) {
                    Notifications.info("Macro Editor", "A group can hold up to 8 conditions.");
                    return;
                }
                group.children.add(new Condition(Condition.Kind.AND));
                rebuild();
            }));
        }
        return y + 22;
    }

    private int conditionRow(Container pane, Condition parent, Condition c, int x, int y, int w, int depth) {
        int delW = 20;
        int kindW = Math.max(24, Math.min(Math.max(40, w - delW - 6), w - delW - 8)); // never reaches the delete button
        if (c.group()) {
            pane.add(new CycleButton(x, y, kindW, 16, () -> groupLabel(c.kind), dir -> {
                        c.kind = dir > 0 ? Condition.Kind.OR : Condition.Kind.AND;
                        rebuild();
                    }));
        } else {
            pane.add(new CycleButton(x, y, kindW, 16, () -> kid ? Eli5.label(c.kind) : c.kind.label, dir -> {
                // a test cycles through the tests only: turning it into a group is what + Group is for
                List<Condition.Kind> leaves = new ArrayList<>();
                for (Condition.Kind k : Condition.KINDS) if (!k.group()) leaves.add(k);
                int i = leaves.indexOf(c.kind);
                c.kind = leaves.get(Math.floorMod(i + dir, leaves.size()));
                c.value = c.kind.standard;
                rebuild();
            }));
        }
        pane.add(new Button(x + w - delW, y, delW, 16, "", Button.Style.GHOST, () -> {
            parent.children.remove(c);
            rebuild();
        }).icon(Icon.TRASH));
        y += 20;
        if (c.group()) return conditions(pane, c, x + 12, y, w - 12, depth + 1);
        if (c.kind == Condition.Kind.COMPARE) {
            int opW = 34;
            int fw = Math.max(30, (w - opW - 8) / 2);
            pane.add(new TextField(x, y, fw, 16, c.left, "value", Expr.MAX_LENGTH).onChange(v -> c.left = v));
            pane.add(new CycleButton(x + fw + 4, y, opW, 16, () -> c.op.equals("<=") ? "≤" : c.op.equals(">=") ? "≥" : c.op, dir -> {
                int i = java.util.Arrays.asList(Condition.OPS).indexOf(c.op);
                c.op = Condition.OPS[Math.floorMod(i + dir, Condition.OPS.length)];
                rebuild();
            }));
            pane.add(new TextField(x + fw + opW + 8, y, Math.max(30, w - fw - opW - 8), 16, c.right, "value", Expr.MAX_LENGTH)
                    .onChange(v -> c.right = v));
            y += 19;
            pane.add(new Drawable(x, y, w, 11, (ui, self, mx, my) -> {
                Expr a = Expr.of(c.left), b = Expr.of(c.right);
                String err = a.error != null ? a.error : b.error;
                String line = err != null ? err : Expr.format(a.eval(Macros.SCOPE)) + " " + c.op + " "
                        + Expr.format(b.eval(Macros.SCOPE)) + " now: " + (Macros.holds(c) ? "true" : "false");
                ui.text(ui.ellipsize(line, self.width), self.x, self.y, err != null ? dev.erebus.client.theme.Theme.WARN : ui.theme.dim());
            }));
            return y + 16;
        }
        if (c.kind == Condition.Kind.MODULE_ON) return modulePicker(pane, x, y, w, "Module", () -> c.module, v -> c.module = v) + 2;
        if (c.usesValue()) {
            int valW = 76;
            int trackW = Math.max(24, w - valW - 6);
            pane.add(new Slider(x, y + 4, trackW,
                    () -> (c.snapped() - c.kind.min) / (c.kind.max - c.kind.min),
                    f -> c.value = c.kind.min + (c.kind.max - c.kind.min) * Math.max(0, Math.min(1, f))));
            pane.add(new Drawable(x + trackW + 6, y + 2, w - trackW - 6, 12,
                    (ui, self, mx, my) -> ui.textRight(c.valueText(), self.right(), self.y, ui.theme.accent())));
            y += 22;
        }
        return y + 4;
    }

    /** The steps an If runs when its conditions hold. */
    private int body(Container pane, Step ifStep, int x, int y, int w) {
        if (kid) { // the blocks it runs sit in its mouth on the canvas: they're dragged in there
            TextBlock tb = pane.add(new TextBlock(x, y + 4, w, "Drag blocks into its mouth in the middle. Those are the "
                    + "blocks it " + (ifStep.kind == Step.Kind.LOOP ? "repeats." : "runs when the test is true."), TextBlock.Tone.DIM));
            return tb.bottom() + 8;
        }
        y = SettingsBuilder.section(pane, "Then run", x, y + 4, w);
        Glide glide = pane.add(new Glide("if-glide:" + path(ifStep), x - 2, y, w + 4, 21));
        int n = 0;
        for (Step s : ifStep.steps) {
            n++;
            if (s == step) glide.at(y);
            final Step row = s;
            final int index = n;
            pane.add(new ListRow(x - 2, y, w + 4, 21, index + " · " + s.kind.label, () -> row == step, null,
                    () -> select(row), null).glided()
                    .trailing(row::summary)
                    .tooltip(s.kind.hint));
            y += 22;
        }
        if (ifStep.steps.isEmpty()) {
            TextBlock tb = pane.add(new TextBlock(x, y, w, "Nothing yet. The If does nothing and the macro continues.",
                    TextBlock.Tone.DIM));
            y = tb.bottom() + 6;
        }
        final int addY = y + 18;
        pane.add(new Button(x, y, Math.min(w, 110), 18, "Add step", Button.Style.SECONDARY,
                () -> stepMenu(ui, x, addY, ifStep.steps)));
        return y + 26;
    }

    // =====================================================================================================
    // The steps: pick from a menu, pick one, move it, delete it
    // =====================================================================================================

    /** The vanilla control bound to a keyboard key, or null when none is. */
    private static String vanillaUse(int key) {
        if (key < 0) return null;
        for (net.minecraft.client.KeyMapping km : net.minecraft.client.Minecraft.getInstance().options.keyMappings) {
            com.mojang.blaze3d.platform.InputConstants.Key k = net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper.getBoundKeyOf(km);
            if (k != null && k.getType() == com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD && k.getValue() == key) {
                return net.minecraft.network.chat.Component.translatable(km.getName()).getString();
            }
        }
        return null;
    }

    private void stepMenu(dev.erebus.client.gui.Ui ui, int atX, int atY, List<Step> into) {
        if (macro == null || into == null) return;
        ContextMenu menu = new ContextMenu("Add step");
        for (Step.Kind k : Step.KINDS) menu.item(MacroGraph.icon(k), k.label, () -> addStep(into, k));
        // the Add step button lives in a scrolled panel: its content-space y is not the screen y the menu opens at
        menu.openAt(ui, atX, (int) Math.round(atY - ui.offsetY), width, height);
    }

    private void addStep(List<Step> into, Step.Kind kind) {
        if (macro == null || into == null) return;
        if (macro.count() >= Macro.STEPS_MAX) {
            Notifications.info("Macro Editor", "A macro can hold up to " + Macro.STEPS_MAX + " steps.");
            return;
        }
        if ((kind == Step.Kind.IF || kind == Step.Kind.LOOP) && depthOfList(into) >= Macro.DEPTH_MAX) {
            Notifications.info("Macro Editor", "If and Repeat blocks can nest up to " + Macro.DEPTH_MAX + " deep.");
            return;
        }
        Step s = new Step();
        s.kind = kind;
        into.add(s);
        step = s;
        rebuild();
    }

    private void createMacro() {
        Macro created = Macros.create();
        if (created == null) {
            Notifications.info("Macro Editor", "The editor holds up to " + Macro.COUNT_MAX + " macros.");
            return;
        }
        select(created);
    }

    /** Copies the picked macro's steps and conditions into a new macro, and picks the copy to edit it. */
    private void duplicateMacro() {
        if (macro == null) return;
        String from = macro.displayName();
        Macro copy = Macros.duplicate(macro);
        if (copy == null) {
            Notifications.info("Macro Editor", "The editor holds up to " + Macro.COUNT_MAX + " macros.");
            return;
        }
        select(copy);
        Notifications.info("Macro Editor", "Copied " + from + " to " + copy.displayName()
                + ". The copy has no key, so set one and turn it on.");
    }

    /**
     * Keeps the macro's name unique, because the dashboard remembers the picked macro by name, and within its
     * length. A name edited by hand to one another macro has gets a number after it rather than replacing it there.
     */
    private void renameMacro(String wanted) {
        if (macro == null) return;
        macro.name = Macros.uniqueName(wanted, "", macro);
        // the dashboard's Client page picks its macro by name too, so it follows a rename made here
        dev.erebus.client.gui.dashboard.DashboardScreen.PICKED.put(dev.erebus.client.gui.dashboard.MacroEditorPage.ID, macro.name);
    }

    private void deleteMacro() {
        if (macro == null) return;
        deleteArmed = null;
        int at = Math.max(0, Macros.all().indexOf(macro));
        Macros.remove(macro);
        List<Macro> all = Macros.all();
        macro = all.isEmpty() ? null : all.get(Math.min(at, all.size() - 1));
        step = macro == null || macro.steps.isEmpty() ? null : macro.steps.get(0);
        lastName = macro == null ? null : macro.name;
        lastStep = -1;
        rebuild();
    }

    private void deleteStep() {
        if (step == null) return;
        List<Step> owner = ownerOf(step);
        if (owner != null) owner.remove(step);
        step = null;
        rebuild();
    }

    private void move(int dir) {
        if (step == null) return;
        List<Step> owner = ownerOf(step);
        if (owner == null) return;
        int i = owner.indexOf(step);
        int j = i + dir;
        if (i < 0 || j < 0 || j >= owner.size()) return;
        owner.set(i, owner.get(j));
        owner.set(j, step);
        rebuild();
    }

    private void select(Macro m) {
        // a name typed into the field is made unique before leaving that macro, so two never end up with it
        if (macro != null && macro != m) renameMacro(macro.name);
        macro = m;
        deleteArmed = null;
        if (m != null) dev.erebus.client.gui.dashboard.DashboardScreen.PICKED.put(dev.erebus.client.gui.dashboard.MacroEditorPage.ID, m.name);
        step = m == null || m.steps.isEmpty() ? null : m.steps.get(0);
        lastName = m == null ? null : m.name;
        lastStep = step == null ? -1 : 0;
        rebuild();
    }

    private void select(Step s) {
        step = s;
        if (s != null && macro != null) {
            int i = macro.steps.indexOf(s);
            if (i >= 0) lastStep = i;
        }
        rebuild();
    }

    // =====================================================================================================
    // The macro tree: where a step lives and how deep it is
    // =====================================================================================================

    /** "2", "2.1": the step's place in the macro, from its indices at every level. */
    private String path(Step s) {
        if (s == null || macro == null) return "?";
        List<Integer> at = new ArrayList<>();
        if (!findPath(macro.steps, s, at)) return "?";
        StringBuilder b = new StringBuilder();
        for (int i : at) {
            if (b.length() > 0) b.append('.');
            b.append(i + 1);
        }
        return b.toString();
    }

    private static boolean findPath(List<Step> list, Step want, List<Integer> out) {
        if (list == null) return false;
        for (int i = 0; i < list.size(); i++) {
            Step s = list.get(i);
            out.add(i);
            if (s == want) return true;
            if (s != null && s.hasBody() && findPath(s.steps, want, out)) return true;
            out.remove(out.size() - 1);
        }
        return false;
    }

    /** The If whose body holds this step, or null when it's a top-level step. */
    private Step parentOf(Step s) {
        if (s == null || macro == null) return null;
        List<Step> owner = ownerOf(s);
        return owner == null ? null : ownerStep(macro.steps, owner);
    }

    /** The list this step is in (the macro's own steps, or an If's body). */
    private List<Step> ownerOf(Step s) {
        if (macro == null) return null;
        if (s == null || macro.steps.contains(s)) return macro.steps;
        return findOwner(macro.steps, s);
    }

    private static List<Step> findOwner(List<Step> list, Step want) {
        for (Step s : list) {
            if (s == null || !s.hasBody()) continue;
            if (s.steps.contains(want)) return s.steps;
            List<Step> deeper = findOwner(s.steps, want);
            if (deeper != null) return deeper;
        }
        return null;
    }

    private static Step ownerStep(List<Step> list, List<Step> want) {
        if (list == null) return null;
        for (Step s : list) {
            if (s == null || !s.hasBody()) continue;
            if (s.steps == want) return s;
            Step deeper = ownerStep(s.steps, want);
            if (deeper != null) return deeper;
        }
        return null;
    }

    /** How deep a body list is: the macro's own steps are 0, an If's body is one deeper than the If. */
    private int depthOfList(List<Step> list) {
        if (macro == null || list == null || list == macro.steps) return 0;
        Step owner = ownerStep(macro.steps, list);
        return owner == null ? 0 : path(owner).split("\\.").length;
    }

    // =====================================================================================================
    // Small drawing helpers
    // =====================================================================================================

    private static Drawable panel(int x, int y, int w, int h) {
        return new Drawable(x, y, w, h, (ui, self, mx, my) -> {
            int r = ui.theme.radius;
            ui.round(self.x, self.y, self.width, self.height, r, Colors.withAlpha(ui.theme.get(ThemeColor.BACKGROUND), 0xE8));
            ui.border(self.x, self.y, self.width, self.height, r, ui.theme.border());
        });
    }

    private static Drawable heading(int x, int y, int w, String text) {
        return new Drawable(x, y, w, 12, (ui, self, mx, my) -> {
            ui.text(ui.ellipsize(text.toUpperCase(Locale.ROOT), self.width), self.x, self.y, ui.theme.dim());
            ui.rect(self.x, self.y + 11, self.width, 1, ui.theme.divider());
        });
    }

    private static Drawable caption(int x, int y, int w, String text) {
        return new Drawable(x, y, w, 12, (ui, self, mx, my) -> ui.text(text, self.x, self.y, ui.theme.text()));
    }

    private static int toggle(Container pane, int x, int y, int w, String label, BooleanSupplier get, Consumer<Boolean> set) {
        pane.add(new Drawable(x, y, Math.max(20, w - 40), 12, (ui, self, mx, my) ->
                ui.text(ui.ellipsize(label, self.width - 4), self.x, self.y, ui.theme.text())));
        pane.add(new Switch(x + w - Switch.W, y - 1, get, set));
        return y + 20;
    }

    /** A label with a slider under it and the value on its right (ticks, a slot, a reach or a chance). */
    private static int sliderRow(Container pane, int x, int y, int w, String label, double min, double max,
                                 DoubleSupplier value, DoubleConsumer set, Supplier<String> text) {
        pane.add(new Drawable(x, y, w, 12, (ui, self, mx, my) -> ui.text(label, self.x, self.y, ui.theme.dim())));
        int valW = 76;
        int trackW = Math.max(24, w - valW - 6);
        pane.add(new Slider(x, y + 14, trackW,
                () -> (Math.max(min, Math.min(max, value.getAsDouble())) - min) / (max - min),
                f -> set.accept(min + (max - min) * Math.max(0, Math.min(1, f)))));
        pane.add(new Drawable(x + trackW + 6, y + 13, w - trackW - 6, 12,
                (ui, self, mx, my) -> ui.textRight(ui.ellipsize(text.get(), self.width), self.right(), self.y, ui.theme.accent())));
        return y + 30;
    }

    /**
     * A text field for an expression, with what it comes to right now under it (or why it doesn't parse), so a typo
     * shows at once instead of silently giving 0.
     */
    private static int exprRow(Container pane, int x, int y, int w, String label, Supplier<String> get, Consumer<String> set,
                               String placeholder) {
        pane.add(caption(x, y, w, label));
        y += 14;
        pane.add(new TextField(x, y, w, 18, get.get() == null ? "" : get.get(), placeholder, Expr.MAX_LENGTH).onChange(set::accept));
        y += 21;
        pane.add(new Drawable(x, y, w, 11, (ui, self, mx, my) -> {
            String text = get.get();
            if (text == null || text.isBlank()) return;
            Expr e = Expr.of(text);
            String line = e.error != null ? e.error
                    : "= " + Expr.format(e.eval(Macros.SCOPE)) + (Expr.random(text) ? " now (random)" : " now");
            ui.text(ui.ellipsize(line, self.width), self.x, self.y, e.error != null ? dev.erebus.client.theme.Theme.WARN : ui.theme.dim());
        }));
        return y + 16;
    }

    /** The AND/OR switch of a step's condition group. */
    private int groupCycle(Container pane, int x, int y, int w, Condition group) {
        pane.add(new CycleButton(x, y, Math.min(w, 190), 16, () -> groupLabel(group.kind),
                dir -> {
                    group.kind = group.kind == Condition.Kind.AND ? Condition.Kind.OR : Condition.Kind.AND;
                    rebuild();
                }));
        return y + 22;
    }

    /** An AND/OR group's name in its picker. */
    private String groupLabel(Condition.Kind kind) {
        if (kid) return Eli5.label(kind == Condition.Kind.OR ? Condition.Kind.OR : Condition.Kind.AND);
        return kind == Condition.Kind.AND ? "Match all (AND)" : "Match any (OR)";
    }

    /** Every module's name, A to Z, for the pickers. */
    private static List<String> moduleNames() {
        List<String> names = new ArrayList<>();
        for (dev.erebus.client.module.Module m : Erebus.modules().all()) names.add(m.name);
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    /** A label and a button that cycles through the modules (scroll or click), showing the picked one. */
    private int modulePicker(Container pane, int x, int y, int w, String label, Supplier<String> get, Consumer<String> set) {
        List<String> names = moduleNames();
        pane.add(caption(x, y, w, label));
        y += 14;
        if (names.isEmpty()) { // an empty registry would make the cycle below divide by zero
            TextBlock tb = pane.add(new TextBlock(x, y, w, "No modules loaded.", TextBlock.Tone.DIM));
            return tb.bottom() + 6;
        }
        pane.add(new CycleButton(x, y, Math.min(w, 190), 16, () -> {
            String v = get.get();
            return v == null || v.isBlank() ? "(pick a module)" : Macros.module(v) == null ? v + " (not found)" : Macros.module(v).name;
        }, dir -> {
            int i = -1;
            for (int k = 0; k < names.size(); k++) if (names.get(k).equalsIgnoreCase(get.get())) i = k;
            set.accept(names.get(Math.floorMod((i < 0 ? (dir > 0 ? -1 : 0) : i) + dir, names.size())));
            rebuild();
        }));
        return y + 22;
    }

    /** The number and on/off settings of the step's module, to pick the one a Module setting step changes. */
    private int settingPicker(Container pane, int x, int y, int w, Step s) {
        dev.erebus.client.module.Module m = Macros.module(s.module);
        pane.add(caption(x, y, w, "Setting"));
        y += 14;
        if (m == null) {
            TextBlock tb = pane.add(new TextBlock(x, y, w, "Pick a module first.", TextBlock.Tone.DIM));
            return tb.bottom() + 6;
        }
        List<String> names = new ArrayList<>();
        for (dev.erebus.client.setting.Setting<?> set : m.settings()) {
            if (set instanceof dev.erebus.client.setting.NumberSetting || set instanceof dev.erebus.client.setting.BoolSetting) names.add(set.name);
        }
        if (names.isEmpty()) {
            TextBlock tb = pane.add(new TextBlock(x, y, w, m.name + " has no number or on/off settings to change.", TextBlock.Tone.DIM));
            return tb.bottom() + 6;
        }
        pane.add(new CycleButton(x, y, Math.min(w, 190), 16,
                () -> s.setting == null || s.setting.isBlank() ? "(pick a setting)"
                        : names.contains(s.setting) ? s.setting : s.setting + " (not found)", dir -> {
                    int i = names.indexOf(s.setting);
                    s.setting = names.get(Math.floorMod((i < 0 ? (dir > 0 ? -1 : 0) : i) + dir, names.size()));
                    rebuild();
                }));
        return y + 22;
    }

}
