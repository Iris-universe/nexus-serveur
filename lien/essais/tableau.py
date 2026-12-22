"""deux liens qui ne savent rien l'un de l'autre se trouvent par le tableau (salon au hasard)"""
import subprocess,threading,time,os,tempfile,secrets,sys
B=sys.argv[1]; D=tempfile.mkdtemp(); S="essai-"+secrets.token_hex(6); t0=time.time(); vus={}
def lire(n,p):
    for l in p.stdout:
        m=l.split()
        if m[0] in("moi","vu"): vus.setdefault((n,m[0]),[]).append((m[1],time.time()-t0))
P=[]
for n in "ab":
    p=subprocess.Popen([B,f"{D}/{n}","--sans-local"],stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=open(f"{D}/{n}.err","w"),text=True); P.append(p); threading.Thread(target=lire,args=(n,p),daemon=True).start(); p.stdin.write(f"annoncer {S}\n"); p.stdin.flush()
while time.time()-t0<100 and not(("a","vu") in vus and ("b","vu") in vus): time.sleep(.5)
for a,b in("ab","ba"): v=vus.get((a,"vu")); print(a,"a trouvé",b,"✓ %.0f s"%v[0][1] if v and v[0][0]==vus[(b,"moi")][0][0] else "✗")
for p in P: p.stdin.close()
for n in "ab": print(open(f"{D}/{n}.err").read()[-400:])
