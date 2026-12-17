# evadenetwork.com

Static site (hand-written HTML, CSS, vanilla JS) served by the Cloudflare Worker `evade-network-site`.

- `site/` is exactly what goes live. `index.html` = home, `store.html` = /store (Under Construction page),
  `store-preview.html` = the new store (noindex), `legal/*.html` + `support.html` = DRAFT policy pages (noindex).
- `site/assets/catalog.js` is the store catalogue: every category, item, perk, price and status. Opening the store is
  a data change there (see the comment at the top of the file). Prices stay off the page until an item is `on_sale` with a price.
- `site/assets/checkout.js` is the one place a payment provider (Stripe, Tebex, ...) plugs in.
- `src/` holds the templates for the store page and the policy pages. After editing `src/` or the categories in
  `catalog.js`, run `python3 src/build.py`: it rewrites `site/store-preview.html` (FAQ + its structured data, and the
  pre-rendered category cards) and the policy pages. No dependencies. The output is committed, so deploying never runs it.
- `worker/` packs `site/` into one Worker script: `python3 worker/pack.py site` then `npx wrangler deploy` from `worker/`.
  Asset upload through wrangler fails with the current token, which is why files are embedded.

`soon.css` / `soon.js` are shared by the home page, /store and the store preview. After changing them, check all three.

Launch day for the store: replace `store.html` with the preview (or route /store to it), remove the `noindex` meta,
point the policy pages' header link to /store, add /store to `sitemap.xml`.
