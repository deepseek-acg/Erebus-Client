package dev.erebus.client.module;

import dev.erebus.client.LegacyMode;
import dev.erebus.client.setting.KeybindSetting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class ModuleManager {
    private static final Logger LOG = LoggerFactory.getLogger("Erebus");
    private final List<Module> modules = new ArrayList<>();
    private final Set<Module> failed = new HashSet<>();

    public void register(Module module) {
        modules.add(module);
    }

    /** Every module currently available to the player. Hidden modules are left out until unlocked. */
    public List<Module> all() {
        List<Module> out = new ArrayList<>();
        for (Module m : modules) if (m.isAvailable()) out.add(m);
        return Collections.unmodifiableList(out);
    }

    /** Every registered module, including hidden ones not unlocked yet: config load and save use this. */
    public List<Module> registered() {
        return Collections.unmodifiableList(modules);
    }

    /** Unlocks every hidden module for the current session. */
    public void unlockAll() {
        for (Module m : modules) m.unlock();
    }

    @SuppressWarnings("unchecked")
    public <M extends Module> M get(Class<M> type) {
        for (Module m : modules) {
            if (type.isInstance(m)) return (M) m;
        }
        return null;
    }

    /**
     * Modules of a category that exist on that side. Both sides have the whole client's movement, render, player, world
     * and basefinding modules; combat modules can belong to one of them (see {@link Module#modernOnly()} and
     * {@link Module#legacyOnly()}).
     */
    public List<Module> byCategory(Category category, boolean legacy) {
        List<Module> out = new ArrayList<>();
        for (Module m : modules) {
            if (!m.isAvailable() || m.category != category || !onSide(m, legacy)) continue;
            out.add(m);
        }
        return out;
    }

    /** Whether a module is part of a side: every module is, except combat ones made for the other. */
    public static boolean onSide(Module m, boolean legacy) {
        return LegacyMode.blocked(m, legacy) == null;
    }

    public List<Module> search(String query, boolean legacy) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<Module> out = new ArrayList<>();
        for (Module m : modules) {
            if (!m.isAvailable() || !onSide(m, legacy)) continue;
            if (m.name.toLowerCase(Locale.ROOT).contains(q) || m.category.label.toLowerCase(Locale.ROOT).contains(q)
                    || m.description.toLowerCase(Locale.ROOT).contains(q) || formerly(m, q)) out.add(m);
        }
        return out;
    }

    /** Whether a name the module had before a rename contains {@code q} (lowercase), so an old name still finds it. */
    private static boolean formerly(Module m, String q) {
        for (String former : m.formerNames()) if (former.toLowerCase(Locale.ROOT).contains(q)) return true;
        return false;
    }

    public List<Module> enabled() {
        List<Module> out = new ArrayList<>();
        for (Module m : modules) {
            if (m.isAvailable() && m.isEnabled()) out.add(m);
        }
        return out;
    }

    /**
     * The module with this name (any case), including a hidden one, or the one that was called that before a rename;
     * null for none. Hidden modules keep saved sets and macros pointing at them until they are unlocked.
     */
    public Module byName(String name) {
        for (Module m : modules) {
            if (m.name.equalsIgnoreCase(name)) return m;
        }
        for (Module m : modules) {
            for (String former : m.formerNames()) if (former.equalsIgnoreCase(name)) return m;
        }
        return null;
    }

    /**
     * Toggles every module bound to {@code key}. Called for key presses while no screen is open. Unknown keys arrive
     * as -1 (GLFW_KEY_UNKNOWN), the same value as an unbound keybind, so they must never be matched: that would toggle
     * every module with no key bound at once.
     *
     * <p>A key can be bound to a module of each side (Auto Clicker and Clicker, say): it then toggles the one the open
     * side has, and the other isn't reported as unavailable every time.
     */
    public void onKey(int key) {
        if (!KeybindSetting.isBindable(key)) return;
        List<Module> bound = new ArrayList<>();
        for (Module m : modules) {
            if (m.isAvailable() && m.keybind.isBound() && m.keybind.get() == key) bound.add(m);
        }
        if (bound.size() > 1) {
            boolean legacy = LegacyMode.active();
            if (bound.stream().anyMatch(m -> onSide(m, legacy))) bound.removeIf(m -> !onSide(m, legacy));
        }
        bound.forEach(Module::toggle);
    }

    public void preTick() {
        for (Module m : modules) {
            if (!m.isAvailable() || !m.isEnabled()) continue;
            try {
                m.onPreTick();
            } catch (Throwable t) {
                report(m, t);
            }
        }
    }

    public void tick() {
        for (Module m : modules) {
            if (!m.isAvailable() || !m.isEnabled()) continue;
            try {
                m.onTick();
            } catch (Throwable t) {
                report(m, t);
            }
        }
    }

    public void renderWorld(WorldRender ctx) {
        for (Module m : modules) {
            if (!m.isAvailable() || !m.isEnabled()) continue;
            try {
                m.onRenderWorld(ctx);
            } catch (Throwable t) {
                report(m, t);
            }
        }
    }

    public void renderOverlay(dev.erebus.client.gui.Ui ui) {
        for (Module m : modules) {
            if (!m.isAvailable() || !m.isEnabled()) continue;
            try {
                ui.tagModuleScale = m.tagSize();
                m.onRenderOverlay(ui);
            } catch (Throwable t) {
                report(m, t);
            } finally {
                ui.tagModuleScale = 1f;
            }
        }
    }

    /** Logs a module's first error instead of spamming the log every tick. */
    private void report(Module m, Throwable t) {
        if (failed.add(m)) LOG.error("Module {} threw an error (further errors from it are not logged)", m.name, t);
    }
}
