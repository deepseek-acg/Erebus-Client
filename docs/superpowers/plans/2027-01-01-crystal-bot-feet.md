# Crystal Bot Stage 3: Feet Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or
> superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** a fighter that chooses its own footwork while the modules aim and attack, and 200 matches that say whether
footwork alone beats walking straight at the opponent.

**Architecture:** every tick `Steps` walks the player 10 ticks ahead for each of the 18 ways to hold the keys.
`Footwork` gives each a score in half hearts: who gets to hit first, and what stands ready to blow up there. `Feet`
holds the keys of the best one and lets go the moment anybody else touches them. The rules are pure and tested without
the game; the arena decides whether they are any good.

**Tech Stack:** Java 25, Fabric (Minecraft 26.4, Mojang names), JUnit 5.10.2, Mixin, the arena of stage 1.

**Spec:** `docs/superpowers/specs/2026-12-31-crystal-bot-design.md` (sections "Feet (new)", "Stages" and "Risks")

## Global Constraints

- Only the arena uses the Feet in this stage. No menu entry, no key, no setting. Players notice nothing.
- Real input only: movement keys, sprint and jump. The Feet never turn the camera, click or change the hotbar.
- No existing module behaves differently.
- The terrain is always read, never assumed flat.
- Nothing of the arena ends up in `build/libs/erebus-*.jar`.
- Damage is in half hearts everywhere, as in the rest of the code.
- No code from Meteor or from cracked clients. No locked modules.
- Lines up to 120 characters, classes get Javadoc, comments say why.
- One arena at a time on four cores.

## What we know before we start

Five simple ideas were tried against `walk`, 24 matches each, then deleted (2027-01-01):

| Idea | Won | 95% range | Dealt / taken per match |
| --- | --- | --- | --- |
| Keep 2.2 to 2.8 blocks away | 54.2% | 35.1% to 72.1% | 46.2 / 52.5 |
| Step in and out between hits | 41.7% | 24.5% to 61.2% | 40.8 / 54.5 |
| Stand where our best blast beats theirs by most | 37.5% | 21.2% to 57.3% | 39.8 / 53.9 |
| Jump at them | 33.3% | 18.0% to 53.3% | 44.9 / 55.3 |
| Circle around them | 26.1% | 12.5% to 46.5% | 26.7 / 54.6 |

**None beat walking, and 24 matches are too few to rank them.** What they and the stage 2 matches suggest:

- **The worst possible blast says little about where to stand.** Within 3.5 blocks it is 17 to 20 half hearts nearly
  everywhere, for both. What already stands there and only needs one click is a different matter.
- **The sword decides more than the crystals:** about 31 of the 54 half hearts a side loses per match. It also sets up
  the crystals, because only someone in the air takes much from one.
- **A sprinting hit throws them about 1.15 blocks up, a plain one about 0.36.** Sprinting needs the forward key, so
  every idea that walked sideways or backwards gave that away. That is my best guess why they lost, not a proven one.
- Damage dealt minus damage taken swings by about 22 half hearts from match to match.

## Decided here (my calls)

- **The score is about hits, not about the best blast.** That changes the design, which wanted to score by "trade". The
  trials say that would be blind.
- **Three parts that can be switched off one by one:** *timing* (be in reach when our sword is charged and theirs isn't,
  with a sprint), *dodge* (leave what stands ready to blow up) and *distance*. Three fighters use them in different
  mixes, so the matches say which part helps.
- **No lock that modules have to take.** The design asked for one. Instead the Feet see every press of a walking key
  that isn't their own, by a module or by the player, and keep off for 6 ticks. Nothing has to change in any module.
- **"You always win" is only half built here:** your keys take over, as above. Mouse, clicks and the on/off key come
  with the Brain, when there is something to switch on.
- **Cover, and pearls into our own crater, stay out.** Both need more than feet.
- **The gate, made exact:** at least 60% of 200 matches against `walk`, and 50% outside the 95% range. A fighter that
  really wins 60% passes only about half the time, one that wins 65% about 9 times in 10.
