#!/bin/sh
# usage: launch.sh main|bot
cd "${R:-/home/user/Erebus-Client}"
DISPLAY=:97 LIBGL_ALWAYS_SOFTWARE=1 exec java -Xmx2G -Dfabric.dli.config=${S:-/tmp/erebus-rig}/srv/$1.cfg -Dfabric.dli.env=client  -Dfabric.dli.main=net.fabricmc.loader.impl.launch.knot.KnotClient @build/loom-cache/argFiles/runClient net.fabricmc.devlaunchinjector.Main
