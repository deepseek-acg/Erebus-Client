Erebus for Minecraft **1.21.11** (Fabric).

**Install:** put the `erebus-<version>.jar` below in your `mods` folder together with [Fabric API](https://modrinth.com/mod/fabric-api) for 1.21.11. Requires Fabric Loader 0.20+ and Java 21. Open the dashboard with Right Shift.

### New in 0.8.0
- **No more pause between hitting someone and the obsidian arriving.** Obsidian placed in response to a hit used to queue behind the Obsidian limit (3 per 10 s), so after a few placements the module could sit and wait for up to ten seconds before it placed again. A hit now always gets one block straight away, which the limit neither blocks nor counts towards; the limit still governs the automatic placements. In game: five hits, five blocks, the obsidian click 4 ticks after the hit and the crystal 1 tick later.
- **Crystal Aura can target creative players.** A new Target creative switch (off by default) includes them when on. Vanilla explosions do not damage creative players, so the damage estimate treats them as mortal, which shows what the spot would do to a real opponent.
- **Animated menu backdrops.** Theme has a new Menu backdrop picker: Flow (silk ribbons drifting across the window), Pulse (a glow that breathes in and out), Aurora (leaning curtains of light), Sparks (embers rising and twinkling), Grid (a perspective floor sliding towards a glowing horizon), or None for the plain background. They are colored from the theme's accents, have their own speed, fade with the menu and freeze when Animations is off.
- **Lighter menus.** Text widths are measured once and cached (the cache follows the font setting), scroll panels skip rows outside their viewport, text no longer measures itself a second time just to return its width, and gradient text advances character by character instead of re-measuring every prefix. On the same page and world that took the dashboard from 1,514 to 806 fill submissions and from 191 to 106 text draws per frame.
- **Seed Cracker says what it costs.** Its page now carries a warning that cracking is the heaviest thing the client does and can severely tank FPS on weaker systems.

### New in 0.7.9
- **Crystal Aura keeps the spot it picks.** Max angle was checked in three places that didn't agree: the spot search skipped the check for crystals already standing and for the spot already locked, while the locked-spot check applied it to every spot. With Stick to spot on, a spot could be picked by the search and dropped by the locked check a tick later, and a spot dropped for its angle isn't parked, so the next search picked the same block again and locked and unlocked it every tick. All three now use one rule, the same measurement in the same units, and turning Stick to spot off switches that one rule off instead of leaving callers to remember it. The rule costs no extra work per block: the line from your eyes to the opponent is worked out once per search, and each candidate still costs one square root.

### New in 0.7.8
- **Crystal Aura places obsidian again.** Every spot that needed a new obsidian block was scored at 1.5 damage wherever it was, so it never cleared Min damage: the damage estimate counted the block the crystal was about to sit on as a wall between the blast and the target. The blast centre sits exactly on that block's top face, and the line-of-sight test treated merely touching the face at the end of a ray as passing through the block, which zeroed the exposure of every fresh spot. Spots on existing obsidian were unaffected, so the module kept waiting for a base instead of making one, and the first crystal was late or never came. Only a ray that really crosses the block now counts as shielded.
- **Crystal down in the same tick the obsidian appears.** When the placed block shows up, the crystal placement runs in that same tick instead of the next one, no longer waits out the place-retry delay (the server has already answered by putting the block there), and no longer turns the camera to the block's top face first: any face places the crystal on top, so the camera that just placed the obsidian can click again without moving. With the crystal spawned, the attack follows as soon as the entity is visible.
- **Faster repeat crystals.** Once the server has answered a placement by spawning the crystal, the retry wait is skipped for the next one, so back-to-back crystals at one spot run at about two ticks each instead of four.
- **Measured in game** (flat test world, bot standing on obsidian, default delays): obsidian click to crystal click 0–1 tick, crystal spawn to attack 1–3 ticks, and a 500-health target went from 201 to 0.3 health in 8 seconds of repeated detonations.

### New in 0.7.7
- **Crystal Aura: much less work per tick.** The spot search asked the world for entities around every candidate block twice (free space and line of sight), which at place range meant over a thousand queries per search and a full exposure estimate on every candidate. It now takes one entity snapshot per search, rejects spots cheapest-first (already parked, block state, reach, view angle) before touching anything expensive, and only runs the 45-ray exposure estimate for the few spots that can still beat the minimum damage. A search that can no longer reach the minimum damage stops early instead of walking the rest of the list.
- **Obsidian placement no longer gives up.** A click the server drops is retried on the next support face (rotating through all four) for a few ticks before the spot is dropped, and an unreachable fresh-crystal position no longer abandons the obsidian already placed: the existing support is kept and used.
- **The standing crystal is broken first** when a spot is re-searched, so a crystal already sitting on the obsidian can't eat the tick meant for the next placement.
- **Shared explosion math is cheaper.** Enchantment lookups are cached per registry, and damage math takes a precomputed `Reduction` (armor, toughness, resistance, protection, difficulty), so repeated checks in one tick don't redo the same work. Anchor Aura and Auto Safe Anchor use the same path.
- **Smaller hot-path costs.** Target rejection no longer formats a description string for every nearby entity (only the nearest rejected one is described), the ignore-name list is parsed once per setting value, the Crystal Aura HUD label is built when the spot is locked rather than every frame, and parked spots are pruned past 64 entries.
- **Also included:** the text and UI overlap fixes that landed just after the 0.7.6 tag (HUD elements, dashboard pages, notifications, world tags and module action buttons no longer draw over each other).

### New in 0.7.6
- **No more text running into other text**: every dashboard page, every module's settings at every scroll position, the HUD at GUI scales 2, 3 and 4, the HUD editor and the map were checked for text drawn over other text or controls. Fixed:
  - HUD elements no longer overlap each other or the hotbar, hearts, food bar, potion icons or chat box: one that would slides out of the way (Keep HUD elements apart, on the Client page), and back when there's room.
  - The Armor element's durability percentages ran into each other.
  - Notifications now have a solid background, so a toast over another element doesn't mix the two texts.
  - World tags (lights, activity, bases, waypoints...) that would land on each other stack upwards, with a thin line to their spot.
  - Module action buttons (the Map module's) wrap onto a second row instead of being cut off at the edge.
  - A text field that isn't being edited ends long text with "…" instead of cutting it off mid-letter.

### New in 0.7.5
- **XP Optimizer** (Player): throws experience bottles with a human click rhythm (a click speed wandering between Min and Max CPS, Gaussian jitter on every gap) and stops the moment the XP in the air and on the ground will finish repairing your mending gear, so no bottle is wasted. Hold right-click with bottles and it does the clicking, or bind it to a key and it switches to bottles, looks down, throws until repaired and puts everything back. Real key presses only. A repair bar under the crosshair shows durability, XP on its way and what's still needed.
- **New HUD elements**: Compass (a heading tape with waypoints and finds), Rotation (exact yaw and pitch on a dial, and how far off the nearest axis you are: for highways), Hunger (food with the hidden saturation, and when regen or sprinting stops), Effects (potion timers with bars), Target (your opponent's face, health, absorption, pops, totem, armor wear), Speed graph and World info (time, moon, biome, light and mob spawning, chunk and region). The presets turn on the fitting ones.
- **Supplies counts regular golden apples** instead of enchanted ones (those can be turned on separately).
- **The menu remembers where you were**: page, the module picked on each page and every scroll position stay as they were when you close and reopen it.
- **Smoother animations**: the menu fades and springs open and fades away when closed, pages crossfade, the selection glides between pages and modules, a module's settings cascade in, buttons flash when clicked, toasts spring in with a bar showing how long they have left, and the module list slides modules in and out.

### New in 0.7.4
- **No more chat messages**: everything the modules have to tell you (finds, alerts, seeds, triangulated withers) is a notification in the corner, wrapped over a few lines, and is kept on the new **Messages** page in the dashboard, grouped by module, with buttons to copy coordinates, the seed or the message. Turn on Also in chat (Client page) if you want them in chat as well.
- **World tags you can tune**: the labels floating over lights, activity, bases, structures, players and waypoints are smaller by default and follow new World tags settings on the Client page: size, opacity, shrink with distance, fade near your crosshair, and when to show their details. Every module that draws tags also has its own Tag size.
- **Player Blocks false flags in badlands and icy biomes fixed**: biomes were read once per 4-block cell, but each block's biome is picked with some jitter at borders, so terracotta in badlands and ice in frozen oceans were flagged by the hundred; now a block is natural if its biome or one a few blocks away makes it so (16 blocks for ice, as icebergs spill onto the shore). Chunks at the edge of render distance (read as plains) wait until their surroundings load.
- **Player Blocks and structures**: trial chamber concrete, ancient city redstone, mansion diamond and lapis blocks, bastion quartz and End city ender chests are no longer flagged near their own structure. Mineshafts are recognised by their supports (badlands ones too), structure areas have a height range (a base above a mineshaft is no longer hidden), and sculk shriekers, which grow all over the deep dark, no longer pass for an ancient city. Old-growth taiga boulders and cobblestone made by lava and water aren't flagged.

### New in 0.7.3
- **Activity Radar no longer flags what mobs and the world do**: a sheep eating grass, villagers and other mobs opening doors, zombies and vindicators breaking them, the wither, ravagers and silverfish breaking blocks, endermen putting blocks down, mobs, items and arrows setting off pressure plates and tripwires (and whatever those switch, like a jungle temple trap), arrows and wind charges hitting buttons, levers and doors, lightning rods, bells rung by villagers, chests opened by copper golems, falling anvils, carts shoved by mobs, spawners spawning because of you, and more plants and blocks that break or grow by themselves. Past the distance mobs are sent to you, where a villager can't be seen, a door only counts with a player next to it.

### New in 0.7.2
- **Activity Radar** (Basefinding): shows activity you can't see, with exact positions through rock. Within 64 blocks: dispensers and droppers firing, pistons, spawners spawning, chests and shulkers opening, workstations used, blocks broken. Across your whole render distance: redstone switching, doors, trapdoors, gates and barrels opening, levers and buttons, blocks placed. Minecarts rolling on their own. Activity is grouped into spots labelled with what's going on, how busy and how deep, with alerts when someone is at work nearby or a machine is running. Withers spawning, the dragon dying and End portals opening anywhere in the dimension give a direction; a repeating one (a wither farm) is located where directions from two places cross, and marked on the map.

### New in 0.7.1
- **Light Finder** (Basefinding): finds light nature doesn't explain. Player-made lights (torches, lanterns, glowstone, froglights, lamps, campfires, lit furnaces, beacons, portals...) are told apart from natural ones (lava, glow lichen, glow berries, amethyst, sculk, Nether glowstone, End rods in the End, mineshaft torches) and from the lights of villages and other structures, and the client's own light data shows lit space underground or indoors that no natural source explains. Lit furnaces, beacons, portals and lights above the Nether roof stand out, areas are alerted and marked on the map, and a light placed near you raises a live alert: someone is there right now.

### New in 0.7.0
- **Player ESP** (ported from Nyx): boxes or corners, tracers and sharp name tags through walls with health, distance, ping, held item, armor and totem pops; colors by distance, health or team; friends list; skip tab-list bots.
- **Auto Totem** (ported from Nyx's Smarter AutoTotem): random, ping-adjusted reaction times, done entirely with real key presses and cursor moves (hotbar swap, or open the inventory, hover a totem, swap, close). Smart mode reacts to crystals, anchors, beds, falls and maces nearby, not just low health; keeps an optional spare in a hotbar slot; pop alerts.
- **X-Ray** (ported from Nyx): only ores (of the dimension you're in), storage, player blocks and your own list show. Ores with no air next to them are dimmed, as they're probably fakes on anti-xray servers, and exposed ones are outlined. Caves, lava and water are shaded through the rock.
- **Crystal Aura no longer gives up after you hit someone**: following your opponent with the mouse used to count as "flicking away", so it let go of the spot and did nothing for the rest of the knock-up. Mouse movement is now measured properly (net over the last 150 ms, so tracking back and forth cancels out), only a flick *away* from where it's aiming counts, it takes half as much again right after a hit, and the turn to the spot holds the camera right after a hit so the click lands while you're still tracking.
- **Aim Assist** (Combat): pulls your view towards the opponent you're aiming near, on top of your own mouse movement, through simulated mouse input only. Base speed plus a variable part that grows with how far off you are, a speed cap, ramp-up, and softer pull once you're on them. Gaussian randomness for the speed and the point it aims at (spread and smoothness adjustable). For multiplayer: friends list, ignore teammates, bots (players missing from the tab list), creative, invisible and naked players, wall check, sticky targeting, movement prediction, bow/crossbow/trident drop compensation, weapon-only and while-attacking activation, only-while-aiming, and flick-to-release. Better visuals and an FOV circle show what it's doing.
- **Seed Cracker handles servers with their own structure salts**: Spigot and Paper can give each kind of structure its own salt (`seed-village`, `seed-desert`... in `spigot.yml`), a common way to protect a seed. If no seed fits the game's own settings, Seed Cracker now tries again with each kind on its own salt, tied to the seed by what those settings don't change: the End pillars, how each structure's first piece came out, outposts' extra roll and mineshafts. It then works out each kind's salt, says which settings were changed, and predicted structures on the map use them. Read the End pillars on such servers: they're effectively required. Turn it off with Custom structure salts.
- **Spots a fake hashed seed**: when seeds fit but none matches the hashed seed the server sends, it says the server may be sending a fake one.

### New in 0.6.5
- **Better visuals**: purely cosmetic extras for every module where they make sense. The combat modules show what they're doing (the anchor sequence's step, charges, shield and blast radius; Crystal Aura's spot, crystal, blast and the damage it should do), Stash ESP gets a shape for each kind of find and beams over bases, Freecam marks your body, Logout Spots draws a ghost, Seed Cracker outlines the start chunks it read, and more. On by default: turn them off on the Client page, or per module with each module's Better visuals setting.

### New in 0.6.4
- **Mineshaft rooms are checked against the seed**: the game rolls each mineshaft's start room size from the seed, so Seed Cracker now measures it (8 to 13 blocks each way) and checks it. A room that isn't really a mineshaft's start almost never has the right size, so it's set aside instead of spoiling the crack, and a real one counts for more. Chat shows the size ("Mineshaft (room 9x12)"). Several rooms in what looks like one big network are separate mineshafts whose corridors ran together, so each one counts.

### New in 0.6.3
- **Mineshafts are harder to fake**: a mineshaft's start room has a dome of air above it, and that's now required, so a room a player dug (with a flat ceiling) next to rails or wooden supports doesn't count as one.
- **A misread mineshaft no longer blocks the seed**: if nothing fits exactly, up to 2 mineshafts (or other clues that only check a seed) are set aside, and chat says which. Before, one wrong mineshaft could stop it finding anything unless you had 5 or more temples, huts, igloos or outposts.

### New in 0.6.2
- **Seed Cracker reads mineshafts**: from their start room, straight from the chunks the server sends (no need to go underground). They're everywhere, and the same rule placed them in chunks from 1.12 on. In testing, 1 outpost, the End pillars and 3 mineshafts were enough for the seed.
- **Villages, igloos and outposts count for more**: the cracker also records how each one's first piece came out (its rotation, and which town centre a village has) and checks that against the seed. In testing, 2 villages, an igloo and an outpost went from thousands of possible seeds to exactly one. Abandoned villages count like any other: they're the same structure with a zombie centre.
- **Cracking checks the real search size first**: some sets of structures pin the seed down less than usual; instead of grinding for minutes, it asks for one more temple, igloo or outpost.
- **Crystal Aura and Anchor Aura name who they skipped**: instead of "no player in range", the module list says who's nearest and why they don't count (in creative, out of range, on Ignore names...).

### New in 0.6.1
- **Crystal Aura and Anchor Aura say why they're idle**: the module list shows the reason (no players in range, no crystals, no glowstone in your hotbar, no good spot...). They only go for other players unless Target mobs is on, so in singleplayer, where there are none, they now tell you to turn it on instead of silently doing nothing.

### New in 0.6.0
- **Settings keep your place**: changing a setting in the dashboard no longer scrolls the settings back to the top.
- **Seed Cracker reads more**: igloos, villages (every biome, zombie villages too), pillager outposts and the End's pillars, on top of temples, swamp huts and buried treasure. The pillars still count when their tops are broken off (the bedrock each was capped with stays, and their width under the island is read otherwise). In testing, 2 outposts, 1 village and the End pillars were enough for the seed.
- **One marker per structure**: a trial chamber (or another large structure) seen from different sides no longer gets two markers. With the seed known, the marker goes on the structure's start. Use Forget structures in the Map module to clear duplicates already on your map.
- **Fullbright** (ported from Nyx), client-side only.

### New in 0.5.0
- **Predicted structures on the map**: turn on Show predicted in the Map module (or the Predicted chip on the full map) and pick which kinds. They're worked out from the world seed with the game's own world generation code, and in testing they matched `/locate`. The seed comes from singleplayer, Seed Cracker, or Seed Cracker's new Known seed setting. Vanilla world generation settings only.
- **Seed Cracker tolerates misreads**: if a few structures were misdetected, it still finds the seed (confirmed against the server's hashed seed) and says which structures it ignored.
- **New minimap**: classic frame, compass letters, mob dots, player names, waypoints pinned to the edge, coordinates / biome / facing / other-dimension lines, and zoom from 0.125x to 8x with zoom in/out keys.

### New in 0.4.0
- **Freecam** (ported from Nyx), client-side only.
- **Structure detection that doesn't flag builds**: the map only marks a structure once its real layout is confirmed.

### What's in it
- **Dashboard** with module categories, search, keybinds and settings, an editable theme (presets, every color, radius, blur, animations) and its own UI font, Erebus Sans.
- **HUD** with a drag-and-drop editor: watermark, module list, coordinates, server info, nearby players, supplies, armor, notifications, minimap, finder legend.
- **World map** (M) recorded as you play, with waypoints, structure detection and base/stash markers.
- **Seed Cracker** (proof of concept) for servers with vanilla world generation.
- **Freecam** and **Fullbright**, client-side only.
- **Basefinding:** Stash ESP, Player Blocks, Old Chunks, Logout Spots.
- **Combat:** Auto Safe Anchor, Anchor Aura and Crystal Aura. All three work only through simulated mouse and key input (hotbar keys, mouse movement, use and attack keys), never crafted packets, and share the hands through one lock so they never click at the same time.

See the README for every module and setting.
