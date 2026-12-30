/* =====================================================================
   Evade Network home page content
   ---------------------------------------------------------------------
   Everything on the home page that changes over time lives in this one
   file. Edit it, save it, and the page shows the new content. No build
   step: home.js reads window.EVADE_HOME when the page loads.

   Rules of thumb
   - Text is plain text. Don't put HTML in it; it is shown as written.
   - Dates are written "YYYY-MM-DD" (or "YYYY-MM-DDTHH:MM:SS-05:00" for
     a time in Eastern). They are shown as e.g. "Dec 18, 2026".
   - Images are paths on this site, like "/assets/art-squad.webp".
   - Links to this site start with "/" (e.g. "/store"). Links to other
     sites are full addresses ("https://...").
   - News, patch notes and events are written into index.html now: news by
     hand, patch notes by src/build-pages.py from src/updates.json, event
     times by assets/schedule.js. A list filled in here replaces that part
     of the page; an empty list ([]) leaves it alone.
   ===================================================================== */
window.EVADE_HOME = {

  /* ---------- links used all over the page ---------- */
  links: {
    discord: "https://discord.gg/KPJ3TwpQdm",
    store: "/store"
  },

  /* ---------- the server ----------
     address:           what players type in Minecraft.
     showAddress:       true shows a tap-to-copy address under the hero
                        button, with a live player count.
     playerCountApi:    where the live player count comes from. "/api/status"
                        is this site's own Worker, which asks the free
                        mcsrvstat.us API at most once a minute, so visitors'
                        browsers never contact a third party. */
  server: {
    address: "play.evadenetwork.com",
    showAddress: true,
    playerCountApi: "/api/status"
  },

  /* ---------- launch countdown ----------
     null keeps "Coming Soon" in the hero. Set a date and time, e.g.
     "2027-01-09T14:00:00-05:00" (2 PM Eastern), and a countdown
     (days, hours, minutes, seconds) replaces "Coming Soon" until then.
     After that moment the hero says "We're live". */
  launchDate: null,

  /* ---------- trailer ----------
     null shows "Trailer coming soon" on the play button.
     Set a full YouTube (or any) link and the play button opens it. */
  trailerUrl: null,

  /* ---------- news ("The Dispatch.") ----------
     Newest first. The first post is the big featured one and should
     have an image; the next three sit beside it. Example:
     {
       title: "Season 1 starts Saturday",
       date: "2027-01-05",
       tag: "HCF",                        // HCF, KitPvP, Duels or Network
       summary: "Map, kits and the first KOTH times.",
       image: "/assets/art-squad.webp",   // used on the featured post
       link: "https://discord.com/channels/..."  // where "Read more" goes
     }, */
  news: [],

  /* ---------- patch notes ("Patch Notes.") ----------
     Newest first; the five newest are shown. Example:
     {
       version: "HCF 1.70.0",
       date: "2027-01-05",
       mode: "HCF",
       changes: ["Crates moved to the plaza", "KOTH caps take 60 seconds"]
     }, */
  patchNotes: [],

  /* ---------- events ("On the Clock.") ----------
     Soonest first. Past events hide themselves. Example:
     {
       name: "Citadel",
       mode: "HCF",
       start: "2027-01-10T15:00:00-05:00",
       detail: "Capture the Citadel for the treasury."
     }, */
  events: [],

  /* ---------- leaderboards ("The Ladder.") ----------
     Each mode lists its stats (the filter buttons). Each stat holds its
     ranked rows, best first: { name: "PlayerName", value: "1,204" }.
     Empty rows show numbered placeholders and "No rankings yet".
     DRAFT: the stat lists below are suggestions, not approved yet. */
  leaderboards: {
    hcf: {
      label: "HCF",
      stats: [
        { id: "kills",    label: "Kills",       rows: [] },
        { id: "kdr",      label: "K/D",         rows: [] },
        { id: "streak",   label: "Kill streak", rows: [] },
        { id: "playtime", label: "Playtime",    rows: [] }
      ]
    },
    kitpvp: {
      label: "KitPvP",
      stats: [
        { id: "kills",  label: "Kills",       rows: [] },
        { id: "kdr",    label: "K/D",         rows: [] },
        { id: "streak", label: "Best streak", rows: [] },
        { id: "coins",  label: "Coins",       rows: [] }
      ]
    },
    duels: {
      label: "Duels",
      stats: [
        { id: "wins",    label: "Wins",        rows: [] },
        { id: "winrate", label: "Win rate",    rows: [] },
        { id: "streak",  label: "Best streak", rows: [] },
        { id: "matches", label: "Matches",     rows: [] }
      ]
    }
  },

  /* how many numbered rows the ladder shows */
  ladderSize: 10
};
