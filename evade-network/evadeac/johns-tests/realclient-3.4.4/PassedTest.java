package com.evaderaid.guard;
import org.bukkit.util.BoundingBox; import java.util.*;
class PT{
 static boolean old(ArrayDeque<double[]> trail,double w,double h,BoundingBox area,long since){double[] prev=null;
  for(double[] at:trail){double[] a=prev==null?at:prev;prev=at;if(at[0]<since)continue;
   if(new BoundingBox(Math.min(a[1],at[1])-w,Math.min(a[2],at[2])-0.1,Math.min(a[3],at[3])-w,Math.max(a[1],at[1])+w,Math.max(a[2],at[2])+h,Math.max(a[3],at[3])+w).overlaps(area))return true;}
  return false;}
 public static void main(String[] x){Random r=new Random(5);int hit=0,bad=0,n=400000;
  for(int i=0;i<n;i++){var t=new ArrayDeque<double[]>();double a=r.nextGaussian()*3,b=64+r.nextGaussian(),c=r.nextGaussian()*3;int k=r.nextInt(5)==0?1+r.nextInt(2):60;
   for(int j=0;j<k;j++)t.add(new double[]{j*50,a+=r.nextGaussian()*.2,b+=r.nextGaussian()*.1,c+=r.nextGaussian()*.2});
   var ar=new BoundingBox(-.65,63.65,-.65,.65,66.15,.65);long s=r.nextInt(3300);boolean o=old(t,.4,1.9,ar,s),q=Motion.passed(t,.4,1.9,ar,s);if(o)hit++;if(o!=q)bad++;}
  System.out.println(n+" cases, "+hit+" touching, "+bad+" different");
  var t=new ArrayDeque<double[]>();for(int j=0;j<60;j++)t.add(new double[]{j*50,3+j*.01,64,3});var ar=new BoundingBox(-.65,63.65,-.65,.65,66.15,.65);
  for(int z=0;z<4;z++){long q=System.nanoTime();int c=0;for(int i=0;i<2000000;i++)if(old(t,.4,1.9,ar,2600))c++;long m=System.nanoTime();for(int i=0;i<2000000;i++)if(Motion.passed(t,.4,1.9,ar,2600))c++;long e=System.nanoTime();System.out.println("ns per look: old "+(m-q)/2000000+" new "+(e-m)/2000000+" "+c);}
 }}
