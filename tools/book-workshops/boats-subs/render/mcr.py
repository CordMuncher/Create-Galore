"""Renders a Book model (the .nbt.json the casebook dumps, or {pos: state}) with the pack's real block models and textures.
render(model, out, views=[...], water=height)"""
import json,os,re,math,struct,subprocess,sys,functools
import numpy as np
from PIL import Image
A='/root/lab/assets'; HERE=os.path.dirname(os.path.abspath(__file__))
def parse(s):
    m=re.match(r'([^\[]+)(?:\[(.*)\])?$',s); p=dict(x.split('=') for x in m[2].split(',')) if m[2] else {}
    n=m[1] if ':' in m[1] else 'minecraft:'+m[1]; return n,p
def rl(s,d='minecraft'): return s.split(':') if ':' in s else (d,s)
@functools.lru_cache(None)
def rawmodel(n):
    ns,p=rl(n); f=f'{A}/{ns}/models/{p}.json'
    if not os.path.exists(f): return None
    try: j=json.load(open(f))
    except Exception: j=json.loads(re.sub(r',(\s*[}\]])',r'\1',re.sub(r'//.*','',open(f).read())))
    if 'parent' in j and not j['parent'].startswith('builtin') :
        b=rawmodel(j['parent']) if j['parent']!='builtin/entity' else None
        if b:
            t=dict(b.get('textures',{})); t.update(j.get('textures',{})); r=dict(b); r.update(j); r['textures']=t
            if 'elements' not in j and 'elements' in b: r['elements']=b['elements']
            return r
    return j
TEX={}; TEXL=[]
def tex(name):
    if name in TEX: return TEX[name]
    ns,p=rl(name); f=f'{A}/{ns}/textures/{p}.png'
    if os.path.exists(f):
        im=Image.open(f).convert('RGBA')
        if im.size[1]>im.size[0] and os.path.exists(f+'.mcmeta') and 'animation' in open(f+'.mcmeta').read(): im=im.crop((0,0,im.size[0],im.size[0]))
    else: im=Image.new('RGBA',(1,1),(200,60,200,255))
    TEX[name]=len(TEXL); a=np.asarray(im); TEXL.append(a); return TEX[name]
def solidtex(c): 
    k='#%02x%02x%02x%02x'%c
    if k not in TEX: TEX[k]=len(TEXL); TEXL.append(np.array([[c]],np.uint8))
    return TEX[k]
def rot(ax,deg):
    c,s=math.cos(math.radians(deg)),math.sin(math.radians(deg)); m=np.eye(3)
    i,j={'x':(1,2),'y':(2,0),'z':(0,1)}[ax]; m[i,i]=c; m[i,j]=-s; m[j,i]=s; m[j,j]=c; return m
FACES={'down':((0,0,1),(1,0,1),(1,0,0),(0,0,0)),'up':((0,1,0),(1,1,0),(1,1,1),(0,1,1)),'north':((1,1,0),(0,1,0),(0,0,0),(1,0,0)),'south':((0,1,1),(1,1,1),(1,0,1),(0,0,1)),'west':((0,1,0),(0,1,1),(0,0,1),(0,0,0)),'east':((1,1,1),(1,1,0),(1,0,0),(1,0,1))} # tl tr br bl
DIR={'down':(0,-1,0),'up':(0,1,0),'north':(0,0,-1),'south':(0,0,1),'west':(-1,0,0),'east':(1,0,0)}
def defuv(f,a,b):
    return {'down':(a[0],16-b[2],b[0],16-a[2]),'up':(a[0],a[2],b[0],b[2]),'north':(16-b[0],16-b[1],16-a[0],16-a[1]),'south':(a[0],16-b[1],b[0],16-a[1]),'west':(a[2],16-b[1],b[2],16-a[1]),'east':(16-b[2],16-b[1],16-a[2],16-a[1])}[f]
