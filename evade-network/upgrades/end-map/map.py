import sys, os, struct, zlib, io, collections
import nbtlib, numpy as np
from PIL import Image
root=sys.argv[1]; reg=os.path.join(root,'DIM1','region')
X0,X1,Z0,Z1=-130,250,-130,160
W=X1-X0; H=Z1-Z0
top=np.zeros((H,W),np.int32); topy=np.full((H,W),-1,np.int32)
tes=[]
def chunks_of(path):
    data=open(path,'rb').read()
    for i in range(1024):
        off=struct.unpack('>I',data[i*4:i*4+4])[0]; sec=off>>8
        if sec==0: continue
        ln=struct.unpack('>I',data[sec*4096:sec*4096+4])[0]
        yield nbtlib.File.parse(io.BytesIO(zlib.decompress(data[sec*4096+5:sec*4096+4+ln])))
vol={}
for fn in sorted(os.listdir(reg)):
    for c in chunks_of(os.path.join(reg,fn)):
        lv=c['Level']; cx,cz=int(lv['xPos']),int(lv['zPos'])
        for te in lv.get('TileEntities',[]):
            d={'id':str(te['id']),'x':int(te['x']),'y':int(te['y']),'z':int(te['z'])}
            if 'EntityId' in te: d['mob']=str(te['EntityId'])
            if 'SpawnData' in te and 'id' in te['SpawnData']: d['mob']=str(te['SpawnData']['id'])
            if 'Levels' in te: d['levels']=int(te['Levels']); d['p']=int(te.get('Primary',0))
            tes.append(d)
        for s in lv.get('Sections',[]):
            Y=int(s['Y']); b=np.frombuffer(bytes(s['Blocks'].astype('uint8')),np.uint8).astype(np.int32)
            arr=b.reshape(16,16,16)
            for y in range(16):
                layer=arr[y]
                m=layer!=0
                if not m.any(): continue
                for z,x in np.argwhere(m):
                    gx=cx*16+x-X0; gz=cz*16+z-Z0
                    if 0<=gx<W and 0<=gz<H and Y*16+y>topy[gz,gx]:
                        topy[gz,gx]=Y*16+y; top[gz,gx]=layer[z,x]
np.save('/tmp/endw/top.npy',top); np.save('/tmp/endw/topy.npy',topy)
import json; json.dump(tes,open('/tmp/endw/tes.json','w'))
print(collections.Counter(top[top>0].tolist()).most_common(30))
print('y range of 17:', topy[top==17].min(), topy[top==17].max())
