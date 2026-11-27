package com.qeder.mangapro;
final class ComponentCleaner {
 static int gray(int p){return (((p>>>16)&255)+((p>>>8)&255)+(p&255))/3;}
 static boolean neutral(int p){int r=(p>>>16)&255,g=(p>>>8)&255,b=p&255;return (p>>>24)==255&&Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))<=22;}
 static boolean[] select(int[] p,int w,int h,boolean[] core,boolean[] allowed,boolean[] blocked,int letter){
  int n=p.length;if(w<5||h<5||(long)w*h!=n||core.length!=n||allowed.length!=n||blocked.length!=n)return null;
  letter=Math.max(8,Math.min(100,letter));boolean[] seen=new boolean[n],mask=new boolean[n];int[] q=new int[n];int removed=0,protectedInk=0,coreInk=0;
  for(int i=0;i<n;i++)if(core[i]&&gray(p[i])<225)coreInk++;
  for(int i=0;i<n;i++){
   if(!core[i]||seen[i]||gray(p[i])>=225)continue;
   int head=0,tail=1,hit=0,bright=0,neighbors=0,minX=w,minY=h,maxX=0,maxY=0;boolean edge=false,ok=true;q[0]=i;seen[i]=true;
   while(head<tail){int k=q[head++],x=k%w,y=k/w;minX=Math.min(minX,x);maxX=Math.max(maxX,x);minY=Math.min(minY,y);maxY=Math.max(maxY,y);
    if(core[k])hit++;if(!neutral(p[k])||!allowed[k]||blocked[k])ok=false;if(x==0||y==0||x==w-1||y==h-1)edge=true;
    for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){if(dx==0&&dy==0)continue;int xx=x+dx,yy=y+dy;if(xx<0||yy<0||xx>=w||yy>=h)continue;int j=yy*w+xx;
     if(gray(p[j])>=225){neighbors++;if(neutral(p[j])&&gray(p[j])>=240)bright++;}else if(!seen[j]){seen[j]=true;q[tail++]=j;}
    }
   }
   int cw=maxX-minX+1,ch=maxY-minY+1;
   boolean border=(edge||cw>letter*5||ch>letter*2.5||tail>letter*letter*5)&&hit<tail*.25;
   if(border){protectedInk+=hit;continue;}
   if(!ok||edge||cw>letter*5||ch>letter*2.5||tail>letter*letter*5||hit<tail*.35||neighbors==0||bright<neighbors*.45)return null;
   for(int j=0;j<tail;j++)mask[q[j]]=true;removed+=hit;
  }
  if(removed<2||protectedInk>coreInk*.25||removed+protectedInk!=coreInk)return null;
  boolean[] base=mask.clone();for(int k=0;k<n;k++)if(base[k]){int x=k%w,y=k/w;for(int dy=-1;dy<=1;dy++)for(int dx=-1;dx<=1;dx++){int xx=x+dx,yy=y+dy;if(xx<1||yy<1||xx>=w-1||yy>=h-1)continue;int j=yy*w+xx;if(allowed[j]&&!blocked[j]&&neutral(p[j])&&gray(p[j])>=225&&gray(p[j])<250)mask[j]=true;}}
  return mask;
 }
}
