Sections taken off the home page on Dec 30 (John: "New top, hide empty parts").
Put trailer.html back when the trailer is finished, and ladder.html back when the server sends real rankings
(also add its link to the header, menu and footer in index.html, then rebuild the other pages).

Voice chat (off since Dec 30, John's choice). To bring it back once the relay-only version is in place:
VOICE_ON = True in src/build-voice.py, remove "hidden" from the voice entry in src/updates.json, put the tile and news card from
voice-home.html back in index.html, add the /voice links to the header, menu, footers, 404 and HCF commands, and the sitemap line.

Paid store (parked Dec 31): John wants the store to run on gift card codes won in HCF only, so the old page with ranks, cosmetics,
paid gift cards and the Stripe code moved to paid-store/. It was never open for sales. The store is now src/store-body.html + src/store/.
