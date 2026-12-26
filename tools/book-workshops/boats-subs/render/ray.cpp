// Small CPU ray tracer for Minecraft model quads. ray scene.bin out.ppm
// scene: header ints/floats, textures (RGBA8), quads (p0,e1,e2, uv0,uv1,uv2, tex, tint, flags)
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <cmath>
#include <vector>
#include <algorithm>
#include <thread>
#include <atomic>
#include <cstdint>
using namespace std;
struct V{float x,y,z;V(float a=0,float b=0,float c=0):x(a),y(b),z(c){}
V operator+(V o)const{return V(x+o.x,y+o.y,z+o.z);}V operator-(V o)const{return V(x-o.x,y-o.y,z-o.z);}
V operator*(float s)const{return V(x*s,y*s,z*s);}V operator*(V o)const{return V(x*o.x,y*o.y,z*o.z);}};
static inline float dot(V a,V b){return a.x*b.x+a.y*b.y+a.z*b.z;}
static inline V cross(V a,V b){return V(a.y*b.z-a.z*b.y,a.z*b.x-a.x*b.z,a.x*b.y-a.y*b.x);}
static inline V norm(V a){return a*(1/sqrtf(dot(a,a)+1e-20f));}
struct Tex{int w,h;vector<uint8_t>d;};
struct Quad{V p,a,b;float uv[6];int tex;V tint;int flags;V n;V g[2];float gg[2];}; // flags 1=water 2=emissive 4=tri(cut a+b>1)
struct Node{V lo,hi;int l,r,s,c;};
vector<Tex>T;vector<Quad>Q;vector<Node>N;vector<int>I;
static void setup(Quad&q){V n=cross(q.a,q.b);q.n=norm(n);float aa=dot(q.a,q.a),bb=dot(q.b,q.b),ab=dot(q.a,q.b),d=aa*bb-ab*ab;if(fabs(d)<1e-12)d=1e-12;
 q.g[0]=(q.a*bb-q.b*ab)*(1/d);q.g[1]=(q.b*aa-q.a*ab)*(1/d);q.gg[0]=dot(q.g[0],q.p);q.gg[1]=dot(q.g[1],q.p);}
static void bnd(const Quad&q,V&lo,V&hi){V c[4]={q.p,q.p+q.a,q.p+q.b,q.p+q.a+q.b};for(auto&v:c){lo=V(min(lo.x,v.x),min(lo.y,v.y),min(lo.z,v.z));hi=V(max(hi.x,v.x),max(hi.y,v.y),max(hi.z,v.z));}}
static int build(int s,int e){Node n;n.lo=V(1e9,1e9,1e9);n.hi=V(-1e9,-1e9,-1e9);V cl(1e9,1e9,1e9),ch(-1e9,-1e9,-1e9);
 for(int i=s;i<e;i++){bnd(Q[I[i]],n.lo,n.hi);V c=Q[I[i]].p+(Q[I[i]].a+Q[I[i]].b)*.5f;cl=V(min(cl.x,c.x),min(cl.y,c.y),min(cl.z,c.z));ch=V(max(ch.x,c.x),max(ch.y,c.y),max(ch.z,c.z));}
 n.lo=n.lo-V(1e-4,1e-4,1e-4);n.hi=n.hi+V(1e-4,1e-4,1e-4);n.s=s;n.c=e-s;n.l=n.r=-1;int id=N.size();N.push_back(n);
 if(e-s>4){V d=ch-cl;int ax=d.x>d.y?(d.x>d.z?0:2):(d.y>d.z?1:2);int m=(s+e)/2;
  auto k=[&](int i){V c=Q[i].p+(Q[i].a+Q[i].b)*.5f;return ax==0?c.x:ax==1?c.y:c.z;};
  nth_element(I.begin()+s,I.begin()+m,I.begin()+e,[&](int a,int b){return k(a)<k(b);});
  int l=build(s,m),r=build(m,e);N[id].l=l;N[id].r=r;N[id].c=0;}
 return id;}
