# Handoff: stop Block Clutch / Auto Bridge catches from leaving the player on a knife edge

You are taking over work on **Erebus**, a Fabric client mod for Minecraft **1.21.11** (Java, Gradle,
package `dev.erebus.client`, repo `deepseek-acg/Erebus-Client`). This document is everything the previous
engineer learned that matters for this task. Read it all before touching code.

---

## 0. The task

**User's complaint (verbatim):** "There's still an issue where it often slips off the edge because it often
only does barely enough, meaning that a tiny player mistake afterwards may just lead to them falling off …
Optimally, it should be consistent enough that the user should be able to jump around bridges without any
worries."

In plain terms:

1. When **Block Clutch** saves the player after they get knocked off a bridge, or jump or walk off one, it
   often leaves them standing a few hundredths of a block from the edge of the last block it placed. Any
   small mistake afterwards (a tap of W or A/D, a bit of leftover momentum, a jump) drops them into the void.
2. The goal: a player can **jump around on a 1-wide bridge over the void without worrying**. Either the
   catch leaves real room, or the player is kept from walking or jumping off the edge, or both.

What counts as done:

- After any catch, the player rests at least ~0.45 blocks inside the platform in the travel direction,
  whenever the block budget allows it.
- While the player stands on blocks over the void, the mod stops them stepping off: an edge guard
  (safe-walk). This must not depend on a catch having just happened, but it should be a setting.
- A jump from a bridge that would land in the void gets caught, or is prevented when it's a walk-jump off
  the edge.
- Nothing fights the user when they deliberately leave. For example, with Auto Bridge active, or when they
  are over solid ground, the guard is a no-op.
- Unit tests for every geometric claim. All tests pass with `./gradlew build --offline`.

---

## 1. Hard rules (the user enforces these, don't break them)

**Input**
- **Combat/movement input is simulated raw input only:** `InputSim` (key states), `MouseSim` (mouse
  movement), and KeyMapping clicks.
  - No crafted packets.
  - No direct `gameMode.useItemOn(...)` / `gameMode.attack(...)` calls.
  - The only exception in the whole client is Crystal Aura's "Remove on hit". Placing a block = pressing
    the use key through `InputSim.use(...)` while the crosshair is on the face.
- **No silent rotations.** The camera the player sees must equal the rotation the server gets.
  - The only exception is **Keep view**, which uses `HeldView`. It is used by Auto Pearl Catch and Block
    Clutch: the player's *screen* keeps the old view while the real rotation turns.
  - Do not add new hidden rotations anywhere else.

**Code**
- **No Meteor Client code.** Don't copy from Meteor, and don't modify the sibling projects `nyx-client` or
  `mist-client` if you see them.
- Comments explain **why**, not what. Every class gets Javadoc.
- User-facing changes update `README.md` (the Block Clutch / Auto Bridge sections) and add a section to
  `.github/release-notes.md`.

**Git and PRs**
- Push only to branch `claude/youthful-pasteur-1gkv60`. Never force-push. Never push to `main`.
- PRs are **drafts**. Merge or release only when the user asks.
- GitHub access: `gh api` REST only. No GraphQL, so no `gh pr create`.
- Create a PR with:
  `gh api repos/deepseek-acg/Erebus-Client/pulls -f title=... -f head=claude/youthful-pasteur-1gkv60 -f base=main -f body=... -F draft=true`
- Commit messages end with:
  ```
  Co-Authored-By: <your model attribution line as your harness tells you>
  ```
  The previous engineer's lines were Claude's. Use whatever attribution your own harness requires.
- No model IDs in commits or PR text.

**Privacy (verbatim from the user):** "never put the user's email or personal details in anything external,
and don't upload their files to outside services without asking."

**Quality bar**
- Verify mechanics against decompiled vanilla code, not memory. Every claim in section 3 below was checked
  against decompiled 1.21.11.
- Self-review your diff before committing.
- Report test results honestly, including failures.

**After the user merges a PR, fast-forward the branch:**
```
git fetch origin main
git merge-base --is-ancestor HEAD origin/main   # must succeed
git checkout -B claude/youthful-pasteur-1gkv60 origin/main
git push -u origin claude/youthful-pasteur-1gkv60
```

