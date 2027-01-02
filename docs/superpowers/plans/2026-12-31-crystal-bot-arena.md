# Crystal Bot Stage 1: Arena Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or
> superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** one command plays crystal PvP matches between two Erebus clients by itself and prints who won, how often, and
how sure that is.

**Architecture:** a second mod, `erebus-arena`, in its own source set that is never part of the Erebus jar. On a local
Minecraft 26.4 server it builds the ground, hands out kits, runs the matches and writes one line of JSON per match. On
the clients it switches on the modules a "fighter" uses and holds its movement keys. A shell script starts the server,
one delaying proxy per client, and both clients.

**Tech Stack:** Java 25, Fabric Loader 0.20.1, Fabric API 0.169.4+26.4, Loom 1.19.7, JUnit 5.10.2, MixinExtras (comes
with the loader), Python 3 for the proxy, Xvfb.

**Spec:** `docs/superpowers/specs/2026-12-31-crystal-bot-design.md` (sections "Test matches" and "Stages")

## Global Constraints

- Nothing of the arena ends up in `build/libs/erebus-*.jar`, and no file in `src/main` changes.
- Real input only: fighters hold movement keys and switch modules on. No crafted packets, vanilla reach.
- Fighters only use modules from `Erebus.modules().all()`. A locked module is an error, not a fallback.
- The server listens on `127.0.0.1` only. Nothing is sent anywhere else.
- Both clients go through a proxy with the same delay. Default 45 ms each way, 5 ms jitter, `smooth`.
- Every match starts on flat ground; both players get the same kit.
- Fighter and client, and fighter and side, are swapped evenly.
- The script stops only the processes it started.
- Lines up to 120 characters, classes get Javadoc, comments say why.

## Decided here (my calls)

- **Minecraft's own 26.4 server, not Paper.** Checked: it starts here in about a second with our development classpath,
  and Fabric leaves Erebus out of it because Erebus is a client mod. An anticheat isn't needed to compare two bots.
- **Hard difficulty.** Explosions do 1.5 times the damage they do on Normal. It is an option, since servers differ.
- **A death ends the match.** Both dead in the same tick is a draw. So is reaching the time limit, 120 seconds.
- **Damage is measured as health and absorption really lost.** Fabric's `AFTER_DAMAGE` event isn't usable: its number is
  before armor, and it doesn't fire on the hit that kills.

## Review Focus

1. A client crashes or loses connection in a match: that match counts for nobody and is played again. After three in
   a row, or when the client isn't back within 30 seconds, the run stops, says so, and points at the log. (Tasks 3 and 6)
2. Both die in the same tick: a draw, not a win for whoever the server looked at first. (Task 3)
3. Crystals, fire, items or a charged anchor left from the last match: the next one starts clean. (Task 3)
4. A module left on, a key left down or an inventory left open from the last match: the next fighter starts from
   nothing. (Task 5)
5. The game slows a client to 30 frames after a minute without real input, which would cripple the camera: switched
   off in the arena's options file, and frame rate is in every result. (Tasks 5 and 6)

---

### Task 1: The second mod

**Files:**
- Modify: `build.gradle`
- Create: `src/arena/resources/fabric.mod.json`, `src/arena/resources/erebus-arena.mixins.json`
- Create: `src/arena/java/dev/erebus/arena/ArenaServer.java`, `src/arena/java/dev/erebus/arena/ArenaClient.java`

**Interfaces:**
- Produces: source set `arena`; mod id `erebus-arena`, environment `*`, entrypoints `server` →
  `dev.erebus.arena.ArenaServer` (`DedicatedServerModInitializer`) and `client` → `dev.erebus.arena.ArenaClient`
  (`ClientModInitializer`), mixin config `erebus-arena.mixins.json` (package `dev.erebus.arena.mixin`).
- Produces: Gradle task `arenaFiles`, writing `build/arena/classpath.txt` (one line, `:` between entries) and copying
  `.gradle/loom-cache/launch.cfg` to `build/arena/launch.cfg`.

- [ ] **Step 1: Add the source set.** In `build.gradle`: `sourceSets { arena }` whose compile and runtime classpath add
  `sourceSets.main.output` and main's own compile and runtime classpath; `loom.mods` with `erebus` (main) and
  `erebus-arena` (arena); `testImplementation sourceSets.arena.output`.
- [ ] **Step 2: Add `arenaFiles`.** Depends on `classes`, `arenaClasses` and `generateDLIConfig`. The classpath is
  `sourceSets.arena.runtimeClasspath`, arena and main output first.
