#!/bin/sh
# psrvup.sh: replace the vanilla test server with Paper + GrimAC (psrv) on 25565, then relaunch bot and Tester
S=${S:-/tmp/erebus-rig}
pkill -9 -f "srv/widelag.cfg"; pkill -9 -f "srv/bot.cfg"
if pgrep -f "server.jar nogui" >/dev/null; then echo "stop" >> $S/srv/in; sleep 10; pkill -f "server.jar nogui"; fi
pkill -f "tail -f in"; pkill -f "tail -n 0 -f"; sleep 1
: > $S/srv/in; : > $S/srv/srv.log
cd $S/psrv
(setsid nohup sh -c "tail -n 0 -f $S/srv/in | java -Xmx3G -jar paper.jar nogui >> $S/srv/srv.log 2>&1" >/dev/null 2>&1 </dev/null &)
until grep -q "Done (" $S/srv/srv.log; do sleep 2; done; echo paper up
cd $S/srv; n=$(grep -c "BotTarget joined" srv.log); (setsid sh $S/rig/launch98.sh bot > bot.log 2>&1 < /dev/null &)
until [ $(grep -c "BotTarget joined" srv.log) -gt $n ]; do sleep 3; done; echo bot joined
sh $S/rig/relaunch.sh
