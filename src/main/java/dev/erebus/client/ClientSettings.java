package dev.erebus.client;

import dev.erebus.client.gui.style.MenuStyle;
import dev.erebus.client.module.combat.Friends;
import dev.erebus.client.setting.BoolSetting;
import dev.erebus.client.setting.ModeSetting;
import dev.erebus.client.setting.NumberSetting;
import dev.erebus.client.setting.Setting;
import dev.erebus.client.setting.TextSetting;

import java.util.List;

/** Client-wide interface preferences shown on the dashboard's Client page. */
public final class ClientSettings {
    /**
     * The client's side: the legacy (1.8) side while on, the modern one while off. It is saved with the client settings
     * but is not a row on this page: the dashboard has a Legacy mode button for it, under Client in the sidebar.
     */
    public final BoolSetting legacyMode = new BoolSetting("Legacy mode",
            "The 1.8 side of the client: its own dashboard and combat rules for servers without an attack cooldown. "
            + "Switch with the Legacy mode button under Client.", false);

    /**
     * Off: the minor settings of modules are hidden and use safe values (their defaults), so each module shows only
     * what matters. What was set in them is kept for when it is turned on.
     */
    public final BoolSetting advancedMode = new BoolSetting("Advanced mode", "For the nerds", false);

    /** Which of the menus the menu key opens (see {@link MenuStyle}). */
    public final ModeSetting menuStyle = new ModeSetting("Menu style", "Which menu opens. Each one is laid out in its "
            + "own way. Change menu, in any of them, shows what they look like.", MenuStyle.DEFAULT.label,
            MenuStyle.labels()).renamed("Dropdown", MenuStyle.VAPE.label)
            .formerDefault(6, MenuStyle.WINDOW.label);
    /** Whether the menu keeps its own look or takes the player's theme. */
    public final ModeSetting menuColors = new ModeSetting("Menu colors", "Own: the colors and font the menu was made "
            + "with. Theme: the colors, corners and font from Theme.", "Own", "Own", "Theme")
            .renamed("Classic", "Own");
    /** Whether the menus are used with a finger (see {@link dev.erebus.client.gui.Touch}). */
    public final BoolSetting touchMode = new BoolSetting("Touch mode", "Menus for a touchscreen: bigger rows and "
            + "switches, hold for a right-click, drag to scroll, and buttons on the pause screen that open the menu "
            + "without a key.", false);
    public final BoolSetting tapToHold = new BoolSetting("Tap to hold", "Tap a hold key, such as Only while holding, "
            + "once to hold it and again to let go. It also lets go when you die.", false);
    public final BoolSetting compactList = new BoolSetting("Compact module list",
            "Use slimmer rows in the window's module lists, so more modules fit without scrolling.", false);
    public final NumberSetting uiScale = new NumberSetting("Menu scale",
            "Dashboard size relative to Minecraft's GUI scale. It still shrinks to fit small windows.", 1.0, 0.6, 1.6, 0.05)
            .unit("x");
    public final BoolSetting menuKeyCloses = new BoolSetting("Menu key closes menu",
            "Press the menu key again to close the dashboard.", true);
    public final BoolSetting clickSounds = new BoolSetting("Click sounds", "Play a soft click when you press buttons.", true);
    public final BoolSetting rememberPage = new BoolSetting("Remember last page",
            "Reopen the dashboard on the last page you used.", true);
    public final BoolSetting betterVisuals = new BoolSetting("Better visuals",
            "Extra cosmetic visuals for modules: step-by-step combat feedback, blast radius and target shapes, find markers, "
            + "structure beams and more. Each module also has its own switch, and both must be on.", true);

    /** Off: the modules turn the camera their own way. Recorded: the shape of the player's own turns. */
    public final ModeSetting cameraStyle = new ModeSetting("Camera style",
            "Off: each module turns the camera its own way. Recorded: turns follow the shape of your own mouse movement, "
            + "such as flick speed, bow strength and bend point within safe bounds, overshoot and correction pace, "
            + "within the module's turn speed range. A recorded correction can speed the return from an overshoot, "
            + "never slow it. Record a style on the Client page first.",
            "Off", "Off", "Recorded").personal();

    // ---- Timing: the sub-tick jitter on every module's and macro's timings (see input.Jitter)
    public final BoolSetting timingJitter = new BoolSetting("Timing jitter",
            "Adds small random variation below one game tick to every module and macro delay, reaction, pause and key hold. "
            + "In an open inventory, clicks and cursor moves also fall at random points between ticks.", true);
    public final NumberSetting jitterSpread = new NumberSetting("Jitter spread",
            "How much timing moves, as one standard deviation. A tick is 50 ms, so the default sometimes shifts a delay "
            + "by one tick without changing its average.",
            10, 1, 20, 1).unit(" ms");

    {
        jitterSpread.visibleWhen(timingJitter::get).advanced();
        menuColors.visibleWhen(() -> !menuStyle.is(MenuStyle.WINDOW.label));
    }

