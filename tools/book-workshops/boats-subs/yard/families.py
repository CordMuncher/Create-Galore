"""Lists every block family in the pack that comes as block + stairs + slab, with its colour, weight and depth rating."""
import json,re,sys
sys.path.insert(0,'/root/lab/tools'); import mcr, numpy as np
d=json.load(open('/root/lab/blocks.json')); out={}
for st,v in d.items():
    if 'base' not in v: continue
    base=v['base']; stem=st[:-7] if st.endswith('_stairs') else None
    if stem is None: continue
    cands=[stem,stem+'s',stem+'_planks',stem+'_block',base]
    b=next((c for c in cands if c in d and d[c]['full']),None); sl=next((c for c in (stem+'_slab',stem.rstrip('s')+'_slab') if c in d),None)
    if not b or not sl: continue
    try:
        q=mcr.blockquads((0,0,0),b,{}); f=[x for x in q if x[7] is not None and x[7][1]==0] or q
        a=mcr.TEXL[f[0][6]].reshape(-1,4)[:,:3].mean(0)
        if f[0][8]>=0 if isinstance(f[0][8],int) else False: pass
    except Exception as e: continue
    c=tuple(int(x) for x in a); std=float(mcr.TEXL[f[0][6]].reshape(-1,4)[:,:3].std(0).mean())
    out[b]=dict(stairs=st,slab=sl,rgb=c,noise=round(std,1),mass=d[b]['mass'],depth=d[b].get('depth'))
json.dump(out,open('/root/lab/families.json','w'),indent=0); print(len(out))
