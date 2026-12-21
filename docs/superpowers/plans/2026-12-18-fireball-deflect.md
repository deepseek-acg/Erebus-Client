# Fireball Deflect Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A Combat module that hits incoming fireballs back, aimed at whoever threw them, with real input only.

**Architecture:** Two pure classes do the maths: `FireballFlight` forecasts a fireball from what the client sees of it,
and `DeflectMath` decides whether it threatens you, when it is inside your reach, and which view direction both picks
it under the crosshair and sends it back towards the thrower. The module `FireballDeflect` turns the camera with
`MouseSim`, holds the hands with `InputLock`, and clicks the attack key once the view the server will use is on line.

**Tech Stack:** Java 21, Fabric 1.21.11 (Mojang mappings), JUnit 5 (`./gradlew test --offline`).

**Spec:** `docs/superpowers/specs/2026-12-18-bow-aim-and-bedwars-design.md` (section 2, Fireball Deflect; Goals,
Anti-goals, Constraints).

## Global Constraints

- Real input only: camera through `MouseSim`, the game's attack key through `InputSim.click(mc.options.keyAttack)`,
  hands held with `InputLock`. No crafted packets.
- Reach stays the vanilla entity interaction range (`mc.player.entityInteractionRange()`, 3.0 in survival); never more.
- Vanilla facts (checked in the 1.21.11 sources):
  - `AbstractHurtingProjectile.tick`: first `v = (v + normalize(v) * accelerationPower) * inertia` (inertia 0.95, 0.8
    in water; `accelerationPower` 0.1 by default), then the move; blocks are hit with `ClipContext.Block.COLLIDER`.
  - A player's hit deflects it with `ProjectileDeflection.AIM_DEFLECT`: new velocity = the hitter's look vector (length
    1), owner = the hitter, `accelerationPower` reset to 0.1.
  - Fireballs are 1.0 × 1.0 and pickable with pick radius 1.0 (`Projectile.isPickable` for `REDIRECTABLE_PROJECTILE`),
    so the crosshair finds one inside its box grown by 1.0 on every side.
  - The fireball's server position reaches the client every 10 ticks (`updateInterval(10)`); between updates the client
    flies it itself with the same `tick()`.
  - The attack key is handled in `Minecraft.tick` → `handleKeybinds` before the tick's movement packet is sent
    (`tickEntities` → `sendPosition`), so the server applies the hit with the rotation sent at the end of the previous
    tick: the view must be on line one tick before the click.
- BedWars1058 (public source, `Interact.onInteract`): a thrown fire charge is `launchProjectile(Fireball.class)` from
  the player's eye, acceleration set to the look direction × 0.1, velocity = that direction × `fireball.speed-multiplier`
  (default 10), so it starts at about 1 block a tick and speeds up towards 1.9. Explosion `fireball.explosion-size`
  default 3; its custom knockback hits players inside a box of ±explosion-size around the impact. It adds no deflection
  rule of its own. Because servers change these values, the forecast follows each fireball's observed motion rather
  than a fixed launch speed.
- Added lines ≤ 120 characters; classes have Javadoc; comments say why; no debug code left in commits.
- Commit messages end with:
  `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` and
  `Claude-Session: https://claude.ai/code/session_0123QQYPSVf151EgQXVzHTMJ`.
- README and `.github/release-notes.md` (`### Next`) describe every user-facing change.

## Review Focus

1. A fireball that will miss you by more than the danger radius (passing overhead, aimed at a teammate) must not turn
   the camera, above all while you are in a melee trade — the spec's anti-goal. Pinned in Task 2 and Task 3 tests.
2. Your own fireball, just thrown, flying away from you must never be "deflected" back. Pinned in Task 2.
3. A fireball first seen already inside reach (thrown point-blank) still gets hit on the next tick, in whatever
   direction the view can reach, rather than waiting for the view to settle. Pinned in Task 2 (`mustHitNow`).
4. A screen open, the module turned off mid-turn, another module holding the hands (Block Clutch, Anti Void), the
   fireball removed or exploding mid-turn: the module drops the turn, gives the hands back and leaves the camera as
   other modules do. Pinned in Task 3 (stage tests on the pure stage machine) and checked on the rig in Task 4.
5. Several fireballs at once: the one that reaches you first is handled first; a second one is taken after. Pinned in
   Task 2 (`mostUrgent`).

---

### Task 1: Fireball flight forecast