struct Hit{float t;int q;float u,v;float rgba[4];};
static inline void samp(const Quad&q,float a,float b,float*o){const Tex&t=T[q.tex];float u=q.uv[0]+a*(q.uv[2]-q.uv[0])+b*(q.uv[4]-q.uv[0]),v=q.uv[1]+a*(q.uv[3]-q.uv[1])+b*(q.uv[5]-q.uv[1]);
 int x=(int)floorf(u*t.w),y=(int)floorf(v*t.h);x=min(max(x,0),t.w-1);y=min(max(y,0),t.h-1);const uint8_t*p=&t.d[(y*t.w+x)*4];
 for(int i=0;i<3;i++){float c=p[i]/255.f;o[i]=c*c*(0.305306f*c*1.0f+0.682171f)+0.012522878f*c;}o[3]=p[3]/255.f;o[0]*=q.tint.x;o[1]*=q.tint.y;o[2]*=q.tint.z;}
static bool trace(V o,V d,float tmax,Hit&h,int skip){V inv(1/(fabs(d.x)<1e-9?1e-9f:d.x),1/(fabs(d.y)<1e-9?1e-9f:d.y),1/(fabs(d.z)<1e-9?1e-9f:d.z));int st[64],sp=0;st[sp++]=0;h.t=tmax;h.q=-1;
 while(sp){Node&n=N[st[--sp]];float x0=(n.lo.x-o.x)*inv.x,x1=(n.hi.x-o.x)*inv.x,y0=(n.lo.y-o.y)*inv.y,y1=(n.hi.y-o.y)*inv.y,z0=(n.lo.z-o.z)*inv.z,z1=(n.hi.z-o.z)*inv.z;
  float a=max(max(min(x0,x1),min(y0,y1)),max(min(z0,z1),0.f)),b=min(min(max(x0,x1),max(y0,y1)),min(max(z0,z1),h.t));if(a>b)continue;
  if(n.l>=0){st[sp++]=n.l;st[sp++]=n.r;continue;}
  for(int i=n.s;i<n.s+n.c;i++){Quad&q=Q[I[i]];if(I[i]==skip)continue;float dn=dot(q.n,d);if(fabs(dn)<1e-8)continue;float t=dot(q.p-o,q.n)/dn;if(t<=1e-4||t>=h.t)continue;
   V p=o+d*t;float u=dot(q.g[0],p)-q.gg[0],v=dot(q.g[1],p)-q.gg[1];if(u<0||v<0||u>1||v>1)continue;if((q.flags&4)&&u+v>1)continue;
   float c[4];samp(q,u,v,c);if(c[3]<.1f)continue;h.t=t;h.q=I[i];h.u=u;h.v=v;memcpy(h.rgba,c,16);}}
 return h.q>=0;}
static V SUN=norm(V(.55f,.8f,.32f)),SUNC(2.6f,2.4f,2.05f);static float ambient=1;
static V sky(V d){float t=max(0.f,d.y);V z(.32f,.55f,.95f),h(.78f,.87f,.95f);float k=powf(1-t,3);return z*(1-k)+h*k;}
static uint32_t rs(uint32_t&s){s^=s<<13;s^=s>>17;s^=s<<5;return s;}static float rf(uint32_t&s){return (rs(s)>>8)/16777216.f;}
static V shadow(V p,V n){V o=p+n*1e-3f,tr(1,1,1);float left=1e6;for(int k=0;k<8;k++){Hit h;if(!trace(o,SUN,left,h,-1))return tr;if(h.rgba[3]>.95f)return V(0,0,0);
  float a=h.rgba[3];tr=tr*(V(h.rgba[0],h.rgba[1],h.rgba[2])*a*.8f+V(1,1,1)*(1-a*.8f));o=o+SUN*(h.t+1e-3f);}return V(0,0,0);}
