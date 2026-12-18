# Bedwars Intel Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A module that gathers what the client sees of a BedWars1058 match and a key that opens a live, full-screen
analysis sheet: every team's bed, defence, players, gear and upgrades, with how fresh each fact is, a threat level per
team, and one to three recommended moves with their reasons.

**Architecture:** Pure parts first — `BedwarsTexts` reads BedWars1058's sidebar and chat lines, `IntelModel` keeps
timestamped facts per team and player, `GearReader` turns equipment into tiers and upgrades, `BedDefence` measures the
layers around a bed, `ThreatRules` scores teams and writes suggestions, `SheetLayout` turns the model into the
document's sections. Then `BedwarsIntel` (the collector module) feeds the model from the game, and `IntelSheetScreen`
draws it on a keybind and closes itself when Fireball Deflect or Anti Void needs the camera.

**Tech Stack:** Java 21, Fabric 1.21.11 (Mojang mappings), Fabric API message events, JUnit 5.

**Spec:** `docs/superpowers/specs/2026-12-18-bow-aim-and-bedwars-design.md` (section 4, Bedwars Intel and the
analysis sheet; Goals, Anti-goals).

## Global Constraints

- Client data only: sidebar scoreboard, tab list, chat, entities and blocks the client has. No server plugin.
- Unknown stays unknown; every fact carries the time it was last seen and the sheet shows its age ("12 s ago").
- BedWars1058 default English texts (from its `English.java`; colour codes `&x`/`§x` are stripped before matching;
  matching tolerates extra spaces, colour codes and small wording changes by anchoring on the stable parts):
  - Sidebar team line `{TeamColor}{TeamLetter}&f {TeamName}: {TeamStatus}` with status `✓` (bed alive), `✘` (team
    eliminated) or a number (bed gone, players left); your team ends with ` YOU`.
  - Next event line `{nextEvent} in {mm:ss}`; events "Bed Destruction", "Diamond II", "Diamond III", "Emerald II",
    "Emerald III", "Sudden Death", "Game End".
  - Bed destroyed: `BED DESTRUCTION > {TeamName} Bed was <verb phrase> by {PlayerName}!`; to the victim team
    `BED DESTRUCTION > Your bed was <verb phrase> by {PlayerName}!`.
  - Kills: `{Player} was killed by {Killer}.`, `{Player} fell into the void.`, `{Player} was knocked into the void by
    {Killer}.`, `{Player} was pushed by {Killer}.`, `{Player} was hit off by a love bomb from {Killer}.`, `{Player} was
    hit off by a bomb.`, `{Player} was shoot by {Killer}!`, `{Player} was killed by {Team}'s BedBug!`, `{Player} was
    killed by {Team}'s Iron Golem!`, `{Player} died.`; each may end with ` FINAL KILL!`.
  - `TEAM ELIMINATED > {TeamName} Team has been eliminated!`; `{player} purchased {upgradeName}`;
    `{Diamond|Emerald} Generators have been upgraded to Tier {I|II|III}`; `{trap} was set off!` and
    `Alarm trap set off by {player} from {team} team!`.
  - Generator holograms: `Diamond` / `Emerald`, `Tier {I|II|III}`, `Spawns in {n} seconds`.
  - Tab prefix in play: `{teamName} ` in the team colour.
- Teams: the scoreboard team of a player (`PlayerTeam` colour and prefix) first, leather armour colour second (the
  existing `Teams`/`TeamMath`).
- The sheet is a normal screen (input pauses while open, as with the inventory) and closes itself when
  `FireballDeflect.threatened()` or `AntiVoid.needs()` turns true (spec: designer's call, open to the owner's veto).
  If those modules are not present yet, the hook compiles against them once they are; build this plan after the
  Fireball Deflect and Anti Void plans.
- Added lines ≤ 120 characters; classes have Javadoc; comments say why; no debug code left in commits.
- Commit messages end with:
  `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` and
  `Claude-Session: https://claude.ai/code/session_0123QQYPSVf151EgQXVzHTMJ`.
