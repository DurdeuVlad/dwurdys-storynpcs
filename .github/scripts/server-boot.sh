#!/usr/bin/env bash
# Production test for the 26.1.2 line: a real dedicated server built from the
# official NeoForge installer plus the jar from build/libs.
#   1. A new world: the file players download starts outside the development
#      classpath, its bundled libraries load, an NPC spawns and runs a script.
#   2. A world saved on Minecraft 1.21.1 (fixtures/world-1.21.1.zip): NPCs keep
#      their gear, and so do the vanilla mobs that stand in the same chunk.
#
# Usage: server-boot.sh <neoforge-version> <storynpcs-jar>
set -euo pipefail
VERSION="$1"; JAR="$(realpath "$2")"
FIXTURE="$(realpath "$(dirname "$0")/fixtures/world-1.21.1.zip")"
WORK="boot-${VERSION}"
rm -rf "$WORK"; mkdir -p "$WORK/mods"; cd "$WORK"

URL="https://maven.neoforged.net/releases/net/neoforged/neoforge/${VERSION}/neoforge-${VERSION}-installer.jar"
echo "Installer: $URL"
curl -fsSL --retry 4 --max-time 300 -o installer.jar "$URL"
timeout 600 java -jar installer.jar --installServer > installer.log 2>&1 || { tail -50 installer.log; exit 1; }
cp "$JAR" mods/

echo 'eula=true' > eula.txt
cat > server.properties <<PROPS
online-mode=false
level-type=minecraft\\:flat
generate-structures=false
server-port=${PORT:-25565}
spawn-protection=0
max-tick-time=-1
pause-when-empty-seconds=-1
PROPS
echo '-Xmx2G' > user_jvm_args.txt

# run_server <log> <seconds> : starts the server, sends it the commands from
# stdin one by one, waits, stops it. Every answer lands in the log.
run_server() {
  local log="$1" settle="$2" commands pid ok=0
  commands="$(cat)"
  rm -f cmd; mkfifo cmd
  ./run.sh nogui < cmd > "$log" 2>&1 &
  pid=$!
  exec 3>cmd
  for _ in $(seq 1 240); do
    if grep -q 'Done (' "$log"; then ok=1; break; fi
    if ! kill -0 $pid 2>/dev/null; then break; fi
    sleep 2
  done
  if [ $ok = 1 ]; then
    echo 'forceload add 0 0 31 31' >&3 || true
    sleep 5
    while IFS= read -r line; do echo "$line" >&3 || true; sleep 0.3; done <<< "$commands"
    sleep "$settle"
    echo 'stop' >&3 || true
  fi
  exec 3>&-
  # Never wait forever: a server that ignores "stop" gets a thread dump in the
  # log and is killed, so the job fails fast and shows why.
  for _ in $(seq 1 60); do kill -0 $pid 2>/dev/null || break; sleep 2; done
  if kill -0 $pid 2>/dev/null; then
    echo "Server still running; thread dump, then kill"
    for child in $(pgrep -P $pid); do jstack "$child" 2>/dev/null | head -150 || true; done
    pkill -9 -P $pid 2>/dev/null || true
    kill -9 $pid 2>/dev/null || true
  fi
  wait $pid 2>/dev/null || true
  echo "----- $log (tail) -----"
  tail -40 "$log"
  grep -q 'Done (' "$log" || { echo "FAIL: server never finished starting ($log)"; exit 1; }
  if grep -E '/(ERROR|FATAL)\].*storynpcs|storynpcs.*Exception|at .*com\.storynpcs|Serialization errors' "$log"; then
    echo "FAIL: errors mentioning StoryNPCs in $log"; exit 1
  fi
}
expect() { grep -qE "\] $2\$" "$1" || { echo "FAIL: $3"; exit 1; }; }
# A crashed server must fail the checks above, not end this script silently.
trap '' PIPE

# ----- 1. New world -----
# The regular expression in the script matters: Rhino finds its RegExp support
# through a service lookup, which mod class loaders can break.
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
run_server new-world.log 3 <<'CMD'
summon storynpcs:npc 2 -60 2 {StoryNpcDefinitionId:"storynpcs:boot"}
execute as @e[type=storynpcs:npc,name="Boot Test"] run say NPC_OK
CMD
expect new-world.log '.*\[Boot Test\] NPC_OK' "the NPC did not spawn with its definition"
grep -q 'SCRIPT_BOOT_OK' new-world.log || { echo "FAIL: the NPC's script did not run"; exit 1; }

# ----- 2. World from Minecraft 1.21.1 -----
rm -rf world; unzip -q "$FIXTURE"
SWORD='minecraft:netherite_sword[damage=100,custom_name={text:"Dawnbreaker",color:"gold"},enchantments~[{enchantments:"minecraft:sharpness",levels:5}]]'
run_server old-world.log 1 <<CMD
execute as @e[type=storynpcs:npc,name=Guard] if items entity @s weapon.mainhand ${SWORD} run say SWORD_OK
execute as @e[type=storynpcs:npc,name=Guard] if items entity @s armor.chest minecraft:leather_chestplate[dyed_color=16711680,trim~{material:"minecraft:gold"}] run say ARMOR_OK
execute as @e[type=storynpcs:npc,name="Chain Seller"] run say SHOP_OK
execute as @e[type=minecraft:zombie,name=Zed] if items entity @s weapon.mainhand minecraft:iron_sword[damage=5] if items entity @s armor.head minecraft:diamond_helmet run say ZOMBIE_OK
execute as @e[type=minecraft:armor_stand,name=Rack] if items entity @s armor.chest minecraft:leather_chestplate[dyed_color=255] run say STAND_OK
execute if items block 12 -60 23 container.0 storynpcs:npc_wand run say CHEST_OK
CMD
expect old-world.log '.*\[Guard\] SWORD_OK' "an NPC lost its sword, or the sword its name or enchantments"
expect old-world.log '.*\[Guard\] ARMOR_OK' "an NPC lost its armor, or the armor its color or trim"
expect old-world.log '.*\[Chain Seller\] SHOP_OK' "an NPC is gone"
expect old-world.log '.*\[Zed\] ZOMBIE_OK' "a zombie beside the NPCs lost its name or gear"
expect old-world.log '.*\[Rack\] STAND_OK' "an armor stand beside the NPCs lost its name or armor"
expect old-world.log '.*CHEST_OK' "a chest lost a StoryNPCs item"
grep -q 'Validation PASSED' old-world.log || { echo "FAIL: the definitions of the old world do not load"; exit 1; }
echo "PASS: NeoForge ${VERSION} booted with StoryNPCs, and a 1.21.1 world came over intact"
