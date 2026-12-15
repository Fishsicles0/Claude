"""Read/write Sponge .schem (v2 and v3) as numpy arrays. Index order: arr[y, z, x]."""
import gzip, numpy as np, nbtlib
from nbtlib import Compound, Int, Short, ByteArray, List, String, IntArray


def _varints(data, n):
    out = np.empty(n, dtype=np.int32)
    i = v = sh = k = 0
    b = bytes(np.asarray(data, dtype=np.int8).view(np.uint8))
    for byte in b:
        v |= (byte & 0x7F) << sh
        if byte & 0x80:
            sh += 7
            continue
        out[k] = v; k += 1; v = sh = 0
        if k == n:
            break
    return out


def load(path):
    f = nbtlib.load(path)
    root = f
    if 'Schematic' in root:
        root = root['Schematic']
    W, H, L = int(root['Width']), int(root['Height']), int(root['Length'])
    if 'Materials' in root:  # MCEdit / WorldEdit legacy .schematic (numeric ids)
        import json, os
        leg = json.load(open(os.path.join(os.path.dirname(__file__), 'legacy.json')))['blocks']
        ids = np.asarray(root['Blocks'], dtype=np.int8).view(np.uint8).astype(np.int32)
        if 'AddBlocks' in root:
            raise ValueError('AddBlocks not supported')
        dat = np.asarray(root['Data'], dtype=np.int8).view(np.uint8).astype(np.int32) & 15
        key = ids * 16 + dat
        uk, inv = np.unique(key, return_inverse=True)
        names = []
        for k in uk.tolist():
            names.append(leg.get(f'{k >> 4}:{k & 15}') or leg.get(f'{k >> 4}:0') or 'minecraft:stone')
        we = [int(root.get('WEOffsetX', 0)), int(root.get('WEOffsetY', 0)), int(root.get('WEOffsetZ', 0))]
        return dict(W=W, H=H, L=L, idx=inv.reshape(H, L, W).astype(np.int32), pal=names, offset=[int(root.get('WEOriginX', 0)), int(root.get('WEOriginY', 0)), int(root.get('WEOriginZ', 0))],
                    weoffset=we, bes=list(root.get('TileEntities', [])), version=1)
    if 'Blocks' in root:  # v3
        blk = root['Blocks']
        pal, data, bes = blk['Palette'], blk['Data'], blk.get('BlockEntities', [])
    else:
        pal, data, bes = root['Palette'], root['BlockData'], root.get('BlockEntities', [])
    names = [None] * len(pal)
    for k, v in pal.items():
        names[int(v)] = str(k)
    idx = _varints(data, W * H * L).reshape(H, L, W)
    off = [int(v) for v in root.get('Offset', [0, 0, 0])]
    meta = root.get('Metadata', {})
    we = [int(meta.get('WEOffsetX', 0)), int(meta.get('WEOffsetY', 0)), int(meta.get('WEOffsetZ', 0))] if meta else [0, 0, 0]
    return dict(W=W, H=H, L=L, idx=idx, pal=names, offset=off, weoffset=we, bes=list(bes),
                version=2 if 'BlockData' in root else 3)


def _enc(arr):
    out = bytearray()
    for v in arr.ravel().tolist():
        while v & ~0x7F:
            out.append((v & 0x7F) | 0x80); v >>= 7
        out.append(v)
    return ByteArray(np.frombuffer(bytes(out), dtype=np.int8))


def save(path, idx, pal, weoffset=(0, 0, 0), bes=(), offset=(0, 0, 0)):
    """Write a v2 schem. idx[y,z,x] into pal (list of state strings). pal entries None are written as structure_void."""
    H, L, W = idx.shape
    pal = [p if p else 'minecraft:structure_void' for p in pal]
    used = sorted(set(np.unique(idx).tolist()))
    remap = np.zeros(len(pal), dtype=np.int32)
    newpal = {}
    for u in used:
        if pal[u] not in newpal:
            newpal[pal[u]] = Int(len(newpal))
        remap[u] = int(newpal[pal[u]])
    root = Compound({
        'Version': Int(2), 'DataVersion': Int(4671), 'Width': Short(W), 'Height': Short(H), 'Length': Short(L),
        'Offset': IntArray(list(offset)), 'PaletteMax': Int(len(newpal)), 'Palette': Compound(newpal),
        'BlockData': _enc(remap[idx]),
        'Metadata': Compound({'WEOffsetX': Int(weoffset[0]), 'WEOffsetY': Int(weoffset[1]), 'WEOffsetZ': Int(weoffset[2])}),
        'BlockEntities': List[Compound](list(bes)),
    })
    nbtlib.File({'Schematic': root}, gzipped=True).save(path) if False else nbtlib.File(root, root_name='Schematic', gzipped=True).save(path)


def name(state):
    return state.split('[')[0].replace('minecraft:', '') if state else 'air'
