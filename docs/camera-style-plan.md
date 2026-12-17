# Camera style: recording your own camera movement, and turning it into turns that look like yours

A plan for a setting that watches how *you* move the mouse and builds a profile from it, so the modules that turn
the camera for you can turn the way you would. What is built is recorded in the status below; the rest is still a plan.

Written against the code as it stands on branch `freebuff/eb94bb0179d551de2e403f61`.

> **Status:** phases 1 and 2 are built — `CameraRecorder` (the opt-in ring buffer), `CameraProfile` (segmentation and
> the learned statistics, with `toJson`/`fromJson`), the Client page's **Camera style** (Off / Recorded, Start
> recording / Stop and build, Delete recording, and `config/erebus/camera.json`) and the `MouseSim.aim` seam that
> shapes every turn through it inside the module's own speed range. Phase 3 (per-module opt-outs and sharing) is not
> built.

---

## 0. The short version

- **Record what the player does, never what a module does.** The capture point already exists:
  `MouseHandlerMixin.erebus$syntheticMouse` calls `MouseSim.noteUserMovement(accumulatedDX, accumulatedDY)` *before*
  anything synthetic is added, and only while no screen is open.
- **Store a profile, not a recording.** Raw logs are large, tied to one sensitivity, and tempting to replay against a
  live target that has already moved. A profile is a handful of distributions.
- **One seam, in `MouseSim`.** `MouseSim.aim(...)` already takes a `Profile`; a profile override applied there reaches
  every module that turns the camera (every `new MouseSim.Profile(...)` site) without touching any of them.
- **It is personal data.** A recording of your mouse is a behavioural fingerprint. Opt-in, `personal`, kept out of
  shares by default, one button to delete.
- **Ship it in three steps:** recorder + profile (phase 1), the opt-in "Camera style" override (phase 2), then
  per-module opt-outs and sharing (phase 3). Phase 1 is testable without a client; phases 2 and 3 need one.

---

## 1. What to record

Per frame, at the moment `noteUserMovement` already fires (the game's own mouse handling, before any synthetic
counts):

| Field | Why |
|---|---|
| `dYaw, dPitch` signed degrees for the frame | What `noteUserMovement` already computes from the raw counts (`counts × degreesPerCount`, with `invertMouseX/Y` applied), so a profile is sensitivity-independent and a sensitivity change mid-recording cannot corrupt it. |
| `degreesPerCount` at that frame | Yaw is `(0.15 · 8 · (0.6s + 0.2)³)` per count, *cubic* in sensitivity (and ÷8 again while scoping: `MouseSim.degreesPerCount`). Kept as metadata for display and to reject a profile recorded at a wild sensitivity, not to rebuild the angle. |
| `t` (ns or ms since the recording started) | Needed for speed, pauses and segmenting. A tick counter is too coarse at 20 Hz for flicks. |
| `scoped` flag | A spyglass divides degrees-per-count by 8 again. Recorded so scoped frames can be left out of the profile: a scoped pan is deliberately slow and is not one of your flicks. |

Do **not** record: chat, names, the server address, the dimension, coordinates, the items held, or the target. The
frame data is enough, and the rest is dangerous in a config file.

Record the player's movement **only**: the mixin calls `noteUserMovement` at the head of
`handleAccumulatedMovement`, before `AimAssist.frameDelta` adds its pull and before `MouseSim.frameDelta()` supplies
a synthetic turn, so neither is captured. Aim Assist's pull already sits *after* the capture point and needs nothing
moved; the only open question is whether those frames should be marked `assisted = true` anyway, so a profile learned
while Aim Assist was pulling is not mistaken for the player's own hand. Marking is optional and can be added in
phase 1.

## 2. How to capture it

- A rolling ring buffer in a new `dev.erebus.client.input.CameraRecorder` (or `recording/`), fixed size (about 20 s
  at 240 fps ≈ 4 800 frames), written from the mixin. Zero allocation in the hot path: three `double[]` arrays and a
  head index, exactly like `MouseSim`'s existing `moveAt`/`moveYaw`/`movePitch` samples, just larger and with
  timestamps.
