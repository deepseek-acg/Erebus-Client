# Handoff: finish Fireball Deflect, Anti Void and Bedwars Intel

You are taking over work on **Erebus**, a Fabric client mod for Minecraft **1.21.11** (Mojang mappings, Java 21,
package `dev.erebus.client`, repository `deepseek-acg/Erebus-Client`). The previous agent ran out of the user's usage
budget. This file is everything it knew that is not already in the repository. Read all of it before you change
anything. Do the work in the order of the checklist at the end.

The user built this client mainly for the 6b6t anarchy server (Grim + NoCheatPlus), also plays 2b2t, 5b5t and others,
and is setting up an anarchy BedWars server with friends: BedWars1058 (only light, non-gameplay changes) on a modern
Paper server with a 1.8-combat plugin and its own anticheat that only stops movement and reach exploits.

---

## 1. Where things stand

- **Released:** 0.9.63 (GitHub release `v0.9.63`): the predictive bow / crossbow / trident aim in Aim Assist, with its
  review fixes (bridging targets, teleports, habits learned whatever you hold, start state from arrivals).
- **Pushed, not released:** commit `e5009f2` on branch `claude/youthful-pasteur-1gkv60`, "Bow aim: no lead while a
  track settles after a short teleport". It fixes 0.9.63's known issue (after a 6 to 9 block pearl or setback the
  fallback aim swung past the landing for two ticks). 851 unit tests pass; **not yet checked on the test server**.
  The release notes already have a `### Next` bullet for it.
- **Open PR:** <https://github.com/deepseek-acg/Erebus-Client/pull/61> (draft, "Release 0.9.63: smarter bow aim fixes
  and docs"), head `e5009f2` plus whatever commit added this handoff folder. Merging is the user's call, never yours.
- **Fireball Deflect: half done, NOT in the repository's history.** Its commits only existed in the old container, so
  they are saved here as a patch series: `docs/superpowers/handoff/fireball-deflect-wip.mbox` (5 commits, based on
  `bb933c9`, applies cleanly on `e5009f2` with `git am -3`; with it applied, `./gradlew test --offline` gave 879 tests,
  0 failures). See section 4.
- **Anti Void and Bedwars Intel:** planned, approved by the user, not started. See sections 5 and 6.
- **Design spec (approved by the user):** `docs/superpowers/specs/2026-12-18-bow-aim-and-bedwars-design.md`.
- **Plans (approved by the user):**
  - `docs/superpowers/plans/2026-12-18-fireball-deflect.md`
  - `docs/superpowers/plans/2026-12-18-anti-void.md`
  - `docs/superpowers/plans/2026-12-18-bedwars-intel.md`
- Decisions made along the way that are not in the plans are in this folder:
  - `fireball-ledger.md`: the Fireball Deflect pre-flight table, rulings and deferred minor findings.
  - `bow-rulings.md`: every ruling and deferred minor from the bow work, for the record and for the final review.

## 2. Rules you must follow (the user's standing instructions)

**Combat input and what is off limits**
- Combat modules use **simulated raw input only**: the camera through `MouseSim`, keys through `InputSim`
  (`InputSim.click(mc.options.keyAttack)` etc.), and the hands held with `InputLock`. **No crafted packets.**
  Silent rotations only through the existing opt-in Keep view option.
- Some packet modules (FakeLag, Backtrack, KnockbackDelay, HitFlick, BlockHit, Blink) are hidden behind a terminal
  `unlock` command and the owner's passphrase. Leave that mechanism alone. **Never ask for, accept or log the user's
  passphrase.**
- Reach stays vanilla (`mc.player.entityInteractionRange()`).
- **No Meteor Client code. No cracked Vape code.** (The user offered their own past work, including cracked Vape code;
  the previous agent declined the Vape part. Their own original work is fine to use if they hand it over.)
- Never modify the user's other projects nyx-client or mist-client.

**Privacy**
- Verbatim from the user: "never put the user's email or personal details in anything external, and don't upload
  their files to outside services without asking."

**Git and GitHub**
- Push only to the branch your session tells you to use. The previous one was `claude/youthful-pasteur-1gkv60`; if
  your session gives you a different branch, start it from `origin/claude/youthful-pasteur-1gkv60` (fetch it by name).
