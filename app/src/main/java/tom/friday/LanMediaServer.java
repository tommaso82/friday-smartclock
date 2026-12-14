package tom.friday;

import android.content.Context;
import android.media.AudioManager;
import android.net.wifi.WifiManager;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;

/** Opt-in IPv4 LAN renderer. No remote discovery, proxying, file serving or persistent workers. */
final class LanMediaServer {
    static final int PORT=8200,MAX_HEADER=8192,MAX_BODY=32768,READ_TIMEOUT=3000;
    private static final String DEFAULT_PIN="0582";
    private final Context context;
    private final String udn;
    private final RadioPlayer player=RadioPlayer.INSTANCE;
    private final Object mediaLock=new Object();
    private final GenaSubscriptions gena=new GenaSubscriptions(this::eventBody);
    private final Runnable mediaEvent=gena::request;
    private final Set<Socket> clients=ConcurrentHashMap.newKeySet();
    private final ThreadPoolExecutor workers=new ThreadPoolExecutor(0,4,10,TimeUnit.SECONDS,
            new SynchronousQueue<>(),r->new Thread(r,"friday-lan-http"));
    private volatile boolean running,listening,discovery;
    private volatile ServerSocket server;
    private volatile String address="";
    private volatile Thread acceptThread,ssdpThread;
    private volatile WifiManager.MulticastLock multicastLock;
    private String pendingUri="",pendingMetadata="",pendingTitle="",pendingArtist="";
    private long pendingGeneration=-1;
    LanMediaServer(Context context,String udn){this.context=context.getApplicationContext();this.udn=udn;}
    static String sanitizePin(String pin){
        if(pin==null||pin.length()<4||pin.length()>12)return DEFAULT_PIN;
        for(int i=0;i<pin.length();i++)if(pin.charAt(i)<33||pin.charAt(i)>126)return DEFAULT_PIN;
        return pin;
    }
    static boolean pinMatches(String supplied,String expected){
        if(supplied==null||supplied.length()>12)return false;
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),supplied.getBytes(StandardCharsets.UTF_8));
    }
    boolean isRunning(){return running;}
    String statusText(){
        if(!listening)return "Spento";
        String ip=address;
        return (ip.isEmpty()?"In attesa di rete LAN":"http://"+ip+":"+PORT)
                +(discovery?" · DLNA attivo":" · SSDP non disponibile");
    }
    synchronized void start(){
        if(running)return;running=true;
        player.setMediaEventListener(mediaEvent);
        acceptThread=new Thread(this::acceptLoop,"friday-lan-accept");acceptThread.start();
    }
    synchronized void stop(){
        running=false;listening=false;discovery=false;
        player.removeMediaEventListener(mediaEvent);gena.stop();
        close(server);
        for(Socket s:clients)close(s);
        workers.shutdownNow();
        if(acceptThread!=null)acceptThread.interrupt();
        if(ssdpThread!=null)ssdpThread.interrupt();
        releaseMulticast();
    }
    private static void close(Closeable c){if(c!=null)try{c.close();}catch(IOException ignored){}}
    private void acceptLoop(){
        try(ServerSocket s=new ServerSocket()){
            synchronized(this){if(!running)return;server=s;s.setReuseAddress(true);}
            s.bind(new InetSocketAddress(InetAddress.getByAddress(new byte[4]),PORT),8);
            synchronized(this){
                if(!running)return;listening=true;
                ssdpThread=new Thread(this::ssdpLoop,"friday-lan-ssdp");ssdpThread.start();
            }
            while(running){
                Socket c=s.accept();
                if(!running||!LanMediaUrl.allowedPeer(c.getInetAddress())){close(c);continue;}
                c.setSoTimeout(READ_TIMEOUT);clients.add(c);
                if(!running){clients.remove(c);close(c);break;}
                try{workers.execute(()->serve(c));}
                catch(RejectedExecutionException e){clients.remove(c);close(c);}
            }
        }catch(IOException|RuntimeException ignored){}
        finally{
            synchronized(this){running=false;listening=false;server=null;workers.shutdownNow();player.removeMediaEventListener(mediaEvent);gena.stop();releaseMulticast();}
            for(Socket c:clients)close(c);
        }
    }
    private InetAddress localAddress(){
        try{
            WifiManager wifi=context.getSystemService(WifiManager.class);
            if(wifi!=null&&wifi.getConnectionInfo()!=null){
                int ip=wifi.getConnectionInfo().getIpAddress();
                InetAddress a=InetAddress.getByAddress(new byte[]{(byte)ip,(byte)(ip>>>8),(byte)(ip>>>16),(byte)(ip>>>24)});
                if(LanMediaUrl.privateV4(a))return a;
            }
        }catch(Exception ignored){}
        try{
            Enumeration<NetworkInterface> all=NetworkInterface.getNetworkInterfaces();
            if(all!=null)while(all.hasMoreElements()){
                NetworkInterface n=all.nextElement();
                if(!n.isUp()||n.isLoopback())continue;
                Enumeration<InetAddress> ips=n.getInetAddresses();
                while(ips.hasMoreElements()){InetAddress a=ips.nextElement();if(LanMediaUrl.privateV4(a))return a;}
            }
        }catch(Exception ignored){}
        return null;
    }
    private synchronized void acquireMulticast(){
        if(!running)return;
        try{
            WifiManager wifi=context.getSystemService(WifiManager.class);
            if(wifi!=null){WifiManager.MulticastLock lock=wifi.createMulticastLock("friday-ssdp");lock.setReferenceCounted(false);lock.acquire();multicastLock=lock;}
        }catch(RuntimeException ignored){}
    }
    private synchronized void releaseMulticast(){
        WifiManager.MulticastLock lock=multicastLock;multicastLock=null;
        if(lock!=null)try{if(lock.isHeld())lock.release();}catch(RuntimeException ignored){}
    }
    private void ssdpLoop(){
        MulticastSocket socket=null;InetAddress group=null;String location="";
        try{
            acquireMulticast();group=InetAddress.getByAddress(new byte[]{(byte)239,(byte)255,(byte)255,(byte)250});
            boolean joined=false;
            try{
                socket=new MulticastSocket(null);socket.setReuseAddress(true);
                socket.bind(new InetSocketAddress(1900));
                InetAddress local=localAddress();
                NetworkInterface iface=local==null?null:NetworkInterface.getByInetAddress(local);
                if(iface!=null){socket.setNetworkInterface(iface);socket.joinGroup(new InetSocketAddress(group,1900),iface);}
                else socket.joinGroup(group);
                joined=true;
            }catch(IOException|RuntimeException e){
                close(socket);socket=new MulticastSocket();
            }
            socket.setTimeToLive(4);socket.setSoTimeout(1000);
            long next=0;boolean repeat=true;
            long eventPoll=0;byte[] buffer=new byte[MAX_HEADER+1];
            DatagramPacket p=new DatagramPacket(buffer,buffer.length);
            while(running){
                long now=System.nanoTime();
                if(now>=eventPoll){if(gena.hasSubscriptions())gena.request();eventPoll=now+TimeUnit.SECONDS.toNanos(1);}
                if(now>=next){
                    InetAddress ip=localAddress();
                    address=ip==null?"":ip.getHostAddress();
                    location=address.isEmpty()?"":"http://"+address+":"+PORT+"/description.xml";
                    if(!location.isEmpty()){
                        try{
                            NetworkInterface iface=NetworkInterface.getByInetAddress(ip);
                            if(iface!=null)socket.setNetworkInterface(iface);
                            announce(socket,group,location,true);discovery=true;
                        }catch(IOException|RuntimeException ignored){discovery=false;}
                    }else discovery=false;
                    next=now+TimeUnit.SECONDS.toNanos(repeat?1:30);repeat=false;
                }
                if(!joined){Thread.sleep(1000);continue;}
                p.setLength(buffer.length);
                try{socket.receive(p);}catch(SocketTimeoutException e){continue;}
                if(!running||location.isEmpty()||p.getLength()>MAX_HEADER||!LanMediaUrl.allowedPeer(p.getAddress()))continue;
                String req=new String(p.getData(),p.getOffset(),p.getLength(),StandardCharsets.US_ASCII);
                for(String st:DlnaProtocol.searchTargets(req,udn))
                    send(socket,p.getAddress(),p.getPort(),DlnaProtocol.searchReply(udn,st,location));
            }
        }catch(Exception ignored){}
        finally{
            if(socket!=null&&group!=null&&!location.isEmpty())try{announce(socket,group,location,false);}catch(Exception ignored){}
            close(socket);discovery=false;releaseMulticast();
        }
    }
    private void announce(DatagramSocket s,InetAddress group,String loc,boolean alive)throws IOException{
        for(String target:DlnaProtocol.targets(udn))send(s,group,1900,DlnaProtocol.notify(udn,target,loc,alive));
    }
    private static void send(DatagramSocket s,InetAddress address,int port,String text)throws IOException{
        byte[] data=text.getBytes(StandardCharsets.US_ASCII);
        s.send(new DatagramPacket(data,data.length,address,port));
    }

    static final class HttpError extends IOException{
        final int code;final String reason;
        String method="OTHER",path="other";
        HttpError(int code){this(code,code==404?"not_found":code==412?"precondition":"invalid");}
        HttpError(int code,String reason){super("HTTP request rejected");this.code=code;this.reason=reason;}
        HttpError at(String method,String path){this.method=method;this.path=path;return this;}
    }
    private static final Set<String> SINGLE_HEADERS=Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "host","content-length","transfer-encoding","origin","x-friday-pin","soapaction",
            "callback","sid","nt","timeout","content-type","expect")));
    private static final java.util.regex.Pattern HTTP_LINES=java.util.regex.Pattern.compile("\\r\\n");
    private static final java.util.regex.Pattern REQUEST_FIELDS=java.util.regex.Pattern.compile(" ");
    static boolean validHeaderName(String key){
        if(key==null||key.isEmpty())return false;
        for(int i=0;i<key.length();i++){
            char c=key.charAt(i);
            if(!(c>='a'&&c<='z'||c>='0'&&c<='9'||c=='.'||c=='_'||c=='-'))return false;
        }
        return true;
    }
    static final class Request{
        final String method,path;final Map<String,String> headers;final String body;
        Request(String m,String p,Map<String,String> h,String b){method=m;path=p;headers=h;body=b;}
        String header(String name){return headers.get(name);}
    }
    /** Bounded raw HTTP/1.x parser, deliberately no chunked or persistent requests. */
    static Request readRequest(InputStream in)throws IOException{return readRequest(in,null);}
    static Request readRequest(InputStream in,OutputStream out)throws IOException{
        String method="OTHER",path="other";
        try{
            long deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(READ_TIMEOUT);
            ByteArrayOutputStream header=new ByteArrayOutputStream(512);int tail=0;
            while(true){
                if(System.nanoTime()>deadline)throw new HttpError(408,"timeout");
                int b=in.read();if(b<0)throw new HttpError(400,"bad_line");
                if(header.size()>=MAX_HEADER)throw new HttpError(431,"too_large");
                if(b!=13&&b!=10&&b!=9&&(b<32||b>126))throw new HttpError(400,"bad_line");
                header.write(b);tail=(tail<<8)|b;
                if(tail==0x0d0a0d0a)break;
            }
            String[] lines=HTTP_LINES.split(new String(header.toByteArray(),StandardCharsets.US_ASCII));
            if(lines.length==0)throw new HttpError(400,"bad_line");
            String[] first=REQUEST_FIELDS.split(lines[0]);
            if(first.length>=2){method=first[0];path=first[1];}
            if(first.length!=3||(!"HTTP/1.1".equals(first[2])&&!"HTTP/1.0".equals(first[2]))
                    ||(!"GET".equals(method)&&!"POST".equals(method)&&!"HEAD".equals(method)&&!"SUBSCRIBE".equals(method)&&!"UNSUBSCRIBE".equals(method)))
                throw new HttpError(400,"bad_line");
            if(!path.startsWith("/")||path.startsWith("//")||path.length()>128||path.indexOf('?')>=0||path.indexOf('#')>=0)
                throw new HttpError(400,"bad_line");
            for(int i=0;i<path.length();i++)if(path.charAt(i)<33||path.charAt(i)>126)throw new HttpError(400,"bad_line");
            Map<String,String> headers=new HashMap<>();
            for(int i=1;i<lines.length;i++){
                int p=lines[i].indexOf(':');
                if(p<=0)throw new HttpError(400,"bad_line");
                String key=lines[i].substring(0,p).toLowerCase(Locale.ROOT),value=lines[i].substring(p+1);
                if(!validHeaderName(key)||value.indexOf('\r')>=0||value.indexOf('\n')>=0)
                    throw new HttpError(400,"bad_line");
                if(headers.containsKey(key)){
                    if(SINGLE_HEADERS.contains(key))throw new HttpError(400,"dup_header");
                }else headers.put(key,value.trim());
            }
            if(headers.containsKey("transfer-encoding"))throw new HttpError(400,"chunked");
            String length=headers.get("content-length");int count=0;
            if(length!=null){
                if(!DlnaProtocol.decimal(length,0,1,10))throw new HttpError(400,"bad_line");
                long n=Long.parseLong(length);if(n>MAX_BODY)throw new HttpError(413,"too_large");count=(int)n;
            }
            if("POST".equals(method)&&length==null)throw new HttpError(411,"no_length");
            if(!"POST".equals(method)&&count!=0)throw new HttpError(400,"bad_line");
            String expect=headers.get("expect");
            if(expect!=null){
                if(!"POST".equals(method)||!"100-continue".equalsIgnoreCase(expect))
                    throw new HttpError(417,"expect");
                if(out!=null){out.write("HTTP/1.1 100 Continue\r\n\r\n".getBytes(StandardCharsets.US_ASCII));out.flush();}
                deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(READ_TIMEOUT);
            }
            byte[] body=new byte[count];int pos=0;
            while(pos<count){
                if(System.nanoTime()>deadline)throw new HttpError(408,"timeout");
                int n=in.read(body,pos,count-pos);if(n<=0)throw new HttpError(400,"bad_line");pos+=n;
            }
            return new Request(method,path,headers,new String(body,StandardCharsets.UTF_8));
        }catch(HttpError e){throw e.at(method,path);}
        catch(SocketTimeoutException e){throw new HttpError(408,"timeout").at(method,path);}
    }
    static boolean originAllowed(String origin,String host){
        if(origin==null)return true;
        try{
            URI u=new URI(origin);
            return "http".equalsIgnoreCase(u.getScheme())&&u.getRawUserInfo()==null&&u.getRawQuery()==null
                    &&u.getRawFragment()==null&&(u.getRawPath()==null||u.getRawPath().isEmpty())
                    &&host!=null&&host.equalsIgnoreCase(u.getRawAuthority());
        }catch(Exception e){return false;}
    }
    private static boolean hostAllowed(String host,Socket socket){
        if(host==null)return false;
        String local=socket.getLocalAddress().getHostAddress();
        if(host.equalsIgnoreCase(local+":"+PORT)||host.equalsIgnoreCase(local))return true;
        return socket.getInetAddress().isLoopbackAddress()&&("localhost:"+PORT).equalsIgnoreCase(host);
    }
    private static void reply(OutputStream out,int code,String type,String body)throws IOException{reply(out,code,type,body,false);}
    private static void reply(OutputStream out,int code,String type,String body,boolean head)throws IOException{
        reply(out,code,type,body,head,false);
    }
    static void reply(OutputStream out,int code,String type,String body,boolean head,boolean soap)throws IOException{
        byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
        String reason=code==200?"OK":code==400?"Bad Request":code==401?"Unauthorized":code==403?"Forbidden":
                code==404?"Not Found":code==408?"Request Timeout":code==409?"Conflict":code==411?"Length Required":
                code==412?"Precondition Failed":code==413?"Payload Too Large":code==417?"Expectation Failed":code==431?"Request Header Fields Too Large":"Internal Server Error";
        boolean xml="text/xml".equals(type);
        String h="HTTP/1.1 "+code+" "+reason+"\r\nContent-Type: "+type+(xml?"; charset=\"utf-8\"":"; charset=utf-8")
                +(xml?"\r\nDATE: "+DlnaProtocol.httpDate()+"\r\nSERVER: "+DlnaProtocol.SERVER+(soap&&code==200?"\r\nEXT:":""):"")
                +"\r\nContent-Length: "+bytes.length
                +"\r\nConnection: close\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\n"
                +"Content-Security-Policy: default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'\r\n\r\n";
        out.write(h.getBytes(StandardCharsets.US_ASCII));if(!head)out.write(bytes);out.flush();
    }
    private void serve(Socket socket){
        try(Socket c=socket){
            OutputStream out=c.getOutputStream();
            Request r=null;
            try{
                r=readRequest(new BufferedInputStream(c.getInputStream(),2048),out);
                if(!running)throw new HttpError(403,"stopped");
                if(!hostAllowed(r.header("host"),c))throw new HttpError(403,"host");
                if(!originAllowed(r.header("origin"),r.header("host")))throw new HttpError(403,"origin");
                dispatch(r,out,c.getInetAddress(),"http://"+c.getLocalAddress().getHostAddress()+":"+PORT);
            }catch(HttpError e){
                String method=r==null?e.method:r.method,path=r==null?e.path:r.path;
                FridayLog.httpRejected(method,path,e.code,e.reason);
                reply(out,e.code,"text/plain","Richiesta rifiutata","HEAD".equals(method));
            }catch(SocketTimeoutException e){
                FridayLog.httpRejected(r==null?"OTHER":r.method,r==null?"other":r.path,408,"timeout");
                reply(out,408,"text/plain","Timeout",r!=null&&"HEAD".equals(r.method));
            }catch(Exception e){
                FridayLog.httpRejected(r==null?"OTHER":r.method,r==null?"other":r.path,400,"invalid");
                reply(out,400,"text/plain","Richiesta non valida",r!=null&&"HEAD".equals(r.method));
            }
        }catch(IOException|RuntimeException ignored){}
        finally{clients.remove(socket);}
    }
    private static boolean contentType(String value,String expected){
        return value!=null&&expected.equalsIgnoreCase(value.split(";",2)[0].trim());
    }
    static void checkJsonDepth(String json)throws HttpError{
        int depth=0;boolean quoted=false,escaped=false;
        for(int i=0;i<json.length();i++){
            char c=json.charAt(i);
            if(quoted){
                if(escaped)escaped=false;
                else if(c=='\\')escaped=true;
                else if(c=='"')quoted=false;
            }else if(c=='"')quoted=true;
            else if(c=='{'||c=='['){if(++depth>8)throw new HttpError(400);}
            else if(c=='}'||c==']'){if(--depth<0)throw new HttpError(400);}
        }
        if(depth!=0||quoted)throw new HttpError(400);
    }
    private void dispatch(Request r,OutputStream out,InetAddress peer,String baseUrl)throws Exception{
        if("SUBSCRIBE".equals(r.method)||"UNSUBSCRIBE".equals(r.method)){subscription(r,out,peer);return;}
        if("HEAD".equals(r.method)){
            switch(r.path){
                case "/":reply(out,200,"text/html",PAGE,true);return;
                case "/description.xml":reply(out,200,"text/xml",DlnaProtocol.description(udn,baseUrl),true);return;
                case "/avtransport.xml":reply(out,200,"text/xml",DlnaProtocol.scpd(DlnaProtocol.AV),true);return;
                case "/rendering.xml":reply(out,200,"text/xml",DlnaProtocol.scpd(DlnaProtocol.RC),true);return;
                case "/connection.xml":reply(out,200,"text/xml",DlnaProtocol.scpd(DlnaProtocol.CM),true);return;
                default:throw new HttpError(404,"not_found");
            }
        }
        if(r.path.startsWith("/api/")){
            if(!pinMatches(r.header("x-friday-pin"),FridayPrefs.lanMediaPin(context)))throw new HttpError(401,"pin");
            if("GET".equals(r.method)&&"/api/status".equals(r.path)){reply(out,200,"application/json",webStatus().toString());return;}
            if(!"POST".equals(r.method)||!contentType(r.header("content-type"),"application/json"))throw new HttpError(400,"content_type");
            checkJsonDepth(r.body);
            JSONObject args=new JSONObject(r.body);boolean ok;
            synchronized(mediaLock){
                if(!running)throw new HttpError(403);
                if("/api/play".equals(r.path)){
                    Object url=args.opt("url"),title=args.opt("title");
                    if(!(url instanceof String)||(title!=null&&title!=JSONObject.NULL&&!(title instanceof String)))throw new HttpError(400);
                    String youtube=YouTubeLauncher.normalizeYoutubeUrl((String)url);
                    ok=youtube!=null?YouTubeLauncher.openUrl(context,youtube):
                            player.playExternal(context,(String)url,title instanceof String?(String)title:"","","lan_web",()->running);
                }else if("/api/control".equals(r.path))ok=webControl(args);
                else throw new HttpError(404);
            }
            if(!ok)FridayLog.httpRejected(r.method,r.path,409,"conflict");
            reply(out,ok?200:409,"application/json",webStatus().put("ok",ok).toString());gena.request();return;
        }
        if("GET".equals(r.method)){
            switch(r.path){
                case "/":reply(out,200,"text/html",PAGE);return;
                case "/description.xml":reply(out,200,"text/xml",DlnaProtocol.description(udn,baseUrl));return;
                case "/avtransport.xml":reply(out,200,"text/xml",DlnaProtocol.scpd(DlnaProtocol.AV));return;
                case "/rendering.xml":reply(out,200,"text/xml",DlnaProtocol.scpd(DlnaProtocol.RC));return;
                case "/connection.xml":reply(out,200,"text/xml",DlnaProtocol.scpd(DlnaProtocol.CM));return;
                default:throw new HttpError(404);
            }
        }
        String service="/avtransport/control".equals(r.path)?DlnaProtocol.AV:"/rendering/control".equals(r.path)?DlnaProtocol.RC:
                "/connection/control".equals(r.path)?DlnaProtocol.CM:null;
        if(service==null)throw new HttpError(404);
        String type=r.header("content-type");
        if(!contentType(type,"text/xml")&&!contentType(type,"application/xml"))throw new HttpError(400,"content_type");
        try{
            DlnaProtocol.Action a=DlnaProtocol.parseSoap(r.body);
            String action=r.header("soapaction"),expected=a.service+"#"+a.name;
            if(!service.equals(a.service)||(!expected.equals(action)&&!("\""+expected+"\"").equals(action)))throw new SoapError(401,"Invalid Action");
            String body;
            synchronized(mediaLock){if(!running)throw new SoapError(701,"Transition not available");body=soap(a);}
            reply(out,200,"text/xml",body,false,true);
            gena.request();
        }catch(SoapError e){FridayLog.httpRejected(r.method,r.path,500,"soap");FridayLog.soapFailure(r.path,e,e.code);reply(out,500,"text/xml",DlnaProtocol.fault(e.code,e.getMessage()));}
        catch(Exception e){FridayLog.httpRejected(r.method,r.path,500,"soap");FridayLog.soapFailure(r.path,e,402);reply(out,500,"text/xml",DlnaProtocol.fault(402,"Invalid Args"));}
    }
    private static String eventService(String path){
        switch(path){
            case "/avtransport/event":return DlnaProtocol.AV;
            case "/rendering/event":return DlnaProtocol.RC;
            case "/connection/event":return DlnaProtocol.CM;
            default:return null;
        }
    }
    private static void subscriptionReply(OutputStream out,String sid,int timeout)throws IOException{
        String h="HTTP/1.1 200 OK\r\nSERVER: "+DlnaProtocol.SERVER+"\r\nDATE: "+DlnaProtocol.httpDate()
                +(sid==null?"":"\r\nSID: "+sid+"\r\nTIMEOUT: Second-"+timeout)
                +"\r\nCONTENT-LENGTH: 0\r\nConnection: close\r\n\r\n";
        out.write(h.getBytes(StandardCharsets.US_ASCII));out.flush();
    }
    private void subscription(Request r,OutputStream out,InetAddress peer)throws Exception{
        String service=eventService(r.path);if(service==null)throw new HttpError(404);
        String sid=r.header("sid"),nt=r.header("nt"),callback=r.header("callback");
        if("UNSUBSCRIBE".equals(r.method)){
            if(sid==null||nt!=null||callback!=null||!gena.remove(service,sid,peer))throw new HttpError(412);
            subscriptionReply(out,null,0);return;
        }
        int seconds;
        try{seconds=DlnaProtocol.timeout(r.header("timeout"));}catch(IllegalArgumentException e){throw new HttpError(412);}
        if(sid!=null){
            if(nt!=null||callback!=null||!gena.renew(service,sid,peer,seconds))throw new HttpError(412);
            subscriptionReply(out,sid,seconds);return;
        }
        if(!"upnp:event".equalsIgnoreCase(nt)||callback==null)throw new HttpError(412);
        DlnaProtocol.Callback target;
        try{target=DlnaProtocol.callback(callback);}catch(Exception e){throw new HttpError(412);}
        GenaSubscriptions.Subscription sub=gena.add(service,target,peer,seconds);
        if(sub==null)throw new HttpError(412);
        try{subscriptionReply(out,sub.sid,seconds);}
        catch(IOException e){gena.discard(sub);throw e;}
        gena.activate(sub);
    }
    private String transportState(RadioPlayer.Snapshot s,boolean own){
        return !own?(pendingUri.isEmpty()?"NO_MEDIA_PRESENT":"STOPPED"):
                s.state==RadioPlayer.State.PLAYING?"PLAYING":s.state==RadioPlayer.State.PREPARING?"TRANSITIONING":"PAUSED_PLAYBACK";
    }
    private String eventBody(String service){
        if(DlnaProtocol.CM.equals(service))return DlnaProtocol.connectionEvent();
        if(DlnaProtocol.RC.equals(service)){
            AudioManager a=audio();return DlnaProtocol.lastChange(DlnaProtocol.renderingEvent(volume(),a!=null&&a.isStreamMute(AudioManager.STREAM_MUSIC)));
        }
        synchronized(mediaLock){
            RadioPlayer.Snapshot s=player.snapshot();
            boolean own="dlna".equals(s.source)&&s.generation==pendingGeneration&&s.state!=RadioPlayer.State.IDLE;
            return DlnaProtocol.lastChange(DlnaProtocol.transportEvent(transportState(s,own),pendingUri,pendingMetadata,!pendingUri.isEmpty()));
        }
    }
    private AudioManager audio(){return context.getSystemService(AudioManager.class);}
    private int volume(){
        AudioManager a=audio();if(a==null)return 0;
        int max=a.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        return max<=0?0:Math.round(100f*a.getStreamVolume(AudioManager.STREAM_MUSIC)/max);
    }
    private boolean setVolume(int percent){
        AudioManager a=audio();if(a==null)return false;
        a.setStreamVolume(AudioManager.STREAM_MUSIC,Math.round(a.getStreamMaxVolume(AudioManager.STREAM_MUSIC)*percent/100f),0);
        gena.request();return true;
    }
    private JSONObject webStatus()throws Exception{
        RadioPlayer.Snapshot s=player.snapshot();
        return new JSONObject().put("state",s.state.name()).put("source",s.source).put("title",s.title).put("subtitle",s.subtitle)
                .put("has_video",s.hasVideo).put("live",s.isLive).put("position_seconds",s.positionMs/1000.0)
                .put("duration_seconds",s.durationMs/1000.0).put("volume",volume());
    }
    static String youtubeSearchLink(Object query){
        return query instanceof String?YouTubeLauncher.normalizeYoutubeUrl((String)query):null;
    }
    private boolean webControl(JSONObject args)throws Exception{
        switch(args.optString("action")){
            case "youtube_search":{
                Object query=args.opt("query");
                if(!(query instanceof String))throw new HttpError(400);
                Object instant=args.has("instant")?args.opt("instant"):Boolean.TRUE;
                if(!(instant instanceof Boolean))throw new HttpError(400);
                String link=youtubeSearchLink(query);
                if(link!=null)return YouTubeLauncher.openUrl(context,link);
                if(YouTubeLauncher.sanitizeQuery((String)query)==null)throw new HttpError(400);
                return YouTubeLauncher.openSearch(context,(String)query,(Boolean)instant);
            }
            case "clock":return YouTubeLauncher.openGoogleClock(context);
            case "pause":case "resume":case "stop":case "seek":case "next":case "previous":
            case "fast_forward":case "rewind":case "close":
                return "verified".equals(DeviceTools.controlMedia(context,args,0,false).optString("status"));
            case "volume":return setVolume(DeviceTools.intArg(args,"percent",0,100));
            default:throw new HttpError(400);
        }
    }
    private static final class SoapError extends Exception{
        final int code;SoapError(int code,String text){super(text);this.code=code;}
    }
    private static void require(boolean ok,int code,String reason)throws SoapError{if(!ok)throw new SoapError(code,reason);}
    private String soap(DlnaProtocol.Action a)throws Exception{
        if(DlnaProtocol.CM.equals(a.service)){
            switch(a.name){
                case "GetProtocolInfo":return DlnaProtocol.response(a,"Source","","Sink",DlnaProtocol.SINK);
                case "GetCurrentConnectionIDs":return DlnaProtocol.response(a,"ConnectionIDs","0");
                case "GetCurrentConnectionInfo":
                    require("0".equals(a.get("ConnectionID")),706,"Invalid Connection Reference");
                    return DlnaProtocol.response(a,"RcsID","0","AVTransportID","0","ProtocolInfo","","PeerConnectionManager","","PeerConnectionID","-1","Direction","Input","Status","OK");
                default:throw new SoapError(401,"Invalid Action");
            }
        }
        require("0".equals(a.get("InstanceID")),718,"Invalid InstanceID");
        if(DlnaProtocol.RC.equals(a.service)){
            if("ListPresets".equals(a.name))return DlnaProtocol.response(a,"CurrentPresetNameList","FactoryDefaults");
            if("SelectPreset".equals(a.name)){
                require(DlnaProtocol.factoryPreset(a.get("PresetName")),701,"Invalid Name");
                return DlnaProtocol.response(a);
            }
            require("Master".equals(a.get("Channel")),402,"Invalid Args");
            AudioManager audio=audio();
            require(audio!=null,501,"Action Failed");
            switch(a.name){
                case "GetVolume":return DlnaProtocol.response(a,"CurrentVolume",Integer.toString(volume()));
                case "SetVolume":setVolume(DlnaProtocol.volume(a.get("DesiredVolume")));return DlnaProtocol.response(a);
                case "GetMute":return DlnaProtocol.response(a,"CurrentMute",audio.isStreamMute(AudioManager.STREAM_MUSIC)?"1":"0");
                case "SetMute":audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,DlnaProtocol.mute(a.get("DesiredMute"))?
                        AudioManager.ADJUST_MUTE:AudioManager.ADJUST_UNMUTE,0);return DlnaProtocol.response(a);
                default:throw new SoapError(401,"Invalid Action");
            }
        }
        RadioPlayer.Snapshot s=player.snapshot();
        boolean own="dlna".equals(s.source)&&s.generation==pendingGeneration&&s.state!=RadioPlayer.State.IDLE;
        switch(a.name){
            case "SetAVTransportURI":{
                String uri=a.get("CurrentURI");
                if(!a.args.containsKey("CurrentURI"))throw new SoapError(402,"Invalid Args");
                if(uri.isEmpty()){
                    if(own)player.stopExternal();
                    pendingUri=pendingMetadata=pendingTitle=pendingArtist="";pendingGeneration=-1;
                    return DlnaProtocol.response(a);
                }
                try{LanMediaUrl.checked(uri,InetAddress::getAllByName);}catch(Exception e){throw new SoapError(716,"Resource not found");}
                if(!running)throw new SoapError(701,"Transition not available");
                player.stopExternal();
                DlnaProtocol.Metadata m=DlnaProtocol.metadata(a.get("CurrentURIMetaData"));
                pendingUri=uri;pendingMetadata=a.get("CurrentURIMetaData");pendingTitle=m.title;pendingArtist=m.artist;pendingGeneration=-1;
                return DlnaProtocol.response(a);
            }
            case "Play":
                require("1".equals(a.get("Speed")),717,"Play speed not supported");
                require(!pendingUri.isEmpty(),716,"Resource not found");
                if(own)require(player.resumeExternal(),701,"Transition not available");
                else{
                    require(player.playExternal(context,pendingUri,pendingTitle,pendingArtist,"dlna",()->running),716,"Resource not found");
                    pendingGeneration=player.snapshot().generation;
                }
                return DlnaProtocol.response(a);
            case "Pause":require(own&&player.pauseExternal(),701,"Transition not available");return DlnaProtocol.response(a);
            case "Stop":if(own)player.stopExternal();pendingGeneration=-1;return DlnaProtocol.response(a);
            case "Seek":
                require("REL_TIME".equals(a.get("Unit")),710,"Seek mode not supported");
                require(own&&player.seekMs(DlnaProtocol.parseTime(a.get("Target"))),711,"Illegal seek target");return DlnaProtocol.response(a);
            case "GetTransportInfo":
                return DlnaProtocol.response(a,"CurrentTransportState",transportState(s,own),"CurrentTransportStatus","OK","CurrentSpeed","1");
            case "GetCurrentTransportActions":
                return DlnaProtocol.response(a,"Actions",DlnaProtocol.actions(!pendingUri.isEmpty()));
            case "Next":case "Previous":return DlnaProtocol.response(a);
            case "SetPlayMode":
                require(DlnaProtocol.normalPlayMode(a.get("NewPlayMode")),712,"Play mode not supported");return DlnaProtocol.response(a);
            case "GetTransportSettings":
                return DlnaProtocol.response(a,"PlayMode","NORMAL","RecQualityMode","NOT_IMPLEMENTED");
            case "GetPositionInfo":
                String duration=DlnaProtocol.time(own?s.durationMs:0),position=DlnaProtocol.time(own?s.positionMs:0);
                return DlnaProtocol.response(a,"Track",pendingUri.isEmpty()?"0":"1","TrackDuration",duration,
                        "TrackMetaData",pendingMetadata,"TrackURI",pendingUri,"RelTime",position,"AbsTime",position,"RelCount","2147483647","AbsCount","2147483647");
            case "GetMediaInfo":
                return DlnaProtocol.response(a,"NrTracks",pendingUri.isEmpty()?"0":"1","MediaDuration",DlnaProtocol.time(own?s.durationMs:0),
                        "CurrentURI",pendingUri,"CurrentURIMetaData",pendingMetadata,"NextURI","","NextURIMetaData","","PlayMedium","NETWORK","RecordMedium","NOT_IMPLEMENTED","WriteStatus","NOT_IMPLEMENTED");
            case "GetDeviceCapabilities":
                return DlnaProtocol.response(a,"PlayMedia","NETWORK","RecMedia","NOT_IMPLEMENTED","RecQualityModes","NOT_IMPLEMENTED");
            default:throw new SoapError(401,"Invalid Action");
        }
    }

    private static final String PAGE="<!doctype html>\n"
        +"<html lang=\"it\"><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><meta name=\"color-scheme\" content=\"dark\"><title>Friday Smart Clock</title>\n"
        +"<style>\n"
        +"*{box-sizing:border-box}body{margin:0;background:#0a0c10;color:#e8eef5;font:15px/1.45 system-ui,sans-serif}main{max-width:900px;margin:auto;padding:18px 16px 32px}\n"
        +"header{display:flex;align-items:center;justify-content:space-between;gap:12px;margin:0 0 14px}h1{font-size:clamp(20px,4.5vw,27px);line-height:1.2;margin:0}h2{font-size:16px;margin:0 0 12px;font-weight:650}p{margin:0}small,.hint{color:#9eafc2;font-size:12px}.badge{display:inline-block;border:1px solid #3b4655;border-radius:20px;padding:5px 10px;color:#b8c5d5;font-size:12px;white-space:nowrap}.badge.ok{color:#9ce3b9;border-color:#32684c;background:#142b20}.badge.bad{color:#ffb5a9;border-color:#87443d;background:#311d20}\n"
        +".card{background:#121820;border:1px solid #2a3442;border-radius:16px;padding:16px;margin-bottom:12px}.access{padding:10px 14px}.access form{display:flex;align-items:end;gap:8px}.access label{flex:1;margin:0}.access button{flex:none}.access-top{display:flex;justify-content:space-between;align-items:center}.link{background:none;border:0;color:#9ac8ef;padding:4px 0;min-height:32px;font-size:13px}\n"
        +"label{display:block;color:#b8c5d5;font-size:13px;margin:0 0 10px}input,button{font:inherit;color:inherit}input:not([type=range]){display:block;width:100%;margin-top:5px;min-height:44px;background:#0c1118;border:1px solid #394658;border-radius:9px;padding:10px 12px}input::placeholder{color:#8595a8}button{cursor:pointer;min-height:44px;padding:9px 11px;background:#202b39;border:1px solid #354354;border-radius:10px;font-weight:600;touch-action:manipulation}button:active{background:#31445a}button:focus-visible,input:focus-visible{outline:2px solid #76caff;outline-offset:2px}.primary{background:#9cd8ff;color:#092032;border-color:#9cd8ff}.primary:active{background:#72b9ed}.danger{color:#ffb9ab;border-color:#76493f;background:#302323}.actions{display:flex;flex-wrap:wrap;gap:8px}.actions button{flex:1}.remote{display:grid;grid-template-columns:repeat(6,minmax(0,1fr));gap:7px}.remote button{font-size:13px;padding:9px 3px}.screen{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:7px;margin-top:8px}.screen button{font-size:13px;padding:10px 4px}.group-label{font-size:11px;color:#9eafc2;letter-spacing:.07em;text-transform:uppercase;margin:12px 0 6px}\n"
        +".media-head{display:flex;align-items:center;justify-content:space-between;gap:10px}.media-state{color:#9ac8ef;font-size:13px;font-weight:600}.track{font-size:21px;font-weight:650;overflow-wrap:anywhere;margin:5px 0 3px}.meta{display:flex;gap:10px;align-items:center;flex-wrap:wrap;font-size:13px;color:#b8c5d5;font-variant-numeric:tabular-nums}.feedback{min-height:36px;margin:10px 0 0;padding:7px 10px;background:#0d141c;border-radius:8px;color:#a6d9fc;font-size:13px;overflow-wrap:anywhere}.feedback.error{color:#ffb5a9}.volume{margin-top:14px}.volume label{display:flex;justify-content:space-between;margin-bottom:4px}.volume output{color:#e8eef5;font-variant-numeric:tabular-nums;font-weight:650}input[type=range]{width:100%;height:34px;margin:0;accent-color:#9cd8ff}.lower{display:grid;grid-template-columns:1fr 1fr;gap:12px}.lower .card{margin-bottom:0}.hint{margin-top:10px}.footer{margin-top:15px;color:#8796a8;font-size:12px}\n"
        +"[hidden]{display:none!important}@media(max-width:620px){main{padding:12px 10px 24px}.card{padding:13px}.access{padding:10px 12px}.remote{grid-template-columns:repeat(3,minmax(0,1fr))}.lower{grid-template-columns:1fr}.track{font-size:19px}.screen button{min-height:48px}}\n"
        +"</style></head><body><main>\n"
        +"<header><h1>Friday Smart Clock</h1><span id=\"badge\" class=\"badge\" role=\"status\">Non connesso</span></header>\n"
        +"<section class=\"card access\" aria-label=\"Accesso\"><div class=\"access-top\"><small>Accesso locale</small><button class=\"link\" id=\"change\" type=\"button\" hidden>Cambia PIN</button></div><form id=\"access\"><label>PIN<input id=\"pin\" type=\"password\" maxlength=\"12\" autocomplete=\"off\" required></label><button class=\"primary\" type=\"submit\">Connetti</button></form></section>\n"
        +"<section class=\"card\" aria-labelledby=\"remote-heading\"><h2 id=\"remote-heading\">In riproduzione &amp; Telecomando</h2><div class=\"media-head\"><span class=\"media-state\" id=\"state\">Inattivo · pronto o app esterna</span><span id=\"source\" class=\"badge\" hidden></span></div><p id=\"track\" class=\"track\">Nessun media interno</p><div class=\"meta\"><span id=\"elapsed\"></span><span id=\"live\" class=\"badge\" hidden>LIVE</span></div>\n"
        +"<p id=\"feedback\" class=\"feedback\" role=\"status\" aria-live=\"polite\">Inserisci il PIN per connetterti.</p>\n"
        +"<p class=\"group-label\">Riproduzione</p><div class=\"remote\"><button type=\"button\" data-a=\"previous\">⏮ Prec.</button><button type=\"button\" data-a=\"rewind\">⏪ Indietro</button><button type=\"button\" data-a=\"resume\">▶ Riprendi</button><button type=\"button\" data-a=\"pause\">⏸ Pausa</button><button type=\"button\" data-a=\"fast_forward\">⏩ Avanti</button><button type=\"button\" data-a=\"next\">⏭ Succ.</button></div>\n"
        +"<p class=\"group-label\">Player e schermo</p><div class=\"screen\"><button type=\"button\" data-a=\"stop\">⏹ Stop</button><button type=\"button\" data-a=\"close\" class=\"danger\">✕ Chiudi player</button><button type=\"button\" data-a=\"clock\">🕒 Orologio</button></div>\n"
        +"<div class=\"volume\"><label for=\"vol\">Volume <output id=\"voltext\" for=\"vol\">0%</output></label><input id=\"vol\" type=\"range\" min=\"0\" max=\"100\" value=\"0\"></div></section>\n"
        +"<div class=\"lower\"><section class=\"card\"><h2>YouTube (SmartTube)</h2><form id=\"ytform\"><label>Ricerca o link<input id=\"yt\" maxlength=\"1024\" placeholder=\"Cerca su YouTube o incolla link youtube.com / youtu.be\" required></label><div class=\"actions\"><button type=\"submit\" class=\"primary\">▶ Riproduci subito</button><button id=\"ytsearch\" type=\"button\">Cerca risultati</button></div></form><p class=\"hint\">Incolla un link diretto o scrivi cosa cercare: si apre su SmartTube.</p></section>\n"
        +"<section class=\"card\"><h2>Stream diretto</h2><form id=\"stream\"><label>URL stream (HTTPS o HTTP LAN)<input id=\"url\" type=\"url\" maxlength=\"1024\" placeholder=\"https://… / http://192.168.…\" required></label><label>Titolo facoltativo<input id=\"title\" maxlength=\"256\"></label><button class=\"primary\" type=\"submit\">▶ Avvia stream</button></form><p class=\"hint\">Supporta .m3u8 (HLS), .mp4, radio HTTPS o file sulla rete locale.</p></section></div>\n"
        +"<p class=\"footer\">Solo rete fidata. Il PIN e gli URL viaggiano in HTTP locale.</p></main>\n"
        +"<script>\n"
        +"'use strict';\n"
        +"const q=id=>document.getElementById(id);\n"
        +"let pin='',polling=false,pending=0,epoch=0,queue=Promise.resolve(),feedbackTimer,connection='off',dragging=false,editingPin=false;\n"
        +"try{pin=sessionStorage.getItem('fridayPin')||''}catch(e){}\n"
        +"q('pin').value=pin;\n"
        +"const labels={PLAYING:'In riproduzione',PAUSED:'In pausa',SUSPENDED_FOR_VOICE:'In pausa',PREPARING:'Caricamento…',BUFFERING:'Caricamento…',IDLE:'Inattivo · pronto o app esterna'};\n"
        +"const sources={dlna:'DLNA',lan_web:'Web LAN',friday_radio:'Radio'};\n"
        +"const commands={previous:'Prec.',rewind:'Indietro',resume:'Riprendi',pause:'Pausa',fast_forward:'Avanti',next:'Succ.',stop:'Stop',close:'Chiudi player',clock:'Orologio'};\n"
        +"function badge(state){connection=state;q('badge').textContent=state==='ok'?'Connesso':state==='bad'?'PIN errato':'Non connesso';q('badge').className='badge'+(state==='off'?'':' '+state);q('change').hidden=state!=='ok';q('access').hidden=state==='ok'&&!editingPin}\n"
        +"function feedback(message,error=false){clearTimeout(feedbackTimer);q('feedback').textContent=message;q('feedback').className='feedback'+(error?' error':'');feedbackTimer=setTimeout(()=>{q('feedback').textContent='';q('feedback').className='feedback'},4200)}\n"
        +"function mmss(v){let n=Math.floor(Math.max(0,Number(v)||0));return String(Math.floor(n/60)).padStart(2,'0')+':'+String(n%60).padStart(2,'0')}\n"
        +"function show(s){q('state').textContent=labels[s.state]||labels.IDLE;q('track').textContent=s.title||'Nessun media interno';let source=sources[s.source]||'';q('source').textContent=source;q('source').hidden=!source;q('live').hidden=!s.live;q('elapsed').textContent=!s.live&&s.duration_seconds>0?mmss(s.position_seconds)+' / '+mmss(s.duration_seconds):'';if(!dragging&&Number.isFinite(s.volume)){q('vol').value=s.volume;q('voltext').textContent=q('vol').value+'%'}}\n"
        +"async function api(path,data,credential){let r=await fetch('/api/'+path,{method:data?'POST':'GET',headers:{'X-Friday-Pin':credential,...(data?{'Content-Type':'application/json'}:{})},...(data?{body:JSON.stringify(data)}:{})});if(!r.ok){let error=Error(r.status===401?'PIN non valido':'Operazione non riuscita');error.status=r.status;throw error}return r.json()}\n"
        +"function failure(e,report){if(e.status===401){badge('bad');if(report)feedback('PIN non valido',true)}else if(e.status){if(report)feedback('Operazione non riuscita',true)}else{badge('off');if(report)feedback('Connessione non disponibile',true)}}\n"
        +"async function poll(){if(!pin||polling||pending)return;polling=true;let ticket=epoch,credential=pin;try{let s=await api('status',null,credential);if(ticket===epoch&&!pending){badge('ok');show(s)}}catch(e){if(ticket===epoch&&!pending){let previous=connection;failure(e,false);if(connection!==previous)feedback(e.status===401?'PIN non valido':'Connessione non disponibile',true)}}finally{polling=false}}\n"
        +"function run(path,data,message){if(!pin){badge('off');q('pin').focus();feedback('Inserisci il PIN per connetterti.',true);return}let credential=pin;++epoch;++pending;\n"
        +"queue=queue.then(async()=>{try{let s=await api(path,data,credential);if(credential===pin){badge('ok');show(s);feedback(message)}}catch(e){if(credential===pin)failure(e,true)}finally{--pending}})}\n"
        +"q('access').onsubmit=e=>{e.preventDefault();pin=q('pin').value;editingPin=false;try{sessionStorage.setItem('fridayPin',pin)}catch(e){}run('status',null,'Connesso')};\n"
        +"q('change').onclick=()=>{editingPin=!editingPin;q('access').hidden=!editingPin;if(editingPin)q('pin').focus()};\n"
        +"document.querySelectorAll('[data-a]').forEach(b=>b.onclick=()=>run('control',{action:b.dataset.a},'Comando inviato: '+commands[b.dataset.a]));\n"
        +"function youtube(instant){let query=q('yt').value.trim();if(!query){q('yt').focus();return}run('control',{action:'youtube_search',query:query,instant:instant},instant?'YouTube: apertura richiesta':'YouTube: ricerca richiesta')}\n"
        +"q('ytform').onsubmit=e=>{e.preventDefault();youtube(true)};q('ytsearch').onclick=()=>youtube(false);\n"
        +"q('stream').onsubmit=e=>{e.preventDefault();run('play',{url:q('url').value,title:q('title').value},'Avvio stream richiesto')};\n"
        +"q('vol').oninput=()=>{dragging=true;q('voltext').textContent=q('vol').value+'%'};\n"
        +"q('vol').onchange=()=>{let percent=Number(q('vol').value);dragging=false;run('control',{action:'volume',percent:percent},'Volume: '+percent+'%')};\n"
        +"if(pin)poll();setInterval(poll,2000);\n"
        +"</script></body></html>\n";
}
