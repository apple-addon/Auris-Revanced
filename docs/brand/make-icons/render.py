import sys, re, json, os
import numpy as np
from PIL import Image, ImageDraw, ImageChops
R="/root/Auris Revanced/app/src/main/res"; P=json.load(open("paths.json")); col=np.load("col.npy"); b=np.load("box8.npy").astype(float)
def polys(d,k):
    out=[]
    for sub in re.findall(r"M[^MZ]*Z",d):
        pts=[];cur=None
        for c,a in re.findall(r"([MLC])([^MLCZ]*)",sub):
            n=[float(v) for v in re.findall(r"-?\d+\.?\d*",a)]
            if c in"ML": cur=(n[0],n[1]); pts.append(cur)
            else:
                p0,p1,p2,p3=cur,(n[0],n[1]),(n[2],n[3]),(n[4],n[5])
                for i in range(1,25): t=i/24; u=1-t; pts.append(tuple(u*u*u*p0[j]+3*u*u*t*p1[j]+3*u*t*t*p2[j]+t*t*t*p3[j] for j in(0,1)))
                cur=p3
        out.append([(x*k,y*k) for x,y in pts])
    return out
def alpha(d,px,ss=4):
    n=px*ss; a=Image.new("1",(n,n))
    for p in polys(d,n/108): l=Image.new("1",(n,n)); ImageDraw.Draw(l).polygon(p,fill=1); a=ImageChops.logical_xor(a,l)
    return a.convert("L").resize((px,px),Image.LANCZOS)
def colour(px):
    s=50.0/(b[3]-b[1]); span=108/s; x0=(b[0]+b[2])/2-span/2; y0=(b[1]+b[3])/2+.6/s-span/2; pad=int(max(0,-x0,-y0,x0+span-2000,y0+span-2000))+4
    big=Image.fromarray(np.pad(col,((pad,pad),(pad,pad),(0,0)),mode="edge")); return big.resize((px,px),Image.LANCZOS,box=(x0+pad,y0+pad,x0+pad+span,y0+pad+span))
