package tom.friday;

import android.content.*;
import android.os.*;
import org.json.JSONObject;
import java.util.concurrent.*;

final class TimedBridgeClient {
    static synchronized JSONObject execute(Context ctx,String name,JSONObject args)throws Exception{
        CountDownLatch connected=new CountDownLatch(1),finished=new CountDownLatch(1);
        IBinder[] target=new IBinder[1];String[] result=new String[1];
        ServiceConnection c=new ServiceConnection(){
            public void onServiceConnected(ComponentName n,IBinder b){target[0]=b;connected.countDown();}
            public void onServiceDisconnected(ComponentName n){connected.countDown();finished.countDown();}
            public void onNullBinding(ComponentName n){connected.countDown();}
            public void onBindingDied(ComponentName n){connected.countDown();finished.countDown();}
        };
        Messenger response=new Messenger(new Handler(Looper.getMainLooper(),m->{result[0]=m.getData().getString("result");finished.countDown();return true;}));
        boolean bound=false;
        try{
            bound=ctx.bindService(new Intent(ctx,TimedBridgeService.class),c,Context.BIND_AUTO_CREATE);
            if(!bound||!connected.await(3,TimeUnit.SECONDS)||target[0]==null)return DeviceTools.outcome("unknown","Bridge non disponibile");
            Message message=Message.obtain(null,1);Bundle data=new Bundle();data.putString("name",name);data.putString("args",args.toString());message.setData(data);message.replyTo=response;
            new Messenger(target[0]).send(message);
            if(!finished.await(20,TimeUnit.SECONDS)||result[0]==null)return DeviceTools.outcome("unknown","Timeout, non ripetere");
            return new JSONObject(result[0]);
        }finally{if(bound)try{ctx.unbindService(c);}catch(Exception ignored){}SystemClock.sleep(400);}
    }
}
