import sys, os, struct, zlib, io, collections, json
import nbtlib
root=sys.argv[1]
reg=os.path.join(root,'DIM1','region')
counts=collections.Counter(); bycol={}
tes=[]; ents=[]
chunks=0
def chunks_of(path):
    with open(path,'rb') as f: data=f.read()
    for i in range(1024):
        off=struct.unpack('>I',data[i*4:i*4+4])[0]
        sec=off>>8; n=off&0xff
        if sec==0: continue
        ln=struct.unpack('>I',data[sec*4096:sec*4096+4])[0]
        comp=data[sec*4096+4]
        raw=data[sec*4096+5:sec*4096+4+ln]
        raw=zlib.decompress(raw) if comp==2 else __import__('gzip').decompress(raw)
        yield nbtlib.File.parse(io.BytesIO(raw))
out={}
for fn in sorted(os.listdir(reg)):
    for c in chunks_of(os.path.join(reg,fn)):
        lv=c['Level'] if 'Level' in c else c['']['Level']
        chunks+=1
        cx,cz=int(lv['xPos']),int(lv['zPos'])
        for te in lv.get('TileEntities',[]):
            tes.append({k:(str(v) if not isinstance(v,(int,)) else int(v)) for k,v in te.items() if k in('id','x','y','z','Text1','Text2','Text3','Text4','CustomName','Command')})
        for e in lv.get('Entities',[]):
            ents.append((str(e.get('id')), [float(p) for p in e['Pos']], str(e.get('CustomName',''))))
        for s in lv.get('Sections',[]):
            Y=int(s['Y']); B=bytes(int(b)&255 for b in s['Blocks']) if False else bytes(s['Blocks'].astype('uint8'))
            import numpy as np
            b=np.frombuffer(B,dtype=np.uint8).astype(np.int32)
            if 'Add' in s:
                a=np.frombuffer(bytes(s['Add'].astype('uint8')),dtype=np.uint8)
                add=np.empty(4096,dtype=np.int32); add[0::2]=a&15; add[1::2]=a>>4; b+=add<<8
            ids,cnt=np.unique(b,return_counts=True)
            for i,n in zip(ids,cnt): counts[int(i)]+=int(n)
            arr=b.reshape(16,16,16) # y,z,x
            nz=np.argwhere((arr!=0)&(arr!=121))
            if len(nz):
                for y,z,x in nz:
                    key=(cx*16+x, cz*16+z)
                    yy=Y*16+y
                    bycol[key]=max(bycol.get(key,-1),yy)
print('chunks',chunks)
print('blocks',sorted(counts.items(),key=lambda t:-t[1])[:60])
xs=[k[0] for k in bycol]; zs=[k[1] for k in bycol]
print('non-air non-endstone cols',len(bycol),'x',min(xs),max(xs),'z',min(zs),max(zs))
print('tile entities',len(tes))
for t in tes:
    if 'Sign' in t.get('id','') or t.get('Command') or t.get('CustomName'): print(t)
print('te ids',collections.Counter(t['id'] for t in tes))
print('entities',collections.Counter(e[0] for e in ents))
for e in ents:
    if e[2] or e[0] in('EnderCrystal','ArmorStand','ItemFrame','Painting'): print(e)
json.dump({f'{k[0]},{k[1]}':v for k,v in bycol.items()},open('/tmp/endw/cols.json','w'))
