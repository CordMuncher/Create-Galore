"""The parked ships driven from the lever, with every Redstone Link listed; the last is the steamer refitted with a Linked Throttle Lever."""
import sys; sys.path[:0]=['/root/lab','/root/lab/yard']
from park1 import *; import threading,time,copy
drive=[dict(op='fuel'),dict(t=160,op='throttle_lever',v=15),dict(t=400,op='throttle_lever',v=0)]
T={'k2_'+n:spec(n,True,drive,600) for n in D}
# Control: the steamer with a Linked Throttle Lever in place of the lever and its link.
r=nbtio.load(f'{W}/steamer_p.nbt'); names=nbtio.states(r); bl=r['blocks'][1][1]; lever=[b for b in bl if 'throttle_lever' in names[b['state'][1]]][0]; p=lever['pos'][1][1]
link=[b for b in bl if names[b['state'][1]].startswith('create:redstone_link') and 'receiver=false' in names[b['state'][1]]][0]
P=lambda **k:(10,{a:(8,b.encode()) for a,b in k.items()})
r['palette'][1][1].append({'Name':(8,b'create_connected:linked_throttle_lever'),'Properties':P(face='floor',facing='south',inverted='true',powered='true')})
lever['state']=(3,len(r['palette'][1][1])-1); q=link['nbt'][1]; print({k:v for k,v in q.items()})
lever['nbt']=(10,{'id':(8,b'create_connected:linked_throttle_lever'),'State':(3,15),**{k:v for k,v in q.items() if k.startswith('Frequency')}}); bl.remove(link); nbtio.save(r,f'{W}/control.nbt')
s=copy.deepcopy(T['k2_steamer']); s['nbt']=f'{W}/control.nbt'; s['watch'][1]=dict(pos=p,path='state',name='block'); T['k2_control']=s
out={}
th=threading.Thread(target=lambda: out.update(B.trials(T,150))); th.start(); time.sleep(16)
for k in (1,2):
    print('--- links'); print(B.send(f'lab Links /root/lab/out/links{k}.txt',f'/root/lab/out/links{k}.txt')); time.sleep(9)
th.join()
for n in out:
    print(n,{k:v for k,v in out[n].items() if k in('failed','lost')}); print('   speed',[x['speed'] for x in out[n]['log']][::2]); print('   ',[x['watch'] for x in out[n]['log']][::8])