@functools.lru_cache(None)
def quads(model,rx=0,ry=0,uvlock=False,retex=()):
    """[(tl,tr,bl points, uv tl tr bl, tex, cull dir or None, tintindex)] in 0..1 space, rotated as a blockstate variant is"""
    j=rawmodel(model); out=[]
    if j is None: return out
    M=rot('y',-ry)@rot('x',-rx); T=dict(j.get('textures',{})); T.update(dict(retex))
    def rt(t):
        for _ in range(9):
            if isinstance(t,dict): t=t.get('sprite','')
            if t.startswith('#'): t=T.get(t[1:],'missing')
            else: break
        return t
    def fin(P): return (np.array(P)-.5)@M.T+.5
    if j.get('loader','').endswith('obj') and 'model' in j:
        ns,p=rl(j['model']); V=[];U=[];mt={};cur=None
        lines=open(f'{A}/{ns}/{p}').read().splitlines()
        ml=f'{A}/{ns}/'+p[:-4]+'.mtl'
        if not os.path.exists(ml):
            q=[l.split(None,1)[1] for l in lines if l.startswith('mtllib')]; ml=f'{A}/{ns}/'+os.path.dirname(p)+'/'+(q[0] if q else '')
        if os.path.isfile(ml):
            n=None
            for l in open(ml):
                w=l.split()
                if w and w[0]=='newmtl': n=w[1]
                if w and w[0]=='map_Kd': mt[n]=w[1]
        for l in lines:
            w=l.split()
            if not w: continue
            if w[0]=='v': V.append([float(x) for x in w[1:4]])
            elif w[0]=='vt': U.append([float(x) for x in w[1:3]])
            elif w[0]=='usemtl': cur=tex(rt(mt.get(w[1],'missing')))
            elif w[0]=='f':
                ix=[x.split('/') for x in w[1:]]; P=fin([V[int(i[0])-1] for i in ix]); uv=[(U[int(i[1])-1] if len(i)>1 and i[1] else (0,0)) for i in ix]
                if j.get('flip_v'): uv=[(a,1-b) for a,b in uv]
                if len(P)==4 and np.allclose(P[0]+P[2],P[1]+P[3],atol=2e-3): out.append((P[0],P[1],P[3],uv[0],uv[1],uv[3],cur,None,-1,0))
                else:
                    for k in range(1,len(P)-1): out.append((P[0],P[k],P[k+1],uv[0],uv[k],uv[k+1],cur,None,-1,4))
        return out
    parts=[j]
    if j.get('loader','').endswith('composite'): parts=[]; [out.extend(quads(c['parent'] if isinstance(c,dict) and 'parent' in c else '',rx,ry,uvlock,retex)) for c in j.get('children',{}).values()]
    for e in (j.get('elements') or []):
        a,b=np.array(e['from'],float),np.array(e['to'],float); r=e.get('rotation')
        R=None
        if r and r.get('angle'): R=rot(r['axis'],r['angle']); o=np.array(r['origin'],float)/16
        for f,d in e.get('faces',{}).items():
            c=[np.array([(b if q[i] else a)[i]/16 for i in range(3)]) for q in FACES[f]]
            if R is not None:
                c=[(R@(q-o)) for q in c]
                if r.get('rescale'):
                    k=1/math.cos(math.radians(abs(r['angle']))); s=[1 if 'xyz'[i]==r['axis'] else k for i in range(3)]; c=[q*s for q in c]
                c=[q+o for q in c]
            uv=d.get('uv') or defuv(f,e['from'],e['to']); u0,v0,u1,v1=[x/16 for x in uv]
            eps=.001*0
            U=[(u0,v0),(u1,v0),(u1,v1),(u0,v1)]; k=int(d.get('rotation',0))//90%4; U=U[-k:]+U[:-k] if k else U
            c=fin(c)
            cd=d.get('cullface'); cd=None if cd is None else tuple(int(round(x)) for x in M@np.array(DIR.get(cd,DIR['down'] if cd=='bottom' else (0,1,0))))
            if uvlock and (rx or ry):
                n=np.round(np.cross(c[1]-c[0],c[3]-c[0]),3); ax=int(np.argmax(abs(n)))
                P=c
                g={0:lambda q:(q[2],1-q[1]),1:lambda q:(q[0],q[2]),2:lambda q:(q[0],1-q[1])}[ax]; U=[g(q) for q in P]
            out.append((c[0],c[1],c[3],U[0],U[1],U[3],tex(rt(d['texture'])),cd,d.get('tintindex',-1),0))
    return out
@functools.lru_cache(None)
def bstate(name):
    ns,p=rl(name); f=f'{A}/{ns}/blockstates/{p}.json'
    return json.load(open(f)) if os.path.exists(f) else None
def match(cond,props):
    if 'OR' in cond: return any(match(c,props) for c in cond['OR'])
    if 'AND' in cond: return all(match(c,props) for c in cond['AND'])
    return all(str(props.get(k,'')).lower() in str(v).lower().split('|') for k,v in cond.items())
