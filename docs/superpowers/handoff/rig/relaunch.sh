#!/bin/sh
# relaunch.sh [extra -D props]: restart the Tester client through the lag proxy and wait until it has joined
S=${S:-/tmp/erebus-rig}
pkill -9 -f "srv/widelag.cfg"; sleep 2
n=$(grep -c "Tester joined" $S/srv/srv.log)
cd $S/srv; JAVA_TOOL_OPTIONS="$JAVA_TOOL_OPTIONS $*" setsid sh $S/rig/launch97.sh widelag > $S/srv/main.log 2>&1 < /dev/null &
until [ $(grep -c "Tester joined" $S/srv/srv.log) -gt $n ]; do sleep 2; done; sleep 6; echo joined
