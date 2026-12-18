from PIL import Image
import glob,os,sys
d=sys.argv[1]; names=[]
for f in sorted(glob.glob(d+'/*@4x.png')):
    k=os.path.basename(f)[:-7]; big=Image.open(f).convert('RGBA'); big=big.crop(big.split()[3].point(lambda a:255 if a>8 else 0).getbbox())
    w,h=big.size; sc=min(122*8/w,122*8/h); big=big.resize((round(w*sc),round(h*sc)),Image.LANCZOS)
    can=Image.new('RGBA',(1024,1024)); can.paste(big,((1024-big.width)//2,(1024-big.height)//2)); im=can.resize((128,128),Image.LANCZOS); im.save(f'{d}/{k}.png'); names.append(k)
def sheet(bg):
    s=Image.new('RGB',(len(names)*150+20,250),bg)
    for i,k in enumerate(names):
        im=Image.open(f'{d}/{k}.png'); s.paste(im,(20+i*150,10),im)
        for sz,y,x in ((48,150,40),(22,210,53)):
            t=im.resize((sz,sz),Image.LANCZOS); s.paste(t,(20+i*150+x,y),t)
    return s
a=sheet((49,51,56)); b=sheet((255,255,255))
c=Image.new('RGB',(a.width,500)); c.paste(a,(0,0)); c.paste(b,(0,250)); c.save(d+'/../logo-sheet.png'); print(names)
