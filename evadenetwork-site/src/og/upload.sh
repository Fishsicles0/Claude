#!/bin/sh
# Puts the preview pictures in the media bucket (served at /media/og/). Run after src/og/build.js, before deploying.
# They are cached for a year: give a changed picture a new name.
cd "$(dirname "$0")/../../worker" || exit 1
for f in ../site/assets/og-*.jpg; do
  CLOUDFLARE_API_TOKEN=${CLOUDFLARE_API_TOKEN:-dummy} CLOUDFLARE_ACCOUNT_ID=192d2ff16bfd61d970dc9cc0433ab35b npx -y wrangler@4 r2 object put "evade-network-media/og/$(basename "$f")" --file "$f" --content-type image/jpeg --remote || exit 1
done
