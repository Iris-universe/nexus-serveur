# mire.py : ce que devient une valeur connue une fois passée par la caméra de la scène (essais mire-usine, mire-freedoom)
from PIL import Image
L=[.005,.01,.02,.05,.1,.18,.3,.5,.8,1,2,4]
lin=lambda c:(lambda x: x/12.92 if x<=.04045 else ((x+.055)/1.055)**2.4)(c/255)
for n,y in (("usine",288),("freedoom",95)):
    i=Image.open(f"/tmp/nxp-photos/mire-{n}/photos/a.png").convert("RGB")
    print(n,"  ".join("%.3f→%.3f(×%.1f)"%(v,lin(i.getpixel((208+72*k+36,y))[1]),lin(i.getpixel((208+72*k+36,y))[1])/v) for k,v in enumerate(L)))
