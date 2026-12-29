# Tests of 3.3.0

- `old.py`: the tests with two real older clients (Minecraft 1.8.9, and 1.21.1) that join through ViaVersion, ViaBackwards and ViaRewind. The course is built at height 64, because a 1.8 client knows no blocks below 0.
- `kbstress.py`: a fair 1.8 player who is hit once a second, everywhere on the course.
- `RESULTS.md`: what came out.
- The 1.21.11 tests are the ones in `../realclient-3.2.0/` (`scen.py`, `run.py`).

The 1.8.9 test player is the original game with a small driver that presses the normal keys and moves the mouse in steps. The driver, its cheats and the game are not published. The scripts expect their files under `/tmp` and are a record of what was run, not a product.