- [ ] **Step 3: Add the two entry points.** Each logs one line: `arena: server ready` and `arena: client ready`.
- [ ] **Step 4: Check the jar.** Run: `./gradlew clean build && unzip -l build/libs/erebus-1.1.0.jar | grep -c arena`
  Expected: build succeeds, count is `0`.
- [ ] **Step 5: Check the server.** Start `net.fabricmc.devlaunchinjector.Main` with `-Dfabric.dli.env=server`,
  `-Dfabric.dli.main=net.fabricmc.loader.impl.launch.knot.KnotServer`, `-Dfabric.dli.config=build/arena/launch.cfg` in
  an empty folder with `eula.txt`. Expected in the log: `arena: server ready`, `Done (`, and no `erebus` in the mod list
  other than `erebus-arena`.
- [ ] **Step 6: Commit** `Arena: a test-only mod beside Erebus`

### Task 2: Schedule, results and the statistics

Pure classes, no game types.

**Files:**
- Create: `src/arena/java/dev/erebus/arena/Schedule.java`, `MatchResult.java`, `Tally.java`, `Summary.java`
- Test: `src/test/java/dev/erebus/arena/ScheduleTest.java`, `MatchResultTest.java`, `TallyTest.java`

**Interfaces:**
- Produces: `Schedule.Slot(int match, boolean aOnFirst, boolean aWest, double offsetX, double offsetZ)` and
  `static Slot Schedule.slot(int match, long seed)`.
- Produces: `MatchResult(int match, String a, String b, String winner, String end, boolean aOnFirst, boolean aWest,
  int ticks, Side sideA, Side sideB, double tickMs)` with `winner` one of `a`, `b`, `draw`; `end` one of `death`,
  `both`, `time`; `Side(float dealt, float taken, float self, int pops, int fps, int minFps, int ping)`;
  `String toJson()` and `static MatchResult fromJson(String line)`.
- Produces: `Tally.of(List<MatchResult>)` with `aWins()`, `bWins()`, `draws()`, `firstWins()`, `westWins()`,
  `medianTicks()`; `static double[] Tally.wilson(int wins, int games)` (low and high, z = 1.96).
- Produces: `Summary.main(String[] args)`: reads a results file, prints the table below.

- [ ] **Step 1: Write the failing tests**

```java
@Test void everyFourMatchesCoverEachClientAndSideOnce() {
    Set<String> seen = new HashSet<>();
    for (int i = 0; i < 4; i++) { var s = Schedule.slot(i, 7); seen.add(s.aOnFirst() + "," + s.aWest()); }
    assertEquals(4, seen.size());
}
@Test void theSameSeedGivesTheSameStart() { assertEquals(Schedule.slot(9, 7), Schedule.slot(9, 7)); }
@Test void startsMoveByAtMostTwoBlocks() {
    for (int i = 0; i < 500; i++) {
        var s = Schedule.slot(i, 7);
        assertTrue(Math.abs(s.offsetX()) <= 2 && Math.abs(s.offsetZ()) <= 2);
    }
}
@Test void intervals() {
    assertArrayEquals(new double[]{0.4314, 0.5686}, Tally.wilson(100, 200), 1e-4);
    assertArrayEquals(new double[]{0.5308, 0.6654}, Tally.wilson(120, 200), 1e-4);
    assertArrayEquals(new double[]{0, 1}, Tally.wilson(0, 0), 0);
}
```

  Also: `aResultSurvivesJson` (`fromJson(r.toJson())` equals `r`, and the JSON has no line break);
  `drawsAreLeftOutOfTheShare` (6 wins for a, 2 for b, 2 draws → 6 of 8); `firstAndWestWinsFollowTheSwap` (a wins with
  `aOnFirst` false counts for the second client); `aCutOffLastLineIsSkipped` (`Summary` counts it and goes on).
- [ ] **Step 2: Run** `./gradlew test --tests 'dev.erebus.arena.*'`. Expected: does not compile.
- [ ] **Step 3: Implement.** `aOnFirst` is bit 0 of `match`, `aWest` bit 1, so A's client and side are each even over
  every four matches. The offset comes from `new Random(seed * 31 + match)`. JSON through Gson, which the game ships.
  `Summary` prints:

```
200 matches, walk (A) against walk (B)
A won 97, B won 95, draws 8 (4%)
A's share of decided matches: 50.5% (43.5% to 57.5%)
First client's share: ...    West side's share: ...
Median length 41 s   A/B: dealt, taken, self damage, pops, average and lowest fps, ping
```
- [ ] **Step 4: Run the tests again.** Expected: pass.
- [ ] **Step 5: Commit** `Arena: match schedule, results and how sure they are`

