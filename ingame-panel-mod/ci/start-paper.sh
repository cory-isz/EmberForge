#!/bin/sh
# Starts a throwaway Paper 1.21.11 server in /tmp/paper with the given plugin jars. CI only.
set -e
mkdir -p /tmp/paper/plugins/Test
for j in "$@"; do cp "$j" /tmp/paper/plugins/; done
printf 'BotToken: "secret123"\nother: 1\n' > /tmp/paper/plugins/Test/config.yml
touch /tmp/paper/plugins/Test/big.txt
cd /tmp/paper
URL=$(curl -fsSL https://fill.papermc.io/v3/projects/paper/versions/1.21.11/builds | jq -r '([.[] | select(.channel=="STABLE")] + .)[0].downloads."server:default".url')
curl -fsSL -o paper.jar "$URL"
echo eula=true > eula.txt
printf 'online-mode=false\nenforce-secure-profile=false\nlevel-type=minecraft\\:flat\ngenerate-structures=false\nspawn-protection=0\n' > server.properties
mkfifo in
(sleep infinity > in &)
nohup sh -c "${SERVER_JAVA:-java} -Xmx2G -jar paper.jar --nogui < in > paper.log 2>&1" > /dev/null 2>&1 &
for i in $(seq 1 150); do grep -q 'Done (' paper.log 2>/dev/null && break; sleep 2; done
echo "op PanelTest" > in
sleep 2
grep -E "IngamePanel|Done \\(|Made PanelTest" paper.log || true
