# Crystal Bot Stage 2: Picture Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or
> superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** every tick the client knows the worst blast the opponent could do to us and the best we could do to them, and
real matches show how often those numbers are right.

**Architecture:** `ThreatSearch` looks for the worst crystal or anchor blast one player can do to another, from the
attacker's eyes. It asks the world through a small interface, so the rules are tested without the game. `Picture` is a
plain record with both numbers and what we can read about both players. The arena's server reports every real blast; its
client compares each with what the picture said a moment earlier. A new fighter that opens with anchors makes sure
there are anchor blasts to check.

**Tech Stack:** Java 25, Fabric (Minecraft 26.4, Mojang names), JUnit 5.10.2, MixinExtras, the arena of stage 1.

**Spec:** `docs/superpowers/specs/2026-12-31-crystal-bot-design.md` (sections "Picture", "Stages" and "What the first
video shows")

## Global Constraints

- Nothing in this stage presses a key, moves the camera, switches a module or shows up in the menu. Players notice
  nothing.
- No existing module changes. `CrystalEngine`, `SpotSearch` and Anchor Aura stay as they are.
- Only what the client is really told. Unknown stays unknown.
- The terrain is always read, never assumed flat.
- Nothing of the arena ends up in `build/libs/erebus-*.jar`.
- Damage is in half hearts everywhere, as in the rest of the code.
- No code from Meteor or from cracked clients. No locked modules.
- Lines up to 120 characters, classes get Javadoc, comments say why.
- One arena at a time on four cores.

## Decided here (my calls)

**From the video:**

- **Anchors count as threats from the start**, next to crystals. They are the usual first move and hurt on flat ground,
  where a crystal barely does.
- **A second opponent, `anchor`, comes now.** `walk` never uses anchors, so without it half of the numbers would go
  unchecked.
- **Totems are kept apart from health**, in the offhand, in the hotbar and in all, so the Brain can weigh them more.
- **Cover becomes a part of its own, planned after the Feet.** This stage only gives it what it needs: the worst blast
  for any place to stand, not just for where we are.

**Tried out for this plan, then deleted (2027-01-01):**

- Crystal Aura and Anchor Aura on together lost 0 to 6 and set off no anchor at all: they keep taking the hands from
  each other. The fighter has to use them in turns.
- In turns it works: 3 anchors in 5 matches, for 3 to 12 half hearts. But each took nearly as much from the one who
  set it off, and the fighter still lost 0 to 4 with one draw. So `anchor` is **a different opponent, not a better one**. What
  strong players add is the glowstone in front of them and the pearl afterwards.
- A pearl into our own crater needs a throw at a chosen spot. That is stage 4. Here the fighter only pearls after an
  opponent who was thrown out of reach.

**Other:**

- **The same search for both directions.** The design took our best blast from `CrystalEngine`. That answer also depends
  on Crystal Aura's settings, so the two numbers couldn't be compared.
- **It assumes they have everything:** crystals, obsidian, anchors, glowstone. Their inventory can't be seen.
- **Left for later, because nothing would use it yet:** the copy of the ground (stage 3, with the Feet), when they last
  hit, blasted or pearled, and servers that hide health (both stage 5).

## Review Focus

1. They stand in a crater or behind a block and can't see the spot: it must not count as a threat. (Task 1)
2. The search runs out of its budget in rough ground: it says how bad it could still be instead of looking safe.
   (Task 1)
3. Fire left by an anchor: a crystal can't be placed there, but an anchor or obsidian can. (Task 1)
4. In the Nether an anchor doesn't explode: it must not count there. (Task 1)
5. The opponent is out of sight, dead or respawning: the picture has no "them", no threat, and doesn't crash. (Task 2)

---

### Task 1: The worst blast somebody can do to somebody

**Files:**
- Create: in `src/main/java/dev/erebus/client/module/combat/crystal/`: `Threat.java`, `Threats.java`,
  `ThreatSearch.java` (pure), `ThreatWorld.java` (the game)
- Test: `src/test/java/dev/erebus/client/module/combat/crystal/ThreatSearchTest.java`

**Interfaces:**
- Consumes: `BlastMath`, `DamageCalc.reduce(float, Protection)` (package-private, same package), `Protection`,
  `PlaceRules`, `ExposureCache`, `ExplosionDamage.exposure(Vec3, AABB, BlockPos extraSolid, BlockPos ignoredSolid)`.
- Produces: `record Threat(Kind kind, BlockPos block, Vec3 center, float damage)`; `Kind` is `STANDING`, `CRYSTAL`,
  `OBSIDIAN`, `CHARGED`, `EMPTY_ANCHOR`, `ANCHOR`, each with `int clicks()`: 1, 2, 3, 1, 2, 3.
- Produces: `record Threats(@Nullable Threat best, @Nullable Threat now, float atMost)`. `best` is the most damage,
  `now` the most damage with a single click, `atMost` what it could be if the budget ran out (else `best`'s damage,
  or 0). `Threats.NONE`.
- Produces: `ThreatSearch.search(World world, Vec3 eye, Vec3 feet, AABB box, Protection p, int rayBudget) → Threats`.
  `eye` is the attacker's, the rest the victim's. Any place can be asked about.
- Produces: `interface ThreatSearch.World`: `boolean base(BlockPos)`, `boolean air(BlockPos)`,
  `int anchorCharge(BlockPos)` (-1 for no anchor), `boolean canHoldBlock(BlockPos)`, `boolean support(BlockPos)`,
  `boolean bodyIn(AABB, boolean onlyBlocking)`, `List<Vec3> crystals()`, `boolean anchorsExplode()`,
  `boolean sees(Vec3 eye, Vec3 point, BlockPos target)`, `double exposure(Vec3 center, AABB box, BlockPos extraSolid,
  BlockPos ignoredSolid)`, `int rays()`.
- Produces: `ThreatWorld implements World` with `void newTick(ClientLevel level)`.

- [ ] **Step 1: Write the failing tests** with a hand-built `World` of maps. The victim stands at (0.5, 1, 0.5) in
  `FULL = new Protection(20, 12, 20, -1, Difficulty.HARD, false, false, 0.4f, false, 0, false)`; the floor is y 0.

```java
@Test void aStandingCrystalBesideThemIsOneClick() {
    crystals.add(new Vec3(2.5, 1, 0.5));
    Threats t = search();
    assertEquals(Kind.STANDING, t.now().kind());
    assertEquals(16.42f, t.now().damage(), 0.01f);
}
@Test void halfHiddenHurtsLess() {
    crystals.add(new Vec3(2.5, 1, 0.5)); exposure = 0.5;
    assertEquals(3.94f, search().now().damage(), 0.01f);
}
@Test void anAnchorUsesItsOwnPowerAndCenter() {
    anchors.put(new BlockPos(2, 1, 0), 1);
    Threat now = search().now();
    assertEquals(Kind.CHARGED, now.kind());
    assertEquals(new Vec3(2.5, 1.5, 0.5), now.center());
    assertTrue(now.damage() < 16.42f);
}
```

  Also, each asserting kind, block or `null`:
  - `obsidianUnderAirTakesACrystal` (`CRYSTAL`), `dirtNeedsObsidianFirst` (`OBSIDIAN`, on top of the floor).
  - `fireStopsACrystalButNotAnAnchor`; `aBodyInTheColumnStopsACrystal`; `anItemDoesNotStopABlock`.
  - `outOfReachIsNoThreat`: a base 5.5 from the eye, and a crystal whose box is 3.6 from it.
  - `aSpotTheyCannotSeeIsNoThreat`; `aCrystalTheyCannotSeeIsNoThreat`.
  - `anEmptyAnchorNeedsTwoClicks`; `inTheNetherAnchorsAreHarmless`.
  - `bestAndNowCanDiffer`: a far standing crystal and close obsidian.
  - `outOfBudgetSaysHowBadItCouldBe`: a budget of 0 gives `best` null and `atMost` above 15.
  - `immuneTakesNothing`; `nothingAroundIsNone`.
- [ ] **Step 2: Run** `./gradlew test --tests '*ThreatSearchTest'`. Expected: does not compile.
- [ ] **Step 3: Implement `ThreatSearch`.**
  1. Candidates: every cell within 5 blocks of `eye`, plus `crystals()`. Place reach is 4.5 and break reach 3.0 to the
     crystal's box, both plus `SLACK = 0.5`, because their position reaches us late.
  2. A cell can be clicked if one of its faces turned towards the eye has its middle in reach and in sight. A block that
     isn't there yet needs a `support` neighbor whose face towards the cell can be clicked. A new crystal must also be
     in break reach.
  3. Bound each by full exposure, sort from high to low, then rate exactly until the next bound is no higher than `best`
     and no single-click candidate could still beat `now`, or `rays()` passes the budget. Ask `sees` before `exposure`.
  4. Crystals: `BlastMath.CRYSTAL_POWER`, center on top of the base. Anchors: `ExplosionDamage.ANCHOR_POWER`, center of
     the block, and the anchor itself doesn't shade (`ignoredSolid`). New obsidian does (`extraSolid`).
  5. Always a fresh hit and no shield: this is the worst case, not a forecast.
- [ ] **Step 4: Run the tests.** Expected: pass.
- [ ] **Step 5: Implement `ThreatWorld`.** `sees` clips against block outlines and is true when nothing is hit before
  `point` or the first hit is `target`. `exposure` goes through its own `ExposureCache`, except with an `ignoredSolid`,
  which the cache doesn't know. `anchorsExplode` is false in the Nether, by dimension: the game's own value for it
  (`RESPAWN_ANCHOR_WORKS`) is never sent to clients.
- [ ] **Step 6: Run** `./gradlew test`. Expected: pass, and no added line over 120 characters.
- [ ] **Step 7: Commit** `The worst blast one player can do to another`

### Task 2: The picture

**Files:**
- Create: `src/main/java/dev/erebus/client/bot/Picture.java`, `Supplies.java` (pure), `PictureTaker.java`
- Test: `src/test/java/dev/erebus/client/bot/SuppliesTest.java`

**Interfaces:**
- Consumes: `ThreatSearch`, `ThreatWorld`, `Threats`, `TargetTrack.update(int, Latency)`, `Pops.count(Player)`,
  `InputLock.holderName()`.
- Produces: `record Picture(int tick, Me me, @Nullable Them them, Threats onMe, Threats onThem)`.
- Produces: `Picture.Me(float health, float absorption, float armorLeft, Vec3 feet, Vec3 velocity, boolean onGround,
  Supplies supplies, int ping, @Nullable String hands, boolean screenOpen)`. `armorLeft` is the most worn piece, 0 to 1.
- Produces: `Picture.Them(float health, float absorption, float armorLeft, Vec3 feet, Vec3 velocity, boolean onGround,
  boolean inHole, boolean totemInHand, boolean usingItem, int pops)`; feet and velocity are the server's.
- Produces: `Supplies(boolean offhandTotem, int hotbarTotems, int totems, int crystals, int obsidian, int anchors,
  int glowstone, int apples, int pearls)` and `static Supplies of(List<Stack> hotbar, List<Stack> rest, Stack offhand)`
  with `Stack(String item, int count)`, the item by its id.
- Produces: `PictureTaker.take(@Nullable Player foe) → Picture`, once per client tick, and `void reset()`.

- [ ] **Step 1: Write the failing tests** for `Supplies`: `totemsAreCountedByPlace` (1 offhand, 2 hotbar, 3 stored gives
  `true`, 2, 6); `anEmptyOffhandIsNoTotem`; `bothKindsOfGoldenAppleCount`; `stacksAddUp` (64 and 64 and 12 crystals give
  140).
- [ ] **Step 2: Run them.** Expected: does not compile.
- [ ] **Step 3: Implement `Supplies` and the records.** Run the tests. Expected: pass.
- [ ] **Step 4: Implement `PictureTaker`.** Even ticks search what they can do to us, odd ticks what we can do to them;
  the other number is carried over, so each is at most one tick old. Budget `ExposureCache.RAY_BUDGET` (900) each. Their
  eye is the track's server feet plus `getEyeHeight()`. `foe` null, dead or removed: `them` null, both threats
  `Threats.NONE`, and the track is dropped.
- [ ] **Step 5: Commit** `The bot's picture of a fight`

### Task 3: The server reports every blast

**Files:**
- Create: `src/arena/java/dev/erebus/arena/mixin/BlastMixin.java`
- Modify: `Payloads.java`, `ArenaServer.java`, `src/arena/resources/erebus-arena.mixins.json`

**Interfaces:**
- Produces: payload to both clients `Payloads.Blast(int match, boolean anchor, Vec3 center, String victim, boolean own,
  Vec3 feet, float raw, float lost, boolean fresh, boolean deadly)`. `own`: the victim set it off. `raw`: before
  difficulty and armor. `lost`: health and absorption really lost. `deadly`: it popped or killed, so `lost` is
  cut short.

- [ ] **Step 1: `BlastMixin`.** `@WrapOperation` on the `hurtServer` call in `ServerExplosion.hurtEntities`, for a
  `ServerPlayer`: center, feet, `raw` and `damageCooldownTime <= 10` (fresh) before the call; after it `lost` from what
  `HurtMixin` reported during the call, and deadly if the totem count rose or the player is dying. Sent at once, so it
  arrives before the block changes of the same blast. Who set it off comes from the same place as the ledger's `by`.
- [ ] **Step 2: Check in game:** `DEBUG=true LIMIT=30 tools/arena/run.sh walk walk 2`. Expected: as many blast reports
  with `lost` above 0 in each client's log as explosion lines in the server's log, with equal amounts.
- [ ] **Step 3: Commit** `Arena: the server reports every blast`

### Task 4: Was the picture right?

**Files:**
- Create: in `src/arena/java/dev/erebus/arena/`: `BlastCheck.java`, `ForesightSummary.java` (both pure);
  `client/Foresight.java`
- Modify: `client/FighterRunner.java`, `client/ArenaClient.java`, `tools/arena/run.sh`
- Test: `src/test/java/dev/erebus/arena/ForesightSummaryTest.java`

**Interfaces:**
- Consumes: `PictureTaker`, `Picture`, `Payloads.Blast`.
- Produces: `BlastCheck(int match, boolean anchor, boolean onMe, boolean own, boolean fresh, boolean deadly, float raw,
  float ourRaw, float lost, float ourDamage, float best1, float best5, float best10, float atMost5)` with `toJson` and
  `fromJson` as in `MatchResult`. `best5` is the best known threat 5 ticks before the report came in.
- Produces: `ForesightSummary.main(String[] files)`; `run.sh` ends with it. Rows go to `run/arena/SLOT/foresight.jsonl`.

- [ ] **Step 1: Write the failing tests:** `sameMomentCountsWithinOneHalfHeart` (raw 20 against 20.9 right, against 21.1
  wrong); `aBlastInsideHurtTimeIsLeftOut`; `aDeadlyBlastOnlyHasToBeExpectedAsAtLeastThatBad`; `smallBlastsAreLeftOut`
  (`lost` under 4); `ownBlastsDontCountAsForeseen`; `crystalsAndAnchorsAreListedApart`; `aCutOffLineIsSkipped`.
- [ ] **Step 2: Run them.** Expected: does not compile.
- [ ] **Step 3: Implement both pure classes.** Run the tests. Expected: pass. The report:

```
Blasts on us by the opponent: 312 crystal, 34 anchor (fresh, 4 half hearts or more)
Same moment: 97.1% within 1 half heart (crystal 97.4%, anchor 94.1%)
Foreseen 5 ticks before: 92.0% (88.5% to 94.5%)   1 tick: ...   10 ticks: ...
Expected against real, middle: 1.3 times
Cost: 0.6 ms a tick, worst 3.1 ms, budget used up in 2% of ticks
```
- [ ] **Step 4: `Foresight`.** Keeps the last 20 pictures of a match. For each report it works out the same blast
  itself, from the reported center and feet with the blocks the client has at that moment, then looks up the older pictures. It
  also times `take` with `System.nanoTime`. `FighterRunner` takes a picture every tick for every fighter and resets it
  at the start of a match.
- [ ] **Step 5: Check in game** with `walk` against `walk`, 4 matches. Expected: the report prints, both clients
  contribute, no exception in either log across deaths and respawns, and fps within 5% of a run from before this task.
- [ ] **Step 6: Commit** `Arena: compare what the picture expected with what happened`

### Task 5: A fighter that opens with anchors

**Files:**
- Create: `src/arena/java/dev/erebus/arena/client/AnchorFirst.java`, `AnchorTurns.java` (pure)
- Modify: `Fighters.java` (`anchor`), `WalkAtThem.java` (its walking usable by both), `tools/arena/README.md`
- Test: `src/test/java/dev/erebus/arena/client/AnchorTurnsTest.java`

**Interfaces:**
- Produces: `AnchorTurns.tick(boolean anchorCharged, double distance) → Phase` with `Phase` `ANCHOR`, `BLAST`, `PEARL`,
  `PRESS`.

- [ ] **Step 1: Write the failing tests:** it starts in `ANCHOR`; a charge leads to `BLAST` for 8 ticks; then `PRESS`
  when they are within 4.5 blocks, else `PEARL` for at most 25 ticks and then `PRESS`; 80 ticks of `ANCHOR` without a
  charge give `PRESS`; after 60 ticks of `PRESS` with them more than 3.2 blocks away, `ANCHOR` again.
- [ ] **Step 2: Implement `AnchorTurns`.** Run the tests. Expected: pass.
- [ ] **Step 3: `AnchorFirst`.** In `ANCHOR` and `BLAST` only Anchor Aura of the three attackers is on ("Swap back",
  "Anti suicide", "Lethal override"; Max self damage 12), in `PRESS` only what `walk` uses, in `PEARL` Auto Pearl (Kit
  "Chase") and no walking. Auto Totem and Anti D-Tap stay on. A charge is one glowstone less in the inventory.
- [ ] **Step 4: Check in game:** `DEBUG=true LIMIT=40 tools/arena/run.sh anchor walk 5`. Expected: at least 2 anchor
  blasts on the server, and no module left on from the phase before.
- [ ] **Step 5: README:** the fighter, and that it is there to be different, not to be better than `walk`.
- [ ] **Step 6: Commit** `Arena: a fighter that opens with anchors`

### Task 6: The gate

**Files:**
- Modify: `docs/superpowers/specs/2026-12-31-crystal-bot-design.md` (results under "Stages"; mark the video's proposals
  as taken, moved or dropped), `tools/arena/README.md`

- [ ] **Step 1: 60 matches `walk` against `walk`** (about 25 minutes), then **50 `anchor` against `walk`** (about as
  long), one after the other in the background. More matches if there are fewer than 200 counted blasts on us by the
  opponent, or fewer than 30 from anchors.
- [ ] **Step 2: Passed when:**

| Question | Gate |
| --- | --- |
| Same blast, same moment: do we get the server's number? | at least 95% within 1 half heart |
| Did we expect at least this much 5 ticks earlier? | at least 90% no worse than expected, by 1 half heart |
| Do we cry wolf? | expected damage at most 1.5 times the real one, in the middle |
| What does it cost? | at most 1 ms a tick on average, 5 ms at worst |

- [ ] **Step 3: If one is missed,** sort the misses by kind (crystal or anchor, kind of threat, distance, hidden or not)
  and find the cause of the biggest group before changing anything. The gates stay as they are. If the third is missed
  only because the opponent picks weaker spots than it could, that is a finding for the Brain, and the owner decides.
- [ ] **Step 4: All tests, the jar has no arena files, lines within 120.** Expected: `BUILD SUCCESSFUL`, `0`, nothing
  listed.
- [ ] **Step 5: Write the results down and commit** `Crystal bot: the picture, measured`

## After this stage

Stage 3, the Feet, gets its own plan. It asks `ThreatSearch` about places we could walk to. Cover comes next to it.
