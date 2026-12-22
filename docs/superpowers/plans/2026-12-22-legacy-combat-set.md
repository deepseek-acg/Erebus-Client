# 1.8 Combat Set Implementation Plan

> **For agentic workers:** executed inline in one session, task by task, tests first for every pure rule.

**Goal:** six legacy-side combat modules built around the 1.8 hurt window.

**Architecture:** pure rules in `module/combat/legacy/`, one class per module in `module/combat/`, a shared
`LegacyModule` base. Sides are symmetric: `Module.modernOnly()` and the new `Module.legacyOnly()`.

**Spec:** `docs/superpowers/specs/2026-12-22-legacy-combat-set-design.md`

## Global constraints

Real input only (`InputSim`, `InputLock`, `MouseSim`); keys through `setKey`/`handBack`; vanilla reach; saved settings and
the modern side keep behaving as before; lines up to 120 characters; tests on the rig before it is called done.

## Review focus

- Switching sides with modules on, and a config saved on one side and loaded on the other.
- A hit that is refused (out of reach, blocked by the server): the next click must not wait for a window that never opened.
- Menu, death, world change or toggling off in the middle of a block, tap, throw or meal: no key left down.
- The player presses attack, use or a slot key in the middle of any of them.
- An S tap on a one-block bridge.

## Tasks

1. **Sides.** `CombatRules.blocked(legacy, combat, modernOnly, legacyOnly)`, `keepOff` alike; `LegacyMode.blocked/apply/
   settle`; `ModuleManager.onSide(m, legacy)` for list, search and counts; `onKey` skips a ruled-out module when another
   with that key can run. Tests: `CombatRulesTest`.
2. **Clock and target rules.** `LegacyCombat.ticksToOpen(own, onTheWay, hurtTime, sinceHit, ping)`,
   `LegacyHitMemory.ticksToOpen(target)`; `TargetFilter` taken out of Trigger Bot. Tests: `LegacyCombatTest`.
3. **Clicker.** `ClickerPlan` (pure: wait, swing, click) and `LegacyClicker`; `Approach` taken out of Auto Clicker; the
   attack-step hook asks it. Tests: `ClickerPlanTest`.
4. **Sword Block.** `BlockPlan` (pure: up or down this tick) and `SwordBlock`. Tests: `BlockPlanTest`.
5. **Combo.** `ComboPlan.tapOver(...)` and `LegacyCombo`. Tests: `ComboPlanTest`.
6. **Knockback.** `LegacyKnockback`, with `KnockPlan.facingInto(...)`.
7. **Rod.** `ThrowPath` (pure flight and hit tick) and `LegacyRod`. Tests: `ThrowPathTest` against the game's own numbers.
8. **Heal.** `HealPlan` (pure: which remedy, if any) and `LegacyHeal`. Tests: `HealPlanTest`.
9. **Clean up, rig, docs.** Remove the legacy branches the modern-only modules no longer need; game tests; README, release
   notes, PR.
