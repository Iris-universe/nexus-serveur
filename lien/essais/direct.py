"""deux liens, un petit serveur http chez B, A le lit par la clé de B. arg: options (--relais-seul)"""
import subprocess,sys,threading,queue,time,http.server,socket,os,urllib.request,tempfile
B=os.path.expanduser("~/.cache/cargo-cibles/nexus-lien/debug/nexus-lien"); D=tempfile.mkdtemp(); o=sys.argv[1:]
class L:
    def __init__(s,n): s.t0=time.time(); s.p=subprocess.Popen([B,f"{D}/{n}",*o],stdin=subprocess.PIPE,stdout=subprocess.PIPE,stderr=open(f"{D}/{n}.err","w"),text=True); s.q=[]; threading.Thread(target=s.lire,daemon=True).start()
    def lire(s):
        for l in s.p.stdout: s.q.append(l.split())
    def dire(s,x): s.p.stdin.write(x+"\n"); s.p.stdin.flush()
    def att(s,m,t=40):
        f=time.time()+t
        while time.time()<f:
            for l in s.q:
                if l[0] in (m,"non"): s.q.remove(l); return l
            time.sleep(.02)
        return None
class H(http.server.BaseHTTPRequestHandler):
    def do_GET(s): b=b"x"*3_000_000 if s.path=="/gros" else b"salut"; s.send_response(200); s.send_header("Content-Length",str(len(b))); s.end_headers(); s.wfile.write(b)
    def log_message(s,*a): pass
h=http.server.ThreadingHTTPServer(("127.0.0.1",0),H); threading.Thread(target=h.serve_forever,daemon=True).start()
a,b=L("a"),L("b"); ka,kb=a.att("moi")[1],b.att("moi")[1]; print("clés",ka[:12],kb[:12]); print("prêts",a.att("pret"),b.att("pret"),"%.1f s"%(time.time()-a.t0))
b.dire(f"servir courrier 127.0.0.1:{h.server_port}"); b.att("servi"); a.dire(f"cle {kb}"); b.dire(f"cle {ka}"); x,y=a.att("cle"),b.att("cle"); print("secret commun identique",x[2]==y[2] and len(x[2])==64)
a.dire(f"vers {kb} courrier"); port=a.att("porte")[3]; t=time.time()
for i in range(5):
    try: r=urllib.request.urlopen(f"http://127.0.0.1:{port}/",timeout=20).read(); print("premier échange",r,"%.2f s"%(time.time()-t)); break
    except Exception as e: print("raté",e); time.sleep(1)
t=time.time(); n=len(urllib.request.urlopen(f"http://127.0.0.1:{port}/gros",timeout=60).read()); print(n,"octets en %.2f s"%(time.time()-t)); time.sleep(1.5)
a.dire(f"chemin {kb}"); print(a.att("chemin")[2:]); b.dire(f"bloquer {ka}"); b.att("bloque"); time.sleep(.5)
try: urllib.request.urlopen(f"http://127.0.0.1:{port}/",timeout=6).read(); print("✗ pas bloqué")
except Exception as e: print("bloqué ✓")
for z in (a,b): z.p.stdin.close(); print("arrêt",z.p.wait(8))
print(open(f"{D}/a.err").read()[-600:])
