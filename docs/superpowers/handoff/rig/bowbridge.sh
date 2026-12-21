#!/bin/sh
# bowbridge.sh N DIST [swap]: like bowtest.sh, but BotTarget sneak-bridges backwards along +x over a void (a
# 1-block pad at z=DIST, nothing below but a safety floor 20 blocks down). With "swap" the Tester holds a sword
# while the bot moves and swaps to the bow only right before drawing (habits must be learned sword in hand).
S=${S:-/tmp/erebus-rig}; C=$S/rig/c.sh; L=$S/srv/srv.log; X97="python3 $S/rig/xt97.py"
q() { n=$(wc -l < $L); $C "$1"; sleep 0.6; tail -n +$((n+1)) $L | grep -o "$2" | tail -1; }
N=$1; D=$2; W=$3
$C "gamemode survival Tester"; $C "gamemode survival BotTarget"
$C "scoreboard objectives add dmg minecraft.custom:minecraft.damage_taken"
$C "clear Tester"; $C "item replace entity Tester hotbar.0 with bow"; $C "item replace entity Tester hotbar.1 with arrow 64"
$C "item replace entity Tester hotbar.2 with diamond_sword"
$C "effect give Tester resistance infinite 4 true"; $C "effect clear BotTarget resistance"; $C "effect give BotTarget resistance infinite 3 true"
$C "effect give BotTarget saturation infinite 1 true"
hits=0; i=0
while [ $i -lt $N ]; do
  i=$((i+1))
  $C "fill -30 -60 -10 30 -30 50 air"; $C "fill -30 -61 -10 30 -61 50 stone"
  $C "fill -1 -41 -1 1 -41 1 stone"; $C "setblock 0 -41 $D stone"
  $C "kill @e[type=arrow]"; $C "kill @e[type=item]"; $C "effect give BotTarget instant_health 1 20 true"
  $C "clear BotTarget"; $C "item replace entity BotTarget hotbar.0 with stone 64"
  $C "item replace entity Tester hotbar.1 with arrow 64"
  $C "tp BotTarget 0.5 -40 $D.5 90 79"; $C "tp Tester 0.5 -40 0.5 0 0"; sleep 0.8
  if [ "$W" = swap ]; then $X97 key 3; else $X97 key 1; fi
  $C "scoreboard players set BotTarget dmg 0"; sleep 0.3
  python3 $S/rig/botpat.py bridge 2.8 &
  sleep 0.5
  if [ "$W" = swap ]; then sleep 0.6; $X97 key 1; sleep 0.05; $X97 down 3; sleep 1.1; $X97 up 3
  else $X97 down 3; sleep 1.1; $X97 up 3; fi
  wait; sleep 1.2
  v=$(q "scoreboard players get BotTarget dmg" "BotTarget has [0-9]*" | grep -o "[0-9]*$")
  [ "${v:-0}" -gt 0 ] && hits=$((hits+1))
  echo "  shot $i dmg=${v:-0}" >&2
done
echo "bridge$W $D $hits/$N"
