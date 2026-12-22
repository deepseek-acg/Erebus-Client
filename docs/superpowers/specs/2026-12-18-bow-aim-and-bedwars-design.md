# Bow aim and Bedwars modules: design

Date: 2026-12-18. Erebus, Fabric client mod for Minecraft 1.21.11 (package `dev.erebus.client`).

## Intent

The owner and friends are starting their own anarchy Bedwars server: Hypixel Bedwars rules (beds, iron/gold/diamond/
emerald generators, item and upgrade shops, teams of up to 4, final kills once a bed is gone) with no rules against
clients. It runs **BedWars1058** (with small changes that alter neither maps nor gameplay) on a **modern server with a
1.8-combat plugin**: modern movement and projectile physics, 1.8-style combat (no attack cooldown). A friend who worked on Spartan is writing the server's anticheat; it will only stop **movement and reach**
exploits. The owner wants Erebus to win those games: land bow shots on players who strafe, jump and bridge; never die
to a fireball or the void when it could be prevented; and know at a glance what every team has and what to do next.

Four pieces, built in this order, each shippable on its own:

1. **Bow aim** (Aim Assist's Projectile aim): predict where the opponent will really be when the arrow arrives.
2. **Fireball Deflect** (new, Combat): hit incoming fireballs back.
3. **Anti Void** (new, Movement): pearl to the safe ground you can reach soonest when you would fall into the void.
4. **Bedwars Intel** (new) with the **analysis sheet**: a live in-game document on every team, threat levels and a
   recommended course of action.

## Goals

- Bow: more hits than today on players who strafe, jump, stop, bridge or get knocked, measured on the test server.
- Fireball Deflect: a fireball that would hit you, or miss but still push you with its blast, is hit back while it is
  in reach; aimed back at whoever threw it.
- Anti Void: a fall into the void that Block Clutch cannot save ends on safe ground via a pearl, chosen for the
  earliest landing, before the void kills.
- Sheet: one key opens a full-screen live report; every fact on it says how fresh it is; each team gets a threat level;
  the sheet suggests what to do, with the reason.

## Non-goals

- No crafted packets. Combat stays real input (camera turns through `MouseSim`, real clicks, number keys), the
  project's standing rule. Silent rotation only through the existing opt-in Keep view.
- No server plugin or server-side data: the sheet uses only what the client receives.
- No use of cracked Vape code, nor Meteor Client code. The owner's own past work is fine if supplied.
- No auto-buying in shops, no auto-play / bot behaviour. (Could come later; not asked.)

## Anti-goals (failure even if it "works")

- Bow aim that jerks the camera visibly or fights the player's own mouse more than today's Aim Assist does.
- Fireball Deflect that steals the camera in the middle of a melee trade for a fireball that can't be hit back, or that
  would have missed without its blast reaching you or it passing within reach.
- Anti Void that spends a pearl on a fall Block Clutch or Auto Clutch would have saved, or pearls you onto an enemy
  island full of players when your own side was reachable just as fast.
- A sheet that states guesses as facts. Unknown stays unknown; old data says how old it is.
- Anything that trips the friend's movement/reach checks: reach stays at the vanilla interaction range, movement
  untouched.

## Constraints

- Minecraft 1.21.11 / Fabric; verify behaviour against the decompiled sources in the loom cache.
- Existing building blocks to reuse: `AimAssist` + `AimPull` (pull, tuning, visuals), `Trajectory`/`ProjectilePath`
  (projectile flight), `Teams`/`TeamMath` (team by leather armour colour), `PlayerESP`, `BlockClutch`/`AutoClutch`
  (falls, pearls, `InputLock` for the hands), `MouseSim`/`InputSim`, `HeldView`.
- The server is modern, so modern physics apply (the facts below), with 1.8 combat layered on by a plugin: no
  attack cooldown, and knockback and hurt windows as the plugin sets them. Players join on modern clients, so a
  sneaking player's hitbox is 1.5 tall. BedWars1058's own behaviour (its fireball speed, knockback and deflection, the
  void kill height, scoreboard, chat and generator text) comes from its source, default config and English language
  file, and is checked on the test server with the public BedWars1058 build.
- Vanilla facts the design relies on (checked in the 1.21.11 sources):
  - Arrows, pearls and other thrown projectiles add the thrower's known movement (`Projectile.shootFromRotation`:
    x and z always, y only when airborne).
  - Hitting a fireball (`AbstractHurtingProjectile.hurtServer`) deflects it with `ProjectileDeflection.AIM_DEFLECT`:
    its new velocity is the hitter's look direction, and it keeps accelerating that way.
  - Arrow: drag 0.99, gravity 0.05 a tick, bow speed `BowItem.getPowerForTime(t) * 3`. Pearl: speed 1.5, gravity 0.03,
    drag 0.99, 5 fall damage on landing.
  - Player motion: gravity 0.08, vertical drag 0.98, ground friction (block slipperiness x 0.91), air drag 0.91, jump
    0.42 plus sprint-jump boost 0.2 along the yaw.