**Files:**
- Create: `src/main/java/dev/erebus/client/module/combat/fireball/FireballFlight.java`
- Test: `src/test/java/dev/erebus/client/module/combat/fireball/FireballFlightTest.java`

**Interfaces:**
- Produces:
  - `record FireballFlight.Model(double accel, double inertia)` with `static final Model VANILLA = new Model(0.1, 0.95)`.
  - `static Model fit(List<Vec3> velocities)`: least-squares fit of `v[i+1] = (v[i] + normalize(v[i]) * accel) * inertia`
    over the observed per-tick velocities (oldest first); fewer than 3 velocities, a non-finite result, inertia outside
    [0.5, 1.0] or accel outside [0, 0.5] → `VANILLA`.
  - `static Vec3[] forecast(Vec3 pos, Vec3 vel, Model m, int ticks)`: positions after each tick, index 0 = `pos`
    (length `ticks + 1`), each tick applying the inertia step before the move, as vanilla does.
  - `static double[] sweep(Vec3[] path, AABB box)`: for the first segment whose swept fireball box (1.0 cube centred on
    the path, half-size 0.5) meets `box`, returns `{tick, fraction}`; `null` when none does.

- [ ] **Step 1: Write the failing tests** in `FireballFlightTest`:
  - `forecastMatchesVanillaStep`: from `pos (0,0,0)`, `vel (1,0,0)`, VANILLA → after 1 tick x = (1 + 0.1) × 0.95 =
    1.045 and velocity 1.045; after 2 ticks x = 1.045 + (1.045 + 0.1) × 0.95 (assert to 1e-9).
  - `speedApproachesTerminal`: 200 ticks of VANILLA from speed 1.0 end within 1e-3 of 0.1 × 0.95 / 0.05 = 1.9.
  - `fitRecoversModel`: velocities generated with `Model(0.07, 0.92)` from `(0.5, 0.1, 0)` for 6 ticks → fit within
    1e-6 of both values.
  - `fitFallsBackOnFewSamples`: 2 velocities → `VANILLA`; velocities with a reversal (deflected mid-list, inertia fit
    negative) → `VANILLA`.
  - `sweepFindsFirstContact`: path along +x from x=0 at 1 block a tick, box spanning x 4.6..5.4, y −1..1, z −1..1 →
    tick 4 (the segment x 4→5 reaches the box when the fireball's leading face, x + 0.5, passes 4.6), fraction 0.1.
- [ ] **Step 2: Run** `./gradlew test --offline --tests '*FireballFlightTest'` — expect compile failure.
- [ ] **Step 3: Implement** `FireballFlight` (final class, static methods only; `Vec3`/`AABB` from Minecraft).
  The fit linearises per axis: with `u = normalize(v[i])`, `v[i+1] = inertia·v[i] + (inertia·accel)·u` is linear in
  `(inertia, inertia·accel)`; solve the 2×2 normal equations over all axes and samples.
- [ ] **Step 4: Run** the tests — expect PASS.
- [ ] **Step 5: Commit** `Fireball deflect: flight forecast`.

### Task 2: Threat, reach window and the deflect aim

**Files:**
- Create: `src/main/java/dev/erebus/client/module/combat/fireball/DeflectMath.java`
- Test: `src/test/java/dev/erebus/client/module/combat/fireball/DeflectMathTest.java`

**Interfaces:**
- Consumes: Task 1 (`forecast`, `sweep`, `Model`).
- Produces:
  - `record Threat(int impactTick, Vec3 impact, boolean direct)`; `static Threat threat(Vec3[] path, AABB you,
    BlockHit firstBlockHit, double dangerRadius)` where `record BlockHit(int tick, Vec3 point)` (null = none in the
    horizon). Direct = the swept box meets `you` (grown by 0.3, vanilla's projectile margin) before any block hit.
    Otherwise a threat only when the block hit point lies inside `you`'s centre ± `dangerRadius` on every axis (the
    BedWars1058 knockback box). Otherwise null.
  - `record Window(int first, int last)`; `static Window reachWindow(Vec3[] path, Vec3 eye, double reach,
    int untilTick)`: ticks (≤ `untilTick`) at which the fireball's pick box (centre ± 0.5 + 1.0 = ± 1.5) has a point
    within `reach` of `eye`; null when none.
  - `static float[] aim(Vec3 eye, Vec3 fireballAt, Vec3 desiredDir, double reach)`: yaw/pitch (vanilla convention,
    `PearlPhysics.look`-compatible) of the direction closest to `desiredDir` whose ray from `eye` enters the pick box
    (centre `fireballAt`, half-size 1.5) within `reach`. If `desiredDir` already does, it is returned as is;
    otherwise rotate `desiredDir` towards the direction of the box centre (slerp) to the first angle that does
    (bisection, 20 steps).
  - `static Vec3 desiredDirection(Vec3 fireballAt, Vec3 incomingVel, Vec3 throwerEye)`: unit vector from `fireballAt`
    to `throwerEye` when the thrower is known (non-null), else `−normalize(incomingVel)`, else `(0, 1, 0)`; when the
    result points below −30° pitch (into the ground in front of you), lift it to −30°.
  - `static boolean mustHitNow(Window w, int tick)`: true when `tick >= w.last()` (last chance in reach).
  - `static int mostUrgent(List<Threat> threats)`: index of the smallest `impactTick` (ties: direct first); −1 if empty.
- [ ] **Step 1: Write the failing tests** in `DeflectMathTest`:
  - `directHitIsThreat`: fireball path straight at a player box from 10 blocks → `direct`, impactTick = first contact.
  - `passingOverheadIsNoThreat`: same path 4 blocks above the player's head with the block hit 8 blocks behind them →
    null (review focus 1).
  - `nearMissInsideDangerBoxIsThreat`: path hits the floor 2 blocks beside the player (danger radius 3) → not direct,
    threat.
  - `ownFireballFlyingAwayIsNoThreat`: path starting at the player's eye moving away, block hit 20 blocks away →
    null (review focus 2).
  - `reachWindowBounds`: fireball approaching along x at 1.5/tick towards an eye at the origin with reach 3.0 → first
    tick where centre x − 1.5 ≤ 3.0, last tick = the impact tick.
  - `aimKeepsDesiredWhenReachable`: desired direction through the box → returned unchanged (yaw/pitch to 1e-4).
  - `aimBendsTowardBoxWhenNot`: desired 90° off the box → result's ray enters the box within reach and is within 2° of
    the boundary (no more bend than needed).
  - `desiredFallsBack`: thrower null → reverse of incoming; incoming zero → straight up; a thrower below you → pitch
    clamped to −30°.
  - `mustHitNowOnLastTick` and `mostUrgentPicksSoonest` (two threats, impact 6 and 3 → index of 3; tie 3/3 with one
    direct → the direct one).
- [ ] **Step 2: Run** `./gradlew test --offline --tests '*DeflectMathTest'` — expect compile failure.
- [ ] **Step 3: Implement** `DeflectMath` (final class, static methods).
- [ ] **Step 4: Run** the tests — expect PASS.
- [ ] **Step 5: Commit** `Fireball deflect: threat, reach window and aim`.

### Task 3: The Fireball Deflect module

**Files:**
- Create: `src/main/java/dev/erebus/client/module/combat/FireballDeflect.java`
- Create: `src/main/java/dev/erebus/client/module/combat/fireball/DeflectStages.java` (pure stage machine)
- Modify: `src/main/java/dev/erebus/client/module/Modules.java` (register after `BlockClutch` and `AutoClutch`, so a
  fall rescue claims the hands first in a tick)
- Test: `src/test/java/dev/erebus/client/module/combat/fireball/DeflectStagesTest.java`

**Interfaces:**
- Consumes: Tasks 1–2; `InputLock.tryClaim/release/lost/heldByOther`, `MouseSim.aim(yaw, pitch, Profile, true)`,
  `MouseSim.returnTo(yaw, pitch, Profile, delaySeconds, who)`, `MouseSim.stop()`, `InputSim.click(KeyMapping)`,
  `BlockClutch.catching()`; follow `AutoHitCrystal` for the claim / aim / click / give-back pattern.
- Produces: `public static boolean FireballDeflect.acting()` (true while it holds the hands; the Bedwars Intel sheet
  closes itself for it later) and `public static boolean FireballDeflect.threatened()` (a threat is being tracked).
- Stage machine `DeflectStages` (pure, testable): stages `IDLE → TURN → HIT → BACK`; input per tick
  `record Tick(boolean threat, boolean inReach, boolean sentViewOnLine, boolean crosshairOnFireball,
  boolean lastChance, boolean blocked, boolean deflected, int ticksInStage)`; output `record Step(Stage next,
  boolean click, boolean release)`. Rules:
  - IDLE → TURN on `threat && !blocked`.
  - TURN: click when `inReach && crosshairOnFireball && (sentViewOnLine || lastChance)` → HIT; `!threat || blocked` →
    BACK with release.
  - HIT → BACK once `deflected` or after 3 ticks (one retry click allowed while still in reach and not deflected).
  - BACK → IDLE when the view has been handed back (`MouseSim.returnTo`) — release then.
  - `blocked` = a screen open, `BlockClutch.catching()`, or the hands held by another module.
- Settings (Combat, defaults): **Danger radius** 3.0 blocks (0.5–8, step 0.5; "How close a fireball's explosion must
  be to you to count, in blocks. BedWars1058's default explosion box is 3."); **Aim at thrower** on ("Send it back
  towards whoever threw it; off: back the way it came."); **On-line tolerance** 8° (2–30; "How far off the deflect
  line the view the server uses may be when the click goes out."); **Turn speed** range 600–900 °/s (as
  `AutoHitCrystal`'s turn-speed setting); **Return view** on; **Max lookahead** 30 ticks.
- `sentViewOnLine`: the yaw/pitch recorded at the end of the previous client tick (`onPostTick`) lies within the
  tolerance of `DeflectMath.aim(...)`'s result for this tick.
- `deflected`: the fireball's velocity turned by more than 90° since the click, or its owner is now you.
- Suffix: the stage and the reason when idle with a threat ("hands busy", "screen open").
- [ ] **Step 1: Write the failing tests** in `DeflectStagesTest`: `idleStartsTurnOnThreat`, `noThreatNoTurn`
  (review focus 1), `clicksOnlyWhenSentViewOnLine`, `clicksOnLastChanceEvenOffLine` (review focus 3),
  `blockedDropsTurnAndReleases` (screen / clutch / hands, review focus 4), `hitEndsWhenDeflected`,
  `oneRetryThenGiveUp`.
- [ ] **Step 2: Run** `./gradlew test --offline --tests '*DeflectStagesTest'` — expect compile failure.
- [ ] **Step 3: Implement** `DeflectStages`, then `FireballDeflect`: each pre-tick, collect `AbstractHurtingProjectile`
  entities that are `isPickable()`, keep a per-entity history of observed velocities (positions differenced per
  tick, reset when the entity jumps more than its speed + 2 blocks, i.e. a server correction), fit the model, forecast
  `Max lookahead` ticks, find the first block hit along the path with `level.clip` (COLLIDER), build threats against
  your box, pick `mostUrgent`, and run the stage machine. Thrower eye = the fireball's `getOwner()` if it is a living
  entity other than you and within render, else null. Forget fireballs that are removed.
- [ ] **Step 4: Run** the full suite `./gradlew test --offline` — expect PASS.
- [ ] **Step 5: Commit** `Fireball deflect: module`.

### Task 4: Test on the rig, document

**Files:**
- Modify: `README.md` (modules table row, a `### Fireball Deflect` section near the other Combat sections)
- Modify: `.github/release-notes.md` (`### Next`)

- [ ] **Step 1: Rig check** on the Paper + Grim + NoCheatPlus test server (no BedWars1058 needed: fireballs are
  summoned with its launch values). From a command block or console, 20 times each at 12 blocks from the Tester:
  - BedWars-like: `summon fireball ~ ~ ~ {Motion:[<dir×1.0>],acceleration_power:0.1d,Owner:<bot UUID>}` aimed at the
    Tester's chest;
  - vanilla ghast-like: the same with `Motion` 0.1 × dir;
  - a miss: aimed 5 blocks above the Tester (must not turn the camera);
  - point-blank: summoned 2.5 blocks in front of the Tester.
  Record per case: deflected (and whether it flew back within 3 blocks of the bot), hit you, camera turned for a
  miss. Check Grim's history database and the NoCheatPlus log for alerts. Expected: BedWars-like and ghast-like ≥ 18/20
  deflected, misses 0 turns, point-blank ≥ 15/20.
- [ ] **Step 2: Docs**: README row and section (what it does, the settings, that it needs nothing but a sword or a
  hand, measured results); release notes `### Next` bullet with the measured numbers.
- [ ] **Step 3: Commit** `Fireball deflect: docs and rig results` and push to `claude/youthful-pasteur-1gkv60`.