- **If it's missed, we don't tune until it passes.** The result goes into the design, the best fighter becomes the feet
  for later stages if it isn't worse than `walk`, and the owner decides how to go on.

## Review Focus

1. A module or the player takes a walking key in the middle of a step: the Feet let go at once, and no key stays down
   afterwards. (Task 4)
2. The inventory opens for a totem: the keys go up, and that doesn't count as somebody else taking them. (Task 4)
3. We stand in a crater with walls a block high: it jumps out instead of pushing against the wall. (Task 2)
4. The opponent is out of sight, dead or respawning: all keys go up, nothing crashes. (Task 4)
5. Two ways score nearly the same: it doesn't switch between them every tick. (Task 3)

---

### Task 1: What stands ready, and how charged both swords are

**Files:**
- Modify: `src/main/java/dev/erebus/client/module/combat/crystal/ThreatSearch.java`, `Threats.java`;
  `src/main/java/dev/erebus/client/bot/Picture.java`, `PictureTaker.java`
- Create: `src/main/java/dev/erebus/client/bot/Swings.java` (pure)
- Test: `ThreatSearchTest.java`, `src/test/java/dev/erebus/client/bot/SwingsTest.java`

**Interfaces:**
- Produces: `ThreatSearch.ready(World world, Vec3 eye, Vec3 feet, AABB box, Protection p, int rayBudget) → float`: the
  most a single click could do there, 0 for nothing. It looks at standing crystals and charged anchors only, so it is
  cheap enough to ask for several places.
- Changes: `Threats.now` is no longer null when something stands ready and only the budget ran out. It is then the worst
  it could still be.
- Produces: `Swings` with `void tick(int tick, boolean swinging, int swingTime)` and
  `float charge(int tick, double attackSpeed)`, 0 to 1, and 1 when no swing was seen.
- Produces: `float charge` as the last component of both `Picture.Me` and `Picture.Them`.

- [ ] **Step 1: Write the failing tests.** In `ThreatSearchTest`, with its hand-built world:

```java
@Test void outOfBudgetStillNamesWhatStandsReady() {
    crystals.add(new Vec3(2.5, 1, 0.5));
    Threats t = ThreatSearch.search(world, EYE, FEET, BOX, FULL, 0);
    assertEquals(Kind.STANDING, t.now().kind());
    assertTrue(t.now().damage() >= 16.42f);
}
@Test void readyLeavesOutWhatStillHasToBePlaced() {
    obsidian.add(new BlockPos(2, 0, 0));
    assertEquals(0, ThreatSearch.ready(world, EYE, FEET, BOX, FULL, 900));
    crystals.add(new Vec3(2.5, 1, 0.5));
    assertEquals(16.42f, ThreatSearch.ready(world, EYE, FEET, BOX, FULL, 900), 0.01f);
}
```

  `world`, `crystals`, `obsidian`, `FEET` and `FULL` are there already. `EYE` and `BOX` are what the class passes to
  `search` today, given a name. In `SwingsTest`, with an attack speed of 1.6 (12.5 ticks):
  `aSwingEmptiesIt` (0 on its tick), `halfwayAfterSixTicks` (0.48), `fullAfterThirteen` (1), `neverSeenIsFull`,
  `aSecondSwingDuringTheFirstAnimationCounts` (`swingTime` falls back while `swinging` stays true).
- [ ] **Step 2: Run** `./gradlew test --tests '*ThreatSearchTest' --tests '*SwingsTest'`. Expected: does not compile.
- [ ] **Step 3: Implement.** `PictureTaker` feeds `Swings` from the opponent's `swinging` and `swingTime` and uses their
  attack speed attribute. Ours is `getAttackStrengthScale(0)`.
- [ ] **Step 4: Run** `./gradlew test`. Expected: pass.
- [ ] **Step 5: Commit** `The bot's picture: what stands ready and who can hit`

### Task 2: Where each way to hold the keys leads