YAW={'north':0,'east':90,'south':180,'west':270}
def part(m,ry=0,rx=0,retex=()): return quads(m,rx,ry,False,retex)
def moved(qs,M,t):
    M=np.array(M); return [((q[0]-.5)@M.T+.5+t,(q[1]-.5)@M.T+.5+t,(q[2]-.5)@M.T+.5+t)+tuple(q[3:]) for q in qs]
def facing_rot(f):
    # Direction.getRotation(): UP is identity
    return {'up':np.eye(3),'down':rot('x',180),'north':rot('x',-90) if 0 else rot('z',180)@rot('x',-90)@np.eye(3),'south':rot('x',90),'east':rot('y',90)@rot('x',90),'west':rot('y',-90)@rot('x',90)}[f]
def box(a,b,texname,uvs,ry=0,size=(64,64)):
    out=[];M=rot('y',-ry); a=np.array(a,float);b=np.array(b,float)
    for f,uv in uvs.items():
        c=[np.array([(b if q[i] else a)[i]/16 for i in range(3)]) for q in FACES[f]]; c=(np.array(c)-.5)@M.T+.5
        u0,v0,u1,v1=uv[0]/size[0],uv[1]/size[1],uv[2]/size[0],uv[3]/size[1]; out.append((c[0],c[1],c[3],(u0,v0),(u1,v0),(u0,v1),tex(texname),None,-1,0))
    return out
def chest(n,p):
    ry={'south':0,'west':90,'north':180,'east':270}[p.get('facing','north')]; t='minecraft:entity/chest/'+('trapped' if 'trapped' in n else 'normal'); k=p.get('type','single'); x0,x1=1,15
    if k!='single': t+='_'+k; x0,x1=(1,16) if k=='right' else (0,15)
    w=x1-x0
    def b(y0,y1,z0,z1,u,v,x0=x0,x1=x1):
        w,h,d=x1-x0,y1-y0,z1-z0
        return box((x0,y0,z0),(x1,y1,z1),t,{'up':(u+d,v,u+d+w,v+d),'down':(u+d+w,v,u+d+2*w,v+d),'west':(u,v+d+h,u+d,v+d),'south':(u+d+w,v+d+h,u+d,v+d),'east':(u+d+w,v+d+h,u+2*d+w,v+d),'north':(u+2*d+w,v+d+h,u+2*d+2*w,v+d)},ry)
    return b(0,10,1,15,0,19)+b(9,14,1,15,0,0)+(b(7,11,15,16,0,0,7,9) if k=='single' else b(7,11,15,16,0,0,15,16) if k=='right' else b(7,11,15,16,0,0,0,1))
WOOL={}
def bed(n,p):
    c=n.split(':')[1][:-4]; ry={'south':0,'west':90,'north':180,'east':270}[p.get('facing','north')]; t='minecraft:block/'+c+'_wool'; head=p.get('part')=='head'
    q=lambda a,b,tn:box(a,b,tn,{f:(0,0,16,16) for f in FACES},ry,(16,16))
    out=q((0,3,0),(16,9,16),t)
    if head: out+=q((1,8.6,6),(15,10,15),'minecraft:block/white_wool')+q((0,0,13),(3,3,16),'minecraft:block/oak_planks')+q((13,0,13),(16,3,16),'minecraft:block/oak_planks')
    else: out+=q((0,0,0),(3,3,3),'minecraft:block/oak_planks')+q((13,0,0),(16,3,3),'minecraft:block/oak_planks')
    return out
def sail(n,p,qs):
    c=p.get('corner','none'); ax=p.get('axis','y')
    if c=='none' or ax=='y': return qs
    h={'x':2,'z':0}[ax]; sh=1 if c.endswith('positive') else -1; sv=1 if c.startswith('upper') else -1; out=[]
    A_=lambda q:q[h] if sh>0 else 1-q[h]
    B_=lambda q:q[1] if sv>0 else 1-q[1]
    for q in qs:
        P=[q[0],q[1],q[1]+q[2]-q[0],q[2]]; uv=[q[3],q[4],(q[4][0]+q[5][0]-q[3][0],q[4][1]+q[5][1]-q[3][1]),q[5]]
        if all(A_(x)>.999 for x in P) : continue
        if all(B_(x)>.999 for x in P):
            P=[np.array([x[0],(0 if sv>0 else 1) if A_(x)>.999 else x[1],x[2]]) for x in P]; out.append((P[0],P[1],P[3],uv[0],uv[1],uv[3],q[6],None,-1,0)); continue
        cut=[i for i in range(4) if A_(P[i])>.999 and B_(P[i])>.999]
        if not cut: out.append(q); continue
        i=(cut[0]+2)%4; a,b,d=i,(i+1)%4,(i-1)%4; out.append((P[a],P[b],P[d],uv[a],uv[b],uv[d],q[6],None,-1,4))
    return out
