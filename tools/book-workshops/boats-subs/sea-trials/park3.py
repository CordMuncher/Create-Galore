"""The steamer refitted with a Linked Analog Lever, and what it leaves where it was built."""
import sys; sys.path[:0]=['/root/lab','/root/lab/yard']
from park1 import *; import threading,time,shutil
# The Linked Analog Lever in place of the steamer's lever and link, printed at 15.
r=nbtio.load(f'{W}/control.nbt'); names=nbtio.states(r); i=[k for k,s in enumerate(names) if 'linked_throttle_lever' in s][0]
b=[b for b in r['blocks'][1][1] if b['state'][1]==i][0]; p=b['pos'][1][1]
r['palette'][1][1][i]={'Name':(8,b'create_connected:linked_analog_lever'),'Properties':(10,{'face':(8,b'floor'),'facing':(8,b'south'),'powered':(8,b'true')})}
b['nbt'][1]['id']=(8,b'create_connected:linked_analog_lever'); nbtio.save(r,f'{W}/analog.nbt')
s=dict(nbt=f'{W}/analog.nbt',draft=3,ticks=400,log=20,watch=[dict(pos=p,path='State',name='lever'),dict(pos=p,path='state',name='block')],do=[dict(op='fuel'),dict(t=120,op='nbt',pos=p,nbt='{State:0}')])
out={}; th=threading.Thread(target=lambda: out.update(B.trials({'k3_analog':s},90))); th.start(); time.sleep(9)
for k in (1,2): print(B.send(f'lab Links /root/lab/out/links{k}.txt',f'/root/lab/out/links{k}.txt')); time.sleep(7)
th.join(); o=out['k3_analog']; print({k:v for k,v in o.items() if k!='log'}); print([(x['t'],x['speed'],x['watch']['lever']) for x in o['log']][::3])
