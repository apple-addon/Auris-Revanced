"""Redraws the user's mark as clean curves. 8 = red ribbons on white, 9 = black with cut lines, 12 = black and red tile."""
import sys; sys.path.insert(0,'lib')
import numpy as np, potrace, json
from PIL import Image, ImageFilter
def load(n): return np.asarray(Image.open(f"{n}.webp").convert("RGB")).astype(np.float32)
def trace(mask, turd=400, alpha=1.15, opt=1.2):
    # smooth the staircase and compression noise first, then fit curves
    m=Image.fromarray((mask*255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(2.2)); pl=potrace.Bitmap(np.asarray(m)<=127).trace(turdsize=turd,alphamax=alpha,opttolerance=opt); return pl
def path(pl, f):
    o=[]
    for c in pl:
        x,y=f(c.start_point); o.append(f"M{x:.2f},{y:.2f}")
        for s in c.segments:
            if s.is_corner: a=f(s.c); b=f(s.end_point); o.append(f"L{a[0]:.2f},{a[1]:.2f}L{b[0]:.2f},{b[1]:.2f}")
            else: a,b,e=f(s.c1),f(s.c2),f(s.end_point); o.append(f"C{a[0]:.2f},{a[1]:.2f} {b[0]:.2f},{b[1]:.2f} {e[0]:.2f},{e[1]:.2f}")
        o.append("Z")
    return "".join(o)
def box(m): ys,xs=np.where(m); return xs.min(),ys.min(),xs.max()+1,ys.max()+1
a8=load(8); a9=load(9); a12=load(12)
sat=a8.max(2)-a8.min(2); m8=sat>95                                   # red against white
m9=a9.mean(2)<128
out={}
for name,m in (("mark",m8),("cut",m9)):
    pl=trace(m); clean=np.zeros(m.shape,bool); b=box(m); out[name]=(pl,b); print(name,"box",b,"size",b[2]-b[0],b[3]-b[1],"curves",len(pl),"segments",sum(len(c.segments) for c in pl))
print("tile colours", [a12[int(y*2000),1000-560].astype(int).tolist() if False else a12[int(y),300].astype(int).tolist() for y in (260,600,1000,1400,1740)])
# the same frame for both drawings: 108 x 108, the mark 50 high, in the middle of what a round mask shows
def frame(b,h=50.0,dy=-0.6):
    s=h/(b[3]-b[1]); cx=(b[0]+b[2])/2; cy=(b[1]+b[3])/2; return lambda p:((p.x-cx)*s+54,(p.y-cy)*s+54+dy)
P={n:path(pl,frame(b)) for n,(pl,b) in out.items()}; json.dump(P,open("paths.json","w")); print({k:len(v) for k,v in P.items()})
# colours: taken well inside the ribbons, calmed, and run out past the edge, so no white fringe is left
inner=Image.fromarray((m8*255).astype(np.uint8)).filter(ImageFilter.MinFilter(9)); inn=np.asarray(inner)>127
rgb=np.asarray(Image.open("8.webp").convert("RGB").filter(ImageFilter.MedianFilter(7))).astype(np.float32); acc=rgb*inn[...,None]; w=inn.astype(np.float32); col=acc.copy(); have=inn.copy()
def blur(x,r):
    for ax in (0,1):
        c=np.cumsum(np.pad(x,[(r+1,r) if k==ax else (0,0) for k in range(2)],mode="edge"),axis=ax,dtype=np.float64); n=x.shape[ax]
        x=((c[2*r+1:2*r+1+n]-c[:n]) if ax==0 else (c[:,2*r+1:2*r+1+n]-c[:,:n]))/(2*r+1)
    return x.astype(np.float32)
for r in (3,3,4,5,6,8,10):
    A=np.stack([blur(col[...,k]*have,r) for k in range(3)],-1); W=blur(have.astype(np.float32),r); new=(W>.02)&~have; col[new]=(A/np.maximum(W,1e-4)[...,None])[new]; have=have|new
np.save("col.npy",col.astype(np.uint8)); np.save("box8.npy",np.array(out["mark"][1]))