**Files:**
- Create: `src/main/java/dev/erebus/client/bot/Steps.java` (pure),
  `src/main/java/dev/erebus/client/module/combat/pearl/SelfBlocks.java`
- Modify: `AutoPearlCatch.java` (uses `SelfBlocks`)
- Test: `src/test/java/dev/erebus/client/bot/StepsTest.java`

**Interfaces:**
- Consumes: `SelfMotion.step(State, Input, Collide)`.
- Produces: `SelfBlocks.of(LocalPlayer) → SelfMotion.Collide`, moved out of `AutoPearlCatch.selfBlocks()` unchanged.
- Produces: `record Step(int forward, int left, boolean jump, boolean sprint, List<Vec3> path)`: the feet after each of
  the next `Steps.TICKS = 10` ticks. `sprint` is true exactly when `forward` is 1.
- Produces: `Steps.all(SelfMotion.State now, Steps.Body body, SelfMotion.Collide blocks) → List<Step>`, always 18:
  eight directions and standing still, each with and without a jump.
- Produces: `record Steps.Body(float yaw, double walkSpeed, double friction, double jumpPower, double gravity,
  boolean canSprint)`. `walkSpeed` is without the sprint's 1.3.

- [ ] **Step 1: Write the failing tests** at yaw 0 (forward is +z), `Body(0, 0.1, 0.6, 0.42, 0.08, true)`, from rest at
  (0, 1, 0) on a flat floor made of a hand-written `Collide`:

```java
@Test void forwardSprintsAndBackwardsWalks() {
    assertEquals(2.470, end(1, 0, false).z, 0.005);
    assertEquals(-1.900, end(-1, 0, false).z, 0.005);
}
@Test void aWallABlockHighNeedsAJump() {
    wallAt(1.0); // one block high, from z 1 on
    assertTrue(end(1, 0, false).z < 0.71);
    assertTrue(end(1, 0, true).z > 1.0 && end(1, 0, true).y >= 2);
}
```

  Also: `thereAreEighteenAndNoTwoAlike`; `tooHungryToSprint` (`canSprint` false makes forward 1.900);
  `inTheAirKeysDoLittle` (from y 6, forward and back end less than 2.5 blocks apart, against 4.4 on the ground); `offAnEdgeItFalls`.
- [ ] **Step 2: Run them.** Expected: does not compile.
- [ ] **Step 3: Implement.** A jump key stays down for the whole step, as a held key would. If the numbers in the first
  test don't come out, `SelfMotion` is right and was checked against the game: look for the mistake in `Steps`.
- [ ] **Step 4: Run** `./gradlew test`. Expected: pass, Pearl Catch's tests too.
- [ ] **Step 5: Commit** `The bot's steps: where each way to hold the keys leads`

### Task 3: Which step is best

**Files:**
- Create: `src/main/java/dev/erebus/client/bot/Footwork.java` (pure)
- Test: `src/test/java/dev/erebus/client/bot/FootworkTest.java`

**Interfaces:**
- Consumes: `Step`.
- Produces: `record Footwork.Scene(Vec3 foeFeet, Vec3 foeVelocity, float myCharge, float foeCharge, double distance,
  ToDoubleFunction<Vec3> ready, Predicate<Vec3> bad)`. `distance` is the one we want. `ready` is the damage waiting at a
  place, `bad` is lava, fire, cobweb or a fall of more than 3 blocks.
- Produces: `record Footwork.Weights(double sprintHit, double plainHit, double ready, double distance, double stay)` and
  `ALL = (8, 4, 1, 1, 0.5)`, `TIMING = (8, 4, 0, 1, 0.5)`, `DODGE = (0, 0, 1, 1, 0.5)`.
- Produces: `static Choice choose(List<Step> steps, @Nullable Step last, Scene scene, Weights w)` with
  `record Choice(Step step, double score, double ours, double theirs, double ready, double off)`, the parts being for
  the log.

The score, in half hearts, higher is better:

