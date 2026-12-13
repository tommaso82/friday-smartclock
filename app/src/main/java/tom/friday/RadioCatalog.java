package tom.friday;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;
import javax.net.ssl.HttpsURLConnection;

/** Fixed Italian presets; no cache, no model-supplied URLs. */
final class RadioCatalog {
    static final class Station {
        final String name,url,source;
        final boolean hls;
        Station(String name,String url,String source){this(name,url,source,isHls(URI.create(url)));}
        Station(String name,String url,String source,boolean hls){
            this.name=name;this.url=url;this.source=source;this.hls=hls;
        }
    }
    private static final String[][] PRESETS={
        {"Radio 105","https://icy.unitedradio.it/Radio105.mp3","105|cento cinque|centocinque"},
        {"Virgin Radio","https://icy.unitedradio.it/Virgin.mp3","virgin"},
        {"Radio Subasio","https://icy.unitedradio.it/Subasio.mp3","subasio"},
        {"Radio Monte Carlo","https://icy.unitedradio.it/RMC.mp3","rmc|monte carlo"},
        {"RDS","https://stream.rcs.revma.com/x3ab37sgn7uvv","radio rds"},
        {"RTL 102.5","https://streamingv2.shoutcast.com/rtl-1025","rtl|rtl 102 5|rtl centodue cinque"},
        {"Radiofreccia","https://streamingv2.shoutcast.com/radiofreccia","radio freccia|freccia"},
        {"Radio Zeta","https://streamingv2.shoutcast.com/radio-zeta","zeta"},
        {"Radio Deejay","https://4c4b867c89244861ac216426883d1ad0.msvdn.net/radiodeejay/radiodeejay/play1.m3u8","deejay|dj"},
        {"Radio Capital","https://4c4b867c89244861ac216426883d1ad0.msvdn.net/radiocapital/radiocapital/play1.m3u8","capital"},
        {"m2o","https://4c4b867c89244861ac216426883d1ad0.msvdn.net/radiom2o/radiom2o/play1.m3u8","radio m2o|m due o"},
        {"Rai Radio 1","https://icestreaming.rai.it/1.mp3","rai 1|radio 1|radio uno|rai radio uno|rai uno"},
        {"Rai Radio 2","https://icestreaming.rai.it/2.mp3","rai 2|radio 2|radio due|rai radio due|rai due"},
        {"Rai Radio 3","https://icestreaming.rai.it/3.mp3","rai 3|radio 3|radio tre|rai radio tre|rai tre"},
        {"Radio 24","https://ilsole24ore-radio.akamaized.net/hls/live/2035301/radio24/playlist.m3u8","radio ventiquattro|24"},
        {"Radio Italia","https://stream4.xdevel.com/audio0s976608-1379/stream/icecast.audio","italia|radio italia solo musica italiana"},
        {"Radio Kiss Kiss","https://kisskiss.fluidstream.eu/KissKiss.mp3","kiss kiss|kisskiss"}
    };
    static String normalize(String s){
        return Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("\\p{M}+","")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+"," ").trim();
    }
    static Station preset(String name){
        String n=normalize(name);
        for(String[] p:PRESETS){
            if(n.equals(normalize(p[0])))return new Station(p[0],p[1],"preset");
            for(String alias:p[2].split("\\|"))if(n.equals(normalize(alias)))return new Station(p[0],p[1],"preset");
        }
        return null;
    }
    interface Resolver{InetAddress[] resolve(String host)throws UnknownHostException;}
    static URI checked(String url,Resolver resolver)throws Exception{
        if(url==null||url.length()>512)throw new IllegalArgumentException("radio URL");
        URI u=new URI(url);
        if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getHost().isEmpty()||
                u.getRawUserInfo()!=null||u.getRawFragment()!=null||(u.getPort()!=-1&&u.getPort()!=443))
            throw new IllegalArgumentException("radio URL");
        InetAddress[] addresses=resolver.resolve(u.getHost());
        if(addresses.length==0)throw new IllegalArgumentException("radio DNS");
        for(InetAddress a:addresses){
            byte[] b=a.getAddress();int first=b[0]&255,second=b[1]&255;
            if(a.isAnyLocalAddress()||a.isLoopbackAddress()||a.isLinkLocalAddress()||
                    a.isSiteLocalAddress()||a.isMulticastAddress()||
                    (b.length==16&&(first&0xfe)==0xfc)||
                    (b.length==4&&(first==0||first>=224||first==100&&second>=64&&second<=127)))
                throw new IllegalArgumentException("radio address");
        }
        return u;
    }
    private static final String[] CDN_DOMAINS={"msvdn.net","rcs.revma.com","akamaized.net",
            "unitedradio.it","shoutcast.com","xdevel.com","fluidstream.eu","rai.it"};
    static boolean trustedHost(URI u){
        if(u.getHost()==null)return false;
        String host=u.getHost().toLowerCase(Locale.ROOT);
        for(String[] p:PRESETS)if(URI.create(p[1]).getHost().equalsIgnoreCase(host))return true;
        for(String domain:CDN_DOMAINS)if(host.equals(domain)||host.endsWith("."+domain))return true;
        return false;
    }
    private static boolean isHls(URI u){
        String path=u.getPath();
        return path!=null&&path.toLowerCase(Locale.ROOT).endsWith(".m3u8");
    }
    static URI checkedPlaybackHop(String url,Resolver resolver,boolean trustedRequired)throws Exception{
        URI u=checked(url,resolver);
        if((trustedRequired||isHls(u))&&!trustedHost(u))throw new IOException("radio origin");
        return u;
    }
    // A public directory audio URL must not silently become an untrusted playlist.
    private static boolean directAudioType(String type){
        if(type==null)return false;
        String mime=type.split(";",2)[0].trim().toLowerCase(Locale.ROOT);
        return "audio/mpeg".equals(mime)||"audio/mp3".equals(mime)||"audio/aac".equals(mime)
                ||"audio/aacp".equals(mime)||"audio/aac+".equals(mime)||"audio/x-aac".equals(mime)
                ||"audio/mp4".equals(mime);
    }
    private static boolean playlistType(String type){
        if(type==null)return false;
        String mime=type.toLowerCase(Locale.ROOT);
        return mime.contains("mpegurl")||mime.contains("m3u")||mime.contains("scpls");
    }
    private static boolean directoryHost(URI u){
        return "de1.api.radio-browser.info".equalsIgnoreCase(u.getHost())||
                "at1.api.radio-browser.info".equalsIgnoreCase(u.getHost());
    }
    private static HttpsURLConnection open(URI u)throws IOException{
        HttpsURLConnection c=(HttpsURLConnection)u.toURL().openConnection(Proxy.NO_PROXY);
        c.setInstanceFollowRedirects(false);c.setConnectTimeout(2500);c.setReadTimeout(2500);
        c.setUseCaches(false);c.setRequestProperty("User-Agent","FridaySmartClock/0.6.4");
        return c;
    }
    private static boolean redirect(int status){return status==301||status==302||status==303||status==307||status==308;}
    private static byte[] readDirectory(String url)throws Exception{
        for(int i=0;i<4;i++){
            URI u=checked(url,InetAddress::getAllByName);
            if(!directoryHost(u))throw new IOException("directory host");
            HttpsURLConnection c=open(u);
            try{
                int code=c.getResponseCode();
                if(redirect(code)){String next=c.getHeaderField("Location");if(next==null)throw new IOException("redirect");url=u.resolve(next).toString();continue;}
                if(code!=200)throw new IOException("directory response");
                try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                    byte[] buf=new byte[2048];int n;
                    while((n=in.read(buf))!=-1){if(n>32768-out.size())throw new IOException("directory response size");out.write(buf,0,n);}
                    return out.toByteArray();
                }
            }finally{c.disconnect();}
        }
        throw new IOException("directory redirects");
    }
    static Station parseDirectory(String json,Resolver resolver)throws JSONException{
        JSONArray rows=new JSONArray(json);Station hls=null;
        for(int i=0;i<Math.min(8,rows.length());i++){
            JSONObject row=rows.optJSONObject(i);if(row==null||row.optInt("lastcheckok")!=1)continue;
            String name=row.optString("name","").trim(),url=row.optString("url_resolved","");
            if(name.isEmpty()||name.length()>120)continue;
            try{
                URI u=checked(url,resolver);
                // HLS is constrained to known provider domains; public direct audio is allowed.
                if(row.optInt("hls")!=0||isHls(u)){
                    if(trustedHost(u)&&hls==null)hls=new Station(name,url,"directory",true);
                    continue;
                }
                String codec=row.optString("codec").toUpperCase(Locale.ROOT);
                if("MP3".equals(codec)||"AAC".equals(codec)||"AAC+".equals(codec))return new Station(name,url,"directory");
            }catch(Exception ignored){}
        }
        return hls;
    }
    static Station find(String name)throws Exception{
        if(name==null||name.length()>120||name.contains("://")||normalize(name).isEmpty())throw new IllegalArgumentException("station");
        Station p=preset(name);if(p!=null)return p;
        String query=URLEncoder.encode(name,"UTF-8");
        for(String host:new String[]{"de1.api.radio-browser.info","at1.api.radio-browser.info"}){
            try{
                byte[] bytes=readDirectory("https://"+host+"/json/stations/search?name="+query+"&hidebroken=true&order=votes&reverse=true&limit=8");
                Station found=parseDirectory(new String(bytes,StandardCharsets.UTF_8),InetAddress::getAllByName);
                if(found!=null)return found;
            }catch(Exception ignored){}
        }
        return null;
    }
    /** Validate all observed hops; native playback itself cannot pin DNS/segment requests. */
    static String playbackUrl(Station station)throws Exception{
        String url=station.url;
        boolean trustedRequired=station.hls||!"directory".equals(station.source);
        boolean allTrusted=true;
        for(int i=0;i<4;i++){
            URI u=checkedPlaybackHop(url,InetAddress::getAllByName,trustedRequired);
            allTrusted&=trustedHost(u);
            if(isHls(u)){
                if(!allTrusted)throw new IOException("radio playlist origin");
                trustedRequired=true;
            }
            HttpsURLConnection c=open(u);
            try{
                int code=c.getResponseCode();
                if(redirect(code)){String next=c.getHeaderField("Location");if(next==null)throw new IOException("redirect");url=u.resolve(next).toString();continue;}
                if(code>=200&&code<300){
                    String type=c.getContentType();
                    if(playlistType(type)&&!allTrusted)throw new IOException("radio playlist origin");
                    if(!trustedRequired&&!allTrusted&&!directAudioType(type))throw new IOException("radio audio type");
                    return u.toString();
                }
                throw new IOException("radio response");
            }finally{c.disconnect();}
        }
        throw new IOException("radio redirects");
    }
}
