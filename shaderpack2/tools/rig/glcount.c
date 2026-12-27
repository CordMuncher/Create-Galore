// Stands between the game and libGL (-Dorg.lwjgl.opengl.libname=<this>) and counts what the processor asks of the driver:
// draws, the draws inside a multi draw, programs, targets, uploads, dispatches, and how long those calls took. Read by the
// rig's control mod through glGetIntegerv(0x7AC0DE, int[16]).
#define _GNU_SOURCE
#include <dlfcn.h>
#include <stddef.h>
#include <string.h>
#include <time.h>
typedef unsigned U; typedef int I; typedef ptrdiff_t P; typedef const void *V;
enum { DRAWS, SUBS, PROGRAMS, TARGETS, UPLOADS, DISPATCHES, TEXTURES, UNIFORMS, VAOS, STATES, COPIES, PICTURES, N };
static unsigned count[N]; static long long inside; static void *gl;
static void *(*next)(const char *);
static long long now(void){struct timespec t;clock_gettime(CLOCK_MONOTONIC,&t);return t.tv_sec*1000000000LL+t.tv_nsec;}
static int idle; // the driver is asked for no picture (the order "idle on"): what is left is the processor's own time
#define IDLE(what) (what==DRAWS || what==DISPATCHES || what==PICTURES)
#define W(ret,name,params,args,what,subs) static ret (*r_##name) params; static ret w_##name params { \
  count[what]++; if (idle && IDLE(what)) { if (what==DRAWS) count[SUBS]+=(subs); return; } if (what==DRAWS) count[SUBS]+=(subs); long long t=now(); r_##name args; inside+=now()-t; }
