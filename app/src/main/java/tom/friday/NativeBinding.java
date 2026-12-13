package tom.friday;
import android.content.*;
import android.os.*;
import java.util.concurrent.*;

final class NativeBinding implements AutoCloseable {
    static final String CORE="com.google.assistant.libs.IAssistantUiClient";
    static final String MEDIA="com.google.assistant.IAssistantService";
    static final String CAST="com.google.android.apps.cast.ICastManager";
    private final Context ctx;
    private final CountDownLatch ready=new CountDownLatch(1);
    private volatile IBinder binder;
    private boolean bound;
    private final ServiceConnection connection=new ServiceConnection(){
        public void onServiceConnected(ComponentName n,IBinder b){binder=b;ready.countDown();}
        public void onServiceDisconnected(ComponentName n){binder=null;ready.countDown();}
        public void onNullBinding(ComponentName n){ready.countDown();}
        public void onBindingDied(ComponentName n){binder=null;ready.countDown();}
    };
    private NativeBinding(Context c){ctx=c.getApplicationContext();}
    static NativeBinding core(Context c)throws Exception{return open(c,"com.google.assistant.core","com.google.assistant.core.AssistantCoreService",CORE);}
    static NativeBinding media(Context c)throws Exception{return open(c,"com.google.android.apps.mediashell","com.google.assistant.AssistantService",MEDIA);}
    static NativeBinding cast(Context c)throws Exception{return open(c,"com.google.android.apps.mediashell","com.google.android.apps.cast.manager.CastManagerService",CAST,4000);}
    static NativeBinding open(Context c,String pkg,String cls,String expected)throws Exception{return open(c,pkg,cls,expected,2500);}
    private static NativeBinding open(Context c,String pkg,String cls,String expected,int timeoutMs)throws Exception{
        NativeBinding n=new NativeBinding(c);
        try{
            n.bound=n.ctx.bindService(new Intent().setClassName(pkg,cls),n.connection,Context.BIND_AUTO_CREATE);
            if(!n.bound||!n.ready.await(timeoutMs,TimeUnit.MILLISECONDS)||n.binder==null||!expected.equals(n.binder.getInterfaceDescriptor()))throw new RemoteException("Service unavailable");
            return n;
        }catch(Exception e){n.close();throw e;}
    }
    interface Writer{void write(Parcel p);}
    Parcel invoke(String desc,int code,Writer writer)throws Exception{
        IBinder b=binder;
        if(b==null||!desc.equals(b.getInterfaceDescriptor()))throw new RemoteException("Wrong descriptor");
        Parcel data=Parcel.obtain(),reply=Parcel.obtain();
        try{data.writeInterfaceToken(desc);if(writer!=null)writer.write(data);
            if(!b.transact(code,data,reply,0))throw new RemoteException("Unhandled");
            reply.readException();return reply;
        }catch(Exception e){reply.recycle();throw e;}finally{data.recycle();}
    }
    int integer(String desc,int code)throws Exception{Parcel p=invoke(desc,code,null);try{return p.readInt();}finally{p.recycle();}}
    double decimal(String desc,int code)throws Exception{Parcel p=invoke(desc,code,null);try{return p.readDouble();}finally{p.recycle();}}
    boolean bool(String desc,int code)throws Exception{return bool(desc,code,null);}
    boolean bool(String desc,int code,Writer w)throws Exception{Parcel p=invoke(desc,code,w);try{return p.readInt()!=0;}finally{p.recycle();}}
    String string(String desc,int code)throws Exception{Parcel p=invoke(desc,code,null);try{return p.readString();}finally{p.recycle();}}
    void call(String desc,int code,Writer w)throws Exception{Parcel p=invoke(desc,code,w);p.recycle();}
    public void close(){if(bound){bound=false;try{ctx.unbindService(connection);}catch(Exception ignored){}}binder=null;}
}
