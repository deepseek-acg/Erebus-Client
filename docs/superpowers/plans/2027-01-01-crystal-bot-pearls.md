# Crystal Bot Stage 4: Pearls and Eating Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or
> superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** a fighter that throws pearls to spots it chose, close up, and 200 matches that say whether that beats
walking. Then a pearl away, and golden apples eaten by the bot itself.

**Architecture:** `PearlAim` finds the view that lands a pearl on a wanted spot. `PearlMoves` lists the throws worth
thinking about, and decides if one beats staying. `Toss` throws it with real input. The first two are pure and tested
without the game; the arena decides whether they are any good.

**Tech Stack:** Java 25, Fabric (Minecraft 26.4, Mojang names), JUnit 5.10.2, the arena of stage 1.

**Spec:** `docs/superpowers/specs/2026-12-31-crystal-bot-design.md` ("Close up, pearls are the way to move", "Orders",
"Stages", "Risks")

## Global Constraints

- Only the arena uses what this stage builds. Players get nothing new: no module, no setting, no release note.
- Real input only: camera, hotbar keys, use key. No crafted packets, no silent rotations.
- No existing module behaves differently.
- The terrain is always read, never assumed flat.
- Nothing of the arena ends up in `build/libs/erebus-*.jar`.
- Damage is in half hearts everywhere.
- No code from Meteor or from cracked clients. No locked modules.
- Lines up to 120 characters, classes get Javadoc, comments say why.
- One arena at a time on four cores.

## What we know before we start

Simple pearl ideas on top of `walk`, 24 matches each against `walk`, seed 601 (2027-01-01):

| Idea | Won | Health lost by `walk` minus by us, per match | Pearls a match |
| --- | --- | --- | --- |
| Before their hit lands, only while our sword recharges | 9 | -1.4 (-11.0 to +8.1) | 8.4 |
| To them when they are out of reach | 9 | -4.7 (-12.1 to +2.8) | 1.5 |
| Straight down when knocked up | 8 | -4.6 (-10.9 to +1.7) | 7.4 |
| To them, and away to eat | 6 | -12.9 (-22.3 to -3.5) | 9.8 |
| Past them, to their other side | 4 | -11.7 (-17.5 to -5.9) | 3.5 |
| Away at 10 health, then eat | 3 | -24.4 (-31.3 to -17.4) | 8.4 |
| Before their hit lands, whenever it is due | 1 of 26 | -25.1 (-30.1 to -20.2) | 13.0 |

**No pearl has beaten plain walking yet.** What the trials and the game's code say about why:

- **A pearl in the hand costs the sword.** Changing the item empties the attack charge, so a throw and back is a full
  recharge, 12.5 ticks. Throwing only while the sword recharges anyway took the same idea from 1 win in 26 to 9 in 24.
  That is the biggest effect seen so far.
- **The "straight down" trial never got back down.** A pearl puts you where it *began* its last tick. From 1.15 blocks
  up straight down is 1.16 up again. A throw at 60 degrees comes out 0.01 up, 1.5 blocks to the side, one tick later.
  So that idea hasn't really been tried.
- **Landing stops the fall on 26.4** but keeps your speed on 1.21.11. A later version for 1.21.11 has to be measured
  again, and Auto Pearl still counts on the old behaviour (see "Not in this plan").
- **Landing costs about 3.4 half hearts** without Feather Falling (1 with Feather Falling IV, as measured later), or
  nothing when a hit of 5 or more before armor landed in
  the last 10 ticks. In that case it doesn't start new hurt time either.
- **From decision to landing** takes about 3 ticks of turning, the ping, and a flight of 2 ticks (feet), 3 (3 blocks),
  4 (4 blocks) or 7 (8 blocks).
- **`walk` is the easiest opponent for a pearl to lose to.** It always comes straight back, so being elsewhere is worth
  little against it, and it never pearls after you.

My honest guess: even with `walk` is likely, 60% is not.

## Decided here (my calls)