**Release process (only when the user says "create the release"):**
1. Bump `mod_version` in `gradle.properties`. It is 0.9.36 now, so use 0.9.37.
2. Make sure `.github/release-notes.md` has a top section `## 0.9.37`.
3. Run `./gradlew build --offline`. It must pass.
4. Commit "Release 0.9.37" and push.
5. Dispatch the release workflow:
   `gh api -X POST repos/deepseek-acg/Erebus-Client/actions/workflows/release.yml/dispatches -f ref=claude/youthful-pasteur-1gkv60`
6. Wait for the run, then check `gh api repos/deepseek-acg/Erebus-Client/releases/latest`.
7. Open a draft PR.

---

## 2. Code map (relevant files)

All files are under `src/main/java/dev/erebus/client/`.

| File | Lines | Role |
|---|---|---|
| `module/movement/BlockClutch.java` | 720 | The module. Detects a fall into the void or a big drop, plans block placements, aims and clicks, then hands control back. |
| `module/movement/BridgeMath.java` | 615 | Pure geometry and physics; **unit tested**. Simulates flight, plans which cells to place and when, measures landing margin, and pads plans with a spare block. |
| `module/movement/Edges.java` | 78 | Shared edge prediction: "will next tick's step leave the floor?" Used by Block Clutch's edge guard and Auto Bridge. |
| `module/movement/AutoBridge.java` | 193 | Ninja-bridge assistant: crouch at the edge, place on the face under the crosshair. |
| `module/movement/AutoClutch.java` | 1009 | Pearl/wind-charge clutch module. Its static helpers `floor(...)` and `topOf(...)` are reused. |
| `input/InputSim.java` | 246 | Simulated keys. |
| `input/MouseSim.java` | 363 | Simulated mouse aim with a turn-speed profile. |
| `input/HeldView.java` | 181 | Keep-view camera hold. |
| `input/InputLock.java` | 51 | One module at a time owns movement input. |
| `input/Crosshair.java` | 412 | Crosshair raycast helpers. |
| `mixin/KnockbackMixin.java` | 47 | Notes knockback events. Block Clutch uses it to tell "knocked" from "own fall". |

Tests are in `src/test/java/dev/erebus/client/module/movement/`: `BridgeMathTest.java` and `EdgesTest.java`.
The suite has **464 tests, all passing**. `BridgeMath` is pure: it takes a `World` interface (block lookups)
and a `Body` record (position, velocity, size), so you can unit-test any scenario without Minecraft
running. **Make this your main verification tool.**

Modules are registered in `Modules.java`. `onPreTick` runs in registration order: BlockClutch, then
AutoBridge, then AutoClutch.

### 2.1 InputSim / InputLock / HeldView API

**InputLock**
- `InputLock.tryClaim(owner)`, `take(owner)`, `release(owner)`, `holder()`, `heldByOther(owner)`, `lost(owner)`.
- Only the holder may drive movement keys.

**InputSim**
- `InputSim.sneak(boolean)` forces the sneak key state. `sneakKeyDown()` is the current effective state;
  `sneakHeldPhysically()` is the user's real key.
- `heldPhysically(KeyMapping)` gives the real state of any key.
- `use()` clicks use. `selectSlot(int)` changes the hotbar slot.

**HeldView**
- `hold(who, profile)` must be called every tick while holding.
- `release(who)` starts the sync back to the real view.
- Also: `owner()`, `yaw()`, `pitch()`, `engaged()`, `syncing()`.
- The sync ends when the player's view meets the real view, after a 2 s limit, or when another module's aim
  takes over.

**Rule for sneak:** when a module stops forcing sneak, it must restore it to `sneakHeldPhysically()`. Never
leave it stuck down or up. The user hated having to re-press keys after a catch; that was fixed in 0.9.34,
so don't regress it.

### 2.2 Edges.java (current)

- `MARGIN = 1.2` stretches the predicted step for safety.
- `push(LocalPlayer)` uses the movement keys' current `isDown`, at full speed.
- `push(forward, strafe, yaw, speed)` is the pure version.
- `groundSpeed(p) = attribute MOVEMENT_SPEED * 0.21600002 / friction³`.
- `step(p) = (velocity + push) * 1.2`, horizontal only.
- `leaves(p, dx, dz, depth)`:
  - Looks for a floor under the hitbox shifted by (dx, dz), from `minY` down to `minY - depth`, using
    `AutoClutch.floor(topOf, minX, minZ, maxX, maxZ, fromY, toY)`.
  - `AutoClutch.floor` returns `NEGATIVE_INFINITY` when there is no floor; `topOf` counts water as floor.
  - Returns true when there is no floor within depth.

