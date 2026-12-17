/*
  Evade Network store catalogue: the ONE file that drives the store page.

  Opening the store is a data change here:
    1. Replace every "???" with the real name, tag or color.
    2. Set "price" (whole cents, e.g. 499 = $4.99) and "status": "on_sale" on each item.
    3. Set "draft": false once John has confirmed the entry.
    4. Set store.status to "open" and connect a provider in assets/checkout.js.

  Rules the page enforces:
    - An item is only buyable when status is "on_sale" AND price is a whole number of cents.
      Anything else shows as "Preview" and has no Add to cart button. Prices are never shown before that.
    - "draft": true entries are placeholders waiting on John. The page shows a small "Draft" chip on them.
    - Nothing here may give stats, kits, keys, lives, gear or any combat advantage (brand promise).

  Item types (they pick the live preview the visitor sees):
    rank         chat line with the visitor's name in the rank color + tag
    chatcolor    chat line in each color of the pack
    tag          chat line with the tag in front of the name
    joinmsg      "joined" message in chat
    factioncolor HCF chat line with the faction name in that color
    deathmsg     death message in chat
    broadcast    KitPvP kill streak broadcast in chat
    duelmsg      duel request message in chat
    killeffect   needs footage (preview.media), shows "footage on the way" until it is set
    trail        needs footage (preview.media), same as above
    giftcard     gift card render with the recipient's name

  Colors use the Minecraft chat palette (&a green 55FF55, &b aqua 55FFFF, &c red FF5555,
  &d pink FF55FF, &e yellow FFFF55, &6 gold FFAA00, &9 blue 5555FF, &f white FFFFFF).
*/
window.EVADE_CATALOG = {
  "version": 1,
  "currency": "USD",
  "store": {
    "status": "preview",
    "discord": "https://discord.gg/KPJ3TwpQdm",
    "ip": "play.evadenetwork.com"
  },
  "categories": [
    {
      "id": "ranks", "name": "Ranks", "kicker": "Lifetime", "art": "/assets/art-ranks.webp", "wide": true,
      "blurb": "Name colors, a chat tag and a Discord role. Buy it once, keep it forever.",
      "cta": "Preview ranks"
    },
    {
      "id": "hcf", "name": "HCF", "kicker": "Fair perks", "art": "/assets/map-hcf.webp",
      "blurb": "Perks for your faction. None of them help you win a fight.",
      "cta": "Preview HCF perks"
    },
    {
      "id": "kitpvp", "name": "KitPvP", "kicker": "Fair perks", "art": "/assets/map-kitpvp.webp",
      "blurb": "Same kits and stats for everyone. Perks that only make it nicer to play.",
      "cta": "Preview KitPvP perks"
    },
    {
      "id": "cosmetics", "name": "Cosmetics", "kicker": "Look the part", "art": "/assets/art-cosmetics.webp", "artFit": "object",
      "blurb": "Chat colors, tags, join messages, kill effects and trails.",
      "cta": "Preview cosmetics"
    },
    {
      "id": "gifts", "name": "Gift Cards", "kicker": "For a friend", "art": "/assets/art-gifts.webp", "artFit": "object",
      "blurb": "Send store credit to any Minecraft name. They choose what to spend it on.",
      "cta": "Preview gift cards"
    }
  ],
  "items": [
    {
      "id": "rank-1", "cat": "ranks", "type": "rank", "tier": 1, "name": "???", "draft": true,
      "status": "preview", "price": null, "lifetime": true, "giftable": true,
      "perks": ["Name color in chat and the tab list", "Chat tag in front of your name", "Discord role"],
      "preview": { "color": "#55FF55", "tag": "???", "tagColor": "#55FF55" }
    },
    {
      "id": "rank-2", "cat": "ranks", "type": "rank", "tier": 2, "name": "???", "draft": true,
      "status": "preview", "price": null, "lifetime": true, "giftable": true,
      "perks": ["Everything in tier 1", "Custom join message", "Pick 1 chat color"],
      "preview": { "color": "#55FFFF", "tag": "???", "tagColor": "#55FFFF" }
    },
    {
      "id": "rank-3", "cat": "ranks", "type": "rank", "tier": 3, "name": "???", "draft": true,
      "status": "preview", "price": null, "lifetime": true, "giftable": true,
      "perks": ["Everything in tier 2", "Bold chat tag", "Any chat color"],
      "preview": { "color": "#FFAA00", "tag": "???", "tagColor": "#FFAA00", "bold": true }
    },
    {
      "id": "hcf-faction-color", "cat": "hcf", "type": "factioncolor", "name": "Faction color", "draft": true,
      "status": "preview", "price": null, "lifetime": true, "giftable": true,
      "perks": ["Your faction's name shows in your color in chat and on /f show", "Change it any time", "Kept through every map reset"],
      "preview": { "faction": "Evade", "colors": ["#FF5555", "#FFAA00", "#55FFFF", "#FF55FF"] }
    },
    {
      "id": "hcf-death-message", "cat": "hcf", "type": "deathmsg", "name": "Death message style", "draft": true,
      "status": "preview", "price": null, "lifetime": true, "giftable": true,
      "perks": ["A styled message when you take someone out", "Text only, no extra loot or effects"],
      "preview": { "color": "#FF5555", "text": "{victim} was sent home by {name}" }
    },
    {
      "id": "kitpvp-streak-broadcast", "cat": "kitpvp", "type": "broadcast", "name": "Kill streak broadcast", "draft": true,
      "status": "preview", "price": null, "lifetime": true, "giftable": true,
      "perks": ["Your kill streaks announced in your style", "Same streak rewards as everyone else"],
      "preview": { "color": "#FFAA00", "text": "{name} is on a 10 kill streak!" }
    },
    {
      "id": "kitpvp-duel-message", "cat": "kitpvp", "type": "duelmsg", "name": "Duel request message", "draft": true,
      "status": "preview", "price": null, "lifetime": true, "giftable": true,
      "perks": ["A custom line on the duel requests you send", "Duels, kits and arenas stay the same for everyone"],
      "preview": { "color": "#55FFFF", "text": "{name} wants a 1v1. Bring your best." }
    },
    {
      "id": "cos-chat-colors", "cat": "cosmetics", "type": "chatcolor", "name": "???", "draft": true,
      "status": "preview", "price": null, "lifetime": true, "giftable": true,
      "perks": ["Pick the color your messages show in", "Switch any time with /chatcolor"],
      "preview": { "colors": ["#FF5555", "#FFAA00", "#FFFF55", "#55FF55", "#55FFFF", "#FF55FF"] }
    },
    {
      "id": "cos-tag", "cat": "cosmetics", "type": "tag", "name": "???", "draft": true,
      "status": "preview", "price": null, "lifetime": true, "giftable": true,
      "perks": ["A tag in front of your name in chat", "Turn it on or off with /tags"],
      "preview": { "tag": "???", "tagColor": "#FF55FF" }
    },
    {
      "id": "cos-join-message", "cat": "cosmetics", "type": "joinmsg", "name": "???", "draft": true,
      "status": "preview", "price": null, "lifetime": true, "giftable": true,
      "perks": ["Your own message when you join a server", "Shown in the Hub, HCF and KitPvP"],
      "preview": { "color": "#FFFF55", "text": "{name} has entered the arena." }
    },
    {
      "id": "cos-kill-effect", "cat": "cosmetics", "type": "killeffect", "name": "???", "draft": true,
      "status": "preview", "price": null, "lifetime": true, "giftable": true,
      "perks": ["A visual effect where your opponent falls", "Looks only, no damage, loot or speed"],
      "preview": { "media": null }
    },
    {
      "id": "cos-trail", "cat": "cosmetics", "type": "trail", "name": "???", "draft": true,
      "status": "preview", "price": null, "lifetime": true, "giftable": true,
      "perks": ["Particles that follow you around spawn", "Hidden in combat so nobody is distracted"],
      "preview": { "media": null }
    },
    {
      "id": "gift-card", "cat": "gifts", "type": "giftcard", "name": "Evade gift card", "draft": true,
      "status": "preview", "price": null, "lifetime": false, "giftable": true, "needsRecipient": true,
      "perks": ["Store credit sent to the Minecraft name you choose", "They pick what to spend it on", "Amounts: ???"],
      "preview": {}
    }
  ]
};
