# Crystal Aura: smooth camera against your mouse, more hand humanization, Manual mode and Manual override

Status: executing. Written 2026-12-21 against branch `freebuff/b912ec028ad78ac4e37c656e`.

## Goal

1. Make Crystal Aura's camera smooth when the player moves their mouse against it (no tug-of-war jitter, no
   stop-start chatter at the edge of a working view).
2. Add a **Manual mode** toggle and a **Manual override** toggle to Crystal Aura. While the player holds right-click
   with a sword, Manual mode places obsidian and a crystal where none is there yet and keeps placing and breaking
   crystals on a base that is already there. It works alongside normal Crystal Aura. Manual override makes only
   manual mode work.
3. Apply more camera humanization to every turn that runs through `MouseSim` (HandTurn), keeping the existing
   accuracy/speed guarantees.

## Global Constraints (bind every task)

- Real input only: no crafted packets, no direct rotation writes. Camera turns only through `MouseSim`/`MouseHandlerMixin`.
- Pure rules live in classes testable without a Minecraft client. Javadoc on every new class and non-trivial method;
  comments explain why, not what.
- Do not touch unrelated uncommitted modifications, other branches, or files outside the task's list. Do not commit.
- Do not weaken or delete existing tests or assertions. Add tests for new logic.
- Existing guarantees must still hold: no frame passes the module's top speed; a zero curve is exactly straight;
  hand-shaped turns reach 4 degrees within two ticks of `TurnModel` in the existing tests; clicks still need the
  game's own crosshair; all existing Crystal Aura safety/activation behaviour is unchanged unless specified.
- Build/test command (from the workspace root):
  `export JAVA_HOME=/workspace/homes/b912ec028ad78ac4e37c656e/tools/jdk21 PATH=/workspace/homes/b912ec028ad78ac4e37c656e/tools/jdk21/bin:$PATH; ./gradlew test --offline --tests '<pattern>'`
- User-facing changes are documented in `README.md` and `.github/release-notes.md` (`### Next`) in Task 3. Say
  "Checked by unit tests only, not yet checked in game" unless a real game check was done (it is not).

## Rulings

- **No commits.** The workspace rule says commit only when the user asks. Review packages are diffs against baseline
  snapshots in `.superpowers/sdd/manual-crystal-camera/baseline/`, not commit ranges.
- **Manual mode uses Crystal Aura's normal spot engine and safety rules.** "If there is not one already" = no base or
  crystal at the best spot, so the normal fallback obsidian pass places obsidian then a crystal; "spam crystals if
  there is one" = the normal place/break/place cycle on an existing base or crystal. Manual mode changes activation,
  targeting (as if Always) and the use-key pause only; `Place obsidian`, `Obsidian limit`, `Break`, `Speed`,
  `Wait out hurt time`, damage and self-damage limits still apply.
- **Manual override implies manual behaviour.** It is a standalone toggle: on alone, only manual mode runs; with
  Manual mode on, normal activation and chained hit crystals are ignored. This avoids a dead toggle.
- **Sword in hand means the player's own hand.** While the aura's temporary hotbar pick is held, the original slot's
  item is judged (so a sword stays "in hand" while it briefly holds obsidian or a crystal). Right-click is
  `mc.options.keyUse.isDown()`.
- **Humanization stays inside the existing speed cap and accuracy budgets.** New layers may slow a turn by a frame
  or two at most (existing tests must keep passing unchanged); no idle drift or post-arrival wobble that moves the
  crosshair after the turn settles.

## Task 1: Camera smoothing and more hand humanization

**Files (only these):**
- Create `src/main/java/dev/erebus/client/input/SteerBlend.java`
- Create `src/test/java/dev/erebus/client/input/SteerBlendTest.java`
- Edit `src/main/java/dev/erebus/client/input/MouseSim.java`
- Edit `src/main/java/dev/erebus/client/mixin/MouseHandlerMixin.java`
- Edit `src/main/java/dev/erebus/client/input/HandTurn.java`
- Edit `src/test/java/dev/erebus/client/input/HandTurnTest.java` (add tests only; do not change existing tests)

