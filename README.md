# Erebus

A utility client for the 6b6t anarchy server, built as a Fabric mod for Minecraft **26.4**.

It has a dashboard with an editable theme, a HUD with a drag-and-drop editor, its own UI font
(Erebus Sans), a recorded world map with waypoints, and basefinding modules ported from Nyx.

## Requirements

- Java 25
- Fabric Loader 0.20.1+ and Fabric API 0.169.4+26.4 for Minecraft 26.4

## Build and run

```bash
./gradlew build
```

The mod jar is written to `build/libs/erebus-<version>.jar`. Drop it into your `mods` folder
alongside Fabric API.

Every push to a `claude/` development branch also builds a test jar on GitHub Actions (the **Test build**
workflow, which can also be run by hand). Open the run in the Actions tab and download the jar under
**Artifacts** while logged in; artifacts are kept for 14 days. A test jar's version is `<version>-test-<commit>`,
and the workflow never creates a release.

To start a development client:

```bash
./gradlew runClient
```

## Using it

New to Erebus? Start with the [guide](GUIDE.md): what to turn on first, and which modules to pick for what you play. This
file is the full reference.

| Action | Default |
| --- | --- |
| Open or close the menu | Right Shift (rebind on the Client page or in Controls) |
| Open the map | M |
| Search modules | Start typing, or Ctrl+F |
| Toggle a module | Click it (in the window: click its switch, or right-click the row) |
| Open a module's settings | Right-click it, or click its three dots (in the window: click it) |
| Clear a keybind | Right-click the keybind button, or press Backspace while it's listening |
| Pick a key from a list | The arrow on the keybind button |
| Play on a phone | [Phones and touchscreens](#phones-and-touchscreens) |

Erebus keybinds ignore keys the window cannot name (some Fn and media keys report an unknown key), so those keys never turn
unbound modules on or off. They also stay out of the game's debug shortcuts while the debug modifier is held or pressed
(F3 by default): F3+B, F3+G and F3+F6 do only the game's debug action. While binding, an unknown key or a game debug
key keeps the button listening; press Escape to cancel.

A **warning sign** on a keybind means the game, another mod or something else in Erebus uses that key too. Point at it to
see what. In the key list, a dot marks every key that is taken.

### Menu

There are five menus. They all have the same modules and settings, but each looks and works in its own way. The first
time you start the game with Erebus, a screen shows a picture of each and asks which one you want. Click one to pick
it, or **Look closer** to try it first. **Decide later** keeps the one you have and asks again at the next start.

| Menu | What it's like |
|---|---|
| **Classic** | Every category side by side. A right-click opens a module's settings in the middle |
| **Vape** | A small list of categories that open as panels beside it (the default) |
| **Window** | One window with a sidebar, modules on the left and settings on the right |
| **Slop** | Gradients, glass, glow and a hero banner |
| **Console** | A text screen for the keyboard |

- **Change menu** brings the pictures back. Every menu has it, and so does the Client page. **Menu style** on the
  Client page switches without them.
- **Left click** turns a module on or off, **right click** opens its settings and **middle click** makes it a favorite,
  in every menu with a list of modules.
- **Type anywhere** to search. Escape goes back a step, then closes the menu.
- **Menu colors** on the Client page is Own by default, so each menu has the colors it was made with. Theme uses your
  theme instead. Window always uses your theme.
- **Keyboard**, in Console: up and down move, Enter turns a module on or off, left and right open it and change its
  settings, and Tab goes to the next category.
- **Moving things**, in Classic: drag a category by its title, and right-click the title to fold it. **Tidy** puts them
  back.

#### Dropdown menu

Called **Vape** in the list, and the menu you get by default: one panel with the categories, over the game. Each
category opens as a panel of its own beside it.

- **Left click** turns a module on or off. **Right click**, or the three dots, opens its settings under it. **Middle
  click** makes it a favorite. A module that is on is filled green.
- **Drag** a panel by its title, and press the arrow in its title to fold it. Which panels are open, where they are and
  what is folded is remembered. Once you moved one, **Tidy panels** under the gear puts them back in place.
- **Type anywhere** to search, or press the magnifier at the bottom left. Escape leaves the search.
- **Friends** lists every player no module attacks. Type a name and press Enter to add it, click one to remove it.
- **Module Sets** switches sets, and **Macros** turns macros on and off. The last row of each opens its page.
- **The gear** has everything else: messages, HUD, theme, client settings, sharing, the terminal, the map, Legacy mode
  and **Change menu**. The star at the bottom opens your favorites, and the button beside it the HUD.
- **HUD, Theme and Client settings** are panels too. HUD elements work like modules: click to turn one on, right click
  for its settings. The Theme and Client settings panels have a row for each group of settings, which opens under it.
  Where this README says the HUD, Theme or Client page, these are the panels it means.
- **Messages, Share settings, Terminal** and the set and macro editors need more room, so they open as one wide panel
  in place of the others. Its cross, Escape or any row of the main panel brings the others back.
- **Menu colors** under Client settings, Interface is Own (dark gray and green) by default. Theme uses your own
  theme instead; **Use in this menu** at the top of the Theme panel is the same switch.

#### Window menu

One window with a sidebar. Pick **Window** with **Change menu**.

- **Module categories** (Combat, Movement, Render, Player, World, Basefinding, Other, Blatant) list modules on the left
  and the selected module's settings on the right. Settings render automatically from the module's
  setting definitions: switches, sliders, two-ended range sliders (one slider for every Min/Max pair
  of the same value), mode pickers, color pickers, text fields and keybinds.
- **Finding a module.** Every module has a symbol of its own, also in the dropdown menu. Combat is split into groups with a
  header each: Aim & clicks, Knockback & combos, Crystals & anchors, Mace, axe & spear, Defense, Healing & throwables, and
  Packets once those are unlocked. The strip above a long list shows only one group, or only what is on; press the button
  again for everything.
- **Favorites.** Point at a module and click its star to keep it on the **Favorites** page, at the top of the sidebar.
- **Search** puts the best match first and knows initials: "ca" finds Crystal Aura. Groups, old names and descriptions
  count too.
- **Compact module list** (Client page) uses slimmer rows, so about twice as many modules fit.
- **HUD** turns elements on and off, applies layout presets (PvP, Travel, Base, All), edits each
  element's settings and opens the HUD editor.
- **Theme** starts from a preset (Void, Abyss, Ember, Mono). You can then change every color with an
  HSV picker or hex code, plus corner radius, panel opacity, drop shadow, background blur, text
  shadow and animations. Changes apply live.
- **Menu backdrop** picks the animation drawn inside the dashboard behind the content: Flow, Pulse,
  Aurora, Sparks or Grid (or None), colored from your theme, with its own speed. Animations off
  freezes it.
- The dashboard remembers where you were: the page, the module (or HUD element, or message filter)
  picked on each page and how far each list and settings pane is scrolled, until the game closes.
- Modules are cards: an icon, the name, a short settings summary (or the module's live status) and a
  switch, with the page you are on marked by an accent underline in the sidebar.
- It opens with a fade and a little spring and fades away when closed; pages crossfade, the module you
  pick gets an accent card, and its settings cascade in row by row. Turn animations off on the Theme page.
- **Messages** keeps everything the modules told you this session (finds, alerts, seeds,
  triangulated withers), newest first, grouped by module, with buttons to copy coordinates, the seed
  or the whole message. The sidebar shows how many came in since you last looked.
- **Client** has **Advanced mode** (below), the menu scale, menu keybind and general preferences, the Teams and
  World tags settings, the camera style, **Timing jitter** and **Also in chat**.
- **Legacy mode** (the button under Client in the sidebar) opens the client's 1.8 side: a square, hard-framed
  dashboard with its own look, and only the combat modules a 1.8 server can use. A short cinematic squeezes the window
  shut behind letterbox bars, cuts to a title card and opens on the other side; the same button, now **Modern mode**,
  brings you back. Movement, render, player, world and basefinding modules are the same modules on both sides, and the
  side is saved like any other client setting.
- **Module Sets** keeps named sets of modules for different purposes (one per PvP gamemode by default) and switches
  between them from the list, a cycle key, a set's own key or by itself from the kit you carry (below).
- **Macro Editor** builds your own macros: a key or game event, then the steps it runs, as a list, a node graph or, in
  **ELI5 mode**, colorful snap-together blocks (below).
- **Share settings** gives your settings to someone else, or takes theirs (below).
- **Terminal** is a command line for checking and debugging the client (below).

### Phones and touchscreens

For phone launchers such as MojoLauncher (MJLauncher). The settings are on the Client page under **Phone and touch**, and
all of them start off.

- **Touch mode** makes rows, switches and sliders bigger. **Hold** a finger on something for a right-click, and **drag** to
  scroll. What needs a middle click, a scroll wheel or pointing has a button too: a **Favorite** switch at the top of a
  module's settings, and +, − and actions on the map. Tapping a keybind opens the key list, so you don't need a
  keyboard.
- **Getting in without a key.** With Touch mode on, or when Erebus notices an Android launcher, the pause screen has an
  **Erebus** and a **Quick panel** button.
- **Quick panel** has one big button for each favorite module, then for everything else that is on. Open it from the pause
  screen, or give it a key and put that key on one of the launcher's buttons.
- **Tap to hold** is for keys you have to hold, such as **Only while holding** in Anchor Aura and Attribute Swap or
  Crystal Aura's **Hold key**. Tap once to hold, tap again to let go. Dying or turning the module off lets go too.
- **Held buttons.** Many modules act only while you hold attack or use, and ask the system whether you do. Some launchers
  never tell the system. Erebus notices after a few ticks and goes by the presses the game received instead. Nothing
  changes on a computer.
- **Input test** shows this over the game. Each line is one control: whether the launcher **sent** the press, whether the
  **system** knows, and whether Erebus counts it as **held**. Hold a launcher button and look at its line. If **sent**
  stays "no", the launcher sends something else, so check the button's key in the launcher.

### Everything starts off

A fresh install has nothing on: no modules, no HUD elements, and every on/off setting is off, in the modules, the HUD,
the Client page and the theme (its effects, font and backdrop too). Settings with an Off, None or Never choice start on
that one. You turn on what you want, so a module that has to be told what to act on (which blocks to show, which items
to save you with, which targets to skip) does little or nothing until you pick something in its settings.

- An **(on)** next to a setting below isn't how it starts. It is the setting the module was built and tested with, so
  it is the one to start from. Anything marked as recommended is the same.
- Numbers, ranges, colors and the other modes start on their tested values, so there is nothing to fill in.
- **Friends** are always skipped. **Ignore teammates**, **Anti suicide**, **Weapon only** and the like are switches, so
  they start off as well.
- Messages show in the **Notifications** HUD element. While it is off they are only on the **Messages** page.
- A setup from an older version stays as it is. The terminal's `reset` puts a module's switches back to off.

### Advanced mode

**Advanced mode** (Client page, under Interface, off by default) decides how much of each module you see. Off, the
minor settings are hidden: fine-tuning like random spreads, camera easing and overshoot, inventory pauses, swap-back
delays, thresholds, line widths and logging. About 340 of them, so most modules show the handful that decide what they
do. While it is off, those settings use their tested, safe values, switches included: a hidden switch the module needs
works as on, so nothing is held up by a setting you can't see. What you set in them is kept and is in use when you turn
Advanced mode on, where their switches start off like all others. Configs from before it load unchanged.

- The terminal still lists every setting and marks the hidden ones `(hidden now)`. A value you set there for a hidden
  setting is saved and takes effect when Advanced mode is on.
- What a module mainly needs always stays: its range, turn speed and main delay or reaction, the items it uses and who
  it targets, plus colors. Crystal Aura's speed settings stay too, since its **Speed** presets set them.

### Title screen

Erebus replaces Minecraft's logo on the title screen with its own drawn one: the chiselled **E** sigil and an
**EREBUS** wordmark built from geometry rather than a font. Entering the title screen plays a short entrance — a veil
lifts off the menu, a horizon line opens from behind the sigil, the sigil's blades fly into place, the wordmark rises
out of wide tracking, with a splash text of its own beside it. The buttons,
version line and copyright are untouched. It follows the Theme page's **Animations**
switch: off draws the finished lockup without motion. The same sigil and wordmark head the dashboard.

### Share settings

The **Share settings** page (under Client in the sidebar) hands your settings to someone else, or takes theirs.

- **What to share:** pick the parts with the switches: **Modules**, **HUD**, **Theme**, **Client settings** and
  **Macros**.
- **Give:** **Copy to clipboard** puts them in one line of text to paste in a message. **Save to a file** writes them
  to `config/erebus/shared/`.
- **Take:** **Import from clipboard**, or **Import a file** (the newest 20 files in `config/erebus/shared/`).
- **Preview first:** importing shows what the share would change ("Modules: 4 modules set differently", "Theme:
  Abyss (edited)") and changes nothing until you press **Import**. Modules from a newer version are skipped and
  counted. Every value goes through the same checks as the config files.
- **Yours stay yours:** key binds (and other keys, like Crystal Aura's hold key or the minimap's zoom keys), which
  modules are on, friend and ignore lists, and the camera style are left out unless **Also include** switches them on.
  An import without them keeps your own.
- **Macros** from a share are added next to yours, turned off.
- **Backups:** before every import, all your settings are saved to `config/erebus/shared/` as **Backup before
  import**. Importing that file restores everything as it was, keys, on/off and macros included. The newest 10
  backups are kept.

### Terminal

The **Terminal** page (under Client in the sidebar) is a command line for looking inside the client and changing it by typing. Type
`help` for the list and `help <command>` for what one takes.

- **Typing:** the prompt has the keyboard as soon as the page opens. **Enter** runs the line, **Up** and **Down** go
  through what you typed before, and **Tab** completes command, module, setting and mode names (and lists the choices
  when there's more than one). **Page Up** / **Page Down** or the mouse wheel scroll, **End** jumps back to the newest
  lines, **Ctrl+L** clears the screen and **Ctrl+U** the line. **Escape** closes the menu. What's on the screen and
  the history stay while the menu is closed.
- **Names:** module and setting names can be typed with their spaces or without (`set auto totem mode smart`,
  `set autototem mode smart`), in any case. A typo gets a "did you mean".
- **Modules and settings:** `modules [combat | on | off | text]`, `toggle`, `enable`, `disable`, `info <module>`
  (description, state, key and every setting), `get`, `set`, `reset` and `bind`. `set` takes on/off (or toggle), a
  number, two numbers for a range (`set auto totem delay 80 200`), a mode's name, a color (`#7457F5`) or text; a number
  past a slider's ends is kept inside them, and it says so.
- **HUD, macros, config:** `hud [list | on | off | preset | reset]`, `macros [list | run | stop | vars]`,
  `config [save | load | folder]`, `notify <text>` (a test notification).
- **The game:** `player` (position, dimension, health, food, speed, held item, pops, effects), `inv` (hotbar,
  offhand, armor, totem and crystal counts), `near [radius]` (players by distance, health, held items, pops),
  `target` (what the crosshair is on), `server` (address, brand, players, ping) and `perf` (FPS, memory,
  entities, window).
- **Debugging:** `locks` shows which module has the hands (keys and mouse), the cursor in an inventory and your
  slot keys, and whether the camera is being turned; `log [lines]` shows Erebus's latest lines from the game log;
  `version`; `copy` puts the whole screen on the clipboard.
- **Looking inside a module:** `crystal` (or `ca`), `anchor` (`asa`, Safe Anchor), `anchoraura` (`aa`) and
  `mace`, or `debug <module>` for any of them, show what that module is doing right now: its state and what it's
  waiting for, its target, and the numbers it decides on (Crystal Aura: the spot and its damage, the opponent's hurt
  time and movement, how far the view is off, a break being held; the anchor modules: the sequence's stage, how many
  ticks the server has had the view, the delays in use; Auto Mace: your fall, the coming hit, the camera). Each takes:
  - `stats`: counters since you last cleared them. Crystal Aura counts clicks, blasts and the ones that did no damage
    (they landed in the opponent's hurt time), expected against actual damage, the **ticks between blasts that hurt**
    (10 is the soonest a full hit lands again, so this is how well it d-taps) and why spots were dropped. The anchor
    modules count anchors started and gone off, ticks per anchor, clicks per stage and the reasons a press was
    cancelled or couldn't start. Auto Mace counts swings, answered hits and their damage, dives and re-glides.
  - `rec` turns a recording on or off: while it's on, the module writes a line for each thing it decides or clicks,
    stamped with the tick. Close the terminal and play (modules wait while any menu is open), then `log [lines]`
    shows the newest lines with how many ticks ago each happened; a line repeated tick after tick is shown once
    with its count. Up to 400 lines are kept, in memory only, and none are recorded while it's off.
  - `clear` empties the counters and the recording.
- **Easter eggs:** there are a few. They aren't in `help`.
- **Read-only to the world:** commands read the game and change Erebus's own state. None of them sends anything to
  the server or acts in the world.

### Messages and notifications

Nothing goes to Minecraft's chat. Every message appears as a notification in the corner (the
Notifications HUD element), wrapped over a few lines and staying up longer the longer it is, and is
kept on the Messages page. The Notifications element has the toast duration, message width and how
many lines of a long message to show. **Also in chat** on the Client page puts messages in chat too,
only for you.

### Teams

Who counts as a teammate for every combat module's **Ignore teammates** (Silent Aura, Trigger Bot, Aim Assist, Hit
Flick, Backtrack), and who Auto P-Crit, Auto Mace, Crystal Aura and Anchor Aura never go for. Set on the Client page,
under Friends and teams:

- **Leather color** (on), checked first: a player wearing leather armor dyed a color you also wear, on any piece, is a
  teammate. When you both wear dyed leather the dye decides, so a different color is an opponent whatever their
  trims. Undyed leather is the default look and isn't a team mark.
- **Armor trims** (on), used when one of you wears no dyed leather: a player whose whole set (all four pieces) has
  the same trim pattern and trim material as your whole set is a teammate.
- **Scoreboard teams** (on): a player on your scoreboard team, on servers that use teams.

Trigger Bot's module list says which rule spared someone under your crosshair (for example `teammate (same leather
color)`).

### Friends

No module attacks a friend. The easiest place to add one is **Friends** in the [dropdown menu](#dropdown-menu), or the
**Friends** box on the Client page. The menu's panel shows every friend, whichever list they are on, and clicking one
removes them from all of them.

Several modules also have a **Friends** or **Ignore names** list on their page: Trigger Bot, Auto Clicker, Aim Assist,
Silent Aura, Hit Flick, Backtrack, Crystal Aura, Anchor Aura, Anti Crystal, Anti D-Tap and Player ESP. A name on any
of them is a friend in every module: no module attacks, aims at, crystals or backtracks them, Anti Crystal and Anti
D-Tap don't count them as a threat, and Player ESP shows them in its friend color. Auto Shield still blocks a friend's
mace dive: the list is about your hits, and theirs would smash you all the same. Before, each module read only its own
list, so a friend on Trigger Bot's list was still hit by Silent Aura and blown up by Crystal Aura.

### World tags

The labels floating in the world (Light Finder's lights, Activity Radar's spots, Storage ESP's bases,
Seed Cracker's structures, players, waypoints, logout spots, the combat modules' targets) all follow
the **World tags** settings on the Client page:

- **Tag size** (0.85x by default) and **Tag opacity**.
- **Shrink with distance**: far tags are drawn smaller, down to 60% at 160 blocks.
- **Fade near crosshair**: a tag right where you're looking fades, so it doesn't hide what you aim at.
- **Tag details**: the second part (distance, counts, how long ago) always, only for tags near the
  crosshair, or never.

Tags that would land on top of each other stack upwards instead, with a thin line down to the spot
each one marks.

Each module that draws tags also has its own **Tag size** (under Tags in its settings), on top of the
client-wide one, to make one module's tags smaller than the rest.

### HUD editor

Drag elements to move them. Positions snap to a 4px grid, to screen edges and to the horizontal
center; hold Alt to move freely. Arrow keys nudge the selected element (Shift for bigger steps).
Right-click or press Delete to hide an element. The toolbar gets out of the way while you drag;
press H to hide it entirely.

Every element can be resized, from 50% to 300%. Hover an element and drag one of the small squares on its
corners: the opposite corner stays put, and the size snaps to 5% steps (Alt for any size). Or scroll
over it, or press + and − with it selected, for 10% steps. Everything in it is scaled together (text,
items, the minimap), so it looks the same, only bigger or smaller. The size is the **Scale** setting
at the top of each element's settings on the HUD page, too. **Reset** in the editor puts every element
back to its default place and size; the HUD page's **Reset position** only moves one back.

Each element is stored relative to the nearest screen edge, so layouts keep their place when the
window size or GUI scale changes.

With **Keep HUD elements apart** (Client page), an element that would cover another
one, or the hotbar, hearts, food and armor bars, the potion icons or the chat box, slides out of the
way: away from its screen edge first, then sideways, and back when there's room again. On a small
screen with everything turned on it goes where it covers the least. Notifications are drawn on top
of everything on a solid background.

The HUD's cards and readouts share one look: a dark rounded card lit along its bottom edge in the
theme's accent, with a hairline border, small uppercase labels in wide tracking, the value at the
right and thin bars filled from accent to accent 2. The corner radius, colours and text all come from
the live theme, so the HUD follows the Theme page (Void's violet, Ember's orange, a palette of your
own) instead of carrying a set of its own. The minimap keeps its own frame and the notifications stay
solid so they cover what's behind them; the watermark and module list float without a card.

Built-in elements: Watermark, Module list (modules slide in and out as you toggle them, longest name on top; what a module shows next to its name never moves
its line, unless you turn on **Dynamic**, which orders by the whole line for an even edge),
Coordinates (with Nether/Overworld conversion and facing), Server info (FPS, ping, speed), Nearby
players, Supplies (totems, crystals, golden apples, obsidian, XP bottles; enchanted golden apples
can be turned on too), Armor, Inventory, Inputs, Minimap, Finder legend and Notifications (drawn over
the others), and:

| Element | What it shows |
| --- | --- |
| Compass | A heading tape across the top: directions and degrees sliding past as you turn, your waypoints and the bases and stashes found so far marked where they lie (with a name and distance when you face one, an arrow at the edge for those behind you). |
| Rotation | Exact yaw and pitch on a heading dial and pitch gauge, the nearest axis or diagonal and how far off it you are, green when you're on it and which way to turn: for lining up on a highway. |
| Hunger | Food and the hidden saturation as two labelled bars with their values (saturation in gold), and when it matters: no regen below 18 food, no sprinting at 6. |
| Effects | Potion effects with their level and time left, each with a bar running down; good ones first, harmful ones tinted, ones about to run out blink. |
| Target | The player you're fighting (looking at, last hit, or nearest in range): face, health with the part just lost draining away and absorption in gold, distance, totem pops, totem in hand, armor wear. |
| Speed graph | Your speed over the last few seconds as a filled graph, with now, average and peak, in blocks/s or km/h. |
| Bedwars | Every team in your BedWars match: players left, bed and how long its cover takes to break, nearest player, enemies at your bed and the next generator drops. Needs Bedwars Intel on and only shows in a match. |
| World info | Day and time, moon phase, biome, block and sky light at your feet (and whether monsters can spawn there, or will at night), chunk, your spot in it and region file. |
| Inventory | Your 27 storage slots as a 9×3 grid and the hotbar as a row under it, items left where they are in your inventory, counts in the corner, a wear bar under what's damaged, and the slot you're holding outlined. |
| Inputs | W, A, S and D as keycaps that light up while you hold them, and the left and right mouse buttons with your clicks per second. It reads the keyboard and mouse themselves, so a key a module presses never shows up as one of yours. |

Every element starts off; turn them on from the HUD page, or all at once with a layout preset (PvP has Target,
Effects, Hunger, Inventory and Inputs; Travel adds Compass, Rotation and Speed graph; Base adds
Compass and World info).

### Module sets

The **Module Sets** page under Client in the sidebar keeps named sets of modules, each for one purpose: a PvP
gamemode, building, travelling. Switching to a set turns its modules on and turns off the modules that only other
sets use. A module that no set lists is never touched, so a render or world module stays as you left it unless you
put it in a set. Modules that run once when turned on (Safe Anchor, Auto Pearl, Pearl Catch) can't be in a
set: turning them on is using them.

- **Default sets** for the common PvP gamemodes: Crystal, Sword, Axe, UHC, Pot, Neth Pot, SMP and Mace. Each lists
  the modules for that gamemode and the items its kit carries. They're ordinary sets: rename them, change their
  modules or items, or delete them. **Reset to default** puts a default set's modules and items back, and **Restore
  default sets** brings back any you deleted.

  | Set | Modules |
  | --- | --- |
  | Crystal | Crystal Aura, Anti Crystal, Auto Hit Crystal, Anchor Aura, Auto Totem, Anti D-Tap |
  | Sword | Auto P-Crit and the melee five: Trigger Bot, Aim Assist, W Tap, Velocity, Hit Select |
  | Axe | Shield Breaker and the melee five |
  | UHC | Shield Breaker, Auto P-Crit and the melee five |
  | Pot | Auto Pot and the melee five |
  | Neth Pot | Auto Pot, Auto Totem and the melee five |
  | SMP | Shield Breaker, Auto Shield, Auto Totem, Auto Pot and the melee five |
  | Mace | Auto Mace, Auto Stun Slam, Shield Nuker, Shield Breaker, Auto Shield, Wind Jump, Auto Totem, Aim Assist, Hit Select, Velocity |
  | 1.8 | Auto Clicker, Sprint Reset, Auto Block, Velocity, Auto Rod, Auto Heal, Aim Assist (for the 1.8 side; no kit picks it by itself) |
- **Your own sets.** **New set from modules on** starts one with the modules on right now (and the kit items those
  modules use); **New empty set** starts blank. Name a set in its **Name** field (up to 32 characters, each name
  used once), pick its modules with the switches under Modules, and **Duplicate** one to make a variant.
- **Switching.** Right-click a set in the list, or press **Switch to it**. **Cycle key** (unbound) switches to the
  next set in the list each press, from anywhere in the game; **Move up** and **Move down** set the order. Each set
  can also have its own **Key** that switches straight to it. A message says which set is on and how many modules it
  turned on and off.
- **Auto detect** (on) reads your inventory, hotbar, offhand and armour and switches to the set whose kit matches
  what you carry: end crystals and obsidian pick Crystal, a mace and wind charges pick Mace, splash healing potions
  pick Pot, and with totems, experience and netherite as well Neth Pot. Each set's **Kit for auto detect** switches
  list the items it is matched by: an item the set lists and you carry counts for it, one it lists that you don't
  carry, or one you carry that it doesn't list, counts against it, each by how much the item says about the
  gamemode (a crystal or a mace a lot, a golden apple little). A set with no items is never picked. Auto detect only
  acts when your kit changes, once the new kit has stayed the same for 2 seconds (a duel's kit handed out, or
  swapping items for another gamemode), so a set you pick yourself stays until then. "Your kit matches" on the page
  shows what it sees now. Turn it off and sets only change when you switch them.

Sets are saved to `config/erebus/sets.json`.

### Macro Editor

The **Macro Editor** page under Client in the sidebar lists your macros (each with its key, or "timer"/"event" for the
other triggers) and opens the editor that builds them, fullscreen over the game like the map does. A macro is a
trigger and the steps it runs. Every input step only presses the keys and clicks you would (see simulated input):
the game's own crosshair and hands decide what they hit, and nothing here builds an interaction or a packet.

**Triggers** (Runs when): **Its key**, **You hit something**, **You take damage**, **You pop a totem**,
**Someone else pops**, **You join a world** (also a dimension change), **A module turns on** / **turns off** (pick
the module), **Every few ticks** (1–200) and **Health drops below** (1–40, once per drop). A key trigger has
**Repeat while held**; the others have **Start over if it fires again** (otherwise a fire while it runs is ignored).
The editor warns when a macro's key is also a vanilla control (L opens advancements), since the key then does both.

A step is one of:

- **Attack**, **Use item**, **Jump** (held for one tick), **Sneak** (toggled), **Release** (lets go of sneak and
  jump) or **Hotbar slot** (1–9), pressed as its number key. While another module holds the hands (Crystal Aura
  placing, Trigger Bot clicking) an input step waits up to 10 ticks for them before it's skipped.
- **Wait**: 0–40 ticks plus a random extra of 0–40, either even or **Gaussian** (bell-shaped around the middle,
  sd = half the extra, the way human timing scatters), or any expression in ticks (up to 1200).
- **If**: runs its body when its conditions hold, then carries on after it.
- **Repeat**: runs its body a number of times (an expression, up to 10,000) or, with **While**, as long as its
  conditions hold.
- **Wait until**: waits until its conditions hold, giving up after a timeout (0–400 ticks; 0 waits forever).
- **Set variable**: gives a variable the value of an expression, like `hits + 1` or `gauss(4, 1)`.
- **Module**: turns a module on, off or the other way round. **Module setting**: sets one of a module's number
  or on/off settings to an expression (non-zero is on).
- **Run macro**: runs another macro's steps in place, then carries on (four deep; a macro that would end up
  running itself is refused).
- **Show message**: a toast under the macro's name; `{name}` puts a variable or game value in it. Two messages
  closer than 10 ticks are spaced out, never dropped.
- **Stop**: ends the macro.

**Conditions** are AND/OR trees of up to eight tests, three groups deep: **Player within reach**, **Player under
crosshair**, **Mob within reach**, **Your health below**, **Random chance**, **Module is on**, and **Compare
values**, which compares two expressions with `<`, `<=`, `>`, `>=`, `=` or `!=` and shows the live result.

**Expressions** are typed into a step's value fields and show their live value (or what's wrong) underneath. They
take numbers, `+ - * / % ^` with brackets, variables, game values, and the functions `gauss(mean, sd)`,
`rand(a, b)`, `randint(a, b)`, `chance(pct)` (1 or 0), `min`, `max`, `abs`, `round`, `floor`, `ceil`, `sqrt`,
`clamp(x, lo, hi)`, `on("Module")` and `setting("Module", "Setting")`. Game values: `health`, `absorption`,
`hunger`, `saturation`, `x`, `y`, `z`, `yaw`, `pitch`, `ping`, `tick`, `slot`, `charge`, `onground`, `sprinting`,
`sneaking`, `hurttime`, `armor`, `distance` (nearest player), `mobdistance`, `players`, `targethealth`,
`targetpops`, `pops`, `crystals`, `totems`, `obsidian`, `gapples`, `fps`. An expression never stops a macro: a typo,
an unknown name or a division by zero is 0.

**Variables** are shared by all macros (up to 64) and live until you leave the game; the editor's **Variables**
panel shows their current values and **Reset variables** clears them.

It runs one step a tick: an input is one press, a wait skips its ticks after its own tick, and an If or Repeat
decides and its body carries on from the next tick. A macro pauses while a screen is open (its keys would type
into it), stops when the world changes or you respawn, and turning it off (the list's right click or the editor's
On switch) also stops it and lets go of the keys it held, and only those. The page can run a macro once with
**Run now** (it closes the dashboard and starts once no screen is open).

The editor is a sandbox: the list on the left, the picked macro's steps in the middle, and everything about the
picked macro and step on the right. **Graph view** (top right) swaps the step list for a node graph: the trigger
at the top, each step a node wired to the next, an If's or Repeat's body branching off to the right (a Repeat
wires back to itself). Drag a step from the palette on the left onto a wire to add it, drag a node to move it
(into an If or Repeat too), or onto the bin to delete it; drag empty space, or use the wheel, to pan. **Duplicate**
copies the picked macro into a new one with no key.

**ELI5 mode** (the button at the top of the editor, or the switch on the Macro Editor page) turns the editor into a
bright block editor for beginners. The macro becomes a stack of colorful blocks that snap together like jigsaw
pieces, under a green **when** block that says what starts it ("when I press R", "when I get hurt"):

- Each step is a block in its family's color, worded in plain English with its values in white bubbles: **Do**
  (blue: "hit!", "use my item", "jump!", "hold slot 3"), **Control** (orange: "wait 4 ticks", "if player in 3
  blocks then", "repeat 5 times", "wait until", "stop this macro"), **Math** (red: "set x to 1"), **Mods** (purple:
  "flip Fullbright", "set Trigger Bot Miss chance to 5", "do macro") and **Talk** (pink: "say Hello!").
- An If or a Repeat is a C-shaped block that wraps the blocks it runs.
- Pick a family on the left strip, then drag a block into the stack: a grey shadow shows where it will snap.
  Drag a block in the stack to move it (along with whatever it wraps), and drop it back on the palette to throw it
  away. Click a block to change it on the right, or the green block for the macro's name, start and key.
- The right panel shows the clicked block's settings first, in plain words ("How long", "Mostly near the middle",
  "+ Test").
- On a window narrower than 600 GUI pixels, the macro list makes room for the blocks: a picker and a **+** button
  in the header choose and make macros.

The macros are the same ones either way, so you can switch back and forth at any time.

**Import / export** (under the list) copies the picked macro or all of them to the clipboard as text, saves the
picked one to `config/erebus/macros/`, and imports from the clipboard or from every file in that folder.
Imported macros come in turned off, renamed if the name is taken, with every value checked, so a shared macro
does nothing until you've looked at it and turned it on.

### Camera style

The **Camera style** section on the Client page can learn the shape of your own turns and give it to every module
that turns the camera with the mouse (Aim Assist adds its pull in the game's own mouse handler, not through it).

- **Record:** press **Start recording**, close the dashboard and turn the camera the way you normally do for a few
  seconds, then open the dashboard and press **Stop and build**. Three or more turns with at least two flicks are
  enough; a turn too small or too slow is left out, and looking through a spyglass is ignored.
- **What it learns:** how quickly a flick gets going, how far its path bows and where it
  turns hardest, how often and how far you overshoot, how long the correction takes, and how long you pause between
  turns. A profile is a handful of distributions, not a recording. The pause, pitch/yaw ratio, duration vs turn size
  and tracking noise are still measured but not applied: they would change a module's pacing, how straight its aim
  runs or add wobble.
- **What it changes:** every module's turn through the mouse now takes that shape. The top of the turn speed range you
  set for the module is never exceeded and the main exponential speed profile is unchanged apart from the hand layer
  below, which every turn gets; the style shapes the path between the two ends, so a module still turns no faster
  than you set it. What changes is the flick's easing, the bend's strength and where it turns hardest (starts and ends
  straight; the recorded strength is capped and its point is kept between 25% and 36%, with later recorded peaks using
  36%), whether it overshoots, and how fast the return from an overshoot runs when you correct faster than the
  module's own ease. A recorded correction never slows that return: the return from an overshoot keeps the module's
  own ease (or the record's, if faster) and skips the hand layer's braking draw. **Off** puts every module back on
  its own shape (the hand layer below still shapes every turn); **Delete recording** forgets the profile, removes
  `camera.json` and switches the style off.
- **Every turn has a hand behind it:** even with the style **Off**, each mouse-driven turn from rest eases in over 32
  to 55 ms instead of leaving on the first frame at full speed, has a drawn peak of 95 to 100% of the module's top
  speed (the waves, pulse and hesitation only lower the step, and the cap never lets it pass 100%), brakes with its
  ease drawn 94 to 106% of the module's own, and lets its pace vary with two slow waves (drawn 2.9 to 4.5% at 1.4 to
  3.6 Hz, and 1.5 to 2.5% at 4.5 to 9.0 Hz), a brief mid-turn hesitation (4 to 9% deep, spanning 12 to 30 ms either
  side of a center 45 to 220 ms into the turn), and a short per-frame pulse (5% of the pace, clipped at 10% of the
  pace, with its own time constant drawn from 14 to 28 ms). The speed layer stays light so the hand does not slow
  crystalling: at 60 fps a hand-shaped Crystal Aura or Anchor Sequence turn of 30° or more takes on average at most a
  quarter longer than the plain profile law. Sideways, the bow is 65 to 150% of the module's curve, comes back across
  the straight line with a late counter-bend of 30 to 58% of the bow peaking at 66 to 82% of the turn, wavers with a
  15 to 30% sway at 2.0 to 4.8 Hz plus a faster second harmonic of 30 to 55% of that sway at 1.5 to 2.3 times its
  frequency, and carries a short per-frame tremor (12% of the bow, clipped at 24% of the bow, with its own time
  constant drawn from 14 to 28 ms), so the path is an uneven S rather than one clean arc. A per-turn yaw/pitch
  asymmetry leans the two axes opposite ways by up to 8% each, then renormalises so the step length is unchanged. The
  sideways slope is clamped at 0.85 (about 40° off the line to the target); a zero curve stays exactly straight. No
  frame exceeds the module's top speed, and once stopped on target the camera holds still (Crystal Aura's keeps moving
  a little, see its own section). A turn's pace can dip under the module's floor for a moment, so a turn takes a frame
  or two longer when fast. In the unit tests a hand-shaped Crystal Aura or Anchor Sequence turn reaches 4° within two
  ticks of the plain profile law over 30 to 240 fps, and noisy Crystal Aura and Anti Fireball profile turns stay
  within two ticks at 30, 60, 144 and 240 fps.
- **Bend strength comes from the width of your arc.** It used to come from the single most sideways frame of each
  turn. That is mostly the hand shaking, so nearly every recording bent its turns at the cap and they wobbled. Styles
  you already recorded get this too; there is no need to record again.
- **Crystal Aura keeps its own ease** unless your hand is quicker. Its turns already start the way a hand does (see
  its section), and a slower ease on top made them crawl along at one flat speed.
- **Turns with a deadline keep their pace:** Block Clutch, Auto MLG, Anti Void, Anti Fireball and Hit Flick turn
  at the plain profile law from the first frame, without the slower start, the uneven pace and the hesitation, because
  the two ticks those can cost are all the time a catch has. They still bow. With a recorded style on they take its
  bow and a quicker ease, never a slower one or an overshoot. The look back after a catch has the hand's pace again.
  In the unit tests such a turn lands within the ticks Block Clutch plans for it at 60, 144 and 240 fps when it gets
  every frame of those ticks. In game the first tick can be a frame short, so at a low frame rate a tight first turn
  can still land a tick later.
- **Smooth against your mouse:** a module's turn adds its full step every frame whichever way you move the mouse, and
  your own movement is added on top. Pulling away from the target therefore still delays the turn, and as a turn slows
  down near its target, a steady pull away can keep it from landing. In Crystal Aura, Anchor Aura and Safe Anchor,
  **Pull** sets how much of your own movement counts meanwhile. Your movement for the frame is counted before the
  module's step and the remaining error is measured after it, so the two never overshoot each other. If your movement
  crosses the target in a frame, no synthetic counts are added that frame and banked fractions are dropped. Synthetic
  hand noise (the per-frame pulse, sway and tremor) calms while you are moving the mouse: fully at one mouse count per
  frame, fading over 0.15 s; the drawn bow, counter-bend and hesitation stay. Banked fractional counts are dropped when
  the remaining error changes direction on an axis, so
  the camera does not jump. A turn stopped and resumed within 180 ms and 20° of the same view keeps its hand
  instead of starting a new one, re-shaped to the new turn's curve and bow peak (so a straight return stays
  straight). On a local test server at Speed Max with the mouse moving, Crystal Aura made about 18 crystals a second on
  average, against about 12.5 in 0.9.64 and 17.5 in 0.9.63; with a still mouse about 20 in all three. The rest is
  checked by unit tests only.
  Crystal Aura's fixed bow is now 0.30 (was 0.18, and 0.05 before that); Anchor Aura and Safe Anchor's default Curve
  is still 0.18 instead of the old 0.08, and a config last saved by 0.9.64 or older with Curve on the old default (0.08,
  or the 0.1 it was rounded to) loads as 0.18, once: set to 0.08 or 0.1 after that, it stays.
- **What it keeps:** only your mouse movement. No names, chat, server address, coordinates or target are read. The
  profile is a few hundred bytes in `config/erebus/camera.json`, never leaves this computer, and is personal, so
  **Share settings** leaves it out. An older `camera.json` still loads, using defaults for fields it does not have.

## Modules

### Blatant modules

**Blatant** modules are open cheats for servers with no anticheat: they make no attempt to look like a normal player. The
Blatant page and panel open with a warning. Turning any Blatant module on first shows a warning that names it and
asks you to confirm; **Cancel** or Escape turns nothing on. After you confirm, the section is armed for the server you
are in, and entering a new server turns every Blatant module off again and asks before the next one turns on. Blatant
modules are never saved as on, are kept out of module sets, and a config never turns them on.

| Module | What it does |
| --- | --- |
| HardLock | Locks your aim onto an opponent and keeps it there. Your own mouse movement is ignored while a target is in range, so it also works without touching the mouse. |
| Flight | Flies freely at the horizontal and vertical speeds you set. Hold jump to rise, sneak to go down, release both to hover. Landing never hurts, with NoFall or without. Servers with `allow-flight` off kick you after a few seconds in the air. |
| NoFall | Stops fall damage. Your movement packets say you are on the ground while you fall, so fall crits and mace smashes do not land while it is on. |
| Speed | Moves at the speed you set while you hold a movement key. |
| HighJump | Jumps higher, by the jump power multiplier you set: 1.5x takes you 2.6 blocks up, 2x 4.3 and 4x 14.8. |

| Module | Category | What it does |
| --- | --- | --- |
| Map | World | Maps everywhere you go and marks structures, bases and stashes for you. Press M to open it, or add the Minimap from the HUD page. |
| Seed Cracker | World | Works out the seed of the world from the structures you find. Works on Spigot and Paper servers too, even with custom structure salts. |
| Storage ESP | Basefinding | Shows storage, villagers, item frames and other signs of a base through walls, and alerts you when it looks like you found a base or a stash. |
| Player Blocks | Basefinding | Highlights blocks that never generate naturally, so anything it shows was placed by a player. |
| Light Finder | Basefinding | Finds torches, lamps and lit areas left behind by players while ignoring natural light. Great for spotting hidden bases underground. |
| Activity Radar | Basefinding | Shows you what's going on around you through walls, like running machines, opening chests and blocks being broken or placed. Also points you towards withers, dragon deaths and End portals anywhere in the dimension. |
| Old Chunks | Basefinding | Marks chunks that were generated in older versions of the game. Follow them to find old travel routes and bases. |
| Freecam | Render | Lets you fly your camera around while your player stays where it is. |
| Fullbright | Render | Lights up caves, nights and the Nether so you can always see. |
| Cape | Render | Gives you an Erebus cape with the Erebus logo, in the colors of your theme. Only you see it. |
| Logout Spots | Render | Shows you where players logged out, how much health they had and how long ago it was. |
| Player ESP | Render | Shows other players through walls, with name tags for their health, armor, ping and more. |
| Trajectories | Render | Shows where your arrow, pearl, potion or any other projectile is going to land. |
| X-Ray | Render | Hides everything except ores, storage and the blocks you choose. Can also dim ores that are probably fake on servers with anti-xray. |
| Auto Sprint | Movement | Sprints for you, so you never have to hold the key. |
| Elytra Fly | Movement | Flies your elytra for you to a goal, along a path or over an area you marked on the map (M). Uses the fireworks in your hotbar. |
| Auto MLG | Movement | Saves you from fall damage with whatever is in your hotbar, like a water bucket, slime block, hay bale, wind charge or ender pearl. |
| Anti Void | Movement | Pearls you back to safety when you're falling into the void and Block Clutch can't save you. |
| Anti Web | Movement | Gets you out of cobwebs by washing them away with a water bucket, or by pearling out when water isn't an option. |
| Scaffold | Movement | Ninja bridges for you while you walk backwards. It sneaks at the edge and places the blocks without slowing you down. |
| Block Clutch | Movement | Saves you by placing blocks under you when you get knocked off a bridge or jump into the void. |
| Auto Burrow | Player | Boxes you in with your strongest blocks while you break through a big bed defense, so nobody can hit you from behind. |
| Auto Drain | Player | Scoops up lava and water that appears near you, like a bucket someone empties on you, with an empty bucket from your hotbar. |
| Anti Fire | Player | Puts you out with a water bucket when you are on fire, and turns your opponent's lava near you to obsidian. Scoops the water back before it can flow. |
| Auto Tool | Player | Switches to the best tool in your hotbar when you start mining a block, after a random delay you set. |
| Inventory Manager | Player | Saves layouts of your inventory and arranges it like one when you press its key. |
| Fast Place | Player | Places blocks faster while you hold right click, either with no delay at all or by clicking at a speed you set. |
| Auto Mend | Player | Throws XP bottles to repair your gear, and can stop before it wastes any. |
| Auto Totem | Combat | Keeps a totem in your offhand. Smart mode only swaps one in when your offhand is empty or you're in danger. |
| Anti D-Tap | Combat | Switches to a totem in your hotbar when a crystal is about to hurt you, which helps you survive double taps. Restocks the slot when you aren't attacking. |
| Auto Pot | Combat | Throws splash potions at your feet to heal you and keep your buffs up. Can also refill your hotbar from your inventory. |
| CPvP Tweaks | Combat | Extra helpers for crystal PvP. Auto Regear drops a regear shulker when you're low on supplies, and Turtle Master throws a Turtle Master potion when you're low on totems. |
| Safe Anchor | Combat | Places, charges, shields and blows up a respawn anchor with a single key press. Hold the key to spam anchors without a shield, but be careful, as those can kill you. |
| Crystal Aura | Combat | Places and blows up end crystals near your opponents, timed for the moment they can take damage again. |
| Anti Crystal | Combat | Protects you from enemy crystals by placing obsidian in the way, or by raising your shield when blocks aren't enough. |
| Anti Fireball | Combat | Hits fireballs back at whoever threw them before they reach you. |
| Aim Assist | Combat | Helps you aim at nearby opponents without taking over your mouse. |
| Auto Pearl | Combat | Pearls to your opponent the fastest way there is, around walls. With a mace, it lands on them and smashes them on the way down. |
| Pearl Catch | Combat | Throws a pearl straight up and hits it with a wind charge, so you teleport up almost instantly. Won't throw under a roof. |
| Auto Hit Crystal | Combat | Hits your opponent after you pearl to them, then follows up with a hit crystal. Works even with Crystal Aura off. |
| Auto Web | Combat | Webs your opponent with a cobweb when it is likely to catch them: as they rush you, as you run from them low, under your mace smash. |
| Auto Lava | Combat | Pours lava on your opponent when it is likely to land on them, like while they are stuck in a web, and scoops it back up. |
| Auto P-Crit | Combat | Lands a crit on your way down after an opponent knocks you into the air. You still have to aim. |
| Auto Mace | Combat | Smashes your target with a mace at the end of a fall. Handles the aim, the mace swap and elytra dives for you. |
| Auto Stun Slam | Combat | Breaks your opponent's shield with an axe and smashes them with a mace right after while you fall. You aim, it handles the swaps and clicks. |
| Shield Nuker | Combat | Breaks your opponent's raised shield with bursts of mace smashes while you fall onto it, sharing the falls with Auto Stun Slam. |
| Attribute Swap | Combat | While you hold the key, your next hit uses another item from your hotbar and then swaps back. Dash with a Lunge spear, get through armor with a Breach mace, or pick any slot. |
| Spear Swap | Combat | Gives you extra reach by using a spear from your hotbar for hits your weapon can't reach. You keep your weapon's damage and enchantments. |
| Wind Jump | Combat | Jumps right before your wind charge goes off, which launches you much higher. Throw it at your feet while you're on the ground. |
| Trigger Bot | Combat | Attacks for you whenever your crosshair is on an opponent. |
| W Tap | Combat | Resets your sprint after a hit, so your next one deals more knockback. |
| Shield Breaker | Combat | Disables your opponent's shield with an axe from your hotbar, then swaps back. |
| Auto Shield | Combat | Raises your shield when someone is about to mace you or dive at you with an elytra, and turns you to face them. |
| Hit Select | Combat | Holds back clicks that wouldn't do anything, so you only hit when it counts. Can also let your opponent hit first. |
| Block Hit | Combat | Hidden until unlocked with the owner's passphrase (see [Unlocking](#backtrack)). Blocks around your hits, with your sword on 1.8 and with your shield on 1.21. |
| Bedwars Intel | Other | Keeps track of every team in your BedWars game and shows you their players, beds, how dangerous they are and what to do next, all on one screen. |
| Greyscale | Other | Makes your whole screen black and white. |
| Bed ESP | Render | Shows beds through walls in their team's color. With Bedwars Intel on, you can also see how many layers of defense they have. |
| Backtrack | Combat | Hidden until unlocked with the owner's passphrase (see [Unlocking](#backtrack)). Lets you hit players where they were a moment ago by delaying their movement on your screen. |
| FakeLag | Combat | Hidden until unlocked with the owner's passphrase (see [Unlocking](#backtrack)). Delays your packets so you appear further back on your opponent's screen, giving you the first hit. |
| KnockbackDelay | Combat | Hidden until unlocked with the owner's passphrase (see [Unlocking](#backtrack)). Freezes your opponent on your screen after you hit them, giving you time to crit them out while your hits still land on where they really are. Can also delay your own knockback. |
| Hit Flick | Combat | Hidden until unlocked with the owner's passphrase (see [Unlocking](#backtrack)). Flicks your aim as you hit to change the direction your opponent gets knocked in. |
| Blink | Combat | Hidden until unlocked with the owner's passphrase (see [Unlocking](#backtrack)). Holds back your packets while it's on, so you stand still for everyone else and then teleport to where you really are. |
| Silent Aura | Combat | Attacks opponents all around you without moving your screen. Think of it as Aim Assist, Trigger Bot and Auto Clicker in one. |
| Auto Clicker | Combat | Clicks for you while you hold left click. |
| Auto Clicker (1.8) | Combat | 1.8 side, where it is listed as plain Auto Clicker. Clicks for you in 1.8 fights, with every hit timed for the moment your opponent can be hurt again. Works best together with Sprint Reset. |
| Sprint Reset | Combat | 1.8 side. Resets your sprint after your hits by tapping W, S or sneak, so you deal more knockback and keep your opponent at the edge of your reach. |
| Auto Block | Combat | 1.8 side. Blocks with your sword between your hits. Only works on servers that allow sword blocking, and slows you down while you block. |
| Velocity | Combat | Reduces the knockback you take when you get hit. Jumps as the hit lands, which works while you sprint at your opponent. A second mode, Packet, takes it off the knockback itself, which anticheats can notice. |
| Auto Rod | Combat | 1.8 side. Throws a rod, snowball or egg at opponents just out of reach to start or extend a combo, then goes back to your sword. You still have to aim. |
| Auto Heal | Combat | 1.8 side. Heals you with golden heads, golden apples and potions when there's a gap in the fight. Attacking or switching slots cancels it. |
| Anchor Aura | Combat | Places, charges and blows up respawn anchors on nearby opponents while shielding you from the blast. |
| HardLock | Blatant | Locks your aim onto an opponent and holds it there, ignoring your mouse while a target is in range. Works without touching the mouse. |
| Flight | Blatant | Flies freely at the horizontal and vertical speeds you set. Needs a server that allows flying (`allow-flight` on). |
| NoFall | Blatant | Stops fall damage by telling the server you are on the ground while you fall. |
| Speed | Blatant | Moves at the speed you set while you hold a movement key. |
| HighJump | Blatant | Jumps higher, by the multiplier you set. |

Some modules were renamed in 0.9.66: Auto Clutch is Auto MLG, Auto Bridge is Scaffold, Stash ESP is Storage ESP
and Fireball Deflect is Anti Fireball. In that version only, Attribute Swap was called Lunge Swap and Anti D-Tap was
called Auto Double Hand. Saved settings, keybinds, module sets, macros and shared settings follow, and the old names still work in the
search box and the terminal.

Map, Storage ESP, Player Blocks, Old Chunks and Logout Spots are ported from Nyx and adapted to
26.4. Compared with Nyx: the minimap is a HUD element you can place anywhere, there are personal
waypoints (on the maps and in the world), finds are listed in the map's sidebar where you can
highlight any of them in the world, world labels are drawn as crisp HUD text, and Storage ESP's
"Silent Mode" confidence scoring became a plain "Dim lone blocks" option. Nyx's team map sharing,
navigator integration and editable block lists were not ported.

### Timing jitter

**Timing jitter** (Client page, under Timing, recommended) slightly randomizes every timing the modules and macros
use, below the game's 50 ms tick, with Gaussian noise. **Jitter spread** (1 to 20 ms, default 10) is the noise's
standard deviation. The noise is cut off at 2.5 standard deviations, so a time never moves by more than one tick.

- **Tick delays** (delays, reactions, settle times, swap-backs, crit waits, macro waits): the delay is taken as a moment
  in milliseconds, the noise is added, and the tick that moment falls in is used. That tick is rounded up or down at
  random in proportion to the remainder, which is where a press made partway through a tick is picked up. With the
  default spread a 3-tick delay is still 3 most of the time and 2 or 4 about one time in six, and its average stays at 3.
  A wait checked every tick (a settle, a swap delay, a hold cap) is rolled once per event and held, so the noise
  doesn't average itself away. Two cases are left alone: a delay set to **0** stays in the same tick, which keeps
  same-tick actions such as Crystal Aura's double pop intact, and a delay of one tick or more never drops to 0.
- **Millisecond times** (reaction ranges, pauses, Auto Clicker and Auto Mend gaps, W Tap's tap): the noise is added
  to the time drawn, under each module's own jitter where it has one.
- **Inventory input** (Auto Totem, Anti D-Tap, Auto Pot, CPvP Tweaks and Inventory Manager): a key press or cursor move in an open
  inventory reaches the server the moment it happens rather than at a tick. Here it is held back by a small Gaussian
  amount, at most 40 ms, and sent from the next frame that reaches that moment, so it lands between ticks. A tick's
  input always goes out in order and before the next tick. Closing the inventory first sends whatever is still waiting.

The camera's turns keep their timing: they already run frame by frame at the module's turn speed, and Camera style
and the hand-shaped bow change their path without lowering a speed limit; simulations show the same or fewer frames
to arrive. Give-up timeouts, search intervals and planning limits (Max flight, Reach wait) are left alone too: they
decide when a module stops trying, not when it acts.

### Performance

The world scanners (X-Ray, Player Blocks, Storage ESP, Light Finder) keep going over the chunks around you so they
notice changes, but they only read a chunk's blocks again when something in it (or, for the ones that look over the
border, around it) changed since they last did: its blocks, its light, or it loading again. Every block change the
client makes and every bit of light it applies stamps the chunk. A change of their settings or dimension rescans
everything. In a test standing in loaded terrain with view distance 8, the four took about 3.9 ms of every tick
before and about 0.7 ms after, with the same finds, and placed or removed blocks still showed up within a few seconds.

The game builds and draws every world outline it is given, even behind you. X-Ray, Storage ESP, Player Blocks, Light
Finder, Old Chunks and Activity Radar now leave out the boxes outside your view (Max shapes still counts the nearest
ones, so turning doesn't change which are shown), which cut the game's own outline work by about 40% in the same
test. The HUD's module list is rebuilt once a tick instead of every frame.

## Combat modules and simulated input

Safe Anchor, Anchor Aura, Crystal Aura, Anti Crystal, Auto Pearl, Pearl Catch, Auto Hit Crystal, Auto Pot, CPvP Tweaks,
Anti D-Tap, Aim Assist, Trigger Bot, Auto P-Crit, Auto Mace, Auto Stun Slam, Auto Shield, Attribute Swap,
Spear Swap, Wind Jump, W Tap, Auto Clicker, Hit Select, Block Hit, Hit Flick, Silent Aura, Auto Sprint, Auto MLG, Block
Clutch and Scaffold never build interactions or packets themselves. Almost everything they do is simulated input that
the game then handles exactly like a player's:

- the hotbar slot is picked by pressing its number key (`input/InputSim`); Spear Swap alone also turns the selection
  to the spear the way the scroll wheel does, at once, so the spear is in hand for the game's crosshair pick that
  comes before the number keys,
- the camera turns through synthetic mouse movement fed into Minecraft's own mouse handling, so
  the turn goes through your sensitivity, comes in whole mouse steps and respects inverted mouse
  settings (`input/MouseSim`, `mixin/MouseHandlerMixin`). A module asks for its turn again every tick; once it stops
  asking (another module took the hands), the turn ends within 0.2 seconds, or 0.5 if it wasn't holding your mouse,
- no module keeps your camera for long: if one holds your mouse off through 2 seconds of you moving it, the camera
  goes back to you, modules leave it alone for 1.5 seconds, and a message and `latest.log` name the module
- crouching is the sneak key held down,
- every click is the use key (or, to break a crystal or take a hit, the attack key), so the game sends its own
  packet for whatever its own crosshair hits,
- W Tap holds and releases the forward key, then holds the sprint key for a moment after the tap, which the game's
  own movement handling turns into a sprint reset (with its own checks for starting a sprint).

Every turn is shown on your screen, with one exception you choose: **Keep view** in Pearl Catch, Block Clutch
and Crystal Aura (off by default) keeps your screen on your own view while your player turns for the throws, the
blocks or the crystal spots (`input/HeldView`, `mixin/HeldViewCameraMixin`). The turn itself is the same simulated
mouse movement, and the server sees the same packets; only your screen doesn't show it. While the view is held your
movement keys are translated so you still walk where the screen looks: the game reads, and sends, the one of the eight
key combinations that walks your player closest to the way you mean (`input/HeldViewKeys`,
`mixin/HeldViewKeysMixin`). The move itself stays your player's, turned by the rotation the server is sent, so an
anticheat that replays your movement (Grim and the like) sees ordinary keys that match it. The walk is within 22.5°
of the way you mean, exact at multiples of 45°; a translation without a forward key walks instead of sprinting. When the module lets go, your player turns back onto your view at a base
pace picked at random for each hold, plus your own mouse movement, so it keeps up with your hand and cannot pass
your view (`input/HeldViewSync`). With **Keep view** off, nothing holds your screen. Safe Anchor's **Finish every
anchor** (off by default) uses the same held view for the anchors a held key would leave behind. Silent Aura uses the same held
view for its silent aim: your camera stays on your own view while the simulated turn is sent to the server, and a Hit
Flick that starts while the view is held stays hidden too.

Block Hit's Lag, FakeLag and Blink hold or delay the connection's own outgoing game packets through `input/PacketGate` and
`mixin/ConnectionSendMixin`. A hold has a scope: Blink's All and Block Hit's Lag hold every delayable play packet but
keepalive replies, and Blink's Movement Only holds only position packets. FakeLag delays play packets and latency replies
in one ordered stream and releases each at its exact due time.
Each hold has a deadline and queued packets keep their order. Hit Flick never holds packets; its order comes from when
the return turn starts. Block Hit, Hit Flick, FakeLag, KnockbackDelay, Blink and Backtrack are hidden until unlocked with
the owner's passphrase (`terminal/UnlockKey`).

Backtrack holds the incoming position updates (the target's movement packets that carry a position) about one target
and replays the game's own original packets through `ClientPacketListener` on the client thread
(`mixin/BacktrackPacketsMixin`). It never builds or changes a packet, and every other incoming packet passes straight
through. KnockbackDelay and Blink's Bi-directional mode hold incoming tasks through `input/InboundGate`
(`mixin/InboundPacketTaskMixin`): one ordered queue shared by both, replayed through the game's own task handler, so
neither can put a packet ahead of an older one.

The anchor and crystal modules turn the camera, so before clicking they predict the crosshair with
the same raycast the game uses (`input/Crosshair`) and pick a point on the block face that the
crosshair can actually reach, so a snow layer, plant, berry bush, item frame or crystal in the way is
aimed around instead of being clicked by mistake. The anchor modules only click once the server has
had views with the crosshair on the target for their settle time. They read that from the views of the
last few ticks (`input/ViewHistory`), not from when the target was chosen, so a camera that hasn't
moved clicks straight away even when the target is new (charging the anchor it placed a tick ago), and
moving the mouse while it is still on the target doesn't start it over. After a shield click the turn
back to the anchor starts at once, since the click has already gone out with the view it was made from;
Crystal Aura clicks as soon as the crosshair is on the target (its Settle time is 0 by
default; the game and the server both use the rotation of the tick the click is made in). Blocks whose
right-click does something else (containers, doors, crafting stations, berry bushes, cake, beds...)
are never used as a support to place against.

Aim Assist never clicks at all, and Trigger Bot, Auto P-Crit and Auto Clicker never turn the camera:
every tick Trigger Bot asks the game for that same raycast on the view it already has
(`LocalPlayer.raycastHitResult`, what the attack step will see when the click lands) and only presses attack; Auto P
Crit asks the game's crosshair (`input/Crosshair`) whether a player is under it. Trigger Bot never
picks a block face. While another module's turn is still moving the crosshair it stands down and clicks once the turn has
landed, because a click made mid-turn would go where the crosshair was a frame ago.

Both share one sequence (`module/combat/AnchorSequence`): place, charge, shield, detonate, check it
went off. Every part of it can be tuned:

| Group | Settings |
| --- | --- |
| Timing | Start delay; delays after placing, charging and shielding; delay when no shield is placed; swap delay (or click in the same tick as the slot switch); settle time before a click; crouch and stand delays; random extra ticks with a uniform or Gaussian spread and a chance that a delay skips the roll; detonate retry; charge and detonate attempts; timeout. Delays default to 0, each delay is exactly as many ticks as set (a charge is checked on the next tick, and a crouch or stand delay of 1 is one tick), and the sequence ends the moment the anchor is gone, checked every tick. |
| Camera | One turn-speed range (the camera starts at the high end and eases down to the low end), easing, how much the path curves, overshoot chance and amount, aim point on a face (nearest, center or random) and edge margin, **Pull** (70%; 0–100%: how much of your own mouse movement is held back while the camera turns to a step; it does not change turn speed, and between turns all of your movement counts), looking back afterwards with its own delay and speed. |
| Shield | Always, only when the blast would reach you (with a damage threshold), or never; shield block (glowstone, obsidian, or any full block in your hotbar); crouch-placing against the anchor; how far to search for a shield spot; retries; whether to detonate when the shield never went down. |
| Items | Detonate with an empty slot, a safe item or a fixed slot; swap back to your slot, or to your pearl (**Switch back to pearl**), which is used once the opponent has ended up further than **Pearl back beyond** (5 blocks, measured across the ground) from where the blast found them and from you; while they're closer than that, your own slot is used instead. |
| Safety | Anti suicide with a health margin (checked with an explosion damage estimate right before detonating); wait or cancel while you're eating or blocking; only start on the ground; warnings. **Protect friends** and **Protect loot** (both off) work as they do in Crystal Aura, with 10 blocks around the loot instead of 12 and no check for a friend's fall into the void, and also stop a held key's spam. An anchor or shield is never placed into anything that would stop the block going there, by the game's own rule: players and mobs (a dying one too), end crystals, boats, minecarts, primed TNT and falling blocks. With glowstone in your offhand a detonate click charges the anchor instead (the game passes the click to the offhand), so it clicks on until the anchor is full and goes off, without counting those clicks as failed detonations. |
| Render | Outline the anchor and shield spots while it runs, with their colors. |

Safe Anchor adds using an anchor you're looking at, and two ways to use a held key:
- **Spam while held** (on): keep the key down and it places and blows up anchors where you
  look, back to back, with **Repeat delay** between them, until you let go. None of them gets a shield,
  the first one included, and **Anti suicide is ignored**, so the blasts can kill you. Safe Anchor itself
  never moves your camera then: each click goes out as soon as your own crosshair is on the spot
  (**Settle time** isn't waited for), the next anchor goes where you look at that moment, and there is no
  look back. A turn another module had running stops, and Crystal Aura and Anchor Aura stay out of the way
  until you let go. Between two anchors (**Repeat delay**) another module that aims, such as Auto
  Shield, Anti Crystal or Silent Aura, may still turn the camera if it is on.
  A crystal Crystal Aura still had in progress is broken first if your crosshair is on it. One it can't
  break (Weakness), or anyone else's, is in the way until it's gone or you look elsewhere. Look away from an anchor before it has gone
  off and it is left standing after 3 ticks, unless **Finish every anchor** is on; look back at it and it is used
  (**Use existing**).
  An anchor that's already down when you let go is still detonated if your crosshair is on it. A
  failure (looking at the sky, knocked into the air) is retried, and its warning is shown once per
  press. Running out of anchors or glowstone ends the spam.
- **Finish every anchor** (off): the blasts dig the floor away under you, and as you drop your crosshair slides off the
  anchor you just placed, so it was left behind, often already charged. With this on, your player turns to that anchor,
  charges it if it still needs it, sets it off and turns back, while your screen stays where you look (the same held view
  as **Keep view**, so others still see the turn). It only turns for an anchor that is already down, in reach and in
  view, for 20 ticks at most, and waits until the server has seen the view before it clicks. The next anchor still goes
  where you look. Riding or gliding, it leaves the anchor as before. In a test on dirt with the player running about
  and moving the mouse, 18 presses of 5 seconds left 12 charged and 19 empty anchors behind without it and none with
  it, and set off 221 anchors instead of 189. Grim (2.3.75) didn't flag it on a local server.
- **Held after** (200 ms): how long the key must be down to count as held. A tap and a hold look the same
  at first, so the first anchor is placed and charged at once and then waits, with your camera left
  alone, until you let go (a tap: it gets its shield) or the time is up (a hold: it goes off). Lower
  starts the spam sooner, but a slow tap then loses its shield. A lag spike doesn't turn a tap into a hold.
- **Repeat while held** (when Spam while held is off): runs safe, shielded and checked sequences back
  to back while the key is down, and stops where it is when you let go.
- **Yield to mouse** (on): flicking the mouse away from the anchor (net, over 150 ms, more than **Yield
  above**, 20°) gives the spot up there and then, and the look back is skipped for that run, so the
  camera stays where you flicked it instead of being dragged back to where you started. Turning towards
  the anchor doesn't count. In the spam of a held key this isn't needed: it always goes where you look.

While you move, a block can slip out from under the crosshair as fast as the camera reaches it:
strafing circles you around an anchor at your feet. A target that slips away is re-aimed at the
middle of its face, which outlasts a tick of movement, rather than at the edge nearest your view.
A target that the crosshair still never reaches after 10 tries in a row is given up: the shield tries
its next spot, and the other steps cancel. Your camera is let go then, not held until the 4-second
timeout.

An anchor above your feet is detonated without a shield, however far to the side: the
shield search is skipped for it. A shield is also never placed where it would sit in the only view
of the anchor: with the block in place the charged anchor has to still be clickable, so the
sequence doesn't shield itself out of the detonation.

**Anchor Aura picks its own spots.** It rates every spot for the moment the anchor could go off, not for
where your opponent stands now: how they are moving, your ping, the turn to the spot and the clicks
still to come all count.
- **Quicker is better.** Of two spots that hurt about the same, it takes the one that is ready
  sooner: a short turn, or an anchor that already stands there.
- **It keeps them close.** A blast throws both of you. Spots that would throw your opponent out of reach
  count for less, and one on their far side throws them at you.
- **It looks again before every click.** If your opponent walks into the spot or away from it, the
  sequence moves to a better one instead of cancelling. If there is none, it stops before spending
  the anchor or the glowstone.
- **It times the blast.** Someone who was just hurt takes only the extra damage from a second hit for
  half a second. A charged anchor waits that out with your crosshair on it, waits for
  someone still walking into it, and goes off early if they're about to leave. A weak blast is still
  taken over a wasted anchor; one that would do nothing is left for a better moment. **Hold
  detonation** (10 ticks) is the longest it waits; 0 blows it up right away.
- **It thinks about the shield.** Spots are compared with the shield counted in, and a shield block
  that would cover your opponent too is used only when nothing else works.
- **It knows what won't hurt.** An opponent facing the anchor with a raised shield takes nothing, so
  it looks for a spot behind them. With **Anti suicide** on, it also leaves out blasts that would throw
  you into the void.

It has settings for target range, place range, target priority (closest, lowest health, most
damage), ignoring unarmored players or names, min damage, max self damage, how much self damage
counts against a spot, a lethal override that will take a kill even when it costs more than Max self
damage (Anti suicide still applies), a lower min damage against low-health opponents, using an
anchor that is already standing (one a cancelled or handed-back sequence left behind, charged or
not, or one of theirs) instead of leaving it there for the opponent and spending a new one, re-arm
delay and randomness, per-spot cooldown, search interval, an optional key to hold for it to run, and
a chance to take a nearly-as-good spot so cycles don't all look the same. It stands down when you
switch to a sword, axe, spear, trident or mace yourself and stays out of the way until you hit
someone with it (**Wait for your hit**, on by default), and it yields the hands while Safe Anchor is
working from a held key (**Spam while held** or the safe repeat) or still turning back from one. A
spot that failed is skipped for a moment and the next one tried at once, instead of sitting out the
old re-arm pause. "Target mobs" lets you try settings out on a dummy. Like Crystal Aura it sticks to
one spot (see below), and it swaps back and looks back only once no new anchor has followed for a
moment, not after every anchor.

**Trying them in singleplayer.** Crystal Aura and Anchor Aura only go for other players unless
"Target mobs" is on, and a singleplayer world has none, so turn it on and use a hostile mob as a
dummy. For Crystal Aura's hit flow use a zombie with its AI on and its movement speed set to 0
(`/attribute ... minecraft:movement_speed base set 0`): a mob with no AI never takes knockback, so it
can't be knocked up. Auto Hit Crystal has **Target mobs** too, so a pearl that lands by a zombie runs
the same hit and crystal there. Turning either on in singleplayer without it says so in a message, and
the module list shows why either is idle ("no players: turn on Target mobs", "no crystals", "no
glowstone in your hotbar", "every good spot would hurt you too much"...).

The three share the camera, hotbar and keys through one lock (`input/InputLock`): only one of them
clicks at a time, the automatic ones wait for each other, and pressing Safe Anchor's key takes
over from whatever is running. Trigger Bot, Auto P-Crit and Auto Clicker only click while that lock is free, and
Auto Clicker stands down while Trigger Bot has a target (with its Pause for Trigger Bot on). Block Hit takes the lock only while its 1.21 shield is up, so click modules
wait for it to come down; Silent Aura claims the lock only for the tick it queues a click, and keeps aiming through a
Block Hit shield; Hit Flick takes the lock for its flick and click and hands Silent Aura back afterwards. W Tap doesn't need the lock: it only lifts and presses the forward key
and holds the sprint key after the tap.

### Crystal Aura

Places end crystals next to opponents and breaks them, on simulated input only: number keys for the
hotbar, synthetic mouse movement for the camera, the use key to place and the attack key to break.
Every click is made only while the game's own crosshair is on the block or crystal it is for (never on
nothing, never on anything else), and never more than one use or attack in a tick.

**One spot, any working view.** It works one spot at a time: an obsidian or bedrock base next to the opponent. A
solved view aims a hair above the base's top face: while the base is still air the ray lands on the block underneath
(the click places obsidian), once the block is there it lands on the block (the click places a crystal), and with a
crystal standing there the crystal takes the ray first (the click breaks it). The camera is not locked to that one
point: any view whose crosshair makes the next click works — any point on the face the obsidian goes on, any face of a
replaceable base cell, or another solid face that opens into the same base cell; any face of the base for a crystal;
or anywhere on the crystal to break it. Any working view clicks at once, including when your own mouse brought it
there or a turn is still on its way: the click is never held back for the camera. Once the crosshair can act, the aura
adopts that view and counts it for the settle time instead of pulling back to the solved point. A turn still on its
way only stops on a view that also makes the next click of the spot's cycle (a base's top face for a crystal, or the
crystal with the base behind it for a break): from any other working view the click goes out, and the turn keeps
moving to the solved cycle view while the crystal answer is in flight, so repeated crystals do not turn between the
crystal box and the base every time. So place → break → place can go on from one view with no turning, or from
wherever the camera already works. A crystal on the spot is never walked away from: if the spot has to be given up
while one of ours stands there (or a place or break is still on its way), that crystal is broken first.

**One movement, not steps.** The camera doesn't turn, stop, click and start again. It keeps the speed it has from one
turn to the next, so a turn bends out of the last one instead of starting from rest, and it clicks while it's still
moving. On a spot it never quite stops: it drifts a few degrees inside the area that makes the next click, goes along
as the block moves past you, and leaves your own mouse alone while you move it. It turns to a point a bit inside the
block instead of its nearest edge. Obsidian goes down as the crosshair passes over it, on the way to where the
crystal goes. A turn from rest speeds up evenly and is fastest near its middle, like a hand, instead of leaving at
nearly full speed; a turn of a few degrees isn't slowed by it. While a crystal waits for the end of their hurt time, the turn to it takes its time too, and when a
spot ends the next one is looked for in the same tick. The movement is modeled on a recording of a player
crystalling by hand (`input/HandGlide`).

**Hit-crystalling (After a hit).** For a moment after you hit someone with a weapon
(**Hit window**, 15 ticks) it works on that opponent only. Only a hit that reaches them counts: one their
raised shield takes whole, or one that lands in their hurt time (a weak tap right after a blast, say), leaves
them standing where they were with no knockback, so it starts nothing. An axe on a shield still counts, since it
puts the shield down. Before 0.9.30 those hits each set off a crystal (often an obsidian too) at someone just
standing there; in a test against a bot holding its shield up, 11 blocked hits now drew no crystal. The hit's knockback is worked out the way
the server does it (sprint and Knockback hits included, and the opponent's knockback resistance from
their armor), so spots are rated where the opponent will be in the air when each crystal goes off. A
spot that needs no turn, and existing obsidian, are preferred while they're up; the hit gets one free
obsidian block when no existing base will do. The block the opponent was standing on, or the cell they
stood in, counts as a spot too, though their body is still in it when you hit: the click waits until
the knock-up has carried them out of it, already turned to it, and lets go at once if they don't leave
it after all (a W-tap or a strafe back). Each tick of that wait costs the spot a little in the rating.
A click into the opponent's body would be refused by the server, so where they are when a click lands
follows what they do: they keep walking until the knockback reaches them (after their ping), their
flight starts from where those steps took them, and their keys stay theirs in the air (a strafe goes on,
or turns back). A click goes only once the spot is clear whichever they do, and, against an opponent
with a ping or on a jittery connection, on the ticks either side of its arrival too, as the server can
be a tick off. The hit's one free block lasts its whole hit window, so a second base for the follow-up
crystal can use it too. In testing, the first crystal broke about 5
ticks after the sword hit on an obsidian floor, and against an opponent strafing at 120 ms ping the
first crystal click was refused in 3 fights of 24, where 0.9.11 had it refused in every one.

**Manual mode and Manual override.** With **Manual mode** (off), holding right-click with a sword spams
crystals where your own crosshair is. It does not target anyone and never turns, slows or holds your camera:
you aim, it clicks. Each tick it looks at what is under your crosshair, within the game's own reach:

- a crystal is broken, after **Break reaction**
- obsidian or bedrock with room for a crystal gets one
- any other block gets obsidian on the face you look at, if it fits there. So your own blasts don't scatter
  obsidian around, this waits until your crosshair has been off every base for 5 ticks since the last click
- anything else is left alone

**Crystal optimizer** still puts the next crystal down in the tick of the break, and **Anti weakness** and
**Prefer offhand** apply. The damage limits, **Place obsidian**, **Obsidian limit**, **Settle time**, **Break**,
**Break attempts** and **Pause on use key** do not: **your own crystals can hurt or kill you**. The other pauses
(a menu, using an item, "server not responding") still hold its clicks.

It starts when your crosshair is on a crystal or a block and you carry crystals. A block with a right-click of
its own (a chest, a door) never starts it, and a block that isn't obsidian or bedrock only does if you carry
obsidian. So **with crystals and obsidian in your hotbar, holding right-click with a sword on any ordinary block
in reach starts it, and a shield in your offhand does not go up while it runs**. It ends when you let go of right-click, change from the sword to something else, open a menu or run
out of crystals (it still tries to break the last one it placed). Your own hotbar slot comes back at once,
whatever **Swap back** says, or as soon as the menu closes or another module lets go of the hands. If Crystal
Aura was working a spot by itself, it lets go of it first, and it carries on by its **Activation** afterwards.
The name shows "manual".

Only while it runs is the game's own right-click held back, so whenever Manual mode has nothing to do with your
right-click, chests, food and shields work as usual. The key itself is not touched, so **Use Item** on Toggle
is not flipped and the key can't stay stuck behind a menu. The right-click must be physically held: another
module holding the key does not trigger it.

**Manual override** (off) makes only manual mode work: normal activation and chained hit crystals (Auto
Pearl, Auto Hit Crystal) are ignored. It turns on what Manual mode does by itself, so Manual mode does not need
to be on too. Auto Hit Crystal then does not chain a hit crystal and says "manual override is on (only manual mode
works)" in chat. When you are not holding
right-click it shows "manual: hold right-click with a sword". Checked by unit tests only, not tried in game yet.

**Standing down for your own hit.** Switching to a sword, axe, spear, trident or mace yourself (by its
number key or the scroll wheel) makes it stop at once: the camera and the hotbar go back to you, and it
stays out of the way until you hit someone with it, so drawing your weapon for a hit isn't fought by its
turn or its crystal slot. It only stands down when the opponent is within 5 blocks of you and less than a
block above you: if the opponent is more than 5 blocks away, a block or more above, or there is no opponent in
range, it keeps crystalling instead of waiting for a hit, and it resumes at once when the opponent moves out of
that zone (or the weapon is put away, or three seconds pass without a hit). The opponent meant is the one whose
spot it is working, or the one you hit last while the **Hit window** is open, or else the nearest.
Manual mode never stands down. The crystal that follows your hit is its again; a crystal it had already
placed is left where it stands.
**Wait for your hit** turns it off for players who would rather it kept working while they hold a weapon.

**Sharing the hands.** When another module takes the controls for a moment mid-fight (Auto Totem
swapping a totem in, Anti D-Tap picking one, Auto Pot healing), it keeps its spot and its timing and
carries on when they let go, instead of starting the search over. Only a module that holds on for three
seconds makes it give the spot up. It remembers your own slot all the while, so your sword comes back at the
end and not the crystal that was in your hand when the other module stepped in. If you pick a slot yourself
while it is working a spot, that is the one it goes back to.

**Hurt time (double pops).** A crystal that lands while the opponent is still in the hurt time your
sword hit started adds only the difference, so the first crystal goes at once (it nearly all lands),
and the next one is placed straight away but its break is held until that hurt time is over, so it
lands in full (**Wait out hurt time**). It isn't held when breaking it now does more in total: a blast inside the hurt
time doesn't start it over, so if this crystal already hurts them and the next one can still be there as the hurt time
ends, it breaks this one right away and you get both. The label shows "in Nt" while a break is held. A crystal still
standing when the hit window closes is held the same way before it is broken, so the follow-up is never
wasted inside the first crystal's hurt time. The end of the hurt time is reckoned a tick late on purpose:
a packet can reach the server anywhere in a tick, and a break a tick early only adds the difference.

**Hole fights.** Against an opponent in a 1×1 hole (blast-proof blocks on all four sides of their feet)
only the top of the body is open to a crystal, so through Protection IV netherite even the best spot does
about 3 a blast. **Hole min damage** (2) replaces Min damage there when it is lower, but only for a blast
that goes off while your hit has them up in the air; otherwise every such spot would be turned down. Standing
in the hole (or in a surround on open ground, which is the same four walls) they get Min damage like anyone
else: a hit lifts no one far in a hole, every blast lands after the hit's hurt time once they are back down,
and a crystal there buys about a heart. Where they'll be is worked out against the walls too: a knock-up into
the side of the hole stops at the wall instead of carrying them through it. In a test (a bot in a surround at
your level, netherite, about 240 ms round trip, a hit every 1.2 s) six hits spent no crystals, where before
each hit spent one (and sometimes an obsidian) for 1.8 to 2.8 damage; on open ground each hit still drew one
crystal for 15 to 18.

**Changing the speed.** **Speed** (Normal by default) is one setting for how fast it crystals: it sets
Break reaction, Settle time, Wait out hurt time and Turn speed together. Gentle, Normal, Fast and Max;
Max breaks every crystal at once. With Wait out hurt time off (Max), a crystal inside their hurt time is
also no longer turned down for doing little there: it keeps a crystal going every cycle, and the one
that lands as the hurt time ends does it all, with no guess at when that is. With it on, a crystal
waits for that end instead. Change one of the four by hand and it shows Custom. Bind **Speed up
key** and **Speed down key** to step through the presets while Crystal Aura is on, so a slow fight
can be sped up without opening the dashboard. A hand-tuned Custom is left alone (pick a preset in the
dashboard first), and pressing Up at Max or Down at Gentle says it's already the fastest or slowest.

**Where the server has them.** Opponents are tracked by the position the server last sent (not where
the client is still drawing them), their speed between updates, and when they were last hurt. Each
click is rated for the moment it reaches the server, using your measured latency (below) and, for a
player, their own ping from the tab list. The server sends a player's position only every second tick,
one or two moves at a time, so speed measured between two updates is unreliable. During your hit's
knock-up, the flight worked out from the hit is therefore followed for as long as the server's updates
agree with it. Each update corrects the path's position, and the measured speed is used only when the
updates don't fit the path.

**Damage model.** The game's own explosion formula: exposure from the same ray grid the server uses,
then difficulty (players only), a raised shield facing the blast, the hurt time, armor and toughness,
Resistance and Protection enchantments, in the game's order. Totems count: a blast that would kill a
player holding one is a pop, not a kill. Opponents' effects can't be seen, so Resistance is guessed
(from more absorption than a totem gives, or from seeing them eat an enchanted golden apple). In
testing the predicted damage was within 1–4% of the damage dealt.

**Choosing and keeping a spot.** Every spot is rated by one rule, both to pick it and to keep it: damage
to them (overkill counts for nothing, a kill or a pop for more), minus half the damage to you, minus a
cost for every tick until the blast lands (much higher while they're in the air, so the quickest good
spot wins a knock-up), minus a little for a fresh obsidian block. The block above the base must be air,
and nothing may stand in the crystal's column (players, items, XP orbs, arrows, another crystal on a
neighbouring base). That column is all the server checks, so the block right beside an opponent's feet,
the strongest base there is, can take a crystal. If they're on the move, such a base costs a little,
because now and then they step into the crystal's space before the click arrives. Only while a hit's
knock-up is carrying them is the crystal's whole 2×2×2 box kept clear. A base that fails this is never
aimed at, and a free one is worked instead. It only searches the floor they're on and the blocks just
below it (never bases above their feet) and never further than the game's own reach. The spot in use is
rated again every tick, kept down to two-thirds of **Min damage** (half while they're in the air), and
swapped for another only when that one is better by **Switch if better by** (at most 30% of what the
spot in use does, so small blasts on good armor are compared fairly) or kills when this one doesn't. It
looks around in the middle of a chain of crystals too, and moves on after the current one.

A blast that lands later than their hurt time allows costs its share of a full hit, so a far turn or a
wait loses to something quicker. With **Place obsidian** on After a hit, a new block is also weighed
when the best block already there needs a turn over 45° or does little damage.

**Moving opponents.** After a blast, the next one can't hurt them for half a second. A crystal placed
right away would stand there while they walk off, so against someone on the move it goes down just in
time for that moment, on the base that is best by then. Someone standing still gets it at once.

**Cover.** Blocks between a crystal and the opponent shield them from it, but a blast breaks most blocks
other than obsidian. A spot is therefore also rated by what the next crystal does once the first has
opened the way. If that's what makes it good, the first crystal goes for the cover and the second for
them. After two that didn't open anything, it leaves that base alone, and on servers where explosions
don't break blocks it stops trying.

A base whose crystal space (above) the opponent's own body fills is held only while a click is predicted
to clear it by the time the spot's own click comes due (their walk, or a hit's knock-up carrying them
off); one who stays there is let go of at once, so a base that can be clicked now is worked instead.
During a hit's knock-up there's one such check only: when the server first shows the opponent moving,
before anything has been clicked for the spot. The spot was chosen from the hit's knockback alone, and a
strafe or a W-tap can change where they go. Right after a hit it rates more spots in full than at other
times (the hit's search is the one everything rests on), and it judges a view of a spot by where the
opponent will be at the click, not where they stand now. The view solver first looks for a view clear of
every predicted body in the lag and key smear and, for a click going out now or next tick, of the body
as your game draws it, which is what your crosshair meets. Those bodies are a preference, not a veto: if
none is clear it asks again judging the opponent where they will actually be at the click (or where they
are now, for a click going out now or next tick), so a workable view of a base under or beside them is
never thrown away at ping. If the chosen face of a new obsidian has no view, another solid face opening
into the same base cell is tried, and once the block is down the crystal's view is solved again instead
of keeping a view that was only for placing the block. If the opponent steps between the camera and the
spot, it looks for another view of the same spot at once. While a place click is in flight the spot is
not rated again: the crystal is already placed on the server, and rating it again would count a second
place and its ping answer and could let the spot go before the crystal appears.

**Crystal optimizer, and ghosts.** **Crystal optimizer** (called Remove on hit before, and works like crystal
optimizer mods) is recommended. With it on, a crystal you hit is taken out of
your own world as soon as the attack packet is sent, so the next crystal is placed in that same tick
instead of a round trip later. The game handles a tick's attack click before its use click, both on
the crosshair it picked at the start of the tick, so once the crystal is out the crosshair is picked
again and use is clicked: the server gets the break and then the place, in order. This needs Settle
time 0. Crystals in your offhand with a passive main-hand item, or already in your main hand, need no hotbar
swap. With crystals only in your hotbar and a main hand that can break a crystal, the aura makes the break with
the crystal stack itself (a crystal breaks on any positive hit), so the use click places the next one from the
same hand in that tick; with Settle time above 0, Crystal optimizer off, or a crystal stack that cannot break
(Weakness), the place goes out the next tick. Nothing extra is sent; it only changes what your game shows. A
crystal then comes as fast as the server shows you the last one, up to one every tick (20 a second) when the
server answers by the next tick. Break reaction for a crystal our own place click made is counted from that
place click, so it runs while the crystal is on its way instead of adding to the wait. The camera is also
re-solved and turned to the spot after your own movement each tick, from the eye you will have when the next
tick picks the crosshair, so a player knocked about by a blast (or walking and strafing) is aimed at from
where they really are instead of from a tick earlier, and the break and its same-tick place no longer lose a
tick to a stale aim. In a test with no added
lag (on a loaded test machine, so the server answered in 1 to 2 ticks) 64 crystals went in about 6 seconds,
about 11 a second where 2 a second had been the most; at 50 ms round trip, 8 to 9 a second. If the
server didn't break it after all (a ghost: the hit was refused, or the crystal can't be hurt), it
isn't sent again on its own, so the aura puts it back in your world once the server's answer is
overdue, breaks it again, and if it ghosts a second time leaves that spot alone for a while. A crystal
found standing on its base when that answer is overdue is taken as the answer: the module goes on
from it and neither puts the old one back nor counts a failed break. An overdue ghost on the base whose
replacement place is still on its way is left hidden until the place is answered, so a slow answer at ping
is not taken for a failed break. If
crystals keep coming back (a second one within 10 s), Crystal optimizer pauses for 30 s with a message.
Nothing is put back during a lag spike, when the answers are only late.

**Line up ticks.** The server handles your place click at the start of its next tick, and your game sees
the crystal at the start of its own next tick. How the two clocks stand to each other is random for each
join and then stays, so with next to no ping some joins had every answer arrive just after your tick: each
was seen a tick late, and the 20 crystals a second fell to about 16 or less. With **Line up ticks** on,
the aura times its own crystals' answers, and when many come late it lets your game's tick start up to 47 ms
later, spread over about a quarter of a second. Whether that helps also depends on how long the server's own
tick takes, so after a shift it keeps checking, each time over at least ten seconds and at least 40 answers: if
more than a few are still late, the shift is taken back and there is no other try until you change
world (or, in single player, pause). Shifts are at least 10 seconds apart, and usually there is only
one. It is for very low ping: single player, or a server with up to about 17 ms at 60 fps and 25 ms at 144 fps, less
when its ticks are slow; otherwise nothing is shifted. On a server
it first waits until the tab list has a measured ping, a minute or two after you join or change dimension; a ping
that stays at 0 only counts in your local network. Your game never runs faster, and nothing extra is sent.

**Latency.** Waiting times come from measuring your own clicks: the time from a place click to the
crystal appearing, from a break to its removal, and from an obsidian click to the server's update.
Until there are a few measurements, your tab-list ping is used. Afterwards predictions and hurt times go by the
measurements alone, and your current tab-list ping only makes it wait longer for an answer while it is higher,
so a sudden ping rise is not taken for a refusal. Timeouts grow with jitter, and with the
server's tick rate when it lags (read from its time packets). It pauses with "server not responding"
if the server goes quiet, and for a moment after a teleport or setback. Quiet means nothing from its tick
(no world time, no entity moving, no answered click) for two and a half of the gaps this server usually
leaves between time packets, and at least 2.5 s. A server that sends the time only when you join, or that hasn't
shown its pace yet (about the first three seconds), is never called silent.

**Safety.**

- Self damage is estimated at where you are and where you're moving, and checked again right before
  every break: a crystal that has become unsafe is never broken. Manual mode has no such
  check (see Manual mode).
- **Max self damage** caps it. With **Anti suicide**, nothing is placed or broken that could take you
  within **Safety margin** of dying (a totem in your hand doesn't count), or knock you over the void.
  Against an opponent wearing Thorns, Max self damage allows 2 more half-hearts and Safety margin is
  1 half-heart smaller (never below zero), because their Thorns already hurts you when your hit opens the
  aura. A blast that could kill you is still refused. Neither limit applies to Manual mode, whose
  crystals can hurt or kill you.
- **Protect friends** (off) never places or breaks a crystal that would do a friend or teammate more than
  **Max friend damage** (4 half-hearts), could kill them, or could push them into the void, even when it is meant for
  someone else. It counts their armor, the walls between, and where they're moving, and looks for another
  spot first. Friends are everyone on a [Friends](#friends) list; teammates are recognized as set under Teams.
- **Protect loot** (off) keeps crystals away from what a player dropped when they died nearby, you included. A
  crystal damages every dropped item within 12 blocks, even behind a wall, and an item breaks after 5 damage, so no
  crystal is placed or broken in that range until the items are picked up, or **Loot time** (20 s) is over. Items that
  were there before, and small stacks of blocks the blast itself broke loose, don't count. While it holds you can't
  crystal a second opponent standing by the loot either. It only holds back Erebus: an opponent's crystal still
  destroys the items.
- Both also apply to Manual mode, and the module list says which one is holding it back.
- With Weakness it works out from the item's damage and your effects whether your hand can still
  break a crystal, and switches to one that can (**Anti weakness**); if nothing can, it says so.
- It pauses (and gives the mouse back) while you eat or use an item, hold the use key (Manual mode
  runs on it instead), mine, hold a spear, use Freecam, have a menu open, or
  (by default) hold something other than a weapon, an end crystal, a totem or nothing. Your own clicks and hotbar keys always go first: its click waits a tick.
- Flicking the mouse away from the spot (net, over 150 ms, more than **Yield above**) makes it let go
  and stay out of the way briefly. Following the opponent or turning towards the spot doesn't count,
  and while a hit's crystals are still going out it doesn't yield at all. The camera is yours from the
  flick on: the aura stops turning it and all of your mouse movement counts. If a crystal of ours is in flight
  or standing armed, the aura still breaks it when your crosshair is on it, without waiting for their hurt time,
  and lets go right after. Once it could be broken but has been off your crosshair for two ticks, the aura lets go
  and leaves it standing. While the aura is already finishing its last crystal for another reason (the hit window is
  over, the hold key is released), a flick is not looked at. The flick is measured from your hand and not
  from the camera, so it counts at any **Pull**.
- **Pull** (70%) is how much of your own mouse movement is held back while the aura works a spot; it does not
  change turn speed. At 100% your mouse does not move the camera until the aura lets go, at 5% 95% of your
  movement counts, and at 0% all of it does. The moment you flick away (**Yield to mouse**) or the aura lets go
  of the spot, pauses, is switched off or loses the hands to another module, all of your movement counts again. With
  **Keep view** your mouse turns
  your screen as always and Pull does nothing. A config last saved by 0.9.64 or older with Pull on its old
  default (100%) loads as 70%, once.
- It shares the hands with the other combat modules (Auto Totem and the anchor modules can take over;
  it never takes over from them), and with crystals in the offhand it places without leaving your
  weapon. **Swap back** and **Look back** happen half a second after it stops (**Look back speed** 150–600 °/s
by default, the high end easing to the low end); **Switch back to pearl**
  sends the slot to your pearl instead when it does, once the opponent has got further than **Pearl
  back beyond** (measured across the ground) from where they came down after your hit crystal knocked
  them up (or from where it found them, for a hit that didn't lift them), and are that far from you:
  closer than that, or still in the air from the knock-up, it goes back to your own slot instead.

**Keep view** (off). Your screen stays where you look while the aura works a spot and turns your player to it, and
your mouse keeps turning your view; your keys are translated to walk about where you look (`input/HeldView`, `input/HeldViewKeys`). When it
lets go of the spot, your player turns back onto your view at a base pace picked at random for each hold, plus
your own mouse movement (not **Turn speed**), so the two always meet and your view cannot get away from it. Yield to
mouse counts a flick on your screen, so flicking away from the spot still makes it let go. Your own clicks still go
where your player faces, and the server sees every turn as usual: only your screen doesn't show it.

**Settings** (recommended values in brackets; the switches and **Place obsidian** start off, see above):

| Group | Settings |
| --- | --- |
| Activation | **Activation** (After a hit; or Always, Hold key), **Hold key**, **Hit window** (15 ticks), **Require weapon** (on), **Pause on use key** (on), **Yield to mouse** (on), **Yield above** (15°) |
| Manual | **Manual mode** (off: hold right-click with a sword to spam crystals where your own crosshair is, with obsidian first where there is no base; no targeting, no camera movement, no damage limits other than Protect friends), **Manual override** (off: only manual mode works; normal activation and chained hit crystals are ignored; also turns on what Manual mode does) |
| Targeting | **Target range** (8), **Priority** (Closest; or Lowest health, Most damage), **Ignore naked** (off), **Ignore names**, **Target mobs** (off), **Target creative** (off) |
| Damage | **Min damage** (6), **Hole min damage** (2: against an opponent in a 1×1 hole or surround whom your hit has in the air, when lower than Min damage), **Max self damage** (10), **Anti suicide** (on), **Safety margin** (2) (none of these apply to Manual mode), **Lethal override** (on: a spot that kills or pops them may be under Min damage), **Protect friends** (off), **Max friend damage** (4), **Protect loot** (off), **Loot time** (20 s) |
| Spot | **Switch if better by** (5), **Max turn** (75°: new spots needing a bigger turn are skipped), **Place obsidian** (After a hit: one block for the opponent you hit, and a block whenever no existing obsidian or bedrock gives a usable spot; Never; When needed: also when a new block would do clearly better than the existing ones), **Obsidian limit** (3 per 10 s for blocks it places on its own; the hit's block isn't counted) |
| Breaking | **Break** (Any: also crystals already standing near them; Own), **Anti weakness** (on), **Break attempts** (3), **Crystal optimizer** (on) |
| Timing | **Speed** (Normal): one setting for how fast it crystals, which sets the four below. Gentle (break reaction 1–2, settle 1, turn 150–1200°/s, holds for hurt time), Normal (0–1, 0, 200–1800, holds), Fast (0, 0, 300–2600, holds), Max (0, 0, 400–3000, breaks every crystal at once). Changing one of the four by hand shows Custom. **Speed up key** / **Speed down key** (unbound) step the preset without the dashboard. **Break reaction** (0–1 ticks, random each time; for a crystal our own place click made, counted from that click so it overlaps the server's answer), **Settle time** (0; 1 is gentler on strict anticheats such as NoCheatPlus), **Wait out hurt time** (on; off breaks every crystal at once: more crystals, a little less damage each), **Line up ticks** (on; at very low ping, a small shift of your game's tick when crystals keep being seen a tick late) |
| Camera | **Turn speed** (200–1800°/s for a turn of 45°; wider turns go faster and small ones slower, like a hand, up to 1200°/s or your own high end; slower while a crystal has to wait anyway), **Aim point** (Nearest: the nearest point that isn't right at the edge; or Center, Random), **Pull** (70%), **Keep view** (off), **Look back** (off) |
| Items | **Prefer offhand** (on), **Swap back** (on), **Switch back to pearl** (off), **Pearl back beyond** (5 blocks; 0 always goes to the pearl) |
| Render | **Show target** (on), **Crystal color**, **Obsidian color**, **Better visuals**, **Tag size** |

**Limitations.**

- Opponents' Resistance is only a guess, and damage to friends (players on Ignore names) near the
  blast isn't checked.
- Elytra flyers and riders are skipped: where they'll be is anyone's guess.
- A server stall shorter than about a second and a half can't be told from a refused break, so a
  crystal the server did break can now and then be put back and hit once more.
- Below about 10 FPS the camera turns slower than it plans for, and a spot can be given up as "can't
  aim at it".
- With Break on Own, a crystal someone else places on your base right after your own place click can
  be taken for yours.
- It doesn't put out fire left by crystals in the End, or place anchors when they'd be better (that's
  Anchor Aura).

### Auto Pearl

Bind it to a key. One press throws one pearl; pressing again cancels it. What it does with the pearl depends on
**Kit**: Chase gets you to your opponent, Mace lands on them and smashes them. **Auto** (default) picks Mace while you
hold a mace, or have one in your hotbar and no end crystals, and Chase otherwise.

**Finding the throw.** It picks the opponent you're looking at (then the closest) and flies every throw worth
considering through the world, tick for tick as the server does: gravity, drag, water, the throw picking up your own
movement, block colliders and every entity a pearl can hit. A landing is where the server really puts you, which is
where the pearl was when its last tick began. Your opponent is not where they stand now: each throw is judged against
the places they may be by then, from the keys they seem to hold and their habits so far (the same predictions Aim
Assist uses for bows, Speed potions included). It starts with the flat throws straight at them, which are the fastest
there are, and only searches on when something is in the way.

**Chase.** It throws, and that's all: no hit and no crystal. The view, the slot and what comes next are yours, and the
module turns itself off as the pearl leaves.

- **Fastest arrival.** A throw's cost is its flight time plus the time you'd still need to walk from the landing, so
  a longer flight is only taken when it saves more than it costs.
- **Walls.** The walk is measured around blocks, not through them. A landing right behind a wall from your opponent
  counts as far away, so it goes over, around, or through the opening instead.
- **Skip if in reach** (on) keeps the pearl when you can already hit them.

**Mace.** The pearl goes onto their hitbox, high up, so you appear next to their head with room to fall.

1. **Clean throws only.** While a hit is unlikely, for example in the middle of a strafe, it holds the pearl for up to
   12 ticks for a better moment.
2. **In flight** your sword or axe is in hand and charging, and the camera turns to where they will be from the
   landing. With **Swap on the hit** off, the mace is in hand instead.
3. **The fall.** The pearl resets your fall, so you have to fall more than 1.5 blocks for a smash. It keeps the
   crosshair on them and hits at **Min fall** (2.5 blocks). On flat ground there is less room than that, so it hits on
   the last tick that still smashes, a tick sooner when that makes it a crit. It lets go of forward for the fall, since a
   sprinting hit is never a crit.
4. **Shields.** If they hold a shield up at you and you have an axe, the axe takes it down on the way.

With no way to land on them (a wall or a roof in between) it still pearls you as close as it can, and leaves the smash
out.

**Refused landings.** The void or a long fall, lava, fire, cobwebs, powder snow, magma, cactus and berry bushes, inside
blocks, unloaded chunks, a standing crystal that could kill you there (**Avoid crystals**), and anything you wouldn't
survive with the pearl's 5 damage (**Min health after**). The random spread of a throw is counted in, so ledges are
only taken when nothing else will do.

**The throw.** The camera starts turning while the search still runs, and right before the click the throw is flown
once more from the exact view you ended up on. It won't click with a chest, door, villager or boat under the crosshair.
**Keep view** leaves your screen where you're looking while your player turns; others still see you turn, and some
servers flag it. Picking a hotbar slot of your own stops it, and so do Auto Totem, Block Clutch, Auto MLG and Anti
Void when they need to save you.

**Measured** in singleplayer against a moving mob, mostly 16 to 21 blocks away, 8 to 15 throws each:

| Test | Chase | Mace smashes |
| --- | --- | --- |
| Standing still | landed 9 of 9, 1.2 blocks away after 17 ticks | 7 to 9 of 10 |
| Running away | 10 of 10, 2.5 blocks after 24 ticks | 7 of 11 (8 of 9 at 100 ms) |
| Strafing at random | 11 of 11, 2.5 blocks after 22 ticks | 7 of 15 (1 of 15 at 100 ms) |
| Behind a wall | 9 of 9, 4.7 blocks after 18 ticks | none, pearls close instead |
| In a hole | 9 of 9, 2.2 blocks after 18 ticks | not tested |
| 31 to 39 blocks away | 8 of 8, 1.4 blocks after 30 ticks | not tested |

**Known limits.** A pearl flies for about 15 ticks and has to touch a hitbox just over a block wide, so someone who
strafes at random or jumps around is often missed with the mace, more so with high ping. A miss flies on and lands
several blocks behind them. Feather Falling and Protection aren't counted against the pearl's damage, so the health
check is on the safe side. Not tried against real players yet.

### Pearl Catch

Bind it to a key. One press looks straight up, throws an ender pearl, then a wind charge up into it; the pearl
catches the charge in mid-air and you are teleported to where the pearl was.

- **A press throws right away.** The pearl leaves as soon as the camera is up, a few ticks after the press, whatever you
  are doing: eating, holding a shield up, mining, running, falling or being knocked around. It takes the best throw there
  is at that moment instead of waiting for a perfect one. The only thing it waits out is a point in a fall where no
  throw can catch, for three ticks at most, and a pearl still on cooldown. Tapping the key twice doesn't cancel it. Once
  both are thrown, pressing again starts the next catch.
- **Your own clicks wait.** Until the charge is out, right and left clicks don't do anything, so clicking for
  a crystal at the same moment can't throw the pearl before the camera is up. Keys you still hold work again right after.
- **Explosions.** Crystals push a pearl that's within 12 blocks, but not a wind charge, so the two can pass each other. Crystal
  Aura waits the few ticks until your pearl is out of reach. If someone else's crystal pushes the pearl before the charge
  goes out, the charge is aimed at where it's going now. If it happens after that, the catch misses.
- **Other modules.** Auto Totem can still take your hands for a swap, and the catch goes on right after it. Anti D-Tap,
  Anti Crystal, Auto Pot and Auto P-Crit wait until the charge is out.
- **Right after a teleport.** Paper servers drop one of your movement packets after every teleport, your last catch's
  included, and the next throw then leaves with the wrong speed. While you're moving, the charge of that one catch goes
  out on the third tick after the pearl, where the speed is right again. The pearl isn't held back.

- **The proven line.** The pearl is thrown straight up, the same way Nyx does its pearl-up. It falls and slows, the
  wind charge has no gravity and keeps its speed, and both leave on almost one vertical line, so the rising charge runs
  into the pearl from below. No moving target has to be aimed at.
- **Charge delay.** Three ticks after the pearl by default, which catches about 17 blocks up. When your movement would
  make a catch on that tick unsure, the charge goes out a tick or more sooner, down to one tick after the pearl. The game only counts the
  pearl moving into the charge from outside, once a tick: a slow pearl moves less in a tick than the charge gains on
  it, so the charge can pass it between two ticks and miss on a dead-straight line, and the throws' random spread
  decides it near that edge. A later charge catches higher (about 20 blocks at 5, Nyx's timing) but meets a slower
  pearl, and from 4 up a share of throws miss however well they are aimed. Each throw is scored by its chance to catch
  over that spread; when the next tick is much surer, the charge waits for it. When none of the next three is,
  it goes out now. Both throws are real use clicks.
- **Your movement.** Both throws pick up your movement, but the pearl's drag slows it while you keep going. Running
  forward, the pearl is thrown leaning a degree or so along your view to make up for that, so the charge can still go
  straight up with the camera where it is. Knocked away, you slow down faster than the pearl does, so it leans whichever
  way makes up for that, unless you are running on the ground, where a turn would turn your run. In the air the charge
  also picks up your rise or fall: near the top of a jump a charge three ticks behind the pearl misses about one time
  in four and one four ticks behind always does, while one two ticks behind is all but certain, so that is when it goes
  out. When a charge straight up has nothing to meet (pushed along the ground, a long fall), the charge is tilted a few
  degrees to meet the pearl. While you move, the camera is never turned when the straight line or a
  small forward lean of the charge has a fair chance, because a turned view turns your run too. Only when a stop, a
  jump or a fall has taken the pearl off the line does it point the charge at the pearl's future point with one
  direct turn. Every plan is replayed tick for tick. Where you will be
  when the charge goes out is worked out from your speed and the keys you hold, the way the game will move you, so a
  sprint still picking up, letting go of the keys, a jump or a landing in the middle of the throw is planned for.
  Flying, gliding, swimming, climbing and riding keep your current movement instead. In singleplayer, 19 of 19 throws
  while jumping, sprint jumping or being knocked away caught; before this, 11 of 17 did.
- **Never late.** The pearl slows every tick and catches get rarer, so if you are pushed after the throw, the charge
  goes out on the best tick left soon after, and 15 ticks past its delay the module gives your hands back instead of
  throwing it at a pearl it can hardly catch.
- **Ping.** The pearl is planned where the server will have it when the charge arrives, a round trip ahead of the one
  your client shows. The camera is turned for the tick the charge will go out on rather than the one in hand, since
  the click carries the view the camera has when its tick starts. A turn too big to finish by then is skipped while
  the view you have still catches fairly. The server runs each click on its next tick, so a little jitter can put the
  charge a tick earlier or later after the pearl than you clicked it; each throw is scored over those two ticks too,
  so a catch that only works on the exact tick doesn't count as a sure one.
- **The catch.** The label at the catch point shows how many ticks and how many blocks up it is. After the charge goes
  out the hands come back and the module watches for the teleport: a catch ends it quietly, a miss says so. **Swap
  back** (on) returns the slot you had. It needs wind charges, so it is not part of the legacy side.
- **Keep view** (off). Your screen stays on what you were looking at while your player turns up for the throws, and
  your mouse turns only your view meanwhile, so you can keep looking around. After the charge, your player turns back
  onto your view at a base pace picked at random for each hold, plus your own mouse movement (not **Turn speed**), and
  the camera joins your player again where the two meet. During that catch-up your mouse turns your player and your
  view alike, so you can keep moving it but can't widen the gap; the base closes a half turn in under a second even
  with the mouse still, and faster while it moves (`./gradlew test`). A menu pauses the catch-up, and cancelling the
  catch, a failed throw or switching the module off all start it. As a last resort, another module taking the camera,
  Freecam, death, leaving the world, or a catch-up still unfinished after 2 seconds with the mouse in the game ends
  it at once, and the screen jumps to your player's real view. The server sees every turn as usual: only your screen
  doesn't. While it's held, your movement keys walk the way your view faces: W goes where you look, A and D strafe
  across the screen, and a sprint jump follows. A click of your own still goes where your player faces, not where your
  crosshair is. `locks` in the terminal shows when the view is held.
- **It comes before Auto Shield.** A press with Auto Shield's shield up lowers it at once and puts your slot back,
  so the catch starts from your own slot, and the shield stays down from the press to the teleport, whoever dives at
  you meanwhile. Until 0.9.31 a raised shield made the press fail with "stop using your item first", and a shield
  raised mid-catch took the use key, the slot and the camera.
- **Lining up on the run.** The throw waits for the camera to arrive on its aim, and while you move that aim shifts a
  hair every tick with your speed. In 0.9.30 the camera stopped turning within three quarters of a mouse count of its
  aim while the throw waited for half a count, so a turn that stopped in between never counted as arrived, and the
  press failed with "the camera couldn't line up the throw" (4 of 15 presses while sprinting in a test, more at some
  sensitivities). Both now use one rule, each axis within half a count, the closest whole counts can get: 15 of 15
  sprinting, 6 of 6 sprint-jumping and 3 of 3 strafing threw both. The same wait held up Auto Pearl, Trigger Bot,
  Attribute Swap and Auto P-Crit ("camera busy") after a turn of theirs or another module's.
- **Refused throws.** The line is checked against blocks and entities. A pearl thrown into the floor or into a player
  or mob, or one that lands before the charge can catch it, is refused with a message instead of spending the charge.
  The solve is for air; a pearl in water is not modelled.

### Auto Hit Crystal

Turn it on and leave it on. It watches for ender pearls you throw by hand and, once one lands, takes the
hands for one hit when an opponent is within **Range** of where you land. The landing is read on the tick
it happens — the teleport's jump, or standing on the pearl's spot — and with **Weapon early** (on) the
weapon goes into hand a few ticks into the flight (after a second tap would have thrown its pearl), so it
is out and charging when you land and the click only waits for the camera's turn. **Weapon** picks it (Sword, Axe or Any; **Keep** hits only with one
already in hand); then it turns the camera onto them and waits for them to be in reach (**Reach wait**)
and, with **Wait for charge**, for a full hit, before clicking attack with the game's own key. In the same tick it tells Crystal Aura the hit is coming, so Crystal Aura runs its
After a hit hit crystal on them with its own settings, whatever its Activation is and even when it's off;
if it can't take the hit (no end crystals in your hotbar or offhand), the hit still goes out and it says
why. With no suitable weapon it says so instead of punching. **Target mobs** lets you try it on a dummy.
The early weapon is left alone while you use an item or hold the use key (another throw) or the attack key
(mining, fighting), and while Trigger Bot has someone in its sights (its click would spend the charge); it
goes back if the pearl lands with nobody in range.
One hit per pearl it follows; a pearl already in the air when it is switched on, one Auto Pearl Catch owns, or one
thrown while another module has the hands (an Auto Pearl mace drop) is left alone. A pearl Auto Pearl throws to chase
someone is followed like one of yours. A pearl thrown while the previous hit's
crystal is still running, or while the last pearl is still in flight, is followed once that hit is done: the
next landed pearl takes the hands back from Crystal Aura's chained hit and hits, then chains its own crystal.
It keeps listening after the hit, and Crystal Aura keeps the hands for the crystal when it can take the hit;
**Swap back** returns your slot if the module gives up before the hit, and a weapon that came out early goes
back if the pearl lands with nobody in range. A pearl that lands in the same tick it leaves your hand can be
missed.

### Anti Crystal

Turn it on and leave it on: it defends you against the opponent's crystals while you fight. Inspired by
Nyx's Ledge Guard; written for Erebus.

**What counts as danger.** Every tick it looks for crystal spots that would hurt you: crystals already
standing within an opponent's **Opponent reach** of their eyes, the obsidian and bedrock around you they
could put one on, and, with **Assume obsidian** on, the spots where they'd first have to place obsidian
(an air cell over a block, with room for the crystal). Each spot's blast is worked out against you with
the game's own exposure rays and your real armor, Protection and Resistance (see [Damage estimates](#damage-estimates)).
A spot is danger when it would do at least **Danger damage** (8) or could kill you. Only opponents within
**Opponent range** count; **Only armed opponents** (on) skips those not holding crystals or obsidian (a crystal
already standing always counts), and **Ignore names** never counts the players you list.

**Obsidian.** Once you've stood still on the ground for **Still time** ticks, it plans where obsidian cuts
the danger most. The candidates are a block at your feet or head on any of the eight sides, a two-high
pillar there, and the cell a dangerous crystal would sit in. Each set of blocks is rated by the worst blast
you'd still take, plus a share of every spot's damage over the safe level. That way, closing one of several
equally bad spots still counts as progress (in a hole, that's the four blocks at head height). The rating
counts the base each new block hands the opponent: a block next to your feet is a spot for a crystal at your
head. It keeps adding the best candidate until you're safe, nothing helps by half a heart, or **Max blocks**
(6) is spent. Moving on, or the danger ending, gives a fresh budget. Against a crystal already standing
there's only time for one block.

Blocks go down like yours: the camera turns to a face of the block it clicks against (simulated mouse
movement, **Turn speed** 25–900 °/s by default at the high end, easing to the low end), waits **Settle time**,
picks the obsidian slot (**Swap delay**), presses use, and checks the block is really there before the next
(**Place delay** plus up to **Random extra** ticks). Moving away drops the rest of the wall.

**Shield.** When blocks can't make you safe (or with **Respond with** set to Shield), it raises a shield:
from your offhand while your main hand holds something harmless (an empty slot, a sword or a totem), or
from the hotbar. A raised shield blocks a crystal's whole blast when the crystal is within 90° of where you
face, and only after it's been up for 5 ticks, so it turns you to cover the most damage (**Face danger**),
keeping 15° inside the limit. The use key is held by simulated input. **Shield for** sets when:

- **Placed crystal:** only against a crystal already standing.
- **Lethal:** also against any spot that could kill you that obsidian can't fix. This is the default.
- **Any danger:** against every dangerous spot obsidian can't fix.

It keeps the shield up **Release delay** ticks after the danger has gone, then gives back your slot
(**Swap back**) and view (**Look back**).

**Sharing the hands.** It waits while Crystal Aura, Auto Pearl or another module has the controls. With
**Take over when lethal** on, a crystal already standing that could kill you, with no totem in your hands, takes them
back mid-action, except from Block Clutch, Auto MLG, Anti Void and Auto Totem, which are saving you already.

**Your own hands come first.** Pick another hotbar slot and it drops what it was doing, keeps your slot and stays off
for a second. While you fight (half a second after each attack click), mine or place blocks, it leaves you alone, and a
wall half built is dropped; only a standing crystal that could kill you, with no totem in your hands, still gets an
answer then. It stays out of the way while a screen is open, in Freecam, and
when dead. The HUD list shows what it's doing ("obsidian 3",
"raising shield", "shield"). When it can't help, the HUD gives the danger and the reason ("danger 21, block
limit reached", "no spot for obsidian", "moving"), and **Warnings** pops a toast once when that danger
could kill you.

**Known limits.** "Assume obsidian" can't know where the opponent will actually place, so in the open with
weak armor, every cell around you is danger and no handful of blocks fixes it. Then it's the shield or
nothing. A shield doesn't stop the blast's knockback. A crystal the opponent places and breaks in the same
instant, before the shield's 5 ticks are up, still hits.

### Anti Fireball

Hits an incoming fireball back before it reaches you. Every tick each fireball near you (up to 64 blocks) is forecast
from its own observed motion, so a server that launches them faster than vanilla (BedWars1058's speed) is followed the
same way. One that will hit you is met, and with **Near misses** on also one that will burst on a block or another
entity within **Danger radius** of your feet, or fly past you within reach: the camera turns onto the line
from the fireball towards whoever threw it (a hit sends the fireball along the hitter's look), and the attack key is
clicked once the fireball is in reach (the vanilla entity interaction range, 3 blocks) under the crosshair and the view
the server applies the hit with (the one sent at the end of the previous tick) is **On-line tolerance** close to that
line. The server is a tick to three ahead of the fireball you see, plus your ping, so the click does not wait for the
line when it would come too late: in the last ticks a click can still land it goes out off the line, a near miss on the
last tick a click is sure to land, a direct hit only on the last tick one still may. The camera is only taken when the turn has to start, and never for a fireball that can't
be clicked: one that stays out of reach (a blast 5 or more blocks in front of you), one behind a wall all the while, or
a near miss the turn would be too late for. A view that would burst the fireball on a block within 3 blocks of you is
raised a little if it can be. A screen, Block Clutch, Freecam or another module's hands drop the turn; the camera goes
back afterwards (**Return view**; moving the mouse cancels it).

- **Trigger.** **Near misses** (on; off: only direct hits), **Danger radius** (6 blocks) and **Max lookahead** (30
  ticks). Danger radius is how far a blast pushes, measured from your feet: twice the explosion power, so 6 for
  BedWars1058's fireballs and 2 for a ghast's. The client can't see a fireball's power, so set it for your server; a
  config still on the old default of 3 loads as 6 once.
- **Which first.** With several at once: a direct hit, then the nearest blast, then one that flies past. A
  direct hit also takes over at once from a near miss that has just been clicked.
- **Your side.** Your own fireballs are left alone until someone sends them back at you. Near misses thrown by a
  teammate or by one of Trigger Bot's **Friends** are left alone too, unless an opponent has hit them back; a direct hit
  is met whoever threw it. For your side only a real hit counts as one (0.6 blocks to the side, as the game has it),
  for everyone else anything within 1.1 blocks. A thrower your game never saw, as they were too far away when the
  fireball appeared, counts as an opponent.
- **With ping** near misses are the first to go: a fast fireball that bursts near you is in reach for only 2 to 3 ticks.
  When your ping leaves no time to turn and hit it, it is left alone, unless your crosshair is on it already.
- **Wind charges** count too. A player's wind charge pushes 2.4 blocks at most, so its burst counts only that near.
- **Hit.** **Aim at thrower** (on; off: back the way it came) and **On-line tolerance** (8°).
- **Camera.** **Turn speed** (600–900 °/s by default).

**Rig results** (Paper 1.21.11, Grim 2.3.75 and NoCheatPlus; the Tester on real input through a lag proxy; fireballs
summoned 12 blocks away with `Motion 1.0` = BedWars-like and `Motion 0.1` = ghast-like). The runs with ping were made
before **Near misses** and its earlier clicks were added; those have not been measured with ping yet:
- Near misses, on a local server without added ping, explosion power 3, at both speeds and one or two runs per case: all
  8 harmful fireballs were hit back (direct from the front and from behind, bursts 2 blocks to the right, 2 in front, 2
  behind and 3 to the side, fly-bys 2 to the side and 2 above). The 2 harmless ones (a burst 6 in front, a fly-by 6 to
  the side) were left alone, without a camera turn.
- Fireballs that miss, 20 of 20: no camera turn (0.0°). That was before **Near misses**: with it on, one that flies past
  within reach does turn the camera. Your own fire charge at your feet, 5 of 5: no turn, not hit.
- At about 190 ms ping (20 trials each): BedWars-like 12 blocks 0/20, ghast-like 12 blocks 0/20, BedWars-like 2.5
  blocks 1/20. The camera turned (0.6–0.9°) and went back every time. 6-block ghast-like 3/3 and 2.5-block ghast-like
  2/2 were hit back.
- At about 90 ms ping (10 trials each): ghast-like 12 blocks 10/10 (back to within 0.7 blocks of the thrower),
  BedWars-like 12 blocks 2/10, BedWars-like 2.5 blocks 0/10.
- **Why fast or far shots miss at these pings.** The click is the game's own, so it can only go out when the crosshair
  picks the fireball inside the vanilla 3-block reach, and the client sees a fireball about 2–3 ticks after the server
  has flown it there. At 190 ms the click reaches the server about a tick after the fireball has already hit you; at
  about 90 ms the ghast-like shot is hit every time and the faster BedWars-like shot is borderline.
- Grim logged one Timer violation for the Tester (a burst at client start; the bot has the same), with no reach, aim
  or rotation checks; NoCheatPlus logged nothing for the Tester.

### Aim Assist

Helps your aim rather than aiming for you. While an opponent is inside the FOV cone around your
crosshair, the view is pulled towards them by adding mouse movement to your own each frame (the same
synthetic mouse path as the other combat modules: through your sensitivity, in whole mouse counts).
It never holds the camera, and it steps aside while another module is turning it.

- **Speed.** `Base speed + Variable speed × degrees off target`, so it pulls harder when you're far
  off and eases in as you close on them, never above **Speed cap**. The speed stays one number rather than a
  range: it is a pull scaled by how far off the target is, not a turn that eases to a stop, so a low–high pair
  has no meaning here. It ramps in over **Ramp up**
  after picking a target so it never snaps, drops to **On-target strength** once your crosshair is on
  their hitbox, and has separate **Horizontal** and **Vertical** strength.
- **Tracking** (default 50%). On top of the pull, it turns with the opponent as they cross your view (a strafe, a
  knockback), at this share of their own movement across your screen, so the pull doesn't always trail a moving
  target. It eases in with Ramp up and stays under the Speed cap.
- **Hand-like variation.** The pull speed wanders around its value in three layers: a slow focus drift,
  everyday effort and short bursts near the 2 Hz rhythm of human tracking corrections. **Speed spread** is the
  size of that variation, **Speed smoothness** how quickly its layers move. The aim point sways inside the
  hitbox on slow posture drift and now and then makes a quick small correction back toward its middle (**Point
  spread**, **Point smoothness**), so it doesn't track one fixed pixel. Both layers have a mean of zero, so the
  pull's average speed, ramp and cap do not change.
- **Aim at.** The point of the hitbox nearest your crosshair (most natural), or head, chest, body or
  legs. **Prediction** leads a moving target by a few ticks of their movement relative to yours (you strafing
  alongside them cancels out), to cover ping.
- **Projectile aim.** With a bow being drawn, a charged crossbow or a trident being thrown, it aims
  where the shot will land: the arrow's drag and gravity are simulated to find the pitch. It doesn't assume
  the opponent keeps their current speed. It learns each opponent's habits: how long they hold a strafe before
  reversing, how long they walk before stopping and stand before walking off, whether they jump, and whether
  they bunny-hop. From that it rolls out their likely futures (keep going, reverse, stop, start, jump), each
  with a chance, and aims at the point with the best chance of a hit across them, counting the arrow's spread
  and flight time, your ping and the tick the shot actually leaves. It holds its aim rather than flicking
  between two guesses, and learns nothing from knockback or teleports. It's still only mouse movement through
  the same pull: no packets. **Habit trust** (70% by default) sets how much learned habits outweigh a neutral
  guess, and **Show predicted paths** (on) draws them. Measured on a Paper test server with Grim
  2.3.75 and NoCheatPlus at about 190 ms ping (a bot walking a pattern, shot at 15 and 25 blocks with a
  1.1 s draw; no alerts):

  | Bot movement | Old aim | New aim |
  |---|---|---|
  | Standing still | 38/40 (95%) | 80/80 (100%) |
  | Walking straight | 4/40 (10%) | 73/80 (91%) |
  | Strafing A/D (4-12 ticks each way) | 23/80 (29%) | 47/120 (39%) |
  | Stop and go (walk 10-20 ticks, stand 5-15) | 24/80 (30%) | 51/120 (43%) |
  | Hopstrafe (strafing with jump held) | 43/80 (54%) | 43/80 (54%) |
  | Sneak-bridging sideways over the void | 39/40 (98%) | 39/40 (98%) |

  Results swing by about 5 hits per 40 shots between runs, so the strafing gain is within that noise; stop and
  go is likely a real gain but not proven, and hopstrafe is a tie. A player standing on a block with blocks in
  hand is taken to keep bridging level rather than walk off into the void, and a sneaking one stops at the edge
  as the game makes them. Habits are learned for the 8 nearest players whatever you hold, so swapping from a
  sword to the bow right before drawing keeps them: bridging still hit 39/40, strafing 13/40 and stop and go
  14/40 with that swap.
- **At a bed.** It never pulls while you look at or mine a bed within reach or the blocks covering it, your own bed
  included, whoever walks past. That holds for up to half a second after your crosshair leaves them, so the gap as a
  block breaks doesn't let it in. The module list then says "at a bed".
- **Targets.** Players (and hostile mobs with **Target mobs**) within **Range**, picked by
  crosshair angle, distance or health, kept with **Sticky target** and switched no faster than
  **Switch delay**. Skips **Friends** (a name list), teammates (see [Teams](#teams); name colour isn't
  used, since most servers colour names by rank), players missing from the tab list (**Ignore bots**: NPCs and the fake players some
  anticheats spawn to catch aim helpers), creative players, optionally invisible or naked ones, and
  anyone behind blocks unless **Through walls** is on.
- **Activation.** **Weapons only** (sword, axe, spear, mace, trident, or a ready bow/crossbow), **Only while
  attacking**, and **Only while aiming**: it only helps while you're moving the mouse yourself, above
  **Mouse threshold**. **Flick to release** lets go of a target when you whip the mouse away from
  them. It pauses while eating, in menus and in Freecam.
- **Showing it.** **Show FOV** draws the cone around your crosshair. With Better visuals: brackets
  around the target, the point it's aiming at, a guide line from your crosshair, and a label with
  their name, health, distance (and flight time for projectiles), pink while tracking and green
  once your crosshair is on them. **Show predicted paths** also draws the opponent's likely movements
  during a shot, fainter the less likely.

### Damage estimates

Damage is estimated with vanilla's explosion formula, including block exposure, armor, toughness,
Resistance and Protection/Blast Protection (`util/ExplosionDamage`). Crystal Aura builds its own
pipeline on the same exposure grid (`module/combat/crystal`), adding difficulty, shields, totems and
hurt time (see above). Mist's silent rotations,
session fatigue and server presets were not ported; these turn the real camera.

## Seed Cracker (proof of concept)

Turn it on and travel: it watches the overworld chunks the server sends you for structures whose start
chunk can be read exactly from their blocks, keeps them per server in `.minecraft/erebus/seeds/`, and
cracks the seed by itself once it has enough. Nothing is sent to the server.

- **What it reads.** Desert pyramids (the blue terracotta in the middle of the floor), jungle temples
  (the lever puzzle's sticky pistons), swamp huts (the cauldron next to the crafting table) and buried
  treasure (a chest at the same spot in its chunk, under sand). Each marker has to sit exactly where
  one of the structure's four orientations puts it, so player builds don't count.
- **Igloos, villages and pillager outposts** are matched against the game's own templates: the igloo's
  dome, a village's meeting point (the bell, well or fountain in the middle, any biome, zombie villages
  too) and an outpost's watchtower. The game places all three from their start chunk's corner, so for
  each possible start chunk there's only one place to look per rotation (two for an outpost's tower),
  and a match there gives the start chunk exactly. Natural ground (grass, dirt, sand, snow) and the
  bell, which players take, don't count towards the match. An outpost also passed an extra 1-in-5 roll,
  which is checked too.
- **How the first piece came out.** The game rolls each structure's first piece from the seed and its
  chunk: the rotation of an igloo, village or outpost, and which town centre a village gets. Both are
  recorded and checked, about 4 more bits per village and 2 per igloo or outpost. Abandoned (zombie)
  villages aren't a separate structure: they're ordinary villages whose centre came out as a zombie
  variant (about 1 in 51 in plains), placed by the same rule, so they count like any other. Their
  centres differ from the normal ones by only a few path blocks, so a centre counts as "this design,
  normal or abandoned".
- **Mineshafts.** Every chunk rolls a 1-in-250 chance for one, from the seed and the chunk's
  coordinates, and the game starts each with a room whose corner is exactly 2 blocks into the start
  chunk: a flat band of cave air 3 high over 8 to 13 blocks each way, with a dome of air on top. A
  room counts when that band is there at the corner, on a mostly solid floor, with walls just outside
  its near sides, the dome open above its middle (a room a player dug has a flat ceiling there) and
  mineshaft woodwork, rails or cobwebs around it. Every mineshaft has exactly one such room, so
  several rooms in what looks like one huge network are separate mineshafts whose corridors ran into
  each other (they sprawl up to about 10 chunks, so that's common). The room's width along x and z
  (8 to 13 each) is rolled from the seed too, so it's measured and checked: a room that isn't really
  a mineshaft's start has the wrong size 35 times in 36, and a real one adds about 5 bits. (Chunks
  from before 1.18 rolled one more number first, so there only the mineshaft itself counts.) The client gets the blocks underground with every chunk, so
  you don't need to go down. Each is worth about as much as a village, they're everywhere, and the
  same rule placed them in chunks from 1.12 on. They only check seeds rather than narrow the low bits,
  so they need at least one temple, igloo, outpost, a few villages or the End pillars alongside.
- **The End's pillars.** The game shuffles the ten pillars' heights with a 16-bit number from the seed.
  Each pillar was topped with bedrock at its original height, which can't be mined in survival, so the
  bedrock gives its exact slot even after the obsidian around it is gone (and respawning the dragon
  rebuilds the pillars exactly). Where the bedrock is gone too, the pillar's width under the island
  (which nobody mines) still narrows it down: all ten by bedrock pin the number exactly (16 bits), all
  ten by width alone leave about 5 options (13.7 bits). If a server's End turns out to have its own
  seed, cracking tries again without the pillars and says so.
- **Low 48 bits.** Structures pick their chunk inside a region with Java's 48-bit random generator,
  seeded from the seed, the region and a per-structure salt. Each temple, hut or igloo position fixes
  some low bits outright (24 = 8 x 3 positions per axis: 3 bits per axis), a village 1 bit per axis
  (26 = 2 x 13), so the low 20 bits are brute-forced against all of them, then the remaining 28 bits
  for each survivor (`seed/SeedSolver`).
- **Top 16 bits.** Structures never use them. The server sends a hash of the full seed (the first 8
  bytes of its SHA-256, which the client uses for biome blending); all 65,536 options are hashed and
  compared.
- **Checked twice.** The result is re-checked against every recorded structure with the game's own
  structure placement code before it's reported.

**Misread structures.** If no seed fits every structure, it first allows up to 2 misread mineshafts
(or other clues that only check a seed: buried treasure, an outpost's roll, how a first piece came
out), which costs little, then looks for a seed that fits all but up to 3 of the structures (needs a
few more structures than an exact fit), takes the first whose top bits match the
hashed seed, and sets aside the structures that don't fit, saying which. Once the seed is known, a
newly recorded structure that doesn't fit it is ignored straight away. If you already know a
server's seed, enter it as **Known seed** instead.

How much it takes depends on the mix. In testing: 2 pillager outposts, 1 village and the End pillars
(read by width only) gave the seed in under a second, and so did 1 outpost, the End pillars and 3
mineshafts; 4–6 villages with a couple of temples or igloos usually do; temples alone vary by seed,
from about 6 to 8. The structures' information partly overlaps (what they say about the seed's high
bits is correlated, and some sets of positions pin down the low bits much less than usual), so the
module waits until it estimates there's enough, checks the real size of the search before starting
it (and asks for another temple, igloo or outpost if it would take more than a minute or so), and
the hashed seed settles whatever few candidates are left.

**Minecraft 26.4 and later.** The game no longer sends any world seed to the client, so the server's hashed
seed is not there to check against. Seed Cracker still finds the 48-bit structure seed (enough to predict
structures) when the recorded structures leave one candidate, and singleplayer still knows the full seed.
The top 16 bits of a multiplayer seed can't be found or confirmed, and Allow misreads is off there.

**Why not dungeons.** Since 1.18, features like dungeons are placed with a different random
generator (Xoroshiro) seeded from the full 64-bit seed, which can't be run backwards the way the
structures' generator can, so a dungeon can only confirm a seed, not help find it. Dungeons in chunks
generated before 1.18 would work, but that needs the version that generated them. Actions in the
dashboard: Crack now, Copy seed, Forget this server.

### Servers with their own structure salts

Spigot and Paper let a server replace each structure type's salt (`seed-village`, `seed-desert`,
`seed-igloo`, `seed-jungle`, `seed-swamp`, `seed-outpost`... in `spigot.yml`, plus Paper's
`seed-buriedtreasure` and `seed-mineshaft`), a common way to protect a seed. Then where each type's
structures land only says something about *seed + that type's salt*, so types don't agree with each
other and nothing fits the game's own settings. With **Custom structure salts** on (recommended), the
cracker then tries again with each type on its own unknown salt (`seed/SaltSolver`):

- **Anchors.** Those settings never touch the End pillars, how a structure's first piece came out
  (the rotation of an igloo, village or outpost and a village's centre), an outpost's extra roll, or
  a mineshaft's room size (or, unless `seed-mineshaft` is set, where mineshafts are). Those tie the
  structures to the seed itself.
- **Per type.** Each type with enough finds is cracked on its own as *seed + salt*.
- **Listing seeds.** The End pillars fix 16 of the seed's low 32 bits. With them and one cracked type,
  each pillar-allowed low half gives exactly one seed (about 65,000 to check). With the pillars alone
  it's about 4 billion, checked in 15–25 seconds. The anchors drop almost all of them, and the
  server's hashed seed picks the full seed from what's left, as usual.
- **Salts.** With the seed known, each type's salt follows from its finds (about 4–5 of a type pin it
  down), and is worked out again as more are found. Chat lists which types have custom salts and the
  setting each comes from, whether mineshafts have their own salt, and whether the hashed seed looks
  fake.
- **Predictions.** Predicted structures on the map use the salts found. Types whose salt isn't known
  yet aren't predicted (strongholds are, they don't use a salt).

**What it takes.** The End pillars are effectively required. A type's own positions barely pin down
the top 13 or so bits of its *seed + salt* (pyramids, huts, igloos and outposts pick their spot with
`nextInt(24)`, villages with `nextInt(26)`, and values 3·2^35 or 13·2^35 apart place them almost
identically), so even a dozen of one type leave dozens of possibilities, each worth 4 billion seeds
without the pillars. Beyond the pillars, about 20 bits of anchors: 2 mineshafts with their room sizes,
or a handful of villages, igloos and outposts. In testing, on a server whose datapack changed the
salts of villages, pyramids, igloos, huts, jungle temples and outposts, the End pillars, 7 villages,
an igloo, 2 outposts, a swamp hut and 3 mineshafts gave the exact seed and the village salt. The
outpost salt followed after 3 more outposts. Offline it also found the seed with Paper's mineshaft
salt changed (from the rooms' sizes).

Servers whose terrain doesn't come from Minecraft's own generator can't be cracked this way.

## Map

Press M. Drag to move, scroll to zoom toward the cursor, Space to jump back to yourself, Tab for
the sidebar, G for the chunk grid. Right-click anywhere to add a waypoint, center or copy
coordinates; right-click a base, stash or structure to highlight it in the world, mark it
explored, or forget it. The sidebar lists everything found (closest first) and your waypoints,
which you can rename in place.

The **Route** tab plans an elytra flight: pick Goal, Path or Area and click the map (picking a tool turns
**Draw** on; the Draw chip turns it off again when you want clicks to pan). Right-click has Fly here and
the same choices too. The plan is drawn over the
map, kept with it per server and dimension, and **Fly it** starts Elytra Fly on it, closing the map
so the flight can be seen. See [Elytra Fly](#elytra-fly).

### Predicted structures

With the world seed known (always in singleplayer; in multiplayer from Seed Cracker, found or entered
as Known seed), the map can show where structures generate, as outlined markers. Turn on **Show
predicted** in the Map module (or the Predicted chip on the full map) and pick which kinds: villages,
temples, huts, igloos, outposts, monuments, mansions, ancient cities, trail ruins, trial chambers,
ruined portals, shipwrecks, ocean ruins, strongholds, fortresses, bastions and end cities.

They're worked out with the game's own world generation code, built on the client from its built-in
registries and the vanilla tag and template files in the game jar: structure placement and frequency
rules, the biome sources and terrain noise, each structure's own placement checks (biome, and terrain
height where it needs flat or high ground), the stronghold rings, and where a jigsaw structure's start
piece lands. In testing every prediction checked matched `/locate` (villages, desert pyramids,
outposts, monuments, trial chambers, strongholds). Predictions are only right for servers with
vanilla world generation settings, and a structure that's already been found shows as found instead.

### Minimap

A square map with a light frame (or your theme's accent, or none), N/E/S/W on its edge (turning with
the map when **Rotate with you** is on), mob dots (hostile red, others green), other players' names,
waypoints off the map pinned to its edge, and lines underneath for coordinates, biome, facing and
Nether/Overworld coordinates. **Zoom** goes from 0.125x to 8x, and **Zoom in key** / **Zoom out key**
step through it (the zoom shows briefly in the corner).

### Structure detection

Block counts only pick out candidates; nothing is marked until the structure's actual layout is
confirmed, so player builds made of the same blocks (prismarine farms, nether brick or purpur
bases, decorative portals, TNT traps) aren't flagged:

| Structure | Confirmed by |
| --- | --- |
| Desert pyramid, jungle temple, swamp hut | A marker (the floor's blue terracotta, the lever puzzle's sticky pistons, the cauldron by the crafting table) at the exact spot in its start chunk that the game's code puts it, for one of its four orientations. |
| Stronghold | The portal room's full ring of 12 end portal frames. |
| Ocean monument | Dark prismarine and sea lanterns only at the monument's height (y 39-61) and inside its 58-block square, under water at sea level. |
| Nether fortress | Its blaze spawner, or a stretch of its standard bridge: a 5-wide double deck with walls on both edges and open air above. |
| End city, bastion, ruined portal | A match against the game's own structure templates (read from the game files): most of a piece's blocks in exactly the template's positions, in one of its 8 rotations and mirrorings. Ruined portals also need their stone-brick trim in place and no lit portal. |
| Trial chamber, ancient city, end gateway, geode, archaeology | Blocks that can't be obtained in survival (vaults and trial spawners, reinforced deepslate, gateways in bedrock, budding amethyst, suspicious sand and gravel). |

Large structures (trial chambers, ancient cities, fortresses, bastions, end cities) are seen piece by
piece, and their pieces can be 100+ blocks apart. When the seed is known (singleplayer, cracked, or set
as Seed Cracker's Known seed), each one's marker goes on the structure's start, worked out from the
seed, so every piece of it gives the same marker. Without the seed, a second trial chamber marker
needs to be at least 160 blocks from the first.

The Map module's dashboard page has **Rescan structures** (check loaded chunks again) and **Forget
structures** (drop every structure marker on this map and rescan), for clearing markers left by
older versions.

## Bedwars Intel

Collects what the client sees of a BedWars1058 match while the module is on: the sidebar team lines and next event, chat
lines (bed breaks, kills, final kills, team outs, purchases, pickups, generator tiers, traps), tab-list names and team
prefixes, every player in render (team, exact worn armour and held items in both hands, gear tiers, enchantments,
health, position, facing), you, bed blocks found in loaded chunks with their defence layers, and diamond and emerald
generator holograms with their block positions, tiers and countdowns. Purchases, pickups, kills, final kills, deaths,
bed breaks and traps are counted per player, and every item seen in a player's hands or armour is kept with the time it
was seen. Movement samples track walking, sprinting, sneaking, bridging speed and roam area; health samples and
near-base time feed survival reads. Teams of 1, 2, 3 or 4 players are supported: the board reads the arena team size
from the largest roster it has seen (Solo, Doubles, Triples, Squads) and every threat, life and attack calculation uses
that capacity. Every fact keeps the time it was last seen; a player out of view keeps the last gear and position seen
with their age. Facts are never invented: lines that don't match the known formats are ignored, and an unknown value
shows `?`. The player inventory is the one labelled estimate: it compares what the player received (purchases and
pickups, with standard block pack sizes as a guess when chat gives no count) with what they used (worn armour and
equipped swords outside the carried inventory, lower gear tiers replaced by a better tier, permanent tools, and swords,
bows and loose items lost on a death). Held stacks are not treated as consumed; the exact Held slots show what is in
each hand right now. A final kill clears the carried guess. After any other death the gear reading (and with it threat
and advice) keeps only what BedWars surely gives back: armour, enchantments and shears. A sword, pickaxe, axe or fire
charge counts again once the player is seen with it. A team upgrade is listed once, at its highest level.

**How to open the sheet:** turn **Bedwars Intel** on in the module list, then press **I** in game (closed, with no
other screen open). The key is "Open Bedwars sheet": change it in the Dashboard under Client → Keybinds, or in
Minecraft's Controls screen under the Erebus category. The sheet closes on the same key and on Escape; Escape first
closes any open dossier, full-screen player view, team review or bed defence. It also closes by itself when Fireball
Deflect or Anti Void needs the camera. It needs the module on, because the module is what collects the data; with the
module off, pressing the key shows a short message saying so.

**Close to BedWars1058.** The parser takes the small differences other setups use: any letter case, optional
`BED DESTRUCTION >` / `TEAM ELIMINATED >` prefixes, any wording for a broken bed ("Red Bed was ... by Steve"; the
defaults are "deep fried" and "iced"), "shot"/"shoot", "slain", "fireballed", "disconnected while fighting with",
"triggered" or "set off", traps with or without a team, "bought" or "purchased", tiers as a number or Roman numeral,
tier 4 events, other check and cross marks, "(You)" in any case, holograms on one line ("Emerald III") and
"Spawning in 5s", and the bed colour aliases in both directions (light blue/aqua/cyan, lime/green, silver/grey/gray).
Sidebar lines are read with the text of their scoreboard team and with a text sent in place of the line's score, where
the plugin puts a team's tick, cross or player count on servers from 1.20.3 on; ordinary score numbers are left out.
A player's team is found from any word of the tab prefix, and beds are matched to teams by colour with the same aliases.
A server with another language or very different texts still shows nothing from those lines rather than a guess. What
players type is not taken for an event: a death or purchase counts only for a name in the tab list, and a team is out
only if the sidebar has it. Ranks in brackets around the name are read over ("[VIP] Steve", "Steve [VIP]"). A line with
other words or signs there, a tag with a digit in it (chat shows levels like that), a tag that names a team or a chat
channel, or one of a private message (`[Nick -> me]`) is ignored, and so is one about a name that is not in the tab
list, such as a nickname plugin's.

Press **I** (**Open Bedwars sheet**, rebindable) while the module is on to open the live board, which fills the
whole window and redraws every frame. It closes on the same key and on Escape; Escape first closes any open
dossier, full-screen player view, team review or bed defence. It also closes itself when **Anti Fireball** sees a
fireball on course to hit you or to burst close enough to push you, or **Anti Void** needs the camera.

- **Header and footer.** The header shows whether a match is live or the board is waiting, the mode (Solo,
  Doubles, Triples or Squads once known), the next sidebar event with its countdown, and counts of teams, known
  players, mapped beds and generators. The footer lists the map controls.
- **Tactical map.** The large map on the left frames every known point: your pulsing marker and view arrow, each
  player's team-coloured marker with their initial and facing (dimmed when their sighting is older than 15 seconds;
  dead or finally killed players keep their last known spot as a dimmed, crossed marker whose label says so), each
  team's bed in its bed colour (crossed out when broken), and every diamond and emerald generator with its tier
  (chat tier upgrades lift mapped generators too) and ticking countdown. Players link to their own bed while it stands. When the Map module has terrain for the area
  it is drawn underneath; otherwise the map uses a blueprint grid. Drag to pan, scroll to zoom around the cursor, use
  the **+** and **-** buttons, and press **F**, Space or double-click to fit everything again. Layer chips switch
  **Beds**, **Generators**, **Players** and **Grid** on and off. Hover a marker for a detail card: a player card shows
  their skill read and top habit; a bed card shows its state, layers, coordinates and attack read, and says a click
  opens the full defence. Click a player on the map to open their dossier; click a bed to open its full defence
  readout.
- **Threat readout.** The top of the right column always shows the biggest enemy threat with its score and percent
  read, plus at least one suggested action at every board size: up to 3 with reasons (Defend, Rush, Hunt, Upgrade,
  Scout <team>), using the arena team size and attack advice. Tab-list players count as likely active from the first
  seconds (at reduced weight), a bedless team's sidebar players-left count is exact while fresh, and an even early
  roster reads as an Even fight with a concrete Scout target instead of hiding behind "Scout first".
- **Team and player roster.** The right column lists your team first, then every other team in sidebar order. Each
  team card header shows its colour, bed state (standing, broken, players left, or out), threat score and bar,
  measured bed defence layers, seen player count and confidence. Click the header to open the team review; click
  its chevron to fold or unfold. Each player row shows life state, last-seen age, armour, sword, health, held item
  icon and item name, or says when only a tab-list name, chat activity or no gear was seen. Your own row is in your
  team. Click a row to open its dossier. Click a team's bed badge to open its bed defence. The roster scrolls with
  the mouse wheel or its scrollbar.
- **Dossier.** Opens over the map for any clicked player (or yourself), in two columns on wide windows: health bar,
  six equipment slots with the exact helmet, chestplate, leggings, boots and both held items, gear summary with
  enchantments, a confidence-weighted skill read (overall score, tier, gather, fight, bridge, survive and gear bars
  with the reasons behind them), habits, evidence, K / FK / D / beds / traps record, and last coordinates, distance
  from you and sighting age. The right column holds the **inventory guess**: resources, blocks, gear, tools, combat
  items and other carried items estimated from what the player received minus what they wore, equipped, replaced or
  lost on a death; every row starts with the estimated count and says what the guess is based on (for example
  "received 3, 1 equipped" or "bought 16"). Equipped and held slots stay exact. **Expand** opens a full-screen view of
  the same player covering the whole window, with health, equipment, gear, every skill bar, all known habits (no
  five-habit cap), all evidence, stats, place and every inventory-guess row with no six-row limit, in one scrollable
  page; **Collapse**, Escape or its X returns to the compact dossier or closes it. The compact view shows the first
  three habits, a count of the rest, and a pointer to **Expand** for all. A final kill clears the guess and keeps
  stats and last position. A **View team** button opens that player's team review. Hover an equipment slot for its
  item name. Inventory icons are drawn at native size, and board panels, borders and map lines are smooth and
  anti-aliased. Close with its X, or open another player's dossier.
- **Bed defence.** Click a bed on the tactical map (including your own) or a team's bed badge in the roster to open
  its full measured defence over the map. It shows its state, who broke it and when, its coordinates and sighting age,
  how many layers were measured and how many have blocks, total blocks, gaps and cells with a fill bar, material
  totals, and every layer with its own block and gap counts, fill bar and each block type with its icon and count. A
  bed whose defence was not measured yet says so; a broken bed keeps its last measured defence with a note. Scroll
  with the mouse wheel; close with X, Escape or another selection.
- **Team review.** Opens over the map from any team header or the dossier's **View team** button: team skill score
  and tier with confidence, bars for gather, fight, bridge, survive and gear, habits, strengths and weaknesses, and
  a scrollable column with an attack advice card for enemy teams (Good attack, Even fight, Risky, Avoid, Scout first
  or Eliminated, with a score from 0 to 100 and reasons that compare your team's skill and gear with theirs), a
  member list with each player's life state, skill and gear, plus team upgrades, gear averages, special items,
  resources, purchases and match record. Your own team shows its cards without attack advice. Click a member to open
  their dossier. Close with its X or open another team.
- **Right now.** Under the map, a table with one row per team that shows how things stand this moment. **In** is how many
  players are still in the game (yellow while one of them is dead and about to respawn). **Bed** is what covers it, from
  the inside out, or that it is broken. **Break** is how long the quickest way through that cover takes with the best
  tools in your hotbar, digging in from below included; for your own bed it is the time someone with iron tools needs.
  **Nearest** is their closest player and how far away they are, or were when last seen, with the age. The line along
  the bottom warns of enemies within 20 blocks of your bed and counts down to the next diamonds and emeralds. Click a
  row to open the team, its bed cover or its nearest player. **Show events** turns the panel into the list of what
  happened, newest first.
- **On the HUD.** The **Bedwars** element shows the same rows and warnings while you play, whenever a match is on. Turn
  off **Nearest player** or **Alerts** in its settings, or hide it on the HUD page.
- **How current it is.** Players are read 10 times a second, the sidebar 4 times and generators twice; bed covers are
  measured again every second and as soon as a block near one changes. Someone out of your render distance can't be
  seen, so their row keeps the last sighting and says how old it is.

- **Settings.** **Scan radius** (128 blocks), **Defence depth** (4 layers), **Forget after** (0 = never, minutes;
  final kills are kept until the match ends).
- **State.** The unit tests cover the text parsing with BedWars1058's own default lines and its variants, the model,
  team colours, gear and defence and the full defence report, item catalog, the inventory guess, skill estimates and the
  full habit list, team review and attack advice, early threat from tab-list rosters, 1 to 4 player team sizes, threat
  and suggestions, map fitting and zoom, event wording and the close rules. The live table, its clicks and the HUD element
  were checked in game with a made-up match. The board layout, map zoom and fit, roster
  clicks, dossier, team review and hover card were checked in a development client with sample data earlier; the
  inventory guess, early threat readout, full-screen player view, bed defence overlay and smooth shape/line rendering
  are pending a visual check. The collector and board have not yet been checked in a real BedWars1058 match on the test
  rig.

## Bed ESP

Shows beds through walls. The module scans the loaded chunks around you (one slice per tick, within a small time budget)
for bed blocks and keeps them as long as they exist: a broken bed leaves the list at once. It starts looking as soon as
it is switched on or the world changes, every second for the first five, then every five seconds. Each bed gets a box or
corner brackets in its team colour (red bed = red, light blue = light blue, and so on), an optional tracer from your
crosshair, and a label with the bed colour, the distance, and — when Bedwars Intel is on and knows the team — how many
of the measured defence layers have blocks in them. **Enemy beds only** hides your own team's bed (box and label) when
Bedwars Intel knows your team.

- **Settings.** **Box** (Box, Corners, None), **Fill**, **Tracers**, **Line width**, **Labels**, **Range**
  (128 blocks), **Enemy beds only** (off).
- **State.** The unit tests cover the box, colours, labels, aliases, visibility and when it looks; the in-game check is
  still to be run.

## Freecam

Detaches the camera so you can fly it around (WASD, jump and sneak for up and down, sprint for
2.5x speed) and look with the mouse, while your player stands still. It only changes what's
rendered and where your movement keys and mouse go: nothing about your player's position,
rotation or packets changes, so the server sees you standing where you are.

- **Freeze player**: your movement keys stop reaching your player, as if you let go of them.
- **Block clicks**: attack and use clicks do nothing while the camera is out, so you don't hit or
  use whatever your real player happens to be looking at.
- **Keep entities visible**: players, mobs and items near your player stay drawn however far the
  camera goes.
- **Spectate mode**: the camera stays inside loaded chunks and within a distance of your player,
  and follows you if the server moves you.
- It turns off when you take damage (optional), and pauses the combat modules while it's on.

Nyx's silent rotations and movement-packet freezing were left out (they change what's sent), and
the player is no longer pinned in place against knockback, which would put the client out of step
with the server.

## Cape

Gives you an Erebus cape in the colors of the theme you picked: the Erebus logo, the slanted E with its ember and the
EREBUS wordmark as the client draws them, on the theme's background inside a line of its accent, and a gradient between
the theme's two accent colors on your elytra. It changes as soon as you change the theme, and the legacy side
uses its own theme.

- **Over your own cape** (on) shows it in place of a Minecraft cape you have. Off, your own cape stays.
- **Only you see it.** Your game draws it into its own picture of your skin, and nothing is sent. Other players, Erebus
  users too, see your normal skin: showing it to them would need a server that tells clients who uses Erebus.
- The game's own **Skin Customization > Cape** option still has to be on, as for any cape.

## Better visuals

Purely cosmetic extras drawn on top of what each module already shows. They never change what a
module does, what it sends or when. Turn them all off with **Better visuals** on the dashboard's
Client page, or one module at a time with its own **Better visuals** setting (in its Visuals
group). Both are recommended.

| Module | What it adds |
| --- | --- |
| Safe Anchor, Anchor Aura | The step the sequence is on, colour-coded at the anchor (placing, charging with its four charges lit up, shielding, detonating), the shield block still to come, the blast radius with a ripple as it goes off, an arc to where it's aiming, and the opponent it's for with the damage the spot should do. |
| Auto Pearl | A label over the landing with its flight time and the distance to your opponent from there, and the fall for a smash. |
| Pearl Catch | A line to the catch point and a label with how many ticks and how high it is. |
| Anti Crystal | Brackets on each dangerous crystal spot (red when it could kill you, orange with a ring for a crystal already standing), a label on the worst one with its damage and what's being done about it, a soft glow on the obsidian about to go down, and the arc the raised shield covers. |
| Crystal Aura | Brackets on the locked spot, the crystal with points circling it, the blast radius, the obsidian it's placing, and the opponent with the damage to them and to you ("kill" or "pop" when it would, and "in Nt" while a break waits out their hurt time). |
| Storage ESP | A shape for each kind of find: brackets and a ring over the lid of chests and other storage, a spinning cage around spawners, sparks circling ender chests and enchanting tables, a pulsing ring on shulkers, halos over villagers, rising embers over furnaces. Beams and labels over each base or stash it marked. |
| Player Blocks | The closest placed blocks glow softly instead of a flat fill. |
| Aim Assist | Brackets around the target, the point it's aiming at, a guide line from your crosshair and a label with name, health and distance (and a projectile's flight time), and the opponent's likely movements during a shot (Show predicted paths); pink while tracking, green on target. |
| Old Chunks | Posts at the corners of nearby old chunks, with a slow sweep across them. |
| Logout Spots | A ghost of the player where they logged out, with a halo. |
| Light Finder | Lights glow with a soft halo, marked areas get a beam and a label with what was found, and new lights pulse. |
| Activity Radar | Events ripple out as they happen, busy machines pulse, and bearings to global events are drawn as long rays. |
| Player ESP | A ring under each player that shows their health, and a gold burst when someone pops a totem. |
| Freecam | While the camera is out: a halo over your body, brackets around it and a line back to it. |
| Map | A beam and a label over each structure found nearby. |
| Seed Cracker | The start chunk of each structure it recorded nearby, outlined with what it is, and a label on each End pillar with what it read. |

## Light Finder

Light is one of the clearest signs of a player: almost nothing underground gives off light on its own, and
nobody digs a tunnel or a bunker without lighting it.

- **Lights.** Every light-giving block in the chunks you have loaded is sorted into natural or
  player-made. Natural: lava, fire, magma, glow lichen, glow berries, sea pickles, amethyst, sculk and
  the like; glowstone, shroomlight and lanterns in the Nether; End rods in the End; the wall torches
  mineshafts hang on their support beams. Lights natural structures also have (torches, lanterns,
  campfires, candles, sea lanterns, copper bulbs, End rods) are excused near villages, strongholds,
  trial chambers, ancient cities, bastions, End cities, monuments, outposts and mansions, recognised by
  their give-away blocks, illagers or the Map module's structure marks. Glowstone, froglights, jack
  o'lanterns and redstone lamps never generate in one, so they always count.
- **Light levels.** The client already has the block light of every loaded chunk. Air that's
  underground or under a roof and lit at least to **Min light** is counted unless something natural (or
  excused) explains it: light drops by one per block, so a source of brightness e only explains a spot
  lit to L within e − L blocks. A chunk is only judged once its neighbours have been read too, since
  light crosses chunk borders. A large unexplained lit volume is a base or a tunnel network even when
  the lights themselves are few or hidden.
- **What stands out.** Lit furnaces, smokers and blast furnaces (they go out on their own, so someone
  was smelting), beacons, conduits, lit nether portals, charged respawn anchors and enchanting tables
  count for more, and any light above the Nether roof is flagged on its own.
- **Live.** When the server tells you a light was placed (or a furnace lit) more than a few blocks from
  you, you get an alert, and the light pulses with a label for a minute: someone is working there right
  now, often out of sight underground.
- **Marked and alerted.** Chunks with enough lights (**Min lights per chunk**, beacons and furnaces
  counting for several) or enough unexplained lit space (**Min lit blocks per chunk**) are marked: the
  lights get outlines in their kind's color and the lit space is shaded. Neighbouring marked chunks form
  an area; a big enough one ("Lit area", "Active base" with a lit furnace, "Nether roof base") is
  alerted, written to `erebus/finds.txt` and marked on the map like Storage ESP's finds.
- **Filters.** Each kind of light can be turned off, and **Ignore near spawn** and **Ignore highways**
  skip the places on old anarchy servers where everything is player-made or travellers light the way.

In testing: a sealed room underground at y 9 with six torches and a lit furnace was found as an
"Active base" (7 lights, 171 lit blocks) from 16 blocks away through the rock, while the lava caves and
the mineshaft around it, the spawn area with a trial chamber under it and a desert village at night
weren't flagged; a glowstone block placed 18 blocks away raised a live alert, a torch placed in the
village didn't.

## Activity Radar

The server tells your client about a lot of what happens around you, with exact coordinates and
whether or not there's rock in the way. Activity Radar listens and puts it on screen:

- **Within 64 blocks** (level and block events): dispensers and droppers firing, crafters, pistons,
  note blocks and bells, spawners spawning (a player is within their range), chests, ender chests and
  shulker boxes opening, anvils, grindstones and smithing tables being used, End portal frames
  filled, and blocks being broken (with what was broken; leaves, crops and the like left out).
- **Anywhere you have loaded** (block changes, your whole render distance): redstone switching
  (powered rails, repeaters, comparators, lamps, observers, hoppers, dropper triggers, redstone wire),
  doors, trapdoors, gates and barrels opening, levers and buttons, and blocks being placed that the
  world doesn't place on its own (lava meeting water is left out). Daylight sensors, sculk and
  redstone ore, which switch by themselves, are ignored.
- **Minecarts** moving with nobody in them, as far as the server sends them.
- **Across the dimension**: a wither spawning, the dragon dying or an End portal opening is told to
  every player in the dimension, placed 32 blocks from them in its real direction. Each one is a
  bearing; a source that repeats (a wither farm) is placed where bearings taken from different spots
  cross, and marked on the map.

Activity close together is grouped into a spot with a label: what's going on, how many events a
second, how regular (a clock's frequency) and how deep underground. A spot where someone is at work
(storage opened, a block broken or placed, a door, lever or workstation used) is alerted as
"someone is there now"; a spot running faster than **Machine rate** is alerted as a machine. Anything
within **Ignore near you** of you is your own doing and left out.

**What mobs and the world do is left out**, so a spot means a person (or a machine someone built):

- blocks broken by mobs: a sheep eating grass, zombies and vindicators breaking doors, the wither, a
  ravager, silverfish coming out of stone, an arrow shattering a pot, a boat over a lily pad; and
  blocks that break or grow by themselves (flowers, saplings, mushrooms, vines, berries, frogspawn,
  sniffer eggs, snow and more, on top of leaves and crops);
- doors, trapdoors and gates opened by villagers, illagers, piglins or zombies, or flung open by a wind
  charge. Mobs are only sent to you so far out (less than your render distance on most servers), so
  past the farthest one you've seen, a door only counts with a player next to it;
- pressure plates and tripwires set off by a mob, an item or an arrow (and the lamps, doors and
  dispensers they set off, like a jungle temple's arrow trap), and the plate's release;
- wooden buttons and targets hit by arrows, levers and buttons hit by wind charges, lightning rods
  struck by lightning, bells rung by villagers or arrows, chests opened by copper golems;
- blocks an enderman puts down, an anvil or other falling block landing;
- a resting minecart shoved by a mob: a cart has to keep rolling for 4 blocks before it counts;
- a spawner spawning because of you: it needs a player within 16 blocks.

In testing: an observer clock driving a dropper in a sealed room 56 blocks underground was alerted
from 32 blocks away ("15 redstone, 2 dispenser, 1.7/s"); a door, a lever, a broken wall block and a
placed block from 30 blocks away each raised "someone is there now"; a wither spawning 60 blocks
away gave its direction, and a second one heard from another spot was placed at exactly where it
spawned; a minecart on rails was followed along its track.
Against the world: 16 lambs grazing a pen 18 blocks away ate 21 grass blocks in a minute and
nothing was flagged; a door opened next to a villager, a door a wind charge flung open, a door opened
next to a husk, a plate with an item or a husk on it (and the lamp it lit), a wooden button an arrow
was shot into, a cart shoved across the floor and a falling anvil landing were all left out, while
the same door, button and a broken block with nobody near were still flagged.

What reaches you depends on the server: these are vanilla ranges, and plugins can trim them (a server
can also turn global sound events off).

## Player Blocks: what counts as natural

Player Blocks flags two things: blocks the world never generates (concrete, shulker boxes, mineral
blocks, redstone parts...) and building materials (planks, glass, terracotta, packed ice, snow
blocks...) where nature wouldn't put them. To keep the second list honest it checks, for each block:

- **The biome, and the biomes a few blocks around it.** Each block's biome is picked with some jitter
  at biome borders, terracotta bands and snow run a little past them, and icebergs spill out of
  frozen oceans onto the shore, so terracotta counts as natural within 8 blocks of a badlands biome
  and ice within 16 of a cold one. Mossy cobblestone is natural in old-growth taiga (its boulders),
  cobblestone touching lava or water is natural (they flowed together).
- **Whether the chunk's surroundings have loaded.** The client reads a chunk it hasn't got as plains,
  and a village's outer houses can be in view while its bell isn't, so building materials are only
  judged in chunks with everything within 2 chunks loaded (at the edge of your render distance they
  wait until you come closer).
- **Natural structures, at the right height.** Villages, mineshafts (by their supports: fences two
  high with planks across, which also finds badlands mineshafts at the surface), strongholds,
  ancient cities (deepslate bricks and tiles together), trial chambers, temples, igloos, ruins,
  bastions, End cities and mansions (by their illagers) excuse building materials around them, but
  only within 24 blocks of the height they were found at: a base on the surface above a mineshaft is
  still a base.
- **Never-natural blocks that structures use anyway**, found by reading every structure the game
  has: trial chambers' white and red concrete, ancient cities' redstone blocks, comparators, targets
  and note blocks, mansions' diamond and lapis blocks, damaged anvils in mansions and trail ruins,
  bastions' quartz and End cities' ender chests. Each is only excused near its own structure.

In testing on a dedicated server, the badlands, eroded and wooded badlands (and a badlands
mineshaft), frozen ocean icebergs, ice spikes, snowy slopes over a trial chamber and old-growth
taiga showed nothing, where before they showed hundreds of terracotta blocks, packed ice and
concrete; orange terracotta, packed ice and snow blocks placed in plains above a mineshaft were
flagged.

## Player ESP

Every other player within range gets a box (or just its corners), a tracer and a name tag that stays
sharp at any distance (drawn as HUD text). The tag can show health, distance, ping, what they hold
(and whether there's a totem in their offhand), how many armor pieces they wear (and if one is about to
break), totem pops this life and coordinates. Colors go by distance (red close, green far), health or
their team color; names on the **Friends** list get their own color, and **Ignore bots** skips players
missing from the tab list. Pops are counted from the event the server sends when a totem is used, and
reset when the player dies. With Better visuals, a ring under each player shows their health and a gold
burst marks a pop. Ported from Nyx; Nyx's on-screen player list is the existing Nearby players HUD
element.

## Trajectories

With a projectile in hand, this draws where it will fly, following your view every frame. It covers
bows (the arc grows as you draw), crossbows loaded with arrows, tridents being charged, ender pearls,
snowballs, eggs, splash and lingering potions, experience bottles and wind charges. The path is
simulated tick by tick with each projectile's own gravity and drag (including water), plus your own
movement for everything but a crossbow's arrow (the game doesn't add it there), and it stops at the
first block or mob in the way, within **Length** (where they stand now; **Entity hits** off
sees it through to the block). The **Impact marker** marks the landing point on the face it would hit,
and **Hitbox highlight** boxes the mob or the block it would hit. It is hidden in Freecam, where the
camera is away from your player. A fishing rod and a firework-loaded crossbow are left out: the bobber
is pulled back by the rod, and the rocket flies itself.

- **Multishot:** a crossbow with the enchantment has one arc per arrow it will shoot, fanned 10° apart
  (the first straight ahead, then alternately right and left), the way the game splits the shot. The
  arrows still out on the crosshair line up before the shot is taken.
- **Other players:** every other player's shot is drawn too, dimmed, from their own hand, view and
  movement: what they are holding and where they are aiming it.
- **Projectiles in flight:** the arrows, tridents, pearls, snowballs, eggs, potions, bottles and wind
  charges already in the air are flown on from where they are with the speed they have now, so you can
  see where a shot in the air is heading. Arrows stuck in blocks have no arc.
- **Preview before ready:** while a bow, crossbow or trident is held but not drawn, loaded or thrown
  yet, this shows the full-strength arc, dimmed, so the shot can be lined up first. It stays dimmed
  through the first ticks of a draw that the game wouldn't fire yet (a bow under a tenth of its power,
  a trident charged for less than half a second).
- **Line:** **Color**, **Line width**, **Length** in ticks (20 = one second) and **Through walls**. The
  far end of the arc fades out.

## Auto Mend

Throws experience bottles for you and stops the moment the XP already in the air and on the ground
will finish repairing your mending gear (armor you wear and what you hold), so no bottle is wasted.
Every bottle is a real press of the use key; looking down is simulated mouse movement.

- **Activation**: *Hold use* takes over while you hold right-click with bottles (looking down, by
  default): it does the clicking and holds back the game's own repeat, and once your gear is covered
  holding longer throws nothing more. *While enabled* (bind it to a key) picks the bottles from your
  hotbar, looks straight down, throws until your gear is repaired, then puts your slot and view back
  and turns itself off, with a message saying how many it threw. **Turn speed** (25–900 °/s by default)
  is the turn down and back, easing from its high end to its low end as it arrives.
- **Click rhythm**: the click speed wanders between the two ends of its **CPS** range (default 9–13),
  picking a new value to drift towards every **Speed change** seconds, and every gap gets **Jitter**
  (Gaussian, in ms) on top. **Max per tick** caps how many bottles go in one game tick.
- **Stop when repaired** counts what's on its way two ways: the orbs it can see and in line of sight,
  and its own tally of the bottles it threw minus what's been absorbed since. A bottle in the air
  counts at the least it can give (3 XP) until its orb is visible, and visible orbs count at their
  exact value, so the repair bar and the stop can't call the gear repaired before it really is. The
  orbs alone undercount, because the game merges orbs near each other and doesn't tell the client by
  how many. **Extra bottles** throws a few more on purpose.
- **Better visuals**: a repair bar under the crosshair with your gear's durability, the XP on its
  way, how much is still needed and the current click speed.

In testing, a diamond chestplate and leggings needing 360 XP were fully repaired at an average of
10.7 clicks a second with gaps from 33 to 190 ms; slot and view went back to where they were.

## Auto Totem

Keeps a totem in your offhand, as you would by hand (ported from Nyx's Smarter AutoTotem):

- **Real input only.** With a totem in the hotbar: its number key, your swap-hands key one tick later
  (the slot change has to reach the server first, or it would swap what you held before), then back to
  your slot. Otherwise: your inventory key, the cursor moved over a totem (eased, landing somewhere on
  the slot rather than its exact centre), your swap-hands key on it, and the inventory key again, each
  after its own short random pause. Keys go through the game's own key handler, so the inventory gets
  them exactly as from the keyboard.
- **Timing.** A new random reaction time for every refill, between the two ends of its **Delay** range,
  with part of your ping taken off (your key press reaches the server that much later anyway), a
  separate, shorter **After a pop** range right after a pop, and no delay at all below **Instant below**.
  The inventory's own **Open pause** and **Close pause** are ranges too.
- **Smart mode** only swaps a totem in when it's needed: an empty offhand, low health, a pop, or danger.
  Danger is an end crystal, a charged respawn anchor (outside the Nether) or a bed (outside the
  Overworld) close enough to take most of your health by the game's own explosion maths, a fall that
  could, or a player within 5 blocks coming down at you with a mace. Danger skips the delay and takes
  the fastest way.
- **Where from.** Inventory first keeps hotbar totems for emergencies; **Keep hotbar slot** keeps a spare
  in a chosen **empty** slot, so the fast way is ready when it matters. A slot holding a sword or anything else is left
  alone rather than swapped into the inventory.
- **When the spare is refilled.** Two ways:
  - *Along with the offhand.* Once the inventory is open for your offhand's totem, the spare goes in on the same visit,
    and so does Anti D-Tap's. That takes a few ticks more per totem and no second opening or reaction time.
  - *On its own,* also during a fight, but only when the inventory cuts nothing short (`combat/SpareTotem`): not until
    1.5 seconds after your last hit, missed swing at someone near, crystal or anchor (by hand or by a module), not while
    Safe Anchor's key is held, not while Crystal Aura has a spot, and not while you have crystals in your hotbar or
    offhand and an opponent is where one would do 6 damage or more, on obsidian or bedrock you can reach and see. It
    also waits while you eat, are in the air, or are about to take a blast or a fall you might not survive.
- **The cursor is held while it works.** In your inventory the cursor is locked to the spot it moved to and your
  own mouse movement is pulled back until the swap is pressed (and, if it opened the inventory itself, until it
  closes it), so a twitch can't drag the hover onto another slot and have swap-hands land on the wrong item. If it
  was your own inventory that was already open, the cursor goes back where you had it afterwards. If something ends
  up on the cursor mid-swap (you clicked a slot), it backs out and closes the inventory it opened instead of pressing.
- **Your keys can't move your items while it works.** In an open inventory a number key swaps the hovered slot with
  that hotbar slot, so pressing 3 to pull your sword out mid-swap used to move the sword into the inventory. From the
  moment it opens the inventory until it's done, your number keys, swap-hands, drop, pick and mouse clicks are kept
  off it (Escape and the inventory key still close it), and a number key you pressed is picked as soon as the
  inventory closes: press 3 and you're holding the sword in slot 3 when it's over.
- **Inventory opacity** (100%) sets how visible the inventory is when Auto Totem opened it, so you still see the fight
  behind it: the background, slots, items, your player and tooltips all fade together, and 0% hides it. It only changes
  how it looks: the inventory is open all the same, so your mouse doesn't turn you until it closes. An inventory you opened yourself always looks normal (`gui/ScreenFade`, `mixin/ScreenFadeMixin`).
- **Pop alerts** say how many totems are left.

## Anti D-Tap

A double pop (d-tap) is two crystals in a row: the first pops the totem in your offhand, the second comes
the moment your hurt time is over, about 10 ticks later, and kills you before a refill gets there. Anti D-Tap
keeps a second totem in a hotbar slot (**Totem slot**, 9) and picks it for that second crystal:

- **The hand's totem pops first.** The game spends a totem in the main hand before the one in the offhand.
  So with a totem in your offhand it picks the hotbar one for any blast that would pop you, and the offhand
  one is still there for the next crystal. A blast that can't pop you is left alone then, so your hand stays
  yours. With no totem in the offhand it picks at **Danger damage** (8) too.
- **What it reacts to.** A crystal standing within an opponent's reach (at once), a base an opponent holding
  a crystal is looking at (after **React**, 0 to 50 ms), and the follow-up: for 16 ticks after a pop of
  yours, or after a hit that left you where one more like it would pop you (with an opponent holding a
  crystal), it holds the totem whether or not anything shows the next crystal coming. A d-tap places and
  hits the second crystal within a tick or two, too fast for a switch made when it shows up.
- **Keep it stocked** refills the slot by the same rule as Auto Totem's spare: together with your offhand when Auto
  Totem opens the inventory for that, and otherwise only while you aren't attacking and have no good spot to crystal.
- **Back to your slot** a few ticks after the danger has passed (**Switch back after**). If it took the hands
  from another module, that is the slot you had before that module picked its own. A slot you pick
  yourself is never undone. With **Take over when lethal** on, a lethal hit does not take the hands from an active
  Block Clutch (Auto Totem and Auto Pot are left alone as before).

In a test at about 240 ms round trip, with Auto Totem off: two crystals 2 blocks away, each hit about 2 ticks
after it appeared and 0.5 s apart, killed you 3 times of 3 before (the hotbar totem was never picked). Now you
live through 5 of 5, and through every gap tried from 0.3 to 1.2 s. With the opponent looking at the base
first, the hotbar totem is in your hand before the first crystal, and that one pops instead of the offhand's.

## Auto Pot

Throws splash potions at your feet for you: Instant Health when your health gets low, and the buffs
you tick (Strength, Speed and Fire Resistance by default; also Regeneration, Resistance, Jump Boost,
Invisibility, Night Vision, Water Breathing, Slow Falling) when they run out or are about to. Only
splash potions are ever used: drinkable and lingering ones are left alone.

- **Real input only.** The camera turns down by simulated mouse movement, the potion's slot is
  picked with its number key, each potion is thrown with a use click, and afterwards your slot and
  view go back where they were (moving the mouse yourself cancels the turn back). The slot is picked
  as the camera starts down, so the two overlap, and it throws as soon as the view is past **Throw
  from** (80°) on its way down. Each further potion's slot pick and throw go out in the same tick (the
  game sends your slot before every throw), one potion a tick, with the camera held down meanwhile.
- **Look back at them** (on). If a player was in or near your crosshair (within 10°) when the camera
  went down, the turn back goes to where they are now, at the same spot on them, and keeps following
  them until it arrives. You come back onto your opponent rather than onto the empty spot they left.
- **Healing.** At or below **Health** (10 half hearts by default, with **Health jitter** drawn again
  after each go) it throws enough potions to get back to about **Heal to**, counting 4 for Healing and
  8 for Healing II, up to **Max per go**. It waits for its own potion to land and the health to
  show before deciding again, so it never throws a second go for the same drop.
- **Buffs** are thrown again **Refresh at** seconds before they run out (with **Refresh jitter**). An
  infinite effect (a beacon's) is left alone. Whenever a potion goes, healing or a buff, it also throws
  every buff due within 15 seconds (**Buffs together**), so they share one look down instead of taking
  one each. **Time with your hits** (on): while you're trading hits (you hit a player in the last 2
  seconds), a buff that is still running is refreshed in the tick after your next hit, while your
  weapon recharges anyway. One that has run out goes at once, and healing never waits. **Only near players** keeps buffs for fights. Potions
  carrying a harmful effect too (Turtle Master's Slowness) are skipped unless you allow
  **side effects**.
- **Refill.** A potion that's due but not in the hotbar is brought in from the inventory first: your
  inventory key, the cursor eased onto the potion, the hotbar key for a free slot, the inventory key
  again, with the cursor held while it works. Your number keys and clicks are kept off the inventory meanwhile (they'd
  act on the slot under the cursor); a number key you pressed is the slot it goes back to afterwards. Once a throw has emptied a slot, the next one
  comes in through it, with the camera still down. **Borrow a slot** (on): with a full hotbar, the potion takes the
  place of the item you use least, and that item goes back to its slot once nothing is left to throw and the inventory
  is safe to open. How much you use an item is counted while you play (how often it's in your hand, and for how long).
  A weapon is never swapped out (sword, axe, mace, spear, trident, bow or crossbow), a totem only when nothing else is
  left, and with nothing counted yet golden apples and pearls are kept too. **Keep stocked** also does this
  while nothing is due, so one potion of each kind you use is always ready. **Refill slot** names a
  hotbar slot potions always go into (whatever is there moves to the potion's place); 0 uses
  the empty ones. **Safe refill** (on) only opens the inventory when no other player is within **Safe
  distance** (20 blocks) and you were not hit in the last three seconds; in a fight it throws only the
  potions already in the hotbar. A heal the hotbar can do always goes out before any screen opens, and
  if danger arrives while the screen is open it closes it at once.
- **Timing and chance.** Every pause is a Gaussian draw inside a range you set: **Reaction**,
  **Switch pause**, **Throw gap**, **Return pause**, **Cooldown**, **Recheck**, and the inventory's
  **Open pause**, **Cursor time** and **Close pause**. Most draws land near the middle of the range
  and the ends are rare. **Heal chance** and **Buff chance** roll each time a potion is due; a miss
  rolls again after **Recheck**. **Switch pause** (default 0–40 ms), **Throw gap** (0–50 ms) and
  **Return pause** (0–50 ms) were 50–110, 60–140 and 40–120 ms before 0.9.30; a config still on
  those old defaults loads the new ones, and any other value you set is kept. The camera's resting point gets **Aim jitter**, and each go varies
  the **Turn speed** (25–800 °/s by default, the high end easing to the low end) a little; **Return speed**
  (25–650 °/s by default) does the same for the turn back.
- **Safe clicks.** Standing on a block a click would use (a chest, door, trapdoor, respawn anchor...)
  it holds sneak for the throw, so the potion is thrown and the block is left alone. While you hold
  right-click to block or eat, the use key is kept up during the throws (otherwise the game would
  throw a potion every four ticks on its own) and given back afterwards, so you're blocking again
  straight after. It waits for you to stop eating or blocking unless **Interrupt eating and
  blocking** is on, or your health is at or below **Take over below**.
- **No fighting on the modern side.** While a player is attacking you (one hit you in the last 5 seconds, one is
  swinging at you within 4.5 blocks and facing you, one is drawing a bow, crossbow or trident at
  you, or one within 12 blocks with a crystal in hand is facing you), it does nothing of its own:
  no look down, no slot pick, no throw and no inventory. A go already under way stops at once, and
  your use key, slot and view come back. It starts again only after the fight. On the 1.8 side this
  guard is off: it keeps healing and buffing while a player attacks you, because pot PvP is fought under
  pressure; an inventory refill still waits for a safe moment.
- **Sharing the hands.** It waits while another module is using the controls. At or below **Take
  over below** (6) it takes them, but never from Auto Totem, whose swap goes first, or an active Block Clutch, which
  is placing blocks to save a fall.

In testing, a heal with two Healing II potions took 13 ticks (0.65 s) from the start of the go until the
view was back: the first throw 4 ticks in, the second 1 or 2 ticks later, and the turn back 6 or 7.
Before 0.9.30 the same go took 25 ticks (1.25 s). Each of 4 goes healed 8 health back to 20 with
exactly two potions. With an opponent in the crosshair stepping two blocks aside during the go, the view came back
onto them 3 times out of 3 (to within 0.1°). Strength due a refresh and Speed with 11 seconds left went in
one look down, and in a fight that refresh went out in the tick after a hit. Earlier, damage down to 7 or 8
health was healed back to full with two Healing II potions (one of them brought in from the inventory),
and the view came back to its exact angle.
Standing on a chest, the chest didn't open. Holding a shield up, it threw exactly the two potions it
planned, and the shield came back up afterwards. Strength II was thrown again 3 seconds before it ran
out, and arrived at 1796 of its 1800 ticks.

**It waits for you.** Pick another slot in the middle of a throw and your pick stands: the throw is dropped and the
next one waits a second. It doesn't start while you mine or place blocks (only health under **Take over below** does),
nor while you glide or have no ground within 6 blocks below you, where the potion would break too far away to help.

## CPvP Tweaks

A Combat module with two submodules, each with its own switch, for crystal and pot PvP. Everything is real
input; on the 1.8 side the module is not listed, since 1.8 has no shulker boxes or Turtle Master potions.

- **Auto Regear** watches your supplies in a fight. When you run low on totems (counted in the inventory and
  offhand) or splash Instant Health potions, below **Low totems** (2) or **Low healing** (2), you are standing
  on fire or soul fire, and a regear shulker box with what you're low on is in your inventory, it starts after
  **Regear reaction**. Running low means you had that many earlier in this life and used them up: a kit without
  healing potions is never low on them.
  A regear shulker is a non-empty shulker named with "regear" or "gear", or one that holds gear such as
  armour, weapons, potions, totems, pearls, crystals or food; **Named only** leaves unnamed shulkers alone.
  It looks down by simulated mouse movement to at least 84°, opens your inventory, moves the cursor over the
  shulker, presses your drop key on it, and closes the inventory again. The dropped shulker burns in the fire
  at your feet and spills its contents. A named shulker is picked first; otherwise the fullest one is used.
  It waits while a shulker it dropped is still on the ground near you, and rests for 5 seconds after a drop,
  so it does not dump several shulkers into the same fire before the first one spills. A fight is the same as
  Auto Pot's: a player attacking you, or a player you hit in the last five seconds. Your number keys and
  clicks are kept off the inventory while it works, the cursor is held on the slot until the drop goes out,
  and your view goes back afterwards. If the fire goes out, the fight ends or supplies recover while the
  camera turns, it stops.
- **Turtle Master** watches your totem count. Below **Totems below** (1; 0 turns it off), while you do not
  already have Turtle Master active and a Turtle Master splash potion is in your inventory or hotbar, it
  starts after **Trigger delay**. A potion already in the hotbar is used in place. Otherwise it takes the
  strongest potion from your main inventory and swaps it into your **least used hotbar slot** with that
  slot's hotbar key in your inventory, saving the item that was there; it selects the slot, looks down, and
  throws the potion with a use click (holding sneak briefly if the block below is one a click would use).
  A few ticks later it opens the inventory again, moves the cursor to the source slot, presses the same
  hotbar key to put the saved item back and return any unused potions to the source slot, and restores your
  selection and view. Least used counts your own hotbar key presses and scroll wheel picks (module picks
  never count); ties go to slot 9. If the items are moved by hand so the swap back is no longer safe, it
  leaves them alone.
- **Camera and inventory.** Both submodules share **Look down** (89°), **Turn speed** (150–800 °/s, varied
  each go and eased in and out), **Open pause**, **Cursor time** and **Close pause**. Delays are Gaussian
  draws inside their ranges with the client's timing jitter.
- **With Auto Mace.** While CPvP Tweaks is on, [Auto Mace](#auto-mace) leaves your chestplate on after an elytra dive
  that landed, unless the mace has Wind Burst.
- **Sharing the hands.** CPvP Tweaks waits for other modules using the controls, and its own inventory work
  keeps your keys and cursor off the slots it is using. A number key you press meanwhile is picked once the
  inventory closes. If the hands go to another module during a Turtle Master revert, it waits and finishes
  putting the hotbar slot back when they are free. If Turtle Master is switched off while its borrowed slot
  still needs putting back, the revert resumes when it is switched on again; it does not throw after it is
  switched off.

The pure decisions (when supplies are low, which shulkers help, when Turtle Master acts, shulker choice,
regear name and least-used slot) are unit-tested. Auto Regear was also run in game, in singleplayer; Turtle
Master was not.

## Trigger Bot

Clicks attack for you while your crosshair is on an opponent inside a distance range:

- **What a click is.** Each one is rolled as a hit, an early swing or a miss; the one exception is the attempt made
  when someone comes into the range with your crosshair on them, which is always a hit due at once (below). A **hit**
  waits until your weapon is at 90% charge (the game's own sprint-knockback and crit gate), so it goes out one tick
  before full charge at just under full damage and still counts as a full, sprinting hit. An **early** shot goes out on the
  first tick after the reaction while the crosshair is on them, usually before the charge is full: the weak hit a
  real early swing gives, or nothing at all when they're beyond reach; with **Wait for crit** on in the air it is
  held for the charged, falling crit instead. A **miss** is a swing sent while the crosshair is beside them (within
  the Miss cone of their body) or on them but past your reach, so it goes past them. A miss needs your crosshair off
  them: if it stays on them for **Miss wait**, that click is given up rather than landing as a hit, so a rolled miss
  is never turned into one. Miss is rolled first, then Early, and whatever is left is a hit.
- **Wait for crit.** While you're in the air and the game can still count a crit (not in water, climbing, sprinting,
  blind, riding or flying), a hit or an early swing is held until you're falling and the weapon is charged — the
  game's own rule — so a jump becomes a crit instead of a weak hit on the way up. Misses are never held; if a crit is
  impossible this airtime nothing waits for the fall; sprinting can't crit, so let go of sprint before you jump; riding
  doesn't hold at all. A jumped full hit still needs the weapon charged. **Crit wait** (default 8 ticks) is the longest
  a click is held for the crit; a jump falls within about 6. **Hit back first** (on) never holds while a player is
  hitting you (hurt in the last half second): you're in the air because they knocked you there, and waiting for the
  fall would hand them the next hit, so the hit goes out as soon as the weapon is charged. It also never holds when
  they'd be out of reach by the time you fall (from how fast they're moving away): a crit you can't land loses the
  hit. A new opponent always starts a fresh hold (the last one was for the player before them), and an early swing at
  someone just past your reach waits for the crit and for Hit Select too, so neither hold is spent by it.
- **Flickers don't restart the reaction.** If your crosshair slips off the same opponent and comes back within 8
  ticks, the click already rolled carries on instead of a fresh reaction time.
- **Shield check** (off) holds the click while an opponent has a shield raised at you, since it would only wear their
  shield down. It clicks anyway when the hit can do something: from behind, with an axe in your hand, or when Shield
  Breaker (with an axe in your hotbar), Auto Stun Slam or an Auto Mace smash can take the shield down. The module list
  shows `shield` while it waits. Silent Aura has the same setting and the same rule.
- **Nothing else gets hit.** A miss or an early swing at air only goes out when the game's crosshair has nothing under
  it (asked of the game itself, `LocalPlayer.raycastHitResult`), so a rolled miss can't start mining the block behind
  them or hit whoever is in front of them.
- **Range.** One **Distance** slider with two ends (defaults 0–3 blocks, in 0.1-block steps): the low end is how
  close someone may be to count, the high end how far. Distance runs from your eyes to the nearest point of their
  hitbox, the way the game measures reach (3 for a sword or axe, a spear has its own, 5 in creative), so the default
  high end of 3 is exactly melee reach, and above it early and miss clicks can't land.
- **Entering the range always gets a click.** The tick someone first comes inside the distance range with your
  crosshair on them, the next click is a hit attempt due at once, with no reaction time, so walking into the range is
  always answered (it still waits for the weapon to be charged, like every hit). While they stay inside, the usual
  rolls and reactions continue; if the crosshair is only beside them when they come in, the usual roll applies.
- **Real input only.** It presses your attack key; the game's own attack step does the rest with the view and
  crosshair you already have. It never turns the camera, and it steps aside while another module has the hands or is
  turning the view.
- **Reaction and gaps.** A fresh random time between the two ends of the **Reaction** slider (0–50 ms by default,
  rounded up to the next game tick) before each attempt after the entry one; a **Miss wait** (also rounded up to the
  next game tick) for a rolled miss to find its moment; and a **Click gap** in ticks between clicks. **Miss chance**
  and **Early chance** default to 0, so every click is a full hit; raise them for a more human rhythm (a miss also
  starts the game's 10-tick pause after a swing at nothing). It never clicks while you're using an
  item (the game drops those clicks), or during the game's own pause after a swing at nothing while you hold left
  click. Filters skip friends, teammates (see [Teams](#teams), not name colour), invisible players, bots,
  creative players and, unless Target mobs is on, mobs; Weapon only keeps it out of builds. The module list says why
  it's waiting (menu open, camera busy, using an item, another module has the hands) and why someone under your
  crosshair is skipped (friend, teammate, not in tab, out of range).
- **Tuning example.** For "only click while they're in a 2.8–3 band, take a full hit at the entry, and crit as you
  fall": Distance 2.8–3, Miss chance 0, Early chance 0, Reaction 0–0 (the band lasts less than a tick at walking
  speed; a wider 2.5–3 band can take 0–40), Click gap 2. Let go of sprint: sprinting can't crit. A full hit only goes
  out when the weapon is charged, so it can't crit someone who walks through the band while you're recharging: keep
  the weapon charged or widen the band. The entry click is always a hit, so Early chance only shapes the clicks after
  it. For "as soon as they're within 3 and keep clicking as they close in", set the low end of Distance to 0. With a
  narrow band, turn Auto Clicker off: it clicks at air outside Trigger Bot's target and resets the weapon's charge
  before the opponent enters the band.
- **With Auto Clicker.** Auto Clicker's clicks pause while Trigger Bot has a target (its **Pause for Trigger Bot**,
  recommended), so a spam click never cuts a charged hit short. Outside a target it keeps clicking at air, which
  can reset the weapon's charge and start the game's 10-tick pause before someone enters range (its Preemptive stops
  that 0.3 s before they arrive, too short for a full charge). Turn one off when you want Trigger Bot's charged hit at
  the end of an approach.

## Auto P-Crit

Turns the opponent's hit into a punish crit. When the server knocks you upwards, it waits for you to start
falling, for your weapon to be at 90% charge and for your crosshair to be on them, then presses attack for the
game's 1.5x crit. It never turns the camera and never aims for you; it only presses your attack key, so the click
goes through the game's own attack step and reach.

- **Chance.** Each upward knockback (an opponent's hit, an explosion, a wind charge) rolls Chance once (default
  100%). A failed roll sits that knock-up out.
- **When it waits.** It only clicks while you are actually falling (not still rising), your attack is at 90%
  charge (the game's own crit gate, so the crit still fits into the fall), and your crosshair is on a player within
  Max distance (never a teammate, a name on Trigger Bot's Friends list or a creative player). A crit cannot happen
  in water, on a ladder, while sprinting, blind, riding or in creative flight; an elytra descent can still crit, so
  it waits through those and gives the p-crit up when you land or after 3 seconds. Being hit doesn't stop your
  sprint (only your own sprint hit does), so while you're still sprinting it doesn't click: that would be a plain
  hit that spends the charge; with Auto Sprint on you're always sprinting, so turn it off for p-crits. On the legacy side
  sprinting doesn't stop it: a 1.8 server's crit has no sprint rule. While a
  p-crit is armed and still to come (you're rising, can crit and hold a weapon), Trigger Bot holds its own click, so it
  doesn't spend the charge on the way up; once you're falling, or when the p-crit can't happen (sprinting, for one),
  Trigger Bot is free to hit.
- **Real clicks only.** It never turns the camera; the game's own crosshair decides who the click reaches, and its
  own reach still applies. Weapon only (on) waits for a sword, axe, spear, mace or trident in hand.
- **With the other modules.** It takes the hands for its click, so Trigger Bot and Auto Clicker stand down for
  that tick and never send a second swing; Auto Totem's swap has priority over the p-crit. The module list says
  `p crit` while a knock-up is armed.

## Auto Mace

Swings a mace for you at the end of a fall: it turns your view onto someone in range, leads their movement, and presses
attack for the smash; if you aren't holding a mace, it picks the first one from your hotbar and puts your slot back
afterwards. The click is a real attack press through the game's own attack step, so its reach and its rules decide the
hit. The turn is simulated mouse movement as well: through your sensitivity, in whole mouse steps, never a written
rotation.

- **When it turns.** **Aim** (on) only takes the camera when a smash is really coming: you are on the way down, a mace
  is in your hotbar (or in hand, with Auto switch off), and your fall, worked out tick by tick down to where your feet
  will land, brings the target into reach with more than 1.5 blocks fallen. It starts just early enough for the size
  of the turn at the turn's pace (between 3 and 12 ticks before the hit), then follows them while the hit is still
  coming. In a fast fall that can be before they are within Aim range. It never turns while you rise (a jump, a wind charge, a Wind Burst bounce), and never for a hop or a short
  drop that can't smash. Without the turn, a crosshair that is already on them still gets the click. In a test, an
  ordinary jump beside someone and a 6-block Jump Boost rise left the camera alone (both used to swing it onto them),
  and a 10-block fall turned only in the last few ticks and smashed.
- **Who it goes for.** Whoever your crosshair is on comes first. Otherwise it picks, within **Aim range** (8 blocks)
  and **Aim FOV** (now 70 degrees, measured to the nearest part of their hitbox, so anyone you are already aiming at any
  part of still counts), the one you have been looking at over the last second, not just the one nearest the crosshair
  on this tick, helped a little by distance and by whether your fall can actually reach them. It only leaves the
  current target for someone clearly better, so it doesn't flick between two people standing together. **Range** still
  decides whether the hit can land.
- **Crossing over them.** When your fall carries you over someone to their other side, they end up behind you, and the
  hit needs a half turn. The turn is sized and aimed for where they will be when the hit is due, not for where they
  are now, so it starts early enough and goes round the right way; someone you were facing stays the target as you pass
  over them. The movement keys you hold count in the projection. In singleplayer, against a mob that stands still or
  walks, 92 of 93 crossings hit; before this, 15 of 20 did.
- **The turn.** **Fast aim** (on) skips **Reaction** (160 ms) in the air and turns at least at 900 °/s, so the click
  is not lost to the hand-like turn; off, **Turn speed** (30–540 °/s by default, easing from the high end to the low)
  and Reaction are used exactly as set. When the yaw you already have finds their hitbox at the new pitch, only the
  pitch moves, and right over them it looks straight down rather than spinning round to face their middle. The turn starts at a fraction of its speed and climbs to it over
  the first few ticks, so the camera accelerates into the turn and settles out of it instead of jerking into motion.
  Once the crosshair is on them it leaves the last fraction of a degree alone, the click ends the turn, and **Flick to
  release** (on) gives the camera back for the rest of the fall when you flick away yourself. It doesn't take the
  camera on the ground at all.
- **The prediction.** The click goes out on the tick the game's own crosshair pick is on any part of their hitbox:
  the pick the attack will really use, made from where you are at that tick, not the last drawn frame, which at fall
  speed looks from a block or more higher. The turn aims for the next tick's pick: from where your eyes will be after
  this tick's fall, at the nearest part of their box by then (its head when you come from above, its feet from below)
  and inside both the box they are in and the box they will be in, so a target that stops or turns is still under it.
  **Prediction** (1 tick) keeps the point closer to the box they will be in, never past either box. At the edge of the
  pick's reach it aims at the near face of the box, where the ray is shortest, moved as far in towards the middle as the
  reach allows: any part of the box is enough, so a target whose middle is just past your reach is still hit, and
  from almost straight above the crosshair is not left a fraction of a degree off a corner of their head. The aim is
  renewed every tick from where your eyes will be. A turn that passed near the new aim on its way to the last one used
  to keep going to the old one, from eyes a block higher, and missed the last tick of a dive onto someone right below. The server does not need a lead for your ping: it accepts
  an attack up to three blocks past your reach, against its own copy of their box, so leading for it would only aim
  off the box the game picks.
- **Carried passes.** Moving sideways fast in the air (a Lunge, a wind charge's push, more than 0.45 blocks a tick),
  you are in reach for two or three ticks, and a Lunge goes out looking level with them well below the crosshair. So
  anyone the fall and that momentum will carry you into reach of counts as a target even outside **Aim FOV**, the
  turn starts as soon as the pass is projected (up to 8 ticks ahead) and skips the smooth start. In a test of Lunge III
  passes falling 6 to 14 blocks onto a player, from straight behind and from 2.5 blocks to the side, it smashed 26 of
  26; the previous version smashed 11 of 14 of the same passes, missing the side and the high ones.
- **Airborne opponents.** Someone in the air (jumping, knocked up, falling) is followed the way the game moves them:
  gravity and air drag, until they land on the ground under them, instead of along a straight line from their speed
  that would carry them up and away or down through the floor. That decides both whether your fall meets them and
  where the turn aims. Flyers, swimmers, climbers and riders keep the straight line.
- **The fall.** A smash needs more than 1.5 blocks fallen and no elytra glide; Slow Falling never builds the fall, so
  the module waits it out. The fall it counts is the one the server has, which resets on any rise: after a Wind Burst
  bounce or a wind charge your own client value can read a block or more high, and a click on it would be a plain hit
  with no smash. **Min fall** (default 1.6) raises that bar for a stronger hit. A smash resets your fall, so the next
  one needs a new drop; a click that missed does not reset it, so it doesn't keep swinging on the way down.
  A miss also starts the game's 10-tick attack cooldown: only the click waits for it now, while picking the target and
  the turn keep running, so the next smash is lined up when the game takes a click again. It only goes for a smash: the
  game needs more than 1.5 blocks of fall, so a target right in front on flat ground, or a normal jump (1.25 blocks up),
  cannot be smashed; use Trigger Bot for a plain hit. **Min fall** raises the bar, so maxing it makes the module
  stricter, not more consistent. A swing the server never answers (no health drop and no hurt flash within your ping and a few ticks) is allowed one
  more try later in a long fall: two swings is the limit, and the wait for the answer comes first, so a short jump has
  no time for it.
- **Water, ladders, cobwebs and lava.** Touching water ends your fall at once, and so does a ladder, vine, cobweb or
  berry bush. Falling a block or more a tick (from about 7 blocks up), the server looks along your move for one of
  them and ends the fall a tick before you get there. The module works both out along your fall, tick by tick, the way
  the server checks your moves, so it no longer clicks a "smash" the server has already turned into a plain hit, and
  the turn and the projection stop at the last tick that still smashes. Water you dive in over doesn't count against a
  hit over dry land further on. Someone standing in shallow water is smashed on that last tick before the water.
  Someone swimming in deep water, with only their head out, usually can't be: from a fast fall, the last tick before
  the water leaves your eyes more than 3 blocks above their head, unless you are almost straight above them and the
  ticks line up. Lava halves your fall every tick, so the floor it projects to is the lava's surface, and the landing
  is found with your whole hitbox, so a fall that ends on the edge of a block or a slab is not projected through it.
- **The hurt cooldown.** For ten ticks after a hit, only damage above that hit gets through. A small smash on someone
  your last big one has just hit (after a bounce, say) would be spent for nothing, the charge with it, so the click
  waits until the cooldown is over or the smash would be the bigger hit. In a test against a jumping player this
  dropped the wasted half-charged second clicks, and every fall still smashed.
- **The hands.** **Auto switch** (on) picks a mace from your hotbar. With **Swap on the hit** (on), its number key is
  pressed in the same input step as the attack click. The server sets the slot at once but only re-reads your held
  item's attack damage and resets its charge in your next tick, so the smash goes out with the charge, the crit and the
  base damage of what you were holding, and the fall bonus, enchantments and Wind Burst of the mace. A charged sword
  makes a critical smash, where a mace taken out mid-fall would still be recharging; in a test at 60 ms ping, a
  smash out of a charged sword hit about 1.9 times as hard at every fall height. A spear in hand also picks the target at its own 4.5-block reach,
  and with **Spear Swap** on (and its **With Auto Mace**) a spear in your hotbar does the same with a sword or the
  mace in hand, but only for a fall that would otherwise miss: when the plain reach has them a tick or two later, the
  smash waits for it. See [Spear Swap](#spear-swap).
  **Min charge** reads the item you hold for the same reason. Off, the mace comes out early in the fall and charges in
  hand, for a server that patches this. **Swap back** (on) returns your slot after **Swap back after** (2–4 ticks), a
  new draw for every hit, so the swap doesn't land on the same tick each time. It waits while an item is in use, in a screen or Freecam, or while another module has the hands or is
  still turning the camera, and it holds the hands itself from the swap through the hit. A glide is the exception:
  the dive is yours, so another module turning the camera does not stop the wings coming off. A lunge swap is fine: the
  click is computed with the mace in hand first, and the module's own wait is short enough that your spear comes back.
- **Drop sprint.** A critical hit needs a charged item and no sprint on the server's side. With **Drop sprint** (on),
  forward is let go for the tick before a hit lines up, so the game's own movement step ends the sprint and tells the
  server before the attack goes out; forward comes back on the tick of the hit, and holding sprint starts it again
  straight after. It only lets go when the fall, the charge, the reach and the crosshair all say the hit is a tick away,
  at most twice a fall. A smash on the last airborne tick before you land does not crit in the game, sprint or not.
- **Wind Burst.** A Wind Burst smash throws you back up, so the next fall is smashed too. The camera is yours on the
  climb and turns again on the way down, once the fall is bringing them back into reach. With Swap on the hit, your slot goes back after every hit,
  so the item you hold recharges during the bounce and the next smash has its charge again. With it off, the mace
  stays in hand across the bounces, and the chain ends and your slot comes back once you have stood on the ground for a
  moment, or if you start gliding or flying.
- **Elytra macing.** A smash can't land while gliding, so an elytra mace is a dive, the wings off at the right moment,
  and the hit before the ground. You fly the dive: with **Elytra mace** (on) the module never turns the camera while
  the wings are on. It finds a target in front (inside **Aim FOV**) up to **Elytra range** (40 blocks) without turning,
  even with Aim off, and works out from your own fall, the dive's
  banked height and the target's movement how many ticks from now the fall could bring them into reach (counting the
  ticks still spent gliding while the server answers), and takes the elytra off once that is close enough, so the
  server has you falling by the time the click goes out. It does that the way players do: the chestplate's number key
  and a right-click in the same tick, then the mace back out on the next. **Release
  early** (1 tick) leans that moment earlier for a server whose real lag is worse than the tab list says. A firework
  burning under you is part of that projection: it keeps pulling you along your look until the server ends the glide.
  Coming in flat works too: a glide goes wherever you look, so the plan counts on the view coming down onto them while
  the glide ends. Too high for that, the wings stay on until you point down at them yourself. It never
  clicks while the game still thinks you are gliding: that hit would be a plain one and would waste the dive. Once the
  wings are off it turns onto them in the tick or two the server takes to end the glide, aiming at where they will be
  from where you will be on the first tick of the hit, since at rocket speed you pass over them in two or three ticks.
  That turn is quicker than the one for an ordinary fall, whatever **Turn speed** says.
  In a test of rocket dives at about 1.7 blocks a tick, it smashed 16 of 16 (the previous version 1 of 6). **Auto unequip** (on) does the swap; off, it leaves the wings on
  and aims the smash once you end the glide yourself. With **Re-equip** (on) the elytra goes back on after the hit, so
  a Wind Burst bounce can be caught instead of falling without wings, and **Re-glide** (on) then presses jump for you
  so you are gliding again, ready for the next rocket. The game only starts a glide on a fresh press of jump, so a jump
  key you are holding is let go of for one tick first. It waits while the bounce is carrying you back onto the same
  target for a second smash, and gives up after three presses, two seconds, or landing. It needs a chestplate or an empty hotbar slot to
  put the wings in (with **Re-equip** on, any other slot will do, and it is handed back); without one it waits rather
  than taking them off. It stands down while Elytra Fly has the hands.
- **Chestplate after the smash.** With [CPvP Tweaks](#cpvp-tweaks) on, a dive that lands leaves the chestplate on, so
  you're ready to crystal them. After a miss, or with a Wind Burst mace, **Re-equip** still puts the elytra back.
- **Crystals after the smash.** When Crystal Aura is on and has crystals, and the mace has no Wind Burst, it sprints into
  the hit instead of letting go of the sprint. A crystal can't hurt them for 10 ticks after a smash, and a plain hit has
  them back on the ground by then; the sprint's extra knockback keeps them in the air just long enough. You still get the
  crit when it's the crit that pops them. In a test at 95 ms ping, dropping 14 blocks onto a player in full netherite who
  stood still, a crystal followed 19 of 24 smashes, nearly always hard enough to pop a second totem (none followed
  before).
  A second crystal rarely lands, as they're on the ground again by then: hit them with your sword to go on.
- **Without a chestplate in your hotbar** the wings can only come off with an inventory click (the hotbar slot swapped
  onto the chest slot). Grim flags that as MultiActionsC while you sprint, sneak or hold a movement key, as you nearly
  always do in a dive, and cancels it: the wings stay on, you glide past and the hit misses. Keep a chestplate in the
  hotbar. The elytra goes back on with a right-click as well, from its hotbar slot, and your slot is picked again on
  the tick after; with something under the crosshair that takes right-clicks, like a door or a villager, it uses the
  inventory click. **Measured** on Paper with Grim, gliding at a dummy with forward and sprint held: with the
  right-click the wings came off in 10 of 10 dives, 4 of the 5 measured smashed, and nothing was flagged as
  MultiActionsC. With the inventory click the wings stayed on in all 5, and Grim showed a MultiActionsC alert for
  4 of them.
- **The hit.** **Min charge** (0) can wait for a charged hit; 90% and up also makes it a crit when you aren't
  sprinting. The fall bonus itself does not need a full bar. It only smashes players (never Trigger Bot's Friends,
  teammates or creative players) and, with **Target mobs**, hostile mobs, within **Range** (now 6 blocks, what the
  server takes for a mace hit) and with a clear line of sight. The game's own pick limits the reach too: 3 blocks with
  most items in hand, 4.5 with a spear (in hand, or from the hotbar with Spear Swap) plus how fast you move forward. A
  Range you saved before stays as it was. The module list shows the target and its estimated smash damage, or why it is idle.
- **A 1.21 weapon.** The legacy side has no mace, so the module isn't part of it.

## Attribute Swap

Makes your own attack click with another item from your hotbar. While you hold its key, left-clicking picks that item by
its number key for that one click, and your slot goes back after **Swap back after** (1 tick). The game only updates your
weapon's stats a tick later, so the hit keeps the damage and the charge of the weapon you were holding and gets the
enchantments of the item it swaps to. Holding the key does nothing on its own.

- **Swap to** picks the item:
  - **Lunge spear** (default) turns the click into a spear jab, and Lunge dashes you forward (about 3 blocks at Lunge III;
    the game doesn't lunge when you're low on food). It needs no target: the game checks the item in your hand for
    `piercing_weapon` before it looks at what you're aiming at. While the key is held, a left click at a block is a lunge
    too.
  - **Breach mace** makes the hit with your weapon's damage and the mace's Breach, which gets through armor. If you're
    falling far enough, it is a smash too.
  - **Slot** uses whatever is in the hotbar slot you pick with **Slot**, for example a Knockback or Fire Aspect sword. A
    spear in it jabs, with or without Lunge.

  With more than one Lunge spear or Breach mace in your hotbar it takes the highest level. With the right item already in
  your hand nothing is swapped.
- **Only on hits.** Anything but a spear is only swapped to when your click would hit a player or a mob, so you don't mine
  with your mace.
- **Only while holding.** Set a key and it only swaps while that key is held. Unbound by default, which means every
  attack click of yours swaps while the module is on. Its own keybind still turns it on and off.
- **The bar.** The game drops an attack click below the item's minimum charge, and a spear's is a full bar, so for a spear
  the module only swaps when the bar you built on the item in your hand is full. That is the bar the jab goes out with:
  the hotbar key and the attack are handled in the same input step, and the item's attack speed only changes on the
  next player tick. A mace or a sword has no minimum and swaps at any charge, but a half-charged hit is still a weak one.
- **Fail chance** makes some swaps go wrong on purpose, from 0 to 100% in steps of 0.0001%. The slider is finer towards
  the low end, and the field beside it takes an exact number. Pick the ways it may fail; with none picked, all five can
  happen, each as often as the others:
  - **No swap** hits with the item you're holding.
  - **Late swap** swaps a tick after the hit, so the hit is your own item's.
  - **Early swap** swaps a tick before the hit, so the hit loses your weapon's damage and charge.
  - **Wrong slot** swaps to a slot next to the right one.
  - **Slow swap back** hits right, then stays on the swapped item 4 to 10 ticks longer.

  The module list counts the failed ones apart. Each way was tried in game at 100% and did what it says.
- **Swapping back.** The game sends the slot change before the attack, so by the time your slot goes back the hit has
  already been worked out.
- **With the other modules.** It takes the hands for the tick of the swap and the swap back, waits while another
  module holds them, an item is in use, a screen is open, the camera is still turning or the game is ignoring attack
  clicks after a miss, and it never clicks or aims for you. It also ignores clicks a macro or another module makes
  (Trigger Bot, Auto Clicker): only your own attack click swaps. The module list shows the number of swaps, or why it is
  waiting (the charge, the hands, no item to swap to, and for a lunge riding, gliding or water).
- **With Spear Swap.** With Spear Swap on, a click that would hit someone with your weapon, at its own reach or at the
  spear's, stays that hit, and only a click that reaches nobody becomes the jab: lunge in, then hit with your weapon. In a
  test with both on, clicks at 3.9 blocks were sword hits, and clicks at 7 blocks still lunged about 3 blocks. With
  **Breach mace** or **Slot**, hits at your weapon's own reach are Attribute Swap's and hits only the spear reaches are
  Spear Swap's.
- **A game bug.** Attribute swapping is not a designed mechanic, and some servers patch it or treat it as cheating;
  the module says so on its page.

**Measured** in singleplayer with real clicks, a full charge and a mob in full netherite armor: a Sharpness V netherite
sword did 2.3 damage, a Breach IV mace 4.8, and the sword swapped to that mace 6.4.

## Spear Swap

Hits with your weapon at a spear's reach. When your attack click would miss someone just past your weapon's reach,
the game's crosshair pick is made with a spear from your hotbar, and your weapon's number key goes down in the same
input step as the click, so your weapon hits whoever the spear found.

- **Why it works.** Every tick the game first picks what your crosshair is on, with the item in hand: a spear picks at
  its own reach (4.5 blocks plus a small margin, and longer by how fast you move forward), anything else at 3. Only
  after that does it handle the number keys and the attack click, and the attack goes to whatever was picked; the reach
  is only checked against the item in hand's own attack range, which a sword, an axe or a mace doesn't have. The server
  takes a hit up to three blocks past the reach of the item you hit with, 6 for a sword.
- **Your weapon's hit.** The spear is in hand only for the pick. Its slot reaches the server in the same tick's packets
  as the weapon's slot and the attack, so the server never runs a tick with the spear in hand, which is when it would
  re-read the held item's damage and restart the attack charge. The hit has the weapon's damage, charge, crit and
  enchantments, and your own charge bar isn't touched. If a slow connection splits those packets across a server tick,
  that one hit goes out uncharged (1 in 17 clicks in a test through a proxy adding 20–40 ms with independent jitter on
  every packet, which splits far more often than a real connection).
- **When.** Only when an attack click (yours, or Auto Clicker's) is waiting, the item in hand isn't a spear, the game's
  pick with it finds nobody, and the spear's pick finds a player or a mob (**Players only**, off). With **Any item**
  (off), only a sword, an axe, a mace or a trident. Never a friend or teammate (Trigger Bot's list), never in creative,
  a menu, Freecam, while an item is in use or in the game's cooldown after a miss (where the click would be dropped and
  the spear left in hand), or while another module has the hands. Your weapon's number key has to be bound. With
  Attribute Swap on too, a click that reaches someone is left to this module, and one that reaches nobody is its lunge.
- **Real input.** The spear is picked the way the scroll wheel does it: the wheel sets the slot the moment it turns,
  before the pick, where a number key is only handled after it. The weapon comes back by its number key, and the click
  is your own.
- **With Auto Mace.** **With Auto Mace** (on) lets its smash use the spear's reach the same way: the spear for the
  pick, then the mace's key and the click. It only swaps through the spear when the item in hand can't pick them and
  the fall won't bring them into the plain reach within a few ticks either. Before 0.9.26 it took the spear's reach on
  the first tick the spear found them, a tick or two before the plain hit: the smash had less fall behind it, and a
  server that checks your reach against the mace refuses every one of those hits. In a test, straight drops of 10, 20
  and 30 blocks now all hit with the plain pick (about 46 damage at 10 blocks instead of 38), and a drop 3.8 blocks
  off to the side, which the plain reach never catches, still landed through the spear (3 of 3).

In a test with a netherite sword 3.9 blocks from a player, clicks without the module all missed (0 of 3). With it, 16
of 17 hit for the sword's full 8 damage, and it hit at 2.5 and 4.5 blocks too, but not at 5 (past the spear's reach
standing still). Falling 10 blocks beside a player 3.8 blocks away with a sword in hand, Auto Mace smashed 5 of 5 for
about 44 damage, a critical smash with the sword's charge, and 0 of 3 without a spear in the hotbar.

## W Tap

Resets your sprint after a hit with a W tap: just after your attack, it lifts W for a moment and presses it
again, so your next hit has a sprinting hit's knockback. It only taps when you are sprinting, holding forward
and on the ground; a hit in the air leaves your movement alone.

- **Timing.** Tap chance (default 60%) is how often a tap is made at all: the next one only rolls
  once the last has finished, so the chance sets the real tap rate, not just how many clicks can start one. The rest
  of the hits don't tap. Tap delay
  (default 100 ms) is how long after the hit W is released; Tap hold (default 50 ms) is how long it
  stays up. Jitter (default 15 ms) is a Gaussian standard deviation added to both, so taps don't land on the same
  tick every time. The game reads input on ticks, so timings are rounded up to the next 50 ms; a 50 ms hold is one
  tick. W is held up for the whole tap, also while your keyboard repeats the key you hold.
- **Only a real sprint reset.** It checks that you are actually holding W and sprinting when the hit lands, and
  it won't press W back if you let go while it taps. It pauses in screens and Freecam, and turning it off puts W
  back if you are still holding it.
- **It brings sprint back.** After the tap it holds the sprint key for a couple of ticks, so a sprint you began by
  double-tapping W comes back too; you don't need to hold the sprint key. With toggle sprint on, the game's own toggle
  already brings it back. Only a charged hit (over 90%, the one with a sprint hit's knockback) can
  queue a tap, and Tap chance decides whether it does, so Auto Clicker's spam clicks don't tap W every few ticks. A
  tap already on its way isn't postponed by more
  hits.
- **Skip wasted hits** (off) leaves out the tap when the hit did nothing: their shield took it, or they were still
  immune from the last hit. The game doesn't spend your sprint on such a hit, so a tap would only slow you down. Your
  ping is counted, and a hit on someone who is only burning, or whom your own weak hit just tagged, still taps.
- **S tap.** With **S tap** on, a tap also presses S while W is up: you step back for a moment instead of only
  slowing down. It resets the sprint the same way and opens a gap after your hit, so their reply has to close it
  first. **S hold** (default 70 ms) is how long S is held, **S tap chance** (default 100%) mixes S taps with W taps,
  and **S tap within** (default 2.6 blocks, eyes to hitbox, measured as the tap goes up, after the knockback) keeps
  S taps for close hits, where stepping back gives you room; farther hits get a W tap, because stepping back would
  only take you out of reach. **Only in trades** (on) keeps S taps for when they've hit you in the last second: in a
  trade a step back makes their next swing whiff, while you're comboing them a W tap keeps you on them. S is let go
  when the tap ends, unless you're holding it yourself.
- **Not every hit taps.** No hand resets a sprint on every click, and each tap costs a moment of
  movement; at Auto Clicker's rates, tapping every hit would look and move like a machine. Tap chance keeps some hits
  without a tap, leaving the sprint to you or Auto Sprint. The sprint hit itself stops your sprint on the
  client, so the tap no longer asks for a sprint once it's queued (before 0.8.19 that check dropped every tap before
  W went up).
- **With the other modules.** Trigger Bot and Auto Clicker's real attack clicks count as hits too, so they also
  reset your sprint after a grounded click. With Auto Sprint on, the sprint key stays held through the tap. While
  another module has the hands, or Block Clutch is steering the movement keys, a tap stands down without touching W or
  S (Block Clutch gives the keys back itself). The module list shows `queued` while it waits, and `tap` or `s tap` while
  W is up.

## Wind Jump

Jumps on the tick before one of your wind charges bursts, so the jump and the blast launch you together: the blast's
push adds to the jump you already have, which is several blocks more height than the charge alone. Jumping after the
blast would overwrite its push with a plain jump, which is why the timing matters.

- **Knowing when.** A wind charge flies in a straight line, picking up speed every tick, and bursts where it hits a
  block, so each tick the module casts its line of flight ahead and counts the speeding-up steps: the spot it will
  burst at, and the tick it will take to get there. It jumps for the nearest charge that will burst at your feet.
- **Timing** (default 1 tick before the burst): the jump has to be in before the blast adds to it. 0 jumps on the
  bursting tick, where a late tick order can lose the push; a higher number jumps earlier, which suits a high ping.
- **Where it bursts.** **Distance** (2 blocks, from your hitbox to the burst) keeps it to a charge that goes off at
  your feet, and **Below only** (on) skips a burst above you, which would push you down. **Own charges only** (on)
  ignores other players' wind charges; off, theirs get the jump too.
- **The jump.** Real jump key presses, held for one tick and let go unless you're holding the key yourself. It only
  jumps from the ground (where a jump adds anything), never while swimming, climbing, riding or gliding, and it
  leaves the key alone if you are already jumping. It does not jump while another module has the hands or Block Clutch
  is steering the movement keys.

## Shield Breaker

An axe hit on a raised shield disables it for 5 seconds, whatever the axe's charge. When the player under your
crosshair holds a shield up towards you, it presses the hotbar key for the axe in your hotbar, hits once, and swaps
back.

- **Reaction** (default 60–140 ms) is the random time between the shield going up and the swap.
- The swap reaches the server at the end of its tick, so the hit goes out the tick after, as the game needs from a
  player; the hands are held meanwhile, and Trigger Bot doesn't send a sword hit into the shield (it would do nothing
  and cost the charge).
- **Swap back** (on) after **Swap back after** ticks (default 2). **Only facing you** (on): a shield only blocks hits
  from in front. Friends and teammates (Trigger Bot's list) are left alone, and it gives up if they lower the shield or
  you look away before the hit.
- The module list says when there's no axe in your hotbar, and whose shield it last broke.

## Auto Shield

A mace smash, or an elytra diver who takes the wings off at the last moment and smashes, is the hardest hit in the
game, and a mace never disables a shield: a shield that is up in time takes all of it. A shield only blocks once it has
been held for 5 ticks, though, so raising it when you see them arrive is too late. Auto Shield raises it for you, early.

- Every tick it follows the players around you and keeps their **fall distance the way the server counts it**
  (falling adds to it, going up leaves it, the ground, water and ladders reset it, and a slow glide holds it at 1).
  Landing is read from the blocks under their feet as well as the game's on-ground flag for them, which can miss the
  tick someone touches down between two hops: a player hopping next to you no longer adds up to a smash.
- Its forecast stops at the ground: a dive that would land before it reaches you, or a hop played forward, ends there.
- It plays each dive forward, under gravity for a faller (a lunge's or a wind charge's throw slowing in the air the way
  the game slows it) and in a straight line for a glider, to the tick their reach first touches you and how far they
  will have fallen by then. A dive that will smash you (more than 1.5 blocks of
  fall with a mace) raises the shield that many ticks ahead: the 5-tick raise, your round trip, the 3 ticks by
  which other players are shown late (their position comes every 2 ticks and is smoothed over 3), and **Extra lead**
  (1 tick) on top. Someone landing beside you, or a jump crit, doesn't count.
- **Your round trip is measured**, not read from the tab list. Every use, place and dig the game sends is numbered, and
  the server sends the number back; the time between the two, smoothed, is your round trip plus the server's tick. The
  tab list's ping reads 0 for the first half minute or so after you join and is often far off after that, and with it
  the shield went up about 5 ticks late: until 0.9.30, at about 330 ms, it blocked none of the dives in a test. Before
  anything has been sent it counts 4 ticks.
- **Reach by weapon.** A spear hits from 4.5 blocks, not 3, so someone holding one is counted from the spear's reach,
  and a spear in hand counts like a mace (a spear user swaps to the mace on the hit's own tick) rather than waiting
  for Min fall.
- **Any faller** (on) also counts someone without a mace in hand, since one can be swapped to on the hit's own tick,
  once they will have fallen **Min fall** (4 blocks). **Gliders** (on) counts anyone diving at you on an elytra.
- **Fast approaches** (on). Someone coming in fast is only seen on course for you a few ticks late (later by your
  ping), and by then the shield would be late too, so it doesn't wait for that. Someone in the air facing you with a
  **Lunge** spear can jab it at nothing, be thrown at you (0.458 blocks a tick per level, flat, slowing in the air) and
  swap to a mace for the hit; an elytra flyer heading your way (within 60 degrees, faster than 0.6 blocks a tick) can
  turn straight at you at the speed they have. Each is played forward as if they did it now, and if that brings a
  smash to you within the lead the shield needs, it goes up for them. On the ground, or facing away, they don't count.
- A shield blocks only hits from within 90 degrees of where you face, measured flat from where they are on the server
  when they swing. That isn't where you see them (they are shown late, and later by your ping), they may swing on any
  tick from the first one in reach to the last before they land, and a diver nearly overhead switches sides with a
  tenth of a block of drift. With **Face attacker** (on) the camera looks at them while the shield is up for a dive
  that is on its way: the yaw on the middle of every tick they could swing from, re-aimed every tick so your own mouse
  can't pull the shield off them, at **Turn speed**. A smash that is only possible raises the shield but leaves the view
  alone, so a lunge they never jab doesn't turn you. **Look up at them** (on) also tilts the camera up to them, so you
  see them come. With the use key down it also lifts the crosshair off a chest or door so it doesn't open.
- With the shield in your offhand, the use key needs a main hand that does nothing on a right click (empty, a sword, a
  mace, a totem), so it switches to one if you hold an axe, food or a bow. With none in the offhand, **Hotbar shield**
  (on) picks the one in your hotbar. **Interrupt items** (on) lets it stop other item uses for it, like drawing a bow.
  Eating and drinking are never stopped: it waits until you finish. The item is let go through the use key, so the
  game sends the release, and the shield press waits a tick so the release goes first.
- **The shield is checked.** The game reads a use key press once, and throws it away while a right click is still on its
  delay, a slot is switching, or another item use was just let go. Holding the key down after that raised nothing, and
  the camera turned onto the diver for a shield that never came. The press is made again, two ticks apart, until the
  shield is in use, and the camera turns only then. If it still won't go up in 6 ticks, the hands and the slot go back.
  A shield an axe has disabled is not raised, and the hotbar shield is used instead. **Interrupt items** now really lets
  go of the other use first. A click of yours can no longer lower the shield for a dive first seen on that same tick.
- **A dive it loses sight of for a tick or two keeps the shield up.** Their position comes in steps, and the forecast
  can miss a tick of a dive that is still coming; lowering then and raising again starts the 5-tick count over, which
  is what let a smash through. While someone it was shielding against is still in the air within 16 blocks, it holds
  on for up to 10 ticks.
- Once nobody is coming, the shield stays up a random **Lower after** (1–3 ticks; the shield slows you while it is up),
  then the use key goes back to how you hold it and **Swap back** (on) returns your slot. A saved 3–8 loads as 1–3.
- **Stand down on swap** (on). When you switch slots yourself, with a number key for another slot or the scroll wheel,
  the shield comes down at once, your slot stays where you put it, and it stays down for **Stand down for** (30 ticks,
  started over by every switch): you're reaching for a pearl, a wind charge or a weapon to get away, and the shield
  would otherwise take the slot back or hold your right click. In a test, a number key pressed with the shield up
  against a diving mace lowered it on the next tick, kept your slot, and kept it down for the 30 ticks.
- **Clicks lower it** (on, was Stand down on hit). The game throws your attack clicks away while an item is in use.
  Pressing attack yourself lowers a shield that is only held after a dive, or only up for a smash that could come (a
  lunge they could jab, a glider who could turn at you): the click you made is held over the tick it comes down and
  goes out on the next, and those could-be smashes are left alone for **Stand down for**. A smash that is on its way
  keeps the shield up through your clicks. Until 0.9.30 every click stood it down for 30 ticks, and since you click
  all through a fight, that is when it was down: dives landed on a clicking player every time in a test (0 of 4).
  Clicks from modules (Auto Clicker, Trigger Bot) don't count.
- **Yield to your smash** (on). While Auto Mace has a smash of yours coming, the shield stays down: held up, the use
  key would stop your own hit.
- **Pearl Catch comes first.** Its key lowers the shield at once (your slot comes back), and the shield stays
  down until the catch has teleported you or failed: the catch needs the use key, the slot and the camera, and you are
  leaving anyway.
- Friends and teammates (Trigger Bot's list) and players in creative or spectator are left alone. The module list shows
  who is coming and in how many ticks, or why it can't raise (no shield, a menu open, another module has the hands).
- It only uses the use key, hotbar keys and simulated mouse movement, and claims the hands like the other defensive
  modules, so an attacking module doesn't click into the raised shield.

In a test with about 30 ms of ping, a player with a mace dropped 12 blocks onto a player standing still, spam-clicking.
Without a shield 3 of 4 smashes landed for about 25 damage. With Auto Shield all 6 smashes hit the shield and none of
them did damage. Dropped from 2 blocks behind, every smash that connected was blocked once the camera had turned (3 of
3), and an elytra dive from behind that came off the wings over the last few blocks was blocked both times.

At about 240 ms round trip, with the diver standing in view 16 blocks up before the drop:

| Test | Result |
|---|---|
| Lunge III jab from 8 blocks out and 8 up, then a mace (the attacker's Auto Mace) | Blocked 6 of 6 with Fast approaches (0 of 6 without: the shield was still going up, about 21 damage each) |
| Diver drifting over your head, coming down on the far side | Blocked every smash that connected; the shield was within 1–2 degrees of them while in reach (3–19 before) |
| Side drop, straight drop, from behind | Every smash that connected was blocked |
| You sweeping the mouse sideways at about 225 degrees a second through the dive | Blocked; the camera trails them by about 21 degrees at that sweep |
| A Lunge spear holder hopping 3–9 blocks away, a mace holder hopping 1.5–2.5 blocks away | Never raised (the old forecast raised it for 7 ticks in one case) |

Those results were taken before 0.9.30 at a round trip that was steadier than the test rig gives now. In 0.9.30's
tests (a lag proxy adding 120 ms ± 30 each way, measured round trip about 330 ms, the module list's Lead 17 ticks):

| Test | Before 0.9.30 | 0.9.30 |
|---|---|---|
| Mace dropped 16 blocks onto you standing still | 0 of 3 blocked (about 28 damage each) | 6 of 6 |
| The same with you clicking attack every 0.3 s | 0 of 4 | 4 of 4 |
| Lunge III jab from 8 out and 8 up, then a mace, you facing them | 0 of 8 | 5 of 6 |
| The same from behind you | | 3 of 6 |

The shield can't beat physics: from the jab to the hit a lunge takes about 10 ticks, and at that round trip the
shield needs about 15 ticks of warning. Only the raise it makes before the jab, for a lunge that could come, can be in
time, and a lunge from behind also needs the camera to come round first. At a lower ping more of them are blocked. Glider turns are covered by the tests in the code, not yet in
game.

## Auto Stun Slam

The stun slam: falling onto a player who holds a shield up towards you, an axe hit disables the shield (whatever the
axe's charge) and a mace smash right after lands in full. The blocked axe hit still opens the server's hurt window with
nothing taken, so the mace isn't cut down by it, and the smash bonus doesn't shrink with the low charge after the axe.
With an axe and a mace in your hotbar, it picks the axe with its number key and clicks attack. In a same-tick slam it
clicks twice, and the moment the axe hit has gone out it turns the scroll wheel to the mace, so the second click is the
mace hit. The game sends the item you hold before each attack, so the server gets the axe hit, the mace, and the mace
hit together and handles them in one of its ticks. Otherwise the mace follows a tick or more later (**Mace gap**). Then it swaps back. You (or Auto Mace, which leaves the hit to it) keep the crosshair on
them; it never turns the camera.

- **Only when it fits.** Each tick it flies your fall on through the blocks, and the axe only goes out when you will
  still be in the air, in reach and past the smash's fall when the mace is due. It acts on a shield that faces you
  within its blocking angle and will be blocking by the time the hit gets there: a shield blocks once it has been up
  5 ticks, and what you see of it is half a ping late.
- **The game's cooldown.** An attack that hits nothing starts a 10-tick cooldown in which the game drops every attack. The
  axe waits it out instead of being clicked, marked as a slam and lost. Once the axe has taken the shield down, a
  short item use no longer throws away the mace: it waits inside its grace. An unbound hotbar
  key no longer stops either hit; the slot is set the scroll-wheel way. A same-tick slam counts only once the axe hit is
  confirmed, so a pick race does not spend the fall.
- **Any height.** Both hits in one tick need just one tick with them in reach while you're still in the air, and every
  fall that reaches them has one: the last tick before you land is enough, however fast you're falling. Until 0.9.30
  the mace went a tick after the axe, which needs two ticks in reach. Falling a block and a half or more a tick, you
  pass through the 3-block reach in one, so from about 20 blocks up the slam rarely fit and only the axe went out.
- **Fast dives with a gap.** With a **Mace gap** range that starts above 0, **Spear reach** (on) picks with a spear from your hotbar, the
  way [Spear Swap](#spear-swap) does, for a hit the plain reach doesn't make yet, so the axe goes out from up to 5.5 blocks and the mace still fits a tick later. The
  plain reach is tried first and the spear only for a fall too fast for it. Turn it off on a server that refuses hits
  from past the reach of the item they're made with. **Axe alone** (on): when there's still no room, the axe goes out
  by itself, which takes the shield down for 5 seconds, so your next smash lands in full. It also finds who the fall
  is going at well before the crosshair is on them (near the crosshair, or Auto Mace's target), and Auto Mace turns onto
  them a little sooner for a slam, so the reaction time and the turn fit into a fast fall.
- **Success rate** (default 100%) rolls once per player per fall; a failed roll leaves that fall to you (or Auto Mace).
- **Reaction** (default 0–50 ms) is the random time from first seeing the raised shield, up to 12 blocks off, before
  the axe may go out. It runs while you fall towards them, so the hit still waits for reach.
- **Hit timing.** **Early** (default) hits as soon as the slam fits. **Late** waits for the last tick that still leaves
  room for the mace, so the smash has the most fall behind it.
- **Mace gap** (default 1–2 ticks) is picked at random from the range for each slam, so they aren't all alike: at 0 both
  hits go out in the same tick, and at 1 to 4 the mace is picked by its number key that many ticks after the axe. A
  wider range makes same-tick slams rarer (0–1 about half of them, 0–3 about a quarter), 0–0 makes every slam a
  same-tick one, and a range from 1 up never does one, for a server that objects to two hits in one tick. Grim's
  experimental PacketOrderE check, for one, flags every same-tick slam (18 of 18 in tests) and none of 18 with a gap. A
  same-tick slam still fits the fastest dives best (from about 20 blocks up without a spear), so start the range at 0
  for those where nothing checks for it. Hits from past 3 blocks, which need the spear, leave at least a tick even
  then: Grim lets the spear stretch only the first hit of a tick, and flagged Reach for the second. When the fall
  is too fast for the gap picked, the slam uses the largest one in the range that still fits instead of being lost. A
  gap you had set above 0 is kept as it was; a saved 0 or 0–1, the old defaults, becomes 1–2. **Min fall** (default 2 blocks; the game needs more than 1.5 for a
  smash at all). The mace does the same damage either way: its smash bonus isn't cut by the charge the axe used up,
  and a tick later the charge has barely come back. Mace gap replaces Mace delay, so a saved Mace delay of 1 is not
  carried over.
- **Swap back** (on) after **Swap back after** ticks (default 1–2). Friends and teammates (Trigger Bot's list) and
  players in creative are left alone, and Shield Breaker leaves the shield to it.
- **Shield Nuker** shares the falls onto a shield with it: a fall the nuker takes (by its Mode) is left alone here.
- In a test with 120 ms ± 30 ms of lag each way, no spear, onto a player holding a shield up: 12 of 12 slams landed
  from 7, 20, 30, 40, 50, 60, 70 and 90 blocks (about 16, 33, 44, 53, 64, a kill, 85 and 105 damage; a local test, not
  6b6t). With the old
  next-tick mace, none of 4 from 30 and 50 blocks.
- Earlier, with the mace a tick after the axe (now Mace gap 1), falling 7 blocks onto a player holding a shield up: Auto Mace alone took 0 to 1 health (the shield ate
  the smash), with Auto Stun Slam about 20 (Early) and 22 (Late) every time it rolled to go. From higher up it used to
  fail: 1 of 4 slams from 20 blocks, none from 30. Now, with a spear in the hotbar, 4 of 4 from 20 blocks and 4 of 4
  from 30 (about 43 damage). Without a spear, or from 40 blocks (two blocks a tick, faster than Auto Mace's turn gets
  there in time), the axe goes out alone and the next smash lands in full.
- The module list says what it's doing (`closing in`, `waiting`, `slammed`, `axe alone`, `no room for the mace`,
  `no axe in hotbar`).

## Shield Nuker

Breaks a raised shield with mace smashes while you fall onto it: very short bursts of attack clicks, each one a whole
smash on the shield, until it breaks. Then Auto Mace (or the next click) lands the smash that is left on them.

**Why it works.** A raised shield takes a hit before the game checks the hurt cooldown, so every blocked hit wears it
down, several a tick, cooldown or not. It loses 1 durability plus the hit's damage. And a blocked mace hit doesn't
spend your fall, as the mace only does that for a hit that lands, so every click of a burst is a full smash on the
shield. A shield has 336 durability, so a few smashes from a decent fall break it. The slower you fall, the more
ticks you spend in reach, and the more clicks land.

- **Mode** picks the falls it takes, sharing them with Auto Stun Slam, since the two can't work the same fall:
  - **Always**: every fall onto a raised shield.
  - **Chance** (default): **Chance** (50%) of them, rolled once per player and fall. The rest go to Auto Stun Slam.
    A rise in the air (a Wind Burst bounce, a wind charge) starts a new fall, rolled afresh.
  - **Fall speed**: only when the fall will be slower than **Max fall speed** (20 blocks/s, about a 7-block fall) by
    the time their head is in reach, worked out from your speed and the drop left, so a high fall goes to Auto Stun
    Slam from its start, in time for its reaction. Once it has started on someone, it keeps going even if the fall
    speeds up.
  - Without Auto Stun Slam to hand (it's off, or there's no axe in your hotbar), it takes the fall in every mode.
  - A fall that won't be past **Min fall** by the time their head is in reach is left to Auto Stun Slam and Auto Mace.
- **When** it clicks: you are falling (past **Min fall**, 1.5 blocks, so every hit is a smash), not gliding, with a mace
  in your hotbar, onto a player whose shield is up and facing you, and your crosshair is on them. The fall is the one the
  server has, as Auto Mace counts it: after a Wind Burst bounce your own client still shows the last fall, and a click on
  it would be a plain hit. It never aims: the crosshair is yours, or Auto Mace's, which keeps turning onto them and
  leaves the clicks to this module. It only holds the hands on the ticks it clicks, so Auto Mace's turn goes on between
  bursts and while they strafe off the crosshair.
- **Bursts**: **Clicks per tick** (2-3), for **Burst** (2-3 ticks), then **Pause** (1-2 ticks), each rolled afresh.
- **Hands**: the mace is picked by its number key in the same tick as the first click, and it stays in hand for the
  rest of the fall (the smash after the shield breaks needs it). **Swap back** (on) returns your slot when you land, or
  as soon as Auto Mace has finished its own smash there.
- **With the other modules**: Auto Mace leaves the clicks to it while it works, and smashes once the shield is down.
  Hit Select lets every click through, as a blocked hit wears the shield whatever the charge or the hurt cooldown.
  Hit Flick, Silent Aura and Shield Breaker stand down on its falls, as they do for a stun slam. Friends, teammates
  and players in creative are left alone. It waits while you use an item, while another module has your hands, and
  during the game's miss cooldown.
- The module list shows `aim at them`, `falling`, `nuking (clicks)` and `shield down`.
- **Input** is real: the mace's number key and attack clicks, through the game's own input step.

**Rig results.** Singleplayer, a player on the built-in server holding a shield up at you (the test server was down),
Auto Mace on, falling past it from different heights, its shield's durability read from the server:

| Fall | Auto Mace alone | Shield Nuker |
| --- | --- | --- |
| 6 blocks | | 5 smashes in 3 ticks, 98 (2-3 clicks a tick); 6 smashes, 120 (1-2 clicks a tick) |
| 8 blocks | 1 smash | 4 smashes in 2 ticks, 98 |
| 14 blocks | 1 smash, 50 | 5 smashes in 2 ticks, 164 (2-3 clicks a tick); 4 smashes, 136 (1-2 clicks a tick) |

- Fall speed, with Auto Stun Slam ready: a 6-block fall was nuked. On a 14-block fall the nuker held it while the fall
  was slow, then gave it to the stun slam once the fall passed 20 blocks/s, and the stun slam's axe and mace went out.
- Chance at 50% with Auto Stun Slam ready, 4 falls: 3 went to the stun slam and 1 to the nuker, never both.
- Hit Select on: the bursts went through (3 smashes, 108).
- Not tried: a real player, or an anticheat. Several attacks in one tick may be something a server checks for. If so,
  lower **Clicks per tick** to 1.

## Hit Select

Only lets the attack clicks that do something go out. A held click is simply not made: the game's attack step
doesn't run for it, so no attack is sent. It covers your own clicks and the ones Trigger Bot, Auto Clicker
and Auto P-Crit make; Trigger Bot asks it first and waits instead of spending a click.

- **Skip hurt targets** (on). Your full hit gives the opponent a hurt window in which the server ignores
  another hit that isn't stronger, so the click does nothing (on 1.9+ it also spends your weapon's charge); timing the
  next click for the end of the window is what keeps a combo going. While the window your own full hit opened is still running (and in
  the moment before it shows, while the server's answer is on its way), your click is held. A window from fire, a fall
  or a weak hit isn't held, because a full hit still lands into it. The module remembers your last hit on each
  opponent, so a window is recognised even when more than one is in reach. A hit that goes into a window still running
  (a crit let through, or a full hit into a window from fire) opens no new one on the server, so the rest of that
  window is held for it too.
  **Count your ping** (on) lets the hit go a round trip before the window looks over, because you see it late and your
  click reaches the server late, so the hit lands as the window ends on the server; **Release early** (default 0)
  adds ticks on top. With Auto Clicker spamming 14–16 clicks a second, this gives one 92–100% charged hit every 11–12
  ticks.
- **Min charge** (default off). Holds a hit until the weapon is charged at least this much.
- **Let them hit first** (default off). When a new trade starts (nobody hit for a moment), your first hit waits for
  theirs, so yours is the counter, but only while they're within **Counter range** (default 3.6 blocks) and facing
  you: their hit leaves you in i-frames, so your counter lands while theirs is the one with no answer. **Counter
  wait** (default 600 ms, counted from the first held click of the trade) is the longest it waits.
- **Wait for sprint** (default off). Holds a hit while you're actually moving forward on the ground and not
  sprinting: a sprint hit knocks back more than twice as far as a standing one, so a tick or two for the sprint to
  come back after the last hit is worth more than the weak hit. It only waits while the sprint can come back (the
  sprint key or Auto Sprint is engaged, or your own hit just reset it), so standing still never holds your clicks.
  Capped by **Max hold**, and a crit never waits for it.
- **Buffer click** (on). The last held click is sent the moment the hold ends, if that's within **Buffer time**
  (default 150 ms), so a click made a tick too early still lands. It is only sent at the
  opponent it was made on: if the crosshair has moved to someone else, it isn't sent at them.
- **Limits.** **Always allow crits** (on) lets a charged falling crit through, unless your last hit was a crit too (an
  equal hit into its window does nothing). Spear stabs are never held: their knockback lands even into a hurt window.
  Neither is Shield Breaker's axe hit: the shield is disabled whatever the charge or the hurt window.
  Nor are Auto Stun Slam's axe and mace hits: the blocked axe hit leaves a hurt window with nothing taken, so the
  mace lands in full into it.
  **Max hold** (default 700 ms) caps any streak of held clicks, so you're never left unable to hit (Min charge isn't
  capped: the charge always comes). **Players only** (on) leaves mobs alone.
- The module list shows why the last click was held (`they're hurt`, `charging`, `their hit first`, `no sprint`).

A mace smash always goes out, as it hits for more than whatever opened the hurt window. A click it kept is dropped when
you change slots or start using an item, so it never swings a pearl or a block. Your ping is the low end of the measured
round trip, not the tab list, which reads 0 at first and is made up on some servers.

## Auto Web

Webs your opponent with a cobweb from your hotbar, but only when it is likely to catch them and it is a good moment
for it. Block reach (4.5 blocks) is longer than a hit (3), so a web put in someone's way stops them before they can
swing, and someone stuck in a web can't step out of your hits or a smash.

- **When** it webs (each one on its own switch):
  - **They rush you** (on): they run at you from outside hitting range, at least about half a walk's speed. The web
    goes in their way, as far from you as it can while still likely to catch them.
  - **You run** (on): you are at or below **Low at** (8 hp) and moving away from someone who is still coming after
    you. The web goes between you, to get away.
  - **Under your mace** (on): you are falling onto them with a mace in hand (2.5 blocks or more). The web goes at their
    feet, so they can't step out of the smash.
  - **After your hit** (off): in the 12 ticks after you hit them, where their knockback is taking them.
- **How likely** comes from where they are going: their speed over the last 3 ticks, and how long the web takes to
  be there (your turn at **Turn speed**, your ping and the game's smoothing of other players). The faster they move,
  the wider the spread of where they might be, so someone standing still is near certain and someone sprinting past
  is a long shot. A cell has to reach **Min chance** (75%), counting the 6 ticks after the web is placed, in which
  they can still walk into it. Of the likely cells, the one further from you wins, up to 3 blocks away.
- **Never**: someone already in a web, in water or lava, gliding or riding, or anyone the Trigger Bot target rules
  skip (friends, teammates, bots; mobs only with Target mobs). Never a cell you'd walk into yourself in the next few
  ticks.
- **Timing**: **Reaction** (80-160 ms) from the moment showing to the turn; the moment is checked again once it has
  passed. **Between webs** (1.5-3 s) is the rest after each web, half a second longer after a miss.
- **Camera**: **Keep view** (on) keeps your screen where you're looking while your player turns to the spot and back,
  the way Block Clutch and Silent Aura can: your mouse turns only your screen meanwhile, you still walk the way you
  look, and the server sees the same turn as without it. Off, the camera turns and **Look back** (on) turns it back.
  **Turn speed** (700-1000 deg/s) and **Swap back** (on), the swap after **Swap back after** (50-150 ms). The turn goes
  to one point, picked near the middle of a face and clear of where the opponent's body will be when the click goes
  out, and keeps it; your player turns back as soon as the click is out, not after the server's answer. When Auto
  Lava is about to pour over the web, the turn is left where it is for it.
- **What it leaves to you**: it waits while you eat, drink or block, while another module has your hands, in a screen
  or Freecam, and where you can't place blocks (adventure, spectator).
- **Input** is real: number key, camera turn, use click. The click only goes once the view as it is would put the web
  in that cell, by the game's own crosshair (an opponent's body in the way takes a different face).
- The module list says `no webs` or `hands busy` when that's what stops it.

**Rig results.** Singleplayer, flat world, default settings, a husk (a zombie that doesn't burn in daylight) as the
opponent, with Target mobs on:

| Moment | What happened |
| --- | --- |
| They rush you (husk at about 0.3 blocks a tick, 9 blocks off) | Seen at 4.6 blocks, web 0.35 s later in its way; stuck the tick after, slowed from 0.30 to about 0.07 blocks a tick |
| You run (4 hp, walking backwards, husk chasing at 0.23 blocks a tick) | Web in its way about 2.5 s into the chase; stuck 4 ticks later, 4.5 blocks behind you |
| They rush you (husk at 0.65 blocks a tick) | No web: too fast for any cell to reach 75% |

- One attempt in the run test gave up as soon as it started to aim and webbed on the next go. **Under your mace** and
  **After your hit** weren't tried in game, and nothing was tried against a real player or an anticheat.

## Auto Lava

Pours lava on your opponent from a lava bucket in your hotbar, only when it is likely to land on them and it is a
good moment, and scoops it back up with the emptied bucket once they are out of it.

- **When** it pours:
  - **Webbed** (on): they are stuck in a cobweb. The lava goes in the cell over the web (lava in the web's own cell
    would break it), so it runs down onto them while they can't get out. With Auto Web this is the usual combo.
  - **After your hit** (on): in the 12 ticks after you hit them, where their knockback lands them, but only with a ping
    up to **Max ping** (150 ms): with more, the lava lands where they were.
  - **They rush you** (on): they run at you from outside hitting range; the lava goes in their way.
- **How likely** is worked out as for Auto Web, against **Min chance** (75%). Someone holding a water bucket is ready to
  put it out, so it has to be 15% surer of them.
- **Never**: someone immune to fire or with Fire Resistance (where the server shows other players' effects), already
  in water or lava, gliding or riding, or on fire with **Skip burning** on (off). Never a cell with water in it or
  next to it, which would quench it. Never closer to you than **Keep away** (3 blocks flat), a block more for every
  block the ground it lands on is above your feet (it runs down to you; lava over a webbed head lands at their feet),
  and half as far again in the Nether, where it runs further.
- **Picking it up** (**Pick back up**, on): **Pick up after** (300-600 ms) once they have left the lava and the blocks
  around it, or after **Leave at most** (3 s) whatever happens. Left a few seconds, lava runs up to 3 blocks, so it
  is also scooped at once if you end up close to it. Lava you've walked out of reach of stays on its list and is
  scooped once you're back in reach. Auto Drain leaves this lava to it.
- **Timing**: **Reaction** (60-140 ms) and **Between pours** (1.5-3 s); **Camera** as for Auto Web. A webbed opponent
  is expected to move at a quarter of their pace, as the web holds them.
- **What it leaves to you**, **input** and the module list (`no lava`, `no bucket`, `hands busy`) as for Auto Web.

**Rig results.** Same world and husk, default settings:

| Moment | What happened |
| --- | --- |
| Webbed (a husk with no AI in a web 4 blocks off) | Poured over it 2 ticks after the web showed; the lava broke the web 1.5 s later; dead in about 2.5 s; lava scooped back |
| After your hit (husk knocked from 2.8 to 5.2 blocks) | The flight showed 6 ticks after the hit, lava 4 ticks later where it landed; dead in about 1.5 s; lava scooped back |
| They rush you (husk at about 0.2 blocks a tick) | Poured on the cell it was walking into, as it got there |
| A husk with no AI 2.8 blocks off, hit | Nothing poured: inside Keep away |

- In the rush test the husk knocked you about 5 blocks back from the lava, out of reach, and it was scooped the moment
  you were back. By then it had run 3 blocks towards you, which is why Keep away and Leave at most were raised (from
  2.5 blocks and 4 s) after that test. Not tried against a real player or an anticheat.

## Auto Sprint

Holds the sprint key for you. The game still decides when a sprint can start and stops it the same way (you have to
be moving forward with enough food, and not using an item or sneaking), so it never sprints where you couldn't.

- **It doesn't replace W Tap.** After your sprint hit, the held key turns your sprint back on within the same tick, so
  the client never tells the server it stopped, while the server has stopped it on its side. A W tap is still what
  makes your next hit a sprint hit. With both on, the key stays held through the tap.
- **Toggle sprint.** With the game's toggle sprint option on, it switches the toggle on and, when turned off, back off,
  including when you turn it off from a menu.
- **Swim** (on). Also holds sprint in water, so you start swimming. Off: lets go of it in water.
- **Save food at** (default 6, the game's own limit). Doesn't start a sprint when your food is at or below this, to
  make it last.
- Letting go of the key only stops a sprint from starting: one already running carries on until you stop moving
  forward, the same as when you let go of the key yourself. It pauses in screens and Freecam, and lets go of the key
  when turned off unless you're holding it yourself.

## Auto MLG

Saves you from fall damage with what's in your hotbar. Every tick in the air it follows your fall to the ground: the
blocks under your hitbox, your motion, gravity and air drag, and whether you're holding a movement key. It works out the
damage the way the server will (the fall so far, the safe fall distance and fall damage attributes, Feather Falling,
Protection, Resistance, and what you'll land on: water, powder snow and slime already save you, hay, honey and beds
take some off). If the fall is worth saving, it picks a resource and the tick to use it on.

- **When.** **Min damage** (2 hearts) is the smallest fall it acts on. **Always save lethal falls** (on) also takes any
  fall that would kill you, whatever Min damage says, and takes the hands from another module for it (never from Auto
  Totem). **Leave mace dives** (on) leaves a fall to you when it's a mace smash you're making: you have a mace in the
  hotbar, someone is within reach of where your fall can still take you, and you're going for them (mace or spear in
  hand, looking within 45 degrees of them and not steering away, or Auto Mace is on and lining it up). It works out how
  much of your remaining steering getting there takes. Up to half of it and the fall is all yours: no camera, no pearl,
  no water. More than that, or someone you could reach but aren't going for, and a save waits until the last moment that
  still works. Someone you can't reach any more (too far off, in a cave under the floor, or you're flying away from
  them) doesn't count, whatever you hold or click, so that fall is saved like any other. A click on someone that can be
  a smash holds it for your ping and 3 ticks more, until the server has answered. At that last
  moment, the turn for a bucket starts about 9 ticks before the click, and a pearl goes about 15 ticks before you
  land. It also waits while **Block Clutch** is catching you at a bridge's height, and plans the fall as
  usual if that can't.
- **Resources, in this order.** **Water bucket** (not where water boils away, like the Nether), **Powder snow**,
  **Slime block** (not while you hold sneak, which takes the bounce away) and **Hay and honey** (80% off, only when that
  brings the fall under the line). Each goes down by clicking the top of the block you'll land on, which has to be
  within your block reach (4.5 from the eye) while you're still above it. **Pick water back up** (on) fills the bucket
  again from the water or powder snow after you land, following the source if you walk off it. Hotbar only: there is
  no time to open the inventory in a fall.
- **The reach window.** A fall gets faster each tick, up to about 3.9 blocks, and the ground is only in reach for the
  last 2.9 blocks, so a long fall can skip past it. The forecast knows ahead which tick, if any, is in the window.
  **Crouch for reach** (on) holds sneak on the way down for a bucket: the lower eye widens the window to 3.2 blocks. A
  block also needs a block of room under you, so its window is smaller.
- **Wind charge** (on). Thrown down so it bursts on the ground just before you land: a wind charge's blast counts your
  fall only from where it caught you, so you land as if from a couple of blocks. It reaches 2.4 from the burst, which is
  0.25 over the ground, so it has to go off while your feet are at most about 2.65 up and still in the air; the throw's
  tick and pitch (40 to 90 degrees down, the four ways round) pick which tick that is, thrown in the last 8 ticks so the
  flight stays short. The forecast follows the charge with the movement it takes from you, keeps it clear of your
  hitbox (it would burst on you, up in the air), and leaves room for the game's scatter. It aims for a burst close
  under you, within 1.6 blocks of your feet, so a knock or a small error still leaves you inside it. A burst at the edge
  of its reach is the last resort, after water, blocks and a pearl. Your movement keys are let go of until the throw is
  out, since turning the camera would turn the way you drift with it. It is often on a single tick: if the server gets
  one of your moves a tick early or late (lag, a slow frame), it misses. Falls of up to about 11 blocks have a throw that
  catches you a tick either way; past that there is usually only one tick, and from full speed (3.9 blocks a tick) on
  about a third of heights none at all. So on a fall that would kill you, a wind charge goes first only when it is sure;
  otherwise the pearl does. A fall you would live
  through gets any wind charge that can work, before the pearl.
- **Ender pearl** (on). When no tick will do, a pearl thrown up to 2 seconds before you land gets to the ground first
  and teleports you there, for 5 damage (2.5 hearts, less with Feather Falling) and a few blocks to the side. It's only
  spent when the fall would cost more and at least **Pearl at** (5 hearts), or the fall would kill you and the pearl
  wouldn't. It goes 10 degrees off straight down on purpose, and up to 30 the faster you fall: when the network bunches
  your movement up, the server can move you below a pearl right after it's thrown, and one coming down your own column
  then lands on you and teleports you in mid-air. The forecast follows the slanted throw to where it lands, and tries
  the other three directions if the one you face lands somewhere worse.
- **Falls the client doesn't know about.** A mace smash resets your fall on the server, and a wind charge's blast caps
  the next landing's fall at the height it hit you, for 40 ticks on the ground and through any landing that costs
  nothing. A smash caps it at the height of the hit too, but Wind Burst's bounce ends that cap, so the fall after it
  counts in full. None of this tells the client, so the module reads it from the packets (the smash's 0.01 upward
  motion, also when you've swapped off the mace by then, and the blast's sound, size and push) and doesn't clutch a
  wind charge launch that won't hurt. An ender pearl landing does the opposite: the server resets your fall and ends
  any wind charge's cap when it teleports you, and the client hears only the teleport. The module tells a pearl's
  teleport by your own pearl still being next to where you land, and counts the fall afresh from there, so a wind
  charge jump into a pearl catch gets its clutch.
- **The camera.** The view turns down to the spot by simulated mouse movement (**Turn speed**), starting about 12 ticks
  before the click (2 seconds for a pearl), and turns back afterwards (**Look back**); the slot goes back too (**Swap
  back**). A held use key is let go of first, since the game throws clicks away while you eat or block.

Results at 240 ms round trip, Tester at full health with Health Boost so every fall could be measured (the wind charge
runs had ±30 ms of jitter on each packet and a test client rendering in software on a busy machine, which bunches its
moves far more often than a normal client does):

| Fall | Hotbar | Result |
| --- | --- | --- |
| 10 to 150 blocks | water bucket | 0 damage every time, bucket back each time |
| 50 to 54 blocks, 12 heights a third of a block apart | water bucket | 12 of 12 saved |
| 200 to 204 blocks (about 3.8 blocks a tick), 12 heights | water bucket | 11 of 12 saved (10 of 12 with Crouch for reach off) |
| same 12 heights | water bucket and ender pearl | 12 of 12: the gap height took the pearl, 2.5 hearts |
| 90 to 110 blocks, 8 falls | ender pearl | 8 of 8 at 2.5 hearts (thrown straight down, 2 of 10 landed on the thrower) |
| 20 and 60 blocks | powder snow | 0 damage, bucket back |
| 60 to 63 blocks, 10 heights | slime block | 6 of 10 saved (the smaller block window) |
| 12 to 60 blocks, holding W | water bucket | 0 damage, bucket back after walking off |
| wind charge launches, Min damage 0.5 | water bucket | never clutched, no damage |
| 12 and 30 blocks at 20 health, Min damage 20 hearts | water bucket | 12 left alone (9 damage); 30 (lethal) saved |
| 9 to 70 blocks, 21 heights, twice | wind charge | 31 of 42 saved: 16 of 18 up to 29 blocks, 15 of 24 past 30 (one tick in reach), every miss a move of yours reaching the server a tick early or late |
| 150 to 154 blocks (about 3.1 a tick), the 8 catchable heights | wind charge, steady 120 ms each way | 6 of 7 tried saved (one too close to the edge of reach was left to the pearl) |
| same | wind charge, 120 ± 30 ms each way | 8 of 16 saved |
| 150 to 154 blocks, lethal | wind charge and ender pearl | the pearl every time (5 of 5), 2.5 hearts |
| 8 to 66 blocks, survivable | wind charge and ender pearl | the wind charge first; 5 of 8 saved at 0, misses took the fall |

## Anti Void

Saves a fall into the void with an ender pearl. Each tick in the air it forecasts your fall with the game's own air
physics. When the fall ends in the void it looks for the throw that has you standing again soonest: it goes through the
ground around you from the nearest outwards, works out a flat and a high throw to each block top, and flies the
promising ones through the world. In the small test world below, the throw was found on the tick the void was seen or
the next one (noted in the first runs); how long it takes on a real map has not been measured (**Log throws** writes it
down).

- **What counts as a landing.** The pearl comes down on a standable block (a sturdy top with two free blocks above)
  before the void kills you, and you come to rest there: the server puts you where the pearl was a tick before it hit,
  and you keep the speed of your fall. A pearl against the side of an island puts you beside it and you fall on, so that
  is no landing, unless there is ground less than 8 blocks below. Pearls are not aimed at floors made only of bottom
  slabs, stairs, carpet, thick snow, farmland or dirt paths; one bare full block among them in reach is enough. Throws
  that work however the pearl scatters go first. The earliest wins; within 5 ticks of it, the one nearer where you last
  stood on safe ground and further from players who are not your teammates. That is often the platform you just left.
- **Not on the edge.** Of the ground chosen, the pearl goes to the spot with the most room, up to 4 ticks later than the
  soonest one each time it is worked out again, so it can add up while the camera turns: a server that has lost or not
  yet read one of your moves gives the pearl a different speed, and it then comes down blocks shorter or further. On
  small islands, or once you fall fast, no spot is safe from a lost move.
- **Not at a block in front of you.** Servers count a pearl thrown with the crosshair on a block within reach as a click
  on that block, and some anticheats (NoCheatPlus) cancel it. So the throw goes along a view clear of blocks, over a
  plain block only when no clear view is likely to save you, and never over one a click would use (a chest, a bed, a
  door). If the server cancels a throw all the same, the next one goes out as soon as the pearl is back in your slot,
  without waiting for the cooldown shown, which the server then doesn't have. That retry is an ordinary use click: while
  the pearl shows its cooldown the game goes on to the off hand, so it can also use what you hold there (eat, throw or
  place it).
- **What counts as a void fall.** A fall that the keys you hold don't land on anything: slabs, stairs, carpet, chests
  and water count as floor too, but the side of an island doesn't. A block is ground only with room to stand on it, and
  a wall stops you in the forecast as it does in the game. Your own jump is left alone until you are below the height
  you jumped from. **A drop onto ground is a landing even when it is deep enough to kill you:** while the keys you hold
  bring you down on something, Anti Void does nothing. Auto MLG is the module for that. Nothing is done in creative,
  while gliding, with Slow Falling or Levitation, in a cobweb, or in Freecam.
- **With an elytra on** (one that isn't worn out) no pearl is thrown at all, as you may be about to open it. If you
  don't open it, Anti Void does not save you.
- **You and Block Clutch first.** The throw waits while Block Clutch is catching the fall or still has a save to come,
  and while anything you could do with the movement keys may still land you: letting go now or later, pushing back, or
  steering to a lower island (any ground within reach of the keys counts; walls in between are not looked at). It waits
  only for as long as it knows a pearl that would still land you 3 ticks later, as surely as one thrown now, or as you
  would come down alive by letting go then. What runs out first is often the way back up to the platform you left, a
  few ticks into the fall; a lower island stays in reach for longer. Then Anti Void takes the hands, from any module
  but Auto Totem, Auto MLG and Auto Pearl Catch. A fall that neither the keys nor Block Clutch could save is thrown
  on the tick the search finds a throw, for a jump of your own once you are below where you jumped. When that throw may
  miss, depending on how the pearl scatters, or has a block under the crosshair, it waits as long as a better one is
  known for 3 ticks later.
- **The keys stay yours** up to the throw. When only letting go of a key would land you, that is your move: Anti Void
  does not do it for you, it throws the pearl while one still lands.
- **The throw** is real input: the number key picks the pearl, the camera turns (**Turn speed**), and the use key is
  clicked on the first tick the view as it is does what was planned: the ground chosen, or some as soon, as safe, with
  as much room and no further from where you stood. Another island the turn sweeps over doesn't count. The throw is
  planned from where you will be after the turn and worked out again every tick on the way. From the start of the turn
  until you stand again your movement keys are held up; one you never let go of stays up for half a second more, so it
  can't walk you off again. Right-click and attack are held up until the click. The slot (**Swap back**) and the view go
  back 2 ticks after it. If the game drops the click, it is tried again. While a pearl of yours is in the air that will
  land you, no second one is thrown. Only pearls in the hotbar are used, not one in the off hand.
- **Why nothing is thrown** is in the module list: `no pearl`, `pearl cooldown`, `pearl in flight`, `screen open`,
  `hands busy`, `planning`, `no landing`, `waiting for clutch`, `you can still land`, `a surer throw is coming`,
  `wearing an elytra`. **Log throws** writes the forecast, the throw and the click of every fall to the game log, and
  for every tick how many milliseconds the search took.
- **Settings.** **Void kill height** (-1, what BedWars1058 uses: counts only while the sidebar shows a BedWars game, and
  stands for the bottom of the world anywhere else, and on a map you have stood below it on; any other height counts
  everywhere), **Pearl range** (40 ticks of flight), **Turn speed** (700-1000 deg/s), **Swap back** (on), **Plan
  budget** (2 ms, at least 1), **Log throws** (off). Plan budget is for all planning of a throw in one tick: finding
  one, finding one that lasts longer, and moving it to a spot with more room. What doesn't fit goes on next tick. The
  step under way is finished, and whether to click or wait is checked either way, so a tick can run over. In simulated
  falls, going by how often the world is looked up, 19 of 20 ticks at 2 ms went over by a tenth at most and the worst by
  half. The forecast of the fall comes on top, and the first fall after starting the game costs more.

**Rig results.** Local servers with a simple test world: a 5 x 5 platform and a 7 x 7 island at the same height over
open void, default settings. No real map and no real BedWars sidebar, and only a few falls of each kind.

On Paper 1.21.11 with Grim and NoCheatPlus at their defaults:

| Fall | Ping added | Result |
| --- | --- | --- |
| Hit off the edge, walked off | none | 4 of 4 and 3 of 3 saved |
| Over the void with only the island to land on (6, 14 and 25 blocks away) | none | 6 of 6 saved |
| Platform 21 blocks thick: hit off, walked off | about 90 ms | 3 of 3 and 2 of 2 saved |
| Blown off | about 90 ms | 3 of 3 saved |
| Over the void with only the island to land on | about 90 ms | 3 of 3 saved |
| Sprint jump over 5 blocks that came up short | about 90 ms | 2 of 2 saved |
| Walked off before the jump, the key pressed too late | about 90 ms | 5 of 5 saved |
| Sprint jump over 3 blocks that landed | about 90 ms | no pearl in 4 of 4 |

- With about 90 ms, each fall saved took one pearl.
- **Anticheat:** no Grim alert came from the throws. Its 4 Timer alerts of that session all came 2 seconds after the
  player joined, before any fall.
- **What it cost:** a tick's planning took about 1 ms on average, less than 2.9 ms in 95% of ticks, and 14.5 ms at worst
  (22.7 ms on the very first tick after starting the game), on a loaded machine.

What only earlier versions were tried with:

- **Every first pearl cancelled** by a test plugin, same server, no ping added: the second went out at once each time.
  It saved 2 of 2 hits off the edge. After 2 walks off the edge and 1 fall over the void you were too low by then for
  any landing. NoCheatPlus itself cancelled no throw.
- **Without Anti Void**, the jump taken too late killed you in 2 of 2.
- **Where pearls came down** on the island, same server: 1.4 to 4.3 blocks in from its edge.
- **On a vanilla server**, about 90 ms, islands 21 blocks thick: hit off while pushing back, 2 of 2 saved. Walked off
  with W held onto an island 24 lower, then off that: no pearl for the first drop, then saved, 2 of 2.
- **With Block Clutch, Auto MLG and Anti Fireball on too** (vanilla server): 2 of 2 hits were saved by Block
  Clutch pushing back and 5 of 5 blasts were hit back by Anti Fireball, without a pearl; 3 of 3 walks off the edge,
  which Block Clutch leaves to you, were saved by a pearl.

Unit tests also play whole falls beside islands 1, 12, 20 and 60 blocks thick: walks, hits, blasts and jumps, servers
that throw the pearl with the speed of another move or cancel a throw, drops the player lands on a lower island by
letting go or pushing back, knocks backwards while facing another island, a Block Clutch that never catches.

## Anti Web

Gets you out of cobwebs. Water comes first, an ender pearl only when water can't be used.

- **Water bucket** (on). Running water breaks webs. It works out how the water would spread from every spot you could
  empty the bucket into, and takes the one that clears all the webs you hang in soonest with the least turning. For a
  web at your feet or your head that is usually a look down: a bucket clicked at a web from inside it goes to the side
  you look away from, so the water ends up on top and runs down through it. Webs its water doesn't reach are done with
  a second bucket. Water that did nothing (someone took it, or the server refused it) isn't tried in the same spot
  again for 5 seconds.
- **Pick water back up** (on). Refills the bucket once the webs are gone. Often your eye is in the water by then and the
  camera doesn't have to move for it.
- **Ender pearl** (on). Webs don't stop a pearl. It is used when there is no water bucket in your hotbar, no room for
  the water, or in the Nether, where water evaporates. It lands you at least 3 blocks away, on ground clear of webs,
  lava and fire, and away from the nearest enemy. Closed in on all sides there is no such landing and nothing is thrown.
- **Enemy range** (12 blocks). A pearl is only thrown with an enemy this close, so one isn't wasted on a web you can
  just walk or cut your way out of. 0 always throws. Water doesn't need an enemy. Teammates don't count.
- **Delay** (50-120 ms) is how long you have to be stuck first, **Turn speed** (700-1000 deg/s) is for the camera.
- **What it leaves to you.** It waits while you eat, drink or block, and while you're about to cut the last web by hand,
  as with a sword. While the water runs, your hands, slot and view are yours. It takes the hands from modules that
  attack, but not from ones that are saving you (Auto Totem, Auto Pot, Auto MLG, Anti Void, Block Clutch, Pearl Catch,
  Anti Crystal, Auto Shield, Anti Fireball). Nothing is done in creative, in Freecam, while riding or with a screen
  open. Only the hotbar is used.
- **Why nothing happens** is in the module list: `no water`, `no room for water`, `no enemy near`, `no landing`, `pearl
  cooldown`, `item in use`, `cutting`, `hands busy`.
- **Input** is real: number key, camera turn, use click.

**Rig results.** Standing still on a flat floor, default settings except Enemy range 0 where a pearl was wanted.
Time from being webbed until free, in singleplayer and with about 100 ms of ping:

| Webs | Way out | Singleplayer | 100 ms |
| --- | --- | --- | --- |
| at your feet | water | 0.6 s | 0.8 s |
| at your head | water | 0.6 s | 0.7 s |
| feet and head | water | 0.8 s | 1 s |
| three high | water from the side | 0.9 s | 1 s |
| 3 x 3 x 2, standing in a corner of the middle | water, twice | 2 s | 2.3 s |
| feet and head, no bucket | ender pearl | 0.5 s | 0.6 s |

- The bucket was full again, and slot and view back, after every one of them.
- **Anticheat** (Paper 1.21.11, one or two runs of each layout): nothing on NoCheatPlus 3.17.1 or Intave 15. Grim
  flagged its movement check (Simulation) in some of the washed webs. It does the same with the module off and the water
  put there by a command, so that is Grim and water in webs. One GroundSpoof came up once and not again.
- Not tried: a real opponent, being hit while in the web, webs placed again as fast as they are washed away.

## Block Clutch

Catches you on blocks when you're knocked off a bridge, towards the void or a drop of at least **Min fall** (6 blocks).
It is the block clutch players do by hand: turn round, look down at the side of the bridge, and place blocks out from
it under where you're flying, before you're below it.

- **What counts as a knock.** A hit's knockback (from a player, a mob, an arrow) or a blast's push, until you're down
  somewhere you stay. A catch that is dropped (hands taken, no blocks, plan lost) does not end the knock: the next tick
  still knows the fall came from a knock. The server also sends your motion after damage that doesn't push you (fall
  damage, a cactus, fire), and that isn't a knock: only motion that comes right after damage from something is. The
  burst of your own wind charge (a wind charge jump) isn't one either, even within a few ticks of a hit; a wind charge
  burst is told by its sound, so only someone else's counts as a blast.
- **Pushing back.** When holding the movement key back the way you came would land you on the bridge, it does that
  instead of placing: the key nearest straight back is held until you're standing again, with no turn and no block. A
  hit just after a jump needs this most. The server takes it while you're still in the air, so it adds no lift, and you
  slide flat off the edge and drop right beside it. A block there needs a turn of most of a right angle down to the
  bridge's side, and by the time the crosshair is on the face you're falling through the cell it had to go in. If
  pushing back stops being enough partway, the block catch takes over on the same tick. A knock that comes during a
  catch of your own jump, or while your keys are held up after one, is planned again from where it throws you.
- **Your own falls.** Walking or jumping off an edge yourself is your move, so it waits until you can't save it: not
  while letting go of your keys, or pushing back the way you came, would still land you on something. In the air that
  push is weak, so a jump with no movement key held that carries you past the edge would come down in the void: with
  **Own falls** on it is caught as you take off (see below). A walk off an edge is left to you: on the ground pressing back stops you in a
  tick or two, and once you're off it the block under the edge can't go in any more (the **Bridge guard** stops the
  step itself when it is on). While you hold a movement key, the fall stays yours for as long as anything you could
  press would still land you somewhere (a ladder, vines or a cobweb count) and a catch could still follow, so a diagonal hop or a strafe you're about
  to correct isn't cut short. **Own falls** sets which ones it catches: **Void** (into the void, or a fall that would kill you, such as a deep pit; recommended),
  **Void and drops** (also drops of Min fall), or **Off** (only knocks). Walking down stairs is left alone: the
  floor lookup follows a stair's lower step under your feet even when the block's upper step is above them, and an own
  fall is not caught while you are still on the ground or only stepping down a block (a floor within one block below
  the height you left).
- **Jumps you can't make.** **Catch timing** sets when a jump of your own is caught once nothing you press would land it:
  - **Right away** (default) starts at once and places blocks one by one as you go, level with where you jumped. There is
    time to spare for each block, and you usually keep your speed.
  - **Last moment** leaves the jump alone for as long as a catch still works, then places everything in one go.

  Right away still waits for the last moment while you are placing by hand, hold a pearl or a wind charge, or wear an
  elytra, because then the jump may be going somewhere. A jump with no movement key held is caught as it takes off when its
  whole arc comes down in the void. A jump along the bridge, in place, or one that makes it across starts nothing. A jump
  that flies over the run comes down nearer its last block's edge, because a block can only go in once your eye is past its
  face; the **Spare block** goes under you while you slide (the bridge guard holds you if it can't).
- **Bridging with it.** Hold the way on and keep jumping, and one catch follows another. The view and the slot then stay
  as the last block left them, facing straight back along the way you go, with only the pitch following the blocks.
  They go back when you let go of the movement keys, have solid ground ahead, attack, pick another slot or move your
  mouse, and at the latest about a second after the last block. Going diagonally the blocks go on two sides in turn,
  so the view still turns on most hops.

  The pitch holds still where it can: a block waits up to 4 ticks for its face to come to where you already look. When
  the view does have to move, it goes to the middle of the face in one larger move instead of to the nearest spot that
  will do. A hop also places only the blocks it needs to come down on, because one more right under you would take a look
  straight down and back up. A small correction is left for when a block would miss otherwise.

  Your movement keys stay down for as long as that suits the next block. Letting go for every block slowed you to a
  drift, which put the next face right under your eye, and the view went down to it and back up on every hop. Now a hop
  lets go only when that brings you down on the block you have, or gives the next one an easier view. The run goes by
  the keys you really hold, so a tap to the side moves the aim with you.

  Two turns of the camera can come out exactly alike, and Grim flags that before two blocks in a row
  (DuplicateRotPlace). When a turn would match one from around the last block, the camera turns one mouse count further
  (about 0.15 degrees). Going due south the view stays just beside 180 degrees, because NoCheatPlus counts a step from
  180 to -180 as a full turn (Scaffold, Rotate).
- **The flight.** Every tick after a knock or a jump off an edge it follows you the way the game moves you: gravity and drag in the air, the block's slipperiness on the tick the hit
  lands while you're still standing, and the slide along the ground after a landing until you stop. A knock that
  doesn't lift you, which slides you slowly off the edge and straight down beside it, is followed too. Walls count: a
  jump that comes up just short hits the side of the far platform and drops down it, so it is caught.
- **The run of blocks.** It looks for the empty cells whose tops you'll pass down through, and the shortest run of
  blocks (at most **Max blocks**, 6) from something solid out to one of them. A block can only be placed on a face your
  eye is outside of, since the crosshair can't reach a face from behind it, so the run is timed to your flight. You
  fly out past the side of one block, and the next goes on it. None may go into your hitbox (the game refuses that),
  each must be in reach, and you have to stop on the last with at least 0.15 of your hitbox over it. A landing on the
  last few hundredths of a block slides off it. Of the runs that land, it takes the fewest that leave **0.45 of a
  block of room** in front of you: any small step, slide or late key press afterwards still stops on blocks. Runs with
  less room only win when nothing better fits in Max blocks. It also prefers a run whose last block is down a few ticks
  before you land to a shorter one that has to go in all at once, and one at your own height to one a block lower.
  A plain hit takes you about 2.5 blocks out (2 or 3 blocks),
  a sprint hit or Knockback I about 4 (4, or 5 with a spare).
- **Spare block** (on). The last block of a run goes in as soon as your eye is past the face it goes on, so it often
  ends up just behind you, and you come to rest near its far edge. When you would stop with less than 0.45 of a block
  to spare (a landing a little further than forecast would no longer hold), it places up to **two more blocks** past
  the run, within **Max blocks**. Your eye only gets past the last block's outer face as you slide out over its edge,
  so a spare goes in during the first ticks of the slide (3 at most), and everything is handed back right after. A
  Knockback I hit would come to rest 0.12 past the end of its third block: the fourth goes under you before you need
  it (a fifth where the flight still leaves too little). A landing that stops with your hitbox already over the next
  cell can't get one there (the game refuses a block that would go into you); the bridge guard covers its slide.
- **The click.** The camera turns only as fast as it has to: the turn is spread over the ticks left until the block has
  to go in, and the first block waits up to 3 ticks for that when the catch is just as good. A catch with no time to
  spare still gets a quick flick, up to your **Turn speed**. It leaves your view alone while it already meets the face,
  and otherwise takes one that meets as many of the next blocks' faces as it can, so your pitch isn't nudged for every
  block. A later block can wait up to 4 ticks when that saves a turn, and a small correction glides over the time there
  is. The aim is worked out from where your eye will be on the next tick: flying out, the view to the face gets flatter
  every tick, and one worked out from where you are now passes under the bridge.
  Where there is time, the click also waits a tick for the view to reach the server. On an uneven connection Grim checks
  a block against the view it already has, and refuses it when that misses (RotationPlace). The next block then goes
  against air (AirLiquidPlace), and you fall through blocks that only exist on your screen. It waits for your position
  too: right as you pass the face, the server can still have you above the old block, and NoCheatPlus refuses that click
  (BlockInteract, Direction). After the server moves you,
  no block is clicked for 2 ticks. A teleport that also turns you ends the look back. The plan times each block by how long
  that turn really takes at your **Turn speed**. The use click goes when the crosshair is on that face, once a tick,
  and right after it the camera heads for the next block's face, so a run can go down a block a tick when it has to.
  The block's slot is picked with its number key on the tick of the click only, so a tick with no click queues no slot
  press for another module to meet. Bridge blocks that open or react to a click (chests, crafting tables, note blocks,
  respawn anchors) aren't placed on.
- **The blocks.** A full solid block from your hotbar: the one in hand first, then the biggest stack. Not sand, gravel
  or concrete powder (they fall), slime or ice (you'd bounce or slide off), magma or TNT.
- **Your keys.** **Let go of movement** (on) lets go of the movement keys while it places, so you fly the way it
  planned (while bridging they stay down longer, see above). Bridging, a hop lets go of them for part of its way when
  that helps even with the setting off: held through every hop, they sped you up until the block under each landing
  could only go in from straight down, a tick before it, and Intave flagged about half of those bridges as Scaffold.
  The setting itself decides for saves from knocks and from falls that aren't part of a bridge. Once the last block is down, the keys, camera and slot (**Look back**, **Swap back**) go back as soon as the keys you're holding
  would still land you on the new blocks, and at the latest when you touch down. The look back is a glide of about a quarter of a second, and moving your mouse doesn't stop it: it
  goes where your mouse takes your view. While the camera turns back, W still means the way you were
  looking, not the way the camera faces at that moment. Keys go back as you hold them, even if
  another module had let one go: W Tap, Velocity, Wind Jump and Auto Mace leave the movement and jump keys alone while
  a catch or its keys-up save runs. The slot pick is a number key; the swap back turns the wheel at once, so a module
  that runs later in the same tick reads the right slot and its own pick is not queued beside it. Keys you hold work
  straight away; you don't have to press them again. It comes down at the height you left the ground at: a run one
  level above it is never used (it is often too high to land on by the time it can go in). If no run at or below that
  height fits, the module stops and leaves the fall to Auto MLG. A take-off on a slab is measured from the feet, so
  a full block one level up is still left out.
- **Keep view** (off). The same as Pearl Catch's: your screen stays on what you were looking at while your player
  turns round to place, and your mouse keeps turning your view (not your player, which holds the aim). Afterwards your
  player turns back onto your view at a base pace picked at random for each hold, plus your own mouse movement (not
  **Turn speed**), and the two join up again, in place of **Look back**; meanwhile your mouse turns both, so the gap
  only closes. If another module takes the camera, or the catch-up can't finish within 2 seconds, your screen jumps to
  your player's rotation. The server still sees every turn, as usual: only your screen doesn't show it. Your movement
  keys are translated to the key combination nearest to where you look, so W still walks about where your screen
  looks (within 22.5°); your clicks go where your player faces. If another
  module already holds your view, it is used as it is and not taken from that module. In a test with it on, plain hits were caught 2 of 2 and sprint-jumps into the void 3 of 3
  (the screen stayed facing forward through the half turn to place), and your player turned back onto your view after
  the catch.
- **Bridge guard.** On any tick your next step on the ground would take you off an edge with a drop of Min fall or the
  void below, it presses crouch. Crouched, vanilla's edge stop holds you on the block, so neither the slide after
  landing nor a key held the wrong way (with the view turned back, the key you held into the fall points at the void).
  A movement key still held when a catch lands walks on; the guard is what stops it at the edge of the new blocks
  (with the guard off, it can carry you off them). It crouches on the ground ticks between hops too: the crouch only
  clips that tick's step at the edge and keeps your speed, so the next jump still carries its momentum, while a hop
  landing near an edge with the keys still held would walk off at sprint speed. With **Keep view** it also checks the
  step your keys make the way your screen looks, which is where they push once your player turns back to it. Every
  other tick crouch is as you hold it, so you move at full speed along the bridge. **Bridge guard** is best on **Always**, can be **After catches** only (with **Guard for**,
  0 to 10 seconds, 0 turns it off), or **Off** when you want to walk or jump off freely. It never acts over ground with
  a short drop below, while you hold crouch yourself, while you hold jump, or while **Scaffold** is working the
  crouch key or another module holds the hands. Its crouch is the real key: if you were holding it, it stays held. If
  another module lets the crouch key go while the guard still wants it, the guard presses it again.
- **With Scaffold.** Crouched on the ground, or with Scaffold working the crouch key, a fall of your own off an
  edge isn't counted: the edge stop keeps you on. When Scaffold gives the crouch key up on an edge the guard still
  wants, it hands the held crouch straight to the guard, so there is no tick without the edge held. While Block
  Clutch is catching you or bridging (between hops too, until about a second after its last block), Scaffold and Fast
  Place stand down, so only one module places blocks at a time. In a test, Scaffold bridged backwards 394 ticks and
  Block Clutch caught the lab's knocks for 96, never both on the same tick; with right click held through a 72-block
  bridge, Fast Place clicked only on the ticks Block Clutch wasn't busy.
- **With Auto MLG.** Auto MLG waits while Block Clutch is catching you. When the run can't be done (too far out,
  no time, no blocks), Block Clutch lets go and Auto MLG plans the fall with your water, wind charges or pearls. Over
  the void the hands are taken from anything but Auto Totem, Auto MLG and a pearl catch that is already throwing.
- **With the other modules.** Auto Pot's low-health takeover, Anti Crystal's lethal takeover and Anti D-Tap's
  lethal takeover leave an active catch alone, so none of them can stop it halfway through the fall. Auto Totem can
  still take the hands for a totem swap: Block Clutch waits a few ticks for the swap and goes on with the fall if it is
  still on. W Tap, Velocity, Wind Jump and Auto Mace leave the movement and jump keys to the catch and to the keys-up
  save (Auto Mace also drops a glide it was about to start and gives the jump key back as held later), so they cannot
  push the player off the planned flight.

Results on a one-wide bridge at y -41 over the void (bedrock cleared) or over ground 20 blocks down. The test client was
behind 120 ± 30 ms of lag each way and rendered in software, so it turned the camera slower than a normal client. A bot
hit the Tester once from the bridge side and was moved away straight after. These runs were made on 0.9.36. The 0.9.37
changes (the 0.45 margin, two spare blocks and the bridge guard) and the 0.9.41 held-view/keys change are covered by
unit tests; they were not re-run in game here:

| Knock | Facing | Result |
| --- | --- | --- |
| plain hit (0.4 out, 0.36 up) | the attacker | 8 of 8 caught over the void, 2 blocks each |
| plain hit | along the bridge | 3 of 3, 2 blocks |
| plain hit | away from the bridge (a half turn) | 3 of 3, 2 blocks |
| Knockback I sword (0.7 out, a sprint hit's) | the attacker | 8 of 8, 3 blocks each. With **Spare block** (since 0.9.36): 4 of 4, 4 blocks, the fourth under where you stop, everything back 14 ticks after the hit |
| Knockback I | along the bridge | 3 of 3, 3 blocks |
| Knockback I | away from the bridge | 3 of 3, 3 blocks |
| Knockback I over a 20-block drop, water bucket in the hotbar too | the attacker | 3 of 3 caught on blocks, water not used |
| Knockback II (1.2 out) over the 20-block drop | the attacker | too far for the blocks a catch may place: left to Auto MLG, which saved 3 of 3 with water |
| Knockback I on solid ground | the attacker | nothing done, 2 of 2 |
| sprint hit, with Spare block | the attacker | 3 of 3, 4 blocks each |
| plain hit, with Spare block (lands with room) | the attacker | 3 of 3, 2 blocks each: no spare needed |
| plain hit, then S held for 2.5 s (towards the void once the view is back) | the attacker | 5 of 5 caught (2 blocks); keys back on touchdown, the edge guard stopped each at the end of the last block |

Your own moves, nobody hitting, at the same lag:

| Move | Result |
| --- | --- |
| sprint-jump off the bridge into the void | 9 of 9 caught (2 or 3 blocks), left standing on the blocks |
| the same, still holding W and sprint for 2.5 s | 7 of 7 caught (2 or 3 blocks). Keys and camera were taken for 10 or 11 ticks, the time it took to place; with W still held, the edge guard stopped each at the end of the last block |
| sprint-jump off the edge of a floating 7 × 7 platform, then S | 4 of 5 that went off caught (1 block, on the platform's side or on top of its edge block); the other placed its block but slid off. One more came back down on the platform by itself |
| walking hop at the edge of the platform, steering back with S | nothing done in 4 of 7. In the other 3 the S press reached the slow test client late, with W still carrying the Tester out, and a catch started at its last moment, then let go a tick later without a block once S brought the Tester back |
| the same right after a 6-block drop onto the platform (fall damage), still moving | nothing done, 5 of 6. The sixth placed a block: in the runs traced, those had hopped from past the edge, where steering back couldn't land them. 0.9.32 placed a block in 3 of 4 (the fall damage counted as a knock) |
| your own wind charge jump | not counted as a knock |

The test client turned the camera slowly (software rendering, a few frames a tick at best), which is why a catch of
your own starts a few ticks before the last possible one.

Since the flick turn (and with Keep view on, Max blocks 6), on the same rig. The planner was also made about four times
faster: a plan on a lone block took up to 190 ms of the game's tick before, which held back the frames the turn needs.

| Move | Result |
| --- | --- |
| sprint hit, facing the attacker | 3 of 3 caught, 4 blocks (0 of 2 before: the first block went in on the 6th tick, then one every 4) |
| sprint hit with Knockback I | 4 of 4, then 3 of 3, 5 blocks (0 of 3 before) |
| sprint hit with Knockback I, facing away | 2 of 2 |
| sprint hit from the side | 2 of 2 |
| plain hit with Knockback II | 2 of 2, 5 blocks |
| sprint hit with Knockback II | 0 of 2: about 0.93 blocks a tick, and a run grows only one block a tick once the camera is round |
| plain hit, facing the attacker or away | 2 of 2 each |
| hit just after a jump | 3 of 3, pushed back onto the bridge |
| diagonal sprint jump (W + A or W + D) off a lone block | 5 of 5: the jump flew untouched to its top, then 3 blocks were placed under it |
| three chained diagonal sprint hops across a 15 × 15 platform, off its edge | 2 of 2: no crouch or catch during the hops, the last one caught on 3 blocks |
| sprint jump off the bridge, keys held | 3 of 3 caught |
| walking off the edge, keys held | held at the edge by the guard |

Since walls count and jumps are caught right away, in singleplayer without lag. Sprint jumps with W, sprint and jump held,
taken off from different spots before the edge, over the void. "Before" is the version without the change:

| Move | Before | Now |
| --- | --- | --- |
| 4-block gap, far side 3 blocks deep | 2 of 10 caught | 5 of 5 |
| 5-block gap | 20 of 20 | 7 of 7 |
| 4 and 5-block gaps, diagonally | not run | 10 of 10 |
| 2 and 3-block gaps | not run | 12 of 12 landed by themselves, nothing placed |
| knocked off at 0.6 to 1.1 blocks a tick, into the open or towards a far side 5 blocks away | not run | 10 of 10, 2 to 5 blocks |
| 5-block gap, **Last moment** | not run | 6 of 6 |
| 5-block gap and knocks with **Keep view** | not run | 8 of 8 |

## Scaffold

Turns ordinary bridging into ninja bridging. Walk backwards off the end of a bridge (S, not W) looking down, with a block
in hand, and it works the crouch key for you. You only crouch on the tick your next step would leave the block, when
vanilla's edge stop holds you on it, and stand up again once the next block is down. The click for a block follows one
tick later, so the crouch and the stopped edge have had a tick to be sent to the server before it checks the place. You
walk at full speed between blocks instead of crawling crouched, one tick slower for each block. If you hold crouch
yourself, it's overridden the same way while it bridges. A crouch you already hold counts from the first tick, so
turning the module on does not cost a click.

- **Placing.** With **Place** on it also clicks once per block when the crosshair is on the side of the
  block you stand on that faces the way you're walking, and the block would go at the bridge's level, right next to
  you. The view is yours: it never turns the camera. The click goes out on the tick after the crouch: the game sends
  the use click before its input packet, so a click on the same tick can be checked from where you were before the edge
  and be refused. At high ping the server can still be behind, but the tick gives it the best chance. Crouched, the edge
  stop leaves your eye 0.3 out past the edge, and
  from there the crosshair meets that side only while looking down about 77 to 82 degrees. Outside that range you stay
  crouched at the edge rather than walk off, and the module's label says **look lower** or **look higher**. With
  **Place** off it only times the crouch, and you click.
- **When.** On the ground, holding S (and not W), looking down at least **Min pitch** (65°), with a full solid block in
  your main hand (the same blocks Block Clutch uses). Not while you hold jump, in water, on a ladder, flying, or while
  another module has the hands. Once it's started it keeps guarding the edge without blocks. When you let go of the
  keys it carries on until your slide has stopped, since a slide left alone carries on off the edge.
- **Real input.** The crouch key and use clicks; blocks that open or react to a click (chests, crafting tables, note
  blocks, respawn anchors) aren't placed against.

Results behind 120 ± 30 ms of lag each way. The Tester stood on the end of a 3-block bridge over the void, facing back
along it, and held S for 3 seconds. These runs were made before the click waited a tick for the crouch; the timing has
changed since, and they were not repeated:

| Setup | Result |
| --- | --- |
| looking down 80° | 9 or 10 blocks placed in 3 s (about 3.3 a second), never fell, 10 of 10 |
| the same, holding shift as well | 9 blocks each, 2 of 2 |
| looking down 70° (the crosshair can't reach the side) | no block, held crouched at the edge, 2 of 2 |
| looking down 86° | 1 block (placed on the way to the edge), then held at the edge, 2 of 2 |

## Elytra Fly

Flies your elytra where you planned it on the map, at a height over the ground, using fireworks
from your hotbar, with a camera that turns the way a hand would rather than snapping.

**Planning.** Open the map (M) and use its **Route** tab: **Goal** is one place to fly to, **Path**
is followed in the order you clicked it, and **Area** is swept back and forth. Picking a tool turns
**Draw** on, so the next click on the map adds to the plan (dragging still pans, and the Draw chip
turns clicking off again); right-clicking the map has **Fly here**, which sets the goal and starts at
once. The plan is saved with the map
for each server and dimension, and drawn over it: a gold ring for the goal, a cyan line for the
path, a violet rectangle with a preview of its lanes for the area. **Fly it** in the Route tab
starts the flight.

- **Height above the map** (24 blocks) is measured from the ground the map recorded under each
  point, so a plan made anywhere stays clear of the floor. **Over the hills** lifts it further where
  the loaded ground ahead rises. In the Nether the bedrock roof caps the height, so a plan whose points
  are below it still flies under it.
- **Look ahead** (24 blocks) is how far along the line the nose points: higher rounds corners more,
  lower hugs the drawn line. **Arrive within** decides when the end counts as reached.
- **Go round again** flies the path or sweeps the area again from its first point; **Land at the
  end** (on) comes down and lands where the route ends — it starts down about eight heights early, on
  a slope, so it doesn't arrive high and dive at the endpoint — and off leaves you gliding with the
  camera back in your hands.
- **Take off for me** jumps twice for you to start gliding (in creative it waits a little longer
  between the jumps, so the double jump doesn't toggle creative flight); off, it waits until you are
  gliding.
- **Glide trim** noses the aim down (+) for speed or up (-) to trade speed for height, and **Max
  pitch** caps how steeply it points.
- **Use fireworks** fires rockets from your hotbar (or your off hand) when the speed drops under
  **Rocket under** (22 m/s), while it still has height to gain (**Rocket to climb**), or when a slow
  nose-up glide is about to stall. It never lights one while its last rocket is still burning: a
  boost already holds about 33 m/s, and a second one on top only spends a rocket. **At most every**
  keeps a stack lasting, and the gap gets a little Gaussian unevenness. Rockets are fired from the
  selected hotbar slot, and your own slot is back in hand a tick after each one, so you can hold or use
  what you like in between; a slot you pick in flight stays yours. Fireworks in the off hand need an empty hotbar slot to hold while they fire (the use key tries
  the main hand first); with none it doesn't fire rather than use what you hold, and the module list
  says so.

**It holds a height instead of pointing at it.** An elytra pointed at a spot above climbs at full
pitch, spends its speed getting there and then has none left to stay up — which is how a flight ends
up in the ground. This one holds a climb rate, leads with the climb it already has so it settles onto
the height instead of porpoising through it, and never lifts the nose past what the speed can pay
for (nothing at all under 16 m/s). That makes fireworks matter: they keep the speed up, and with none
left in your hotbar or off hand it glides down and lands where it is (the module list says `no
fireworks`) rather than stalling and dropping.

The camera is never written directly: the aim is turned through the game's own mouse handling, so it
moves in your sensitivity, at most the high end of **Turn speed** degrees a second (easing down to the low end), and
bowed by **Curve**. The aim
itself is eased towards the plan instead of snapped to it (**Smoothing**), so a heading that moves a
degree at a time — a route point going by, the height control correcting — becomes one continuous
turn rather than a series of small ones. There is no added wobble or jitter: the movement is smooth
because the aim is, which is what makes it read as a hand on the mouse. A flick of your own mouse
stops the flight and gives you the camera (**Moving the mouse takes over**).

While it flies it holds the hands, so the combat modules wait instead of fighting it for the camera;
it pauses in screens and while another module has them. It needs an elytra in your chest slot and the
Map module on, and shows what it is doing in the module list (`lane 3/8 · 412m · 28 m/s`). It stops
itself if it hasn't got any closer for 20 seconds (a route behind a wall, say) and lets go of the
controls if it ends up in water or a vehicle; the module list says which. When the elytra is nearly worn
out (a glide costs one durability a second) it comes down and lands where it is, rather than flying on
until the glide stops in mid-air, and changing world or dimension ends the flight.

## Auto Clicker

Presses attack for you while you hold left click, at a click speed that doesn't sit still:

- **Rhythm.** The speed drifts between the two ends of its **CPS** slider (default 8–12), picking a new value to
  drift towards every **Speed change** seconds (0.9 by default), and every gap gets Gaussian **Jitter** (16 ms
  standard deviation by default). Neither side of a rhythm gap runs away: no two rhythm clicks are closer than one
  click at the high end of the range, and clicks land on game ticks (at most one every 50 ms), so the rate never
  goes above it. The module list shows the speed it is clicking at.
- **Realistic mode** (off by default, *"idk why you would use this"*): a long hold gets tiring and the speed wanders
  on its own. After **Drift after** seconds (4 by default) of continuous clicking, the click speed falls by **Drift**
  CPS for every further second (0.8 by default), up to **Max drift** (4 CPS) and never below 1 CPS; letting go of the
  button, pausing the clicker or opening a menu starts the hold fresh. On top of that, a random slow or fast period
  can start after **Phase frequency** seconds (2 by default; the wait after a period varies from half to one and a
  half times that). It moves the speed target by half to all of **Phase drift** (25% of the set speed, never above
  the CPS high end, never below 1 CPS) for **Phase length** seconds (1.5 by default, varying by a quarter either
  way), slowing down unless **Fast chance** (35% by default) rolls a speed-up. The module list shows the speed after
  both. Silent Aura's CPS mode does not have Realistic mode.
- **It starts before they're in reach.** **Preemptive** (on) watches the opponents closing on your crosshair, even
  outside reach: when one is about to arrive, a click is held for them, so it goes out on the first tick they are
  in reach that the game can click on them, whatever the rhythm and the set speed say. From then on until they arrive
  it stops clicking at the air, because each such swing locks your attacks for a moment and empties the weapon's
  charge. If they turn away, the ordinary rhythm goes on. The set speed is a floor between rhythm clicks, not on the
  hit already waiting for them, and clicks land on ticks, so the fastest it can ever go is one attack a tick (20 CPS),
  the slider's own maximum. The module list names whoever is closing (`closing · Steve 0.8s`) and shows `armed` once the
  click is held for them. **Look ahead** (300 ms) is how early it starts, up to a second; a sprint-jumping player closes
  about 0.35 blocks a tick, so the default covers a run at you from over two blocks outside reach. Someone strafing or
  backing away never counts: only a shrinking gap does, and the crosshair has to be on the line of them, so the click it
  holds is one that lands. Reach is measured along the crosshair, as the game does, so it holds on until they can really
  be hit, also with the crosshair on their chest or legs.
- **The first click of a hold is immediate.** Turning it on while already holding left click, or clicking after a
  pause, clicks at once instead of a whole gap later; a press of your own isn't answered with a second click,
  because the game clicks for that press.
- **Clicks wherever you are not looking at a block in reach.** It keeps clicking at nothing or at someone out of
  reach, so it is already running when a target enters range instead of starting only when the crosshair lands on
  them (the moment before they arrive is Preemptive's, above). A block inside reach pauses it: holding left click
  already breaks that block, and an extra click would only do what the held key does. When your crosshair goes from the
  block to someone in reach, it clicks on that same tick. Blocks past your reach do not stop it.
- **It never gets stuck in the game's attack lockout.** In survival a swing at nothing locks your attacks for 10
  ticks, and a menu that was open locks them until you let go of the button; with the button held neither clears
  early, so clicks into it are thrown away (on a server, where opponents slip out of the crosshair, that held the
  real rate to about 2 clicks a second, and closing chat or the inventory with the button down stopped it
  altogether). A finger clicking fast lets go between clicks and never sees either, so after a swing at nothing it lets
  go of the attack key in that same tick. The game clears the lockout at once and the very next tick can hit, so an
  opponent who crosses your crosshair right after isn't missed. If the lockout is on for another reason (a menu, or an
  opponent who slipped away on the tick of the click), it lets go for one tick. The same goes for a block: the held key
  starts breaking it on the next tick, instead of when the lockout has run out.
- **It works with Trigger Bot.** **Pause for Trigger Bot** (on) makes it stand down while Trigger Bot has
  someone in its sights, so Trigger Bot's charged hit lands instead of being cut short by a spam click; the module
  list says `trigger bot` while it waits. With both on, Trigger Bot handles the hits that count and Auto Clicker
  covers everything else you hold left click on.
- **Real input only.** It presses your attack key; the game's own attack step does the rest. It pauses in menus, in
  Freecam, while another module has the hands, and while you're eating or blocking, and picks up with a click the
  moment it can again (never sooner than one click at the high end of the range).

## Velocity

Takes less knockback from the hits you get, on both sides. **Mode** picks how.

- **Jump reset** (default) presses jump on the tick a hit's knockback reaches you, the way players time it by hand. The game
  handles the knockback before the tick, so the jump goes out on the same tick.
  - **Why it only jumps sometimes.** What takes the knockback off is the sprint jump: jumping while you sprint pushes you
    0.2 blocks a tick the way you face, and facing the attacker that cancels about half of a hit's 0.4. Any other jump
    only lifts you higher, so you fly further: in testing, standing still, a jump-reset hit sent the player 2.13 blocks
    instead of 1.99. **Only when it helps** (on) therefore jumps only while you're sprinting forward and facing into the
    knockback (within 60 degrees).
  - **Delay** (default 0 ticks) waits first; 0 takes off the most. **Jump when you land** (on) makes up for a hit that
    caught you in the air.
  - **Players only** (on) ignores mobs, explosions and arrows; **Min knockback** (default 0.15) ignores nudges.
  - **Hold** (default 1-3 ticks) is how long the jump key stays down, a random length for every jump. It comes up early if
    you're back on the ground, so a long press never jumps twice, and it's left alone while you're holding it yourself.
    Intave has a check for exactly one tick ("pressed jump for one tick on receiving velocity").
  - It does not jump while another module has the hands or Block Clutch is steering the movement keys. The module list
    shows jumps out of knockbacks seen (`3/5`).
- **Packet** changes the knockback the server sends before your game applies it. **Horizontal** and **Vertical** are how
  much of it you still take (0% each by default, where you keep moving as you were), **Only from hits** leaves launch
  pads and the like alone, and **Explosions** does the same to crystals, anchors and TNT. A wind charge always pushes you
  as usual. The server knows how far you should have moved, so an anticheat that checks velocity will notice:
  use Jump reset there.

Jump Reset used to be a module of its own. Its settings, key, module sets and macros carry over to Velocity.

**Chance** is rolled once per hit in both modes. **Measured** in singleplayer: a hit that pushes you back 1.99 blocks
does so by 0 at 0%, and by 1.00 at 50% Horizontal. On a Paper server with Grim, Packet at 0% was flagged as AntiKB
8 times in 8 seconds of being hit, and Jump reset not once.

## Auto Tool

Hold left click on a block and Auto Tool switches to the hotbar item that breaks it soonest, using the game's own sum:
tool and tier, Efficiency, and whether the block needs the right tool.

- **Switch delay** (50 to 150 ms) is how long you mine before it switches. Every switch takes a new random time in the
  range; set both ends the same for a fixed delay.
- **Swap back** (on) returns to what you were holding once you stop, after **Swap back delay** (150 to 300 ms, random too).
- **Save tools** (on) leaves a tool with 5 uses or fewer alone.

A switch starts the block over, so it stays on what you hold when that would finish sooner, and never switches for blocks
that break at once. Pick a slot yourself while mining and it keeps your pick until you let go. For a second after you hit
someone (a spear stab counts too) it leaves your weapon in hand, so a click that slips onto a block doesn't cost you
your sword. It waits while another module uses your hands and does nothing in creative.

## Inventory Manager

Saves how your inventory is laid out, and puts it back that way at the press of a key. Save one layout with your mace,
elytra and wind charges in the hotbar and one with crystals, obsidian and your sword, and go from one to the other in
the middle of a fight.

To set it up, arrange your inventory by hand, open the menu and press **Save** under **Layout 1**. Then pick a key in
**Key 1** and turn the module on. The next layout shows once the one before it is saved, up to six. **Save over**
replaces a layout with what you have now, and **Clear** empties it.

- **It doesn't have to be the same inventory.** Amounts, damage and enchantments can differ. The exact item comes first,
  then the same item with other enchantments, then one that does the same job (a diamond sword for a netherite one, or
  another color of wool). Potions, tipped arrows and enchanted books only match the same kind.
- **Missing items are skipped**, and a message says which of the hotbar's it didn't find. Whatever was in a place goes
  where the new item came from. Nothing is thrown out.
- **Armor is part of it.** A layout remembers what you wear, so one can have your elytra on and the other your chestplate.
  Armor goes on first. A piece with Curse of Binding stays where it is. Layouts saved before this was added leave your
  armor alone until you save over them.
- **How it moves things.** It opens your inventory with its key, moves the cursor over a slot and presses a hotbar key,
  or the swap hands key for the offhand. Armor, the hotbar and the offhand come first, so you can close the inventory as
  soon as you have what you need, or press the layout's key again to stop. With your inventory already open it arranges
  that and leaves it open. You can't walk or fight while it's open, like any time you open it.
- **Arrange** picks between **Everything** and **Hotbar and offhand**, which is faster. Your armor is arranged either way.
- **Move time** (70 to 120 ms) is how long the cursor takes to each slot. Changing half a hotbar takes about a second,
  and sorting a completely mixed up inventory about three. Lower is faster, but below 70 ms NoCheatPlus sometimes
  noticed a long one in tests.
- **Auto Totem goes first.** If it needs your offhand on the way, this waits, leaves that totem alone and goes on.

It does nothing in creative. Layouts are left out of shared settings unless you include personal ones, and resetting the
module from the terminal keeps them.

## Auto Burrow

Walls you in while you dig through a big bed defense. Hold left click on a block on the way to an enemy bed: if the bed is
covered with at least **Min layers** (2), whatever they are made of, it closes the open sides around you at your feet and
head, looks back at the block and goes on mining. The way to the bed stays open, and as you move up the tunnel it closes
the gap behind you.

- **What counts as a layer.** It counts the blocks on every way straight out of the bed and goes by the fourth thickest of
  the eight. A cover built as a box and one built as a pyramid count the same, a wall beside the bed adds nothing, and
  layers you already dug through still count.
- **Best block.** It uses the hotbar block that takes someone with iron tools the longest to break, and the next best when
  that runs out. Obsidian counts, so keep it out of your hotbar if you are saving it.
- **Place delay** (50 to 120 ms) is the random wait between blocks, **Turn speed** (900 to 1300°/s) how fast it turns.
- **Keep view** (off) keeps your screen still while your player turns. Others still see you turn.

**Your input waits.** From the first turn until it is back on the block, about a second and a half, your mouse, wheel,
movement, clicks and slot, drop, inventory and chat keys do nothing, letting go of left click included. A step or a turn
halfway would leave a hole. Escape or the module's key gets you out at any time. Being hit or losing the ground gives
everything back at once, and no run lasts longer than 5 seconds.

**When it stays out.** Not while you are walking up to the defense or in the air (pushing against the block is fine), not
on a block you have already put half a second or more of mining into (looking away starts it over), and not when another
module has your hands. It leaves your own bed alone when **Bedwars Intel** is on and knows your team; without it, it can't
tell whose bed it is. The module list shows why it does nothing: the layers when there are too few, "no blocks",
"burrowed", or "can't build here" when the server took every block back, after which it waits 5 seconds.

**Limits.** A roof is only placed where there is a block beside or above that spot to place it against, so in the open
your head stays uncovered. **Measured** in singleplayer against two layers of wool: seven blocks, roof included, in 1.2 to
1.3 seconds, the same with every key, the wheel and the mouse going wild meanwhile. Not tried against real opponents or
with an anticheat; a server that checks fast turns can notice it, so lower Turn speed if it does.

## Auto Drain

Scoops up lava and water that shows up near you with an empty bucket from your hotbar. Someone empties a lava bucket at
your feet or a water bucket next to you, and it turns to the source, picks the bucket, scoops it and gives your item and
view back.

- **Lava** and **Water** (both on) pick which liquids it goes for. Lava comes first when there are both.
- **Reaction range** (3.5 blocks) is how close to your body the liquid has to show up. It also has to be within reach.
- **Chance** (90%) is how often it reacts. Each source is rolled once, so a miss stays a miss for that source.
- **Reaction** (150-250 ms) is the wait from the liquid showing up to the turn, random in that range each time, and
  **Turn speed** (600-900 deg/s) is for the camera. **Look back** and **Swap back** (both on) give your view and item
  back afterwards, the swap after **Swap back after** (50-150 ms).
- **What counts as new.** It looks at the blocks around you every tick, so a source that wasn't there a tick before is
  new. Lakes and pools you walk up to were there all along and are left alone, unless you turn **Only new liquid** off.
  Water that grows back between two sources is left too, as scooping it does nothing.
- **Your own buckets.** Liquid you empty yourself, also with Anti Web, Auto MLG or a macro, is left alone (**Ignore your
  own**, on). It goes by your buckets: one full bucket fewer and one empty one more means the next 2 seconds of that
  liquid are yours.
- **What it leaves to you.** It waits while you eat, drink or block and while another module has your hands, and does
  nothing in creative, in Freecam or with a screen open. Only empty buckets in your hotbar are used. Several sources go
  one after the other while there are empty buckets left.
- **Why nothing happens** is in the module list: `no bucket`, `item in use`, `hands busy`.
- **Input** is real: number key, camera turn, use click.

**Rig results.** Singleplayer, flat world, default settings except Chance 100%, the liquid put down by a command:

| Liquid | Scooped after | View back after |
| --- | --- | --- |
| lava beside you | 0.45 s | 0.8 s |
| water beside you | 0.65 s | 0.9 s |
| two lava sources on opposite sides | 0.75 s for both | 1 s |

- With Chance 0%, with lava you walked up to and with lava from your own bucket nothing happened, and without an empty
  bucket the module list said `no bucket`.
- Not tried: a server with an anticheat (the test server was down), a real opponent, lava that keeps coming.

## Anti Fire

Puts you out with a water bucket from your hotbar when you're on fire, and turns your opponent's lava near you to
obsidian. Either way the water is scooped back up a few ticks later, before it can flow.

- **On fire**, it looks straight down and pours the water at your feet, which puts you out the tick you are in it.
- **Lava to obsidian** (on): lava that shows up within **Lava range** (3 blocks) of you, like a bucket someone empties,
  gets water in a cell beside it or on top of it. A lava source with water next to it turns to obsidian at once, so the
  water is only there for a moment. Lava you walk up to was there all along and is left alone, and so is lava you
  emptied yourself (Auto Lava's too). Lava you stand in gets the water poured straight into it, looking down.
- **Water stays** (3 ticks, 1-4): water starts to flow 5 game ticks after it is put down, so it is scooped before it
  ever does. Only the water source is left for that moment, nothing runs off.
- **When it waits**:
  - While you eat, drink or block: always. It goes the moment you stop.
  - **Not while ahead** (on): while you have at least **Ahead by** (4 hp) more than the one you are fighting (your last
    hit, within 8 blocks, with a hit either way in the last 3 seconds), absorption counted on both sides. A hit is
    worth more than a little burning.
  - **Not mid combo** (on): in the 15 ticks after your hit, as long as they haven't hit you back.
  - Below **Always below** (8 hp), and in lava, it never waits for the upper hand.
  - **Standing in a fire block**: a bucket aimed down hits the fire's thin outline and pours above it, so the water
    would put you out and leave the fire to light you again. It waits for you to step out (`standing in fire`).
- **When it does nothing**: in water or rain already, with Fire Resistance, in creative, in the Nether (water boils away
  there), or without a water bucket in the hotbar (`no water` in the module list).
- **Timing**: **Reaction** (150-300 ms) from catching fire or the lava showing up to the turn.
- **Camera**: **Turn speed** (700-1000 deg/s), **Look back** and **Swap back** (both on), the swap after **Swap back
  after** (50-150 ms).
- **Input** is real: number key, camera turn, use click.
- The module list says why it waits: `item in use`, `ahead`, `mid combo`, `standing in fire`, `hands busy`.

**Rig results.** Singleplayer, flat world, default settings, water and fluids counted every tick:

| Test | What happened |
| --- | --- |
| Set alight by a small fireball (3 runs) | Straight down, water in, fire out 2 ticks later, scooped 3 ticks after the click; never any flowing water |
| Lava put down 1.5 blocks from you | Water beside it 2 ticks after the turn began; the lava was obsidian that tick; water scooped, nothing flowed |
| Lava put down at your feet | Straight down, the water took the lava's place, fire out 2 ticks later, scooped before it flowed |
| Standing in a fire block | Waited (`standing in fire`) instead of pouring again and again |
| Fire with a shield raised (earlier build) | Waited (`item in use`) until the shield came down |
| Fire right after your hit on a husk (earlier build) | Waited (`mid combo`) 15 ticks, then put out |

- **Not while ahead** was only checked by unit tests, and nothing was tried against a real player or an anticheat.

## Greyscale

Makes the whole screen black and white: the world, your hand, the HUD and menus. It is only for looks and changes nothing
else.

## Fast Place

Holding right click uses an item every 4 ticks, 5 times a second. Fast Place speeds that up while your own finger is on
the button:

- **No delay** (default) uses it every tick, 20 times a second.
- **Clicker** clicks for you instead, with Auto Clicker's **CPS**, **Jitter** and **Speed change**, and keeps the game's
  own repeat from adding uses in between.

**Blocks only** (on) leaves everything but blocks at the normal speed; off, snowballs, XP bottles and the rest go faster
too (Auto Mend keeps throwing its bottles at its own speed). It stands down while another module uses your hands, and a
respawn anchor under your crosshair is left alone, since a use too many blows it up. **Measured** in singleplayer over 4
seconds: 21 blocks without it, 82 with No delay, 42 with Clicker at 8 to 12 CPS and 54 at 14 to 16. An anticheat that
counts placements can notice No delay.

## The 1.8 side

For servers that fight the 1.8 way: no attack cooldown, and half a second after each hit in which an equal hit does
nothing. The dashboard's **Legacy mode** button opens this side. It has six combat modules, made for these rules:

- **Auto Clicker** (called **Auto Clicker (1.8)** in the terminal, module sets and saved settings) takes the place of the
  modern Auto Clicker, Trigger Bot and Hit Select. It clicks while you hold attack, or with
  **Click while** on Aiming at them by itself. **Time the hit** (on) lands a click on the first tick your opponent can
  be hurt again, counted from your last click, so ping doesn't shift it. **Skip wasted clicks** (on) turns clicks they
  would ignore into arm swings, yours too, because such a click slows you down for nothing. Crits still go out, and
  **Spare click** (on) lets one more click through in case the last hit came too early.
- **Sprint Reset** takes the place of W Tap. After a hit that counts it taps W, S or sneak (**Tap**), so the next hit
  has a sprinting hit's knockback, and goes on a little longer while they are closer than **Keep away** (2.6 blocks). It
  only works while you hold W, and never steps back where there is no ground behind you.
- **Auto Block** blocks with a real right-click after your hit and lowers the sword a tick before the next one. It only
  works where the server lets swords block. Servers that put a shield in your offhand instead need **Always try**. You
  move slowly while blocking, so by default it only blocks when a player hit you in the last 1.5 seconds.
- **[Velocity](#velocity)** jumps on the tick a hit's knockback arrives, and can jump as you land if the hit caught you in
  the air. This one is on the modern side too.
- **Auto Rod** throws a fishing rod, snowball or egg (**Items**) at someone just out of reach, then goes back to your
  sword. It never moves your camera: it throws only when the flight along your aim would hit, and only at someone who
  has moved steadily for a moment. **Throw key** throws right away wherever you look.
- **Auto Heal** uses golden heads, splash potions, golden apples and drinkable potions from your hotbar at or below
  **Health** (12 half hearts), when the nearest opponent is far enough away. At or below **Emergency** (6) it doesn't
  wait. While it is on, Auto Pot leaves healing to it.

Only one of them uses your hands at a time, and your own input wins: attacking or picking a slot stops Auto Heal, a slot
you pick stays, and keys come back as you hold them. They are off until you turn them on; the default module set **1.8**
turns on all six with Aim Assist.

**Measured** on a local test server at 90 ms ping. On a still target Auto Clicker landed a hit every 10 ticks, the most
the rules allow (20 of 20). In 8-second duels against a simple bot with a 100–200 ms reaction (two runs each):

| | Hits dealt | Hits taken |
| --- | --- | --- |
| Plain clicking, no timing | 25, 25 | 17, 19 |
| Auto Clicker | 21, 24 | 25, 23 |
| Auto Clicker and Velocity | 25, 25 | 21, 17 |
| Plain clicking and Sprint Reset | 13, 13 | 15, 14 |
| Auto Clicker and Sprint Reset | 14, 13 | 6, 3 |

So use Auto Clicker together with Sprint Reset: by itself it was no better than plain clicking, probably because wasted
clicks also slow you, which keeps you out of their reach. A real opponent will do better than that bot.

On a Paper server Grim raised no alert for any of the six in these short tests. NoCheatPlus sometimes logged
SurvivalFly for a jump into knockback (3 of 7 runs with Velocity, 2 of 3 with the jump key pressed by hand).
Not tried yet: a real 1.8-combat plugin, anarchy.place, or human opponents.

**What else is on this side.** Aim Assist, Silent Aura, Auto P-Crit, Auto Pot, Auto Pearl
and Anti Fireball. A 1.8 server's crit has no sprint rule, so a sprinting fall counts as a crit; Auto Pot keeps buffing
while a player hits you; Auto Pearl only chases, as there is no mace. Modules that need something a 1.8 server
doesn't have, such as Crystal Aura or Auto Mace, are left out, and so are the modern versions of the ones above. What was
on comes back when you switch sides, and trying to turn on a module of the other side says why it can't. Movement,
render, player, world and basefinding modules are the same on both sides. The side changes what the modules expect from
the server, not the game version you play on.

## Backtrack

Holds the server's position updates for one attacked target so the target stays where you saw them for a moment. It
holds and replays the server's own position packets about that target and never builds or changes a packet.

- **Unlocking.** Backtrack, FakeLag, KnockbackDelay, Blink, Block Hit and Hit Flick are hidden from the menu,
  module list, search, keybinds, macros and terminal completion until they are unlocked with the owner's passphrase,
  typed in the terminal after the hidden `unlock` command. The jar holds only a slow, salted hash of the passphrase
  (PBKDF2, 600,000 iterations, in `terminal/UnlockKey`), so reading the code or the jar does not give it away. A wrong
  or missing passphrase is refused without saying what the command does, the passphrase is shown as `••••••••` in the
  terminal, and the line is kept out of the history, also when the command's name has up to two typos or a sign such as
  `/` in front. The right one prints a responsibility notice and unlocks every hidden module for the current game
  session; type it again after a restart. Saved settings and keybinds stay in the config while a module is hidden.
  This stops anyone who doesn't know the passphrase, by accident or by reading the source; someone who changes the code
  and builds their own jar can take any check out, which no check inside the jar can prevent.
- **Setting the passphrase.** Until a hash is set, nothing unlocks the hidden modules. Run `java tools/UnlockHash.java`
  from the repository: it asks for the passphrase twice without showing it (at least 16 characters; four or more
  random words) and prints one `pbkdf2-sha256$…` line. Put that line in `UnlockKey.HASH` and build. The hash is safe to
  commit; the passphrase itself never goes anywhere. Anyone with the jar can try guesses against the hash offline, so
  pick a passphrase nobody could guess, and a new one (a new hash and a new build) if it gets out.

- **Mode.** **Single-Hit** (default) arms a window with a valid attack. That attack gets no backtrack itself. A target
  that was just hurt takes no damage or knockback until its hurt immunity ends, about 500 ms (10 ticks) after the hit,
  which the client sees as its hurt animation running out. So the window opens when about **Hold** (default 150 ms,
  50–300) of that animation is left and stays open for Hold after it: the target's updates are held from then, and
  when the next hit can count, the target is shown up to Hold in the past. If no hurt follows the attack (it missed or
  did no damage), the window opens once the server's answer would have arrived (your ping plus 100 ms, 150–700 ms) and
  lasts Hold. The next attack on the same target is the single held hit: it replays the held updates right after it is
  sent and starts **Cooldown** (default 250 ms, 0–2000). If the window expires first, the updates replay and Cooldown
  starts anyway. (Before 0.9.50 the window opened at once and closed within 300 ms, inside the target's hurt
  immunity, so the held hit could never deal damage.) **Ping-Adaptive** keeps the most recently attacked
  target tracked for **Combat time** (default 1000 ms, 100–5000) and replays its updates once they are older than a
  rolling delay.
- **Ping-Adaptive delay.** **Max delay** (default 200 ms, 50–300) minus half your measured round trip, clamped between
  **Min delay** (default 50 ms, 20–300) and Max delay. Half the round trip is the one-way latency already delaying
  your view, so higher ping adds less extra hold. Unknown ping uses Max delay. Bounds are normalized if Min delay is
  above Max delay. Ping comes from the client's own measured round trip (`Ping`), with the tab-list ping as fallback.
- **Range and targets.** **Range** (default 4 blocks, 1–8) is the maximum distance from your eyes to the target's hitbox
  at which a hold can start or continue. Target filters: Players, Mobs, Animals, Ignore invisible, Friends, Ignore
  teammates, Ignore creative and Ignore bots. Targets riding a vehicle are skipped, because their movement comes from
  vehicle packets instead of their own.
- **What is held.** Only the active target's updates that carry a new position: `ClientboundMoveEntityPacket` with a
  position, and `ClientboundEntityPositionSyncPacket`, the absolute update the server sends every time the target's
  on-ground state changes (each jump and each landing) and that the game interpolates to like any other move. Before
  0.9.50 that sync was treated as a correction and ended the hold, so against a player who jumps Backtrack held
  almost nothing. Its rotation-only updates, its motion (`ClientboundSetEntityMotionPacket`), its entity data
  (`ClientboundSetEntityDataPacket`: pose, hitbox, hurt flash) and every packet about anything else pass straight
  through, so the server's hitbox and the one on screen stay the same. Held packets are replayed in arrival order
  through the game's own `ClientPacketListener` handlers on the client thread.
- **Latency probes wait with the held positions.** A latency probe (`ClientboundPingPacket`) that arrives while target
  positions are held joins the queue behind them and is answered only when they are replayed. Anticheats that
  compensate for lag (Grim, Intave and the like) send such probes around position updates and judge a hit against the
  positions you have not confirmed yet. Before 0.9.50 the probes were answered at once, which told them you had
  already seen the newer position, so hits on the held position were rejected as out of reach. Probes are held only
  behind a held position, never on their own. A vanilla server sends no probes; it accepts a hit when the real target
  is within the item's reach plus a 3-block allowance.
- **Only while moving away.** As in Vape's docs, updates are held only while the target moves away from you. When an
  update would put the target's real hitbox more than 0.01 blocks closer to your eyes than the one on screen, the held
  updates replay, the target snaps to its real place (with Strict real-position check on) and that update applies at once: the
  older, farther position would only be harder to hit.
- **Strict real-position check** (off by default; it replaced **Only when hittable**, which was on by default) holds
  the target only while your crosshair also hits its real server position and cancels attacks that reach only the held
  one. The module tracks the target's real position on the server the way the game interpolates it (each position
  update is reached in three ticks, starting from the entity's exact interpolation state) and checks that your
  crosshair ray hits that real hitbox inside reach (the item's own attack range for spears, less a 0.10-block margin)
  with no block in front of it, on every tick, on every held position update and right before an attack is sent. If
  the check fails, the held updates replay, the target snaps to its real position, and an attack about to go out is
  cancelled together with its arm swing. With the check on, Backtrack can only help hits that would land on the real
  position anyway, so it is meant only for servers that test hits against the real position without compensating for
  lag. With it off, hits on the held position go out; lag-compensating anticheats accept them because the probes wait
  with the held positions, and vanilla accepts them within its range allowance.
- **Early flushes and cleanup.** An absolute server correction for the target (`ClientboundTeleportEntityPacket`, or a
  position sync more than 64 blocks away, which the game snaps to) replays the queue and passes through; the real position resets to the
  correction and, with Strict real-position check on, the target snaps to its real position right after the game
  applies the correction. Target removal drops the queued packets; your own teleport replays them and resets
  tracking; respawn, login, death, mode change and turning the module off replay or drop the queue and clear the
  state. Switching the target replays the old target's queue first. The queue is capped at 32 packets, holds and
  Ping-Adaptive delays are capped at 300 ms, and a queue older than 400 ms is released at most 8 packets per tick.
- **Actual location display.** While a hold is active, **Show actual location** (on) draws a box around the
  target's real server hitbox and an **Actual: name** label with the distance to it. **Actual color** changes both
  (default cyan). The marker follows the real position tracked from the held position packets and server corrections
  (the interpolated position hit checks use), and disappears when the hold ends. It is visual only and does not
  change packet holding or hit logic.
- **Timing and limits.** Expiry is checked on client ticks and when a packet arrives, so a hold can last up to about
  one extra client tick longer than its set time. The hold changes only what your client sees and clicks on; it does
  not rewind the target on the server. A server without lag compensation that checks hits strictly against the real
  position can still reject a hit on the held position; turn on Strict real-position check there.

## FakeLag

Simulates lag by delaying outgoing play packets and latency replies. **Mode**: **Latency** waits the set **Delay** on
every delayed packet; **Dynamic** lags while you close in on the nearest visible enemy player (not creative; teammates
and Friends are skipped) or, when no visible enemy player is in range, a hostile mob, outside reach (with a 0.25-block
margin) and inside 8 blocks, so the opponent sees you farther back than you are; it adds no delay while you move away,
even inside reach, where lag would leave the server with your closer position. With **Release on attack** (on), your
attack (or a spear stab aimed at someone) first sends everything waiting and then goes out itself, so the server sees
you step into range and hit at once, about Delay before the opponent sees you arrive; until that attack the delay is
kept inside reach. Attacks on crystals, item frames, armor stands, teammates and Friends keep the delay; anyone else you
hit releases it, also an invisible player or an iron golem. A hit their hurt window swallows doesn't release it either:
for half a second after a hit (yours or anyone's), another one does nothing, so the delay is kept for the hit that
counts, and the wasted attack waits in line. A mace smash always releases, since its damage goes through. Your real ping
is counted, measured without FakeLag's own delay. With the option off, the attack waits in line, and the
opponent sees you in range just as your hit lands, so the delay gains you nothing. **Release when hit** (on) sends the
queue as soon as the server plays your hurt animation and keeps the delay at zero through the next tick, so the opponent
sees your knockback at once. Dynamic's delay rises by up to 50 ms per tick (400 ms in 8 ticks). A release sends what was
queued in one burst, which strict anticheats may notice; **Repel** scales the delay from 0 at 8 blocks up to the full
Delay just outside reach, drops while you move away, and can add **Transmission Offset** jitter (a new random target
every 300 ms). Otherwise the delay moves slowly (at most 10 ms up, 50 ms for Dynamic, and 25 ms down per tick) and each
packet leaves at its exact due time, so packets keep about 50 ms spacing and an attack stays in the ordered stream;
Repel, and Dynamic without a target, ramp down instead of flushing. After a teleport, respawn, forced rotation or large
move resets the gate, the delay restarts from zero and ramps up again, so no movement gap opens. Keepalive, pong, cookie
and resource-pack replies are delayed with the stream so measured latency matches the delay; a packet another module's
hold does not cover (a keepalive reply during Blink, for example) still leaves on its due time. Teleport acceptance,
client commands and common/login/configuration packets always pass. Packets leave in order. When the server teleports
you or you respawn, everything waiting goes out before the game answers, as on a slow connection (the server ignores the
old movement until that answer); a disconnect drops it. The Vape docs do not give Dynamic/Repel
formulas, offset units, ranges or defaults; those are Erebus choices here. FakeLag raises measured ping while it is
delaying, which changes the value Backtrack's Ping-Adaptive mode reads. Dynamic's first-hit release was checked on a
vanilla test server at 400 ms (about 120 ms ping). In a test fight on local servers (90 ms ping),
Latency at 100 ms and Dynamic and Repel at 200 ms ran without a flag on Grim, NoCheatPlus and Intave. At 400 ms Grim
stays quiet, NoCheatPlus flags some hits (Fight Direction) and Intave flags "delays player movement packets".

## KnockbackDelay

Vape's KnockbackDelay: after your hit lands it holds everything the server sends for a few seconds, so the opponent
stays frozen on your screen where you hit them and you can crit them out. Those hits really land: the server takes an
attack up to 3 blocks past your weapon's reach, measured to where the opponent really is, and because the anticheat's
latency probes wait in the hold too, Grim judges your reach by the frozen position you see. The queue is replayed in
order when the hold ends, so it looks like a lag spike. **Knockback** picks what starts a hold. **Opponent's**
(default): the server confirming your hit on the target you just attacked (its damage event naming you, within 1000 ms),
if the target is still in view and within 5 blocks (90° field of view). **Yours**: your own knockback arriving while a
visible target is in view, so you also keep your place; **Release on hit** (on, Yours only) starts a hold only if your
attack will be charged in time and ends it at your next hit, applying your knockback just before the attack so a charged
sprint hit's slowdown takes 40% off it. Both need the **Chance** roll and 475 ms since the last hold started. A hold
lasts **Ground Delay** (the one taking the knockback was on the ground for 3 ticks) or **Air Delay**: 0–10000 ms, 3000
ms by default. A packet replayed from a hold never starts another, so the world always catches up between holds. **The
opponent's hits still land on the server during a hold**; only your view of them waits, and the hold goes on through
them. So it reads what is queued and ends early: **Release below health** (8 hp; 0 is off) when the server says your
health is at or below it, and no hold starts there, so you can't die without seeing it; **Knockback limit** (5) when
that many velocity packets for you are waiting (a hit on you usually sends two), for anticheats that flag queued
velocities ("is queueing up velocity packets (pending:6)"); **Release out of range** (on) when the target's real
position, followed through its queued movement, is too far for the server to take your hits (your reach plus 2.5
blocks); and when the target dies or disappears. **Show real position** (on) draws that real position as a box during a
hold, so you can see how close the real opponent is to reaching you. **Hit effects** (on): the server's answer to your
hits waits in the hold too, so a hit during it is shown at once with the hurt flash and sounds when it probably counts
(500 ms since your last counted hit on that target) or the no-damage sound when it doesn't. **Water Check** skips holds
while you or the target are in a liquid and ends one when you enter one. The module list shows **holding** during a
hold, otherwise how many hits it has delayed. A login, respawn or configuration switch replays the queue first; a
disconnect drops it; keepalives never wait. A config from 0.9.58 or earlier that still has the old defaults (Yours, 500
ms) moves to Opponent's and 3000 ms; Release when hittable is gone.

## Blink

Chokes the packets you send while enabled, so others see you stand still and then jump to where you are when it lets go
(Vape's Blink). **Direction**: **Outgoing Only** chokes what you send and you still see the world move;
**Bi-directional** also holds what the server sends, so the world around you freezes until Blink lets go and then
catches up in order. **Type**: **All** holds every play packet but keepalive replies (movement, actions, tick ends, slot
changes, containers, chat and latency replies), so the server sees one lag spike; **Movement Only** holds only position
packets, so attacks, clicks and chat still go out from the position the server last saw, which anticheats flag.
**Breadcrumbs** draws the path from where Blink started to where you are, and a box where the server still has you.
**Spawn Fake** shows a copy of you, visible only to you, at that spot. **Auto Send** lets everything go once **Send
Threshold** outgoing packets wait (default 60), then keeps blinking from there. Turning it off sends everything in
order, and so does a server teleport, respawn or world change, after which Blink starts again from where you are; leaving
the world turns it off. Checked in game on a vanilla server: the server kept the start position while the client walked
2.8 blocks and took the new position on release with no movement warning; All held chat until release while Movement
Only let it through; Bi-directional held incoming chat until release; Auto Send at 20 released in steps. The copy of you
can't be hit, targeted or bumped into. In a test fight on local servers, All with Auto Send
at 60 (blinks of about a second) ran without a Grim flag; blinks longer than a second flag TimerLimit there and set you
back. NoCheatPlus flags some of the hits (Fight Direction: by the time they arrive your opponent has moved on), and
Intave sees the delay and cancels most hits. Movement Only is flagged by all three, and Intave kicks for it.

## Block Hit

Blocks around your attacks with real use-key input; it never clicks attack, swaps slots, writes rotation or builds a
packet.

- **Mode.** **Manual** rolls a chance for each of your clicks, each Auto Clicker click made with the crosshair on
  someone (not its swings at the air), each Trigger Bot hit (not its misses) and each Silent Aura CPS click. **Auto**
  pulses blocking while you hold attack on a valid target on the 1.8 side, and on 1.21 follows a real hit or module
  click with a shield after the hit. **Predict** watches nearby players in reach who are facing you with an attack
  almost ready and raises the block ahead of the expected hit. **Lag** does the Manual/entry block and then holds
  everything you send for **Delay** (default 50 ms, 0–500), so the server keeps the block up after it is released and
  then gets it all in the order you did it. Holding only the release let your next hit and steps overtake it, which
  Grim flagged several times a second.
- **Chance** (default 70%) applies to Manual and Lag clicks. **Require mouse down** (on) limits them to
  while you physically hold the use key; on 1.21 it cannot apply to the post-hit shield because a held shield makes
  the game drop the attack click, so the shield still goes up after the hit.
- **Predict** has **Maximum hurt time** (default 50 ms), **Include ping** (on, adds your measured round
  trip) and **Hold after** (default 2 ticks). On 1.21 its lead also includes the shield's 5-tick raise time; on the
  1.8 side a sword blocks at once. An opponent with a sword is about to hit nearly all the time, so on 1.21 the shield
  comes down for your own hits: when your weapon is at least 95% charged, your crosshair is on someone and you hold
  attack (or have Trigger Bot or Silent Aura on), it lowers for that hit, for at most 4 ticks, and goes back up right after.
- **What can block.** On a 1.8 (legacy) server a sword in your main hand blocks through the hit. On 1.21 a shield in
  either hand (or a sword in hand with a shield in the offhand) goes up right after the hit and holds the hands while
  it is up so click modules wait for it to come down instead of clicking into it; a manual click during that moment
  lowers the shield first and the game handles the click with the shield down. On 1.21 the shield only follows an
  attack packet that really went out: a click on air, a block break or a click Hit Select held back does not raise it.
  If nothing can block, the module list says why.
- **With other modules.** It waits for another module holding `InputLock`, keeps a use key you are holding yourself,
  and yields to Auto Mace when a smash is coming. Silent Aura keeps aiming through a Block Hit shield so the shield
  stays facing its target.

## Hit Flick

Flicks off a target and back onto it during an attack, changing the knockback angle with real simulated mouse
movement and the game's own attack key.

- **How the turn reaches the server.** The view turns to the target plus **Angle** and settles; the flicked view is
  kept for that whole tick, so the tick's movement packet carries the flicked yaw. The return starts after that tick
  with a 6000°/s profile so it lands before the next one, and the attack click goes out on the next tick before the
  returned-rotation movement packet. The server therefore sees the flicked yaw when the attack packet arrives, with
  no outgoing packet ever held. The return aims one tick ahead of the target's
  movement; if the game's own crosshair is not on the target at that first return tick, the flick is dropped   instead of sending a late attack. The away turn uses a slower profile, and a flick away that takes more than 12 ticks,
  or a return that is not ready when the attack tick starts, aborts and puts the camera back.
- **A dropped flick gives your click back.** A flick started from your own click takes that click. If the flick is
  dropped before its attack goes out (return missed, target off the crosshair, Hit Select, timeout), the click is
  given back on the next tick as a plain attack without a flick, provided the target is under the crosshair again and
  nothing else holds the hands; otherwise nothing is sent, so it never swings at air. Before 0.9.50 a dropped flick
  cost the hit entirely. A flick started for Silent Aura gives nothing back, since Silent Aura clicks again itself.
- **Target filters.** Players, Mobs, Animals, Ignore invisible, Ignore naked, Ignore behind walls, plus Friends,
  Ignore teammates, Ignore creative and Ignore bots. **Select hits** (on) only flicks when the target is
  vulnerable: `hurtTime <= pingTicks + 1`.
- **Flick settings.** **Angle** 0–360 (default 90; 90 right, 180 toward the target, 270 left), **Chance** (default
  100%), **Flick delay** (default 250 ms), **Randomize offset** with **Offset range** (default 10°, ±half the range),
  **Strafe invert** (flips the angle when you strafe sideways), **Select hits**, **Blink**, and **Limit to
  items** with **Allowed items** (default `swords`; categories, item ids, names, `slot 1`–`slot 9` or `*`). Angle 0
  with no randomization leaves clicks as normal attacks.
- **Anticheats.** In a test fight on local servers Grim had nothing to say. NoCheatPlus flags
  Fight Direction for most flicks at 90°, because the server has you looking away from the opponent when the hit comes in,
  which is what turns the knockback; at 40° that was 2 flags instead of 9. Intave flags the fast turn back at 90° and
  nothing at 40°.
- **Blink.** A hidden legacy option kept for old configs. Hit Flick never holds outgoing packets: choking the
  movement stream during the flick caused blink, timer and combat-lag flags on Intave, and the packet order is now
  kept by the flick and return timing itself.
- **With Silent Aura.** When Silent Aura is ready to click with its target under the crosshair, it calls Hit Flick
  first; Hit Flick takes the hands and click for the flick. While Silent Aura holds your view, the flick is silent;
  otherwise the camera visibly flicks and snaps back. Hit Flick never releases Silent Aura's held view. It does not
  flick into a target Shield Breaker or Auto Stun Slam is handling, or while the hands are busy.

## Silent Aura

A 360° aim assist, a triggerbot and an autoclicker in one, without moving your client-side view: Aim Assist's pull
(`AimPull`) for the turn, Trigger Bot's shots (`TriggerShots`) and Auto Clicker's rhythm (`ClickRhythm`) for the
clicks, `HeldView` to keep your screen, `InputSim` for the attack click.

- **The aim is Aim Assist's.** The same code moves the crosshair, frame by frame, in whole mouse counts through your
  sensitivity: a **Base speed** (30°/s), plus **Variable speed** (3°/s for each degree the target is away), up to the
  **Speed cap**, eased in over **Ramp up** (200 ms) after a new target, with **Tracking** (50%) of the target's own
  movement across the view and **On-target strength** (40%) once the crosshair is on them, **Horizontal** and
  **Vertical** (100% and 50%), and the random **Speed spread** and **Point spread** with their smoothness. Only its
  reach is wider: a full circle (**Max angle** 360°) and **Extra swing distance** (2 blocks) past your attack reach,
  instead of Aim Assist's cone in front, and **Speed cap** is 540°/s instead of 160, since a target behind you is half
  a circle away. Your own mouse doesn't have to move, and a flick doesn't let go: your mouse turns your screen, not the
  player the aura aims.
- **Silent.** While it aims, the camera stays on your own view and the pull turns your server-side player rotation.
  Target mode (Distance, Yaw, Armor, Threat, Health) picks between targets with a small stickiness so two close ones do
  not make it flicker. **Aim at** is Aim Assist's (Nearest, the shortest turn, by default; or Head, Chest, Body, Legs).
  Clicks only go out when the game's own crosshair raycast hits the target in reach. **Prediction** (1 tick) leads a
  moving target by its movement relative to yours, kept on the hitbox they have now. A config from before keeps its
  choice: Aim speed becomes a Speed cap relative to the old default 7 (which becomes 540°/s), and Target area Center
  becomes Aim at Body, Closest becomes Nearest.
- **Measured** on a flat test world at 120 ms ping, against a bot walking into you for 4 s with a diamond sword: 5 or
  6 hits from each side (behind, in front, left, right; 6 is about the most the sword's cooldown allows), with the
  camera at the same yaw the whole time. A target appearing 2.4 blocks behind you took 17 ticks to turn to and was
  first hit 7 ticks later (3 of 3 trials alike); the old smooth turn did it faster, but it was its own motion, not Aim
  Assist's.
- **Clicking is Trigger Bot's and Auto Clicker's.** **Click mode** Auto (the default) is Trigger on the modern side
  and CPS on the legacy (1.8) side, where there is no cooldown to wait for. **Trigger** clicks with Trigger Bot's code
  and settings: every click is rolled as a hit (waits for the attack bar, and with **Wait for crit** for the falling
  part of a jump), an early swing (**Early chance**) or a miss (**Miss chance**, a swing at air while the turn has the
  crosshair inside the **Miss cone** beside them, given up if the aim stays on them for the **Miss wait**), after a
  **Reaction** (0–50 ms) to a new target and after each click, with a **Click gap** between clicks; **Crit wait**,
  **Hit back first** and the pause while your last hit still protects them on the 1.8 side work the same. Silent Aura
  adds **Select first hit**,
  **Shield check** (bypassed by Shield Breaker with an axe, Auto Stun Slam, or Auto Mace with an axe) and a mace smash
  that goes out whatever the charge. **CPS** clicks with Auto Clicker's code and settings while the crosshair is on
  the target: **CPS** (8–12), **Jitter** (16 ms) and **Speed change** (0.9 s), and it lets go of attack for a tick when
  the game's attack lockout is on, as Auto Clicker does. Hit Select holds are respected, and a click is not sent while
  Shield Breaker or Auto Stun Slam is handling that target. Hands are claimed only for the tick a click is queued, then
  released at the end of the tick. A config from before keeps its choices: Attacks per second becomes CPS, Target miss
  chance and Early hit chance become Miss chance and Early chance, and a Mouse over delay or Extra delay becomes the
  low end of Reaction; Air crits gives way to Wait for crit, as in Trigger Bot.
- **Clicks measured** on the same test world: Trigger mode landed 4 to 7 hits per 4 s run from every side; CPS mode
  clicked every 2 or 3 ticks while the crosshair was on the bot (about 8 to 10 a second), with the camera never moving.
- **Activation.** **Require mouse down** only works while you physically hold attack. In Trigger mode, **Ignore
  activation click** holds back the first manual press that turns the aura on unless a valid target is already under
  the crosshair and the attack is ready (a click on a block is left alone so mining can start). **Disable on death**
  turns the module off when you die.
- **Break blocks.** Pauses aiming and gives the view back while you break a block, after a random **Break blocks
  delay**; **Break blocks whitelist** limits that pause to the listed items (default `pickaxes, shovels`).
- **Render and items.** **Show target** draws brackets around the current target in **Target color** and the last
  entity you hit for about half a second in **Attack color**. **Limit to items** accepts categories such as swords,
  axes, pickaxes, shovels, hoes, spears, mace, trident, shield, bow, crossbow, weapon, blocks, armor, exact item ids,
  or `*`; an empty list allows nothing.
- **Integration.** In both click modes Hit Flick gets first refusal on a ready click; CPS mode calls Block Hit before
  clicking. During Hit Flick's turn Silent Aura keeps the held view renewed but does not aim or click. It pauses for
  another module's `InputLock` or camera turn, except while Block Hit's shield is up, when it keeps aiming so the
  shield faces the target.

## X-Ray

Hides every block except the ones you want, through the chunk meshes (hidden blocks have nothing to
draw and don't cover their neighbours; the ones shown are drawn at full brightness). Ported from Nyx.

- **What shows.** The ores of the dimension you're in (each kind can be turned off), anything on the
  **Extra blocks** list (ids, comma separated), storage, blocks only players place (Player Blocks' list)
  and optionally bedrock. Water and lava can be hidden too, and Fullbright comes on with it.
- **Anti-xray awareness.** Servers running anti-xray (Paper's engine modes) send fake ores in place of
  buried stone and real ores only where they touch air. X-Ray checks each ore around you: ones with no
  air, water or lava next to them are dimmed (probably fake there), and exposed ones get an outline in
  their color (real even with anti-xray, and reachable from a cave). The module list shows how many of
  each are around.
- **Empty areas.** Caves, tunnels, lava and water underground are shaded so their shape shows through
  the rock (below **Max height** in the Overworld).

## Font

Erebus Sans is the client's UI font: a renamed derivative of [Geist](https://vercel.com/font) by
Vercel, subset for the client, with tabular digits by default (so numbers on the HUD don't
jitter) and a set of UI icons added in the Private Use Area. It is drawn by the client's own
renderer, which rasterizes glyphs with stb_truetype at the exact on-screen pixel size, so text stays
sharp and smoothly anti-aliased at every GUI scale. It can be switched off in Theme. Rebuild it
with `tools/build_font.py`; `tools/build_font.py --icons src/main/resources/erebus/font` redraws only the icons. Licensed under the SIL Open Font License 1.1 (`erebus/font/OFL.txt`).

## Configuration

Settings are saved to `config/erebus/` when you close the dashboard or the game:

- `theme.json`: base preset, colors and effects
- `hud.json`: element visibility, positions and settings
- `client.json`: client preferences
- `camera.json`: the camera style learned from your own mouse, written only after you record one and removed by
  **Delete recording**
- `modules.json`: which modules are on, their keybinds and settings
- `macros.json`: your macros: their triggers, flags and steps (and `macros/` for exported ones)
- `shared/`: settings saved with Share settings, and the backups made before each import

Each group of settings in these files carries a `settings_version`. When an update changes a default, a config from
before it that still holds the old default gets the new one, once; a value you set after that is kept.

Maps live in `.minecraft/erebus/maps/<server>/<dimension>/`: 512x512-block PNG tiles, markers and
waypoints.

## Adding modules

Extend `dev.erebus.client.module.Module`, add settings with `add(...)` (use `group("...")` to
start a new section), override `onPreTick` (runs before the game handles input, for simulated input), `onTick`, `onRenderWorld` (draw with Minecraft's `Gizmos`) or
`onRenderOverlay` (2D, with `Projection` for world positions), and register it in
`dev.erebus.client.module.Modules`. It then shows up in its category, in search, in the module
list HUD and in the keybind system, and its settings are saved automatically.

To preview the dashboard with placeholder modules (no behavior), run
`./gradlew runClient -PpreviewModules`, or start any client with `-Derebus.previewModules=true`.

## Project layout

```
src/main/java/dev/erebus/client/
  ErebusClient.java      entrypoint: keybind, HUD hook, ticking, saving
  Erebus.java            shared state (theme, HUD, modules, config)
  gui/                   UiScreen base, Ui context
    widget/              widget toolkit (buttons, switches, sliders, text field, color picker, ...)
    dashboard/           dashboard screen and pages
    dropdown/            dropdown menu: draggable category panels
    style/               the other menus, and the screen that asks which one you want
    hud/                 HUD editor screen
    macro/               full-screen macro editor, the ELI5 block canvas
  hud/                   HUD element base, manager and built-in elements
  map/                   map tiles and markers (MapStore), waypoints, map renderer
  gui/map/               full-screen map
  theme/                 theme model and presets
  setting/               setting types shared by modules and HUD elements
  module/                module base class, manager and modules (world/, basefinding/, render/, combat/, with the
                         crystal engine and the pearl/, guard/ and pot/ helpers)
  macro/                 macros: steps, conditions, expressions, triggers, running and saving them
  render/                2D drawing primitives, world-to-screen projection
  render/font/           Erebus Sans renderer (stb_truetype glyph atlases) and icons
  input/                 simulated mouse and key input, crosshair prediction
  seed/                  seed cracking: structure scanner, solver, per-server data
  util/                  explosion damage estimate
  config/                JSON persistence
  notify/                toast notifications
  terminal/              the Terminal page's commands, parsing and scrollback
tools/build_font.py      builds Erebus Sans from Geist
```
