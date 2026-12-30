# Tests of 3.4.3

- `pingrounds.py`: two players hold back every ping answer by 600 ms and are never teleported; prints after how many seconds each alert came.
- `diekeys.py`: two players die while a movement key is down, let go of it and come back.
- `inblock.py`: stone, sand and glass placed into two walking players.
- `RESULTS.md`: what came out. `both.py`, `lag.js` and `lag2.js` are in `../realclient-3.4.0/`, `worlds.py` in `../realclient-3.4.2/`, the 1.21.11 list in `../realclient-3.2.0/`.

The test players are the original games with a small driver that presses the normal keys. The driver, its cheats and the games are not published. The scripts expect their files under `/tmp` and are a record of what was run, not a product.
