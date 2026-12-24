#!/bin/bash
# Throwaway Paper 1.21.11 server in /tmp/paper with SkillRanks (CI only). Usage: run.sh <jar> [DiscordSRV jar]
set -euo pipefail
HERE=$(cd "$(dirname "$0")" && pwd); D=/tmp/paper; mkdir -p $D/plugins; cp "$@" $D/plugins/; cd $D
if [ -n "${OLD_DATA:-}" ]; then mkdir -p plugins/SkillRanks; cp "$HERE"/from-1.0.0/*.yml plugins/SkillRanks/; fi
URL=$(curl -fsSL https://fill.papermc.io/v3/projects/paper/versions/1.21.11/builds | jq -r '([.[] | select(.channel=="STABLE")] + .)[0].downloads."server:default".url')
echo "Paper: $URL"; curl -fsSL -o paper.jar "$URL"; echo eula=true > eula.txt
printf 'online-mode=false\nenforce-secure-profile=false\nlevel-type=minecraft\\:flat\ngenerate-structures=false\nspawn-protection=0\ndifficulty=peaceful\n' > server.properties
mkfifo in; (exec 3<>in; sleep infinity) &
start() { "${SERVER_JAVA:-java}" -Xmx2G -jar paper.jar --nogui < in >> paper.log 2>&1 & PID=$!; exec 4> in; for i in $(seq 1 120); do [ "$(grep -c 'Done (' paper.log)" -ge "$1" ] && return; sleep 1; done; tail -50 paper.log; exit 1; }
stop() { echo stop > in; wait $PID || true; }
start 1; echo 'gamerule respawn_radius 0' > in; echo 'gamerule immediate_respawn true' > in
node "$HERE/live.js" $D ${OLD_DATA:-} || { tail -80 paper.log; exit 1; }
stop; SAVED=$(cat plugins/SkillRanks/data.yml); echo "$SAVED"
start 2; echo 'rank Beta' > in; echo 'rank top' > in; sleep 3; tail -8 paper.log; stop
[ "$SAVED" = "$(cat plugins/SkillRanks/data.yml)" ] && echo "ok: ranks are the same after a restart"
grep -iE 'SkillRanks|DiscordSRV' paper.log | cut -c1-220 | head -40
if grep -E 'SkillRanks.*(Exception|Error)|(Exception|Error).*skillranks|at .*emberforge\.skillranks' paper.log; then echo "errors from SkillRanks"; exit 1; fi
if grep -E "WARN.*\[SkillRanks\]" paper.log; then echo "unexpected warnings"; exit 1; fi
echo "ALL LIVE CHECKS PASSED"
