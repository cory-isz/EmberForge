#!/bin/bash
# Test only: gets the Xaero mods for one case into /tmp/mods, straight from Modrinth. Usage: mods.sh <case>
set -euo pipefail
mkdir -p /tmp/mods; cd /tmp/mods
get() { # project, version filter ("" = newest)
  local Q='https://api.modrinth.com/v2/project/'$1'/version?game_versions=%5B%221.21.11%22%5D&loaders=%5B%22fabric%22%5D'
  local F; F=$(curl -fsSL "$Q" | jq -c --arg v "$2" '[.[] | select($v == "" or (.version_number | contains($v)))][0].files | (map(select(.primary)) + .)[0]')
  [ "$F" != null ] || { echo "no $1 $2 for 1.21.11"; exit 1; }
  curl -fsSL -O "$(jq -r .url <<<"$F")"; echo "$(jq -r .hashes.sha512 <<<"$F")  $(basename "$(jq -r .url <<<"$F" | sed 's/%2B/+/g')")" | sha512sum -c
}
case "$1" in
  minimap) get xaeros-minimap "" ;;
  worldmap) get xaeros-world-map "" ;;
  both|authme|companion) get xaeros-minimap ""; get xaeros-world-map "" ;;
  old) get xaeros-minimap 25.3.0 ;;
  fair) get xaeros-minimap-fair "" ;;
esac
ls -l