- **Segmentation into "a turn".** A flick is a burst followed by a pause:
  1. A frame is *moving* if the angular delta over it is above a small floor (a count or two, plus a velocity gate so
     a slow drift isn't a flick).
  2. A *segment* starts on the first moving frame after at least `gap` (say 120 ms) of stillness, and ends when the
     movement has been under the floor for `gap`.
  3. Segments shorter than ~40 ms or smaller than ~1.5° are dropped (noise, a nudge).
  4. A segment followed by movement **in the opposite direction** within `gap` with smaller magnitude is recorded as
     *overshoot + correction*, not as two flicks.
- **Tracking vs flicking** is a kind of segment, not a separate recorder: a segment whose angle is under ~10° but
  whose duration is over ~250 ms, or whose direction reverses more than once, is tracking. Tracking segments feed the
  noise/jitter statistics, flicks feed the speed/overshoot statistics.
- End of a recording, a world change, and turning the setting off all end the buffer cleanly (no half segment).

## 3. What the profile should contain

`CameraProfile` (a record, JSON-serialisable, versioned) holding distributions, not samples:

| Statistic | Meaning | Feeds |
|---|---|---|
| `flickPeakP50/P90` (°/s) | Peak speed of flicks | `Profile.maxSpeed` |
| `flickT90P50` (ms) | How fast a flick gets going | `Profile.ease` |
| `durationVsAngle` (a small log-log fit or 3–4 buckets) | 30° takes you 90 ms, 120° takes 180 ms | turn pacing; today a turn's shape ignores its size |
| `overshootChance`, `overshootDegP50/P90`, `overshootMin` | How often and how far you pass the target and come back | `Profile.overshootChance/Deg/Min` (all 0 today in most modules) |
| `correctionFrames` | How quickly the correction comes | new: a short delay before the return |
| `curveP50` | How far your path bows | `Profile.curve` |
| `axisRatio` | Vertical vs horizontal speed | new: `Profile` has no per-axis speed |
| `pauseP50/P90` (ms) | Between your turns | new: pacing between module turns |
| `trackingNoiseSigma` (°/frame) | How much your hand shakes while tracking | new: replaces a fixed jitter |
| `sensitivityAtRecord` (°/count) | For display and to reject a profile recorded at a wild sensitivity | — |

Mapping is deliberately **partial**: `Profile` has `maxSpeed`, `minSpeed`, `ease`, `curve`, `overshootChance`,
`overshootDeg`, `overshootMin`. A real profile wants `axisRatio`, `pause` and `trackingNoise`, which do not fit. Two
options, in order of preference:

1. **Add a small `CameraProfile` sidecar** consulted only where it matters (`frameDelta`'s per-axis scaling and the
   pause between turns), leaving `Profile` unchanged. Nothing breaks for callers that don't use it.
2. Extend `Profile` with three fields defaulted so every existing `new Profile(...)` keeps compiling.

Option 1 is smaller and does not touch the 13 construction sites.

## 4. How modules would use it

- **The seam is `MouseSim.aim(...)`.** It already takes the `Profile`; a global "Camera style" on the Client page
  (Off / Recorded) makes it blend the incoming profile towards the recorded one for as long as the turn is running.
  Every module that turns the camera — Aim Lock, Crystal Aura, Anchor Aura, Auto Safe Anchor, Crystal Guard, Auto
  Pearl, Auto Hit Crystal, Auto Pot, Auto Mace, Elytra Fly, Xp Optimizer — is covered with **no per-module change**,
  because they all funnel through that one method (`returnTo` builds its own `Profile` but calls `aim` too, so a look
  back is shaped by the same seam). Aim Assist is the exception: its pull is added in the mixin, not through `aim`,
  which is why section 1 treats it separately.
- **What it must not override:** `maxSpeed`/`turnSpeed` stays the module's own setting. A recorded peak of 2 000 °/s
  must not make Aim Lock's deliberate 900 °/s cap into a snap; the profile shapes the *path* (ease, curve,
  overshoot, jitter, per-axis ratio) and clamps under the module's own maximum. This is the same rule Aim Assist
  already follows: shape, never exceed the caller's cap.
  Every camera turn speed is now a two-ended `RangeSetting` (`low`–`high`), so the clamp has two ends to respect: a
  profile may shape the path *between* the range's ends, never replace either end. A recorded peak above the range's
  high end is clamped to it; one below its low end is raised to it, so a range the player set deliberately is never
  quietly overridden by a recording.
