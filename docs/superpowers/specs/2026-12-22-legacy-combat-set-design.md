# The 1.8 combat set: design

Approved in chat on 2026-12-22 ("Build separate 1.8 set"). Calls marked *my call* were not discussed.

## Why

The legacy side's combat modules are the modern ones with exceptions added. 1.8 fights run on another clock: no attack
charge, and a ten-tick window after each hit in which an equal hit does nothing. The main place it is for is a BedWars1058
server on modern Paper with a 1.8-combat plugin, so the client still speaks 1.21.11.

## Goals

- Six modules built around that clock, only on the legacy side, replacing the modern ones that did the same job there.
- One of them has the hands at a time, and the player's own input always wins: a slot pick, a click, a held key.
- Real input only. Reach stays vanilla. Nothing turns the camera except Heal, for a splash potion.

## Not goals

- The locked modules, Silent Aura, Aim Assist, Aim Lock and Fireball Deflect stay as they are. So do Auto Pearl, Auto
  P-Crit and Auto Pot (*my call*: Auto Pot is the only one that keeps buffs up and restocks).
- No packet work and no new anticheat bypasses.

## Approaches

1. **A separate set (picked).** Each side lists only modules that make sense there; no module carries two rule sets.
2. Keep the modern modules and give each its own 1.8 settings: quicker, but still modern modules underneath.

## The side

A combat module can be modern-only or, new, legacy-only. A module the open side rules out is kept off, left out of that
side's list and search, remembered, and turned back on with its side. Auto Clicker, Trigger Bot, Hit Select, W Tap and
Jump Reset become modern-only and name their replacement. A key bound to a module on each side toggles the one that exists
on the open side, with no message about the other.

## The clock

`ticksToOpen(target)`: how many ticks until a click sent now would count. It comes from the hurt time you see less your
round trip (low end, rounded down), or, while the answer to your hit is still on its way, from the tick of that hit. Only a
window your own hit opened counts; a crit may still go into the window of a normal hit.

## Modules

- **Clicker.** Clicks while you hold attack, or while the crosshair is on an opponent. The rhythm runs at the CPS range.
  A click goes out on the first tick a hit counts, whatever the rhythm says. A click that would be wasted only swings your
  arm, your own clicks included. One click after a timed hit is let through in case the hit came a moment too early. A
  click is kept for someone about to walk into reach. Holds the side's target rules.
- **Sword Block.** Raises the sword with the use key after your hit, for a few ticks or until the next hit can count, and
  lowers it a tick before the click (the game drops clicks while an item is in use). Holding the use key yourself does the
  same for as long as you hold it. Only when the server has made the sword blockable, unless Always try is on.
- **Combo.** After a hit that counts, lets go of W, presses S or sneaks. The tap lasts longer while they are nearer than
  Keep away, and always ends in time for the sprint to be back for the next hit. Never steps back over an edge.
- **Knockback.** Jumps on the tick the knockback arrives, when sprinting into it.
- **Rod.** Throws a rod, snowball or egg when its flight from where you look would hit, to open a fight or to reach
  someone you have just knocked away, then returns to your slot. A key throws on demand.
- **Heal.** Below a health threshold, uses a splash potion, a golden apple or a drinkable potion, whichever the gap in the
  fight has time for. Below an emergency threshold it doesn't wait for a gap.

Order for the hands: Heal, Rod, then the sword (Clicker, Sword Block). Combo and Knockback use only movement keys.

## Failure would be

Holding clicks that would have counted, leaving the use key or W stuck, dropping the player's own slot pick, or walking
them off a bridge.
