#!/usr/bin/env bash
# run.sh A B [MATCHES]: plays fighter A against fighter B on this machine and prints who won. See README.md.
set -u
[ $# -ge 2 ] || { echo "usage: $0 A B [MATCHES]"; exit 2; }
A=$1; B=$2; MATCHES=${3:-200}
DELAY=${DELAY:-45}; JITTER=${JITTER:-5}; SEED=${SEED:-1}; LIMIT=${LIMIT:-120}; TOTEMS=${TOTEMS:-3}
DIFFICULTY=${DIFFICULTY:-hard}; HEALTH=${HEALTH:-20}; SLOT=${SLOT:-0}
HERE=$(cd "$(dirname "$0")" && pwd); ROOT=$(cd "$HERE/../.." && pwd)
RUN=$ROOT/run/arena/$SLOT; OUT=$RUN/results-$A-$B.jsonl
PORT=$((25600 + 10 * SLOT)); DISPLAY_BASE=$((200 + 2 * SLOT))
JAVA=${JAVA_HOME:+$JAVA_HOME/bin/}java
VERSION=$("$JAVA" -version 2>&1 | sed -n 's/.*version "\([0-9]*\).*/\1/p' | head -1)
[ "${VERSION:-0}" -ge 25 ] || { echo "needs Java 25 or newer (JAVA_HOME), found ${VERSION:-none}"; exit 2; }

if [ -z "${NOBUILD:-}" ]; then (cd "$ROOT" && ./gradlew arenaFiles -q ${GRADLE_ARGS:-}) || exit 2; fi
mkdir -p "$RUN"
# one run per slot: a second one would delete the first one's world and take its ports
exec 9> "$RUN/lock"; flock -n 9 || { echo "slot $SLOT is in use; set SLOT to another number"; exit 2; }

PIDS=()
stop() { for p in "${PIDS[@]}"; do kill "$p" 2>/dev/null; done; wait 2>/dev/null; PIDS=(); }
trap stop EXIT
trap 'echo stopped; exit 130' INT TERM
fail() { echo "$1"; exit 1; }

# its own copy of the compiled classes: the games load them as they go, and compiling must not change a run under way
rm -rf "$RUN/build"; mkdir -p "$RUN/build"; cp -r "$ROOT/build/classes" "$ROOT/build/resources" "$RUN/build/"
own() { sed "s#$ROOT/build/\(classes\|resources\)#$RUN/build/\1#g" "$ROOT/build/arena/$1"; }
own launch.cfg > "$RUN/build/launch.cfg"
COMMON=(--sun-misc-unsafe-memory-access=allow --enable-native-access=ALL-UNNAMED -XX:StackShadowPages=32
    -Dfabric.dli.config="$RUN/build/launch.cfg" -Darena.debug=${DEBUG:-false}
    -cp "$(own classpath.txt)")
MAIN=net.fabricmc.devlaunchinjector.Main KNOT=net.fabricmc.loader.impl.launch.knot

# the lock (9) must not outlive this script in a child, hence 9>&- everywhere
rm -rf "$RUN/server" "$RUN/pearls.jsonl"; mkdir -p "$RUN/server"; cd "$RUN/server" || exit 2
echo "eula=true" > eula.txt
printf '%s\n' server-ip=127.0.0.1 server-port=$PORT online-mode=false level-type=minecraft:flat spawn-protection=0 \
    white-list=false enforce-whitelist=false max-tick-time=-1 \
    pause-when-empty-seconds=0 view-distance=5 simulation-distance=5 > server.properties
"$JAVA" -Xmx1500M "${COMMON[@]}" -Dfabric.dli.env=server -Dfabric.dli.main=$KNOT.KnotServer \
    -Darena.a="$A" -Darena.b="$B" -Darena.matches="$MATCHES" -Darena.seed="$SEED" -Darena.limit="$LIMIT" \
    -Darena.totems="$TOTEMS" -Darena.health="$HEALTH" -Darena.difficulty="$DIFFICULTY" -Darena.out="$OUT" \
    -Darena.pearls="$RUN/pearls.jsonl" \
    $MAIN nogui > "$RUN/server.log" 2>&1 < /dev/null 9>&- &
SERVER=$!; PIDS+=($SERVER)
for _ in $(seq 60); do
    grep -q "Done (" "$RUN/server.log" && break
    kill -0 $SERVER 2>/dev/null || break
    sleep 1
done
grep -q "Done (" "$RUN/server.log" || fail "the server didn't start: $RUN/server.log"

client() { # NAME NUMBER
    local dir=$RUN/$1 display=$((DISPLAY_BASE + $2)) port=$((PORT + 1 + $2))
    rm -rf "$dir"; mkdir -p "$dir"; cp "$HERE/options.txt" "$dir/"
    python3 "$HERE/lagproxy.py" $port $PORT "$DELAY" "$JITTER" smooth > "$RUN/proxy-$1.log" 2>&1 9>&- &
    PIDS+=($!)
    Xvfb :$display -screen 0 320x240x24 > /dev/null 2>&1 9>&- &
    PIDS+=($!)
    sleep 1
    # software rendering in a small window, one thread each, so both clients get the same share of the machine
    DISPLAY=:$display SDL_VIDEO_FORCE_EGL=1 SDL_AUDIO_DRIVER=dummy LIBGL_ALWAYS_SOFTWARE=1 LP_NUM_THREADS=1 \
        "$JAVA" -Xmx1500M "${COMMON[@]}" -Dfabric.dli.env=client -Dfabric.dli.main=$KNOT.KnotClient $MAIN \
        --username "$1" --gameDir "$dir" --width 320 --height 240 --quickPlayMultiplayer 127.0.0.1:$port \
        > "$RUN/$1.log" 2>&1 9>&- &
    PIDS+=($!)
}
echo "playing $MATCHES matches, results in $OUT"
touch "$OUT"; BEFORE=$(wc -l < "$OUT")
client First 0; client Second 1
for _ in $(seq 90); do
    grep -q "First joined the game" "$RUN/server.log" && grep -q "Second joined the game" "$RUN/server.log" && break
    sleep 1
done
for name in First Second; do
    grep -q "$name joined the game" "$RUN/server.log" || fail "client $name didn't join: $RUN/$name.log"
done
wait $SERVER
grep -q "arena: finished" "$RUN/server.log" || { DONE=1; echo "the run broke off: $RUN/server.log, First.log and Second.log"; }
stop
tail -n +$((BEFORE + 1)) "$OUT" > "$RUN/last.jsonl"
"$JAVA" "${COMMON[@]}" dev.erebus.arena.Summary "$RUN/last.jsonl" 2>/dev/null
cat "$RUN"/{First,Second}/foresight.jsonl > "$RUN/foresight.jsonl" 2>/dev/null
"$JAVA" "${COMMON[@]}" dev.erebus.arena.ForesightSummary "$RUN/foresight.jsonl" 2>/dev/null
if [ -s "$RUN/pearls.jsonl" ]; then
    "$JAVA" "${COMMON[@]}" dev.erebus.arena.PearlSummary "$RUN/pearls.jsonl" "$RUN/last.jsonl" 2>/dev/null
fi
exit ${DONE:-0}