- **Close pearls first, with the gate right after.** If they miss it, nothing after Task 6 starts without the owner.
- **Never with a charged sword.** Every throw waits until our charge is below 0.35, whatever it is for. *Changed while
  building: a pearl to get close and one away may go with a charged sword, as out of reach there is nothing to hit and
  leaving doesn't wait for the sword.*
- **Three reasons to throw, each can be switched off:** *down* (they knocked us up), *shield* (their charged hit would
  land within our hurt time) and *close* (they are out of reach). Four fighters use them in different mixes.
- **A landing spot is rated by what stands ready there**, as the owner asked: what one click could do in the 10 ticks
  after.
- **"Past them" is dropped.** It lost clearly, and nothing above explains that away.
- **The gate is the one of stage 3:** at least 60% of 200 against `walk`, and 50% outside the 95% range.
- **One line per pearl in the log:** why, what it cost, what we took and dealt in the 20 ticks after. Win rates alone
  don't say which reason was bad.
- **Eating belongs to the bot and is no module.** The owner decided that on 2027-01-02, after the gate was missed, and
  asked for the rest to be built: a module that eats golden apples would mostly be clutter.

## Review Focus

1. Auto Totem or Anti D-Tap needs the hands in the middle of a throw: the throw ends and the hotbar is left to them.
   (Task 4)
2. A wall, a block placed meanwhile or lava at the spot: no throw, or the throw is dropped. (Tasks 1 and 2)
3. The last pearl, or none, or one on cooldown: it fights on as `walk` and never stands there holding nothing. (Task 4)
4. The view never gets there because something else turns the camera: it gives up after 9 ticks and doesn't try again
   at once. (Task 4)
5. The player switches slots or attacks while eating: eating stops at once and their choice stands. (Task 8)

---

### Task 1: The throw that lands on a spot

**Files:**
- Create: `src/main/java/dev/erebus/client/module/combat/pearl/PearlAim.java` (pure)
- Test: `src/test/java/dev/erebus/client/module/combat/pearl/PearlAimTest.java`

**Interfaces:**
- Consumes: `PearlPhysics.launch`, `PearlPhysics.fly`, `PearlPhysics.World`.
- Produces: `record PearlAim.Thrower(Vec3 eye, Vec3 known, boolean onGround)`; `known` is the last movement.
- Produces: `record PearlAim.Throw(float yaw, float pitch, Vec3 lands, int ticks)`; `lands` is where you come out.
- Produces: `static @Nullable Throw PearlAim.to(Thrower from, Vec3 spot, PearlPhysics.World world, int maxTicks)`: the
  quickest throw that comes out within `MISS = 0.8` flat blocks of the spot and at most 0.3 above it, and of those the
  nearest; null for none. A flight covers up to 1.5 blocks a tick, so a closer fit can't be asked for.
- Produces: `static @Nullable Throw PearlAim.down(Thrower from, double floor, PearlPhysics.World world)`: at most 4
  ticks, comes out at most 0.3 above the floor; of those the one that lands soonest, then nearest.

- [ ] **Step 1: Write the failing tests,** on a flat floor at y 0, eye at feet + 1.62:

```java
@Test void straightDownFromTheGround() {
    Throw t = PearlAim.to(standing(0), Vec3.ZERO, FLAT, 80);
    assertEquals(90, t.pitch(), 1);
    assertEquals(2, t.ticks());
}
@Test void reachesASpot() {
    for (int away : new int[]{3, 4, 6, 8, 12, 20}) {
        Throw t = PearlAim.to(standing(0), new Vec3(0, 0, away), FLAT, 80);
        assertEquals(away, t.lands().z, PearlAim.MISS, away + " blocks");
    }
}
@Test void knockedUpStraightDownIsNoWayDown() {
    Throw t = PearlAim.down(standing(1.15), 0, FLAT);
    assertTrue(t.lands().y <= 0.3, "came out " + t.lands().y + " up"); // straight down: 1.16
    assertEquals(3, t.ticks());
}
@Test void ownSpeedIsCountedIn() {
    Vec3 sprint = new Vec3(0, 0, 0.28);
    Throw t = PearlAim.to(new Thrower(EYE, sprint, true), new Vec3(0, 0, 6), FLAT, 80);
    assertEquals(6, t.lands().z, PearlAim.MISS);
}
@Test void aWallInTheWayIsNoThrow() {
    assertNull(PearlAim.to(standing(0), new Vec3(0, 0, 8), wallAt(4, 10), 20));
}
```