1. `ours`: the first tick i (1 to 10) on which our sword is at least 90% charged and our eye is within 3.0 blocks of
   their body. Worth `sprintHit` with a sprint, else `plainHit`, times (1 - i / 20).
2. `theirs`: the same from their side, always as a sprinting hit, and subtracted. Their body moves on with
   `foeVelocity`.
3. `ready`: what is waiting at the place after 4 ticks, subtracted.
4. `off`: how far the last place is from the wanted distance, flat, subtracted.
5. `stay` is added for the step with the same keys as `last`.
6. A `bad` place anywhere on the path costs 100.

Both swords charge fully in 12.5 ticks. Eye height is 1.62, a body 0.6 wide and 1.8 high.

- [ ] **Step 1: Write the failing tests**, each with hand-made paths and checking the chosen step:
  - `chargedItGoesInWithASprint`: they are 3.6 blocks away, our charge 1, theirs 0: forward.
  - `emptyItStaysOutOfTheirReach`: 3.4 away, our charge 0, theirs 1, wanted 3.2: not forward.
  - `aSprintBeatsAnEquallyEarlyPlainHit`.
  - `itLeavesACrystalThatStandsReady`: 15 half hearts wait within 2 blocks of where it stands.
  - `withoutDodgeItDoesNot`: the same with `TIMING`.
  - `lavaIsNeverWorthAHit`.
  - `nearlyEqualKeepsGoing`: two steps 0.3 apart, `last` is the worse one: it stays with `last`.
  - `clearlyBetterSwitches`: the same, 2 apart.
- [ ] **Step 2: Run them.** Expected: does not compile.
- [ ] **Step 3: Implement.** Ask `ready` only for the six steps that are best without it, so a tick asks for at most six
  places.
- [ ] **Step 4: Run** `./gradlew test`. Expected: pass.
- [ ] **Step 5: Commit** `The bot's footwork: which step is best`

### Task 4: Holding the keys

**Files:**
- Create: `src/main/java/dev/erebus/client/bot/Feet.java`, `WalkTurn.java` (pure),
  `src/main/java/dev/erebus/client/mixin/KeyMappingMixin.java`
- Modify: `src/main/resources/erebus.mixins.json`, `ThreatWorld.java` only if a place other than the victim's own
  needs it
- Test: `src/test/java/dev/erebus/client/bot/WalkTurnTest.java`

**Interfaces:**
- Consumes: `Steps`, `Footwork`, `Picture`, `ThreatSearch.ready`, `InputSim.setKey`, `InputSim.handBack`.
- Produces: `WalkTurn` with `void pressed(int tick, boolean ours, boolean screenOpen)` and `boolean ours(int tick)`,
  `KEEP_OFF = 6`.
- Produces: `Feet(Footwork.Weights weights, double distance)` with `void tick(Picture picture, @Nullable Player foe)`,
  `void release()` and `@Nullable Footwork.Choice last()`.

- [ ] **Step 1: Write the failing tests** for `WalkTurn`: `oursAtFirst`; `aForeignPressKeepsUsOffForSixTicks` (off on
  ticks 10 to 15, back on 16); `anotherPressStartsOver`; `ourOwnPressDoesNot`; `aScreenLettingGoOfEverythingDoesNot`.
- [ ] **Step 2: Implement `WalkTurn`.** Run the tests. Expected: pass.
- [ ] **Step 3: `KeyMappingMixin`.** `@Inject` at the head of `setDown`, for the six walking keys only (forward, back,
  left, right, jump, sprint). `Feet` marks its own presses around `InputSim.setKey`. With no `Feet` at work it returns
  at once.
- [ ] **Step 4: `Feet`.** Once per client tick, before the game reads the keys. Their feet are the picture's plus
  `velocity` times our ping in ticks. `ready` asks `ThreatSearch.ready` from their eye, with our body moved there and
  a budget of 100 lines. Not our turn, a screen, no opponent or a dead one: hand back every key it holds, once.
