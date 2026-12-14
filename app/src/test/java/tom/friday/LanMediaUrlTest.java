package tom.friday;

import org.junit.Test;
import java.net.*;
import static org.junit.Assert.*;

public class LanMediaUrlTest {
    private static final LanMediaUrl.Resolver PUBLIC=h->new InetAddress[]{InetAddress.getByAddress(new byte[]{8,8,8,8})};
    private static final LanMediaUrl.Resolver LITERAL=h->new InetAddress[]{InetAddress.getByName(h)};
    @Test public void acceptsLanHttpAndHttps(){
        for(String ip:new String[]{"10.2.3.4","172.16.0.2","172.31.255.2","192.168.1.20"}){
            for(String scheme:new String[]{"http","https"}){
                try{URI u=LanMediaUrl.checked(scheme+"://"+ip+":8096/media?a=1&b=2",LITERAL);
                    assertEquals(ip,u.getHost());assertEquals(8096,u.getPort());}
                catch(Exception e){throw new AssertionError(e);}
            }
        }
    }
    @Test public void httpsPublicAndPrivateDnsButNotCleartextDns()throws Exception{
        assertEquals("media.example.invalid",LanMediaUrl.checked("https://media.example.invalid/video.mp4",PUBLIC).getHost());
        assertEquals("media.example.invalid",LanMediaUrl.checked("https://media.example.invalid:8443/media",
                h->new InetAddress[]{InetAddress.getByAddress(new byte[]{10,0,0,2})}).getHost());
        assertThrows(IllegalArgumentException.class,()->LanMediaUrl.checked("http://media.example.invalid/media",PUBLIC));
        assertThrows(IllegalArgumentException.class,()->LanMediaUrl.checked("http://8.8.8.8/media",LITERAL));
        assertThrows(IllegalArgumentException.class,()->LanMediaUrl.checked("http://172.32.0.1/media",LITERAL));
    }
    @Test public void rejectsForbiddenSchemesCredentialsAndAddresses(){
        for(String u:new String[]{"file:///tmp/media","content://media/item","ftp://media.example.invalid/a",
                "https://user@media.example.invalid/media","https://media.example.invalid/a#frag","https:///media",
                "https://media.example.invalid:65536/a","https://media.example.invalid:0/a",
                "https://media.example.invalid/"+String.join("",java.util.Collections.nCopies(1024,"x"))})
            assertThrows(IllegalArgumentException.class,()->LanMediaUrl.checked(u,PUBLIC));
        for(String host:new String[]{"127.0.0.1","127.1.2.3","169.254.2.3","0.0.0.0","224.0.0.1","255.255.255.255",
                "100.64.0.1","[::1]","[::]","[fc00::1]","[fd12::2]","[fe80::1]","[ff02::1]","[::ffff:127.0.0.1]"})
            assertThrows(IllegalArgumentException.class,()->LanMediaUrl.checked("https://"+host+"/media",LITERAL));
        assertThrows(IllegalArgumentException.class,()->LanMediaUrl.checked("https://media.example.invalid/media",
                h->new InetAddress[]{InetAddress.getByAddress(new byte[]{8,8,8,8}),InetAddress.getByAddress(new byte[]{127,0,0,1})}));
    }
    @Test public void peerScopeIsIpv4PrivateOrExactLoopback()throws Exception{
        for(String host:new String[]{"10.0.0.2","172.16.0.2","172.31.0.2","192.168.1.2","127.0.0.1"})
            assertTrue(LanMediaUrl.allowedPeer(InetAddress.getByName(host)));
        for(String host:new String[]{"8.8.8.8","172.32.0.2","169.254.0.2","127.0.0.2","::1","fc00::1"})
            assertFalse(LanMediaUrl.allowedPeer(InetAddress.getByName(host)));
    }

