# share of made-up hand movements (out, stop, back; each turn takes T ms) that Rules.sharp() would count
import random,math
def ang(a,b):
    y=abs(a[0]-b[0])%360; y=min(y,360-y); return math.hypot(y,a[1]-b[1])
def sharp(l,calmk,holdk):
    for back in (2,3):
        a=4-back; out=ang(l[a],l[a+1]); inn=ang(l[3],l[4])
        if out<20 or inn<20: continue
        c=out*calmk
        if ang(l[a-1],l[a])>c or ang(l[4],l[5])>c: continue
        if a>1 and ang(l[a-2],l[a-1])>c: continue
        if back==3 and ang(l[2],l[3])>out*holdk: continue
        if ang(l[a],l[4])>out*.4: continue
        return True
    return False
mj=lambda t:0 if t<=0 else 1 if t>=1 else 10*t**3-15*t**4+6*t**5
random.seed(1)
for FPS in ([20,30],[60,144,240]):
 for ck,hk in ((.12,.3),):
   print(FPS,'calm',ck,'hold',hk)
   for T in (60,80,100,120,140,170,200):
     for hold in (0,50,100):
       n=0;N=4000
       for _ in range(N):
         A=random.uniform(25,120); fps=random.choice(FPS); ph=random.uniform(0,50); fp=random.uniform(0,1000/fps); drift=random.gauss(0,40)
         def look(t):
             t=math.floor((t+fp)*fps/1000)*1000/fps
             return (A*(mj((t-300)/T)-mj((t-300-T-hold)/T))+drift*t/1000,0)
         L=[look(ph+50*i) for i in range(30)]
         n+=any(sharp(L[i:i+6],ck,hk) for i in range(24))
       if n: print('  flick',T,'ms hold',hold,':',round(100*n/N,1),'%')
 