- [ ] **Step 2: Run** `./gradlew test --tests '*PearlAimTest'`. Expected: does not compile.
- [ ] **Step 3: Implement.** Pitch from 90 to -35 in steps of 1 degree, then the best one again in steps of 0.25. The
  yaw is turned against the thrower's own movement: aim, fly, add the miss to the target, twice.
- [ ] **Step 4: Run** the same. Expected: pass. **Step 5: Commit** `Pearls: the throw that lands on a spot`

### Task 2: Whether a landing is safe, for everybody

**Files:**
- Create: `src/main/java/dev/erebus/client/module/combat/pearl/LandingSpot.java`
- Modify: `PearlPlanner.java` (its `spot` and `hazard` move here)
- Test: the existing pearl tests; `src/test/java/dev/erebus/client/module/combat/pearl/LandingSpotTest.java`

**Interfaces:**
- Produces: `record LandingSpot(Vec3 at, double floor, @Nullable String why)`; `why` is what is wrong with it.
- Produces: `static LandingSpot LandingSpot.of(LocalPlayer player, Vec3 tele)`.
- Produces: `static @Nullable String LandingSpot.hazard(Iterable<BlockState> around, Iterable<BlockState> below)`.

- [ ] **Step 1: Write the failing tests:** `lavaIsNamed`, `aCobwebIsNamed`, `magmaOnlyCountsBelow`, `stoneIsFine`.
- [ ] **Step 2: Run them.** Expected: does not compile. **Step 3: Move the code,** nothing else changes. The crystal
  check stays in `PearlPlanner`, as it belongs to Auto Pearl's setting.
- [ ] **Step 4: Run** `./gradlew test`. Expected: pass. **Step 5: Commit** `Pearls: one place that knows a bad landing`

### Task 3: Whether to throw, and where

**Files:**
- Create: `src/main/java/dev/erebus/client/bot/PearlMoves.java` (pure)
- Test: `src/test/java/dev/erebus/client/bot/PearlMovesTest.java`

**Interfaces:**
- Consumes: `Picture` (`charge`, `velocity`, `onGround`), `PearlAim.Throw`.
- Produces: `enum Why { DOWN, SHIELD, CLOSE }`.
- Produces: `record Scene(float myCharge, float foeCharge, Vec3 me, Vec3 velocity, boolean onGround, double floor,
  float health, Vec3 foe, int lead, int hurtLeft, int cooldown)`; `lead` is turning plus ping in ticks, `hurtLeft` the
  ticks left of our hurt time.
- Produces: `interface Ask { @Nullable Throw to(Vec3 spot); @Nullable Throw down(); float ready(Vec3 feet); }`; `ready`
  is `ThreatSearch.ready` there, `to` and `down` are null for an unsafe landing.
- Produces: `record Weights(boolean down, boolean shield, boolean close)` and `record Move(Why why, Throw toss)`.
- Produces: `static @Nullable Move PearlMoves.choose(Scene s, Ask ask, Weights w)`.

The rules, in this order:

1. Never when `cooldown > 0`, when `myCharge >= 0.35` (changed since: not for `CLOSE` and `AWAY`, see "Decided here"),
   or when health after the landing (`COST = 3.4`, or 0 when it lands within `hurtLeft`) would be 6 or less.
2. `DOWN`: in the air, more than 0.5 above the floor, and the throw lands at least 3 ticks before the fall would.
3. `SHIELD`: they are within 3.6 blocks, no hurt time is left when it lands, and their charge reaches 0.9 (12.5 ticks
   for all of it) after the landing and within 8 ticks of it. The spot is our own feet, or one of four spots 1.5 blocks
   away, whichever has the least `ready`.