### Task 3: The server runs matches

**Files:**
- Create: `src/arena/java/dev/erebus/arena/MatchFlow.java` (pure), `Ground.java`, `Kit.java`, `Payloads.java`
- Modify: `src/arena/java/dev/erebus/arena/ArenaServer.java`, `ArenaClient.java` (registers the payload types)
- Test: `src/test/java/dev/erebus/arena/MatchFlowTest.java`

**Interfaces:**
- Consumes: `Schedule`, `MatchResult`.
- Produces: `MatchFlow(int limitTicks)` with `Event tick(boolean firstHere, boolean secondHere, boolean firstDead,
  boolean secondDead)`; `Event` is `NONE`, `RESET`, `START`, `FIRST_WINS`, `SECOND_WINS`, `BOTH_DEAD`, `TIME`, `VOID`,
  `GIVE_UP`; `int fightTicks()`.
- Produces: payloads in `Payloads`: to the client `MatchStart(int match, String fighter, String foe)` and
  `MatchStop(int match)`; to the server `Report(int match, int fps, int minFps)`; `static void register()`.
- Reads system properties: `arena.a`, `arena.b`, `arena.matches` (200), `arena.seed` (1), `arena.limit` (120 seconds),
  `arena.difficulty` (`hard`), `arena.totems` (3), `arena.out` (results file, appended to). Client names are fixed:
  `First` and `Second`.

- [ ] **Step 1: Write the failing tests** for `MatchFlow`: 60 ticks with both here from `RESET` to `START`, then the
  fight. `bothDeadInOneTickIsADraw`; `theLimitEndsIt` (`TIME` on fight tick `limitTicks`); `leavingVoidsTheMatch`
  (`VOID`, then waits for both and gives `RESET` again); `threeVoidsInARowGiveUp`; `someoneWhoStaysAwayGivesUp` (600
  ticks with one missing after a `VOID`); `aFinishedMatchClearsTheVoidCount`;
  `noDeathCountsBeforeTheStart`.
- [ ] **Step 2: Run them.** Expected: does not compile.
- [ ] **Step 3: Implement `MatchFlow`.** Run the tests. Expected: pass.
- [ ] **Step 4: `Ground.reset(ServerLevel)`.** 49 by 49 blocks around x 0, z 0: bedrock at y 63, stone 64 to 71, dirt 72
  to 74, grass at 75, air from 76 to 99, a barrier wall around it from 63 to 99. Only blocks that differ are set. Removes
  every entity that isn't a player. Chunks force loaded once at the start.
- [ ] **Step 5: `Kit.give(ServerPlayer, int totems)`.** Clears the inventory first. Netherite armor, unbreakable:
  Protection IV on helmet, chestplate and boots, Blast Protection IV on leggings. Hotbar 1 to 9: netherite sword
  (Sharpness V, Knockback I), end crystals 64, obsidian 64, respawn anchors 64, glowstone 64, ender pearls 16, golden
  apples 64, netherite pickaxe, totem. Offhand: totem. The remaining `arena.totems - 2` totems and 128 more crystals go
  in the inventory. Selected slot 1.
- [ ] **Step 6: Wire `ArenaServer`.** Game rules by command at the start: `spawn_mobs false`, `immediate_respawn true`,
  `keep_inventory false`. On `RESET`: respawn the dead, reset the ground, teleport to x -8 and +8 (plus the slot's
  offset, mirrored) at y 76 facing each other, survival mode, full health and food, no effects, no fire, no absorption,
  `damageCooldownTime` 0, kits. On `START`: send `MatchStart`. On an end: send `MatchStop`, wait up to 20 ticks for both
  `Report`s, write the line and flush it. After the last match, or `GIVE_UP`, stop the server; log `arena: finished` or
  `arena: gave up`.
- [ ] **Step 7: Check it by hand** with two clients whose fighter does nothing and `arena.limit=5`, `arena.matches=2`.
  Expected: two lines with `"end":"time"`, both players standing on whole ground with full kits.
- [ ] **Step 8: Commit** `Arena: the server resets the ground and runs matches`

### Task 4: Who did what damage

**Files:**
- Create: `src/arena/java/dev/erebus/arena/Ledger.java` (pure), `src/arena/java/dev/erebus/arena/mixin/HurtMixin.java`
- Modify: `ArenaServer.java`, `erebus-arena.mixins.json`
- Test: `src/test/java/dev/erebus/arena/LedgerTest.java`

