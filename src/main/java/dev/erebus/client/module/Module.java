package dev.erebus.client.module;

import dev.erebus.client.CombatRules;
import dev.erebus.client.LegacyMode;
import dev.erebus.client.notify.Notifications;
import dev.erebus.client.setting.KeybindSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.Setting;
import dev.erebus.client.util.Chat;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Base class for modules. The dashboard lists modules by category and renders their settings automatically;
 * enabled modules receive {@link #onTick()} and {@link #onRenderWorld(WorldRender)}.
 */
public abstract class Module {
    protected static final Minecraft mc = Minecraft.getInstance();

    public final String name;
    public final String description;
    public final Category category;
    public final KeybindSetting keybind = new KeybindSetting("Keybind", "Key that turns this module on and off.", KeybindSetting.NONE);

    private final List<Setting<?>> settings = new ArrayList<>();
    private boolean enabled;
    /** Whether legacy mode's 1.8 side switched it off, so the config keeps it as the player left it. */
    private boolean suspended;
    /** Whether this module's own onEnable or onDisable is running, so a switch made from inside it isn't reported twice. */
    private boolean switching;
    /** Whether this module stays hidden until unlocked for the current session. */
    private boolean hidden;
    private boolean unlocked;
    private String currentGroup;
    /** Shown in the dashboard and module list when non-null, e.g. how many things a finder has found. */
    protected String info;

    /** Names this module was saved under before a rename, newest first: read when its own name isn't in the config. */
    public String[] formerNames() {
        return new String[0];
    }

    /**
     * The name shown wherever only this module can be meant. {@link #name} is what configs, sets and macros refer to,
     * so it is unique; the two sides can each have a module with the same label.
     */
    public String label() {
        return name;
    }

    /** Its symbol in the menus (its category's for a module the catalog doesn't know). */
    public final dev.erebus.client.render.font.Icon icon() {
        dev.erebus.client.render.font.Icon own = ModuleCatalog.icon(name);
        return own == null ? category.icon : own;
    }

    /** The group it is listed under inside its category, or null for none. */
    public final ModuleGroup listGroup() {
        return ModuleCatalog.group(name);
    }

    protected Module(String name, String description, Category category) {
        this.name = name;
        this.description = description;
        this.category = category;
    }

    private dev.erebus.client.setting.BoolSetting visualsSetting;

    /**
     * Adds this module's "Better visuals" switch (in a Visuals section): purely cosmetic extras on top of what the
     * module normally draws. Call at the end of the constructor.
     */
    protected void addVisuals(String what) {
        group("Visuals");
        visualsSetting = add(new dev.erebus.client.setting.BoolSetting("Better visuals", what
                + " Cosmetic only. Also needs Better visuals on the Client page.", true).advanced());
    }

    /** Whether the cosmetic extras should be drawn: this module's switch and the client-wide one are both on. */
    public boolean visuals() {
        return visualsSetting != null && visualsSetting.get() && dev.erebus.client.Erebus.client().betterVisuals.get();
    }

    private dev.erebus.client.setting.NumberSetting tagSizeSetting;

    /** Adds a Tag size for the labels this module floats in the world (on top of the client-wide one). */
    protected void addTagSize() {
        group("Tags");
        tagSizeSetting = add(new dev.erebus.client.setting.NumberSetting("Tag size", "Size of this module's world labels, "
                + "on top of the Tag size on the Client page.", 1.0, 0.4, 2.0, 0.05)
                .unit("x").advanced());
    }

    /** This module's own tag size (1 when it has none). */
    public float tagSize() {
        return tagSizeSetting == null ? 1f : tagSizeSetting.floatValue();
    }

    /** Settings added after this call are listed under a section with this title. */
    protected void group(String title) {
        currentGroup = title;
    }

    protected <S extends Setting<?>> S add(S setting) {
        if (setting.group == null) setting.group = currentGroup;
        settings.add(setting);
        return setting;
    }

    /**
     * Marks these settings, by name, as minor ones that Advanced mode hides and keeps at their defaults while it is
     * off. Call at the end of the constructor, once they are all added.
     *
     * @throws IllegalArgumentException for a name this module has no setting of, so a renamed one isn't left showing
     */
    protected void advanced(String... names) {
        for (String n : names) {
            boolean found = false;
            for (Setting<?> s : settings) {
                if (!s.name.equals(n)) continue;
                s.advanced();
                found = true;
            }
            if (!found) throw new IllegalArgumentException(name + " has no setting " + n);
        }
    }

    public List<Setting<?>> settings() {
        return Collections.unmodifiableList(settings);
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** Marks this module hidden until the hidden terminal command unlocks it for the current session. */
    protected void hide() {
        hidden = true;
    }

    /** Whether this module is listed and can be used. Hidden modules stay out until unlocked. */
    public boolean isAvailable() {
        return !hidden || unlocked;
    }

    /** Called by the hidden terminal command to make hidden modules available. Normal modules ignore this. */
    public void unlock() {
        if (hidden) unlocked = true;
    }

    /**
     * Whether the config saves this module as on: the state the player left it in. A combat module the legacy side
     * switched off keeps the on it had, and one another module only borrowed for a moment (Crystal Aura run by Auto
     * Pearl's hit crystal) doesn't become the player's on. Final, so a module can't drop the side's saved state on the
     * way to the config.
     */
    public final boolean savedEnabled() {
        // the Blatant section is never saved as on: every start and every server begins with it off
        if (category == Category.BLATANT) return false;
        return CombatRules.savedOn(enabled, suspended, lent());
    }

    /** Whether another module switched this one on for a moment, so it isn't saved as the player's own on. */
    protected boolean lent() {
        return false;
    }

    /** Whether the legacy side switched this module off, so the config keeps it on for when the side is left. */
    public boolean suspended() {
        return suspended;
    }

    /** Marks it as switched off by a side, not by the player (legacy mode does this). */
    public void suspend(boolean suspended) {
        this.suspended = suspended;
    }

    /**
     * Rewrites this module's settings as an older version saved them, before they are read: a default that changed, or
     * a setting that was replaced. Called only when the config has a saved object for the module.
     */
    public void migrateSettings(com.google.gson.JsonObject saved) {
    }

    /**
     * Applies an on/off state from a saved config: a combat module the open side rules out is kept for
     * when its own side is back instead of being turned on against a server that has nothing for it.
     */
    public void loadEnabled(boolean on) {
        // the Blatant section is always off when a config is read; only a confirmed player in game turns one on
        if (category == Category.BLATANT) {
            suspend(false);
            setEnabled(false, false);
            return;
        }
        // only combat modules are ever held off by the side: a movement module can't carry a mark from an older config
        if (category != Category.COMBAT) suspend(false);
        if (CombatRules.keepOff(on, LegacyMode.blocked(this) != null)) {
            suspend(true);
            setEnabled(false, false); // it may have been left on by the state before this load
            return;
        }
        if (!on) suspend(false);
        setEnabled(on, false);
    }

    public void setEnabled(boolean on) {
        setEnabled(on, true);
    }

    /** Turns the module on or off; {@code announce} = show a toast. Config loading turns modules on silently. */
    public void setEnabled(boolean on, boolean announce) {
        if (on && !isAvailable()) return;
        if (on == enabled) return;
        // the Blatant section asks first: a person gets the warning and confirms, a silent on (from a config or a set)
        // stays off, so nothing turns a Blatant module on without a confirmed player deciding to
        if (on && category == Category.BLATANT && !dev.erebus.client.BlatantMode.confirmed()) {
            if (announce) dev.erebus.client.BlatantMode.requestConfirm(this);
            return;
        }
        // the open side rules it out: a config marks it suspended (loadEnabled), a person is told why. Only combat
        // modules can be ruled out by the side (see LegacyMode.blocked), so the rest never look the side up
        String blocked = on && category == Category.COMBAT ? LegacyMode.blocked(this) : null;
        if (blocked != null) {
            if (announce) alert(blocked + sideNote());
            return;
        }
        boolean was = enabled; // a module can turn itself off inside onEnable (Auto Pearl with no pearls)
        boolean outer = !switching;
        switching = true;
        enabled = on;
        try {
            if (on) onEnable();
            else onDisable();
        } catch (Throwable t) {
            org.slf4j.LoggerFactory.getLogger("Erebus").warn("{} failed to {}", name, on ? "enable" : "disable", t);
        } finally {
            if (outer) switching = false;
        }
        // the switch made from inside this module's own onEnable (Elytra Fly with no elytra) is reported by the call
        // around it, which sees where it ended: reporting it here too would announce an "off" that was never an "on"
        if (!outer) return;
        // report the state it really ended in, once: a module that turned itself back off never turned on, so neither
        // the toast nor a macro watching its on/off should hear about it
        boolean now = isEnabled();
        if (now == was) return;
        if (announce && announcesToggle()) Notifications.moduleToggled(label(), now);
        dev.erebus.client.macro.Macros.moduleToggled(this, now); // macros triggered by this module turning on or off
    }

    public void toggle() {
        setEnabled(!enabled);
    }

    /** Short status shown next to the name in the module list HUD, or null. */
    public String suffix() {
        if (info != null) return info;
        for (Setting<?> s : settings) {
            if (s instanceof ModeSetting mode) return mode.get();
        }
        return null;
    }

    /** A button shown on the module's dashboard page. */
    public record Action(String label, Runnable run) {
    }

    /** Buttons for the module's dashboard page (e.g. Open map). */
    public List<Action> actions() {
        return List.of();
    }

    public String info() {
        return info;
    }

    /**
     * Shown on the features that are still in development or testing: they may not be fully functional, and using them
     * is at your own risk. Modules return it from {@link #warning()}; the dashboard's pages show it the same way.
     */
    public static final String DEVELOPMENT_NOTE =
            "This feature is still in development and may not work as intended. Use it at your own risk.";

    /** What a module ruled out by the open side says when someone tries to turn it on. */
    private static String sideNote() {
        return LegacyMode.active() ? " Turn off Legacy mode under Client to use it."
                : " Turn on Legacy mode under Client to use it.";
    }

    /**
     * A short warning shown under this module's description (a cost users should know about, or a development note), or
     * null. Also marks the module's row in the module list.
     */
    public String warning() {
        return null;
    }

    /**
     * Why this combat module needs something a 1.8 server doesn't have, or null. Legacy mode keeps these off and out of
     * its module list while it is on: there would be nothing for them to work on. Only combat modules ever return one:
     * the rest of the client is the same on both sides.
     */
    public String modernOnly() {
        return null;
    }

    /**
     * Why this combat module is only for the legacy side, or null: the counterpart of {@link #modernOnly()}, for the
     * modules built around 1.8 fighting.
     */
    public String legacyOnly() {
        return null;
    }

    /** What a module's page shows as a warning: the open side ruling it out first, then the module's own warning. */
    public String shownWarning() {
        String blocked = LegacyMode.blocked(this);
        return blocked == null ? warning() : blocked + sideNote();
    }

    /** A message from this module: a toast, and kept on the dashboard's Messages page. */
    protected void chat(String message, dev.erebus.client.notify.Notifications.Action... actions) {
        Chat.info(label(), message, actions);
    }

    /** A message worth noticing (a find, someone nearby), from this module. */
    protected void alert(String message, dev.erebus.client.notify.Notifications.Action... actions) {
        Chat.alert(label(), message, actions);
    }

    protected void onEnable() {
    }

    protected void onDisable() {
    }

    /**
     * Whether this module runs once when turned on and then turns itself off (Safe Anchor, Auto Pearl): turning it
     * on is using it, so a module set can't hold it.
     */
    public final boolean oneShot() {
        return !announcesToggle();
    }

    /** Whether turning this module on or off shows a toast (one-shot modules report their own outcome instead). */
    protected boolean announcesToggle() {
        return true;
    }

    /**
     * Called at the start of every client tick while enabled, before the game reads the crosshair and handles
     * key presses. Input simulated here (see dev.erebus.client.input) is handled by the game in this same tick.
     */
    public void onPreTick() {
    }

    /** Called at the end of every client tick while enabled. */
    public void onTick() {
    }

    /** Called once per frame while the world is rendered, with world gizmo collection active. */
    public void onRenderWorld(WorldRender ctx) {
    }

    /** Called once per frame on the HUD, under the HUD elements. Use {@link dev.erebus.client.render.Projection} for world labels. */
    public void onRenderOverlay(dev.erebus.client.gui.Ui ui) {
    }
}
