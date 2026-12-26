"""Does a ship stay parked after fuelling? The five with a Throttle Lever, saved as build_model saves it and with the lever at stop."""
import sys; sys.path[:0]=['/root/lab','/root/lab/yard']
import nbtio, os, json
from sub import *; import book as B
S='/mnt/project-files/book-workshops/boats-subs/schematics'; W='/root/lab/out/park'; os.makedirs(W,exist_ok=True)
D=dict(steamer=3,explorer=5,nautilus=5,uboat=5,whale=5)
r=nbtio.load(f'{S}/steamer.nbt'); nbtio.save(r,f'{W}/rt.nbt'); assert nbtio.load(f'{W}/rt.nbt')==r
def spec(n,parked,do,ticks):
    r=nbtio.load(f'{S}/{n}.nbt'); names=nbtio.states(r); lever=link=None
    for b in r['blocks'][1][1]:
        s=names[b['state'][1]]; p=b['pos'][1][1]
        if 'throttle_lever' in s: lever=p
    links=[(b['pos'][1][1],names[b['state'][1]]) for b in r['blocks'][1][1] if names[b['state'][1]].startswith('create:redstone_link')]
    link=[p for p,s in links if 'receiver=false' in s and sum(abs(a-c) for a,c in zip(p,lever))==1][0]
    rec=[p for p,s in links if 'receiver=true' in s][0]
    if parked: assert nbtio.park(r)==1
    f=f'{W}/{n}{"_p" if parked else ""}.nbt'; nbtio.save(r,f)
    return dict(nbt=f,draft=D[n],ticks=ticks,log=20,watch=[dict(pos=lever,path='State',name='lever'),dict(pos=link,path='Transmit',name='sends'),dict(pos=rec,path='Receive',name='gets')],do=do)
if __name__=='__main__':
    T={}
    for n in D: T['k_'+n]=spec(n,False,[dict(op='fuel')],240); T['kp_'+n]=spec(n,True,[dict(op='fuel')],240)
    r=B.trials(T,140)
    print(B.send('lab Links /root/lab/out/links.txt','/root/lab/out/links.txt'))
    for n in r:
        print(n,{k:v for k,v in r[n].items() if k in('failed','lost','mass')}); print('   speed',[x['speed'] for x in r[n]['log']][::2]); print('   ',r[n]['log'][0].get('watch') if r[n]['log'] else '',r[n]['log'][-1].get('watch') if r[n]['log'] else '')