**Interfaces:**
- `final class SteerBlend` (public final) in `dev.erebus.client.input`:
  - `static final double MAX_YIELD = 0.85`, `RELEASE_SECONDS = 0.20`, `CALM_SECONDS = 0.15`,
    `BUSY_COUNTS = 1.0`.
  - `record State(double yield, double calm)` with `State.NONE = new State(0, 0)`. `yield` is how much of the
    module's step gives way (0..MAX_YIELD); `calm` is how much the player's own mouse movement is present (0..1).
  - `static State step(State previous, double opposeDeg, double userMoveDeg, double auraStepDeg, double perCount, double dt)`:
    `instantYield = opposeDeg <= 0 ? 0 : MAX_YIELD * opposeDeg / (opposeDeg + max(0, auraStepDeg) + 1e-9)`;
    `instantCalm = perCount <= 0 ? 0 : clamp(userMoveDeg / (perCount * BUSY_COUNTS), 0, 1)`;
    `yield = max(instantYield, previous.yield * exp(-dt / RELEASE_SECONDS))`;
    `calm = max(instantCalm, previous.calm * exp(-dt / CALM_SECONDS))` (dt <= 0 uses no decay).
    Javadoc: yielding is immediate so the player gets control at once; it fades smoothly so the aura does not snap
    back; calm suppresses synthetic hand noise while the player is moving their own mouse.
- `HandTurn` adds:
  - `double speed(double elapsed, double noiseScale)` and `double bend(double progress, double elapsed, double noiseScale)`,
    `noiseScale` clamped 0..1 scales the synthetic noise layers (per-frame pulse, tremor, sway). Existing
    `speed(double)`, `bend(double, double)`, `ease(double)`, `advance(double, RandomGenerator)` stay with the same
    results for `noiseScale = 1`.
  - Package-private `double hesitation(double elapsed)` (<= 1, one brief smooth dip per turn) and
    `double[] warp(double vx, double vy)` (unit-length direction after the per-turn yaw/pitch asymmetry; leaves a
    vector unchanged unless the curve is non-zero) for tests.
- `MouseSim.frameDelta(double pendingDx, double pendingDy)` (change the only caller, `MouseHandlerMixin`). The
  no-argument form is gone.

**MouseSim / MouseHandlerMixin behaviour:**
1. The mixin passes the frame's own pending raw counts, except when `MouseSim.holdingCamera()` is true (those counts
   are discarded, so pass 0). It still clears them after computing when holding.
2. In `frameDelta`, convert pending counts to this frame's own angular movement exactly as `noteUserMovement` does
   (`dx * perCount * (invertMouseX ? -1 : 1)`, same for pitch). Compute the remaining error after that movement
   (`afterYaw = wrapDegrees(dYaw - userYaw)`, `afterPitch = dPitch - userPitch`).
3. Keep the existing arrival / overshoot / return handling on the current error. If the player's own movement
   crosses the target this frame (`after` error points the other way, or is already arrived), add no synthetic
   counts this frame (return {0, 0} without calling `stop()`) so the aura never fights a flick back in the same
   frame.
4. Compute the reference profile step from the current error and the player's opposition to the target direction
   (`opposeDeg = max(0, -(userYaw * ux + userPitch * uy))`). Update `SteerBlend.State` with `SteerBlend.step`.
5. Compute the synthetic step from the after-user error with the usual profile law, speed limit, pull and hand
   layers; pass `1 - state.calm` as `noiseScale`; then multiply the step by `1 - state.yield`, so a player pushing
   against the aura wins smoothly instead of stalling/reversing every frame. No user movement and no previous
   yield/calm must produce the same step as before the change.
6. Drop banked fractional counts (`carryX`/`carryY`) on an axis when its error sign changes or the player's
   movement crosses the target, so old carry never fires as a jump in the new direction.
7. Hand-off continuity: save the current `HandTurn`, elapsed time and final view when `stop()` runs. A new
   `aim(...)` within `CONTINUE_NANOS = 180_000_000L` ns and `CONTINUE_DEG = 20f` degrees of the saved final view
   resumes that hand (`turnElapsed = max(saved, 0.12)`, no ramp from zero, no fresh random bow, no overshoot roll)
   instead of starting a new turn. Add a pure package-private helper `static boolean canResume(long stoppedAtNanos,
   long now, float stopYaw, float stopPitch, float yaw, float pitch)` used by `aim` and covered by a test.
8. Update the `MouseSim` class Javadoc to describe the user-aware step, yielding, calmer noise and hand-off
   continuity.

**HandTurn humanization (add layers; keep existing test bounds passing):**
- Draw more per turn instead of fixed constants: vary the two slow wave amplitudes/frequencies/phases within the
  current maxima, vary the per-frame pulse/tremor time constants (about 0.014 to 0.028 s), vary bow/counter-bend
  strength within the current bounds (counter-bend peak kept between 0.66 and 0.82 so the existing counter-bend
  test still holds), and add a second, faster sway harmonic of 30 to 55% of the main sway with the swing envelope.