4. `CLOSE`: they are 4.5 to 40 blocks away. The spot is 2.5 blocks in front of them, where they will be by the landing.
5. A spot where `ready` is more than 4 above that of staying is never taken.

- [ ] **Step 1: Write the failing tests,** each from a `Scene` where exactly one thing is changed:
  `aChargedSwordKeepsItInHand` (0.34 throws, 0.35 doesn't), `knockedUpComesDown` (1.15 up, rising at 0.2),
  `nearlyDownWaits` (0.4 up), `theirHitLandsIntoHurtTime`, `noShieldWhileHurtTimeStillRuns`,
  `theirHitBeforeTheLandingIsTooLate`, `outOfReachGoesToThem` (9 blocks), `besideAnArmedCrystalIsNoSpot` (`ready` 9
  there, 0 here), `lowHealthStays` (9.3 health: no throw, 9.5: throw), `aFreeLandingIsAllowedAtLowHealth` (`hurtLeft`
  9), `switchedOffReasonsDontThrow`.
- [ ] **Step 2: Run** `./gradlew test --tests '*PearlMovesTest'`. Expected: does not compile.
- [ ] **Step 3: Implement.** The fall without a pearl is stepped with gravity 0.08 and drag 0.98.
- [ ] **Step 4: Run** the same. Expected: pass. **Step 5: Commit** `The bot's pearls: when, why and where`

### Task 4: Throwing it

**Files:**
- Create: `src/main/java/dev/erebus/client/bot/TossTurn.java` (pure), `src/main/java/dev/erebus/client/bot/Toss.java`
- Test: `src/test/java/dev/erebus/client/bot/TossTurnTest.java`

**Interfaces:**
- Consumes: `PearlAim.Throw`, `InputLock`, `InputSim.selectSlot` / `use`, `MouseSim.aim`.
- Produces: `TossTurn` with `Act next(boolean pearlInHand, double yawOff, double pitchOff, float pitch, boolean mine,
  boolean screenOpen)` and `enum Act { WAIT, THROW, GIVE_UP }`.
- Produces: `Toss` with `boolean start(Throw t)`, `boolean tick(Throw latest)` (true on the tick it throws), `boolean
  busy()` and `void drop()`.

- [ ] **Step 1: Write the failing tests:** `throwsWhenOnIt` (pearl in hand, yaw off 4.9, pitch off 3.9),
  `waitsForTheHand`, `waitsForTheView`, `straightDownAnyYawWill` (pitch above 78, yaw off 120),
  `givesUpAfterNineTicks`, `lostHandsGiveUp` (`mine` false), `aScreenGivesUp`, `restsFiveTicksAfterGivingUp`.
- [ ] **Step 2: Run** `./gradlew test --tests '*TossTurnTest'`. Expected: does not compile.
- [ ] **Step 3: Implement `TossTurn`.** Expected: pass.
- [ ] **Step 4: Implement `Toss`.** `start` returns false without a pearl in the hotbar, on cooldown, while using an
  item, and while Auto Totem or Anti D-Tap holds the hands. The throw is worked out again every tick, because both
  move. After the throw the sword's slot comes back. With the hands lost it lets go of everything and leaves the slot
  alone.
- [ ] **Step 5: Run** `./gradlew test`. Expected: pass. **Step 6: Commit** `The bot's pearls: throwing one`

### Task 5: The fighters, and a line for every pearl

**Files:**
- Create: `src/arena/java/dev/erebus/arena/client/PearlFighter.java`,
  `src/arena/java/dev/erebus/arena/PearlSummary.java`
- Modify: `Fighters.java` (`pearl`, `pearl-down`, `pearl-shield`, `pearl-close`), `FighterRunner.java`,
  `tools/arena/README.md`
- Test: `src/test/java/dev/erebus/arena/PearlSummaryTest.java`

**Interfaces:**
- Consumes: `PearlMoves.choose`, `Toss`, `Picture`, `WalkAtThem`.
- Produces: fighters with exactly the modules, settings and feet of `walk`, which throw when `PearlMoves` says so.
- Produces: `record PearlSummary.Row(String why, int ticks, double missed, float cost, float taken, float dealt)`, one
  line a pearl in `pearls.jsonl`; `taken` and `dealt` count the 20 ticks after the landing, `missed` is the blocks
  between the planned and the real landing.
- Produces: in the summary, for each reason: `shield: 8.2 a match, cost 2.9, then dealt 4.1 and took 2.2`.

- [ ] **Step 1: Write the failing test** `oneLineAReason`: two `shield` rows and one `down` row over two matches give
  `shield: 1.0 a match` and `down: 0.5 a match` with the means of the rest.
- [ ] **Step 2: Run it.** Expected: does not compile. **Step 3: Implement.** Expected: pass.
- [ ] **Step 4: Check in game:** `DEBUG=true LIMIT=40 tools/arena/run.sh pearl walk 4`. Expected: pearls are thrown for
  all three reasons, 9 of 10 land within 1 block of the plan, no exception, and the sword is back in the hand after
  each.
- [ ] **Step 5: Check the cost** in the same log: choosing takes at most 1 ms a tick on average.
- [ ] **Step 6: README:** the four fighters and the new lines. **Commit** `Arena: fighters that pearl`

### Task 6: Which reason helps, and the gate

**Files:**
- Modify: `docs/superpowers/specs/2026-12-31-crystal-bot-design.md` (results under "Stages"), `tools/arena/README.md`

- [ ] **Step 1: 40 matches each** of the four against `walk`, seed 801, one after the other in the background. This
  only picks one.
- [ ] **Step 2: Look before going on.** One round of fixing a clear mistake is allowed, with the lines per pearl as the
  guide, then Step 1 once more with seed 802. **If the best is still under 50%, stop here:** no gate, straight to Step
  5.
- [ ] **Step 3: The gate.** The one with the best health difference plays 200 matches against `walk`, seed 901.

| Question | Gate |
| --- | --- |
| Does it beat walking? | at least 60%, and 50% outside the 95% range |
| Does it blow itself up more? | self damage per match no more than 10% above `walk`'s |
| Does it land where it wanted? | 9 of 10 within 1 block, none in lava, fire or a cobweb |
| What does it cost? | at most 1 ms a tick on average |

- [ ] **Step 4: 60 matches against `anchor`,** for the record. That one pearls after you.
- [ ] **Step 5: Write the results down,** a miss as plainly as a pass, **commit** `Crystal bot: pearls up close,
  measured`, **and ask the owner** before Task 7 if the gate was missed.

### Task 7: A pearl away

**Files:**
- Create: `src/main/java/dev/erebus/client/bot/AwaySpots.java` (pure)
- Modify: `PearlMoves.java` (`Why.AWAY`, which `choose` never returns), `PearlFighter.java`, `Fighters.java`
  (`pearl-away`: throws away whenever they are within 4 blocks), `tools/arena/README.md`, and whatever reads or writes a
  pearl's reason
- Test: `src/test/java/dev/erebus/client/bot/AwaySpotsTest.java`

**Interfaces:**
- Consumes: `PearlMoves.Ask`.
- Produces: `static @Nullable Throw AwaySpots.best(Vec3 me, Vec3 foe, PearlMoves.Ask ask)`: of 12 directions at 12, 18
  and 24 blocks, the landing with the most `distance to them - 0.3 * ticks`. At least 10 blocks from them, or null.
- Once a throw has begun, only the same spot is asked for again each tick. Another spot every tick would have the camera
  chasing them.

- [ ] **Step 1: Write the failing tests:** `goesAwayFromThem`, `aWallBehindUsMeansTheSide` (`to` is null behind us),
  `nothingFarEnoughIsNoThrow`, `standingInsideThemStillFindsAWay` (same feet).
- [ ] **Step 2: Run them.** Expected: does not compile. **Step 3: Implement.** Expected: pass.
- [ ] **Step 4: Check in game:** `tools/arena/run.sh pearl-away still 4`. Expected: of the first 20 throws at least 19
  land 10 blocks or more away and none on something that hurts.
- [ ] **Step 5: Commit** `The bot's pearls: away from them`

### Task 8: The bot eats

No module. `Meal` is for eating what `Toss` is for throwing.

**Files:**
- Create: `src/main/java/dev/erebus/client/bot/MealPlan.java` (pure), `src/main/java/dev/erebus/client/bot/Meal.java`
- Modify: `SlotDebt.java` only if its words say pearl where an apple is meant too, `Fighters.java`,
  `tools/arena/README.md`
- Create: an arena fighter `eat`, which is `walk` and eats whenever `MealPlan.eat` says so
- Test: `src/test/java/dev/erebus/client/bot/MealPlanTest.java`

**Interfaces:**
- Produces: `static boolean MealPlan.eat(double health, double at, double nearest, double room, boolean regenerating)`:
  health at or below `at`, the opponent at least `room` blocks off, not regenerating. `static boolean MealPlan.stop(int
  ticks, double nearest, boolean handsLost, boolean screenOpen)`: hands lost, a screen open, past tick 50, or the
  opponent within 3.5 blocks with more than 10 of the 32 ticks of an apple still to go.
- Produces: `Meal` with `boolean canStart()`, `boolean start()`, `void tick(double nearest)`, `boolean busy()` and `void
  drop()`, in the meaning these have in `Toss`.

- [ ] **Step 1: Write the failing tests:** `hurtWithRoomEats`, `hurtWithoutRoomWaits`, `fullHealthDoesnt`,
  `stillRegeneratingWaits`, `somebodyClosingInStopsIt`, `nearlyDoneIsFinished`, `lostHandsStopIt`,
  `aMealThatNeverEndsStops` (tick 51).
- [ ] **Step 2: Run them.** Expected: does not compile. **Step 3: Implement the plan.** Expected: pass.
- [ ] **Step 4: Implement `Meal`** after `Toss`, with the use key held as `LegacyHeal` holds it: takes free hands or
  Crystal Aura's, puts an apple in hand, holds the use key until it is eaten, gives the key and the sword back. A module
  that takes the hands keeps them. Auto Totem and Anti D-Tap come first. A plain golden apple before an enchanted one.
- [ ] **Step 5: Check in game:** `eat` against `still`, started hurt: it eats with room, is back on the sword after it,
  Crystal Aura goes on by itself, and a totem refill in the middle wins. The use key is never left held.
- [ ] **Step 6: Commit** `The bot eats when there's room`

### Task 9: Everything together

- [ ] **Step 1: A fighter `reset`:** `pearl-close`, and below 10 health a pearl away and then an apple. **40 matches**
  against `walk`, seed 1001, for the record. In the trials this lost clearly. Choosing when to leave is the Brain's
  job in stage 5, so this is no gate.
- [ ] **Step 2: All tests, the jar has no arena files, lines within 120.** Expected: `BUILD SUCCESSFUL`, `0`, nothing
  listed.
- [ ] **Step 3: Write the results into the design and commit** `Crystal bot: stage 4, measured`

## Not in this plan

- **Auto Pearl's mace drop on 26.4** still counts on keeping your speed after a landing. That is a bug in a module, not
  part of the bot, and deserves its own small fix.
- **An opponent that plays like a person.** `walk` and `anchor` are ours. Whether pearls pay against somebody who backs
  off, eats and pearls themselves can't be seen here.

## After this stage

Passed: stage 5, the Brain, gets its own plan. Missed: two stages in a row would then say that moving better doesn't
beat walking straight at them in this arena. I'd stop building there and have the owner fight `walk` by hand first,
because either the arena misses what matters or the modules already do most of the work.