- README and `.github/release-notes.md` (`### Next`) describe every user-facing change.

## Review Focus

1. A server with a different language file or edited messages: lines that don't match are ignored, nothing is
   guessed, and the sheet still shows what it learned from sidebar, tab list and entities. Pinned in Task 1
   (`unknownLinesAreIgnored`, `coloursAndSpacingTolerated`).
2. Two players with names that are prefixes of each other ("Sam", "Sam2") in a kill line: the right player is credited.
   Pinned in Task 1 (`longestKnownNameWins`).
3. A player out of render distance for minutes: their gear stays at the last seen tier with its age, never cleared or
   shown as current. Pinned in Task 2 (`staleFactsKeepAge`).
4. Joining mid-match or switching worlds/servers: the model resets on a world change, so a past match's beds and
   players never show. Pinned in Task 2 (`worldChangeResets`).
5. A sheet left open when a fireball comes: it closes so Fireball Deflect can turn. Pinned in Task 7
   (`SheetCloseRules` test).

---

### Task 1: Reading BedWars1058's texts

**Files:**
- Create: `src/main/java/dev/erebus/client/module/misc/bedwars/BedwarsTexts.java`
- Test: `src/test/java/dev/erebus/client/module/misc/bedwars/BedwarsTextsTest.java`

**Interfaces:**
- Produces (all static, input is the raw line; colour codes stripped inside):
  - `record TeamLine(String letter, String team, Status status, int playersLeft, boolean yours)`,
    `enum Status { BED, NO_BED, OUT }`; `static TeamLine teamLine(String line)` (null if not a team line).
  - `record NextEvent(String name, int seconds)`; `static NextEvent nextEvent(String line)`.
  - `sealed interface Event` with records `BedBroken(String team, String by)` (team null = "Your bed"),
    `Kill(String victim, String killer, String cause, boolean fin)` (killer null when none),
    `TeamOut(String team)`, `Upgrade(String player, String name)`, `GeneratorTier(String type, int tier)`,
    `Trap(String trap, String byPlayer, String byTeam)`; `static Event chat(String line, Set<String> knownNames)`
    (null when nothing matches). Kill parsing takes the victim as the longest known name the line starts with
    (falling back to the first word) and the killer as the longest known name in the "by ..." part.
  - `record Hologram(String type, int tier, int seconds)`; `static Hologram hologram(List<String> lines)`.
- [ ] **Step 1: Write the failing tests** using the exact default strings in Global Constraints with `&` codes in
  them: `teamLineAlive` (`"&cR&f Red: &a&l✓"` → BED), `teamLineBroken` (`"&9B&f Blue: &a3"` → NO_BED, 3),
  `teamLineOutAndYours` (`"&aG&f Green: &c&l✘&7 YOU"` → OUT, yours), `nextEventParses` (`"&fDiamond II in &a04:59"` →
  299 s), `bedBroken`, `bedBrokenVictim`, every kill form above with and without ` FINAL KILL!`, `teamOut`, `upgrade`,
  `generatorTier` (III → 3), `trapForms`, `hologramParses`, `longestKnownNameWins` (review focus 2),
  `unknownLinesAreIgnored` and `coloursAndSpacingTolerated` (review focus 1).
- [ ] **Step 2: Run** `./gradlew test --offline --tests '*BedwarsTextsTest'` — expect compile failure.
- [ ] **Step 3: Implement** `BedwarsTexts` (precompiled `Pattern`s; strip `[&§][0-9a-fk-or]`).
- [ ] **Step 4: Run** — expect PASS.
- [ ] **Step 5: Commit** `Bedwars intel: read BedWars1058 texts`.

### Task 2: The intel model

**Files:**
- Create: `src/main/java/dev/erebus/client/module/misc/bedwars/IntelModel.java`
- Test: `src/test/java/dev/erebus/client/module/misc/bedwars/IntelModelTest.java`