    // JVM-only loopback fixture using the same java.net API available to the
    // Android Gradle unit-test compiler (no dependency on jdk.httpserver).
    private static final class Exchange {
        final String method;
        final URI uri;
        final java.util.Map<String,String> headers=new java.util.LinkedHashMap<>();
        Exchange(String method,URI uri){this.method=method;this.uri=uri;}
        String getRequestMethod(){return method;}
        URI getRequestURI(){return uri;}
        java.util.Map<String,String> getResponseHeaders(){return headers;}
    }
    private static final class ProbeServer implements AutoCloseable {
        final ServerSocket server;
        final Thread worker;
        volatile Throwable failure;
        final java.util.List<String> requests=java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        final java.util.List<String> agents=java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        ProbeServer(java.util.function.ToIntFunction<Exchange> status)throws Exception{
            server=new ServerSocket(0,8,InetAddress.getByAddress(new byte[]{127,0,0,1}));
            worker=new Thread(()->{
                try{
                    while(!server.isClosed()){
                        try(Socket socket=server.accept()){
                            socket.setSoTimeout(2000);
                            java.io.BufferedReader in=new java.io.BufferedReader(new java.io.InputStreamReader(
                                    socket.getInputStream(),java.nio.charset.StandardCharsets.US_ASCII));
                            String line=in.readLine();
                            if(line==null)continue;
                            String[] parts=line.split(" ",3);
                            if(parts.length!=3)throw new java.io.IOException("test request line");
                            Exchange x=new Exchange(parts[0],URI.create(parts[1]));
                            String agent=null;
                            for(int i=0;;i++){
                                line=in.readLine();
                                if(line==null||i>=64)throw new java.io.IOException("test request headers");
                                if(line.isEmpty())break;
                                if(line.regionMatches(true,0,"User-Agent:",0,11))agent=line.substring(11).trim();
                            }
                            requests.add(x.method+" "+x.uri.getPath());agents.add(agent);
                            int code=status.applyAsInt(x);
                            StringBuilder response=new StringBuilder("HTTP/1.1 ").append(code)
                                    .append(code==200?" OK":" Test").append("\r\nContent-Length: 0\r\nConnection: close\r\n");
                            for(java.util.Map.Entry<String,String> h:x.headers.entrySet())
                                response.append(h.getKey()).append(": ").append(h.getValue()).append("\r\n");
                            response.append("\r\n");
                            socket.getOutputStream().write(response.toString().getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                            socket.getOutputStream().flush();
                        }
                    }
                }catch(Throwable e){if(!server.isClosed())failure=e;}
            },"lan-media-url-test");
            worker.setDaemon(true);worker.start();
        }
        String url(String path){return "http://127.0.0.1:"+server.getLocalPort()+path;}
        public void close()throws Exception{
            server.close();worker.join(3000);
            assertFalse("test server did not stop",worker.isAlive());
            if(failure!=null)throw new AssertionError("test server failed",failure);
        }
        void methods(String... expected){assertEquals(java.util.Arrays.asList(expected),requests);}
    }
    @Test public void headSuccessDoesNotOpenGet()throws Exception{
        try(ProbeServer s=new ProbeServer(x->200)){
            assertEquals(s.url("/media"),LanMediaUrl.resolve(s.url("/media"),URI::create));
            s.methods("HEAD /media");assertEquals("FridaySmartClock/0.7.5",s.agents.get(0));
            assertThrows(IllegalArgumentException.class,()->LanMediaUrl.resolve(s.url("/media")));
            s.methods("HEAD /media");
        }
    }
    @Test public void fallbackGetOnlyForExplicitHeadRejections()throws Exception{
        for(int status:new int[]{400,403,405,501}){
            try(ProbeServer s=new ProbeServer(x->"HEAD".equals(x.getRequestMethod())?status:200)){
                assertEquals(s.url("/media"),LanMediaUrl.resolve(s.url("/media"),URI::create));
                s.methods("HEAD /media","GET /media");
            }
        }
        for(int status:new int[]{404,500,401,502}){
            try(ProbeServer s=new ProbeServer(x->status)){
                assertThrows(java.io.IOException.class,()->LanMediaUrl.resolve(s.url("/media"),URI::create));
                s.methods("HEAD /media");
            }
        }
        try(ProbeServer s=new ProbeServer(x->405)){
            assertThrows(java.io.IOException.class,()->LanMediaUrl.resolve(s.url("/media"),URI::create));
            s.methods("HEAD /media","GET /media");
        }
    }
    @Test public void redirectsAreRevalidatedAndBounded()throws Exception{
        for(int code:new int[]{301,302,303,307,308}){
            try(ProbeServer s=new ProbeServer(x->{
                if("/first".equals(x.getRequestURI().getPath())){x.getResponseHeaders().put("Location","/target");return code;}
                return 200;
            })){
                java.util.List<String> checks=new java.util.ArrayList<>();
                assertEquals(s.url("/target"),LanMediaUrl.resolve(s.url("/first"),u->{checks.add(u);return URI.create(u);}));
                assertEquals(java.util.Arrays.asList(s.url("/first"),s.url("/target")),checks);
                s.methods("HEAD /first","HEAD /target");
                s.requests.clear();
                assertThrows(IllegalArgumentException.class,()->LanMediaUrl.resolve(s.url("/first"),u->{
                    if(u.endsWith("/target"))throw new IllegalArgumentException("blocked test target");
                    return URI.create(u);
                }));
                s.methods("HEAD /first");
            }
        }
        try(ProbeServer s=new ProbeServer(x->{
            int n=Integer.parseInt(x.getRequestURI().getPath().substring(1));
            if(n==3)return 200;
            x.getResponseHeaders().put("Location","/"+(n+1));return 302;
        })){
            assertEquals(s.url("/3"),LanMediaUrl.resolve(s.url("/0"),URI::create));
            s.methods("HEAD /0","HEAD /1","HEAD /2","HEAD /3");
        }
        try(ProbeServer s=new ProbeServer(x->{
            int n=Integer.parseInt(x.getRequestURI().getPath().substring(1));
            x.getResponseHeaders().put("Location","/"+(n+1));return 302;
        })){
            assertThrows(java.io.IOException.class,()->LanMediaUrl.resolve(s.url("/0"),URI::create));
            s.methods("HEAD /0","HEAD /1","HEAD /2","HEAD /3");
        }
    }
    @Test public void fallbackRedirectRestartsWithHeadAtNextHop()throws Exception{
        try(ProbeServer s=new ProbeServer(x->{
            if("/target".equals(x.getRequestURI().getPath()))return 200;
            if("HEAD".equals(x.getRequestMethod()))return 405;
            x.getResponseHeaders().put("Location","/target");return 302;
        })){
            java.util.List<String> checks=new java.util.ArrayList<>();
            assertEquals(s.url("/target"),LanMediaUrl.resolve(s.url("/first"),u->{checks.add(u);return URI.create(u);}));
            s.methods("HEAD /first","GET /first","HEAD /target");
            assertEquals(java.util.Arrays.asList(s.url("/first"),s.url("/target")),checks);
        }
    }
}
