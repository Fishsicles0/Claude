# The store's 3D pictures

Own models, built from the pixel pictures in `../store/icons.py` and from `models.py` (pets, rank emblems). Nothing is copied from the game.

1. `uv venv --python 3.13 bv && uv pip install --python bv/bin/python bpy pillow numpy`
2. `bv/bin/python items.py ITEMS [name ...]` (one still per item), `models.py STILLS 512 1`, `models.py PETS 320 32 fox cat wolf rabbit allay bee`, `models.py RANKS 336 60 rank-1 rank-2 rank-3`, `player.py PLAYER.png`
3. `pack.py ITEMS STILLS PETS RANKS PLAYER.png MOVING_OUT`, then `upload.sh MOVING_OUT` before the deploy.

A new item: add its pixel picture at the END of `icons.py`, render it, pack again and give the sheet a new name (`items-6.webp`, also in `store.css`): files in storage are cached for a year.