**Interfaces:**
- Produces: `Ledger` with `void hurt(int victim, int by, float lost)` (0 first, 1 second, -1 nobody), `float dealt(int
  who)`, `float taken(int who)`, `float self(int who)`, `void clear()`.

- [ ] **Step 1: Write the failing tests:** damage by the other player counts as dealt and taken; by yourself as self and
  taken, never dealt; by nobody (fall, fire) only as taken; `clear` zeroes everything.
- [ ] **Step 2: Implement `Ledger`.** Run the tests. Expected: pass.
- [ ] **Step 3: `HurtMixin`.** `@WrapOperation` on both calls of `actuallyHurt` in `LivingEntity.hurtServer`: health plus
  absorption before, minus after, for a `ServerPlayer`. Who did it is `source.getEntity()`. An anchor blast has none
  (`DamageTypes.BAD_RESPAWN_POINT`), but it goes off while the player's click is being handled, so for that type it is
  whoever `UseBlockCallback` last saw clicking an anchor this tick.
- [ ] **Step 4: Pops** are the change of `Stats.ITEM_USED` for the totem since the start of the match.
- [ ] **Step 5: Check it in game** with a throwaway command block or console: 5 damage by `/damage` with a named
  attacker shows as 5 minus armor, dealt and taken alike; a crystal broken by its own victim shows as self damage; an
  anchor clicked by one player shows as theirs; one totem popped shows as 1.
- [ ] **Step 6: Commit** `Arena: damage and pops for each side`

### Task 5: Fighters

**Files:**
- Create: `src/arena/java/dev/erebus/arena/client/Fighter.java`, `Fighters.java`, `StandStill.java`, `WalkAtThem.java`,
  `FighterRunner.java`, `WalkKeys.java` (pure)
- Modify: `ArenaClient.java`
- Test: `src/test/java/dev/erebus/arena/client/WalkKeysTest.java`

**Interfaces:**
- Consumes: `Payloads`, `HeldViewKeys.translate(int forward, int strafe, float playerYaw, float viewYaw)`.
- Produces: `interface Fighter { void begin(FighterRunner r); void tick(LocalPlayer me, Player foe); }`; stage 3 adds
  its own. `Fighters.byName(String)`: `still`, `walk`.
- Produces: `FighterRunner.module(String name)` and `set(String module, String setting, Object value)`.
- Produces: `static int[] WalkKeys.towards(double dx, double dz, float playerYaw)`: forward and left, each -1, 0 or 1.

- [ ] **Step 1: Write the failing tests**

```java
@Test void facingThemWalksForward() { assertArrayEquals(new int[]{1, 0}, WalkKeys.towards(0, 5, 0f)); }
@Test void facingAwayWalksBackward() { assertArrayEquals(new int[]{-1, 0}, WalkKeys.towards(0, 5, 180f)); }
@Test void facingEastToGoSouthWalksRight() { assertArrayEquals(new int[]{0, -1}, WalkKeys.towards(0, 5, -90f)); }
@Test void onTopOfThemWalksNowhere() { assertArrayEquals(new int[]{0, 0}, WalkKeys.towards(0, 0, 0f)); }
```
- [ ] **Step 2: Implement `WalkKeys`** with `HeldViewKeys.translate(1, 0, playerYaw, yaw to them)`. Run the tests.
  Expected: pass.
- [ ] **Step 3: `FighterRunner`.** On `MatchStart`: close any screen, let go of every movement key, reset the settings
  of every module in `Erebus.modules().all()` and switch it off, grab the mouse, then `begin`. Every client tick:
  `tick`. On `MatchStop`, death or disconnect: keys up, modules off, send `Report`. `module` throws for a name that
  isn't in `all()`. `set` throws when the setting doesn't exist or `get()` isn't the value afterwards, which is what
  happens to an advanced setting while Advanced mode is off. Frames are counted from the start of the match: average,
  and the lowest `Minecraft.getFps()`.
- [ ] **Step 4: `WalkAtThem`** (opponent A of the design). Crystal Aura: `Activation` "Always", `Place obsidian` "When
  needed", the rest at default. Auto Totem and Anti D-Tap on, at default. Every tick it holds the keys from `WalkKeys`,
  sprint while forward is held, and jump while it is on the ground and walked into a block. Keys through
  `InputSim.setKey` and `InputSim.handBack`.
