# Guide pages

Each `*.html` here becomes `/guides/<name>` (scripts/build-pages.py, `write_guides`). Header lines, then `---`, then the page.

    title:       what search results show (" · Evade Client" is added)
    h1:          the headline on the page
    description: the search result's text, up to 158 characters
    lead:        the line under the headline, also used on /guides
    short:       the guide's name in lists
    order:       its place on /guides (1 is first)
    updated:     YYYY-MM-DD, the day the text was last checked

Every `<section class="doc-sec" id="...">` with an `<h2>` gets a line in the side menu.

Rules: no other client's name, no server names, no prices. FPS numbers come from `{{FPS_TABLE}}` (site-src/bench.json) only.
Tokens such as `{{MCR}}` (1.20.1 to 26.4.1), `{{MCS}}` (every version, long), `{{TOTAL}}` and `{{COS_TOTAL}}` work here too.