**Interfaces:**
- Consumes: Task 1 records; Task 3's `Gear` (declare the field type as `GearReader.Gear`; Task 3 defines it — build
  Task 3 first if your order allows, otherwise stub the record in Task 2 and let Task 3 fill it).
- Produces:
  - `record Fact<T>(T value, long seenAt)` with `String age(long now)` ("now" under 2 s, "12 s ago", "3 min ago").
  - `final class TeamIntel` (name, letter, colour rgb, `Fact<Status> bed`, `int playersLeft`, `Fact<BlockPos> bedPos`,
    `Fact<BedDefence.Layers> defence`, `String brokenBy`, `long brokenAt`, `Set<String> upgrades` (each `Fact`),
    `boolean yours`, players by name).
  - `final class PlayerIntel` (name, team, `Fact<GearReader.Gear> gear`, `Fact<Vec3> pos`, `Fact<Float> health`,
    `enum Life { ALIVE, DEAD, RESPAWNING, FINAL }` with `Fact<Life>`, kills, finals).
  - `IntelModel`: `void apply(BedwarsTexts.TeamLine l, long now)`, `void apply(BedwarsTexts.Event e, long now)`,
    `void seePlayer(String name, String team, GearReader.Gear g, Vec3 pos, float health, long now)`,
    `void seeBed(String team, BlockPos pos, BedDefence.Layers layers, long now)`, `void setNextEvent(NextEvent e,
    long now)`, `void reset()`, `List<TeamIntel> teams()` (yours first, then sidebar order), `List<Event> recent(int n)`.
  - A final kill marks the victim FINAL; a regular kill marks DEAD then RESPAWNING while their team still has a bed;
    `BedBroken` sets the team's bed NO_BED with who and when; `TeamOut` sets OUT and all its players FINAL.
- [ ] **Step 1: Write the failing tests**: `sidebarSetsBedStates`, `bedBrokenRecordsWhoAndWhen`,
  `finalKillMarksFinal`, `regularKillWithBedRespawns`, `teamOutFinalsAll`, `staleFactsKeepAge` (a player seen at t=0,
  not again, at t=180 s still shows their gear with age "3 min ago", review focus 3), `worldChangeResets` (review
  focus 4: `reset()` empties teams, players, events), `yoursFirst`.
- [ ] **Step 2: Run** `./gradlew test --offline --tests '*IntelModelTest'` — expect compile failure.
- [ ] **Step 3: Implement** `IntelModel`, `TeamIntel`, `PlayerIntel`, `Fact`.
- [ ] **Step 4: Run** — expect PASS.
- [ ] **Step 5: Commit** `Bedwars intel: model`.

### Task 3: Gear, upgrades and bed defence

**Files:**
- Create: `src/main/java/dev/erebus/client/module/misc/bedwars/GearReader.java`
- Create: `src/main/java/dev/erebus/client/module/misc/bedwars/BedDefence.java`
- Test: `src/test/java/dev/erebus/client/module/misc/bedwars/GearReaderTest.java`,
  `src/test/java/dev/erebus/client/module/misc/bedwars/BedDefenceTest.java`