static V hemi(V n,uint32_t&s){float r1=rf(s)*6.2831853f,r2=rf(s),r=sqrtf(r2);V u=norm(fabs(n.x)>.5f?cross(V(0,1,0),n):cross(V(1,0,0),n)),v=cross(n,u);return norm(u*(cosf(r1)*r)+v*(sinf(r1)*r)+n*sqrtf(1-r2));}
static V shade(V o,V d,int depth,uint32_t&s){V acc(0,0,0),thr(1,1,1);
 for(int k=0;k<12;k++){Hit h;if(!trace(o,d,1e6,h,-1)){return acc+thr*sky(d);}
  Quad&q=Q[h.q];V p=o+d*h.t,n=dot(q.n,d)<0?q.n:q.n*-1;V c(h.rgba[0],h.rgba[1],h.rgba[2]);float a=h.rgba[3]>.95f?1:h.rgba[3];
  if(q.flags&1){V r=d-n*(2*dot(d,n));float f=.03f+.5f*powf(1-fabs(dot(d,n)),5);if(depth==0){acc=acc+thr*shade(p+n*1e-3f,r,2,s)*f;}else acc=acc+thr*sky(r)*f;
   V body=V(.012f,.075f,.13f);float dep=.38f;acc=acc+thr*body*(1-f)*dep*2.2f;thr=thr*V(.45f,.62f,.70f)*(1-f)*(1-dep)*1.45f;o=p+d*1e-3f;continue;}
  V L(0,0,0);
  if(q.flags&2)L=V(2.2f,2.f,1.7f);else{
   float nl=dot(n,SUN);if(nl>0)L=L+SUNC*shadow(p,n)*nl;
   if(depth<2){V b=hemi(n,s);if(depth==0)L=L+shade(p+n*1e-3f,b,depth+1,s);else{Hit g;if(!trace(p+n*1e-3f,b,6,g,-1))L=L+sky(b);else L=L+V(.10f,.10f,.10f);}}else L=L+sky(n)*.5f;
  }
  acc=acc+thr*c*L*a;if(a>=1)return acc;thr=thr*(V(1,1,1)*(1-a));o=p+d*1e-3f;}
 return acc;}
static float aces(float x){x*=.62f;return min(1.f,max(0.f,(x*(2.51f*x+.03f))/(x*(2.43f*x+.59f)+.14f)));}
int main(int c,char**v){FILE*f=fopen(v[1],"rb");int H[4];float C[16];if(fread(H,4,4,f)!=4)return 1;if(fread(C,4,16,f)!=16)return 1;int W=H[0],Ht=H[1],spp=H[2];
 int nt;fread(&nt,4,1,f);T.resize(nt);for(auto&t:T){fread(&t.w,4,1,f);fread(&t.h,4,1,f);t.d.resize(t.w*t.h*4);fread(t.d.data(),1,t.d.size(),f);}
 int nq;fread(&nq,4,1,f);Q.resize(nq);for(auto&q:Q){float b[18];int m[2];fread(b,4,18,f);fread(m,4,2,f);q.p=V(b[0],b[1],b[2]);q.a=V(b[3],b[4],b[5]);q.b=V(b[6],b[7],b[8]);memcpy(q.uv,b+9,24);q.tint=V(b[15],b[16],b[17]);q.tex=m[0];q.flags=m[1];setup(q);}
 fclose(f);I.resize(nq);for(int i=0;i<nq;i++)I[i]=i;N.reserve(nq*2);build(0,nq);
 V eye(C[0],C[1],C[2]),fw(C[3],C[4],C[5]),rt(C[6],C[7],C[8]),up(C[9],C[10],C[11]);float hw=C[12],hh=C[13];bool ortho=C[14]>0;if(H[3])SUN=norm(V(-SUN.x,SUN.y,-SUN.z));
 vector<uint8_t>out(W*Ht*3);atomic<int>row(0);auto work=[&]{int y;while((y=row++)<Ht)for(int x=0;x<W;x++){uint32_t s=(y*73856093u)^(x*19349663u)^0x9e3779b9u;rs(s);rs(s);V a(0,0,0);
   for(int k=0;k<spp;k++){float px=((x+rf(s))/W*2-1)*hw,py=(1-(y+rf(s))/Ht*2)*hh;V o,d;if(ortho){o=eye+rt*px+up*py;d=fw;}else{o=eye;d=norm(fw+rt*px+up*py);}V l=shade(o,d,0,s);a=a+V(min(l.x,8.f),min(l.y,8.f),min(l.z,8.f));}
   float r[3]={a.x/spp,a.y/spp,a.z/spp};for(int i=0;i<3;i++)out[(y*W+x)*3+i]=(uint8_t)(255*powf(aces(r[i]),1/2.2f)+.5f);}};
 vector<thread>th;for(int i=0;i<4;i++)th.emplace_back(work);for(auto&t:th)t.join();
 f=fopen(v[2],"wb");fprintf(f,"P6\n%d %d\n255\n",W,Ht);fwrite(out.data(),1,out.size(),f);fclose(f);}