### 2.3 BlockClutch.java (current behaviour)

**Settings**

| Group | Settings |
|---|---|
| When | Min fall (6), Own falls (Void / Void and drops / Off) |
| Placing | Max blocks (4), **Spare block** (on), Let go of movement, **Edge guard** (3 s, 0–10, 0 = off) |
| Camera | Turn speed, Keep view, Look back, Swap back |

- Config is stored in `<gameDir>/config/erebus/modules.json`, keyed by module name. Setting ids are
  snake_case, e.g. `keep_view`, `edge_guard`.

**Flow**
1. **Start.** While not active, it watches for a fall: knocked by the KnockbackMixin, or an own fall
   depending on Own falls.
   - In **Void** mode an own fall only counts once steering back can't save the player (`canSteerBack`).
     Walk-offs that can still be steered back are left alone.
   - `yours = own && (onGround && (sneakKeyDown || AutoBridge.steering()) || canSteerBack(...))` means "this
     is the user's own movement, don't trigger".
2. **Plan.** Call `BridgeMath.plan(body, world, turnTicks, ..., maxBlocks, spare && !padded)`. It returns
   steps (cell, tick to click, face) that make the flight land.
3. **Act.** Claim InputLock, optionally take the camera (HeldView), aim with MouseSim, and click use on the
   tick each step comes due.
4. **Safe.** Once the run is placed, check whether the flight lands with the user's held keys
   (`safe(fly(withHeldKeys(p, body)), ...)`). If it does, give control back at once. Otherwise let go of the
   keys until touchdown.
5. **Touchdown.** For up to `SPARE_TICKS + 1` ticks after landing it may still place the spare block
   (`spareBlock(...)` → `BridgeMath.pad(...)`). Then `finish`.
6. **finish.** Keys go back to their physical state, the view is released or looked back, and if blocks
   were placed it sets `guardUntil = tickCount + edgeGuardSecs * 20`.
7. **guardEdge(p).** Runs every tick while not active. Within `guardUntil` it forces sneak when *all* of
   these hold:
   - no screen is open,
   - the player is on the ground,
   - jump is not down,
   - Auto Bridge is not steering,
   - `Edges.leaves(p, step, minFall)` is true.

   Otherwise it restores sneak to physical.

**Constants:** `HORIZON=30`, `FLIGHT=120`, `HIT_WINDOW=15`, `SPARE=4` (turn spare ticks), `TIMEOUT=60`.

### 2.4 BridgeMath.java (current)

- `plan(..., boolean spare)` picks the cheapest plan that lands. With spare it calls `widen(...)` when the
  plan has fewer steps than maxBlocks.
- `MARGIN = 0.3` is the target landing margin. `SPARE_TICKS = 3`. `HOLD = 0.15` is the minimum overlap of
  the hitbox with support for a landing to count. `CLEARANCE = 0.05`.
- `margin(Flight, Body, World, placed)` steps in 0.05 increments along `travel()` while `holdsAt` holds, up
  to `MARGIN`. It returns 0 when the flight doesn't land and `MARGIN` when there's no direction.
- `travel(f)` is the horizontal travel direction at touchdown, falling back to the overall displacement.
- `widen(...)`:
  - Finds the block the player rests on (`restingOn`) and candidate neighbour cells further along the
    travel direction (`beyond`).
  - Times the extra block along the flight *with the run placed*.
  - Rejects the extra if it comes after `touch + SPARE_TICKS` or would need a fall ≥ okFall.
  - Keeps it only if the margin grows by ≥ 0.05.
- `pad(...)` does the same for a player already standing on the run.
- `holds()` calls `holdsAt(x, y, z, ...)`.
- `overlaps()` treats feet exactly at a cell top as no vertical overlap.

### 2.5 AutoBridge.java (current)

- Settings: Min pitch (65°), Place (on).
- It engages when the player holds **S without W**, looks down (pitch ≥ min), stands on the ground, and has
  a placeable block in the main hand. It keeps engaging while sliding with no keys.
- Each tick it places on the side face of the block underfoot when the crosshair is on one, then crouches
  when `Edges.leaves(p, step, 0.6)`.
- `AutoBridge.steering()` is static. Block Clutch uses it to stay out of the way.
- It works well in tests: 10 of 10 runs without a fall at 120 ± 30 ms lag.

---

