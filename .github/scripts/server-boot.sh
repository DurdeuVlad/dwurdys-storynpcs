#!/usr/bin/env bash
# Production boot test for the 1.20.1 line: a real dedicated server built from
# the official loader installer plus the jar from build/libs. Proves that the
# file players download starts outside the development classpath, that its
# bundled libraries load, and that an NPC spawns and runs a script.
#
# Usage: server-boot.sh <forge|neoforge> <loader-version> <storynpcs-jar>
set -euo pipefail
LOADER="$1"; VERSION="$2"; JAR="$(realpath "$3")"
MC=1.20.1
WORK="boot-${LOADER}-${VERSION}"
rm -rf "$WORK"; mkdir -p "$WORK/mods"; cd "$WORK"

if [ "$LOADER" = forge ]; then
  URL="https://maven.minecraftforge.net/net/minecraftforge/forge/${MC}-${VERSION}/forge-${MC}-${VERSION}-installer.jar"
else
  URL="https://maven.neoforged.net/releases/net/neoforged/forge/${MC}-${VERSION}/forge-${MC}-${VERSION}-installer.jar"
fi
echo "Installer: $URL"
curl -fsSL --retry 4 --max-time 300 -o installer.jar "$URL"
# Only the installation is tried again: it downloads some 50 libraries, and Maven servers turn shared runners away now
# and then. What is there already is kept. Whatever happens after this fails the job at once.
for attempt in 1 2 3 4; do
  timeout 300 java -jar installer.jar --installServer > installer.log 2>&1 && break
  tail -50 installer.log
  [ "$attempt" = 4 ] && exit 1
  echo "::warning::the $LOADER installer failed (attempt $attempt of 4), retrying in 60s"
  sleep 60
done
cp "$JAR" mods/

echo 'eula=true' > eula.txt
cat > server.properties <<PROPS
online-mode=false
level-type=minecraft\\:flat
server-port=${PORT:-25565}
spawn-protection=0
max-tick-time=-1
PROPS
echo '-Xmx2G' > user_jvm_args.txt

# A scripted NPC. The regular expression matters: Rhino finds its RegExp
# support through a service lookup, which mod class loaders can break.
DEFS=world/storynpcs/definitions
mkdir -p "$DEFS/npcs" "$DEFS/scripts"
cat > "$DEFS/scripts/boot.yaml" <<'YAML'
schemaVersion: 1
id: "storynpcs:boot"
hooks: ["init"]
source: |
  function init() {
    storynpcs.log("SCRIPT_" + "b00t".replace(/0/g, "o").toUpperCase() + "_OK");
  }
YAML
cat > "$DEFS/npcs/boot.yaml" <<'YAML'
schemaVersion: 1
id: "storynpcs:boot"
display:
  name: "Boot Test"
stats:
  maxHealth: 20.0
scripts: ["storynpcs:boot"]
YAML

mkfifo cmd
./run.sh nogui < cmd > server.out 2>&1 &
PID=$!
exec 3>cmd
# A crashed server must fail the checks below, not end this script silently.
trap '' PIPE
ok=0
for _ in $(seq 1 240); do
  if grep -q 'Done (' server.out; then ok=1; break; fi
  if ! kill -0 $PID 2>/dev/null; then break; fi
  sleep 2
done
if [ $ok = 1 ]; then
  {
    echo 'forceload add 0 0'
    # Forge 47.1.7 and 47.1.8 loop forever on mobs that use the default eye height.
    echo 'execute positioned 4 -60 4 summon minecraft:pig run say VANILLA_MOB_OK'
    echo 'summon storynpcs:npc 2 -60 2 {StoryNpcDefinitionId:"storynpcs:boot"}'
  } >&3 || true
  sleep 10
  echo 'execute as @e[type=storynpcs:npc,name="Boot Test"] run say NPC_OK' >&3 || true
  sleep 2
  echo 'stop' >&3 || true
fi
exec 3>&-
# Never wait forever: a server that ignores "stop" gets a thread dump in the
# log and is killed, so the job fails fast and shows why.
for _ in $(seq 1 60); do kill -0 $PID 2>/dev/null || break; sleep 2; done
if kill -0 $PID 2>/dev/null; then
  echo "Server still running; thread dump, then kill"
  for child in $(pgrep -P $PID); do jstack "$child" 2>/dev/null | head -150 || true; done
  pkill -9 -P $PID 2>/dev/null || true
  kill -9 $PID 2>/dev/null || true
fi
wait $PID 2>/dev/null || true

echo "----- server log (tail) -----"
tail -60 server.out
grep -q 'Done (' server.out || { echo "FAIL: server never finished starting"; exit 1; }
grep -q 'VANILLA_MOB_OK' server.out || { echo "FAIL: no mob could be spawned"; exit 1; }
grep -q 'NPC_OK' server.out || { echo "FAIL: the NPC did not spawn with its definition"; exit 1; }
grep -q 'SCRIPT_BOOT_OK' server.out || { echo "FAIL: the NPC's script did not run"; exit 1; }
if grep -E '/(ERROR|FATAL)\].*storynpcs|storynpcs.*Exception|at .*com\.storynpcs' logs/latest.log; then
  echo "FAIL: errors mentioning StoryNPCs in the server log"; exit 1
fi
echo "PASS: ${LOADER} ${MC}-${VERSION} booted with StoryNPCs"
