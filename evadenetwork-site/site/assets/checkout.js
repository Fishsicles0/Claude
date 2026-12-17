/*
  Checkout integration point. This is the ONLY place a payment provider plugs in.

  The store calls EvadeCheckout.start(order) when the buyer presses Checkout. "order" looks like:
    {
      buyer: "MinecraftName",                 // checked: 3-16 letters, numbers or _
      currency: "USD",
      lines: [ { id: "rank-1", qty: 1, giftTo: null }, { id: "gift-card", qty: 1, giftTo: "FriendName" } ],
      clientTotal: 1499                       // cents, for display only
    }
  Never trust clientTotal or prices from the browser: the server must rebuild the total from its own
  copy of the catalogue (the Worker already packs one) before it creates a payment.

  To connect a provider, replace "connected" and "start" below, e.g.
    Stripe:  POST the order to /api/store/checkout, get a Checkout Session URL back, location.href = url.
    Tebex:   map each line id to a Tebex package id, create a basket via the Headless API, redirect to it.
  start() must return a Promise. Resolve { redirected: true } after sending the buyer away, or
  reject with an Error whose message is shown in the cart.
*/
window.EvadeCheckout = {
  connected: false,
  provider: null,
  start(order) {
    return Promise.reject(new Error('Checkout is not connected yet. Nothing has been charged.'));
  }
};