- Add one brief mid-turn hesitation: a smooth dip in speed (depth 6 to 14%, duration 16 to 40 ms) at a random time
  45 to 220 ms into the turn, 1 outside that window. It may only slow the turn and is bounded so the existing
  "+2 ticks of the model" arrival tests still pass unchanged.
- Add yaw/pitch asymmetry: per-turn gains drawn +-0.08 (opposite signs), applied to the direction vector before
  renormalising so the step length is unchanged; a zero curve stays exactly straight (skip the warp when curve <= 0).
- All existing public/package methods keep working; `speed` stays within 0..1; bow stays within `MAX_BEND` and is
  zero at both ends; the slowest end must not break the existing worst-case assertions.

**Tests:**
- `SteerBlendTest`: zero input stays NONE; moving toward the target does not yield; opposing input yields in
  proportion and is bounded by MAX_YIELD; yield is immediate and fades after the player stops (about 90% gone after
  3 * RELEASE_SECONDS); calm reaches 1 at one count of movement and fades; a simulation of an aura profile step
  with a player pushing against at 0.5x, 1x and 1.5x the step has no per-frame reversal while pushing and lands
  smoothly when the player stops.
- `MouseSim` continuity helper: resumes within 180 ms and 20 degrees; refuses at 25 degrees or after 180 ms.
- `HandTurnTest` additions (leave existing tests as they are): `noiseScale = 0` removes the per-frame pulse/tremor
  and sway differences between two hands with identical draws while `noiseScale = 1` keeps them; all bounds still
  hold; hesitation dips at most to `1 - depth` and is 1 outside its window (every turn has one); axis warp keeps a
  unit vector and leaves zero-curve turns unchanged.
- Required checks: `./gradlew test --offline --tests '*HandTurnTest' --tests '*SteerBlendTest' --tests '*CameraStyleTest' --tests '*TurnShapeTest' --tests '*HeldViewSyncTest' --tests '*TurnModel*'` (or the exact existing classes) all pass.

## Task 2: Manual mode and Manual override

**Files (only these):**
- Create `src/main/java/dev/erebus/client/module/combat/crystal/ManualRules.java`
- Create `src/test/java/dev/erebus/client/module/combat/crystal/ManualRulesTest.java`
- Edit `src/main/java/dev/erebus/client/module/combat/CrystalAura.java`

**Interfaces / rules:**
- `public final class ManualRules` in `dev.erebus.client.module.combat.crystal`:
  - `public static boolean manualHeld(boolean manualMode, boolean manualOverride, boolean useHeld, boolean swordInHand)`
    returns `(manualMode || manualOverride) && useHeld && swordInHand` (override implies manual behaviour).
  - `public static boolean act(String requested, boolean manualHeld, boolean override, String activation, boolean chainLive, boolean borrowed)`:
    if `manualHeld`, only `"Always".equals(requested)` is true (manual mode lets any target be chosen, like Always);
    else if `override`, false for every mode (normal activation and chained hits are ignored);
    else `chainLive || borrowed ? "After a hit".equals(requested) : requested.equals(activation)`.
  - Javadoc each method.