def tint(n,p,ti):
    if ti<0: return (1,1,1)
    if 'grass' in n or 'fern' in n: return (.48,.74,.33)
    if 'leaves' in n or 'vine' in n: return (.36,.62,.22)
    if 'water' in n: return (.25,.46,.89)
    if 'redstone_wire' in n: return (.7,0,0)
    return (1,1,1)
EXTRA={}
def extra(name):
    def d(f): EXTRA[name]=f; return f
    return d
def blockquads(pos,state,world):
    n,p=parse(state); s=n.split(':')[1]; out=[]; p.setdefault('waterlogged','false')
    if n in('minecraft:chest','minecraft:trapped_chest'): return chest(n,p)
    if n.startswith('minecraft:') and s.endswith('_bed'): return bed(n,p)
    if n=='minecraft:water': return []
    if n.startswith('diagonalfences:'):
        a,c=n.split(':')[1].split('/',1); q=blockquads(pos,a+':'+c+'['+','.join(f'{k}={v}' for k,v in p.items() if len(k)<6 or k=='waterlogged')+']',world); q=list(q)
        for k,y in(('north_east',45),('south_east',135),('south_west',225),('north_west',315)):
            if p.get(k)=='true':
                sm=c.replace('_fence','_fence_side') if rawmodel(a+':block/'+c+'_side') else c+'_side'
                M=rot('y',-y)@np.diag([1,1,1.41]); q+=moved(quads(a+':block/'+sm),M,np.zeros(3))
        return q
    if n=='create_high_seas:boat_engine':
        y=YAW[p['facing']]; on=p.get('powered')=='true'; o=[]
        for m in (['body','lever','leg','prop'] if on else ['body_off','lever_off','leg_off']): o+=part('create_high_seas:block/boat_engine_'+m,y)
        return o
    if n=='create_submarine:submarine_propeller' or n in('aeronautics:wooden_propeller','aeronautics:andesite_propeller'):
        return prop(pos,n,p,world)
    b=bstate(n)
    if b is None: return [ (np.array(a,float),np.array(q,float),np.array(c,float),(0,0),(1,0),(0,1),solidtex((200,60,200,255)),None,-1,0) for a,q,c in [((0,1,0),(1,1,0),(0,1,1)),((0,1,1),(1,1,1),(0,0,1))]]
    ap=[]
    if 'variants' in b:
        for k,v in b['variants'].items():
            if k in('','normal') or all(('='in c) and p.get(c.split('=')[0],c.split('=')[1])==c.split('=')[1] for c in k.split(',')): ap.append(v[0] if isinstance(v,list) else v); break
    else:
        for m in b['multipart']:
            if 'when' not in m or match(m['when'],p): v=m['apply']; ap.append(v[0] if isinstance(v,list) else v)
    for v in ap: out+=quads(v['model'],int(v.get('x',0)),int(v.get('y',0)),bool(v.get('uvlock')))
    if s.endswith('_sail') and n.startswith('create_high_seas'):
        c=s[:-5]; q=quads('create_high_seas:block/sail/block',*[(int(ap[0].get('x',0)),int(ap[0].get('y',0)))[i] for i in(0,1)],False,(('0','create:block/sail/canvas_'+c),('1','create_high_seas:block/sail/side_'+c))) if ap else []
        out=sail(n,p,q)
    if n.startswith('create:') and s.endswith('_valve_handle') and ap:
        v=ap[0]; out=quads('create:block/valve_handle',int(v.get('x',0)),int(v.get('y',0)),False,(('3','create:block/valve_handle/valve_handle_'+s[:-13]),))
    if n=='simulated:steering_wheel':
        f=p.get('facing','north'); fl=p.get('on_floor')=='true'; R=facing_rot(f); w=quads('simulated:block/steering_wheel/wheel')
        t=np.array([0,.40625,-.3125 if fl else .3125]); out=out+moved(w,R,R@t)
    if n=='simulated:throttle_lever' and ap:
        out=out+quads('simulated:block/throttle_lever/handle',int(ap[0].get('x',0)),int(ap[0].get('y',0)))
    return out
