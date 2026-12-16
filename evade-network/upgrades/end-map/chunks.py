import os,struct,sys
reg=sys.argv[1]; have=set()
for fn in os.listdir(reg):
    _,rx,rz,_=fn.split('.'); rx,rz=int(rx),int(rz)
    d=open(os.path.join(reg,fn),'rb').read(4096)
    for i in range(1024):
        if struct.unpack('>I',d[i*4:i*4+4])[0]: have.add((rx*32+i%32, rz*32+i//32))
print(len(have))
for r in (8,12,16,25):
    miss=[(x,z) for x in range(-r,r+1) for z in range(-r,r+1) if (x,z) not in have]
    print('radius chunks',r,'missing',len(miss), miss[:10])
xs=[c[0] for c in have]; zs=[c[1] for c in have]; print(min(xs),max(xs),min(zs),max(zs))
