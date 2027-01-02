# Crystal bot: design

Date: 2026-12-31. Status: **approved by the owner on 2026-12-31. Stages 1 to 4 are built. Stage 3 missed its gate, and
the pearls up close of stage 4 missed theirs narrowly. The Brain (stage 5) and everything after it isn't built, and
players can't use the bot yet.** Calls marked *my call* were not discussed. Plans, in `docs/superpowers/plans/`:
`2026-12-31-crystal-bot-arena.md` for stage 1, `2027-01-01-crystal-bot-picture.md` for stage 2,
`2027-01-01-crystal-bot-feet.md` for stage 3, and `2027-01-01-crystal-bot-pearls.md` for stage 4.

## In short

A bot that fights a crystal PvP duel by itself, built mainly to win. The modules Erebus already has keep doing the
clicking and the damage math. The bot adds the two things they lack: **where to stand** and **what to do next**. It is
built in stages, and each stage has to win more matches than the one before it or the project stops to find out why.

Recording good players comes late, and only to tune decisions the bot already makes. Baritone is not part of version 1.

## Why

- The crystal modules are good enough that the player's own footwork and decisions are now the biggest part left.
- The owner wants a bot that wins, and thought of learning from good players by spectating them.
- In crystal PvP most terrain can be blown up, so the bot needs little knowledge of the map. The opponent is the hard
  part.

## Version 1

One opponent, open ground, both with full kits, on a local test server. The bot walks, fights, heals, refills and backs
off without input until one of the two dies.

