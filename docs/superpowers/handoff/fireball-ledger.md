# Fireball Deflect ledger (copied from the git-ignored SDD workspace)


Commit SHAs below are from the old container; after `git am` of fireball-deflect-wip.mbox the same commits get new SHAs (same subjects).
Spec: docs/superpowers/specs/2026-12-18-bow-aim-and-bedwars-design.md (section 2). User approved the plans 2026-12-18.
Branch: claude/youthful-pasteur-1gkv60 (not main). Start HEAD bb933c9.

## Pre-flight scan
| Pair / task | Produces vs consumes | Found |
|---|---|---|
| T1 → T2 | Model, forecast(pos,vel,m,ticks), sweep(path,box) → threat/reachWindow use them | consistent |
| T2 → T3 | Threat/BlockHit/threat, Window/reachWindow, aim, desiredDirection, mustHitNow, mostUrgent → module | consistent |
| T3 → existing | InputLock tryClaim/release/lost/heldByOther, MouseSim.aim(y,p,Profile,true), returnTo(y,p,Profile,delay,who), stop(), InputSim.click(KeyMapping), BlockClutch.catching(); Modules order (BlockClutch l.30, AutoClutch l.32) | all exist with these signatures |
| T3 → T4 | FireballDeflect settings/suffix → rig + README | consistent |
| T1 self | sweepFindsFirstContact: leading face x+0.5 meets 4.6 at x=4.1 → segment 4, fraction 0.1 | agrees; fitFallsBackOnFewSamples "reversal → inertia negative" depends on data |
| T2 self | ownFireballFlyingAwayIsNoThreat: path starts at your eye, so its first swept box already overlaps `you` → by the letter "direct" | CONFLICT with review focus 2 |
| T3 self | stage rules vs listed tests | agrees |
| T4 self | summon NBT Motion / acceleration_power / Owner (int-array UUID) valid in 1.21.11 | agrees |