- **Per-module opt-out** (phase 3): a `Recorded style` switch on each module's Camera group, on by default once the
  global one is on. Modules where the turn is functional rather than cosmetic (Elytra Fly's heading *is* steering)
  get it off by default, since following the recorded flick shape there changes where you fly.
- **Where the setting lives:** the Client page (global) plus a `CameraRecorder` status line, matching how
  `betterVisuals` and `tagSize` already work. Module-level is the wrong place: the same profile should apply
  everywhere.

## 5. Safety and privacy

- **Opt-in**, default **off**. The recorder only runs while a recording is armed ("Start recording", "Stop and
  build"), so nothing is collected by default even silently.
- **`personal`** on the setting (`Setting.personal()`, which `SettingsShare.filterSettings` already honours), so it
  is excluded from shared settings unless explicitly requested. A mouse profile is closer to a friend list than to a
  turn speed.
- **Storage:** `config/erebus/camera.json`, next to the other small JSON files — a profile is a few hundred bytes.
  Raw frames are **not** written to disk at all; the ring buffer is memory-only and is discarded once the profile is
  computed. That removes the "recording file lying around" problem.
- **Delete:** one button on the Client page ("Delete recording"). It resets
  to the built-in defaults and removes the profile from `camera.json`.
- **Never record** chat, names, server addresses, coordinates or the target (section 1). The `settings()` text for the
  setting should say plainly what is and isn't kept.

## 6. Anti-cheat realism: what this fixes and what it doesn't

**Fixes:** constant angular velocity (the most common tell), identical overshoot on every flick, a rock-steady
tracking path, one fixed curve, and a fixed axis ratio. Those become distributions drawn from your own hand.

**Does not fix, and must not pretend to:**

- **Reaction time.** A recorded profile knows nothing about when a person would have noticed. The module's own
  reaction delay (Auto Mace has one; Aim Lock does not) still has to come from a setting, not the recording.
- **Perfect tracking.** Following a live target's exact box every tick is *more* accurate than a person. The profile
  can add the jitter, but a module that reads the target's velocity directly still tracks too well.
- **A literal replay against a live target.** Replaying a recorded path's *coordinates* against a moving opponent is
  both futile and conspicuous: it is the shape of the movement that transfers, never the path.
- **Sensitivity mismatch.** A profile recorded at 2 000 % sensitivity replayed under a module's own cap is fine; the
  reverse (recorded at 20 %, applied as a "flick style" at 1 000 °/s) would be a shape nobody makes. Clamp the
  profile's peak to the module's own maximum and to a sane absolute ceiling.

## 7. Phased plan

**Phase 1 — recorder and profile (no behaviour change; built).** `CameraRecorder` (buffer + segmentation, no disk),
`CameraProfile` (the record above, plus `toJson/fromJson`), a pure `CameraProfile.learn(List<Segment>)` that does the
statistics, and a unit test suite around it: a synthetic flick (ease-in/out, overshoot, pause) must come back with
peak/ease/overshoot within tolerance; two flicks in opposite directions; a pure tracking segment must not be counted
as a flick; a segment under the floor is dropped; fewer than N segments refuses to build a profile ("not enough of
your movement recorded"). All of this is pure math and runs in `./gradlew test`.

**Phase 2 — apply it, narrowly (built).** The Client page's "Camera style" (Off / Recorded, Start recording / Stop and build, Delete recording), `config/erebus/camera.json`, and the `MouseSim` seam, shaping ease, bow and overshoot under each module's own cap while keeping both ends of its speed range. Hand jitter and the per-axis pitch/yaw speed are **not** applied: they would need `frameDelta`, and a wobble on a path a module clicks along costs accuracy rather than looking human. This needs a live client to judge the feel; the acceptance question is only "does a module's turn look like the hand it learned from", which cannot be automated.

**Phase 3 — per-module control and sharing.** Per-module opt-outs (Elytra Fly off by default), an export/import of the
profile as a small JSON (same shape as `SettingsShare` parts), and a status line in the module list while a module is
running on a recorded style.

**Deferred:** adaptive learning during normal play (recording continuously and refitting), per-server profiles, using
the profile to drive `AimAssist`'s pull strength, and the two stats phase 2 leaves alone — hand jitter
(`trackingSigma`) and the per-axis speed (`axisRatio`) — which belong in `frameDelta`, not at the `MouseSim.aim` seam.

## 8. Risks

- **Feel is unverifiable here.** No Minecraft client is available, so phase 2's smoothness and phase 1's segmenting
  thresholds can only be reasoned about, not seen.
- **The buffer costs a little frame time.** A few thousand `double` writes per second is nothing, but the segmentation
  pass must not run per frame: it runs on "stop recording".
- **One profile for every situation** (a close fight, a long survey pan) averages into a style nobody has. Bucketing
  by turn size (section 3) helps; if it doesn't, phase 3 should add a "style by situation" split rather than
  pretending one number set covers everything.
- **A profile is a fingerprint.** The privacy defaults above are load-bearing, not decoration.
