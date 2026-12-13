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
    @Test public void directoryPrefersAudioAndRejectsUntrustedOrigins()throws Exception{
        JSONArray a=new JSONArray()
                .put(station("untrusted","https://example.invalid/jazz.mp3","MP3",0,1))
                .put(station("broken","https://icy.unitedradio.it/Radio105.mp3","MP3",0,0))
                .put(station("HLS","https://4c4b867c89244861ac216426883d1ad0.msvdn.net/radiodeejay/radiodeejay/play1.m3u8","AAC",1,1))
                .put(station("Radio 105","https://icy.unitedradio.it/Radio105.mp3","MP3",0,1));
        RadioCatalog.Station s=RadioCatalog.parseDirectory(a.toString(),PUBLIC);
        assertNotNull(s);assertEquals("Radio 105",s.name);assertEquals("directory",s.source);
        assertNull(RadioCatalog.parseDirectory(new JSONArray().put(station("other","https://example.invalid/a","AAC",0,1)).toString(),PUBLIC));
        assertEquals("HLS",RadioCatalog.parseDirectory(new JSONArray().put(a.getJSONObject(2)).toString(),PUBLIC).name);
        assertNull(RadioCatalog.parseDirectory(new JSONArray().put(station("unknown playlist","https://icy.unitedradio.it/other.m3u8","AAC",1,1)).toString(),PUBLIC));
    }
}
