"""Talk to the test server's Book tools."""
import json,os,sys,time,re
R='/root/book'; W='/root/lab/out'; os.makedirs(W,exist_ok=True)
L=R+'/server/logs/book-console.log'
def cmd(*c,wait=.4):
    p=os.path.getsize(L)
    with open(R+'/console','w') as f:
        for x in c: f.write(x+'\n')
    time.sleep(wait)
    f=open(L,errors='replace'); f.seek(p)
    return re.sub(r'^\[[^\n]*?\]: ','',f.read(),flags=re.M)
def send(c,out,secs=120):
    if os.path.exists(out): os.remove(out)
    with open(R+'/console','w') as f: f.write(c+'\n')
    for _ in range(secs*10):
        if os.path.exists(out) and os.path.getsize(out): time.sleep(.15); return open(out,errors='replace').read()
        time.sleep(.1)
    raise SystemExit('no answer')
def ask(q='x'):
    json.dump({**json.load(open(R+'/player.json')),'question':q},open(W+'/case.json','w'))
    return send(f'fieldguide casebook as "{W}/case.json" "{W}/q.txt"',W+'/q.txt')
def call(tool,x,name='t'):
    json.dump(x,open(f'{W}/{name}.json','w'))
    return send(f'fieldguide casebook call {tool} "{W}/{name}.json" "{W}/{name}.txt"',f'{W}/{name}.txt')
def model(name,**k):
    x=dict(title='',size_x=0,size_y=0,size_z=0,from_world=[],from_draft=0,move=[],palette=[],layers=[],blocks=[],labels=[],caption='',draft=True,goal='',shows_a_fault=False,for_later=False,moving=[],speeds=[],links=[],airship=[],plane=[],submarine=[],helicopter=[],open_by_request=False,new_by_request=False,part_of_vehicle=False)
    x.update(k); return call('build_model',x,name)
def trials(specs, secs=None):
    """Runs several sea trials at once: {name: spec}; returns {name: result}."""
    cmd('kill @e[type=item]','lab Sweep x',wait=1)
    fs={}
    for i,(n,s) in enumerate(specs.items()):
        s=dict(s); s.setdefault('nbt',f'{W}/{n}.txt.nbt'); s['out']=f'{W}/{n}.trial.json'; s.setdefault('lane',i)
        if os.path.exists(s['out']): os.remove(s['out'])
        json.dump(s,open(f'{W}/{n}.spec.json','w')); fs[n]=s
    cmd(*[f'lab Trial {W}/{n}.spec.json' for n in fs],wait=.2)
    end=time.time()+(secs or max(s.get('ticks',400) for s in fs.values())/20*1.6+60); r={}
    while time.time()<end and len(r)<len(fs):
        for n,s in fs.items():
            if n not in r and os.path.exists(s['out']): r[n]=json.load(open(s['out']))
        time.sleep(.5)
    for n in fs: r.setdefault(n,{'failed':'no answer','log':[]})
    return r
trials.lane=int(time.time())%40
def show(r,step=5,keys=('t','water','pitch','roll','speed','slip','rise','turn','holds','dry','wet','sub','fill','sails','wind','windAngle')):
    print({k:v for k,v in r.items() if k!='log'})
    if not r['log']: return
    keys=[k for k in keys if any(k in x for x in r['log'])]; w=sorted({k for x in r['log'] for k in x.get('watch',{})})
    print(' '.join(f'{k:>7}' for k in keys+w))
    for x in r['log'][::step]: print(' '.join(f'{str(x.get(k,"")):>7}' for k in keys)+' '+' '.join(f'{x["watch"][k]:>7}' for k in w if 'watch' in x))
