#!/usr/bin/env bash
# lite-boot.sh <paper version> <plugin jar>
# Starts a real Paper server with StoryNPCs Lite, uses a few commands, stops it and starts it
# again. Fails on any error of the plugin, and when the server does not stop by itself: Paper
# closes the plugin before it saves the world, which hung the server once.
set -euo pipefail

version=$1
plugin=$(realpath "$2")
work=$(mktemp -d)
cd "$work"
mkdir plugins
cp "$plugin" plugins/
echo 'eula=true' > eula.txt
# Without villages of the game: one with chests on the building ground makes Larkhill refuse.
printf 'online-mode=false\nlevel-type=minecraft\\:flat\nview-distance=4\nsimulation-distance=4\ngenerate-structures=false\n' > server.properties

builds="https://fill.papermc.io/v3/projects/paper/versions/$version/builds/latest"
url=$(curl -fsSL --retry 5 -A 'storynpcs-lite-ci' "$builds" | jq -r '.downloads["server:default"].url')
curl -fsSL --retry 5 -A 'storynpcs-lite-ci' -o paper.jar "$url"

fail() {
  echo "FAILED: $1"
  tail -n 150 "$log"
  exit 1
}

wait_for() {
  for _ in $(seq "$2"); do
    grep -qF -- "$1" "$log" && return 0
    kill -0 "$server" 2>/dev/null || fail "the server ended before '$1'"
    sleep 1
  done
  fail "no '$1' within $2 seconds"
}

for round in 1 2; do
  log="$work/round-$round.log"
  mkfifo "in-$round"
  java -Xmx2G -jar paper.jar --nogui < "in-$round" > "$log" 2>&1 &
  server=$!
  exec 3> "in-$round"
  wait_for 'For help, type "help"' 300

  echo 'storynpcs npc list' >&3
  wait_for "'Captain Valerie'" 20
  if [ "$round" = 1 ]; then
    echo 'forceload add 0 0' >&3
    echo 'storynpcs npc spawn storynpcs:guard_captain 0 -60 0' >&3
    echo 'storynpcs zone place starter_village 300 -60 300 north' >&3
    wait_for 'Larkhill is ready' 90
  fi
  sleep 5
  echo 'execute if entity @e[type=!player,name="Captain Valerie"] run say captain is here' >&3
  wait_for 'captain is here' 20
  echo 'storynpcs config set guide.trackerQuests 5' >&3
  echo 'storynpcs reload' >&3
  wait_for 'Validation PASSED' 20

  echo 'stop' >&3
  for _ in $(seq 60); do kill -0 "$server" 2>/dev/null || break; sleep 1; done
  kill -0 "$server" 2>/dev/null && { kill -9 "$server"; fail 'the server did not stop within 60 seconds'; }
  exec 3>&-
  if grep -nE 'ERROR\].*(StoryNPCs|storynpcs)|Exception.*storynpcs|at com\.storynpcs\.|NoClassDefFoundError|zip file closed' "$log"; then
    fail 'errors in the log'
  fi
  grep -q 'trackerQuests: 5' plugins/StoryNPCsLite/config.yml || fail 'the setting was not saved'
  echo "Round $round is fine."
done
