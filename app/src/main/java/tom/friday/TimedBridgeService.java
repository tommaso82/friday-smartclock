package tom.friday;

import android.app.*;
import android.content.Intent;
import android.os.*;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.time.*;

/** One experimental operation in a disposable private process. No long-lived Google callback. */
public final class TimedBridgeService extends Service {
    private HandlerThread thread;
    private Messenger endpoint;
    private boolean used;
    @Override public void onCreate(){super.onCreate();thread=new HandlerThread("timed-bridge");thread.start();endpoint=new Messenger(new Handler(thread.getLooper(),this::handle));}
    @Override public IBinder onBind(Intent i){return endpoint.getBinder();}
    private boolean handle(Message m){
        if(m.what!=1||m.replyTo==null)return true;
        JSONObject result;
        if(used)result=DeviceTools.outcome("unknown","Bridge occupato");
        else{
            used=true;
            try{
                if(!FridayPrefs.timed(this))result=DeviceTools.outcome("rejected","Bridge disattivato");
                else try(NativeBinding core=NativeBinding.core(this);NativeBinding media=NativeBinding.media(this)){
                    Callback cb=new Callback();
                    media.call(NativeBinding.MEDIA,1,p->p.writeStrongBinder(cb));
                    result=new Operations(core,cb).execute(m.getData().getString("name",""),new JSONObject(m.getData().getString("args","{}")));
                }
            }catch(IllegalArgumentException|DateTimeException e){result=DeviceTools.outcome("rejected","Argomenti non validi");}
            catch(Exception e){result=DeviceTools.outcome("unknown","Esito non verificato: "+e.getClass().getSimpleName()+". Non ripetere");}
        }
        try{Message reply=Message.obtain(null,1);Bundle data=new Bundle();data.putString("result",result.toString());reply.setData(data);m.replyTo.send(reply);}catch(RemoteException ignored){}
        return true;
    }
    // Process death removes the registered Binder from the vendor dispatcher. This is
    // containment, not proof of callback correctness or an undocumented unregister call.
    @Override public boolean onUnbind(Intent i){terminate();return false;}
    @Override public void onDestroy(){if(thread!=null)thread.quitSafely();super.onDestroy();terminate();}
    private void terminate(){
        if(Build.VERSION.SDK_INT>=28&&Application.getProcessName().equals(getPackageName()+":timed"))
            android.os.Process.killProcess(android.os.Process.myPid());
    }
    private static final class Callback extends Binder {
        final ArrayBlockingQueue<byte[]> results=new ArrayBlockingQueue<>(16);
        volatile boolean overflow,malformed;
        Callback(){attachInterface(null,"com.google.assistant.IAssistantCallback");}
        @Override protected boolean onTransact(int code,Parcel data,Parcel reply,int flags)throws RemoteException{
            if(code==INTERFACE_TRANSACTION){if(reply!=null)reply.writeString("com.google.assistant.IAssistantCallback");return true;}
            if(code<1||code>11)return super.onTransact(code,data,reply,flags);
            data.enforceInterface("com.google.assistant.IAssistantCallback");
            if(code==10){if(reply!=null){reply.writeNoException();reply.writeInt(1);}return true;}
            if(code==9)try{
                byte[] raw=data.createByteArray();
                if(raw!=null&&raw.length<=TimedProtocol.MAX_BYTES){
                    if(!results.offer(raw))overflow=true;
                }else malformed=true;
            }catch(RuntimeException ignored){malformed=true;}
            if(reply!=null&&(flags&IBinder.FLAG_ONEWAY)==0)reply.writeNoException();
            return true;
        }
    }
    private static final class Snapshot{
        final List<TimedProtocol.Event> alarms,timers;
        Snapshot(List<TimedProtocol.Event> a,List<TimedProtocol.Event> t){alarms=a;timers=t;}
    }
    // Injectable readback and delay for deterministic JVM coverage; no mutation callback.
    interface Readback<T>{T read()throws Exception;}
    interface Delay{void waitMs(long milliseconds);}
    static <T> T pollReadOnly(Readback<T> readback,Delay delay)throws Exception{
        for(int ms:new int[]{0,120,250}){
            if(ms>0)delay.waitMs(ms);
            T result=readback.read();
            if(result!=null)return result;
        }
        return null;
    }
    private static final class Operations{
        final NativeBinding core;final Callback cb;long last=0;
        Operations(NativeBinding b,Callback c){core=b;cb=c;}
        long id(){return last=Math.max(last+1,System.currentTimeMillis());}
        List<TimedProtocol.Field> request(long id,byte[] payload)throws Exception{
            if(cb.overflow||cb.malformed)throw new IllegalStateException("callback unhealthy");
            core.call(NativeBinding.CORE,5,p->p.writeByteArray(payload));
            long until=SystemClock.elapsedRealtime()+3500;
            while(SystemClock.elapsedRealtime()<until){
                if(cb.overflow||cb.malformed)throw new IllegalStateException("callback unhealthy");
                byte[] bytes=cb.results.poll(100,TimeUnit.MILLISECONDS);if(bytes==null)continue;
                try{
                    byte[] result=TimedProtocol.bytes(TimedProtocol.parse(bytes),4);
                    if(result==null)continue;
                    List<TimedProtocol.Field> f=TimedProtocol.parse(result);
                    if(TimedProtocol.requestId(f)==id){
                        if(cb.overflow||cb.malformed)throw new IllegalStateException("callback unhealthy");
                        return f;
                    }
                }catch(IllegalArgumentException e){throw new IllegalStateException("malformed callback",e);}
            }
            throw new TimeoutException("No correlated reply");
        }
        boolean sendClientOp(long id,byte[] payload)throws Exception{
            if(cb.overflow||cb.malformed)throw new IllegalStateException("callback unhealthy");
            core.call(NativeBinding.CORE,5,p->p.writeByteArray(payload));
            long until=SystemClock.elapsedRealtime()+1800;
            while(SystemClock.elapsedRealtime()<until){
                if(cb.overflow||cb.malformed)throw new IllegalStateException("callback unhealthy");
                long remaining=until-SystemClock.elapsedRealtime();
                if(remaining<=0)break;
                byte[] bytes=cb.results.poll(Math.min(100,remaining),TimeUnit.MILLISECONDS);
                if(bytes==null)continue;
                try{
                    byte[] result=TimedProtocol.bytes(TimedProtocol.parse(bytes),4);
                    if(result==null)continue;
                    if(TimedProtocol.requestId(TimedProtocol.parse(result))==id){
                        if(cb.overflow||cb.malformed)throw new IllegalStateException("callback unhealthy");
                        return true;
                    }
                }catch(IllegalArgumentException e){throw new IllegalStateException("malformed callback",e);}
            }
            SystemClock.sleep(250);
            if(cb.overflow||cb.malformed)throw new IllegalStateException("callback unhealthy");
            return false; // no retry; the next complete snapshot decides
        }
        Snapshot list()throws Exception{
            long n=id();List<TimedProtocol.Field> result=request(n,TimedProtocol.list(n));
            try{
                byte[][] pair=TimedProtocol.listResponse(result);
                if(pair==null||pair[0]==null||pair[1]==null)throw new IllegalStateException("Incomplete snapshot");
                return new Snapshot(TimedProtocol.events(pair[0],true),TimedProtocol.events(pair[1],false));
            }catch(IllegalArgumentException e){throw new IllegalStateException("invalid snapshot",e);}
        }
        // A non-null result is terminal, including ambiguous/unknown.
        interface SnapshotCheck { JSONObject check(Snapshot snapshot)throws Exception; }
        JSONObject verifyReadOnly(boolean ack,SnapshotCheck check)throws Exception{
            JSONObject result=pollReadOnly(()->check.check(list()),SystemClock::sleep);
            return result!=null?result:unknown().put("ack",ack);
        }
        static int firingCount(Snapshot s){
            int count=0;
            for(TimedProtocol.Event e:s.alarms)if(e.state==3)count++;
            for(TimedProtocol.Event e:s.timers)if(e.state==3)count++;
            return count;
        }
        static String ref(TimedProtocol.Event e){return e.ref;}
        static JSONArray json(List<TimedProtocol.Event> events)throws JSONException{
            JSONArray out=new JSONArray();
            for(TimedProtocol.Event e:events){
                JSONObject item=new JSONObject().put("ref",ref(e)).put("label",e.label).put("state",e.state).put("firing",e.state==3);
                if(e.alarm&&e.schedule!=null){
                    AlarmSchedule a=e.schedule;item.put("hour",a.hour).put("minute",a.minute).put("recurring",a.recurring());
                    if(a.recurring()){JSONArray days=new JSONArray();for(int d:a.days)days.put(d);item.put("days",days);}
                    else item.put("date",a.date.toString());
                    if(e.state==1||e.state==4)item.put("enabled",e.state==1);
                }else if(!e.alarm){
                    if(e.durationMs!=null)item.put("duration_ms",e.durationMs);
                    if(e.state==1&&e.deadlineMs!=null)item.put("deadline_epoch_ms",e.deadlineMs).put("remaining_ms",Math.max(0,e.deadlineMs-System.currentTimeMillis()));
                    if(e.state==2&&e.alternateTimeMs!=null)item.put("paused_remaining_ms",e.alternateTimeMs);
                }
                out.put(item);
            }return out;
        }
        static TimedProtocol.Event find(List<TimedProtocol.Event> events,String ref){
            TimedProtocol.Event match=null;
            for(TimedProtocol.Event e:events)if(ref(e).equals(ref)){if(match!=null)throw new IllegalArgumentException("Ambiguous ID");match=e;}return match;
        }
        static TimedProtocol.Event same(List<TimedProtocol.Event> events,TimedProtocol.Event x){for(TimedProtocol.Event e:events)if(Arrays.equals(e.idBytes,x.idBytes))return e;return null;}
        static String stringArg(JSONObject a,String k)throws JSONException{
            Object v=a.opt(k);if(!(v instanceof String)||((String)v).isEmpty())throw new IllegalArgumentException(k);return (String)v;
        }
        static Set<Integer> dayArgs(JSONObject a)throws JSONException{
            JSONArray arr=a.optJSONArray("days");if(arr==null||arr.length()<1||arr.length()>7)throw new IllegalArgumentException("days");
            Set<Integer> result=new TreeSet<>();
            for(int i=0;i<arr.length();i++){
                Object v=arr.opt(i);if(!(v instanceof Number))throw new IllegalArgumentException("day");
                double d=((Number)v).doubleValue();if(!Double.isFinite(d)||d!=Math.rint(d)||d<0||d>6||!result.add((int)d))throw new IllegalArgumentException("day");
            }return result;
        }
        static boolean sameSchedule(TimedProtocol.Event e,AlarmSchedule a){return e.schedule!=null&&e.schedule.same(a);}
        static JSONObject unknown(){return DeviceTools.outcome("unknown","Cambiamento non verificato; non ripetere");}
        static JSONObject timerResult(TimedProtocol.Event current,boolean ack)throws JSONException{
            JSONObject result=DeviceTools.outcome("verified","Timer verificato nello snapshot nativo").put("ref",ref(current)).put("state",current.state).put("ack",ack);
            if(current.durationMs!=null)result.put("duration_ms",current.durationMs);
            if(current.state==1&&current.deadlineMs!=null)result.put("deadline_epoch_ms",current.deadlineMs).put("remaining_ms",Math.max(0,current.deadlineMs-System.currentTimeMillis()));
            if(current.state==2&&current.alternateTimeMs!=null)result.put("paused_remaining_ms",current.alternateTimeMs);
            return result;
        }
        JSONObject execute(String op,JSONObject args)throws Exception{
            Snapshot before=list();
            if("list_events".equals(op))return DeviceTools.outcome("verified","Snapshot nativo correlato").put("alarms",json(before.alarms)).put("timers",json(before.timers));
            if("create_alarm".equals(op)||"create_recurring_alarm".equals(op)){
                int h=DeviceTools.intArg(args,"hour",0,23),m=DeviceTools.intArg(args,"minute",0,59);
                ZonedDateTime now=ZonedDateTime.now();boolean recurring="create_recurring_alarm".equals(op);
                if(recurring?args.has("date"):args.has("days"))return DeviceTools.outcome("rejected","Data e ricorrenza incompatibili");
                AlarmSchedule schedule=recurring?AlarmSchedule.recurring(h,m,dayArgs(args)):AlarmSchedule.next(h,m,args.has("date")?LocalDate.parse(stringArg(args,"date")):null,now);
                for(TimedProtocol.Event e:before.alarms)if(sameSchedule(e,schedule))return DeviceTools.outcome("rejected","Esiste già una sveglia con lo stesso orario e calendario");
                long n=id();request(n,recurring?TimedProtocol.createRecurring(n,schedule):TimedProtocol.create(n,schedule.date.atTime(h,m).atZone(now.getZone())));
                Snapshot after=list();TimedProtocol.Event found=null;
                for(TimedProtocol.Event e:after.alarms)if(same(before.alarms,e)==null&&sameSchedule(e,schedule)&&e.state==1){if(found!=null)return unknown();found=e;}
                if(found!=null)return DeviceTools.outcome("verified","Sveglia presente nell'elenco nativo").put("schedule",schedule.description()).put("ref",ref(found));
                return unknown();
            }
            if("stop_ringing".equals(op)){
                int firingBefore=firingCount(before);
                long n=id();request(n,TimedProtocol.stop(n));
                int firingAfter=firingCount(list());
                if(firingBefore>0&&firingAfter>0){SystemClock.sleep(120);firingAfter=firingCount(list());}
                return DeviceTools.outcome("verified",firingAfter==0?"Segnale di arresto confermato; nessun evento in squillo nello snapshot":"Segnale di arresto confermato; risultano ancora eventi in squillo")
                        .put("firing_before",firingBefore).put("firing_after",firingAfter);
            }
            if("create_timer".equals(op)){
                int seconds=DeviceTools.intArg(args,"seconds",1,86400);
                String label="";
                if(args.has("label")){
                    Object value=args.opt("label");
                    if(!(value instanceof String))throw new IllegalArgumentException("label");
                    label=TimedProtocol.cleanLabel((String)value);
                }
                String timerId="friday-"+UUID.randomUUID().toString();
                long durationMs=seconds*1000L,deadlineMs=System.currentTimeMillis()+durationMs,n=id();
                boolean ack=sendClientOp(n,TimedProtocol.createTimer(n,timerId,durationMs,deadlineMs,label));
                return verifyReadOnly(ack,after->{
                    TimedProtocol.Event found=null;
                    for(TimedProtocol.Event e:after.timers){
                        if(same(before.timers,e)==null&&e.durationMs!=null&&e.durationMs==durationMs&&e.state==1){
                            if(found!=null)return unknown().put("ack",ack);
                            found=e;
                        }
                    }
                    return found!=null?timerResult(found,ack):null;
                });
            }
            boolean alarm=Arrays.asList("disable_alarm","enable_alarm","delete_alarm","edit_alarm","skip_next_alarm","snooze_alarm").contains(op);
            if(!alarm&&!Arrays.asList("pause_timer","resume_timer","delete_timer","add_time_to_timer","reset_timer").contains(op))return DeviceTools.outcome("rejected","Comando non disponibile");
            String ref=stringArg(args,"ref");if(!ref.matches("[0-9a-f]{64}"))return DeviceTools.outcome("rejected","Riferimento non valido; rileggi elenco");
            TimedProtocol.Event event=find(alarm?before.alarms:before.timers,ref);
            if(event==null)return DeviceTools.outcome("rejected","Evento non trovato");
            if("snooze_alarm".equals(op)){
                if(!event.alarm||event.state==4)return DeviceTools.outcome("rejected","Sveglia disabilitata o non valida");
                long n=id();request(n,TimedProtocol.snooze(n,event));
                TimedProtocol.Event current=same(list().alarms,event);
                if(current==null)return unknown();
                return DeviceTools.outcome("verified","Richiesta snooze correlata, sveglia presente nello snapshot; squillo da verificare")
                        .put("ref",ref(current)).put("state_before",event.state).put("state_after",current.state);
            }
            if("skip_next_alarm".equals(op)){
                if(!event.alarm||event.schedule==null||!event.schedule.recurring()||event.state!=1)
                    return DeviceTools.outcome("rejected","Serve una sveglia ricorrente attiva");
                long n=id();request(n,TimedProtocol.skipNext(n,event));
                TimedProtocol.Event current=same(list().alarms,event);
                if(current==null)return unknown();
                return DeviceTools.outcome("verified","Richiesta salto correlata, sveglia presente nello snapshot; prossima occorrenza da verificare")
                        .put("ref",ref(current)).put("state",current.state);
            }
            if(!event.mutableState())return DeviceTools.outcome("rejected","Stato non riconosciuto o evento in corso; usa interfaccia originale");
            if("add_time_to_timer".equals(op)){
                int seconds=DeviceTools.intArg(args,"seconds",1,86400);
                long deltaMs=seconds*1000L,n=id();
                boolean ack=sendClientOp(n,TimedProtocol.addTimeToTimer(n,event,seconds));
                return verifyReadOnly(ack,after->{
                    TimedProtocol.Event current=same(after.timers,event);
                    return TimedProtocol.timerAddVerified(event,current,deltaMs)?timerResult(current,ack):null;
                });
            }
            if("reset_timer".equals(op)){
                long n=id();
                boolean ack=sendClientOp(n,TimedProtocol.resetTimer(n,event));
                return verifyReadOnly(ack,after->{
                    TimedProtocol.Event current=same(after.timers,event);
                    return TimedProtocol.timerResetVerified(event,current,System.currentTimeMillis())?timerResult(current,ack):null;
                });
            }
            if("edit_alarm".equals(op)){
                if(event.schedule==null)return DeviceTools.outcome("rejected","Calendario originale non decodificato");
                if(args.has("days")&&args.has("date"))return DeviceTools.outcome("rejected","Data e ricorrenza incompatibili");
                if(!args.has("hour")&&!args.has("minute")&&!args.has("date")&&!args.has("days"))
                    return DeviceTools.outcome("rejected","Nessun campo modificabile");
                AlarmSchedule old=event.schedule;
                int h=args.has("hour")?DeviceTools.intArg(args,"hour",0,23):old.hour;
                int m=args.has("minute")?DeviceTools.intArg(args,"minute",0,59):old.minute;
                ZonedDateTime now=ZonedDateTime.now();
                AlarmSchedule schedule;
                if(args.has("days"))schedule=AlarmSchedule.recurring(h,m,dayArgs(args));
                else if(args.has("date"))schedule=AlarmSchedule.single(h,m,LocalDate.parse(stringArg(args,"date")));
                else if(old.recurring())schedule=AlarmSchedule.recurring(h,m,old.days);
                else if(old.date.atTime(h,m).isAfter(now.toLocalDateTime()))schedule=AlarmSchedule.single(h,m,old.date);
                else schedule=AlarmSchedule.next(h,m,null,now);
                schedule.validateFuture(now);
                if(old.same(schedule))return DeviceTools.outcome("verified","Sveglia già con il calendario richiesto").put("ref",ref(event)).put("schedule",schedule.description()).put("state",event.state);
                for(TimedProtocol.Event e:before.alarms)if(!Arrays.equals(e.idBytes,event.idBytes)&&sameSchedule(e,schedule))return DeviceTools.outcome("rejected","Esiste già una sveglia con lo stesso orario e calendario");
                long n=id();request(n,TimedProtocol.edit(n,event,schedule));Snapshot after=list();
                TimedProtocol.Event current=same(after.alarms,event);
                if(current!=null&&current.state==event.state&&sameSchedule(current,schedule))return DeviceTools.outcome("verified","Calendario modificato e verificato").put("ref",ref(current)).put("schedule",schedule.description()).put("state",current.state);
                return unknown();
            }
            long n=id();long expected="disable_alarm".equals(op)?4:"pause_timer".equals(op)?2:1;
            boolean delete="delete_timer".equals(op)||"delete_alarm".equals(op);
            if(!delete&&event.state==expected)return DeviceTools.outcome("verified","Evento già nello stato richiesto").put("state",event.state);
            request(n,delete?TimedProtocol.delete(n,event):TimedProtocol.toggle(n,event,"enable_alarm".equals(op)||"pause_timer".equals(op)));
            Snapshot after=list();TimedProtocol.Event current=same(alarm?after.alarms:after.timers,event);
            if(delete?current==null:current!=null&&current.state==expected)return DeviceTools.outcome("verified","Cambiamento verificato nell'elenco nativo");
            return unknown();
        }
    }
}