    // ---- World tags: the labels floating over finds, spots, players and waypoints
    public final NumberSetting tagSize = new NumberSetting("Tag size",
            "Size of the labels over finds, lights, activity, players and waypoints. Modules that draw tags also have their "
            + "own Tag size.", 0.85, 0.4, 1.6, 0.05).unit("x");
    public final NumberSetting tagOpacity = new NumberSetting("Tag opacity", "How transparent world tags are.", 90, 20, 100, 5).unit("%");
    public final BoolSetting tagShrink = new BoolSetting("Shrink with distance",
            "Draw distant tags smaller, down to 60% at 160 blocks.", true);
    public final BoolSetting tagCrosshairFade = new BoolSetting("Fade near crosshair",
            "Fade a tag near your crosshair so it does not cover what you aim at.", true);
    public final ModeSetting tagDetails = new ModeSetting("Tag details",
            "The second part of a tag, such as distance, counts or time. Near crosshair: only for tags you look at.",
            "Always", "Always", "Near crosshair", "Never");

    /** The Friends list that isn't one module's: the dropdown menu's Friends panel edits it. */
    public final TextSetting friends = Friends.list(new TextSetting("Friends", "Player names no module attacks, "
            + "separated by commas. Counts together with the Friends lists of single modules.", "", 2048).personal());

    // ---- Teams: who Ignore teammates skips in every combat module (see module.combat.teams.Teams)
    public final BoolSetting teamLeather = new BoolSetting("Leather color",
            "A player wearing leather armor in a dye color you also wear, on any piece, is a teammate. Checked first: "
            + "when you both wear dyed leather, a different color means an opponent, whatever their trims.", true);
    public final BoolSetting teamTrims = new BoolSetting("Armor trims",
            "A player whose whole armor set has the same trim pattern and trim material as your whole set is a "
            + "teammate. Used when one of you wears no dyed leather.", true);
    public final BoolSetting teamScoreboard = new BoolSetting("Scoreboard teams",
            "A player on your scoreboard team is a teammate, on servers that use teams.", true);

    public final BoolSetting messagesInChat = new BoolSetting("Also in chat",
            "Also show client messages in Minecraft chat, visible only to you.", false);

    public final BoolSetting hudApart = new BoolSetting("Keep HUD elements apart",
            "Slide a HUD element aside when it would cover another element, the hotbar, status bars, potion icons or the chat "
            + "box. It moves back when space returns.", true);

    public final BoolSetting eli5 = new BoolSetting("ELI5 mode",
            "Turn the Macro Editor into a colorful block editor with snap-together blocks, a when block at the top and "
            + "plain-language labels. The macros stay the same.", false);

    // ---- Share settings: what goes into a share, and what an import applies
    public final BoolSetting shareModules = new BoolSetting("Modules", "All module settings.", true);
    public final BoolSetting shareHud = new BoolSetting("HUD", "Which HUD elements show, where they sit, their size and settings.", true);
    public final BoolSetting shareTheme = new BoolSetting("Theme", "Theme colors and appearance.", true);
    public final BoolSetting shareClient = new BoolSetting("Client settings", "Client page settings, such as menu scale, tags and messages, plus ELI5 mode.", false);
    public final BoolSetting shareMacros = new BoolSetting("Macros",
            "Your macros. Imported macros are added next to yours and start turned off.", false);
    public final BoolSetting shareKeys = new BoolSetting("Key binds",
            "Module keybinds and other keys, such as Crystal Aura's hold key, minimap zoom keys and macro keys. Off: "
            + "everyone keeps their own.", false);
    public final BoolSetting shareOnOff = new BoolSetting("Which modules are on",
            "Off: imported settings change values only, not which modules are on.", false);
    public final BoolSetting sharePersonal = new BoolSetting("Friend and ignore lists",
            "Names in Friends and Ignore names, plus personal settings like the camera style. "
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
        return List.of(advancedMode, menuStyle, menuColors, uiScale, compactList, menuKeyCloses, clickSounds,
                rememberPage, betterVisuals, hudApart);
    }

    /** For playing on a phone or tablet. */
    public List<Setting<?>> touchSettings() {
        return List.of(touchMode, tapToHold);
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

    /** Friends, and how teammates are recognized for every combat module's Ignore teammates. */
    public List<Setting<?>> teamSettings() {
        return List.of(friends, teamLeather, teamTrims, teamScoreboard);
    }

    public List<Setting<?>> tagSettings() {
        return List.of(tagSize, tagOpacity, tagShrink, tagCrosshairFade, tagDetails);
    }

    /** Everything that's saved. */
    public List<Setting<?>> all() {
        List<Setting<?>> l = new java.util.ArrayList<>(interfaceSettings());
        l.addAll(touchSettings());
        l.addAll(messageSettings());
        l.addAll(cameraSettings());
        l.addAll(timingSettings());
        l.addAll(macroSettings());
        l.addAll(shareSettings());
        l.addAll(tagSettings());
        l.addAll(teamSettings());
        l.add(legacyMode); // which side the client is on, not an interface row: the sidebar's Legacy mode button switches it
        return l;
    }
}
