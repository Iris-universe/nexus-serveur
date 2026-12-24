"""Fusion à trois au mot près des fichiers en conflit (lignes très longues)."""
import subprocess,re,sys,tempfile,os
def g(n,f): return subprocess.run(['git','show',f':{n}:{f}'],capture_output=True,text=True,check=True).stdout
for f in sys.argv[1:]:
    d=tempfile.mkdtemp(); 
    for n,nom in((2,'o'),(1,'b'),(3,'t')):
        toks=re.findall(r'\n|[^\S\n]+|\w+|[^\w\s]',g(n,f)); open(f'{d}/{nom}','w').write(''.join(t.replace('\n','⏎')+'\n' for t in toks))
    r=subprocess.run(['git','merge-file','-p','--diff3',f'{d}/o',f'{d}/b',f'{d}/t'],capture_output=True,text=True)
    lignes=r.stdout.split('\n'); out='';
    for l in lignes[:-1]:
        out+= '\n@@'+l[:7]+'@@' if re.match(r'(<{7}|>{7}|={7}|\|{7})',l) else l
    open(f,'w').write(out.replace('⏎','\n')); print(f,r.returncode)