W(void,glDrawArrays,(U m,I f,I c),(m,f,c),DRAWS,1)
W(void,glDrawElements,(U m,I c,U t_,V p),(m,c,t_,p),DRAWS,1)
W(void,glDrawRangeElements,(U m,U s,U e,I c,U t_,V p),(m,s,e,c,t_,p),DRAWS,1)
W(void,glDrawElementsBaseVertex,(U m,I c,U t_,V p,I b),(m,c,t_,p,b),DRAWS,1)
W(void,glDrawArraysInstanced,(U m,I f,I c,I n),(m,f,c,n),DRAWS,1)
W(void,glDrawElementsInstanced,(U m,I c,U t_,V p,I n),(m,c,t_,p,n),DRAWS,1)
W(void,glDrawElementsInstancedBaseVertex,(U m,I c,U t_,V p,I n,I b),(m,c,t_,p,n,b),DRAWS,1)
W(void,glDrawElementsInstancedBaseInstance,(U m,I c,U t_,V p,I n,U b),(m,c,t_,p,n,b),DRAWS,1)
W(void,glDrawElementsInstancedBaseVertexBaseInstance,(U m,I c,U t_,V p,I n,I b,U q),(m,c,t_,p,n,b,q),DRAWS,1)
W(void,glDrawElementsIndirect,(U m,U t_,V p),(m,t_,p),DRAWS,1)
W(void,glMultiDrawArrays,(U m,V f,V c,I n),(m,f,c,n),DRAWS,n)
W(void,glMultiDrawElements,(U m,V c,U t_,V p,I n),(m,c,t_,p,n),DRAWS,n)
W(void,glMultiDrawElementsBaseVertex,(U m,V c,U t_,V p,I n,V b),(m,c,t_,p,n,b),DRAWS,n)
W(void,glMultiDrawElementsIndirect,(U m,U t_,V p,I n,I s),(m,t_,p,n,s),DRAWS,n)
W(void,glMultiDrawArraysIndirect,(U m,V p,I n,I s),(m,p,n,s),DRAWS,n)
W(void,glUseProgram,(U p),(p),PROGRAMS,0)
W(void,glBindFramebuffer,(U t_,U f),(t_,f),TARGETS,0)
W(void,glDispatchCompute,(U x,U y,U z),(x,y,z),DISPATCHES,0)
W(void,glDispatchComputeIndirect,(P p),(p),DISPATCHES,0)
W(void,glBufferData,(U t_,P s,V d,U u),(t_,s,d,u),UPLOADS,0)
W(void,glBufferSubData,(U t_,P o,P s,V d),(t_,o,s,d),UPLOADS,0)
W(void,glNamedBufferSubData,(U t_,P o,P s,V d),(t_,o,s,d),UPLOADS,0)
W(void,glNamedBufferData,(U t_,P s,V d,U u),(t_,s,d,u),UPLOADS,0)
W(void,glBindTexture,(U t_,U n),(t_,n),TEXTURES,0)
W(void,glBindTextureUnit,(U t_,U n),(t_,n),TEXTURES,0)
W(void,glUniformMatrix4fv,(I l,I c,unsigned char t_,V p),(l,c,t_,p),UNIFORMS,0)
W(void,glUniform1i,(I l,I a),(l,a),UNIFORMS,0)
W(void,glUniform3fv,(I l,I c,V p),(l,c,p),UNIFORMS,0)
W(void,glUniform4fv,(I l,I c,V p),(l,c,p),UNIFORMS,0)
W(void,glBindVertexArray,(U a),(a),VAOS,0)
W(void,glClear,(U m),(m),PICTURES,0)
W(void,glMemoryBarrier,(U m),(m),PICTURES,0)
// (Copies, uploads of textures and mapped buffers: in software they wait for the picture.)
W(void,glBlitFramebuffer,(I a,I b,I c,I d,I e,I f,I g,I h,U m,U n),(a,b,c,d,e,f,g,h,m,n),PICTURES,0)
W(void,glBlitNamedFramebuffer,(U r,U s,I a,I b,I c,I d,I e,I f,I g,I h,U m,U n),(r,s,a,b,c,d,e,f,g,h,m,n),PICTURES,0)
W(void,glCopyImageSubData,(U a,U b,I c,I d,I e,I f,U g,U h,I i,I j,I k,I l,I m,I n,I o),(a,b,c,d,e,f,g,h,i,j,k,l,m,n,o),PICTURES,0)
W(void,glCopyTexSubImage2D,(U a,I b,I c,I d,I e,I f,I g,I h),(a,b,c,d,e,f,g,h),PICTURES,0)
W(void,glCopyTextureSubImage2D,(U a,I b,I c,I d,I e,I f,I g,I h),(a,b,c,d,e,f,g,h),PICTURES,0)
W(void,glCopyTexImage2D,(U a,I b,U c,I d,I e,I f,I g,I h),(a,b,c,d,e,f,g,h),COPIES,0)
W(void,glTexSubImage2D,(U a,I b,I c,I d,I e,I f,U g,U h,V i),(a,b,c,d,e,f,g,h,i),COPIES,0)
W(void,glTexSubImage3D,(U a,I b,I c,I d,I e,I f,I g,I h,U i,U j,V k),(a,b,c,d,e,f,g,h,i,j,k),COPIES,0)
W(void,glGenerateMipmap,(U a),(a),PICTURES,0)
W(void,glGenerateTextureMipmap,(U a),(a),PICTURES,0)
W(void,glClearTexImage,(U a,I b,U c,U d,V e),(a,b,c,d,e),PICTURES,0)
W(void,glClearBufferfv,(U a,I b,V c),(a,b,c),PICTURES,0)
W(void,glClearBufferSubData,(U a,U b,P c,P d,U e,U f,V g),(a,b,c,d,e,f,g),STATES,0)
W(void,glCopyBufferSubData,(U a,U b,P c,P d,P e),(a,b,c,d,e),UPLOADS,0)
W(void,glCopyNamedBufferSubData,(U a,U b,P c,P d,P e),(a,b,c,d,e),UPLOADS,0)
W(void,glBeginQuery,(U a,U b),(a,b),STATES,0)
W(void,glEndQuery,(U a),(a),STATES,0)
W(void,glQueryCounter,(U a,U b),(a,b),STATES,0)
W(void,glReadPixels,(I a,I b,I c,I d,U e,U f,void*g),(a,b,c,d,e,f,g),COPIES,0)
W(void,glFinish,(void),(),PICTURES,0)
W(void,glFlush,(void),(),PICTURES,0)
// (These answer; only their time is kept, as in software it is the picture being drawn.)
static U (*r_wait)(void*,U,unsigned long long); static U w_wait(void*s,U f,unsigned long long n){long long t=now();U a=r_wait(s,f,n);inside+=now()-t;return a;}
static void *(*r_map)(U,P,P,U); static void *w_map(U a,P b,P c,U d){count[UPLOADS]++;long long t=now();void*r=r_map(a,b,c,d);inside+=now()-t;return r;}
static unsigned char (*r_unmap)(U); static unsigned char w_unmap(U a){long long t=now();unsigned char r=r_unmap(a);inside+=now()-t;return r;}
static void (*r_result)(U,U,void*); static void w_result(U a,U b,void*c){long long t=now();r_result(a,b,c);inside+=now()-t;}
static void (*r_get)(U,I*); static void w_get(U n,I*out){ if(n==0x7AC0DF||n==0x7AC0E0){idle=n==0x7AC0DF;return;} if(n==0x7AC0DE){for(int i=0;i<N;i++)out[i]=count[i];out[14]=(I)(inside/1000%1000000000LL);out[15]=1;return;} r_get(n,out);}
struct { const char*n; void*w; void**r; } table[]={
#define T(name) {#name,(void*)w_##name,(void**)&r_##name},
T(glDrawArrays)T(glDrawElements)T(glDrawRangeElements)T(glDrawElementsBaseVertex)T(glDrawArraysInstanced)T(glDrawElementsInstanced)
T(glDrawElementsInstancedBaseVertex)T(glDrawElementsInstancedBaseInstance)T(glDrawElementsInstancedBaseVertexBaseInstance)
T(glDrawElementsIndirect)T(glMultiDrawArrays)T(glMultiDrawElements)T(glMultiDrawElementsBaseVertex)T(glMultiDrawElementsIndirect)
T(glMultiDrawArraysIndirect)T(glUseProgram)T(glBindFramebuffer)T(glDispatchCompute)T(glDispatchComputeIndirect)T(glBufferData)
T(glBufferSubData)T(glNamedBufferSubData)T(glNamedBufferData)T(glBindTexture)T(glBindTextureUnit)T(glUniformMatrix4fv)T(glUniform1i)
T(glUniform3fv)T(glUniform4fv)T(glBindVertexArray)T(glClear)T(glMemoryBarrier)T(glFinish)T(glFlush)T(glBlitFramebuffer)T(glBlitNamedFramebuffer)T(glCopyImageSubData)T(glCopyTexSubImage2D)
T(glCopyTextureSubImage2D)T(glCopyTexImage2D)T(glTexSubImage2D)T(glTexSubImage3D)T(glGenerateMipmap)T(glGenerateTextureMipmap)T(glClearTexImage)T(glClearBufferfv)
T(glClearBufferSubData)T(glCopyBufferSubData)T(glCopyNamedBufferSubData)T(glBeginQuery)T(glEndQuery)T(glQueryCounter)T(glReadPixels)
{"glClientWaitSync",(void*)w_wait,(void**)&r_wait},{"glMapBufferRange",(void*)w_map,(void**)&r_map},{"glUnmapBuffer",(void*)w_unmap,(void**)&r_unmap},
{"glGetQueryObjectui64v",(void*)w_result,(void**)&r_result},{"glGetIntegerv",(void*)w_get,(void**)&r_get},{0,0,0}};
static void start(void){ if(!gl){gl=dlopen("libGL.so.1",RTLD_NOW|RTLD_GLOBAL);next=dlsym(gl,"glXGetProcAddressARB");} }
void *glXGetProcAddress(const char*n){ start(); void*a=next(n);
  for(int i=0;table[i].n;i++) if(a&&!strcmp(n,table[i].n)){*table[i].r=a;return table[i].w;}
  return a; }
void *glXGetProcAddressARB(const char*n){return glXGetProcAddress(n);}
