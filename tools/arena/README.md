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
| `walk` | Walks straight at the opponent with Aim Assist, Trigger Bot, Crystal Aura, Auto Totem and Anti D-Tap on. The one to beat |
| `anchor` | Opens with Anchor Aura, pearls after an opponent the blast threw away, then fights like `walk`. Weaker, but the only one that uses anchors |

They are listed in `Fighters.java`.

## What a match is

- Flat ground, 49 by 49 blocks, put back completely before each match.
- Netherite armor and a full crystal kit, 3 totems, Hard difficulty, 45 ms of delay each way.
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
- Only compare runs with the same settings and a similar frame rate: the modules also work between ticks, so a client
  that draws fewer frames plays worse.

Every match is one line in `run/arena/SLOT/results-A-B.jsonl`. New runs add to the file.

`walk` against itself came out at 49.0% (42.2% to 55.9%) over 200 matches, with no draws and half of them over within
21 seconds. That was with Silent Aura, before `walk` changed to Aim Assist and Trigger Bot. With those it came out at
40.0% (28.6% to 52.6%) over 60 matches, half of them over within 23 seconds. `anchor` won 18.5% (10.9% to 29.6%) against
`walk` over 70 matches.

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

## Settings

Set them in front of the command, for example `DELAY=20 TOTEMS=1 tools/arena/run.sh walk walk`.

| Name | Default | What it is |
| --- | --- | --- |
| `DELAY`, `JITTER` | 45, 5 | Delay each way and how much it varies, in milliseconds |
| `SEED` | 1 | The order of clients and sides |
| `LIMIT` | 120 | Seconds until a draw |
| `TOTEMS` | 3 | Totems each |
| `DIFFICULTY` | hard | The server's difficulty. Explosions hurt more on hard |
| `SLOT` | 0 | Another number runs a second arena at the same time |
| `NOBUILD` | | Set to 1 to skip compiling first |
| `DEBUG` | false | Set to true to log every hit and what the modules are doing |