- [ ] **Step 5: Run** `./gradlew test`. Expected: pass.
- [ ] **Step 6: Commit** `The bot's feet: holding the keys, and letting go of them`

### Task 5: The fighters, and a number for damage

**Files:**
- Create: `src/arena/java/dev/erebus/arena/client/OwnFeet.java`
- Modify: `Fighters.java` (`feet`, `feet-timing`, `feet-dodge`), `WalkAtThem.java` (its modules usable by both),
  `Foresight.java` (hands out the picture it takes), `FighterRunner.java`, `Summary.java`, `tools/arena/README.md`
- Test: `src/test/java/dev/erebus/arena/SummaryTest.java`

**Interfaces:**
- Consumes: `Feet`, `Footwork.Weights.ALL`, `TIMING`, `DODGE`.
- Produces: fighters with exactly the modules and settings of `walk`, and a wanted distance of 2.5 blocks.
- Produces: a line in the summary: `Dealt minus taken, A: +3.1 a match (-0.4 to +6.6)`, the mean and its 95% range
  (1.96 standard errors).

- [ ] **Step 1: Write the failing test** `damageDifferenceComesWithARange`: dealt minus taken of 10, 0, -4 and 6 gives
  `+3.0 a match (-3.1 to +9.1)`.
- [ ] **Step 2: Run it.** Expected: fails, no such line. **Step 3: Implement.** Expected: pass.
- [ ] **Step 4: `OwnFeet`.** With `-Darena.debug=true` it writes its choice with all parts once a second. At the end of
  a match it writes one line: share of ticks walking forward, in their reach, kept off by others, and how often it
  changed direction per second.
- [ ] **Step 5: Check in game:** `DEBUG=true LIMIT=40 tools/arena/run.sh feet walk 4`. Expected: it moves, hits and
  crystals land on both sides, no exception, it gets out of craters, it changes direction less than 4 times a second,
  and no key is down after a match.
- [ ] **Step 6: Check the cost** in the same log: the Feet at most 1 ms a tick on average, and fps within 5% of `walk`.
  The worst tick is written down too, as in stage 2.
- [ ] **Step 7: README:** the three fighters and the new line. **Commit** `Arena: fighters with feet of their own`

### Task 6: Which part helps, and the gate

**Files:**
- Modify: `docs/superpowers/specs/2026-12-31-crystal-bot-design.md` (results under "Stages"), `tools/arena/README.md`

- [ ] **Step 1: 40 matches each** of `feet`, `feet-timing` and `feet-dodge` against `walk`, seed 301, one after the
  other in the background (about 50 minutes in all). This only picks one: 40 matches can't prove anything.
- [ ] **Step 2: Look before going on.** If all three are under 45%, read the logs of five lost matches and name what
  went wrong. One round of fixing a clear mistake is allowed, then Step 1 once more. Weights may change in that round.
- [ ] **Step 3: The gate.** The one with the best damage difference plays 200 matches against `walk` with a new seed,
  401 (about 85 minutes). The 40 from before don't count, because they picked it.

| Question | Gate |
| --- | --- |
| Does it beat walking? | at least 60%, and 50% outside the 95% range |
| Does it blow itself up more? | self damage per match no more than 10% above `walk`'s |
| Does it dither? | fewer than 4 changes of direction a second |
| What does it cost? | at most 1 ms a tick on average |

- [ ] **Step 4: 60 matches against `anchor`** (about 25 minutes), for the record. Not a gate: it shows whether dodging
  helps against somebody who uses anchors.
- [ ] **Step 5: All tests, the jar has no arena files, lines within 120.** Expected: `BUILD SUCCESSFUL`, `0`, nothing
  listed.
- [ ] **Step 6: Write the results down,** a miss as plainly as a pass, **and commit** `Crystal bot: the feet, measured`

## After this stage

Passed: stage 4, eating and pearls away, gets its own plan. Missed: the owner decides between going on with the
best feet we have, because the Brain may matter more, and stopping here.
