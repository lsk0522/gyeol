import android.opengl.*;
import java.nio.*;
public class T {
  static String VS="#version 300 es\nuniform bool toScreen;\nout highp vec2 place;\nvoid main(){ place = vec2(gl_VertexID & 1, gl_VertexID >> 1); vec2 corner = place*2.0-1.0; gl_Position = vec4(corner.x, toScreen ? -corner.y : corner.y, 0.0, 1.0); }\n";
  static String FS;
  static EGLDisplay d; static EGLConfig cfg;
  static int tex(int slot,int min){int[] id=new int[1];GLES30.glGenTextures(1,id,0);GLES30.glActiveTexture(GLES30.GL_TEXTURE0+slot);GLES30.glBindTexture(3553,id[0]);
    GLES30.glTexParameteri(3553,10241,min);GLES30.glTexParameteri(3553,10240,9729);GLES30.glTexParameteri(3553,10242,33071);GLES30.glTexParameteri(3553,10243,33071);return id[0];}
  static void frag(int p,String n,float a,float b,float c,int k){int l=GLES30.glGetUniformLocation(p,n); if(l<0)System.out.println("no "+n); if(k==3)GLES30.glUniform3f(l,a,b,c); else GLES30.glUniform2f(l,a,b);}
  
  static class G { EGLContext c; EGLSurface s; } static final ThreadLocal<G> own=ThreadLocal.withInitial(G::new);
  static void open(){ G g=own.get(); g.c=EGL14.eglCreateContext(d,cfg,EGL14.EGL_NO_CONTEXT,new int[]{0x3098,3,0x3038},0);
    g.s=EGL14.eglCreatePbufferSurface(d,cfg,new int[]{0x3057,1,0x3056,1,0x3038},0);
    if(!EGL14.eglMakeCurrent(d,g.s,g.s,g.c))System.out.println("no current"); }
  static void close(){ G g=own.get(); EGL14.eglMakeCurrent(d,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT);EGL14.eglDestroySurface(d,g.s);EGL14.eglDestroyContext(d,g.c);EGL14.eglReleaseThread(); }
  static String e(){ return "0x"+Integer.toHexString(GLES30.glGetError()); }
  static int get(int n){ int[] v=new int[1]; GLES30.glGetIntegerv(n,v,0); return v[0]; }
  static ByteBuffer read(){ ByteBuffer q=ByteBuffer.allocateDirect(1280);GLES30.glReadPixels(0,100,320,1,6408,5121,q);return q; }
  static String told(ByteBuffer q){ java.util.TreeMap<String,Integer> m=new java.util.TreeMap<>(); for(int i=0;i<320;i++)m.merge(Integer.toHexString(q.getInt(i*4)),1,Integer::sum); return m.toString(); }
  static boolean draw(float tilt,int i,ByteBuffer photo,ByteBuffer near){
    int[] fb=new int[1];GLES30.glGenFramebuffers(1,fb,0);
    int p=GLES30.glCreateProgram();
    int[] t={35633,35632};String[] src={VS,FS};int[] shs=new int[2];
    for(int k=0;k<2;k++){int sh=GLES30.glCreateShader(t[k]);shs[k]=sh;GLES30.glShaderSource(sh,src[k]);GLES30.glCompileShader(sh);GLES30.glAttachShader(p,sh);}
    GLES30.glLinkProgram(p);int[] st=new int[1];GLES30.glGetProgramiv(p,35714,st,0);if(st[0]==0)System.out.println("link "+GLES30.glGetProgramInfoLog(p));
    GLES30.glUseProgram(p);GLES30.glUniform1i(GLES30.glGetUniformLocation(p,"nearness"),1);GLES30.glUniform1i(GLES30.glGetUniformLocation(p,"toScreen"),1);
    int a=tex(0,9987);photo.rewind();GLES30.glTexImage2D(3553,0,6408,320,200,0,6408,5121,photo);GLES30.glGenerateMipmap(3553);
    int b=tex(1,9729);near.rewind();GLES30.glPixelStorei(3317,1);GLES30.glTexImage2D(3553,0,33321,320,200,0,6403,5121,near);
    GLES30.glActiveTexture(GLES30.GL_TEXTURE5);int[] tx=new int[1];GLES30.glGenTextures(1,tx,0);GLES30.glBindTexture(3553,tx[0]);
    GLES30.glTexStorage2D(3553,1,GLES30.GL_RGBA8,320,200);
    GLES30.glBindFramebuffer(36160,fb[0]);GLES30.glFramebufferTexture2D(36160,36064,3553,tx[0],0);
    GLES30.glClearColor(0,1,0,1);GLES30.glClear(16384);
    GLES30.glViewport(0,0,320,200);
    frag(p,"view",.5f,.5f,1f,3);frag(p,"pixel",1f/320,1f/200,0,2);frag(p,"tilt",tilt,0,0,2);
    GLES30.glDrawArrays(5,0,4);String e1=e();
    ByteBuffer px=read();String e2=e();
    String seen=told(px);boolean ok=e1.equals("0x0")&&e2.equals("0x0")&&seen.contains("ffffffff");
    if(!ok){
      StringBuilder o=new StringBuilder("BAD "+i+" tilt "+tilt+" draw "+e1+" read "+e2+" "+seen);
      o.append("\n  names fb "+fb[0]+" prog "+p+" tex "+a+","+b+","+tx[0]);
      o.append("\n  status "+Integer.toHexString(GLES30.glCheckFramebufferStatus(36160))+" "+e());
      o.append(" readFb "+get(36010)+" drawFb "+get(36006)+" program "+get(35725)+" pack "+get(35053)+" samples "+get(32937)+" "+e());
      o.append("\n  isProgram "+GLES30.glIsProgram(p)+" isFb "+GLES30.glIsFramebuffer(fb[0])+" isTex "+GLES30.glIsTexture(a)+GLES30.glIsTexture(b)+GLES30.glIsTexture(tx[0])+" "+e());
      o.append("\n  read again "+told(read())+" "+e());
      GLES30.glClearColor(0,0,1,1);GLES30.glClear(16384);o.append("\n  cleared "+e()+" "+told(read())+" "+e());
      GLES30.glDrawArrays(5,0,4);o.append("\n  drawn "+e()+" "+told(read())+" "+e());
      GLES30.glUseProgram(p);o.append("\n  useProgram "+e());GLES30.glDrawArrays(5,0,4);o.append(" drawn "+e()+" "+told(read())+" "+e());
      try{Thread.sleep(300);}catch(Exception x){}
      o.append("\n  later "+told(read())+" "+e()+" egl "+Integer.toHexString(EGL14.eglGetError()));
      System.out.println(o);
    }
    GLES30.glBindFramebuffer(36160,0);GLES30.glUseProgram(0);
    if(tidy){GLES30.glDeleteTextures(3,new int[]{a,b,tx[0]},0);GLES30.glDeleteFramebuffers(1,fb,0);GLES30.glDeleteProgram(p);GLES30.glDeleteShader(shs[0]);GLES30.glDeleteShader(shs[1]);}
    return ok;
  }
  static boolean tidy;
  public static void main(String[] a)throws Exception{
    FS=new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("/data/local/tmp/motion.frag")));
    d=EGL14.eglGetDisplay(0);int[] v=new int[2];System.out.println("init "+EGL14.eglInitialize(d,v,0,v,1));
    EGLConfig[] cs=new EGLConfig[1];EGL14.eglChooseConfig(d,new int[]{0x3040,0x40,0x3033,5,0x3024,8,0x3023,8,0x3022,8,0x3021,8,0x3038},0,cs,0,1,new int[1],0);cfg=cs[0];
    ByteBuffer photo=ByteBuffer.allocateDirect(320*200*4),near=ByteBuffer.allocateDirect(320*200);
    for(int i=0;i<64000;i++){int x=i%320;boolean r=x>=80&&x<90,b=x>=240&&x<250;photo.put((byte)(b?0:255)).put((byte)(r||b?0:255)).put((byte)(r?0:255)).put((byte)255);near.put((byte)(x>=60&&x<=110?255:0));}
    int n=Integer.parseInt(a[1]);
    // left: other threads end without closing their context, like those of a PhotoEngine that nobody closed.
    // closed: the same threads close it first. alone: no other threads.
    for(String mode:a[0].split(",")){
      tidy=false; int bad=0,i=0;long t0=System.currentTimeMillis();
      final java.util.concurrent.atomic.AtomicInteger badThere=new java.util.concurrent.atomic.AtomicInteger();
      for(;i<n&&System.currentTimeMillis()-t0<150000;i++){
        final boolean closes=mode.equals("closed"); Thread th=null;
        if(!mode.equals("alone")){
          final ByteBuffer p2=photo.duplicate(),n2=near.duplicate(); final int k=i;
          th=new Thread(){public void run(){ open(); if(!draw(0f,1000000+k,p2,n2))badThere.incrementAndGet(); if(closes)close(); }};
          th.start();
        }
        open(); if(!draw(i%2==0?0f:.06f,i,photo,near))bad++; close();
        if(th!=null)th.join();
      }
      System.out.println("RESULT "+mode+": "+bad+" bad of "+i+", "+badThere+" bad in other threads, in "+(System.currentTimeMillis()-t0)/1000+" s");
    }
  }
}