**Flat ground is a simplification** (the owner's decision, 2026-12-31). Real terrain is mostly up to chance, so every
match starts flat. It doesn't stay flat: the first blasts leave craters, so the Feet and the damage math always read
the real blocks and never assume a flat floor. Random terrain is a check after stage 5, not something to build for.

**Not in version 1:** travel across the world, more than one opponent, teammates, elytra, mace, holes dug on purpose,
looting, a learned model, recording other players.

**It has failed, even if it runs, when:**

- it loses to Crystal Aura with a simple "walk at them" script;
- it kills itself with its own blasts more often than that script does;
- it dithers: switches plan every few ticks and does none of them;
- the player can't take the controls back at once;
- it makes the existing modules worse for people who play by hand.

## Rules it keeps

- Real input only: movement keys, clicks, number keys and mouse movement. No crafted packets, vanilla reach.
- The locked modules stay locked, and the bot never uses them.
- Off by default, like every switch.
- **Someone is always at the keyboard** (the owner's decision, 2026-12-31). It fights the duel you start it for. It
  doesn't look for fights, queue, reconnect or respawn by itself. Test matches on the local server are the exception.
- **You always win.** Pressing a movement key, clicking or moving the mouse more than a little pauses the bot at once;
  its key starts it again. Opening a screen pauses it too. *(my call)*
- It stops by itself on death, on changing world or server, and when no opponent is left. *(my call)*
- It only uses what the client is really told. Unknown stays unknown (see "What it can't know").
- No code from Meteor or from cracked clients.

## Approaches

1. **Rules and scores on top of the modules (recommended).** A few plans, each with a score made of numbers we can read:
   damage, health, distance, supplies. Quick to test, and when it does something stupid the log says why. Its limit is
   how good the scores are, which is what the matches and later the recordings improve.
2. **Learn everything from recordings.** Needs far more data than we can collect, sees too little of what the recorded
   player saw, and falls apart in situations the recordings don't cover. It would also throw away working modules.
3. **Learn everything by self-play.** Could in theory find the best play, but needs a huge number of matches. Ours run
   in real time (see "Test matches"), so this isn't practical with this client.
4. **A modified Baritone as the base.** Plans routes over ground that stays put. Nothing in it decides a fight. Useful
   later for getting to one.

## How it fits together

```
 what the client sees
        |
     Picture        one snapshot per tick: me, them, ground, supplies, how sure we are
        |
      Brain         picks a plan a few times a second: Press, Hold, Reset, Escape
       /  \
   Feet    Orders   which modules may act, and with what limits
    |        |
 movement   Crystal Aura, anchors, Auto Totem, Anti D-Tap, Auto Pearl, eating
   keys      (they take turns on the mouse and hotbar, as they do today)
```

### Picture (new, small)

A plain record with no game objects in it, so the Brain can be tested without the game.

- **Me:** health and absorption, armor wear, position, speed, on ground, totems, crystals, obsidian, anchors,
  glowstone, food, pearls, ping, what the hands are busy with.
- **Them:** health if the server shows it, armor, position, speed, in a hole or not, what they hold, what they are
  using, pops counted, last time they hit, blasted or threw a pearl. From `TargetTrack` where it exists.
- **Ground:** the blocks within about six blocks of both players, and which of them a crystal would remove.
- **Trade:** the best blast we could do to them now, and the best they could do to us now. The first comes from
  `CrystalEngine`. The second is new: the same search seen from their side.

That last number, **their best blast on us**, is the most important new piece. Every plan depends on it.

### Brain (new)

Four plans. Every decision gives each a score and takes the best one.

| Plan | Meaning | Rises with |
| --- | --- | --- |
| Press | get to a spot where we hurt them more than they hurt us, and keep crystalling | a good trade, their pops, them eating or refilling |
| Hold | stay at this distance and keep attacking from here | already in a good spot, moving would make it worse |
| Reset | get out of their best blasts for long enough to eat or refill | low health, empty offhand or hotbar totems, few supplies |
| Escape | get far away, by pearl if there is one | about to die and Reset can't work in time |

- A new plan must beat the current one by a margin and hold for a minimum time. Being able to die on the next blast
  skips both. This is what stops dithering.
- Every decision is logged with its scores through the existing `Trace`, so a lost match can be read afterwards.
- All weights are in one place, so matches and recordings can tune them without touching the logic.

**What a pop means depends on who is on top** *(the owner, 2027-01-01)*:

- **Neutral**, both looking for the upper hand: a pop on us means Reset. Someone good pops again faster than we can get
  through the inventory, so staying turns one pop into several.
- **Attacking**, or already comboing them: take the pop and keep going. Several pops or the kill are worth more than one
  totem.

So the Brain keeps track of whose turn it is: who was hurt and popped last, who is in the air, who is in the inventory.
"We just popped" alone never picks a plan. How much the last totems should count against pressing on is for the matches
to say.

**Close up, pearls are the way to move** *(the owner, 2027-01-01)*. Walking leaves us open the whole way. A pearl is
there at once, and landing gives hurt time. By the game's code (ThrownEnderpearl, LivingEntity.hurtServer) a landing
does 5 before armor, and for the next 10 ticks:

- a hit does no knockback, so it can't lift us for a crystal. Half a second without hit crystals is worth a pearl on its
  own;
- a hit or blast only does what it has over those 5, so a full crystal still does most of its damage;
- blasts don't push anyone in the usual kit anyway: each piece with Blast Protection IV takes 60% off a blast's push, so
  the two everyone wears take all of it. With those, nothing moves us for that half second.

The damage that still gets through is no reason against a pearl, but one about where it goes: a spot where they could
do a lot to us in the first 10 ticks after landing isn't a landing spot at all. The picture already rates any place a
player could stand for that.

So Press and Reset both ask for a pearl first when one is ready and the landing spot is better than staying, and the
Feet do what is left: the pearl's cooldown, the last block or two, getting out of a corner.

### Feet (new)

Picks which movement keys to hold for the next moment.

1. For each of the eight directions and standing still, step the player forward about 10 ticks. `SelfMotion` already
   does this the way the game does. The same nine with a jump are only tried when a block is in the way: somebody in the
   air loses a third of their health to a crystal that hardly hurts them on the floor.
2. Score where each ends up: trade for the plan in force, distance the plan wants, footing (edges, craters, lava),
   whether it leaves cover.
3. Hold the keys of the best one, and look again on the next tick.

The hard part is that **the camera belongs to the attacks.** Walking follows the way the player faces, and Crystal
Aura is turning the camera all the time. `HeldViewKeys` already solves this for held views: it picks the keys that walk
closest to the wanted direction, within 22.5 degrees. The Feet use the same rule. Sprinting needs the forward key, so
the bot is slower when moving away from what it aims at. That is a real limit of playing with real input, and the scores
have to know it.

Several modules press movement keys themselves (Block Clutch, Auto Mace, W Tap and others). `InputLock` covers the
mouse and hotbar, not walking. So walking needs **its own small lock**: a module that takes it wins over the Feet, and
the Feet take over again when it lets go.

### Orders (new, thin)

The Brain never clicks. It tells modules what they may do:

- **Crystal Aura:** on or off, and how much self damage is acceptable right now. Switched on for as long as the bot
  needs it without changing the player's saved settings, as Auto Hit Crystal already does.
- **Anchor Aura:** same.
- **Auto Totem, Anti D-Tap:** left alone. Their refill rule already waits for a quiet moment; Reset creates one.
- **Auto Pearl:** a throw towards the opponent exists. A throw to a **chosen spot**, close by or away, is new.
- **Eating:** new, and a part of the bot, not a module (the owner, 2027-01-02: a module for it would mostly be clutter).
  Auto Heal eats golden apples too, but only on the 1.8 side.

## What it can't know

- Their inventory. Totems left are only a guess from pops seen.
- Their health where the server hides it. The bot then goes by damage dealt and says it is unsure.
- What they see, and their ping beyond an estimate.
- Exactly where they are now. Other players' positions arrive about ten times a second and late by the ping.

So the bot will lose some fights it judged correctly. "Perfect" isn't a goal.

## Test matches

This is built **before** the Brain, because without it nobody can say whether a change helped.

- Two real clients on one local server, each through a proxy that adds ping. It is Minecraft's own 26.4 server with a
  small test-only mod, not Paper: an anticheat isn't needed to compare two bots. Both clients go through a proxy, or the
  match isn't fair.
- Same kit, with two pieces of Blast Protection IV as usual in crystal PvP (one until 2027-01-01), Feather Falling IV
  on the boots since 2027-01-02 (a pearl's landing takes 1 half heart with it instead of 3.4) and few totems to
  keep matches short, a flat arena of blocks that crystals can break, reset for every match, sides swapped evenly, a
  time limit.
- Recorded for each: winner, time, pops on both sides, damage dealt and taken, self damage, and every plan change.
- **How many matches:** about 200 to be fairly sure of a 60/40 difference, and about 800 for 55/45. Small improvements
  are expensive to prove, so changes are tested in batches and aimed at clear mistakes first.
- **Matches run in real time.** The modules time many things by the clock, not by ticks, so the game can't just be
  sped up. How many matches fit on one machine side by side has to be measured.
- **Opponents:** always more than one. A bot that only fights itself gets good at beating itself.
  - A: a simple "walk at them" script with Aim Assist, Trigger Bot, Crystal Aura, Auto Totem and Anti D-Tap. The line
    to beat. Neither it nor the bot uses Silent Aura, which is mostly a 1.8 module (the owner's call).
    Crystal Aura alone did no damage in 40 seconds: on flat ground a crystal barely hurts somebody in netherite who
    stands on the floor, so the sword has to lift them first.
  - B: the previous version of the bot.
  - C: versions with odd habits: only runs away, only rushes, sits in a hole, spams anchors.
  - D: the owner, by hand. The only test that says anything about real people.

## Stages

Each ends with something that works and a number. If a gate isn't met, we stop and look before going on.

| Stage | What | Gate |
| --- | --- | --- |
| 1. Arena | the match runner, opponent A, the results table | A against A comes out near 50/50 |
| 2. Picture | the snapshot, and their best blast on us | predicted blasts match the damage really taken in matches |
| 3. Feet | walking to a wanted distance while the auras aim | beats A at least 60/40, or we learn footwork matters less than we think |
| 4. Eating, pearling to a spot | close moves for Press, and what Reset and Escape need | each works alone, by hand |
| 5. Brain | the four plans | beats stage 3 at least 60/40, and beats every C opponent |
| 5b. Rough ground | the same matches on random natural terrain, nothing new built | still beats A; if not, we see what flat ground hid |
| 6. You | the owner fights it, tells us what looks stupid | the owner's verdict |
| 7. Recording | statistics from good players, used to tune weights | the tuned bot beats the untuned one |
| 8. Learned decisions | optional: a small model picks the plan | only kept if it beats stage 7 |

Stage 3 is the cheapest place to find out whether the whole idea works, so nothing bigger is started before it.

### Stage 1, measured on 2027-01-01

Opponent A against itself, 200 matches. The gate is met: 50% is inside all three ranges.

These numbers are from the first version of opponent A, which hit with Silent Aura. What they test, whether the arena treats
both sides alike, doesn't depend on that. How long a match takes does, so the next long run replaces them.

| | Share | 95% range |
| --- | --- | --- |
| A against B | 49.0% | 42.2% to 55.9% |
| First client | 50.0% | 43.1% to 56.9% |
| West side | 45.0% | 38.3% to 51.9% |

- No draws. Half of the matches were over within 21 seconds.
- Both clients drew 60 frames a second and had 90 ms of ping.
- The west side came out lowest, and 200 matches can't rule out a small difference between the sides. The fighters swap
  sides evenly, so it wouldn't favor either of them. The next long runs will show whether it is real.
- The 200 matches took 85 minutes on four cores, which is enough for one arena at a time. A 55/45 difference, 800
  matches, would take between five and six hours there.

How to run it: `tools/arena/README.md`.

### Stage 2, measured on 2027-01-01

60 matches of `walk` against itself and 70 of `anchor` against `walk`. Counted for the forecast: the opponent's blasts
on us worth 4 half hearts or more, 732 from crystals and 41 from anchors. Four of the five gates are met. The fifth,
the slowest tick, is missed.

| Question | Gate | Result |
| --- | --- | --- |
| Same blast, same moment: do we get the server's number? | 95% within 1 half heart | 100% of 3,332 checks, both clients counted |
| Did we expect at least this much 5 ticks earlier? | 90%, by 1 half heart | 99.2% (98.3% to 99.6%), anchors 41 of 41 |
| Do we cry wolf? Expected against real, in the middle | at most 1.5 times | 1.29 times |
| Cost on average | 1 ms a tick | 0.53 ms |
| Cost at worst, in processor time | 5 ms | **missed:** 16.9 ms, over 5 ms in 6 of 145,294 ticks |

- **The slow ticks.** Four of the six are one in each client's first match after the game starts, 8 to 17 ms, most
  likely because the code runs for the first time. The other two, 6.2 and 6.7 ms, came later and their cause isn't
  known. By the clock, which also counts the other programs on a full machine, the worst was 25.5 ms. Both clients
  still drew 59 frames a second.
- **The misses.** Six blasts did more than expected 5 ticks earlier, by 1 to 4 half hearts. Each time the forecast was
  already 14 half hearts or more.
- **Further ahead.** 97.7% are still foreseen 10 ticks earlier.
- **Armor** was checked on its own against the health really lost: 100% of 1,624 within 1 half heart.
- **What it doesn't show.** Both fighters are ours, on flat ground, with 88 ms of ping. Players who place differently,
  and rough ground, are not tested.
- `walk` against itself: 40.0% (28.6% to 52.6%), so 50% is still inside the range. `anchor` won 18.5% (10.9% to 29.6%)
  against `walk`. It exists to set off anchors, not to win.
- The west side, lowest in stage 1, had 50.0% and 52.3% here, so nothing points to a real difference.

### Stage 3, measured on 2027-01-01

**The gate is missed.** The Feet are as good as walking straight at the opponent, not better.

Three versions first played 40 matches each against `walk`, to pick one. All three lost. They jumped 12 to 18 times a
match without a reason and were in the air half of the time, which is when crystals hurt. After one round of fixes (jump
only when a block is in the way, keep a direction for longer, get out of a crater again) they played 40 more each:

| Version | Won before | Won after | Health lost by `walk` minus by the Feet, after |
| --- | --- | --- | --- |
| `feet-timing`, only the swords | 2 of 40 | 23 of 40 | +4.1 half hearts a match (-3.3 to +11.5) |
| `feet`, everything | 16 of 40 | 23 of 40 | +1.7 (-4.8 to +8.3) |
| `feet-dodge`, only the blasts | 14 of 40 | 21 of 40 | -0.4 (-6.7 to +5.8) |

`feet-timing` did best and played 200 new matches against `walk`:

| Question | Gate | Result |
| --- | --- | --- |
| Does it beat walking? | at least 60%, 50% outside the range | **missed:** 104 to 96, 52.0% (45.1% to 58.8%) |
| Does it blow itself up more? | at most 10% above `walk` | 6.8 half hearts a match, the same as `walk` |
| Does it dither? | fewer than 4 changes of direction a second | 2.6, at most 3.9 in one match |
| What does it cost? | at most 1 ms a tick on average | 0.34 ms, at most 0.58 in one match |

- **Damage was even too:** `walk` lost 0.4 half hearts a match less than the Feet (3.2 less to 2.4 more).
- **60% is ruled out.** It is above the range, so more matches with this version wouldn't pass the gate. An advantage
  of a few percent is still possible.
- **Leaving what is about to blow up did not help** in the 40 matches it had. The version that only did that was the
  weakest of the three.
- **Against `anchor`,** 60 matches for the record: 49 to 11, 81.7% (70.1% to 89.4%). `walk` won 81.5% of 70, but before
  it turned round and with one piece of Blast Protection, so the two can't be compared closely.
- **The slowest tick** of choosing a step took 23 ms in those 200 matches and 28 ms in the 120 before, by the clock. The
  two versions that also watch the blasts cost more: 3 of their 80 matches averaged just over 1 ms.
- **A mistake in the measuring.** The arena's damage line held a fighter's own blasts against it and left out those of
  the other side, so even equal fighters came out behind. It is fixed, and the numbers above are worked out again from
  the matches. Picking by the old line would have picked the same version.
- **What it means.** On flat ground, with the auras doing the fighting, choosing keys adds nothing that can be seen.
  That fits what the owner said about close range: walking is rarely the right move there, a pearl is.
- **What it doesn't show.** Both fighters are ours, on flat ground, with about 90 ms of ping. The Feet can also walk to
  a wanted distance or away, which `walk` can't. Whether that is worth anything needs a plan that asks for it.

### Stage 4, pearls up close, measured on 2027-01-02

**The gate is missed, narrowly.** A pearl to get close beats walking, but not by the 60% that was asked. The other two
reasons for a pearl showed no gain. The owner had the rest built all the same: a pearl away, and eating.

Four versions of `walk` with pearls first played 40 matches each against `walk` without, to pick one. In the first round
every landing took 3.4 half hearts, because the arena's boots had no Feather Falling. That was a mistake in the kit: with
Feather Falling IV a landing takes 1. Both players got it, the bot now counts what its own armor lets through, and all
four played 40 more each:

| Version | What the pearl is for | Won before | Won after | Health lost by `walk` minus by it, after |
| --- | --- | --- | --- | --- |
| `pearl-close` | getting to an opponent out of reach | 17 of 40 | 23 of 40 | +0.9 half hearts a match (-4.3 to +6.1) |
| `pearl-down` | coming down after being knocked up | 19 of 40 | 21 of 40 | -1.5 |
| `pearl-shield` | being in hurt time when their hit lands | 15 of 40 | 18 of 40 | -0.1 |
| `pearl` | all three | 14 of 40 | 16 of 40 | -6.6 |

`pearl-close` did best and played 200 new matches against `walk`:

| Question | Gate | Result |
| --- | --- | --- |
| Does it beat walking? | at least 60%, 50% outside the range | **missed:** 118 to 82, 59.0% (52.1% to 65.6%). 50% is outside |
| Does it blow itself up more? | at most 10% above `walk` | **missed:** 6.1 half hearts a match against 5.5, 11% more |
| Does it land where it wanted? | 9 of 10 within 1 block | **missed:** 50 of 209 |
| Does it land in lava, fire or a cobweb? | never | not measured, the arena has none of them. Only the planned landing was checked for them then, see "After the measuring" |
| What does it cost? | at most 1 ms a tick on average | 0.57 ms |

- **It is the first version that is better than walking** beyond what chance explains. `walk` also lost 1.8 half hearts
  a match more (0.6 less to 4.2 more). Whether the real advantage is above or below 60% these matches can't say.
- **It is the opening that wins.** Every match began with one pearl across the arena, and only 9 more were thrown in all
  200. In the second after a landing it dealt 5.5 half hearts and took 2.5, plus 1 for the landing.
- **So this says little about pearls as the usual way to move up close.** Once the two are together they stay within
  reach of each other, and the rule for this pearl hardly ever applies.
- **The landing gate asked for something a long throw can't do.** A pearl puts its thrower where it was a tick before it
  hit, and a fast one covers about 1.5 blocks in a tick. The opponent's body also stopped 84 of the 209. And the click
  went out with the view up to 5 degrees of yaw and 4 of pitch beside the plan, which a long throw turns into blocks.
  All of them landed, at most 3.3 blocks off. The short throws of `pearl-shield` came out within 1 block 115 times of
  126.
- **Hurt time alone didn't pay.** `pearl-shield` threw 3.2 pearls a match. After each it dealt about as much as it took
  (2.1 to 2.5 against 2.0 to 2.4) and paid 1 for the landing. What half a second without knockback is worth may need a
  bot that knows what to do with it.
- **`pearl-down` says nothing:** it found a reason for only 2 pearls in 40 matches.
- **Against `anchor`,** 60 matches for the record: 56 to 4, 93.3% (84.1% to 97.4%). `feet-timing` won 81.7%, but without
  Feather Falling on either side.
- **What it doesn't show.** The same as stage 3: both fighters are ours, on flat ground, with about 90 ms of ping.

### Stage 4, everything together, measured on 2027-01-02

A pearl away and a golden apple each work alone. Together with the pearl to get close they won 30 of 40 matches against
`walk`. That was for the record and no gate. It is a good sign and not a proof, as `walk` makes leaving easy.

**A pearl away.** It looks at up to 36 spots 12, 18 and 24 blocks off and takes the best that is far from the opponent
and not long in the air. Against `still`, which only stands there, all 64 pearls landed, and none nearer to the opponent
than 21 blocks.

- Out of craters 1 and 2 blocks deep it works: 19 throws. From 3 deep on there is usually no throw, because the near
  wall is in the way. The bot then stays and fights.
- Nothing in the arena is dangerous to land on. That it stays out of lava is only tested without the game, and only
  since the change under "After the measuring": before, such a throw could come down many blocks beside the landing that
  was checked.

**Eating.** The bot takes a golden apple at 14 half hearts or less, when the opponent is 6 blocks away or more, and
stops when they come close, somebody else needs the hands, or the player does something. It was made to begin 126 meals,
most of them with something put in the way on purpose:

- 39 were finished, and the sword was away for 33 to 35 ticks.
- 87 were broken off: 68 because Auto Totem needed the hands, which it got every time, 10 because the opponent was put
  next to it, and 9 because it died or the match or the connection ended.
- In 16 normal matches against `walk` it never ate. `walk` is always too near by the time we are hurt, so the room has
  to come from somewhere.

**Together.** The fighter `reset` is `pearl-close`, and below 10 half hearts of health and absorption, with the opponent
within 6 blocks, it throws a pearl away and then eats. While that pearl flies and while it eats it stands still. 40
matches against `walk`, both with full health:

| Question | Result |
| --- | --- |
| Matches won | 30 to 10, 75.0% (59.8% to 85.8%) |
| Health lost by `walk` minus by it | -4.5 half hearts a match (-13.0 to +4.0) |
| Damage by its own blasts | 6.9 half hearts a match, `walk` 5.8 |
| Pearls away | 114, 2.9 a match. 109 landed, for 5 the match ended first. In the second after a landing it dealt and took next to nothing |
| Where those landed | 104 of 109 left it 17 blocks or more from the opponent. 2 hit the opponent right after the throw, 3 flew longer than expected: two of them were clicked 3.0 and 3.8 degrees beside the plan, the third only 0.4, and that one is unexplained. Half were more than 2.2 blocks off the plan |
| Pearls to get close | 127, 3.2 a match. All landed, 69 within 1 block of the plan. In the second after, it dealt 5.6 and took 2.5, plus 1 for the landing |
| Meals | 90 begun, 88 finished, 2 broken off because the opponent was there |
| Leaving wanted | 169 times: 114 ended in a throw, 50 times the wish passed before one got away, 5 times the match was over |
| Cost | 0.16 ms a tick, the slowest tick 21.7 ms |

- **It won although it lost no less health than `walk`.** That line doesn't count healing, and it ate 2.2 apples a
  match. Most likely those made the difference, but these matches don't take pearls and apples apart.
- **It isn't proven better than `pearl-close`.** That one won 59.0% of 200, and its range overlaps with this one.
- **`walk` is an easy opponent to leave.** It walks back in a straight line, never throws a pearl after us and never
  eats. A good player follows with a pearl, and then there is no time for an apple. So this says that the parts work
  together, not that leaving below 10 is right. When to leave stays the Brain's question.
- **Earlier trials of the same idea lost clearly,** 3 and 6 of 24. Among other things they walked back at the opponent
  during the flight, and a landing took 3.4 half hearts instead of 1. Which of the changes turned it around isn't known.
- **The first try hardly ate,** once in three matches, and threw pearls in circles. The rule for eating waits while we
  regenerate, and after a totem that is 45 seconds. `reset` now only waits for that of its own last apple. This was
  fixed before the 40 matches, with other seeds.
- **Sometimes it leaves and comes straight back without eating,** after 17 of the 114 pearls away: it is still low, but
  its last apple is at work, so the next thing it does is throw a pearl to get close.
- **Leaving often has to wait.** In 6% of all ticks it wanted to leave and couldn't: nearly half of that because Anti
  D-Tap had the hands, the rest mostly a totem in hand or a short rest after a throw that came to nothing, the pearl's
  cooldown, and too little health to survive the landing. A spot was hardly ever missing.
- **What it doesn't show.** The same as before: both fighters are ours, on flat ground, with about 90 ms of ping, and 40
  matches leave a wide range.

### After the measuring: which throw is checked (2027-01-02)

**All numbers of stage 4 above are from before this change.** The 200 matches were not played again.

- **Before,** a pearl was clicked as soon as the view was within 5 degrees of yaw and 4 of pitch of the planned throw,
  and only the planned landing was checked for lava, fire and a deep drop. On flat ground a throw planned for 18 blocks
  comes down between 14 and 24 with a pitch 3.9 degrees off.
- **Now** the view it really has is flown before the click. It only goes out when that landing is safe, also with the
  game's spread, and at most 1.8 blocks from the planned one. That is a whole tick of flight: the least change of the
  view can move a landing that far, so less would turn down good throws. Otherwise it waits a tick, within the 9 it has.
- **In the air a quarter of the way is allowed,** up to 6 blocks for 24. Each tick of falling turns the plan by about
  three degrees and the view follows a tick later, so waiting doesn't help. With 1.8 blocks there too, 8 of 76 throws
  away were given up, nearly all after a hit had knocked us up.
- **The plan is checked with the spread too,** or the bot would aim beside lava again and again and never throw.
- **A pearl to get close** must not end more than 1.25 blocks, a jump, below the ground the opponent stands on. Before,
  it was thrown at the foot of their hill, and into the wall of our own crater.

**A short check,** to see that throws still go out and land. Before is the 40 matches of `reset` above, after is 14 more
(seed 1103), both against `walk`:

| `reset` | Before | After |
| --- | --- | --- |
| Begun throws that took too long and were given up | 0 of 364 | 0 of 148 |
| Begun throws that were clicked | away 114 of 163, close 127 of 201 | away 48 of 66, close 46 of 82 |
| Pearls away, off the plan | half more than 2.2 blocks, 43 of 109 within 1.8 | half more than 1.7 blocks, 25 of 46 within 1.8 |
| The same from the ground and stopped by a block, as far as they could be matched with the log | at most 11.1 blocks | at most 2.6 blocks |
| Pearls to get close, off the plan | half more than 0.6 blocks, 119 of 127 within 1.8 | half more than 0.3 blocks, 44 of 46 within 1.8 |

- **From the air a few still come down far off,** 10 and 15 blocks in two cases, mostly short of the plan. Why isn't
  known.
- **`pearl-close`** played 20 matches (seed 1104). Of 22 begun throws 19 were clicked and landed, 16 within 1.8 blocks,
  and one was given up. That was in the first second of the run, probably because the game stuttered.
- **Who won says little with so few matches:** `reset` 10 of 14, `pearl-close` 11 of 20. With the version that allowed
  1.8 blocks in the air too, `reset` won 11 of 14 and `pearl-close` 5 of 14.

### Decisions and leftovers of stage 4 (2027-01-02)

Calls made while building it that the plan left open, with what they cost if wrong:

- **Aiming.** A landing may be 0.9 blocks off plan, not 0.8. Pearls downwards keep the direction you face. Throws that
  hold under the game's random spread come before quicker ones, and a steep one needs its pitch within 4 degrees. The
  camera turns to the exact direction that was checked. *Cost: a tick or so more per throw.*
- **Lava** is told by its block, not by the tag data packs can change. *Cost: another fluid in that tag is missed.*
- **Pearls up close.** May be thrown with a charged sword, and land at least 2 blocks from where you stand. Their
  falling speed isn't counted in. *Cost: a sword charge per throw, and a landing at the wrong height if they fall.*
- **Pearls against a hit.** Only when the hit's immunity outlasts the landing by more than a tick, and not while they
  hold nothing that counts as a hit. *Cost: a hit right after they switch back isn't shielded.*
- **Pearls downwards** must get past the opponent both standing still and moving on, and after our own hit both with and
  without its knock. *Cost: they are rare now, about one in 16 matches.*
- **A begun throw** is checked again every tick and dropped when it is no longer good; one going away keeps its spot and
  no second one follows while it flies. *Cost: some throws are dropped that would have been fine.*
- **Hands.** The throw remembers that it owes the sword when Auto Totem takes the hands. Anti D-Tap interrupts a meal
  only when the blast could kill. *Cost: one slot change too many at worst.*
- **Eating** is part of the bot and not a module. It stops when they come within 3.5 blocks with more than half a second
  to go. *Cost: an apple begun for nothing.*
- **Resetting** starts with the opponent within 6 blocks and less than 10 health, absorption counted; it doesn't walk
  back while it eats. In a crater 3 or more deep it stays and eats. *Cost: it can die in a deep crater it should leave.*
- **Measuring.** Both fighters got Feather Falling IV, as real kits have: a pearl costs 1.0 health with it, not 3.4. The
  arena now ticks after the game's own modules in a fixed order, and a sword's charge empties on an item change as in
  the game. Numbers of stage 3 are from before both. The 200 matches weren't repeated after the last fixes, which only
  refuse bad throws. *Cost: the 59.0% may be a few points off.*

Known and not fixed:

- **Open questions.** In the air the check before a throw is weaker: two landed 10 and 15 blocks off plan, cause
  unknown, so lava is still a risk there. Two throws past an anchor came out 20 and 23 blocks off, and 3 of 114 pearls
  away flew longer than expected. `reset` drops about 4 in 10 throws up close as no longer good.
- **Before players get the bot.** Looking for a spot away takes 7 to 10 ms in one tick, a visible hitch. A slot you pick
  during a throw is taken back for up to 9 ticks, and a hit in the same tick as a slot key is lost while eating. The
  lead is a tick short until the server knows the ping, and up to two ticks long after a quick click. Above about 900 ms
  every meal is given up.
- **Before stage 5.** `reset` can pearl away and straight back without eating; hold pearls up close back while healing.
  The fall after a landing isn't counted as health, standing crystals aren't rechecked for a throw in the air, and a
  spread that isn't safe ends the search instead of trying the next angle. A downward throw can be planned and then
  always refused. Two charge times are written down twice.
- **Small.** Hits on crystals and quick second hits hide the one before; their own jump can look like our knock. Ground
  exactly 6 blocks down isn't seen. The slot and the lock go back in the same tick. Enchanted apples aren't counted in
  the report, which lists unannounced pearls only for fighters called pearl. `PearlMoves` looks for a downward throw
  before the cheaper fall check, and hits are noted for every player though only the bot reads them. A meal or throw
  timer kept over several matches may rest a little too long.
- **Not tested.** Anti D-Tap in the middle of a meal, enchanted apples, Use Item on Toggle and no use key in the game.
  Without a unit test: which of two equal landings is nearer, fire, campfires and powder snow as landings, exact
  limits in `PearlMoves`, `PearlFighter`'s fixed spot, `PearlSight.ground`, and a meal's timers.

## Recording, later (stage 7)

A separate design when we get there. What is already clear:

- **From spectating:** distance kept, when they back off, eat, pearl or refill, which spots they blast. Good enough to
  tune the Brain.
- **Not from spectating:** exact aim (sent in steps of 1.4 degrees), keys, inventory, reasons.
- **Uncut first-person footage** of top players, such as k1irbe (the owner's idea): also shows hotbar, totems and
  health, so it says more about *why* they push, back off, pearl or eat. For choices, not for mechanics. Useful from
  stage 5 on.
- **Better:** volunteers who run a recorder on the owner's own server, which sees their real input. Only people who
  said yes, stored locally, and never put in the repository. *(my call)*

### What the first video shows (2027-01-01)

A High Tier 1 rank test, K1RBE against Crey6712, then clips against other players: 4:40 in all, sent by the owner. The
hotbar, item counts, health and armor are on screen, so switches and placements were read from every frame (60 a second)
rather than guessed.

**How far to trust it.** One player, a cut video, and a kit with few totems, which makes both play more carefully than
the owner's usual fights. Times are good to about a frame or two. Ping is only shown in one of the later clips (5 ms).
Keys and mouse can't be seen.

| What | Measured |
| --- | --- |
| Anchor placed to charged | 0.10 s (70 anchors) |
| Anchor placed to the item that sets it off in hand | 0.13 s, always slot 6, with a totem in it 53 of 73 times |
| One anchor to the next, in a series | 0.45 s |
| A second glowstone as cover from the own blast | 15 of 69 anchors, all in close fights |
| Crystal to crystal | 0.15 s, fastest 0.08 s |
| Obsidian with a crystal on it within 0.6 s | 36 of 94. The other 58 were mostly cover |
| Pearls within 0.6 s of charging an anchor | 23 of 50 |
| Hotbar totem used to inventory open | about 0.3 s |
| Inventory open | 0.2 s |

What they do with it:

1. **Anchors make the ground.** On flat ground they start with an anchor, which digs a crater, and pearl into it about a
   quarter of a second later. They land with the sword or the shield out, then place obsidian and a crystal. The flat
   ground is gone after the first second, and standing low is the point of it.
2. **Obsidian is armor first.** When low they put up two to four blocks between them, then eat or refill behind them.
3. **A pop has a fixed answer:** cover, hotbar totem in hand, inventory for 0.2 s, attack again.
4. **Low health alone doesn't stop them.** About a third of their anchors and crystals were placed at five hearts or
   less (54 of 170), most of them with a totem in the offhand and another in the hotbar.
5. **They eat when there is room, not when they are low.** In 15 of 19 golden apples the opponent was far off or out of
   sight, and about half were eaten at nearly full hearts. Close up they sometimes drop the apple and place cover instead.
6. **Pearls are for both directions:** in after an anchor, out after a bad trade, and out again when followed.

What it changed here *(decided with the stage 2 plan, my calls)*:

- **Anchors in the basic attack:** taken as far as seeing goes. The picture counts anchors as threats, and the arena has
  a second opponent, `anchor`, that opens with them. The bot using them itself, with a pearl into its own crater, moves
  to the Brain (stage 5).
- **Cover** as a part of its own: moved to after the Feet. The picture already rates any place a player could stand, which
  is what cover will ask for.
- **Totems in the offhand and hotbar over health:** taken. The picture counts them apart. How much they weigh is for the
  Brain.
- **Faster placing:** dropped. Crystal Aura already places faster than this. What they do better is choosing.

### What a recorded fight by hand shows (2027-01-02)

Five minutes against a practice bot with no ping, so it shows one player's timing and routes, not how to beat someone
who fights back. The bot also took nearly full damage inside its hurt time, which a vanilla player doesn't.

- **Timing:** from the sword hit to the obsidian 0.16 s, to the first crystal 0.25 s, then a crystal every 0.1 s.
  3.5 crystals and 1.8 pops a chain. Every hit landed on an opponent on the ground.
- **Obsidian:** about 2.4 blocks from the opponent, between the two. Crystal Aura's own choice was better: replayed
  with the recorded path of 88 chains it does 3677 damage, theirs 2561, and the best with hindsight 3783. So the Brain
  leaves the spot to Crystal Aura.
- **Pearls:** 62 of 63 went towards the opponent, about 0.75 s after the last blast, from 17 blocks to 5. A sword hit
  followed within 2 s in 57 of them. None went away, so there is nothing here about resets.
- **Feet:** 5 blocks apart in the middle. Moving in 56% of the time, standing 31%, sideways 11%, backing off 2%.

For the Brain: after a chain sent them flying, a pearl after them about 0.75 s later and a hit within 2 s is the pace to
match. Resets need footage of an opponent who fights back.

## Risks

| Risk | What we do |
| --- | --- |
| Footwork changes little because the auras decide most fights | stage 3 answers that before the big work |
| Scores tuned to our test bots, useless against people | several opponents, then the owner |
| Bot and modules fight over the keys | one lock for walking, one for the hands |
| Seeing the fight from their side costs too much time per tick | reuse the search's caches, look at it less often than every tick, measure frame time |
| Test clients render in software at a low frame rate, which slows the camera | report frame rate with every result, compare only like with like |
| Server rules may treat a bot differently from a client, even with you there | check each server's rules first |

## Where it runs

Built on `main` (Minecraft 26.4) first. A 1.21.11 version follows when stage 5 passes, as with the other test jars.
*(my call)*

## Left to the builder

Class names and packages, the exact weights, how often the Brain decides, how far ahead the Feet look, and the format of
the results table.
