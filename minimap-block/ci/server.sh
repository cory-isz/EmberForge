#!/bin/bash
# Throwaway Paper 1.21.11 server in /tmp/paper (CI only). Usage: server.sh <MinimapBlock jar> <case>
set -euo pipefail
D=/tmp/paper; mkdir -p $D/plugins; cp "$1" $D/plugins/; cd $D
rel() { curl -fsSL -H "Authorization: Bearer $GH_TOKEN" "https://api.github.com/repos/$1/releases/latest" | jq -r "[.assets[] | select(.name | test(\"$2\"))][0].browser_download_url"; }
case "$2" in
  authme) U=$(rel AuthMe/AuthMeReloaded 'Paper.*jar$|^AuthMe-[0-9.]+jar$'); echo "$U"; curl -fsSL -o plugins/AuthMe.jar "$U"
    # join first, log in after, as on servers that don't use AuthMe's own pre-join window
    mkdir -p plugins/AuthMe; printf 'settings:\n    registration:\n        dialog:\n            preJoin:\n                enable: false\n' > plugins/AuthMe/config.yml ;;
  companion) U=$(rel turikhay/MapModCompanion 'jar$'); echo "$U"; curl -fsSL -o plugins/MapModCompanion.jar "$U" ;;
esac
URL=$(curl -fsSL https://fill.papermc.io/v3/projects/paper/versions/1.21.11/builds | jq -r '([.[] | select(.channel=="STABLE")] + .)[0].downloads."server:default".url')
echo "Paper: $URL"; curl -fsSL -o paper.jar "$URL"; echo eula=true > eula.txt
printf 'online-mode=false\nenforce-secure-profile=false\nlevel-type=minecraft\\:flat\ngenerate-structures=false\nspawn-protection=0\ndifficulty=peaceful\nallow-flight=true\n' > server.properties
mkfifo in; (sleep infinity > in &)
nohup sh -c "'$SERVER_JAVA' -Xmx2G -jar paper.jar --nogui < in > paper.log 2>&1" > /dev/null 2>&1 &
for i in $(seq 1 90); do grep -q 'Done (' paper.log 2>/dev/null && break; sleep 1; done
grep -q 'Done (' paper.log || { tail -40 paper.log; exit 1; }
grep -iE 'MinimapBlock|AuthMe|MapModCompanion' paper.log | head -20