- Other players are seen late: their positions arrive about half a round trip after the server had them, and the client
  interpolates entity movement over a few ticks; the arrow reaches the server half a round trip after release. The
  total lead is the flight time plus about the round trip plus the interpolation delay.
- Line lengths ≤ 120, Javadoc on classes, comments say why, README and release notes for user-facing changes.

## Approaches considered

### Bow aim

- **A. Better constant-velocity (smoothed velocity, add vertical).** Cheap, but still wrong for the cases that matter:
  strafe switches, stops, jumps, ledges, walls. Rejected.
- **B. Physics forecast of the opponent from inferred inputs, with a learned per-opponent habit model and
  hit-probability aim (chosen).** Simulate the opponent tick by tick with vanilla movement and collisions; infer the
  keys they hold from how their motion changes; learn their habits (how long they hold a strafe, how often they jump,
  stop, or keep running) over the last few seconds; roll out several likely futures, weight them, and aim at the point
  that hits the most weighted futures (allowing for the hitbox). The owner asked for "as intelligent as possible".
- **C. Machine-learned predictor.** Needs training data we don't have and is hard to verify. Rejected.

### Analysis sheet form (owner picked A)

- **A. In-game full-screen document opened with a key (chosen).** Laid out like a report, live, quick to glance at.
- B. Always-on HUD panel: room for a summary only.
- C. Browser page on a second monitor via a local web server: a real separate document, but looking away from the game.

### Recommendations

- **Rule-based scoring (chosen).** Each team scored on bed defence, players alive, gear, upgrades and recent events;
  rules turn the scores into a suggestion with its reason. Transparent and testable.
- Search/planning AI: far heavier for little gain at this stage. Rejected.

### Anti Void

- Extend Auto Clutch's pearl: its pearl is thrown nearly straight down onto ground below you, a different problem.
- **New module that plans a pearl to reachable safe ground (chosen),** handing over to Block Clutch first when that
  still saves you.

## Design

### 1. Bow aim (inside Aim Assist's Projectile aim)

Replaces `AimAssist.rotationTo`'s straight-line lead (today: last tick's horizontal delta times flight ticks, no
vertical, no shooter motion).

- **Observation.** Per tracked opponent keep a short history (about 3 s) of positions, velocities, on-ground, yaw,
  sprinting/sneaking flags, hurt time (knockback), and the blocks around them.
- **Input inference.** Each tick, from the change in velocity after removing friction/drag/gravity, estimate the keys
  they held (forward/back, left/right relative to their yaw), whether they jumped, sprinted or sneaked; mark ticks
  where knockback or collisions explain the change instead.
- **Habit model.** From the inferred inputs: how long they usually hold a strafe before switching, how often they jump,
  stop or reverse, whether they are chasing you, running away or bridging. Falls back to neutral priors for someone
  just seen.
- **Futures.** Roll out a handful of scenarios over the flight time plus latency: keep current keys; switch strafe at
  the time their habit predicts; stop; jump (if they hop); keep bridging. Each uses vanilla movement with block
  collisions (they stop at walls, fall off ledges, land on blocks). Each scenario gets a weight from the habit model.
- **Aim point.** For each candidate aim point (around their likely positions), the chance the arrow's path meets their
  hitbox (arrow hitbox inflation as vanilla) across the weighted futures; pick the best. Also choose the height on the
  body that is most robust (e.g. lower when they may jump).
- **Arrow model.** Shot from the eye with the bow's current speed plus your own known movement (y only when airborne),
  vanilla drag and gravity, flat arc by default; reject aim points the arrow can't reach or that a block is in the way
  of.
- **Latency.** Lead = flight ticks + round trip + interpolation delay, using the measured latency.
- **Same for crossbow and trident** with their speeds and drag.
- **Visuals.** Aim Assist's existing visuals gain the predicted path (the top scenarios, faded by weight) and the
  chosen intercept.
- **Settings.** Keep Aim Assist's existing pull settings; add a few for the prediction (e.g. how far to trust habits,
  show predicted paths). Details to the builder.

### 2. Fireball Deflect (Combat)

- Watches fireballs (any `AbstractHurtingProjectile` a player can hit) whose path would hit you or land close enough
  to knock you off. Their flight is modelled as BedWars1058 launches them (its speed and acceleration), not only as
  vanilla does; if BedWars1058 changes how a hit fireball is deflected, the aim follows its rule.
- When one will be inside your reach (vanilla entity interaction range, no more) on a coming tick, turns the camera to
  it and clicks to hit it, through `MouseSim` and a real attack click, holding the hands with `InputLock` meanwhile.
- The look direction at the hit becomes the fireball's new direction, so the turn ends on a line from the fireball
  towards the thrower (its owner) if known and visible, else back the way it came, else up and away.