**Interfaces:**
- Produces:
  - `record GearReader.Seen(String helmet, String chest, String legs, String boots, String mainHand, String offHand,
    Map<String, Integer> mainEnchants, Map<String, Integer> armourEnchants, boolean invisible)` — item ids such as
    `"minecraft:iron_leggings"` and enchantment ids such as `"minecraft:sharpness"` (the module maps `ItemStack`s to
    this; tests build it directly).
  - `record GearReader.Gear(int armour, int sword, Set<String> tools, Set<String> specials, int sharpness,
    int protection, boolean invisible)`; `armour` 0 leather, 1 chainmail, 2 iron, 3 diamond (from leggings/boots, as
    BedWars armour is bought in those slots); `sword` 0 none/wood, 1 stone, 2 iron, 3 diamond; tools from pickaxe /
    axe / shears tiers seen in hand ("iron pickaxe"); specials: fire charge, tnt, ender pearl, egg (bridge egg),
    golden apple, bow, crossbow, water bucket, sponge, iron golem spawn egg. `static Gear read(Seen s, Gear previous)`
    keeps the higher of previous and seen for tools and specials (seen once in hand = owned until they die; the model
    clears gear on death).
  - Team upgrades inferred: `sharpness > 0` on a sword → "Sharpened Swords"; `protection` level n on armour →
    "Reinforced Armor n".
  - `interface BedDefence.Blocks { String id(int x, int y, int z); }`; `record Layers(List<Map<String, Integer>> layers,
    List<Integer> gaps)`; `static Layers measure(BlockPos foot, BlockPos head, Blocks blocks, int depth)`: layer k =
    blocks at Chebyshev-free taxicab distance k (1..depth, default 4) from either bed block, only y ≥ bed y and ≤ bed
    y + k; per layer counts of block ids (air excluded) and the count of air cells (gaps).
- [ ] **Step 1: Write the failing tests**: `armourFromLegsAndBoots`, `swordTiers`, `toolsAndSpecialsAccumulate`,
  `sharpnessAndProtectionInferred`, `invisibleFlag`; `BedDefence`: `bareBedHasAllGaps`, `woolShellLayerOne`
  (a bed covered in wool → layer 1 all wool, 0 gaps), `twoLayersEndStoneThenWool`, `gapCounted`.
- [ ] **Step 2: Run** the two test classes — expect compile failure.
- [ ] **Step 3: Implement** `GearReader` and `BedDefence`.
- [ ] **Step 4: Run** — expect PASS.
- [ ] **Step 5: Commit** `Bedwars intel: gear and bed defence`.

### Task 4: Threat and recommendations

**Files:**
- Create: `src/main/java/dev/erebus/client/module/misc/bedwars/ThreatRules.java`
- Test: `src/test/java/dev/erebus/client/module/misc/bedwars/ThreatRulesTest.java`

**Interfaces:**
- Consumes: Task 2 model types.
- Produces:
  - `record Score(String team, double threat, double opportunity, double confidence)` with all three in 0..1;
    `static Score score(TeamIntel t, TeamIntel yours, Vec3 yourBed, long now)`:
    - threat = weighted sum of alive players ÷ team size (0.3), mean armour tier ÷ 3 (0.2), mean sword tier ÷ 3 (0.15),
      upgrades (Sharpened, Reinforced: 0.1), fireballs/TNT seen (0.1), players within 30 blocks of your bed in the last
      20 s (0.15);
    - opportunity = bed alive and its defence weak (layer 1 only wool or gaps > 0: 0.4), players alive ≤ half (0.3),
      mean armour ≤ chainmail (0.2), no Protection (0.1); 0 when the bed is gone and no one is alive;
    - confidence = share of the team's facts seen in the last 60 s; each term uses only known facts, scaled by
      confidence instead of guessing the unknown ones.
  - `record Suggestion(String action, String reason, double weight)`; `static List<Suggestion> suggest(List<Score>
    scores, TeamIntel yours, IntelModel m, long now)` → 1 to 3, highest weight first:
    - "Defend" when any team's threat ≥ 0.6 and they have players near your bed (reason names the team, how many
      players, what they carry);
    - "Rush <team>" for the best opportunity ≥ 0.5 whose bed is alive (reason: defence, players alive, missing
      upgrades);
    - "Hunt <team>" for a bedless team with players left, fewest first (reason: "no bed, 1 of 4 alive");
    - "Upgrade" when your team lacks Sharpened Swords or Reinforced Armor and a next event is Diamond II/III within
      60 s (reason names the event);
    - when confidence of every team < 0.3: a single "Scout" with "too little seen to judge".