def write(rel,t): os.makedirs(os.path.dirname(f"{R}/{rel}"),exist_ok=True); open(f"{R}/{rel}","w").write(t)
def save(im,rel,**k): im.save(f"{R}/{rel}",**k); return os.path.getsize(f"{R}/{rel}")
TOP,BOT=(0x33,0x33,0x34),(0x0D,0x0D,0x0D)
def grad(px): return Image.fromarray(np.stack([np.linspace(TOP[k],BOT[k],px)[:,None].repeat(px,1) for k in range(3)],-1).round().astype(np.uint8))
fg=colour(864).convert("RGBA"); fg.putalpha(alpha(P["mark"],864)); v=np.asarray(fg).copy(); v[v[...,3]==0]=0; fg=Image.fromarray(v)
X='<?xml version="1.0" encoding="utf-8"?>\n'; NS='xmlns:android="http://schemas.android.com/apk/res/android"'
def vec(d,c,w,h,vw,vh): return f'{X}<vector {NS}\n    android:width="{w}dp"\n    android:height="{h}dp"\n    android:viewportWidth="{vw}"\n    android:viewportHeight="{vh}">\n    <path\n        android:fillColor="{c}"\n        android:fillType="evenOdd"\n        android:pathData="{d}" />\n</vector>\n'
def shift(d,k,dx,dy): return re.sub(r"(-?\d+\.?\d*),(-?\d+\.?\d*)",lambda m:f"{(float(m[1])-dx)*k:.2f},{(float(m[2])-dy)*k:.2f}",d)
def bounds(d): q=np.array([p for s in polys(d,1) for p in s]); return q.min(0),q.max(0)
print("foreground",save(fg,"drawable-nodpi/ic_launcher_foreground.webp",lossless=True,method=6))
mono=Image.new("RGBA",(432,432),(255,255,255,0)); mono.putalpha(alpha(P["cut"],432)); print("mono",save(mono,"drawable-nodpi/ic_launcher_monochrome.png",optimize=True))
write("drawable/ic_launcher_mark_black.xml",vec(P["cut"],"#FF000000",108,108,108,108)); write("drawable/ic_launcher_mark_white.xml",vec(P["cut"],"#FFFFFFFF",108,108,108,108))
write("drawable/ic_launcher_background.xml",f'{X}<shape {NS} android:shape="rectangle">\n    <gradient android:angle="270" android:startColor="#FF333334" android:endColor="#FF0D0D0D" />\n</shape>\n')
lo,hi=bounds(P["cut"]); k=100/(hi[1]-lo[1]); W=(hi[0]-lo[0])*k; write("drawable/ic_appix_mark.xml",vec(shift(P["cut"],k,lo[0],lo[1]),"#FFFFFFFF",f"{W*.24:.1f}",24,f"{W:.2f}",100)); print("mark aspect",round(W/100,3))
lo,hi=bounds(P["mark"]); k=21/(hi[1]-lo[1]); w=(hi[0]-lo[0])*k; write("drawable/ic_notification_logo.xml",vec(shift(P["mark"],k,lo[0]-(24-w)/2/k,lo[1]-1.5/k),"#FFFFFFFF",24,24,24,24))
r=max(((x-54)**2+(y-54)**2)**.5 for s in polys(P["mark"],1) for x,y in s); print("farthest point from the middle",round(r,1),"of 36 a round icon shows")
def icon(bg,f): return f'{X}<adaptive-icon {NS}>\n    <background android:drawable="{bg}" />\n    <foreground android:drawable="@drawable/{f}" />\n    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />\n</adaptive-icon>\n'
for n,bg,f in (("ic_launcher","@drawable/ic_launcher_background","ic_launcher_foreground"),("ic_launcher_round","@drawable/ic_launcher_background","ic_launcher_foreground"),("ic_launcher_red_white","@android:color/white","ic_launcher_foreground"),("ic_launcher_black_white","@android:color/white","ic_launcher_mark_black"),("ic_launcher_white_black","@android:color/black","ic_launcher_mark_white")): write(f"mipmap-anydpi/{n}.xml",icon(bg,f))
def tile(bg,f,px,shape):  # what a phone shows: the middle 72 of 108
    big=bg.convert("RGBA"); big.alpha_composite(f); c=big.crop((144,144,720,720)).resize((px,px),Image.LANCZOS); m=Image.new("L",(px*4,px*4)); d=ImageDraw.Draw(m); d.ellipse((0,0,px*4-1,px*4-1),fill=255) if shape=="o" else d.rounded_rectangle((0,0,px*4-1,px*4-1),px*4*.235,fill=255); c.putalpha(m.resize((px,px),Image.LANCZOS)); return c
def solid(c): i=Image.new("RGBA",(864,864),c+(0,)); i.putalpha(alpha(P["cut"],864)); return i
one=lambda c:Image.new("RGB",(864,864),c); A=[(grad(864),fg),(one("#fff"),fg),(one("#fff"),solid((0,0,0))),(one("#000"),solid((255,255,255)))]
o=Image.new("RGB",(1720,900),"#7d8894")
for k,(g,f) in enumerate(A):
    for px,s,x,y in ((390,"r",30,30),(220,"o",30,460),(72,"o",290,480),(48,"r",290,590)): t=tile(g,f,px,s); o.paste(t,(x+k*420,y),t)
q=fg.crop((230,210,634,664))
for k,c in enumerate(("#1a1a1a","#ffffff")): z=Image.new("RGBA",q.size,c); z.alpha_composite(q); o.paste(z.convert("RGB").crop((0,240,404,450)),(30+k*430,690))
n=Image.new("RGB",(700,190),"#222222"); am=alpha(P["mark"],864).crop((222,212,642,672)); w=Image.new("RGBA",am.size,"#ffffff"); w.putalpha(am)
for x,px in ((10,168),(200,72),(310,48),(400,24)): ww=w.resize((int(px*.913),px),Image.LANCZOS); n.paste(ww,(x,10),ww)
o.paste(n,(900,690)); o.save("new.png"); tile(*A[0],1024,"r").save("/root/Auris Revanced/docs/brand/appix-icon.png",optimize=True)
