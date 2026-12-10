package dev.erebus.client;

import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.Setting;

import java.util.List;

/** Client-wide interface preferences shown on the dashboard's Client page. */
public final class ClientSettings {
    /**
     * The client's side: the legacy (1.8) side while on, the modern one while off. It is saved with the client settings
     * but is not a row on this page: the dashboard has a Legacy mode button for it, under Client in the sidebar.
     */
    public final BoolSetting legacyMode = new BoolSetting("Legacy mode",
            "The 1.8 side of the client: a separate dashboard and combat that fits a server without the attack cooldown. "
            + "Switch sides with the Legacy mode button under Client in the dashboard's sidebar.", false);

    public final NumberSetting uiScale = new NumberSetting("Menu scale",
            "Size of the dashboard relative to Minecraft's GUI scale. It still shrinks to fit small windows.", 1.0, 0.6, 1.6, 0.05)
            .unit("x");
    public final BoolSetting menuKeyCloses = new BoolSetting("Menu key closes menu",
            "Pressing the menu key again closes the dashboard.", true);
    public final BoolSetting clickSounds = new BoolSetting("Click sounds", "Play a soft click when pressing buttons.", true);
    public final BoolSetting rememberPage = new BoolSetting("Remember last page",
            "Reopen the dashboard on the page you last used.", true);
    public final BoolSetting betterVisuals = new BoolSetting("Better visuals",
            "Extra, purely cosmetic visuals across the modules: what the combat modules are doing step by step, their blast radius "
            + "and target, a shape for each kind of find in Stash ESP, beams over structures and more. Each module also has its own "
            + "Better visuals switch; both have to be on.", true);

    /** Off: the modules turn the camera their own way. Recorded: the shape of the player's own turns. */
    public final ModeSetting cameraStyle = new ModeSetting("Camera style",
            "Off: every module turns the camera its own way. Recorded: its turns take the shape of your own mouse movement "
            + "\u2014 how quickly the flick gets going, how far it bows, how often it overshoots \u2014 inside the turn speed range the "
            + "module is set to. Record one under Camera style on the Client page first; it is kept on this computer only.",
            "Off", "Off", "Recorded").personal();

    // ---- Timing: the sub-tick jitter on every module's and macro's timings (see input.Jitter)
    public final BoolSetting timingJitter = new BoolSetting("Timing jitter",
            "Every time a module or a macro waits (a delay, a reaction, a pause, how long a key stays down), the time it was "
            + "set to is moved a little at random, finer than a game tick, the way a person never hits the same moment twice. "
            + "In an open inventory the presses themselves go out at a random point between ticks.", true);
    public final NumberSetting jitterSpread = new NumberSetting("Jitter spread",
            "How much a time moves: one standard deviation of the noise. A game tick is 50 ms, so the default shifts a "
            + "delay by a tick now and then and leaves its average where it was set; the noise never goes past 2.5 of these.",
            10, 1, 20, 1).unit(" ms");

    {
        jitterSpread.visibleWhen(timingJitter::get);
    }

    // ---- World tags: the labels floating over finds, spots, players and waypoints
    public final NumberSetting tagSize = new NumberSetting("Tag size",
            "How big the labels floating in the world are (finds, lights, activity, players, waypoints). Each module that draws them "
            + "also has its own Tag size on top of this.", 0.85, 0.4, 1.6, 0.05).unit("x");
    public final NumberSetting tagOpacity = new NumberSetting("Tag opacity", "How see-through the tags are.", 90, 20, 100, 5).unit("%");
    public final BoolSetting tagShrink = new BoolSetting("Shrink with distance",
            "Tags far away are drawn smaller (down to 60% at 160 blocks), so a crowd of distant ones doesn't cover the screen.", true);
    public final BoolSetting tagCrosshairFade = new BoolSetting("Fade near crosshair",
            "A tag right where you're looking fades out, so it doesn't hide what you're aiming at.", true);
    public final ModeSetting tagDetails = new ModeSetting("Tag details",
            "The second part of a tag (distance, counts, how long ago). Near crosshair: only for the tags you look at.",
            "Always", "Always", "Near crosshair", "Never");

