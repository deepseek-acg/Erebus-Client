# The arena

Two Erebus clients play Crystal PvP against each other on a server on this computer, match after match, and the results
say who is better. It exists to build the crystal bot: a change to it only counts when it wins more matches than the
version before.

It is a separate mod (`erebus-arena`, in `src/arena`) and is never part of the Erebus jar.

```bash
tools/arena/run.sh walk still 20
```

plays 20 matches of the fighter `walk` against the fighter `still`. Without a number it plays 200. It needs Linux,
Java 25, Python 3 and Xvfb, and about 5 GB of memory. The server is Minecraft's own; running this means you accept the
[Minecraft EULA](https://aka.ms/MinecraftEULA), which the script agrees to on the server's behalf.

## Fighters

| Name | What it does |
| --- | --- |
| `still` | Nothing. A target |
| `walk` | Walks straight at the opponent with Aim Assist, Trigger Bot, Crystal Aura, Auto Totem and Anti D-Tap on, and turns round when the opponent gets behind it. The one to beat |
| `anchor` | Opens with Anchor Aura, pearls after an opponent the blast threw away, then fights like `walk`, but without turning round. Weaker, but the only one that uses anchors |
| `feet` | Everything `walk` has on, but the bot's own feet choose where to walk: be in reach when its sword is charged and theirs isn't, leave what stands ready to blow up, stay about 2.5 blocks away |
| `feet-timing` | `feet` without the blasts: only the swords and the distance |
| `feet-dodge` | `feet` without the swords: only the blasts and the distance |
| `pearl` | Everything `walk` does, and ender pearls for three reasons: to come down when a hit knocked it up, to be in hurt time when the next hit of an opponent with a weapon in hand lands, and to get close to an opponent out of reach. The first two never with a charged sword |
| `pearl-down` | `pearl` with only the first reason |
| `pearl-shield` | `pearl` with only the second |
| `pearl-close` | `pearl` with only the third |
| `pearl-away` | Everything `walk` does, and a pearl away whenever the opponent is within 4 blocks, also with a charged sword: 10 blocks from them or more. It shows that the throw works, not that leaving pays |
| `eat` | Everything `walk` does, and a golden apple whenever it has 14 half hearts or less, no regeneration, and the opponent is 6 blocks away or more. With `DEBUG` every meal has a line when it begins and one when it is over |
| `reset` | Everything `pearl-close` does, and below 10 half hearts of health and absorption with the opponent within 6 blocks a pearl away, then a golden apple, by the rule `eat` has. Only a totem's regeneration doesn't keep it from eating. It stands still while that pearl flies and while it eats. When it can't leave it fights on |

They are listed in `Fighters.java`.

Aim Assist only takes up an opponent less than 90 degrees to the side. `walk`, the three `feet` fighters, the five
`pearl` ones, `eat` and `reset` therefore turn the camera back with the simulated mouse once the opponent is more than
60 degrees off the crosshair and no module needs the camera (`dev.erebus.client.bot.Look`). `walk` has done so since
2027-01-01. Its win shares from before, and those of every fighter against it, can't be compared with newer ones.

## What a match is

- Flat ground, 49 by 49 blocks, put back completely before each match.
- Netherite armor with two pieces of Blast Protection IV, so blasts push nobody, and a full crystal kit, 3 totems, Hard
  difficulty, 45 ms of delay each way. Until 2027-01-01 it had one such piece, so older results aren't comparable.
  Since 2027-01-02 the boots have Feather Falling IV: a pearl's landing takes 1 half heart with it instead of 3.4.
- The first death ends it. After 2 minutes it is a draw.
- The two fighters swap clients and sides on a fixed schedule, so neither gets the better one more often.
- If a player drops out, the match doesn't count and is played again. If they stay away for 30 seconds, or it happens
  three times in a row, the run stops.

## Reading the result

The share comes with a range, such as `58.0% (51.0% to 64.7%)`. The true share is in that range 95 times out of 100. As
long as 50% is inside it, nobody is proven better. Telling 60 to 40 from even takes about 200 matches, 55 to 45 about
800.

- **First client's share** and **West side's share** should always have 50% in their range when both fighters are the
  same. If they don't, the arena is unfair and the result means nothing.
- **Lost by B minus lost by A** is how much more health B lost than A, in half hearts: the average match and its 95%
  range. What each did to itself counts too, so equal fighters come out at 0. With 0 inside the range, nobody is proven
  better. Until 2027-01-01 this line was `Dealt minus taken, A`, which put equal fighters about 7 below 0.
- Only compare runs with the same settings and a similar frame rate: the modules also work between ticks, so a client
  that draws fewer frames plays worse.

Every match is one line in `run/arena/SLOT/results-A-B.jsonl`. New runs add to the file.

`walk` against itself came out at 49.0% (42.2% to 55.9%) over 200 matches, with no draws and half of them over within
21 seconds. That was with Silent Aura, before `walk` changed to Aim Assist and Trigger Bot. With those it came out at
40.0% (28.6% to 52.6%) over 60 matches, half of them over within 23 seconds. `anchor` won 18.5% (10.9% to 29.6%) against
`walk` `walk` over 70 matches. All of this was before `walk` turned round.

`feet-timing` won 52.0% (45.1% to 58.8%) against `walk` over 200 matches, so it is no better than walking, and 81.7%
(70.1% to 89.4%) against `anchor` over 60. The design has the rest, under "Stage 3".

`pearl-close` won 59.0% (52.1% to 65.6%) against `walk` over 200 matches, with Feather Falling on both sides: better than
walking, a little short of the 60% asked. Nearly every pearl was the one that opens the match. Against `anchor` it won
93.3% (84.1% to 97.4%) over 60. Of the other three none won more than 52.5% of 40. More under "Stage 4" in the design.

`reset` won 75.0% (59.8% to 85.8%) against `walk` over 40 matches, seed 1001. `walk` comes back in a straight line and
never pearls after anybody, so it is an easy opponent to leave.

One arena needs about three processor cores. Don't run two on four cores: every client slows down. On four cores, 200
matches of `walk` against `walk` take about 85 minutes.

## What the bot sees

Both clients also take the bot's picture of the fight every tick: the worst blast each player could do to the other
(`dev.erebus.client.bot`). The server tells them about every blast that really hits someone, and the report at the end
says how often the picture was right:

- **Same moment:** the client works out the same damage for that blast as the server, before armor. Blasts that
  only scratch don't count. Each client checks every blast for itself, so one blast can count twice.
- **After armor:** what the armor math leaves of it is what the health bar lost.
- **No worse than expected N ticks before:** how often the opponent's blast on us did no more than the picture of that
  moment thought possible, with 1 half heart to spare. Only blasts that would take 4 half hearts or more count.
- **Expected against real:** how much it cries wolf. At 1.5 the picture expected one and a half times the real damage.
- **Cost:** what the picture takes by the clock, and **Work**, the processor time alone. The clock also counts the times
  the computer was busy with something else.

Every blast is valued as a whole hit, even when the victim was still hurt from the hit before and lost less. Each one is
a line in `run/arena/SLOT/foresight.jsonl`, which starts empty with every run.

Over those 130 matches, 99.2% of 773 blasts were no worse than expected 5 ticks before, and the picture expected 1.29
times the real damage.

## What the feet did

At the end of every match each fighter with feet of its own writes one line to its client's log, `First.log` or
`Second.log` in `run/arena/SLOT`, also without `DEBUG`:

```
arena: feet match=3 fighter=feet ticks=412 chosen=97.1% forward=61.9% reach=48.3% keptoff=0.0% turns=2.15 avgms=0.412 worstms=3.870
```

`grep -h "arena: feet match=" run/arena/0/{First,Second}.log` finds them all. Every run starts both logs anew. A match
that broke off has a line too; the last line with its number is the one that counts.

| Name | What it is |
| --- | --- |
| `match` | The match's number in the run, from 0 |
| `ticks` | Ticks of the fight it was alive for. The shares below are shares of these |
| `chosen` | With a step chosen. The rest: an open inventory; an opponent out of sight, dead or gone; kept off; or moving in a way the steps don't cover: in liquid, climbing, flying, gliding or riding |
| `forward` | With the forward key in the step chosen |
| `reach` | With the opponent near enough to hit us with a sword |
| `keptoff` | While a module or a finger had the walking keys, and the tick of our own death |
| `turns` | How often forward or left changed from one tick to the next, for each second with a step chosen |
| `avgms` | What choosing a step took by the clock, in milliseconds: the average of the ticks with one chosen |
| `worstms` | The slowest tick |

With `DEBUG=true` they also write their choice and every part of its score once a second.

## What the pearls did

When a `pearl` fighter or `reset` threw any, the report ends with what they were worth, for each side apart:

```
Pearls of A, pearl:
close: 1.5 a match, cost 3.4, then dealt 3.0 and took 1.2, 1 never landed
  within 1 block of the plan: 2 of 5, the others up to 1.8 off and stopped by: block 3
down: 2.0 a match, cost 2.1, then dealt 2.5 and took 4.0
  within 1 block of the plan: 7 of 8, the others up to 2.5 off and stopped by: opponent 1
shield: 8.2 a match, cost 2.9, then dealt 4.1 and took 2.2
  within 1 block of the plan: 33 of 33
```

- **A match:** all pearls that left, over all matches played, also those without one.
- **Cost:** what the landing itself took, in half hearts. It is nothing within the hurt time of a harder hit.
- **Dealt** and **took:** what the opponent lost to the thrower, and the thrower to anything but pearls, in the 20 ticks
  after the landing or until the match ended. It is health really lost, as in the results: what a totem gives back
  doesn't count.
- **Never landed:** still in the air when the match ended, or swallowed by the world. The other numbers leave them out.
- **Within 1 block of the plan:** the others didn't do what they were thrown for, and are in the means all the same.
- **Never announced** (only if there were any): the server saw a pearl its thrower's client didn't tell it of. No other
  number has it.

The server sees every pearl leave and land. The client only tells it what the pearl was for and where it should land.
Each is a line in `run/arena/SLOT/pearls.jsonl`, which starts empty with every run; `ticks` is how long it flew and
`missed` how many blocks it came out beside the plan. `hit` is what stopped it: `block`,
`opponent`, `crystal`. Pearls of Auto Pearl, which `anchor` uses, are not in it. The reason of a pearl away,
by `pearl-away` or `reset`, is `away`.

Each `pearl` fighter and `reset` also writes a line to its client's log at the end of a match, as the `feet` ones do:

```
arena: pearls match=3 fighter=pearl ticks=412 asked=21.4% begun=9 thrown=8 avgms=0.112 askedms=0.498 worstms=3.870
```

| Name | What it is |
| --- | --- |
| `ticks` | Ticks of the fight it was alive for |
| `asked` | Share of them in which a throw had to be worked out. In the rest it was clear beforehand that there would be none |
| `begun` | Throws for which it took the hands |
| `thrown` | Throws it clicked. The others were no longer good, took too long, or lost the hands to another module |
| `avgms` | What choosing took by the clock, in milliseconds, over all ticks |
| `askedms` | The same over the ticks in `asked` |
| `worstms` | The slowest tick |

The tick a throw away begins in takes longest, around 10 ms: it is the best of up to 36 throws.

With `DEBUG=true` every throw that begins, is dropped or is clicked has a line too, and a pearl away has one when it
should have landed: where that left the fighter. `reset` also writes when it wants to leave but can't, and why.

## Settings

Set them in front of the command, for example `DELAY=20 TOTEMS=1 tools/arena/run.sh walk walk`.

| Name | Default | What it is |
| --- | --- | --- |
| `DELAY`, `JITTER` | 45, 5 | Delay each way and how much it varies, in milliseconds |
| `SEED` | 1 | The order of clients and sides |
| `LIMIT` | 120 | Seconds until a draw |
| `TOTEMS` | 3 | Totems each |
| `HEALTH` | 20 | What both start with, in half hearts. Less makes `eat` begin with a meal |
| `DIFFICULTY` | hard | The server's difficulty. Explosions hurt more on hard |
| `SLOT` | 0 | Another number runs a second arena at the same time |
| `NOBUILD` | | Set to 1 to skip compiling first |
| `DEBUG` | false | Set to true to log every hit and what the modules are doing |
