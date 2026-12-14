package tom.friday;

import java.io.IOException;
import java.net.*;
import java.util.Locale;

/** Explicitly opted-in LAN media only. Not used by Gemini or RadioCatalog. */
final class LanMediaUrl {
    interface Resolver { InetAddress[] resolve(String host)throws UnknownHostException; }
    static boolean privateV4(InetAddress address){
        byte[] b=address.getAddress();
        if(b.length!=4)return false;
        int a=b[0]&255,c=b[1]&255;
        return a==10||a==172&&c>=16&&c<=31||a==192&&c==168;
    }
    static boolean allowedPeer(InetAddress a){
        return privateV4(a)||a.getAddress().length==4&&a.getHostAddress().equals("127.0.0.1");
    }
    private static boolean allowed(InetAddress a){
        byte[] b=a.getAddress();int first=b[0]&255,second=b[1]&255;
        return !a.isAnyLocalAddress()&&!a.isLoopbackAddress()&&!a.isLinkLocalAddress()&&!a.isMulticastAddress()
                &&(!a.isSiteLocalAddress()||privateV4(a))
                &&!(b.length==16&&(first&0xe0)!=0x20)
                &&!(b.length==4&&(first==0||first>=224||first==100&&second>=64&&second<=127));
    }
    static URI checked(String url,Resolver resolver)throws Exception{
        if(url==null||url.length()>1024||url.isEmpty())throw new IllegalArgumentException("media URL");
        URI u=new URI(url);String scheme=u.getScheme(),host=u.getHost();
        boolean https="https".equalsIgnoreCase(scheme),http="http".equalsIgnoreCase(scheme);
        if((!https&&!http)||host==null||host.isEmpty()||u.getRawUserInfo()!=null||u.getRawFragment()!=null
                ||u.getPort()==0||u.getPort()>65535)throw new IllegalArgumentException("media URL");
        // Cleartext only to literal RFC1918 IPv4; DNS names must use HTTPS.
        if(http&&!host.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))throw new IllegalArgumentException("cleartext media host");
        InetAddress[] addresses=resolver.resolve(host);
        if(addresses.length==0)throw new IllegalArgumentException("media DNS");
        for(InetAddress a:addresses)
            if(!allowed(a)||http&&!privateV4(a))throw new IllegalArgumentException("media address");
        return u;
    }
    interface UriCheck { URI check(String url)throws Exception; }
    static String resolve(String url)throws Exception{
        return resolve(url,u->checked(u,InetAddress::getAllByName));
    }
    static String resolve(String url,UriCheck check)throws Exception{
        for(int hop=0;hop<=3;hop++){
            URI u=check.check(url);
            // Probe without consuming a media response. Some servers reject HEAD;
            // only those explicit status codes permit one GET on this same hop.
            for(int attempt=0;attempt<2;attempt++){
                HttpURLConnection c=(HttpURLConnection)u.toURL().openConnection(Proxy.NO_PROXY);
                c.setConnectTimeout(3000);c.setReadTimeout(3000);c.setInstanceFollowRedirects(false);
                c.setUseCaches(false);c.setRequestProperty("User-Agent","FridaySmartClock/0.7.5");
                try{
                    c.setRequestMethod(attempt==0?"HEAD":"GET");
                    int code=c.getResponseCode();
                    if(code>=200&&code<300)return u.toString();
                    if(code==301||code==302||code==303||code==307||code==308){
                        String next=c.getHeaderField("Location");
                        if(next==null||hop==3)throw new IOException("media redirect");
                        url=u.resolve(next).toString();break;
                    }
                    if(attempt==0&&(code==400||code==403||code==405||code==501))continue;
                    throw new IOException("media response");
                }finally{c.disconnect();}
            }
        }
        throw new IOException("media redirects");
    }
    private LanMediaUrl(){}
}