- [ ] **Step 1: Write the failing tests**: `fullTeamDiamondThreatHigh`, `woolBedHalfTeamIsOpportunity`,
  `unknownLowersConfidenceNotThreat`, `defendWhenThreatNearBed`, `rushWeakBed`, `huntBedlessTeam`, `scoutWhenBlind`,
  `atMostThreeSuggestionsSorted`.
- [ ] **Step 2: Run** `./gradlew test --offline --tests '*ThreatRulesTest'` — expect compile failure.
- [ ] **Step 3: Implement** `ThreatRules`.
- [ ] **Step 4: Run** — expect PASS.
- [ ] **Step 5: Commit** `Bedwars intel: threat and suggestions`.

### Task 5: The collector module

**Files:**
- Create: `src/main/java/dev/erebus/client/module/misc/BedwarsIntel.java`
- Modify: `src/main/java/dev/erebus/client/module/Modules.java` (register)
- Test: `src/test/java/dev/erebus/client/module/misc/bedwars/IntelFeedTest.java` (pure feed helpers)

**Interfaces:**
- Consumes: Tasks 1–4; Fabric `ClientReceiveMessageEvents.GAME` (register once in the module's constructor, act only
  while enabled); `mc.level.getScoreboard()` sidebar objective (`DisplaySlot.SIDEBAR`) lines rendered as strings;
  `Teams` for team fallback.
- Produces: `public static IntelModel BedwarsIntel.model()` (null when off); `public static boolean
  BedwarsIntel.inMatch()` (a sidebar team line was seen in the last 10 s).
- Feeds, while enabled (category MISC):
  - chat lines → `BedwarsTexts.chat` with the tab list's names as known names;
  - every 20 ticks the sidebar lines → `teamLine` / `nextEvent`;
  - every 10 ticks each player in render → `seePlayer` with `GearReader.read` of their equipment, position, health,
    team (scoreboard team prefix word, else `Teams`);
  - bed scan: every 100 ticks scan loaded chunks within 128 blocks for bed blocks (spread over ticks, ≤ 1 ms per tick),
    team from the bed colour (`RED_BED` → the team whose name is "Red"; unknown colours stay unassigned), defence with
    `BedDefence.measure`; rescan a bed when a block within 4 of it changes (`util/BlockChanges`);
  - armour stand / text display holograms near generators → `hologram` → next tier times on the sheet;
  - world change (`mc.level` identity changes) → `model.reset()`.
- `IntelFeed` (pure helpers in the test): `static String teamOf(String tabPrefix)` (first word of the prefix, colour
  codes stripped), `static String bedTeam(String blockId, Collection<String> teamNames)`.
- Settings: **Scan radius** 128 blocks; **Defence depth** 4 layers; **Forget after** 0 (never) minutes.
- [ ] **Step 1: Write the failing tests** for `IntelFeed`: `teamFromPrefix`, `bedColourMatchesTeamName`,
  `unknownBedColourUnassigned`.
- [ ] **Step 2: Run** — expect compile failure.
- [ ] **Step 3: Implement** `IntelFeed` and `BedwarsIntel`.
- [ ] **Step 4: Run** the full suite — expect PASS.
- [ ] **Step 5: Commit** `Bedwars intel: collector`.

### Task 6: The sheet layout

**Files:**
- Create: `src/main/java/dev/erebus/client/module/misc/bedwars/SheetLayout.java`
- Test: `src/test/java/dev/erebus/client/module/misc/bedwars/SheetLayoutTest.java`