## 3. Vanilla mechanics you need (verified against decompiled 1.21.11)

**Sneak edge stop (`Player.maybeBackOffFromEdge`)**
- Applies only when `isStayingOnGroundSurface()` (= shift held), `isAboveGround(maxUpStep 0.6)`, and the
  movement's y ≤ 0.
- It then shrinks the x and z movement in 0.05 steps while `canFallAtLeast(dx, dz, maxUpStep)`.
- **It does not apply on the landing tick.** `isAboveGround` needs onGround, or fallDistance < 0.6, so the
  tick you land on is unprotected. **It also doesn't apply while jumping** (y > 0).
- So crouching stops walking off, but not jumping off, and not the first tick after a fall.

**Movement input**
- `KeyboardInput`: `moveVector = Vec2(impulse(left,right), impulse(up,down)).normalized()`.
- World rotation: `x = sx*cos(yaw) - sz*sin(yaw)`, `z = sz*cos(yaw) + sx*sin(yaw)`, yaw in radians.
  Forward at yaw 0 is +z.

**Speeds and friction**
- Ground push = `speed * 0.21600002 / friction³`. Block friction is 0.6 for most blocks, multiplied by
  0.91 for horizontal damping.
- Air push = 0.02, or 0.026 while sprinting.
- Order inside `travel`: add input, move, then apply friction (horizontal × friction·0.91 on ground, × 0.91
  in air; vertical (v − 0.08) × 0.98).
- Sprint-walking settles at about 0.28 blocks per tick. Walking is about 0.216. Sneaking is × 0.3.
- After you release the keys you still slide roughly 0.1–0.3 blocks. This "natural deceleration" is half
  of what the user is complaining about.

**Jumping**
- Initial vy is 0.42; peak height is about 1.25. A sprint-jump adds 0.2 horizontal in facing direction.
- A sprint-jump covers about 4 blocks horizontally on flat ground.

**Placing**
- The use click is handled in `handleKeybinds`, *before* `tickEntities`, so it uses the current hitbox.
- The game refuses a block that intersects the player's hitbox; touching is fine.
- The crosshair can't hit a face from behind its plane.
- Reach is about 4.5 blocks in survival.

**Hitbox:** 0.6 wide, so ±0.3 around the centre. On a 1-wide bridge the centre has at most ±0.2 of lateral
room before less than 0.6 of the box overlaps, and it falls once the overlap reaches 0, i.e. at ±0.8 from
the block centre.

**Ninja bridge geometry:** crouched at the edge, the eye is 0.3 past the edge. The crosshair hits the side
face of the block underfoot only at a pitch of about 77–82°.

---

## 4. Why it still does "barely enough" (root causes found so far)

1. **The planner minimises blocks.** It accepts any plan where the landing overlap ≥ `HOLD` (0.15), so the
   landing spot is often 0.05–0.15 inside the edge.
2. **The spare block has narrow conditions.**
   - Only 1 spare per catch, and only within Max blocks (4).
   - Only if it can be clicked by `touch + 3` ticks.
   - Only if it raises the margin by ≥ 0.05.
   - It only extends *along the travel direction*. When the rest point is inside the last block but close
     to its edge (0.1–0.15 short), there may be no neighbour cell the player isn't standing in or that
     the crosshair can hit in time.
3. **`MARGIN = 0.3` is the cap.** Even a "padded" landing is only measured out to 0.3. The user wants more.
4. **The edge guard is narrow.** It lasts only 3 s after a catch, is disabled while jump is held, only acts
   when the drop is ≥ Min fall, and only applies sneak.
   - Sneak doesn't help on the landing tick or during a jump (see section 3).
   - So "jump around on the bridge" isn't protected at all once the 3 s are up, or when jumping.
5. **Own jumps in Void mode only trigger once steering back can't save the player.** By then there's
   little time and the plan is often the minimum. A jump whose landing is off the end of the bridge gets
   caught late and lands barely on.
6. **Lateral sloppiness.** On a 1-wide bridge, a tiny A/D tap after landing slides the player off the
   *side*. The spare logic only looks along the travel direction.

---

## 5. Recommended fix plan (do these in order, test each)

### Step A: margin-aware planning in BridgeMath (unit-test first)

- Raise the target margin to about **0.45**. Make it a constant, e.g. `GOOD_MARGIN`. Keep `HOLD` at 0.15
  as the minimum for "lands".
