package tom.friday;
import org.junit.Test;
import org.json.*;
import java.net.*;
import static org.junit.Assert.*;

public class RadioCatalogTest {
    @Test public void allPresetsAndItalianAliases(){
        String[][] names={{"105","Radio 105"},{"cento cinque","Radio 105"},{"virgin","Virgin Radio"},
            {"subasio","Radio Subasio"},{"RMC","Radio Monte Carlo"},{"RDS","RDS"},{"RTL 102.5","RTL 102.5"},
            {"radiofreccia","Radiofreccia"},{"radio zeta","Radio Zeta"},{"deejay","Radio Deejay"},
            {"capital","Radio Capital"},{"m2o","m2o"},{"rai 1","Rai Radio 1"},{"radio uno","Rai Radio 1"},
            {"rai 2","Rai Radio 2"},{"radio due","Rai Radio 2"},{"rai 3","Rai Radio 3"},{"radio tre","Rai Radio 3"},
            {"radio 24","Radio 24"},{"radio italia","Radio Italia"},{"kiss kiss","Radio Kiss Kiss"}};
        for(String[] pair:names){
            RadioCatalog.Station s=RadioCatalog.preset(pair[0]);assertNotNull(pair[0],s);
            assertEquals(pair[1],s.name);assertTrue(s.url.startsWith("https://"));assertEquals("preset",s.source);
        }
        assertNull(RadioCatalog.preset("jazz"));
        assertEquals("Radio 105",RadioCatalog.preset("  RADIO-105!! ").name);
    }
    private static final RadioCatalog.Resolver PUBLIC=host->new InetAddress[]{InetAddress.getByAddress(new byte[]{8,8,8,8})};
    @Test public void blocksUnsafeUrlsAndMixedDns()throws Exception{
        for(String url:new String[]{"http://example.invalid/a","https://user@example.invalid/a",
                "https://example.invalid:8443/a","https://example.invalid/#x",
                "https://example.invalid/"+String.join("",java.util.Collections.nCopies(520,"a"))})
            assertThrows(IllegalArgumentException.class,()->RadioCatalog.checked(url,PUBLIC));
        for(String ip:new String[]{"127.0.0.1","192.168.1.27","10.0.0.1","172.16.0.1","169.254.1.1","0.0.0.0",
                "224.1.2.3","100.64.1.1","[::1]","[fc00::1]","[fe80::1]","[::ffff:127.0.0.1]"})
            assertThrows(IllegalArgumentException.class,()->RadioCatalog.checked("https://"+ip+"/",InetAddress::getAllByName));
        assertThrows(IllegalArgumentException.class,()->RadioCatalog.checked("https://example.invalid/",
            host->new InetAddress[]{InetAddress.getByAddress(new byte[]{8,8,8,8}),InetAddress.getByAddress(new byte[]{10,0,0,1})}));
        assertEquals("example.invalid",RadioCatalog.checked("https://example.invalid/",PUBLIC).getHost());
    }
    private static JSONObject station(String name,String url,String codec,int hls,int ok)throws Exception{
        return new JSONObject().put("name",name).put("url_resolved",url).put("codec",codec).put("hls",hls).put("lastcheckok",ok);
    }
    @Test public void directoryPrefersPublicDirectAudioAndRestrictsHls()throws Exception{
        JSONArray a=new JSONArray()
                .put(station("broken","https://example.invalid/broken.mp3","MP3",0,0))
                .put(station("untrusted HLS","https://example.invalid/live.m3u8","AAC",0,1))
                .put(station("flagged HLS","https://example.invalid/live","AAC",1,1))
                .put(station("trusted HLS","https://StreamCdnR11-abc.msvdn.net/live.m3u8","AAC",1,1))
                .put(station("jazz","https://example.invalid/jazz.mp3","MP3",0,1));
        RadioCatalog.Station s=RadioCatalog.parseDirectory(a.toString(),PUBLIC);
        assertNotNull(s);assertEquals("jazz",s.name);assertEquals("directory",s.source);assertFalse(s.hls);
        for(String codec:new String[]{"MP3","AAC","AAC+"}){
            RadioCatalog.Station direct=RadioCatalog.parseDirectory(new JSONArray()
                    .put(station("direct","https://example.invalid/audio",codec,0,1)).toString(),PUBLIC);
            assertNotNull(direct);assertFalse(direct.hls);
        }
        RadioCatalog.Station hls=RadioCatalog.parseDirectory(new JSONArray().put(a.getJSONObject(3)).toString(),PUBLIC);
        assertEquals("trusted HLS",hls.name);assertTrue(hls.hls);
        assertNull(RadioCatalog.parseDirectory(new JSONArray().put(a.getJSONObject(1)).put(a.getJSONObject(2)).toString(),PUBLIC));
        assertNull(RadioCatalog.parseDirectory(new JSONArray().put(station("http","http://example.invalid/audio","MP3",0,1)).toString(),PUBLIC));
        for(String ip:new String[]{"127.0.0.1","192.168.1.27","10.0.0.1","[::1]"}){
            assertNull(RadioCatalog.parseDirectory(new JSONArray().put(station("private","https://"+ip+"/audio","AAC",0,1)).toString(),InetAddress::getAllByName));
        }
    }
    @Test public void cdnHostBoundaryAndRedirectHopPolicy()throws Exception{
        for(String host:new String[]{"StreamCdnR11-abc.msvdn.net","icecdn-x.msvdn.net","n01-eu2.rcs.revma.com",
                "stream.akamaized.net","relay.unitedradio.it","edge.shoutcast.com","a.xdevel.com","a.fluidstream.eu","ice.rai.it"}){
            URI u=URI.create("https://"+host+"/live");
            assertTrue(host,RadioCatalog.trustedHost(u));
            assertEquals(u,RadioCatalog.checkedPlaybackHop(u.toString(),PUBLIC,true));
        }
        for(String host:new String[]{"evilmsvdn.net","msvdn.net.example.invalid","evilrcs.revma.com","evilrai.it"}){
            URI u=URI.create("https://"+host+"/live");
            assertFalse(host,RadioCatalog.trustedHost(u));
            assertThrows(java.io.IOException.class,()->RadioCatalog.checkedPlaybackHop(u.toString(),PUBLIC,true));
        }
        assertEquals("example.invalid",RadioCatalog.checkedPlaybackHop("https://example.invalid/live.mp3",PUBLIC,false).getHost());
        assertThrows(java.io.IOException.class,()->RadioCatalog.checkedPlaybackHop("https://example.invalid/live.M3U8?x=1",PUBLIC,false));
        assertThrows(IllegalArgumentException.class,()->RadioCatalog.checkedPlaybackHop("https://StreamCdnR11-abc.msvdn.net/live",host->new InetAddress[]{InetAddress.getByAddress(new byte[]{10,0,0,1})},true));
        assertThrows(IllegalArgumentException.class,()->RadioCatalog.checkedPlaybackHop("http://StreamCdnR11-abc.msvdn.net/live",PUBLIC,true));
    }
}