- [ ] **Step 5: Check in game:** three matches `walk` against `still`. Expected: `walk` closes in, places obsidian and
  crystals, and wins; in match 2 and 3 no module of the last match is on before `begin`.
- [ ] **Step 6: Commit** `Arena: fighters, and one that just walks at them`

### Task 6: One command

**Files:**
- Create: `tools/arena/run.sh`, `tools/arena/lagproxy.py`, `tools/arena/options.txt`, `tools/arena/README.md`

**Interfaces:**
- Produces: `tools/arena/run.sh A B [MATCHES]`, with environment `DELAY` (45), `JITTER` (5), `SEED` (1), `LIMIT` (120),
  `TOTEMS` (3), `DIFFICULTY` (hard), `SLOT` (0; one run per slot, so two can go side by side). Everything it writes is
  in `run/arena/SLOT/`; results in `run/arena/SLOT/results-A-B.jsonl`. `run/` is already ignored by git.

- [ ] **Step 1: The proxy.** `docs/superpowers/handoff/rig/lagproxy.py` with a target port as an extra argument:
  `lagproxy.py LISTEN TARGET ONE_WAY_MS JITTER_MS [smooth]`.
- [ ] **Step 2: `options.txt`:** `inactivityFpsLimit:"minimized"`, `pauseOnLostFocus:false`, `enableVsync:false`,
  `maxFps:120`, `renderDistance:4`, `simulationDistance:5`, `autoJump:false`, `tutorialStep:none`,
  `onboardAccessibility:false`, `skipMultiplayerWarning:true`.
- [ ] **Step 3: `run.sh`.** Runs `arenaFiles`; refuses a Java older than 25; ports `25600 + 10 * SLOT` for the server,
  `+1` and `+2` for the proxies; a fresh server folder with `server-ip=127.0.0.1`, `online-mode=false`,
  `spawn-protection=0`, `max-tick-time=-1`, `pause-when-empty-seconds=0`, a flat world; server with 1.5 GB, clients with
  1.5 GB each, each on its own Xvfb display with `--quickPlayMultiplayer`. Waits for the server's `Done (` before the
  clients. `trap` on exit stops exactly the PIDs it noted. Ends with `Summary`. Exit code 1, with the log's path, when
  the server gave up or a client didn't join within 90 seconds.
- [ ] **Step 4: Check stopping.** Start 20 matches, press Ctrl+C in the third. Expected: finished matches are in the
  results file, no `java`, `Xvfb` or `lagproxy.py` of this run is left, and others are untouched.
- [ ] **Step 5: Check a crash.** Kill the client `Second` in a match. Expected: the match is void, the run ends with
  code 1 and names the client's log.
- [ ] **Step 6: README:** what it is, the command, what each number means, that starting the server means accepting
  Minecraft's EULA, and that results only compare runs with the same settings and similar fps.
- [ ] **Step 7: Commit** `Arena: one command to play and count matches`

### Task 7: Is it fair?

**Files:**
- Modify: `tools/arena/README.md`, `docs/superpowers/specs/2026-12-31-crystal-bot-design.md` (results under stage 1)

- [ ] **Step 1: Obvious winner.** `run.sh walk still 8`. Expected: `walk` wins all 8. If not, fix that first.
- [ ] **Step 2: Pilot.** `run.sh walk walk 20`. Write down median length, draws, fps on both clients, ping on both and
  the server's tick time. If more than 10% are draws by time, try fewer totems, then a longer limit. Both clients must
  be within 10% of each other in average fps, and the tick time under 50 ms.
- [ ] **Step 3: Two at once.** The same pilot in `SLOT=0` and `SLOT=1` together. Side by side is allowed only if average
  fps stays within 10% of the pilot's. Write down the answer either way.
- [ ] **Step 4: The gate.** 200 matches `walk` against `walk`. **Passed when** 50% lies inside all three intervals:
  A's share, the first client's share, the west side's share. With three intervals, a fair arena still misses one about
  one time in seven, so a miss gets one more run of 200 with another seed. Missing the same one twice is a real bias:
  find the cause, don't widen the interval.
- [ ] **Step 5: Write the numbers** into the design under stage 1: matches, shares with intervals, length, fps, and how
  long 200 matches took. That last number decides how the later stages can be tested.
- [ ] **Step 6: Commit** `Arena: checked that it is fair`, push, and check that the GitHub build is green.

## After this

Stage 2 (the snapshot and "their best blast on us") gets its own plan, written with the numbers from task 7.
