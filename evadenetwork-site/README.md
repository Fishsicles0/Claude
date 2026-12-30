# evadenetwork.com

Static site (hand-written HTML, CSS, vanilla JS) served by the Cloudflare Worker `evade-network-site`.

- `site/` is exactly what goes live. `index.html` = home, `store.html` = /store (Under Construction page),
  `store-preview.html` = the new store (noindex), `legal/*.html` + `support.html` = DRAFT policy pages (noindex).
- `site/assets/catalog.js` is the store catalogue: every category, item, perk, price and status. Opening the store is
  a data change there (see the comment at the top of the file). Prices stay off the page until an item is `on_sale` with a price.
- `site/assets/checkout.js` is the one place a payment provider (Stripe, Tebex, ...) plugs in.
- `src/` holds the templates for the store page and the policy pages. After editing `src/` or the categories in
  `catalog.js`, run `python3 src/build.py --store`: it rewrites `site/store-preview.html` (FAQ + its structured data, and the
  pre-rendered category cards) and the policy pages. No dependencies. The output is committed, so deploying never runs it.
- `worker/` packs `site/` into one Worker script: `python3 worker/pack.py site` then `npx wrangler deploy` from `worker/`.
  Asset upload through wrangler fails with the current token, which is why files are embedded.

`soon.css` / `soon.js` are shared by the home page, /store and the store preview. After changing them, check all three.

Launch day for the store: replace `store.html` with the preview (or route /store to it), remove the `noindex` meta,
point the policy pages' header link to /store, add /store to `sitemap.xml`.

## Photos and video (Dec 19)
Big media is NOT packed into the Worker (the free plan caps a Worker at 3 MB). It lives in the R2 bucket
`evade-network-media` (binding `MEDIA` in wrangler.jsonc) and is served at `/media/<key>` with a one-year cache,
so a changed photo must get a new name. Photos: `photos/<name>-720|1280|1920.webp`, made from the graded
Photon shots in project files `evade-network-trailer-v7/source/photos/` (resize with Lanczos, WebP q82).
Upload: `PUT https://api.cloudflare.com/client/v4/accounts/<account>/r2/buckets/evade-network-media/objects/photos/<file>`.

- `site/assets/home-plus.css` / `home-plus.js`: the Dec 19 home upgrade (hero slideshow, Built different tiles,
  Explore the map rail + viewer, join band). Remove both tags from index.html to undo it.
- `site.css` / `site.js`: copy buttons and the menu for the 404 page; `src/build-voice.py site` rebuilds voice.html
  and 404.html from index.html's header, menu and footer (run it after changing those).
- `/api/status` (worker-main.js): live server status, fetched by the Worker from mcsrvstat.us at most once a minute.
- Tests: `node worker/test/store.test.mjs`.
