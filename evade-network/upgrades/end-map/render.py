import numpy as np
from PIL import Image
top=np.load('/tmp/endw/top.npy'); topy=np.load('/tmp/endw/topy.npy')
pal={17:(200,190,140),95:(120,60,160),98:(120,120,120),160:(140,70,180),161:(60,110,40),1:(130,130,130),159:(150,90,70),44:(170,170,170),3:(120,85,60),88:(85,65,50),43:(160,160,160),106:(40,120,30),7:(40,40,40),109:(110,110,110),4:(100,100,100),18:(50,140,50),101:(70,70,70),155:(235,230,225),52:(30,50,70),171:(200,60,60),77:(150,150,150),139:(110,110,110),51:(255,120,0),2:(90,160,60),48:(90,110,90),35:(230,230,230),9:(40,80,220),31:(60,150,60),38:(220,30,30)}
img=np.zeros(top.shape+(3,),np.uint8)
for k,c in pal.items(): img[top==k]=c
m=(top>0)&~np.isin(top,list(pal)); img[m]=(255,0,255)
shade=np.clip((topy-20)/80,0,1)[...,None]*0.6+0.4
img=(img*np.where(top[...,None]>0,shade,1)).astype(np.uint8)
im=Image.fromarray(img).resize((top.shape[1]*3,top.shape[0]*3),Image.NEAREST)
from PIL import ImageDraw
d=ImageDraw.Draw(im)
X0,Z0=-130,-130
for x in range(-100,260,50):
    d.line([((x-X0)*3,0),((x-X0)*3,im.height)],fill=(255,255,0),width=1); d.text(((x-X0)*3+2,2),str(x),fill=(255,255,0))
for z in range(-100,170,50):
    d.line([(0,(z-Z0)*3),(im.width,(z-Z0)*3)],fill=(0,255,255),width=1); d.text((2,(z-Z0)*3+2),str(z),fill=(0,255,255))
im.save('/tmp/endw/top.png')