- `CrystalAura`:
  - New fields `manualMode`, `manualOverride` (BoolSetting) in a new `group("Manual")` after the Activation group:
    - `"Manual mode"`, default `false`: while you hold right-click with a sword, place obsidian and a crystal at the
      best spot, or keep placing and breaking crystals on a base that is already there. Works alongside normal
      Crystal Aura, and skips Pause on use key while it is driving.
    - `"Manual override"`, default `false`: only manual mode works; normal activation and chained hit crystals are
      ignored. Turning it on also enables manual behaviour. Keep the toggle visible whether or not Manual mode is on.
  - Update `pauseOnUse` description to note it does not pause while Manual mode is driving with right-click and a
    sword.
  - `private boolean manualHeld()`: null-safe (`mc.player != null && mc.options != null`), returns
    `ManualRules.manualHeld(manualMode.get(), manualOverride.get(), mc.options.keyUse.isDown(), handItem().is(ItemTags.SWORDS))`.
    `handItem()` is the player's own slot while the aura's swap is held, otherwise the main hand, so a sword stays
    "in hand" while the aura briefly holds obsidian or a crystal.
  - `act(String mode)` delegates to `ManualRules.act(mode, manualHeld(), manualOverride.get(), activation.get(), chainLive(), borrowed)`.
  - `activationOver()`: return `false` while `manualHeld()`; return `true` if `manualOverride.get()` (manual mode
    ended); otherwise the existing usage-based logic unchanged.
  - `pauseReason(boolean idle)`:
    - skip the `pauseOnUse && mc.options.keyUse.isDown()` pause when `manualHeld()` is true (the held use key is the
      manual trigger);
    - in the `idle` block: if `!manualHeld()`: when `manualOverride.get()` return `"manual: hold right-click with a
      sword"`; otherwise keep the existing "waiting for a hit" / "waiting for key" checks. With manual held, no
      activation wait applies.
    - all other pauses (dead, menu, loading, using item, mining, spear, detached camera, busy hands, no weapon,
      server silent, setback) stay in force.
  - `idle()`: when `manualHeld()`, clear `standDownUntil = -1` and do not return for `standingDown()` (drawing a
    sword and holding right-click must start manual mode at once). When manual is not held, keep the existing
    stand-down wait.
  - `watchWeaponDraw()`: do not call `standDown()` while `manualHeld()` (drawing the sword is the manual setup, not
    a reason to stand down).
  - Everything else (spot search, fallback obsidian pass, place/break cycle, safety, hotbar, camera, input lock,
    Auto Pearl/Auto Hit Crystal chaining, status lines) keeps its current logic and reuses it. With Manual mode on
    and Activation "After a hit", holding right-click with a sword and no hit must run the normal search as if
    Always, use an existing obsidian/base/crystal when one gives a spot, and otherwise use the existing fallback
    pass to place obsidian then a crystal, then keep placing and breaking on the base (a crystal already standing is
    armed, broken and replaced). Releasing right-click ends manual driving (normal activation still applies when
    it is genuinely active and Manual override is off).
  - Update the `CrystalAura` class Javadoc with one sentence on Manual mode / Manual override.

**Tests:**
- `ManualRulesTest`: manual mode needs enabled (or override) + right-click held + sword in hand; override alone
  enables manual; manual held maps to Always (not After a hit / Hold key); override without manual held silences
  normal activation, chained hits and borrowed runs; without override, normal activation and chains behave as
  before.
- Required checks: `./gradlew test --offline --tests '*ManualRulesTest' --tests '*SelfDamageTest' --tests '*ThornsMemoryTest' --tests '*SpotSearchTest' --tests '*WorkingViewTest'` pass.

## Task 3: Documentation

**Files (only these):** `README.md`, `.github/release-notes.md`.

- Read the final Task 1 and Task 2 code and document exact values and behaviour (no invented numbers).
- `README.md`:
  - Camera style section: update "**Every turn has a hand behind it:**" for the added layers (per-turn wave
    variation, second sway harmonic, brief mid-turn hesitation, varied noise time constants, yaw/pitch asymmetry,
    with exact bounds from `HandTurn`), and add a "**Smooth against your mouse:**" bullet for the user-aware frame
    step, immediate-but-decaying yield (up to 85%, 0.2 s release), calmer noise while the mouse moves, dropped
    carry on a sign change, and the 180 ms / 20 degree hand-off continuation. Say unit tests/simulation only, not
    checked in game.
  - Crystal Aura section: add "**Manual mode and Manual override.**" describing the trigger (hold right-click with
    a sword), existing-base spam vs. obsidian-then-crystal when none exists, coexistence with normal activation,
    override-only-manual behaviour and that override implies manual, the skipped use-key pause, and that normal
    safety/settings still apply. Update the settings table with a `Manual` row for **Manual mode** (off) and
    **Manual override** (off), update the Safety pause sentence for the use-key exception, and mention manual mode
    in the module table row. Say checked by unit tests only, not checked in game.
  - Keep its existing style (simple English, short sentences, no marketing).
- `.github/release-notes.md`: add two bullets at the top of `### Next` (Crystal Aura manual mode/override; camera
  smoothness + more humanization), each with exact behaviour and "Checked by unit tests only, not yet checked in
  game." Keep the existing bullets untouched.
- Check: `git diff --check` and read the changed sections; no build needed for docs alone.

## Final verification

- Run the focused test classes from Tasks 1–2 and a full `./gradlew build --offline`; require pass and zero new
  warnings that fail the build. Run `git diff --check`.
- One `freebuff_auditor` call for the whole change; fix worthwhile findings; rerun the checks.
