# EvadeAC 3.3.0, tests of the changes

This is not the full list of 3.1.0 again, only the parts the changes could touch. We wrote the cheats ourselves and tuned EvadeAC on them. Few players at a time, one Paper 1.21.11 server. "Bad internet" is a relay that adds 40 ms with 25 ms of jitter, and pauses of up to 350 ms.

## Real 1.8.9 clients (ViaVersion, ViaBackwards, ViaRewind)

Fair play, no alerts: walking a course (slabs, stairs, ice, blue ice, soul sand, honey, water, ladders, doors), circling, sprint jumps, sneaking, sneak tapping, bridging, swimming, blocking with a sword while walking, chores (building, mining, eating, bow) and fights of up to 60 seconds. On good and bad internet.

- In a complete run on bad internet 4,570 moves were made. About 92% could be judged, none of those was off by more than 0.0001 blocks.
- Later runs had three single moves off, far below an alert.
- Longest fair hit measured: 2.85 blocks. The limit is 3.12.
- A fair player hit about 190 times, once a second, on the course, in water, in a closed 1x1x2 box and standing still: no alerts.

Cheats, all on bad internet:

| Cheat | Result |
|---|---|
| speed 1.05, 1.3 | Motion. Speed 1.05 needs more than 12 seconds of the course: a 12 second run gave no alert, a 25 second run did |
| air speed 1.05, strafe | Motion |
| glide, fly, air jump, high jump 1.3, fast fall | Gravity, Motion or Fly |
| timer 1.5 | Timer |
| timer 1.1 | **not caught** in 20 seconds |
| reach 3.3, 3.6 | Reach |
| kill aura, hitbox 0.4 | caught |
| no knockback | Velocity |
| half knockback | Motion, Gravity |

The cheats above were run on near-final builds. The finished jar was run again with: fair walk, fight, sneak tap, pool, circle and chores (quiet), no knockback and half knockback (caught). Fly, speed and reach 3.6 were last run one build earlier; after that only the knockback rule for older clients was added.

## Real 1.21.1 clients, bad internet

Fair play: no alerts. Speed, air speed 1.05, glide, fly and reach 3.6 caught.

## Real 1.21.11 clients

Most of the list was run on a near-final build: the cheats were caught as before. The finished jar was run again with fair walk, fight, knockback and mob fight, no knockback and keep sprint: fair play quiet, both cheats caught.

What went wrong on the way, and what is left:

- Fair fights with mobs gave Keep Sprint and Velocity alerts. Both were older mistakes in EvadeAC and are fixed (see the changelog). The mob fights were then run three times without an alert.
- "FAIR chores" once gave two Motion alerts, in the first full run. It never came back in later runs and **we did not find the cause**.
- "FAIR chores" can give one Inventory Move alert. The test player walks with a chest open there, which the real game doesn't allow. 3.2.0 does the same.
- "FAIR new chest then hit" is not counted: its test player hits a mob it does not look at, and EvadeAC notices that, rightly.

## Cost

Predicting one 1.8 player took about 0.12 ms per tick, measured with a few players on a server that had just started.

## Not tested

1.7 and 1.9 to 1.20.6 movement (still the older, looser checks), Lunar, Badlion and Feather, Folia, and Bedrock players.
