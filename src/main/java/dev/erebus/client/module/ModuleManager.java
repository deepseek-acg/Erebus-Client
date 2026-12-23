package dev.erebus.client.module;

import dev.erebus.client.LegacyMode;
import dev.erebus.client.gui.MenuState;
import dev.erebus.client.setting.KeybindSetting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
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
            if (m.isAvailable() && m.category == category && onSide(m, legacy)) out.add(m);
        }
        // grouped, and in the order they were registered inside a group
        out.sort(Comparator.comparing(Module::listGroup, Comparator.nullsLast(Comparator.naturalOrder())));
        return out;
    }

    /** The side's favorite modules, by category. */
    public List<Module> favorites(boolean legacy) {
        List<Module> out = new ArrayList<>();
        for (Category c : Category.values()) {
            for (Module m : byCategory(c, legacy)) if (MenuState.favorite(m.name)) out.add(m);
        }
        return out;
    }

    /** Whether a module is part of a side: every module is, except combat ones made for the other. */
    public static boolean onSide(Module m, boolean legacy) {
        return LegacyMode.blocked(m, legacy) == null;
    }

    /** The side's modules that fit what was typed, best match first (see {@link ModuleSearch}). */
    public List<Module> search(String query, boolean legacy) {
        List<Module> out = new ArrayList<>();
        for (Module m : modules) {
            if (m.isAvailable() && onSide(m, legacy) && ModuleSearch.matches(m, query)) out.add(m);
        }
        out.sort(Comparator.comparingInt(m -> ModuleSearch.rank(m, query)));
        return out;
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
     * <p>A key can be bound to a module of each side (the two Auto Clickers, say): it then toggles the one the open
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
