package dev.erebus.client.gui.macro;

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

/**
 * The full-screen macro sandbox (opened from the dashboard's Client page, like the map). The left column lists the
 * macros, the middle one their steps, and the right one edits the picked step: its kind, a wait's ticks, or an If's
 * conditions (AND/OR groups of tests) and the steps those run. Everything it saves is a macro the player's own key
 * runs: no packet is ever built here.
 */
public final class MacroEditorScreen extends UiScreen {
    private static final int TOP = 28;
    private static final int GAP = 6;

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
    public void onClose() {
        if (macro != null) {
            renameMacro(macro.name); // unique even after typing a name without pressing Enter
            lastName = macro.name;
        }
        Erebus.config().save();
        // the dashboard picks its macro by name and may have just been handed a copy: show that pick at once
        if (parent instanceof dev.erebus.client.gui.dashboard.DashboardScreen dashboard) dashboard.rebuild();
        minecraft.setScreen(parent);
    }

    // =====================================================================================================
    // Layout
    // =====================================================================================================

    @Override
    protected void build() {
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
            String sub = n + (n == 1 ? " macro" : " macros") + "  ·  a key runs a macro, a macro runs its steps";
            ui.text(ui.ellipsize(sub, Math.max(20, self.width - tx - 90)), tx + 10, 9, ui.theme.dim());
        }));
        root.add(new Button(width - GAP - 54, 5, 54, 18, "Done", Button.Style.SECONDARY, this::onClose));

        root.add(panel(GAP, TOP + GAP, sideW, h));
        root.add(panel(GAP + sideW + GAP, TOP + GAP, stepsW, h));
        root.add(panel(rightX, TOP + GAP, rightW, h));

        macroList(GAP, TOP + GAP, sideW, h);
        stepList(GAP + sideW + GAP, TOP + GAP, stepsW, h);
        properties(rightX, TOP + GAP, rightW, h);
    }

    /** The macros: pick one with a left click, turn it on or off with a right click. */
    private void macroList(int x, int y, int w, int h) {
        ScrollPanel list = root.add(new ScrollPanel(x, y, w, h)).key("macro-list");
        int lx = x + 8;
        int lw = w - 16;
        int ly = y + 8;
        list.add(heading(lx, ly, lw, "Macros"));
        ly += 16;
        list.add(new Button(lx, ly, lw, 18, "New macro", Button.Style.PRIMARY, this::createMacro).icon(Icon.PLUS));
        ly += 24;
        if (macro != null) { // nothing to copy until there is a macro
            list.add(new Button(lx, ly, lw, 18, "Duplicate", Button.Style.SECONDARY, this::duplicateMacro).icon(Icon.COPY));
            ly += 24;
        }
        Glide glide = list.add(new Glide("macro-glide", lx - 2, ly, lw + 4, 21));
        if (Macros.all().isEmpty()) {
            TextBlock tb = list.add(new TextBlock(lx, ly + 2, lw, "No macros yet. Press New macro, then add the steps it should run.", TextBlock.Tone.DIM));
            ly += tb.height + 10;
        }
        for (Macro m : Macros.all()) {
            if (m == macro) glide.at(ly);
            final Macro row = m;
            list.add(new ListRow(lx - 2, ly, lw + 4, 21, m.displayName(), () -> row == macro, () -> row.enabled,
                    () -> select(row), () -> Macros.toggle(row)).glided()
                    .trailing(() -> row.key >= 0 ? dev.erebus.client.setting.KeybindSetting.keyName(row.key) : row.stepCount())
                    .tooltip(row.stepCount() + " · left click to edit it, right click to turn it on or off."));
            ly += 22;
        }
        ly += 6;
        list.add(new Drawable(lx, ly, lw, 11, (ui, self, mx, my) ->
                ui.text(ui.ellipsize("Saved to config/erebus/macros.json", self.width), self.x, self.y, ui.theme.dim())));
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
            list.add(new TextBlock(lx, ly, lw, "Pick a macro on the left, or press New macro.", TextBlock.Tone.DIM));
            return;
        }
        final int addY = ly + 18;
        Button add = list.add(new Button(lx, ly, lw, 18, "Add step", Button.Style.SECONDARY, () -> stepMenu(ui, lx, addY, macro.steps)));
        add.icon(Icon.PLUS);
        ly += 24;
        Glide glide = list.add(new Glide("step-glide", lx - 2, ly, lw + 4, 21));
        if (macro.steps.isEmpty()) {
            list.add(new TextBlock(lx, ly, lw, "No steps yet: press Add step to give it something to do.", TextBlock.Tone.DIM));
            return;
        }
        int n = 0;
        for (Step s : macro.steps) {
            n++;
            if (s == step) glide.at(ly);
            final Step row = s;
            final int index = n;
            list.add(new ListRow(lx - 2, ly, lw + 4, 21, index + " · " + s.kind.label, () -> row == step, null,
                    () -> select(row), null).glided()
                    .trailing(row::summary)
                    .tooltip(s.kind.hint));
            ly += 22;
        }
    }

    /** Everything about the picked macro and step: name, key, flags, and the step's own fields. */
    private void properties(int x, int y, int w, int h) {
        ScrollPanel pane = root.add(new ScrollPanel(x, y, w, h)).key("macro-props");
        int px = x + 12;
        int pw = Math.max(60, w - 24);
        int py = y + 10;
        if (macro == null) {
            pane.add(new TextBlock(px, py + 2, pw, "Pick a macro on the left, or press New macro to start one.", TextBlock.Tone.DIM));
            return;
        }
        pane.add(new Drawable(px, py, pw, 16, (ui, self, mx, my) -> {
            ui.textBold(ui.ellipsize(macro.displayName(), Math.max(20, self.width - 70)), self.x, self.y, ui.theme.text());
            ui.textRight(macro.stepCount(), self.right(), self.y, ui.theme.dim());
        }));
        py += 22;

        py = SettingsBuilder.section(pane, "Macro", px, py, pw);
        pane.add(caption(px, py, pw, "Name"));
        py += 14;
        pane.add(new TextField(px, py, pw, 18, macro.displayName(), "Macro name", Macro.NAME_MAX)
                .onChange(this::renameMacro) // unique even if the game quits with the editor still open
                .onSubmit(s -> {
                    renameMacro(s);
                    rebuild();
                }));
        py += 24;
        if (pw >= 120) {
            pane.add(caption(px, py, pw - 100, "Key"));
            pane.add(new KeybindButton(px + pw - 96, py - 3, 96, 18, () -> macro.key, k -> macro.key = k));
            py += 24;
        } else { // a narrow pane: the key goes under its label rather than off the panel
            pane.add(caption(px, py, pw, "Key"));
            pane.add(new KeybindButton(px, py + 13, pw, 18, () -> macro.key, k -> macro.key = k));
            py += 36;
        }
        py = toggle(pane, px, py, pw, "On", () -> macro.enabled, v -> {
            if (macro.enabled != v) Macros.toggle(macro); // off means stopped, wherever it is turned off
        });
        py = toggle(pane, px, py, pw, "Repeat while held", () -> macro.repeat, v -> macro.repeat = v);
        TextBlock note = pane.add(new TextBlock(px, py, pw,
                "The key runs it once; Repeat runs it again after its last step while the key is held.", TextBlock.Tone.DIM));
        py += note.height + 8;
        // two clicks: the first only asks, so a slip can't erase a macro the editor then saves without
        boolean armed = deleteArmed == macro;
        final Macro deleting = macro;
        pane.add(new Button(px, py, Math.min(pw, armed ? 150 : 112), 18,
                armed ? "Click again to delete" : "Delete macro",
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

        if (step == null) {
            TextBlock tb = pane.add(new TextBlock(px, py, pw, macro.steps.isEmpty()
                    ? "Add a step in the middle column to give the macro something to do."
                    : "Pick a step in the middle column to edit it.", TextBlock.Tone.DIM));
            return;
        }

        Step parentStep = parentOf(step);
        if (parentStep != null) {
            pane.add(new Button(px, py, Math.min(pw, 160), 16, "Back to step " + path(parentStep), Button.Style.GHOST,
                    () -> select(parentStep)));
            py += 22;
        }
        py = SettingsBuilder.section(pane, "Step " + path(step), px, py + 2, pw);
        int kindW = Math.max(44, pw - 26);
        pane.add(new CycleButton(px, py, kindW, 16, () -> step.kind.label, dir -> {
            Step.Kind next = Step.KINDS[Math.floorMod(step.kind.ordinal() + dir, Step.KINDS.length)];
            if (next == Step.Kind.IF && depthOfList(ownerOf(step)) >= Macro.DEPTH_MAX) {
                Notifications.info("Macro Editor", "An If can nest " + Macro.DEPTH_MAX + " deep.");
                return;
            }
            if (next != Step.Kind.IF && step.kind == Step.Kind.IF && !step.steps.isEmpty()) {
                int n = step.steps.size();
                Notifications.info("Macro Editor", "Delete the " + n + (n == 1 ? " step" : " steps")
                        + " inside this If first: changing its kind would discard them.");
                return;
            }
            step.kind = next;
            step.steps.clear(); // it is not an If any more, so it has no body to carry
            if (next == Step.Kind.IF && (step.when == null || !step.when.group())) step.when = new Condition(Condition.Kind.AND);
            rebuild();
        }));
        pane.add(new Button(px + pw - 20, py, 20, 16, "", Button.Style.GHOST, this::deleteStep).icon(Icon.TRASH));
        py += 20;
        TextBlock hint = pane.add(new TextBlock(px, py, pw, step.kind.hint, TextBlock.Tone.DIM));
        py += hint.height + 8;

        switch (step.kind) {
            case SLOT -> py = sliderRow(pane, px, py, pw, "Slot", 1, 9, () -> step.slot,
                    v -> step.slot = (int) Math.round(v), () -> "Slot " + step.slot);
            case WAIT -> {
                py = sliderRow(pane, px, py, pw, "Ticks", 0, 40, () -> step.ticks,
                        v -> step.ticks = (int) Math.round(v), () -> step.ticks + " ticks");
                py = sliderRow(pane, px, py, pw, "Random extra", 0, 40, () -> step.extra,
                        v -> step.extra = (int) Math.round(v), () -> step.extra == 0 ? "exact" : "0–" + step.extra + " ticks");
            }
            case IF -> {
                py = SettingsBuilder.section(pane, "Runs when", px, py + 2, pw);
                pane.add(new CycleButton(px, py, Math.min(pw, 190), 16,
                        () -> step.when.kind == Condition.Kind.AND ? "Match all (AND)" : "Match any (OR)",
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
            pane.add(new Button(px + 2 * (bw + 5), py, Math.max(46, pw - 2 * (bw + 5)), 18, "Delete step",
                    Button.Style.GHOST, this::deleteStep));
            py += 26;
        } else { // a narrow pane: one under the other rather than spilling out of it
            int bw = Math.max(40, pw);
            pane.add(new Button(px, py, bw, 18, "Move up", Button.Style.SECONDARY, () -> move(-1)));
            pane.add(new Button(px, py + 21, bw, 18, "Move down", Button.Style.SECONDARY, () -> move(1)));
            pane.add(new Button(px, py + 42, bw, 18, "Delete step", Button.Style.GHOST, this::deleteStep));
            py += 66;
        }
    }

    // =====================================================================================================
    // The condition builder (an If's tests, or a nested group)
    // =====================================================================================================

    private int conditions(Container pane, Condition group, int x, int y, int w, int depth) {
        for (Condition c : new ArrayList<>(group.children)) y = conditionRow(pane, group, c, x, y, w, depth);
        if (group.children.isEmpty()) {
            TextBlock tb = pane.add(new TextBlock(x, y, w, group.kind == Condition.Kind.OR
                    ? "No conditions: an empty OR never runs." : "No conditions: an empty AND always runs.",
                    TextBlock.Tone.DIM));
            y = tb.bottom() + 6;
        }
        int bw = Math.max(30, Math.min(122, (w - 8) / 2));
        pane.add(new Button(x, y, bw, 16, "+ Condition", Button.Style.SECONDARY, () -> {
            if (group.children.size() >= 8) { // the same cap a load keeps, so a condition can't vanish on restart
                Notifications.info("Macro Editor", "A group holds at most 8 conditions.");
                return;
            }
            group.children.add(new Condition(Condition.Kind.PLAYER_IN_REACH));
            rebuild();
        }));
        if (depth + 1 < Macro.DEPTH_MAX) { // a group added here would sit one level deeper
            pane.add(new Button(x + bw + 6, y, bw, 16, "+ Group", Button.Style.SECONDARY, () -> {
                if (group.children.size() >= 8) {
                    Notifications.info("Macro Editor", "A group holds at most 8 conditions.");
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
        int kindW = Math.max(40, w - delW - 6);
        if (c.group()) {
            pane.add(new CycleButton(x, y, kindW, 16,
                    () -> c.kind == Condition.Kind.AND ? "Match all (AND)" : "Match any (OR)", dir -> {
                        c.kind = dir > 0 ? Condition.Kind.OR : Condition.Kind.AND;
                        rebuild();
                    }));
        } else {
            pane.add(new CycleButton(x, y, kindW, 16, () -> c.kind.label, dir -> {
                Condition.Kind[] kinds = Condition.KINDS;
                c.kind = kinds[Math.floorMod(c.kind.ordinal() + dir, kinds.length)];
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
            TextBlock tb = pane.add(new TextBlock(x, y, w, "Nothing yet: the If just lets the macro carry on.",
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

    private void stepMenu(dev.erebus.client.gui.Ui ui, int atX, int atY, List<Step> into) {
        if (macro == null || into == null) return;
        ContextMenu menu = new ContextMenu("Add step");
        for (Step.Kind k : Step.KINDS) menu.item(icon(k), k.label, () -> addStep(into, k));
        menu.openAt(ui, atX, atY, width, height);
    }

    private void addStep(List<Step> into, Step.Kind kind) {
        if (macro == null || into == null) return;
        if (macro.count() >= Macro.STEPS_MAX) {
            Notifications.info("Macro Editor", "A macro holds at most " + Macro.STEPS_MAX + " steps.");
            return;
        }
        if (kind == Step.Kind.IF && depthOfList(into) >= Macro.DEPTH_MAX) {
            Notifications.info("Macro Editor", "An If can nest " + Macro.DEPTH_MAX + " deep.");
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
            Notifications.info("Macro Editor", "The editor keeps at most " + Macro.COUNT_MAX + " macros.");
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
            Notifications.info("Macro Editor", "The editor keeps at most " + Macro.COUNT_MAX + " macros.");
            return;
        }
        select(copy);
        Notifications.info("Macro Editor", "Copied " + from + " to " + copy.displayName()
                + ": it starts off with no key, so set its own key, then turn it on.");
    }

    /**
     * Keeps the macro's name unique, because the dashboard remembers the picked macro by name, and within its
     * length. A name edited by hand to one another macro has gets a number after it rather than replacing it there.
     */
    private void renameMacro(String wanted) {
        if (macro == null) return;
        macro.name = Macros.uniqueName(wanted, "", macro);
        // the dashboard's Client page picks its macro by name too, so it follows a rename made here
        dev.erebus.client.gui.dashboard.DashboardScreen.PICKED.put("macros", macro.name);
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
        if (m != null) dev.erebus.client.gui.dashboard.DashboardScreen.PICKED.put("macros", m.name);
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
            if (s != null && s.kind == Step.Kind.IF && findPath(s.steps, want, out)) return true;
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
            if (s == null || s.kind != Step.Kind.IF) continue;
            if (s.steps.contains(want)) return s.steps;
            List<Step> deeper = findOwner(s.steps, want);
            if (deeper != null) return deeper;
        }
        return null;
    }

    private static Step ownerStep(List<Step> list, List<Step> want) {
        if (list == null) return null;
        for (Step s : list) {
            if (s == null || s.kind != Step.Kind.IF) continue;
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
        pane.add(new Drawable(x, y, Math.max(20, w - 34), 12, (ui, self, mx, my) -> ui.text(label, self.x, self.y, ui.theme.text())));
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

    private static Icon icon(Step.Kind kind) {
        return switch (kind) {
            case ATTACK -> Icon.CROSSHAIR;
            case USE -> Icon.EYE;
            case JUMP -> Icon.MOVEMENT;
            case SNEAK -> Icon.PLAYER;
            case RELEASE -> Icon.CLOSE;
            case SLOT -> Icon.GRID;
            case WAIT -> Icon.DOTS;
            case IF -> Icon.SLIDERS;
        };
    }
}