Ruling: T2 direct-hit test ignores contact on segments that start already overlapping `you` (grown) while the fireball's distance to your box centre grows along the segment — a fireball leaving you is not incoming; contact counts once it approaches — why: review focus 2 and the spec's own-fireball anti-goal override the plan's literal "swept box meets you" — cost if wrong: a fireball spawned inside your box that then turns back is missed (vanilla fireballs don't turn).
Ruling: T1 fitFallsBackOnFewSamples — the reversal data must drive the fit out of the valid range (inertia outside [0.5,1] or accel outside [0,0.5]); the implementer picks data that does so and asserts VANILLA — why: the plan pins the fallback, not the exact negative value — cost if wrong: none beyond test wording.
Task 1: DONE 1d24030 (6/6, suite green); review dispatched (sonnet) -> task-1-review.md
Task 1: complete (commits bb933c9..1d24030, review clean)
minor (deferred): FireballFlight.java:52 — 1e-9 determinant threshold is tight; near terminal speed a barely non-degenerate fit can be noisy (range checks still catch wild values).
minor (deferred): FireballFlightTest.java:49-50 — the reversal case falls back because accel fits at −3.5 (inertia lands on the 0.5 boundary), not inertia ≈ 3 as the report says; test still valid.
Task 2: DONE 9e37890 (10 tests, 865 suite); review dispatched
Task 2 review (task-2-review.md): spec ❌ / Important — DeflectMath.java:128-140 aim turns towards the box centre, whose ray can enter the pick box only beyond reach at the edge of reach (eye origin, fireball (4.4,1.4,0), reach 3, desired (0,0,1) → returned view misses although reachWindow says in reach); partly plan-mandated ("slerp towards the box centre").
Task 2: Ruling: aim turns towards the pick-box point nearest the eye (not the centre) — why: the spec needs a click that lands whenever the fireball is in vanilla reach, and the plan's "towards the centre" was a means to that end; the nearest point is in reach whenever reachWindow says so — cost if wrong: slightly more bend than needed near the box centre (none at the edge).
Task 2: Ruling: "−30° pitch" means 30° below the horizon (y = −0.5 for a unit vector) — the implementer's reading — why: the plan's own gloss "into the ground in front of you" — cost if wrong: none (only steep-down throwers are lifted).
Task 2: minor (deferred): DeflectMath.java:92 — contact on the same tick as the block hit counts as direct (brief: "before"); only the mostUrgent tie-break changes.
Task 2: minor (deferred): DeflectMath.java:79 — literal 0.5 duplicates FireballFlight.HALF_SIZE.
Task 2: minor (deferred): DeflectMathTest reachWindowBounds — path length equals untilTick, so the cap is not pinned.
Task 2: minor (deferred): DeflectMathTest desiredFallsBack — thrower-below case is straight down; no oblique case pins heading-kept-while-lifted.
Task 2: minor (deferred): DeflectMathTest has no class Javadoc.
Task 2: minor (deferred): plan Step 2 RED compile-failure run skipped (reported openly).
Task 2: fix round 1 — 831f22d (aim turns towards the nearest pick-box point; test aimReachesBoxAtEdgeOfReach); scoped re-review dispatched (sonnet).
Task 2: fix round 1/5 (1 addressed, 0 open — aim edge of reach; commits 9e37890..831f22d)
Task 2: minor (deferred): DeflectMath.java:106 returns the desired direction when the eye is within ~3e-5 outside the box even if that ray does not enter (unreachable in practice).
Task 2: complete (commits 1d24030..831f22d, review clean after round 1)
Task 3: Ruling: the stage machine's `threat` input is true only when the most urgent threat's reach window starts within the ticks the turn needs (angle ÷ lower turn speed + 2 ticks) or it is already in reach; threatened() still reports any tracked threat — why: spec anti-goal (camera stays free in a melee trade until a deflect actually needs it); the plan's IDLE→TURN "on threat" would turn up to 30 ticks early — cost if wrong: a late start on very fast fireballs (margin covers 2 ticks).
Task 3: DONE 0c1b7ec (9 stage tests, 875 suite); review dispatched (opus)
Task 3 review (task-3-review.md): spec ✅; Needs fixes — I1 FireballDeflect.java:386 block-hit blast point taken before the move (vanilla explodes at the clip hit point) → near-front landings missed; I2 :329-330/:354-373 your own fireball/wind charge (fireball jump, self-launch) counts as a threat and gets "deflected"; I3 :283 in-reach aim leads one tick short (aim set in tick k is sent end of k+1, used by the click in k+2 → path[2]).
Task 3: Ruling (I2): skip projectiles whose spawn-time owner is you until their observed velocity has turned more than 90° from the first one seen (an enemy hit it back) — why: owner is only known from the spawn packet; reviewer's fix matches the spec's own-fireball anti-goal — cost if wrong: your own fireball deflected back by an enemy at a shallow angle (<90°) isn't caught.
Task 3: minor (deferred): FireballDeflect.java:215-220 — with the attack key unbound, every threat still claims the hands and turns the camera before dropping; check the bind before claiming.
Task 3: minor (deferred): FireballDeflect.java:67 — `private Object level` should be ClientLevel.
Task 3: minor (deferred): FireballDeflect.java:251-274 choose() — unreachable threats are dropped before mostUrgent (sensible, needs a why-comment); TURN stickiness and turn angle not unit-tested.
Task 3: minor (deferred): wind charges are in scope (spec "any AbstractHurtingProjectile"), but the 3-block fireball danger radius turns the camera for nearby wind-charge bursts — say so in the README (Task 4).
Release 0.9.63 (41d15b4) cut from bb933c9 + docs at user's request; Fireball commits moved to local branch fireball-deflect-wip (incl. partial fix round 1 as a WIP commit, agent stopped by a container restart).

Task 3 review (before fix round 1): spec ✅, Needs fixes — the three Important findings are in HANDOFF.md section 4.2.