- Near misses count too (owner's call after 0.9.64: the blast's knockback is harmful without a direct hit): one that
  bursts on a block or entity within the blast reach of your feet (2 x explosion power), or flies past within reach.
  A direct hit goes first, then the nearer blast, then a pass-by. Near misses of your own side are left alone. As the
  server is 1 to 3 ticks (plus the ping) ahead of what the client shows, a near miss is hit off the line rather than
  too late, and the camera is not taken when the turn could not finish in time.
- Does not act for fireballs that never come into reach or stay behind a wall, while a screen is open, or while another
  module holds the hands for something more urgent (Block Clutch, Anti Void). Gives the camera back afterwards (as other
  modules do).

### 3. Anti Void (Movement)

- Acts when you are falling and the forecast says you will reach the void kill height with nothing below to land on.
- Block Clutch (and Auto Clutch) get the first go: Anti Void only acts when they can't save the fall in time.
- Plans a pearl: candidate targets are the tops of solid blocks with room to stand, within pearl range, where the pearl
  lands before you reach the void kill height (allowing for the turn and the server's latency). Pearl flight from your
  eye with your current motion added, vanilla physics, path clear of blocks.
- Picks the earliest landing; among near-ties prefers your own team's island and ground away from enemy players.
- Throw: number key to the pearl, camera turn, use click; real input; `InputLock` held during it. Switches back after.
- **Void kill height:** BedWars1058's (from its arena settings and source) by default, as a setting; auto-detection
  where the server makes it visible is left to the builder.

### 4. Bedwars Intel and the analysis sheet

**Data collection (runs while the module is on):**

- **Teams and players:** team from the tab list and name colours, and leather armour colour (`Teams`); alive, dead,
  respawning, finally killed.
- **Beds:** bed state per team from the sidebar scoreboard (BedWars1058's default English format: a tick when alive,
  the number of players left once broken, a cross when out) and from its chat messages (bed destruction, final kill); bed positions found by scanning for
  bed blocks in loaded chunks; who broke which bed and when.
- **Bed defence:** blocks around each known bed, layer by layer outward (wool, wood, end stone, glass, obsidian...),
  with gaps; rescanned when seen and when blocks change.
- **Gear per player:** armour tier (chainmail/iron/diamond leggings and boots), sword tier, pickaxe/axe/shears, special
  items seen in hand (fireballs, TNT, pearls, bridge eggs, golden apples, bows), visible enchantments, potion effects
  seen (invisibility, speed, jump), last seen position and health.
- **Team upgrades, where visible:** Sharpness (enchanted team swords), Protection (enchanted armour), and anything else
  the equipment shows; generator tiers from the generator labels.
- **Events:** kills, final kills, bed breaks, recent fights near beds.
- Every fact keeps the time it was last seen.

**The sheet (in-game screen, opened by a keybind):**

- A normal Minecraft screen (owner's choice): the mouse is free for scrolling and clicking, and movement and combat
  input stop while it is open, as with the inventory. That lets the information be grouped freely instead of fitting
  a layout usable mid-fight.
- Because Fireball Deflect and Anti Void can't turn the camera with a screen open, the sheet closes itself when one of
  them needs to act (a fireball on its way to you, a fall into the void) so they can (designer's call, open to the
  owner's veto).
- Full screen over the game, laid out like a document: your team first, then each team as a section.
- Per team: colour and name, bed (alive/broken, by whom, when), bed defence as a layer diagram, players (status, armour,
  sword, tools, items, health, last seen and how long ago), upgrades seen, threat level (bar and number), notes.
- A summary at the top: who is the biggest threat, the recommended course of action and why (e.g. "Rush Blue: wool-only
  bed, 2 of 4 alive, no Protection"; "Defend: Red has 3 players with fireballs near your bed").
- Updates live while open. Readable at a glance; scrolls if teams overflow.

**Threat and recommendations (rule-based):**

- Threat per team from gear, upgrades, players alive, how close they are to your bed, and what they have been doing.
- Opportunity per team from weak bed defence, players down, poor gear.
- Rules turn these into one to three suggestions with reasons. Unknowns lower confidence instead of being guessed.

## Decided by the owner

- Build order: bow aim, fireball deflect, anti void, analysis sheet.
- Sheet form: in-game full-screen document, as a normal screen (input pauses while it is open).
- Server: BedWars1058 with minor non-gameplay changes, Hypixel Bedwars rules, anarchy; a modern server with a 1.8-combat
  plugin; custom anticheat for movement and reach only.

## Left to the builder

- Exact settings names, defaults and dashboard groups; module categories (a Bedwars category is fine).
- The keybind for the sheet and its visual style (within the client's existing UI look).
- How many future scenarios and aim candidates the bow aim evaluates per frame, within the frame budget.
- How the sidebar, tab list and chat formats are parsed (BedWars1058's default English language file as the default;
  tolerant of colour codes and small wording changes).
- Which 1.8-combat plugin stands in for theirs on the test server (e.g. OldCombatMechanics), since they didn't name one.
- Test setups on the existing Paper rig with the public BedWars1058 build and an arena: bots that strafe, jump, bridge
  and throw fireballs; void falls off islands; a real game for the sheet.