**Interfaces:**
- Consumes: Tasks 2 and 4.
- Produces: `record Line(String text, int colour, int indent, Kind kind)`, `enum Kind { TITLE, HEADING, TEXT, BAR,
  DIAGRAM }` (BAR text = "0.73" for the bar fill; DIAGRAM text = one layer of the bed defence as "W W W E . W" style
  cells); `static List<Line> build(IntelModel m, List<ThreatRules.Score> scores, List<ThreatRules.Suggestion> s,
  long now)`:
  - Summary first: biggest threat, then each suggestion as "action — reason".
  - Your team's section, then every other team in sidebar order: heading with colour and name; bed line ("Bed: alive",
    "Bed: broken by Steve 2 min ago", "Bed: unknown"); defence diagram per layer; one line per player (status, armour,
    sword, tools, specials, health, "seen 12 s ago"); upgrades seen; threat bar and number; opportunity number.
  - Unknown values print "?"; ages always shown.
- [ ] **Step 1: Write the failing tests**: `summaryComesFirst`, `yourTeamThenOthers`, `brokenBedShowsWhoAndAge`,
  `unknownShowsQuestionMark`, `playerLineHasAge`.
- [ ] **Step 2: Run** — expect compile failure.
- [ ] **Step 3: Implement** `SheetLayout`.
- [ ] **Step 4: Run** — expect PASS.
- [ ] **Step 5: Commit** `Bedwars intel: sheet layout`.

### Task 7: The sheet screen and its key

**Files:**
- Create: `src/main/java/dev/erebus/client/gui/bedwars/IntelSheetScreen.java` (extends `UiScreen`, in the client's
  existing look; scrolls; redraws from `SheetLayout.build` every frame)
- Create: `src/main/java/dev/erebus/client/module/misc/bedwars/SheetCloseRules.java`
- Modify: `src/main/java/dev/erebus/client/ErebusClient.java` (register a `KeyMapping` "Open Bedwars sheet", default
  key `I`, in Erebus's key category, the same way as the map key) and the client tick that opens the screen on press
  while `BedwarsIntel` is enabled and no other screen is open
- Test: `src/test/java/dev/erebus/client/module/misc/bedwars/SheetCloseRulesTest.java`

**Interfaces:**
- Consumes: Task 5 (`model()`, `inMatch()`), Task 6, `FireballDeflect.threatened()`, `AntiVoid.needs()`.
- `SheetCloseRules.shouldClose(boolean fireballThreat, boolean voidFall, boolean intelOff)` → true on any.
- Pressing the key again, or Escape, closes it. With no match seen, the sheet says "No BedWars match seen yet" and
  shows what it has.
- [ ] **Step 1: Write the failing test** `SheetCloseRulesTest`: closes on fireball threat, on a void fall, when the
  module is turned off; stays otherwise (review focus 5).
- [ ] **Step 2: Run** — expect compile failure.
- [ ] **Step 3: Implement** `SheetCloseRules`, `IntelSheetScreen` and the keybind.
- [ ] **Step 4: Run** the full suite — expect PASS; then `DISPLAY=:97 ./gradlew runClient --offline` on the rig and
  open the sheet in a world to check it draws, scrolls and closes.
- [ ] **Step 5: Commit** `Bedwars intel: sheet screen`.

### Task 8: A real match on the rig, document

**Files:**
- Modify: `README.md` (modules table row, a `### Bedwars Intel` section), `.github/release-notes.md` (`### Next`)

- [ ] **Step 1: Rig check**: install the public BedWars1058 build on the Paper test server with a small arena (two
  teams, beds, generators); if the build can't be fetched, reproduce its texts instead with a vanilla sidebar
  objective set to the default lines, `tellraw` chat lines in the default formats and coloured beds. Play a match
  with the Tester and the bot on different teams: break the bot's bed, kill it, buy armour and a sword, upgrade.
  Check each sheet section against what happened, the ages, the threat/opportunity and the suggestions; take a
  screenshot of the sheet for the PR.
- [ ] **Step 2: Docs**: README row and section (what it collects, the sheet, the key, the settings, that unknowns stay
  unknown, the auto-close for Fireball Deflect and Anti Void); release notes `### Next` bullet.
- [ ] **Step 3: Commit** `Bedwars intel: docs and rig check` and push to `claude/youthful-pasteur-1gkv60`.
