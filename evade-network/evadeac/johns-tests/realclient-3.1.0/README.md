# Tests of 3.1.0

- `scen.py`, `run.py`, `soak.sh`, `final.py`: the same real client tests as in `../realclient-3.0.0/`, with the new checks added. `RESULTS.md` has every test.
- `load/load.js` and `load/perf2.sh`: 60 light players that walk and hit each other, with and without EvadeAC on the same server.
- `load/crash.sh`: kills the server in the middle of alerts and starts it again on the same files.
- `load/rel.sh`: without packetevents, with every settings file broken, and an upgrade from 3.0.0.

The mod with the cheats and the script with the broken packets are not published. The scripts expect their files under `/tmp` and are a record of what was run, not a product.