    public final BoolSetting messagesInChat = new BoolSetting("Also in chat",
            "Messages (finds, alerts, seeds) normally only show as Erebus notifications and on the Messages page. This also puts "
            + "them in Minecraft's chat, only for you.", false);

    public final BoolSetting hudApart = new BoolSetting("Keep HUD elements apart",
            "When a HUD element would cover another one, or the hotbar, hearts, food, potion icons or the chat box, it slides out of "
            + "the way (away from its screen edge) and back when there's room again.", true);

    public final BoolSetting eli5 = new BoolSetting("ELI5 mode",
            "Turns the Macro Editor into a playful block editor for beginners: colorful blocks that snap together like a "
            + "jigsaw, a \"when\" block on top for what starts the macro, and plain words everywhere. The macros are the "
            + "same either way, so it can be switched back and forth at any time.", false);

    // ---- Share settings: what goes into a share, and what an import applies
    public final BoolSetting shareModules = new BoolSetting("Modules", "Every module's settings.", true);
    public final BoolSetting shareHud = new BoolSetting("HUD", "Which HUD elements show, where, how big, and their settings.", true);
    public final BoolSetting shareTheme = new BoolSetting("Theme", "The theme's colors and look.", true);
    public final BoolSetting shareClient = new BoolSetting("Client settings", "The Client page's settings (menu scale, tags, messages) and ELI5 mode.", false);
    public final BoolSetting shareMacros = new BoolSetting("Macros",
            "Your macros. Imported macros are added next to the ones already there, turned off.", false);
    public final BoolSetting shareKeys = new BoolSetting("Key binds",
            "The modules' key binds and other keys (Crystal Aura's hold key, the minimap's zoom keys, macro keys). Off: "
            + "everyone keeps their own keys.", false);
    public final BoolSetting shareOnOff = new BoolSetting("Which modules are on",
            "Off: modules stay on or off as they are; only their settings change.", false);
    public final BoolSetting sharePersonal = new BoolSetting("Friend and ignore lists",
            "The names in Friends and Ignore names settings, and other personal settings such as the camera style. "
            + "Off: everyone keeps their own.", false);

    {
        for (Setting<?> s : List.of(shareModules, shareHud, shareTheme, shareClient, shareMacros)) s.group = "What to share";
        for (Setting<?> s : List.of(shareKeys, shareOnOff, sharePersonal)) s.group = "Also include";
    }

    /** What the Share settings page picks: what to export, and which parts of an import to apply. */
    public List<Setting<?>> shareSettings() {
        return List.of(shareModules, shareHud, shareTheme, shareClient, shareMacros, shareKeys, shareOnOff, sharePersonal);
    }

    /** The Macro Editor's own preferences, shown on its dashboard page and switched in the editor's header. */
    public List<Setting<?>> macroSettings() {
        return List.of(eli5);
    }

    public List<Setting<?>> interfaceSettings() {
        return List.of(uiScale, menuKeyCloses, clickSounds, rememberPage, betterVisuals, hudApart);
    }

    public List<Setting<?>> messageSettings() {
        return List.of(messagesInChat);
    }

    /** The recorded camera style and whether the modules use it. */
    public List<Setting<?>> cameraSettings() {
        return List.of(cameraStyle);
    }

    /** The timing jitter every module and macro goes through. */
    public List<Setting<?>> timingSettings() {
        return List.of(timingJitter, jitterSpread);
    }

    public List<Setting<?>> tagSettings() {
        return List.of(tagSize, tagOpacity, tagShrink, tagCrosshairFade, tagDetails);
    }

    /** Everything that's saved. */
    public List<Setting<?>> all() {
        List<Setting<?>> l = new java.util.ArrayList<>(interfaceSettings());
        l.addAll(messageSettings());
        l.addAll(cameraSettings());
        l.addAll(timingSettings());
        l.addAll(macroSettings());
        l.addAll(shareSettings());
        l.addAll(tagSettings());
        l.add(legacyMode); // which side the client is on, not an interface row: the sidebar's Legacy mode button switches it
        return l;
    }
}
