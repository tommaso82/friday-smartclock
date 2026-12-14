package tom.friday;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.nio.channels.*;
import java.util.function.BiPredicate;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;

/** One coalescing bounded GENA worker. Callback destinations belong to the subscriber. */
final class GenaSubscriptions {
    static final class Subscription {
        final String sid="uuid:"+UUID.randomUUID(),service;
        final DlnaProtocol.Callback callback;
        final InetAddress peer;
        long expires,seq;
        boolean ready;
        String last;
        Subscription(String service,DlnaProtocol.Callback callback,InetAddress peer,long expires){
            this.service=service;this.callback=callback;this.peer=peer;this.expires=expires;
        }
    }
    private final Map<String,Subscription> subscriptions=new LinkedHashMap<>();
    private final ThreadPoolExecutor executor=new ThreadPoolExecutor(0,1,5,TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(1),r->new Thread(r,"friday-gena"));
    private final Function<String,String> snapshot;
    private boolean closed,scheduled,dirty;
    private volatile boolean active;
    boolean hasSubscriptions(){return active;}
    private SocketChannel sending;
    private final BiPredicate<Subscription,String> sender;
    GenaSubscriptions(Function<String,String> snapshot){this(snapshot,null);}
    GenaSubscriptions(Function<String,String> snapshot,BiPredicate<Subscription,String> sender){
        this.snapshot=snapshot;this.sender=sender==null?this::notify:sender;
    }
    private static long now(){return TimeUnit.NANOSECONDS.toMillis(System.nanoTime());}
    private void prune(){long time=now();subscriptions.values().removeIf(s->s.expires<=time);active=!subscriptions.isEmpty();}
    synchronized Subscription add(String service,DlnaProtocol.Callback callback,InetAddress peer,int seconds){
        // Never allow an unauthenticated controller to direct NOTIFY to another host.
        if(closed||!callback.address.equals(peer)||!LanMediaUrl.privateV4(peer))return null;
        prune();int count=0;String oldest=null;
        for(Subscription s:subscriptions.values())if(s.service.equals(service)){if(oldest==null)oldest=s.sid;count++;}
        if(count>=4)subscriptions.remove(oldest);
        Subscription s=new Subscription(service,callback,peer,now()+seconds*1000L);
        subscriptions.put(s.sid,s);active=true;return s;
    }
    private Subscription find(String service,String sid,InetAddress peer){
        prune();Subscription s=subscriptions.get(sid);
        return s!=null&&s.service.equals(service)&&s.peer.equals(peer)?s:null;
    }
    synchronized boolean renew(String service,String sid,InetAddress peer,int seconds){
        if(closed)return false;Subscription s=find(service,sid,peer);
        if(s==null)return false;s.expires=now()+seconds*1000L;return true;
    }
    synchronized boolean remove(String service,String sid,InetAddress peer){
        Subscription s=find(service,sid,peer);if(s==null)return false;subscriptions.remove(sid);active=!subscriptions.isEmpty();return true;
    }
    synchronized void activate(Subscription s){
        if(!closed&&subscriptions.get(s.sid)==s){s.ready=true;request();}
    }
    synchronized void discard(Subscription s){if(subscriptions.get(s.sid)==s)subscriptions.remove(s.sid);active=!subscriptions.isEmpty();}
    synchronized void request(){
        if(closed||subscriptions.isEmpty())return;
        dirty=true;
        if(scheduled)return;
        scheduled=true;
        try{executor.execute(this::drain);}catch(RejectedExecutionException e){scheduled=false;}
    }
    private void drain(){
        for(;;){
            List<Subscription> batch;
            synchronized(this){
                prune();
                if(closed||!dirty||subscriptions.isEmpty()){scheduled=false;return;}
                dirty=false;batch=new ArrayList<>(subscriptions.values());
            }
            Map<String,String> bodies=new HashMap<>();
            for(Subscription s:batch){
                synchronized(this){if(closed)return;if(!s.ready||subscriptions.get(s.sid)!=s)continue;}
                String body;
                try{body=bodies.computeIfAbsent(s.service,snapshot);}
                catch(RuntimeException e){continue;}
                if(body==null)continue;
                synchronized(this){
                    if(closed)return;
                    if(subscriptions.get(s.sid)!=s||s.expires<=now()||body.equals(s.last))continue;
                }
                boolean ok;
                try{ok=sender.test(s,body);}catch(RuntimeException e){ok=false;}
                synchronized(this){
                    if(subscriptions.get(s.sid)==s){
                        if(!ok){subscriptions.remove(s.sid);active=!subscriptions.isEmpty();}
                        else{s.last=body;s.seq=s.seq==0xffffffffL?1:s.seq+1;}
                    }
                }
            }
        }
    }
    // Each I/O phase has its own hard deadline; an unresponsive callback cannot
    // hold the single worker indefinitely by not reading or by trickling a reply.
    private static void await(Selector selector,SelectionKey key,int operation,long deadline)throws IOException{
        key.interestOps(operation);
        while(true){
            if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
            long remaining=deadline-now();if(remaining<=0)throw new SocketTimeoutException();
            int n=selector.select(remaining);selector.selectedKeys().clear();
            if(n>0&&key.isValid()&&(key.readyOps()&operation)!=0)return;
            if(!key.isValid())throw new IOException("closed callback");
        }
    }
    private boolean notify(Subscription s,String body){
        byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
        if(bytes.length>262144)return false;
        try(SocketChannel channel=SocketChannel.open();Selector selector=Selector.open()){
            synchronized(this){if(closed||subscriptions.get(s.sid)!=s)return false;sending=channel;}
            channel.configureBlocking(false);
            SelectionKey key=channel.register(selector,0);
            long deadline=now()+2000;
            if(!channel.connect(new InetSocketAddress(s.callback.address,s.callback.port))){
                while(!channel.finishConnect())await(selector,key,SelectionKey.OP_CONNECT,deadline);
            }
            String h="NOTIFY "+s.callback.target+" HTTP/1.1\r\nHOST: "+s.callback.address.getHostAddress()+":"+s.callback.port
                    +"\r\nCONTENT-TYPE: text/xml; charset=\"utf-8\"\r\nNT: upnp:event\r\nNTS: upnp:propchange\r\nSID: "+s.sid
                    +"\r\nSEQ: "+s.seq+"\r\nCONTENT-LENGTH: "+bytes.length+"\r\nCONNECTION: close\r\n\r\n";
            deadline=now()+2000;
            for(ByteBuffer data:new ByteBuffer[]{ByteBuffer.wrap(h.getBytes(StandardCharsets.US_ASCII)),ByteBuffer.wrap(bytes)}){
                while(data.hasRemaining()){
                    if(now()>=deadline)throw new SocketTimeoutException();
                    if(channel.write(data)==0)await(selector,key,SelectionKey.OP_WRITE,deadline);
                }
            }
            ByteBuffer data=ByteBuffer.allocate(256);
            StringBuilder line=new StringBuilder();deadline=now()+2000;
            while(line.length()<256&&now()<deadline){
                int n=channel.read(data);if(n<0)return false;
                if(n==0){await(selector,key,SelectionKey.OP_READ,deadline);continue;}
                data.flip();
                while(data.hasRemaining()){
                    int c=data.get()&255;
                    if(c=='\n')return line.toString().matches("HTTP/1\\.[01] 200(?: .*)?");
                    if(c!='\r')line.append((char)c);
                    if(line.length()>=256)return false;
                }
                data.clear();
            }
            return false;
        }catch(IOException|RuntimeException e){return false;}
        finally{synchronized(this){sending=null;}}
    }
    synchronized void stop(){
        closed=true;subscriptions.clear();active=false;dirty=false;
        if(sending!=null)try{sending.close();}catch(IOException ignored){}
        executor.shutdownNow();
    }
}
