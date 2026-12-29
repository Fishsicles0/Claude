# Real client tests, 3.0.0

`scen.py` is the list of tests, `run.py` plays it against a server, `mkcard.py` turns the results into a table, `lag.js` is a bad-internet proxy, and `soak.sh` runs fair players only through it.

The players are real Minecraft 1.21.11 clients (Fabric), driven by a small test mod that presses the normal keys and moves the mouse in whole mouse steps. The cheats are re-created in that mod. Its source is not published here, because it contains working cheats. Ask if you want to check a result.

The scripts expect their files under `/tmp` and are a record of what was run, not a product.

`RESULTS.md` has every test with what each anti-cheat said. `final.py` and `results.py` made it from the raw results.