- Change plan selection from "fewest blocks" to "fewest blocks **that reach GOOD_MARGIN**, else the most
  margin within maxBlocks". For example, score = `blocks * 1000 - round(margin * 100)` among plans that
  land, but prefer any plan with margin ≥ GOOD_MARGIN.
- Allow **up to 2 spare blocks** (loop `widen` while it improves the margin by ≥ 0.05, the steps stay
  < maxBlocks, and each extra is reachable in time). Consider raising Max blocks' default from 4 to 5.
- Measure margin in **both** horizontal axes:
  - along travel (forward room),
  - sideways (perpendicular to travel; on a 1-wide bridge widen to 2 wide if time allows).

  Prefer forward padding first; sideways padding is optional, nice-to-have.
- Tests to add to `BridgeMathTest`:
  - a knock at vz 0.5, 0.7 and 0.9 over the void from a 1-wide bridge: the resulting plan's margin ≥ 0.45
    when maxBlocks allows;
  - flat ground: no extra blocks, ever;
  - a run that is already down: `pad` adds blocks until margin ≥ GOOD_MARGIN or the budget is out;
  - "no extra block intersects the hitbox";
  - "every extra's click tick ≤ touch + SPARE_TICKS".

Look at the existing tests `aLandingOnTheEdgeGetsASpareBlock`, `noSpareBlockPastMaxBlocksOrWhereThereIsRoom`
and `aRunThatIsDownGetsItsSpareBlock` for how to build a `World` and `Body`.

### Step B: Bridge guard (always-on safe-walk over the void)

This is the part that makes "jump around without worries" possible. Add a setting to Block Clutch, e.g.
**"Bridge guard"** (Off / After catches / Always, default Always), or make it its own module. Behaviour:

- Every tick, when the player is on the ground, no screen is open, not flying or riding, not in water, not
  holding a ladder, Auto Bridge is not steering, and Block Clutch is not active:
  - predict next tick's step with `Edges.step(p)`;
  - if `Edges.leaves(p, step, depth)` with depth = Min fall (void or a big drop), force sneak; otherwise
    restore sneak to physical.

  This is what `guardEdge` already does. Generalise it from "3 s after a catch" to "always while the
  setting says so".
- **Jumps.** Sneak doesn't stop a jump off the edge. Two options:
  1. *Predict the jump landing.* When jump is pressed (or `InputSim`/`heldPhysically(options.keyJump)`) on
     a tick where the player is on the ground, simulate the jump arc with the held keys (BridgeMath has the
     flight sim: `fly`/`Flight`, used by `withHeldKeys`). If it lands in the void, i.e. there's no floor
     within Min fall at the landing x/z, **trigger Block Clutch's catch planning immediately** at take-off
     instead of waiting for `canSteerBack` to fail. That gives the planner the whole arc to place blocks,
     so it can afford GOOD_MARGIN.
  2. *Hold back the jump.* Only for a jump that would carry the player off; less fun. Prefer option 1.

  Do NOT suppress jump in general; the user wants to jump around.
- **Landing tick.** Vanilla doesn't back off on the landing tick. After touchdown (`onGround` changed from
  false to true), if the next step leaves the floor, also release the movement keys for 1 tick via the
  InputLock pattern Block Clutch already uses ("let go of movement"), or just force sneak one tick early:
  apply sneak when `!onGround && vy < 0` and the predicted landing spot plus one step leaves the floor.
- Respect the user. If they hold sneak physically, do nothing special. If the player is over solid ground
  within Min fall (normal terrain), the guard never triggers, so parkour on land is untouched.
- Don't fight Auto Bridge: it already handles its own crouching; `AutoBridge.steering()` → skip.

### Step C: own-fall catches trigger earlier

In Void mode, also trigger at **take-off** when the predicted flight (held keys, at the current yaw) lands
nowhere. This shares the code path of Step B option 1. Keep the old "can't steer back" trigger as a
fallback.

### Step D: docs and release notes