def prop(pos,n,p,world):
    f=p['facing']; out=[]
    if n!='create_submarine:submarine_propeller':
        b=bstate(n); 
        for k,v in b['variants'].items():
            if all(p.get(c.split('=')[0])==c.split('=')[1] for c in k.split(',') if c): out=list(quads(v['model'],v.get('x',0),v.get('y',0))); break
        for m in('aeronautics:block/%s/propeller'%n.split(':')[1],): out+=quads(m,*{'north':(0,0),'south':(0,180),'east':(0,90),'west':(0,270),'up':(270,0),'down':(90,0)}[f])
        return out
    # squares: find the run of the same block round this one in its plane
    ax={'north':2,'south':2,'east':0,'west':0,'up':1,'down':1}[f]; pl=[i for i in range(3) if i!=ax]; st=world[pos]
    seen={pos};todo=[pos]
    while todo:
        q=todo.pop()
        for i in pl:
            for d in(-1,1):
                r=list(q); r[i]+=d; r=tuple(r)
                if r not in seen and world.get(r)==st: seen.add(r); todo.append(r)
    k=int(round(len(seen)**.5)); R=facing_rot(f)
    if k*k==len(seen) and k in(2,3):
        if pos!=min(seen): return []
        c=np.mean([np.array(q,float)+.5 for q in seen],0)-np.array(pos)
        ms=['2x2_base','2x2_propeller'] if k==2 else ['3x3_base','3x3_gear','3x3_propeller']
        for m in ms:
            q=quads('create_submarine:block/submarine_propeller/'+m); base=m.endswith('base')
            sh=np.array([k/2 if base and k==2 else (.5 if base else 0),.5,k/2 if base and k==2 else (.5 if base else 0)])
            out+=[tuple((x-sh)@R.T+c for x in t[:3])+tuple(t[3:]) for t in q]
        return out
    b=bstate(n)
    for k_,v in b['variants'].items():
        if all(p.get(c.split('=')[0])==c.split('=')[1] for c in k_.split(',')): out=list(quads(v['model'],v.get('x',0),v.get('y',0))); break
    y={'north':0,'south':180,'east':90,'west':270}.get(f,0); return out+quads('create_submarine:block/submarine_propeller/propeller',0,y)
@functools.lru_cache(None)
def opaque(state):
    n,p=parse(state)
    if any(k in n for k in('glass','leaves','slab','stairs','pane','pressurizer','trapdoor','door','fence','wall','sail')) and not (p.get('type')=='double'): return False
    b=bstate(n)
    if not b or 'variants' not in b: return False
    v=None
    for k,x in b['variants'].items():
        if k=='' or all(p.get(c.split('=')[0])==c.split('=')[1] for c in k.split(',')): v=x[0] if isinstance(x,list) else x; break
    if not v: return False
    j=rawmodel(v['model']); return bool(j and any(e['from']==[0,0,0] and e['to']==[16,16,16] and len(e['faces'])==6 for e in j.get('elements') or []) and j.get('render_type','solid') in('solid','minecraft:solid'))
def world_of(m):
    if isinstance(m,str): m=json.load(open(m))
    if 'blocks' in m and 'palette' in m:
        w={}
        for r in m['blocks']:
            for x in range(r[1],r[4]+1):
                for y in range(r[2],r[5]+1):
                    for z in range(r[3],r[6]+1): w[(x,y,z)]=m['palette'][r[0]]
        return w
    return m
def scene(w,water=None,cut=None):
    Qs=[]
    for pos,st in w.items():
        if cut and cut(pos): continue
        o=np.array(pos,float)
        for q in blockquads(pos,st,w):
            if q[7] is not None:
                nb=tuple(pos[i]+q[7][i] for i in range(3))
                if nb in w and not (cut and cut(nb)) and (opaque(w[nb]) or w[nb]==st and 'glass' in st): continue
            n,p=parse(st); fl=q[9]
            if any(k in n for k in('lantern','glowstone','sea_pickle','froglight','shroomlight')) : fl|=2
            Qs.append((q[0]+o,q[1]-q[0],q[2]-q[0],q[3],q[4],q[5],q[6],tint(n,p,q[8]),fl))
    if water is not None:
        ly=math.floor(water-1e-6); xs=[p[0] for p in w];zs=[p[2] for p in w]; x0,x1,z0,z1=min(xs)-1,max(xs)+1,min(zs)-1,max(zs)+1
        solid={(p[0],p[2]) for p,s in w.items() if p[1]==ly and not any(k in s for k in('pane','bars','fence','chain','ladder','sail','propeller','shaft','rudder','button','lever'))}
        out={(x0,z0)};td=[(x0,z0)]
        while td:
            c=td.pop()
            for d in((1,0),(-1,0),(0,1),(0,-1)):
                e=(c[0]+d[0],c[1]+d[1])
                if x0<=e[0]<=x1 and z0<=e[1]<=z1 and e not in out and e not in solid: out.add(e);td.append(e)
        t=solidtex((60,110,160,255)); u=(0,0)
        def W(a,b,c,d): Qs.append((np.array([a,water,b],float),np.array([c-a,0,0],float),np.array([0,0,d-b],float),u,u,u,t,(1,1,1),1))
        for x,z in out|{(p[0],p[2]) for p,s in w.items() if p[1]==ly and any(k in s for k in('stairs','slab','trapdoor'))}: W(x,z,x+1,z+1)
        R=400; W(-R,-R,x0,R);W(x1+1,-R,R,R);W(x0,-R,x1+1,z0);W(x0,z1+1,x1+1,R)
    return Qs
