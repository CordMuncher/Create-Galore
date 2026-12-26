from yard import *
def chart(names,out,cols=8,dy=0,step=3,az=25,el=25,**k):
    w={}
    for i,n in enumerate(names):
        x=(i%cols)*step; z=(i//cols)*step
        for j,m in enumerate(n if isinstance(n,(list,tuple)) else [n]):
            if m: w[(x,1+j,z)]=full(m)
    for x in range(-1,cols*step):
        for z in range(-1,(len(names)-1)//cols*step+2): w[(x,0,z)]='minecraft:smooth_quartz' if (x+z)%2 else 'minecraft:light_gray_concrete'
    sys.path.insert(0,'/root/lab/tools'); import mcr
    mcr.render(w,out,views=((az,el),),**k)
if __name__=='__main__':
    M='aeronauticswinds:mast[above=true,below=true,east=false,north=false,south=false,west=false]'
    chart([[M,M,M],'aeronauticswinds:yard[axis=x,negative=true,positive=true]',['aeronauticswinds:rudder[above=true,angle=2,below=false,facing=north]','create:shaft[axis=y]'],
     'aeronauticswinds:keel[above=true,aft=true,facing=north,fore=true,wide=false]',['oak_planks','oak_planks'],'create:red_valve_handle[facing=north]','red_wall_banner[facing=north]','create_high_seas:rudder[axis=y]',
     'create_high_seas:anchor[facing=north,grounded=false,has_cable=false]','create_high_seas:buoy[roped=false]','create_high_seas:wind_vane','simulated:steering_wheel[facing=north,on_floor=true]','simulated:steering_wheel[facing=north,on_floor=false]',
     'supplementaries:flag_red','supplementaries:rope','supplementaries:globe','supplementaries:awning_red','supplementaries:bunting','create:water_wheel[facing=east]','create:large_water_wheel[axis=x,extension=false]',
     'supplementaries:cannon','supplementaries:wind_vane','supplementaries:candle_holder','supplementaries:lunch_basket','supplementaries:sconce_wall','supplementaries:iron_gate','supplementaries:timber_frame','supplementaries:sack','supplementaries:hourglass','supplementaries:turn_table','supplementaries:crank','supplementaries:bellows'],'/root/lab/out/chart1.png',W=1600,H=900)