- Update `README.md`: the Block Clutch bullets, the settings table, and a Bridge guard paragraph.
- Add a section to `.github/release-notes.md`: `## 0.9.37` (don't bump the version unless asked to release).

---

## 6. How to build and test

**Build**
- `./gradlew build --offline` compiles and runs all unit tests. Use `--offline`; the dependencies are cached.
- `./gradlew test --offline --tests '*BridgeMathTest*'` gives a quicker loop.

**In-game test rig (optional, ephemeral; it may not exist in your session).** The previous engineer used:
- A vanilla 1.21.11 `server.jar`, flat world, `online-mode=false`, `gamemode=survival`,
  `spawn-protection=0`, on port 25565.
- A lag proxy (`tools/lagproxy.py 25567 120 30`): a small asyncio TCP proxy to localhost:25565 that delays
  each chunk 120 ± 30 ms each way, keeping order.
- Two dev clients launched under Xvfb (`:97` Tester, `:98` bot) with:
  ```
  DISPLAY=:97 LIBGL_ALWAYS_SOFTWARE=1 java -Xmx2G \
    -Dfabric.dli.config=<cfg> -Dfabric.dli.env=client \
    -Dfabric.dli.main=net.fabricmc.loader.impl.launch.knot.KnotClient \
    @build/loom-cache/argFiles/runClient net.fabricmc.devlaunchinjector.Main
  ```
  - The cfg is a copy of the loom-generated one with `--username Tester`, `--gameDir <dir>`, and
    `--quickPlayMultiplayer localhost:25567`.
  - Run `./gradlew classes` before relaunching; the dev launch uses the class directories.
  - If Xvfb dies, remove `/tmp/.X97-lock` and `/tmp/.X11-unix/X97` and restart it.
- Server commands typed through a fifo; key presses sent through XTest (python-xlib) to display :97.
- Scenarios that matter for this task:
  1. Walk along a 1-wide bridge (stone line at y=63 over the void, Tester at y=64), get hit by a bot or
     `/tp` with motion, and check where the Tester rests after the catch.
  2. Sprint-jump off the end of the bridge.
  3. Jump in place and with W along the bridge, repeatedly, for 20 s.
  4. Land a catch, then tap W, A or D. The player must not fall.
  5. Flat ground: the guard does nothing and no blocks are placed.
  6. Auto Bridge with S held and pitch 80°: it must still work, with no fights between modules.
- If you can't run the client, **say so in your report** and rely on unit tests. Don't claim in-game
  results you didn't observe.

**Earlier results for comparison (all at 120 ± 30 ms):**
- Knockback I knocks: 4 of 4 caught, 4 blocks.
- Own jumps: 4 of 4 caught, but the rest positions were 4.29, 3.57, 4.30, 4.30 on a run whose last block
  ends at z = 5.0 / 4.0. This is the "barely enough" problem.
- Auto Bridge: 10 of 10 never fell.

---

## 7. Pitfalls the previous engineer hit

1. **Clearance check.** A cell directly under feet that stand exactly on its top was rejected by the
   vertical clearance check. Fixed in `overlaps()`; don't reintroduce it.
2. **Spare timing.** Spare blocks must be timed along the flight *with the planned run placed*
   (`p.flight()`), not the free fall.
3. **Travel threshold.** `travel()` must not reject a short last move. The 0.05 threshold applies only to
   the overall-displacement fallback.
4. **Module overlap.** Block Clutch used to fire for one tick while Auto Bridge was bridging. The fix is the
   `yours` rule (crouched on ground or `AutoBridge.steering()`); keep it.
5. **Restore keys.** Any forced key state must be restored to the physical state when you stop. Forgetting
   this makes the user re-press keys, which they explicitly complained about.
6. **Large fills.** A `/fill` over 32768 blocks fails silently in rig scripts.
7. **Registration order matters.** BlockClutch's `onPreTick` runs before AutoBridge's. A guard in Block
   Clutch that forces sneak will be overridden or combined by Auto Bridge's own `setCrouch` in the same
   tick. Check `AutoBridge.steering()` first.
8. **AutoBridge.java may have been edited by the user.** Don't revert unexpected changes in it; ask or keep
   them.

---

## 8. Deliverable checklist

- [ ] BridgeMath: GOOD_MARGIN ~0.45, margin-aware plan choice, up to 2 spares; new unit tests pass.
- [ ] Bridge guard: always-on void safe-walk (setting), landing-tick protection, Auto Bridge excluded,
      sneak restored to physical.
- [ ] Jump take-off prediction triggers the catch early when the landing is in the void.
- [ ] No new packets, no new hidden rotations, no Meteor code.
- [ ] README and release notes updated.
- [ ] `./gradlew build --offline` is green; report the test count.
- [ ] Commit, push to `claude/youthful-pasteur-1gkv60`, open a **draft** PR with a summary and honest test
      notes.
- [ ] Don't release unless the user asks.