def view(w,az,el,W,H,fov=24,pad=.9,target=None,dist=None,ortho=False):
    P=np.array(list(w)); lo=P.min(0);hi=P.max(0)+1; c=(lo+hi)/2 if target is None else np.array(target,float)
    a,e=math.radians(az),math.radians(el); fw=-np.array([math.sin(a)*math.cos(e),math.sin(e),-math.cos(a)*math.cos(e)])
    # az 0 looks from the north, 90 from the east, 180 from the south
    rt=np.cross(fw,[0,1,0]); rt/=np.linalg.norm(rt); up=np.cross(rt,fw); hh=math.tan(math.radians(fov/2)); hw=hh*W/H
    K=np.concatenate([P[:,:]+o for o in((0,0,0),(1,1,1),(1,0,0),(0,1,1))]).astype(float)-c
    if target is None:
        # centre the picture on the shape as seen, not on its box
        for _ in range(3):
            a_,b_=K@rt,K@up; m=rt*(a_.max()+a_.min())/2+up*(b_.max()+b_.min())/2; K=K-m; c=c+m
    if ortho:
        s=max(abs(K@rt).max()/W*H,abs(K@up).max())*1.03*pad; return np.concatenate([c-fw*200,fw,rt,up,[s*W/H,s,1,0]])
    d=dist or float(np.max(np.maximum(abs(K@rt)/hw,abs(K@up)/hh)-K@fw))*1.12*pad/.9
    return np.concatenate([c-fw*d,fw,rt,up,[hw,hh,0,0]])
def shoot(Qs,cam,out,W,H,spp=16,sunflip=False):
    f=out+'.bin'
    with open(f,'wb') as o:
        o.write(struct.pack('4i',W,H,spp,int(sunflip))); o.write(np.asarray(cam,np.float32).tobytes()); o.write(struct.pack('i',len(TEXL)))
        for t in TEXL: o.write(struct.pack('2i',t.shape[1],t.shape[0])); o.write(np.ascontiguousarray(t).tobytes())
        a=np.zeros((len(Qs),20),np.float32)
        if Qs:
            a[:,:18]=[[*q[0],*q[1],*q[2],*q[3],*q[4],*q[5],*q[7]] for q in Qs]
        b=a.view(np.int32); b[:,18]=[q[6] for q in Qs]; b[:,19]=[q[8] for q in Qs]
        o.write(struct.pack('i',len(Qs))); o.write(a.tobytes())
    subprocess.run([HERE+'/ray',f,out+'.ppm'],check=True); im=Image.open(out+'.ppm').convert('RGB'); os.remove(f); os.remove(out+'.ppm'); return im
def render(m,out,views=((215,24),(35,24)),water=None,W=900,H=620,spp=16,cols=2,cut=None,**k):
    w=world_of(m); Qs=scene(w,water,cut); ims=[]
    for i,v in enumerate(views):
        v=list(v)+[{}]*(3-len(v)); ims.append(shoot(Qs,view(w,v[0],v[1],W,H,**{**k,**v[2]}),f'{out}.{i}',W,H,spp,sunflip=90<v[0]%360<270))
    r=(len(ims)+cols-1)//cols; c=min(cols,len(ims)); S=Image.new('RGB',(W*c,H*r),'white')
    for i,im in enumerate(ims): S.paste(im,(i%cols*W,i//cols*H))
    S.save(out); return out
if __name__=='__main__':
    a=sys.argv; render(a[1],a[2],water=float(a[3]) if len(a)>3 else None)
