import sys, os, struct, zlib, io, numpy as np, nbtlib
sys.path.insert(0,'/mnt/project-files/evade-spawn-decor/tools')
import schemlib
root, out = sys.argv[1], sys.argv[2]
X0,X1,Z0,Z1,Y0,Y1 = [int(v) for v in sys.argv[3:9]]
W,L,H = X1-X0+1, Z1-Z0+1, Y1-Y0+1
idx=np.zeros((H,L,W),np.int32); pal=['minecraft:air']; pmap={'minecraft:air':0}
bes=[]
def state(p):
    n=str(p['Name'])
    if 'Properties' in p: n+='['+','.join(f'{k}={v}' for k,v in sorted(p['Properties'].items()))+']'
    if n not in pmap: pmap[n]=len(pal); pal.append(n)
    return pmap[n]
reg=os.path.join(root,'DIM1','region')
for fn in os.listdir(reg):
    data=open(os.path.join(reg,fn),'rb').read()
    for i in range(1024):
        off=struct.unpack('>I',data[i*4:i*4+4])[0]; sec=off>>8
        if not sec: continue
        ln=struct.unpack('>I',data[sec*4096:sec*4096+4])[0]
        c=nbtlib.File.parse(io.BytesIO(zlib.decompress(data[sec*4096+5:sec*4096+4+ln])))
        cx,cz=int(c['xPos']),int(c['zPos'])
        if cx*16+15<X0 or cx*16>X1 or cz*16+15<Z0 or cz*16>Z1: continue
        for be in c.get('block_entities',[]):
            x,y,z=int(be['x']),int(be['y']),int(be['z'])
            if X0<=x<=X1 and Y0<=y<=Y1 and Z0<=z<=Z1:
                b=dict(be); b['Pos']=nbtlib.IntArray([x-X0,y-Y0,z-Z0]); b['Id']=b.pop('id'); [b.pop(k) for k in ('x','y','z','keepPacked') if k in b]
                bes.append(nbtlib.Compound(b))
        for s in c['sections']:
            Y=int(s['Y']); bs=s.get('block_states')
            if bs is None: continue
            p=[state(q) for q in bs['palette']]
            if 'data' not in bs:
                a=np.full(4096,p[0],np.int32)
            else:
                bits=max(4,(len(p)-1).bit_length()); per=64//bits
                longs=np.asarray(bs['data'],dtype=np.int64).view(np.uint64)
                a=np.empty(4096,np.int32); k=0
                mask=np.uint64((1<<bits)-1)
                vals=[]
                for j in range(per):
                    vals.append((longs>>np.uint64(j*bits))&mask)
                v=np.stack(vals,1).reshape(-1)[:4096].astype(np.int64)
                a=np.asarray(p,np.int32)[v]
            a=a.reshape(16,16,16)
            for yy in range(16):
                gy=Y*16+yy
                if not (Y0<=gy<=Y1): continue
                for zz in range(16):
                    gz=cz*16+zz
                    if not (Z0<=gz<=Z1): continue
                    xs=np.arange(16)+cx*16
                    m=(xs>=X0)&(xs<=X1)
                    idx[gy-Y0,gz-Z0,xs[m]-X0]=a[yy,zz,m]
schemlib.save(out, idx, pal, bes=bes, offset=(X0,Y0,Z0))
print('saved',idx.shape,len(pal),'states',len(bes),'block entities')
