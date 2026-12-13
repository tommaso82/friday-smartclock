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
}