- Never force-push. Never rewrite pushed history. Pull requests are drafts. Merge or release **only when the user
  asks**.
- After the user merges a PR, fast-forward the working branch: `git fetch origin main`, check
  `git merge-base --is-ancestor HEAD origin/main`, then `git checkout -B <branch> origin/main` and push normally.
- Use `gh api` (REST) for GitHub. GraphQL and `gh pr` / `gh issue` may be refused in this environment.
- End every commit message with the attribution lines your own session gives you (the previous agent's were
  `Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>` and a `Claude-Session:` URL). If you dispatch subagents,
  check every commit they make has exactly your trailer (one once wrote the wrong model name).
- End PR bodies with the attribution your session specifies. When you edit a PR body you fetched, first strip the
  footer GitHub appends.
- Never put model names or IDs in commits, PR titles or bodies, or code.

**Quality bar**
- Check game behaviour against the decompiled **1.21.11** sources before relying on it. The old container had them
  decompiled; in a new one, run `./gradlew genSources --offline` and read the Mojang-mapped sources from the Loom cache.
- Test on the test server (section 7) and report results honestly, including misses, alerts and anything you could
  not run. If you cannot rebuild the test server, say so plainly rather than claiming a feature works.
- TDD for pure logic. Comments say *why*. Every class has Javadoc. Added code lines ≤ 120 characters (single-line
  table rows and release-note bullets are exempt). No debug code in commits: if a stop hook asks you to commit
  uncommitted debug edits, revert them instead.
- Every user-facing change goes into `README.md` and `.github/release-notes.md` under `### Next`, with measured
  results where there are any.

**Release process (only when the user asks)**
1. Bump `mod_version` in `gradle.properties` (next is **0.9.64**).
2. Rename the top `### Next` in `.github/release-notes.md` to `### New in 0.9.64`.
3. `./gradlew clean build --offline`, then regenerate `build/loom-cache/argFiles` with
   `DISPLAY= timeout 300 ./gradlew runClient --offline -q` (it fails without a display but writes the arg files).
4. Commit "Release 0.9.64", push.
5. `gh api -X POST repos/deepseek-acg/Erebus-Client/actions/workflows/release.yml/dispatches -f ref=<branch>`
6. Check `gh api repos/deepseek-acg/Erebus-Client/releases/latest` shows the tag and `erebus-0.9.64.jar`.
7. Update the open PR's title and body.

## 3. How the previous agent worked (keep doing it this way)

It used the **superpowers** skills: `subagent-driven-development` (SDD) to execute each plan. For each task, a fresh
implementer subagent works from a brief made from the plan's header plus that task's text, then a fresh reviewer
checks spec compliance and quality. Any Critical or Important finding goes through a fix round: resume the
implementer, then a scoped re-review, up to 5 rounds. After the last task comes one whole-branch review on the most
capable model, with one fix wave and one scoped re-review. If your environment has these skills, invoke
`superpowers:subagent-driven-development` with the plan file. If not, follow the same loop yourself.

- Keep a ledger per plan (the skill uses a git-ignored `.superpowers/sdd/<plan>/progress.md`). Record every decision
  you take on the user's behalf as `Ruling: <what> — <why> — <what it costs if wrong>`, and every minor finding you
  defer.
- At the end of each plan, list all rulings and deferred minors in your message to the user.
- Don't stop to ask between tasks. Stop only for something irreversible, a security-sensitive action, an outward
  action such as a merge or release, or a plan so broken that every way forward is a guess.
- Don't run `./gradlew clean` or `runClient` while a test-server client is running from this checkout's `build/`.

## 4. Fireball Deflect: finish it

Plan: `docs/superpowers/plans/2026-12-18-fireball-deflect.md`. Tasks 1 and 2 are done and reviewed clean. Task 3 is
implemented and reviewed, and its first fix round is written but not re-reviewed. Task 4 is not started.

