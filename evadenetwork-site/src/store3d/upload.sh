#!/bin/sh
# Puts the item sheet and the moving pictures in the media bucket (served at /media/store/). usage: upload.sh DIR
D=$(cd "$1" && pwd); cd "$(dirname "$0")/../../worker" || exit 1
for f in "$D"/*; do
  CLOUDFLARE_API_TOKEN=${CLOUDFLARE_API_TOKEN:-dummy} CLOUDFLARE_ACCOUNT_ID=192d2ff16bfd61d970dc9cc0433ab35b npx -y wrangler@4 r2 object put "evade-network-media/store/$(basename "$f")" --file "$f" --content-type "image/${f##*.}" --remote 2>&1 | grep -iE "complete|error" || exit 1
done
