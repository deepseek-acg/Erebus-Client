#!/bin/sh
# bowtest.sh PATTERN N DIST: the Tester (Aim Assist, Projectile aim) shoots N full-draw arrows at BotTarget DIST blocks
# away along +z while the bot moves by PATTERN (botpat.py). SWAP=1: sword in hand while the bot moves, bow just before drawing. Hits = shots after which BotTarget's damage_taken rose.
S=${S:-/tmp/erebus-rig}; C=$S/rig/c.sh; L=$S/srv/srv.log; X97="python3 $S/rig/xt97.py"
q() { n=$(wc -l < $L); $C "$1"; sleep 0.6; tail -n +$((n+1)) $L | grep -o "$2" | tail -1; }
P=$1; N=$2; D=$3
$C "gamemode survival Tester"; $C "gamemode survival BotTarget"
$C "fill -30 -60 -10 30 -30 50 air"; $C "fill -30 -42 -10 30 -41 50 stone"
$C "scoreboard objectives add dmg minecraft.custom:minecraft.damage_taken"
$C "clear Tester"; $C "item replace entity Tester hotbar.0 with bow"; $C "item replace entity Tester hotbar.1 with arrow 64"; $C "item replace entity Tester hotbar.2 with diamond_sword"
$C "effect give Tester resistance infinite 4 true"; $C "effect give BotTarget resistance infinite 3 true"
$C "effect give BotTarget saturation infinite 1 true"
hits=0; i=0
while [ $i -lt $N ]; do
  i=$((i+1))
  $C "kill @e[type=arrow]"; $C "effect give BotTarget instant_health 1 20 true"
  $C "item replace entity Tester hotbar.1 with arrow 64"
  $C "tp BotTarget 0.5 -40 $((D)).5 180 0"; $C "tp Tester 0.5 -40 0.5 0 0"; sleep 0.8
  if [ "$SWAP" = 1 ]; then $X97 key 3; else $X97 key 1; fi; $C "scoreboard players set BotTarget dmg 0"; sleep 0.3
  python3 $S/rig/botpat.py $P 2.6 &
  sleep 0.5; [ "$SWAP" = 1 ] && { sleep 0.6; $X97 key 1; sleep 0.05; }; $X97 down 3; sleep 1.1; $X97 up 3
  wait; sleep 1.2
  v=$(q "scoreboard players get BotTarget dmg" "BotTarget has [0-9]*" | grep -o "[0-9]*$")
  [ "${v:-0}" -gt 0 ] && hits=$((hits+1))
  echo "  shot $i dmg=${v:-0}" >&2
done
echo "$P${SWAP:+swap} $D $hits/$N"