**Step 4.1: bring the commits back.** From your branch at `e5009f2` or later:
`git am -3 docs/superpowers/handoff/fireball-deflect-wip.mbox`
This adds five commits, in this order:
1. Flight forecast (`FireballFlight`)
2. Threat, reach window and aim (`DeflectMath`)
3. Aim towards the nearest pick-box point (Task 2's fix round)
4. Module (`FireballDeflect`, `DeflectStages`, registration in `Modules.java` after `AutoClutch`)
5. WIP: Task 3 fix round 1, partial and unreviewed

Run `./gradlew test --offline` (expect about 879 tests, 0 failures). Delete `fireball-deflect-wip.mbox` in a later
commit once the commits are pushed.

**Step 4.2: finish Task 3's fix round 1.** The Task 3 review (spec ✅, "Needs fixes") had three Important findings.
The WIP commit appears to address all three, but nobody has checked:
1. *Blast point:* `FireballDeflect.firstBlockHit` took the block-hit explosion at the fireball's position before the
   move. Vanilla (`AbstractHurtingProjectile.tick`, `LargeFireball.onHit`) moves it to the clip hit point first and
   explodes there, so a fireball landing about 2.5 blocks in front of you was not counted. The fix uses
   `r.getLocation()`.
2. *Own projectiles:* your own fireball jump, a fire charge thrown at a nearby block, or a wind-charge self-launch was
   taken as a threat and "deflected". Ruling: skip a projectile whose owner, as the client knows it from the spawn
   packet, is you, until its observed velocity has turned more than 90° from the first velocity seen for it (an
   opponent hit it back). Plain owner == you is not enough, because the client keeps you as owner after an enemy hits
   it back. The fix is the pure static `DeflectStages.ignoreOwn(boolean ownedByYou, Vec3 firstVel, Vec3 vel)`, plus a
   per-track `firstVel` / `turnedBack`.
3. *Aim lead:* the in-reach aim led one tick short. `MouseSim` turns per frame and frames run after ticks, so a view
   asked for in tick k is sent at the end of tick k+1 and used by the click in tick k+2. The fix is
   `DeflectStages.aimTick(Window w) = max(w.first(), min(2, w.last()))`.

It also folds in three minors: `ClientLevel` instead of `Object`, no turning when the attack key is unbound, and a
why-comment in `choose()`.

To do:
- Check the WIP's tests pin `ignoreOwn` (your own fireball ignored until it turns back) and `aimTick`. Add whatever
  is missing, TDD.
- Amend nothing; add new commits.
- Run a scoped re-review of exactly those three findings over the fix diff. Then record Task 3 complete, or keep
  going through the fix loop.

**Step 4.3: Task 4, test on the server and write the docs,** as the plan says. Summon fireballs at the Tester from
12 blocks away, 20 times per case:
- BedWars-like: `Motion` 1.0 × dir, `acceleration_power:0.1d`, `Owner` = the bot's UUID as an int array.
- Ghast-like: `Motion` 0.1 × dir.
- A miss: aimed 5 blocks above the Tester. It must not turn the camera.
- Point-blank: summoned 2.5 blocks in front of the Tester.

Expected: BedWars-like and ghast-like ≥ 18/20 deflected, misses 0 camera turns, point-blank ≥ 15/20. Also check:
- The fireball flies back near the bot.
- The camera is handed back.
- No Grim or NoCheatPlus alerts.
- Throwing your own fire charge at your feet does not trigger it (the review's finding 2).

Things the implementer could only check in game:
- Detecting the deflect relies on the velocity turning, since owner updates rarely reach the client. Check it within
  3 ticks at about 190 ms ping.
- A forecast flickering in and out of the danger radius could start and drop the turn repeatedly (there is no
  hysteresis).
- It turns but holds the click while you eat or use an item.

Wind charges are in scope (the spec says any hittable `AbstractHurtingProjectile`). Say in the README that the
3-block danger radius also turns the camera for nearby wind-charge bursts.

Then write the README row and a `### Fireball Deflect` section, and a release-notes `### Next` bullet with the
measured numbers. Push.

**Step 4.4: final whole-branch review** of Fireball Deflect (base `e5009f2`), on the most capable model, with one fix
wave and one scoped re-review. Give it the deferred minors from `fireball-ledger.md` to triage.

## 5. Anti Void

Plan: `docs/superpowers/plans/2026-12-18-anti-void.md` (approved). Execute it with SDD exactly like Fireball Deflect.
It throws an ender pearl to safe ground when you would otherwise fall into the void, choosing the fastest landing.
Block Clutch gets the first go, until the last tick a pearl can still save you. Then it takes the hands
(`InputLock.take`) and throws.

Points to watch:
- `VoidFall.forecast` returns null when any column under your box has ground. Don't fire for falls that land.
- `VoidPearlPlanner` is incremental (`step(budget)`, 2 ms per tick by default). Build on the existing
  `combat/pearl/PearlPhysics` (`look`, `launch`, `fly`, `World`) rather than duplicating pearl physics.
- `AntiVoid.needs()` is read later by the Bedwars Intel sheet.
- The test-server check uses islands at y 80 with **Void kill height** set to 60. BedWars1058's arena default
  `y-kill-height` is −1, which is the setting's default.
- Do the pre-flight scan before Task 1 (every task pair that shares an interface, and every task's own consistency).
  Record its table and rulings in the ledger.

## 6. Bedwars Intel

Plan: `docs/superpowers/plans/2026-12-18-bedwars-intel.md` (approved), package `module/misc/bedwars`, category MISC
(there is no BEDWARS category). It is a live analysis sheet on a normal screen (key **I**): every team's players,
beds, upgrades and gear, threat and opportunity, and up to three suggested actions.

- It reads BedWars1058's **default English** texts: the sidebar, chat lines and holograms. These are listed in the
  plan's Global Constraints. Use them verbatim.
- There is no chat hook in the client yet. Use Fabric's `ClientReceiveMessageEvents.GAME`.
- The sheet closes itself when `FireballDeflect.acting()` or `AntiVoid.needs()` wants the camera.
- Task 8 checks it in a real match. Run BedWars1058 on the Paper test server if you can get the plugin. If not, use
  the plan's vanilla scoreboard / tellraw fallback and say which one you used.

## 7. The test server (rebuild it, it was in the old container's scratch space)

Scripts are in `docs/superpowers/handoff/rig/`. They use `S` (default `/tmp/erebus-rig`) as the test-server folder
and `R` (default `/home/user/Erebus-Client`) as the repository. Copy the folder to `$S/rig`.

**Layout**
- `$S/psrv/`, the Paper server:
  - `paper.jar`: Paper 1.21.11 build 133 or later.
  - `plugins/grim.jar`: GrimAC 2.3.75.
  - `plugins/NoCheatPlus.jar`: Updated-NoCheatPlus 3.17.1-SNAPSHOT.
  - `eula.txt`: `eula=true`.
  - `server.properties`: `online-mode=false`, `level-type=minecraft:flat`, `spawn-protection=0`,
    `difficulty=normal`, `view-distance=4`, `server-port=25565`.
- `$S/srv/`, the clients' side:
  - `in`: the server console fifo file, written by `c.sh`.
  - `srv.log`: the server log.
  - `widelag.cfg` and `bot.cfg`: client launch configs.
  - `main/` and `bot/`: the two clients' game folders.
  - `main.log`: the Tester client's log.

**Client launch configs.** Copy Loom's `.gradle/loom-cache/launch.cfg` after one `runClient` attempt, and change the
`clientArgs`:

| Setting | Tester (`widelag.cfg`) | Bot (`bot.cfg`) |
|---|---|---|
| `--username` | `Tester` | `BotTarget` |
| `--gameDir` | `$S/srv/main` | `$S/srv/bot` |
| `--width` × `--height` | 640 × 360 | 320 × 240 |
| `--quickPlayMultiplayer` | `localhost:25567` (through the lag proxy) | `localhost:25565` (direct) |

Both clients run this checkout's built classes via `@build/loom-cache/argFiles/runClient` (`launch97.sh` /
`launch98.sh`).

**Start it**
1. Start two displays: `(setsid Xvfb :97 -screen 0 1280x800x24 &)` and `(setsid Xvfb :98 -screen 0 640x480x24 &)`.
2. Start the lag proxy from `$S/srv`: `(setsid nohup python3 ../rig/lagproxy.py 25567 95 15 smooth > pm.log 2>&1 &)`.
   That is 95 ms each way ± 15 ms, about 190 ms round trip.
3. Run `./gradlew classes --offline -q`, then `timeout 280 sh $S/rig/psrvup.sh`. It starts Paper, then the bot, then
   the Tester.
4. Run `sh $S/rig/c.sh "ncp exempt Tester MOVING_SURVIVALFLY"` and
   `sh $S/rig/c.sh "ncp exempt Tester MOVING_CREATIVEFLY"`. Do this again after every `relaunch.sh`, because the tests
   teleport the Tester constantly.
5. Set up both game folders: `options.txt` needs `pauseOnLostFocus:false`; default key binds; hotbar keys 1 to 9. In
   the Tester's Erebus dashboard (Right Shift), turn on Aim Assist with Projectile aim. The setting is saved in
   `$S/srv/main/config/erebus/modules.json`.
6. The scripts need `libX11` and `libXtst` (Python ctypes) and `xvfb`.

**Tests**
- `rig/bowtest.sh PATTERN N DIST`: the bot moves by `botpat.py` pattern (`still`, `straight`, `strafe`, `hopstrafe`,
  `stopgo`) and the Tester shoots N full-draw arrows. `SWAP=1` holds a sword until just before the draw.
- `rig/bowbridge.sh N DIST [swap]`: the bot sneak-bridges sideways over the void.
- `rig/bowmatrix.sh OUT`: every pattern at 15 and 25 blocks, 20 shots each, about 30 minutes.
- Hits are read from the `dmg` scoreboard (damage taken).

Gotchas:
- A weaker potion effect does not replace a stronger one. A bot left with Resistance V (amplifier 4) takes no damage,
  so every shot reads as a miss. `bowbridge.sh` clears resistance first.
- Results swing by about ±5 hits per 40 shots between runs. Compare against the old aim back to back and pool runs.

**Anticheat alerts**
- Grim: `$S/psrv/plugins/GrimAC/data/history.v1.db`, table `grim_violations`, `occurred_at` in ms. Copy it together
  with its `-wal` and `-shm` files before querying.
- NoCheatPlus: `$S/psrv/plugins/NoCheatPlus/nocheatplus.log`.

**Shut down when done**
- `pkill -9 -f "srv/widelag.cfg"`
- `pkill -9 -f "srv/bot.cfg"`
- `echo stop >> $S/srv/in`, then `pkill -f "paper.jar nogui"` and `pkill -f "tail -n 0 -f"`
- `pkill -f "lagproxy.py 25567"`
- `pkill -f "Xvfb :97"` and `pkill -f "Xvfb :98"`

If the network blocks downloading Paper, Grim or NoCheatPlus, tell the user what is blocked. Don't fake results.

**Bow measurements still owed** (do these while the server is up):
- A short-pearl test of `e5009f2`: tp the bot 6 to 9 blocks mid-draw and check that the aim doesn't swing past it.
- A full `bowmatrix.sh` on the current code. The last run was cut off by a container restart after still 40/40,
  straight 36/40 and strafe-15 9/20.

Results so far on 0.9.63:
- Bridging 39/40 (old aim 39/40).
- With the sword swap: bridging 39/40, strafing 13/40, stop-and-go 14/40.

## 8. Checklist, in order

1. Fetch the branch, `git am -3` the Fireball patch series, run the tests, push.
2. Fireball Task 3: verify the fix round's tests, scoped re-review, record it complete in the ledger.
3. Rebuild the test server (section 7). Run the bow short-pearl check and the full bow matrix. Update the README /
   release notes if the numbers change.
4. Fireball Task 4: test on the server, docs, push. Final whole-branch review, then its single fix wave and scoped
   re-review.
5. Anti Void: pre-flight scan, Tasks 1 to 4 with SDD, test on the server, docs, final review.
6. Bedwars Intel: pre-flight scan, Tasks 1 to 8 with SDD, match check, docs, final review.
7. After each plan, tell the user what was done, the measured results, every ruling and deferred minor, and what you
   could not test. Delete `docs/superpowers/handoff/` once everything in it is used up.
8. Release only when the user asks (section 2).
