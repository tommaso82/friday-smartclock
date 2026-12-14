package tom.friday;

import java.net.URI;
import java.net.InetAddress;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.regex.Pattern;
import java.util.*;

/** Small, bounded UPnP MediaRenderer wire codec. No Android dependency. */
final class DlnaProtocol {
    static final String DEVICE="urn:schemas-upnp-org:device:MediaRenderer:1";
    static final String AV="urn:schemas-upnp-org:service:AVTransport:1";
    static final String RC="urn:schemas-upnp-org:service:RenderingControl:1";
    static final String CM="urn:schemas-upnp-org:service:ConnectionManager:1";
    static final String SOAP="http://schemas.xmlsoap.org/soap/envelope/";
    static final String SERVER="Android/10 UPnP/1.0 Friday/0.7.2";
    static final String SINK="http-get:*:video/mp4:*,http-get:*:video/x-matroska:*,http-get:*:video/webm:*,http-get:*:video/mpeg:*,http-get:*:video/3gpp:*,http-get:*:application/vnd.apple.mpegurl:*,http-get:*:audio/mpeg:*,http-get:*:audio/mp4:*,http-get:*:audio/aac:*,http-get:*:audio/x-m4a:*,http-get:*:audio/flac:*,http-get:*:audio/ogg:*,http-get:*:audio/wav:*,http-get:*:audio/L16:*,http-get:*:video/x-ms-wmv:*,http-get:*:video/x-ms-asf:*,http-get:*:video/mp2ts:*,http-get:*:audio/x-ms-wma:*,http-get:*:audio/x-wav:*"
            +",http-get:*:video/mp4:DLNA.ORG_PN=AVC_MP4_MP_SD_AAC_MULT5;DLNA.ORG_OP=01;DLNA.ORG_FLAGS=01700000000000000000000000000000"
            +",http-get:*:video/mpeg:DLNA.ORG_PN=MPEG_PS_PAL;DLNA.ORG_OP=01;DLNA.ORG_FLAGS=01700000000000000000000000000000"
            +",http-get:*:audio/mpeg:DLNA.ORG_PN=MP3;DLNA.ORG_OP=01;DLNA.ORG_FLAGS=01700000000000000000000000000000"
            +",http-get:*:audio/L16:DLNA.ORG_PN=LPCM;DLNA.ORG_OP=01;DLNA.ORG_FLAGS=01700000000000000000000000000000";
    private static final String XML="<?xml version=\"1.0\" encoding=\"UTF-8\"?>";
    private static final Pattern SSDP_LINES=Pattern.compile("\\r?\\n");
    // ASCII-only decimal validation, with explicit length bounds.
    static boolean decimal(String s,int start,int min,int max){
        if(s==null||start<0||start>s.length())return false;
        int n=s.length()-start;
        if(n<min||n>max)return false;
        for(int i=start;i<s.length();i++)if(s.charAt(i)<'0'||s.charAt(i)>'9')return false;
        return true;
    }
    static String escape(String s){
        if(s==null)return "";
        StringBuilder out=new StringBuilder(s.length());
        for(int i=0;i<s.length();i++){
            char c=s.charAt(i);
            switch(c){
                case '&':out.append("&amp;");break;case '<':out.append("&lt;");break;
                case '>':out.append("&gt;");break;case '"':out.append("&quot;");break;
                case '\'':out.append("&apos;");break;
                default:if(c>=32||c=='\t'||c=='\n'||c=='\r')out.append(c);
            }
        }
        return out.toString();
    }
    static String description(String udn){return description(udn,"");}
    static String description(String udn,String baseUrl){
        return XML+"<root xmlns=\"urn:schemas-upnp-org:device-1-0\" xmlns:dlna=\"urn:schemas-dlna-org:device-1-0\" xmlns:pnpx=\"http://schemas.microsoft.com/windows/pnpx/2005/11\" xmlns:df=\"http://schemas.microsoft.com/windows/2008/09/devicefoundation\"><specVersion><major>1</major><minor>0</minor></specVersion>"
                +(baseUrl==null||baseUrl.isEmpty()?"":"<URLBase>"+escape(baseUrl)+"</URLBase>")
                +"<device><deviceType>"+DEVICE+"</deviceType><friendlyName>Friday Smart Clock</friendlyName>"
                +"<dlna:X_DLNADOC xmlns:dlna=\"urn:schemas-dlna-org:device-1-0\">DMR-1.50</dlna:X_DLNADOC><dlna:X_DLNACAP xmlns:dlna=\"urn:schemas-dlna-org:device-1-0\"/><pnpx:X_compatibleId>MS_DigitalMediaDeviceClass_DMR_V001</pnpx:X_compatibleId><df:X_deviceCategory>Multimedia.DMR</df:X_deviceCategory>"
                +"<manufacturer>Friday</manufacturer><modelDescription>Friday Smart Clock Media Renderer</modelDescription><modelName>Friday Smart Clock</modelName><modelNumber>0.7.2</modelNumber><serialNumber>"+serial(udn)+"</serialNumber><UDN>"+escape(udn)+"</UDN>"
                +"<serviceList>"+service(AV,"AVTransport","avtransport")+service(RC,"RenderingControl","rendering")
                +service(CM,"ConnectionManager","connection")+"</serviceList><presentationURL>/</presentationURL></device></root>";
    }
    private static String serial(String udn){
        try{return UUID.fromString(udn.substring(5)).toString().replace("-","");}
        catch(RuntimeException e){return "Friday";}
    }
    static String httpDate(){
        String date=DateTimeFormatter.RFC_1123_DATE_TIME.format(ZonedDateTime.now(ZoneOffset.UTC));
        // HTTP IMF-fixdate requires a two-digit day even when RFC 1123 omits the zero.
        return date.charAt(6)==' '?date.substring(0,5)+"0"+date.substring(5):date;
    }
    private static String service(String type,String id,String path){
        return "<service><serviceType>"+type+"</serviceType><serviceId>urn:upnp-org:serviceId:"+id+"</serviceId><SCPDURL>/"+path
                +".xml</SCPDURL><controlURL>/"+path+"/control</controlURL><eventSubURL>/"+path+"/event</eventSubURL></service>";
    }
    static String[] targets(String udn){return new String[]{"upnp:rootdevice",udn,DEVICE,AV,RC,CM};}
    static String usn(String udn,String target){return udn.equals(target)?udn:udn+"::"+target;}
    static List<String> searchTargets(String request,String udn){
        if(request==null||request.length()>8192)return Collections.emptyList();
        String[] lines=SSDP_LINES.split(request);
        if(lines.length==0||!"M-SEARCH * HTTP/1.1".equalsIgnoreCase(lines[0].trim()))return Collections.emptyList();
        Map<String,String> headers=new HashMap<>();
        for(int i=1;i<lines.length;i++){int p=lines[i].indexOf(':');if(p>0)headers.put(lines[i].substring(0,p).trim().toLowerCase(Locale.ROOT),lines[i].substring(p+1).trim());}
        if(!"\"ssdp:discover\"".equalsIgnoreCase(headers.get("man")))return Collections.emptyList();
        String st=headers.get("st");
        if("ssdp:all".equalsIgnoreCase(st))return Arrays.asList(targets(udn));
        for(String target:targets(udn))if(target.equalsIgnoreCase(st))return Collections.singletonList(target);
        return Collections.emptyList();
    }
    static String searchReply(String udn,String target,String location){
        return "HTTP/1.1 200 OK\r\nCACHE-CONTROL: max-age=60\r\nEXT:\r\nLOCATION: "+location
                +"\r\nSERVER: "+SERVER+"\r\nST: "+target+"\r\nUSN: "+usn(udn,target)+"\r\nDATE: "+httpDate()+"\r\nCONTENT-LENGTH: 0\r\n\r\n";
    }
    static String notify(String udn,String target,String location,boolean alive){
        return "NOTIFY * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nNT: "+target+"\r\nNTS: ssdp:"
                +(alive?"alive":"byebye")+"\r\nUSN: "+usn(udn,target)
                +(alive?"\r\nCACHE-CONTROL: max-age=60\r\nLOCATION: "+location+"\r\nSERVER: "+SERVER:"")+"\r\n\r\n";
    }
    // Bounded XML subset used for SOAP and DIDL. No platform XML parser, DTD,
    // custom entities, external resources or parser-dependent namespace behavior.
    private static IllegalArgumentException badXml(){return new IllegalArgumentException("Invalid XML");}
    private static boolean ws(char c){return c==' '||c=='\t'||c=='\r'||c=='\n';}
    private static boolean validChar(int c){
        return c==9||c==10||c==13||c>=32&&c<=0xd7ff||c>=0xe000&&c<=0xfffd||c>=0x10000&&c<=0x10ffff;
    }
    private static String decode(String value){
        StringBuilder out=new StringBuilder(value.length());
        for(int i=0;i<value.length();){
            int c=value.codePointAt(i);i+=Character.charCount(c);
            if(c=='&'){
                int end=value.indexOf(';',i);
                if(end<0||end-i>16)throw badXml();
                String e=value.substring(i,end);i=end+1;
                switch(e){
                    case "amp":c='&';break;case "lt":c='<';break;case "gt":c='>';break;
                    case "quot":c='"';break;case "apos":c='\'';break;
                    default:
                        if(!e.startsWith("#"))throw badXml();
                        boolean hex=e.startsWith("#x");
                        int start=hex?2:1,radix=hex?16:10;
                        if(start==e.length())throw badXml();
                        c=0;
                        for(int j=start;j<e.length();j++){
                            char ch=e.charAt(j);
                            int digit=ch>='0'&&ch<='9'?ch-'0':hex&&ch>='a'&&ch<='f'?ch-'a'+10:hex&&ch>='A'&&ch<='F'?ch-'A'+10:-1;
                            if(digit<0||c>(0x10ffff-digit)/radix)throw badXml();
                            c=c*radix+digit;
                        }
                }
            }
            if(!validChar(c))throw badXml();out.appendCodePoint(c);
        }
        return out.toString();
    }
    private static final class Element {
        final String name,local,ns;
        final Element parent;
        final Map<String,String> namespaces;
        final List<Element> children=new ArrayList<>();
        final List<Object> content=new ArrayList<>();
        Element(String name,Element parent,Map<String,String> namespaces){
            this.name=name;this.parent=parent;this.namespaces=namespaces;
            int colon=name.indexOf(':');local=colon<0?name:name.substring(colon+1);
            ns=namespace(colon<0?"":name.substring(0,colon));
        }
        String namespace(String prefix){
            if("xml".equals(prefix))return "http://www.w3.org/XML/1998/namespace";
            for(Element n=this;n!=null;n=n.parent)if(n.namespaces.containsKey(prefix)){
                String v=n.namespaces.get(prefix);if(!prefix.isEmpty()&&v.isEmpty())throw badXml();return v;
            }
            if(prefix.isEmpty())return "";throw badXml();
        }
        Element child(String local,String ns){
            Element result=null;
            for(Element e:children)if(local.equals(e.local)&&ns.equals(e.ns)){
                if(result!=null)throw badXml();result=e;
            }
            return result;
        }
        Element find(String local){
            if(local.equals(this.local))return this;
            for(Element e:children){Element found=e.find(local);if(found!=null)return found;}
            return null;
        }
        void appendText(StringBuilder out){
            for(Object part:content)if(part instanceof Element)((Element)part).appendText(out);else out.append((String)part);
        }
        String text(){StringBuilder b=new StringBuilder();appendText(b);return b.toString();}
    }
    private static final class Xml {
        final String input;
        final ArrayDeque<Element> stack=new ArrayDeque<>();
        int p,count;Element root;
        Xml(String input){
            if(input==null||input.length()>32768)throw badXml();
            this.input=input;
            if(input.startsWith("\ufeff"))p++;
        }
        void node(){if(++count>4096)throw badXml();}
        boolean at(String token){return input.startsWith(token,p);}
        void skip(){while(p<input.length()&&ws(input.charAt(p)))p++;}
        void expect(char c){if(p>=input.length()||input.charAt(p++)!=c)throw badXml();}
        static boolean start(char c){return c=='_'||Character.isLetter(c);}
        static boolean nameChar(char c){return start(c)||Character.isDigit(c)||c=='-'||c=='.'||c==':'||Character.getType(c)==Character.NON_SPACING_MARK;}
        String name(){
            int begin=p;
            if(p>=input.length()||!start(input.charAt(p)))throw badXml();
            while(p<input.length()&&nameChar(input.charAt(p)))p++;
            String n=input.substring(begin,p);int colon=n.indexOf(':');
            if(colon>=0&&(colon!=n.lastIndexOf(':')||colon==n.length()-1||!start(n.charAt(colon+1))))throw badXml();
            return n;
        }
        String until(String end){
            int i=input.indexOf(end,p);if(i<0)throw badXml();
            String result=input.substring(p,i);p=i+end.length();return result;
        }
        String quoted(){
            if(p>=input.length())throw badXml();
            char quote=input.charAt(p++);if(quote!='\''&&quote!='"')throw badXml();
            String raw=until(String.valueOf(quote));if(raw.indexOf('<')>=0)throw badXml();
            return decode(raw);
        }
        void text(String value,boolean literal){
            if(value.isEmpty())return;
            node();
            if(literal){
                for(int i=0;i<value.length();){int c=value.codePointAt(i);if(!validChar(c))throw badXml();i+=Character.charCount(c);}
            }else{
                if(value.contains("]]>"))throw badXml();
                value=decode(value);
            }
            if(stack.isEmpty()){
                for(int i=0;i<value.length();i++)if(!ws(value.charAt(i)))throw badXml();
            }else stack.peek().content.add(value);
        }
        Element parse(){
            if(at("<?xml")&&p+5<input.length()&&ws(input.charAt(p+5))){
                p+=5;until("?>");node();
            }
            while(p<input.length()){
                if(at("<!--")){
                    p+=4;String comment=until("-->");if(comment.contains("--")||comment.endsWith("-"))throw badXml();node();
                }else if(at("<![CDATA[")){
                    if(stack.isEmpty())throw badXml();
                    p+=9;text(until("]]>"),true);
                }else if(at("<!")||at("<?"))throw badXml();
                else if(at("</")){
                    p+=2;String n=name();skip();expect('>');
                    if(stack.isEmpty()||!stack.pop().name.equals(n))throw badXml();
                }else if(at("<")){
                    p++;String n=name();node();
                    if(stack.size()>=32)throw badXml();
                    Map<String,String> attrs=new LinkedHashMap<>(),namespaces=new HashMap<>();
                    boolean empty;
                    while(true){
                        int before=p;skip();
                        if(at("/>")){p+=2;empty=true;break;}
                        if(at(">")){p++;empty=false;break;}
                        if(before==p)throw badXml();
                        String key=name();skip();expect('=');skip();String val=quoted();node();
                        if(attrs.put(key,val)!=null)throw badXml();
                        if("xmlns".equals(key))namespaces.put("",val);
                        else if(key.startsWith("xmlns:")){
                            String prefix=key.substring(6);
                            if("xmlns".equals(prefix)||"xml".equals(prefix)&&!"http://www.w3.org/XML/1998/namespace".equals(val)||val.isEmpty())throw badXml();
                            namespaces.put(prefix,val);
                        }
                    }
                    Element e=new Element(n,stack.peek(),namespaces);
                    Set<String> expanded=new HashSet<>();
                    for(String key:attrs.keySet()){
                        if("xmlns".equals(key)||key.startsWith("xmlns:"))continue;
                        int colon=key.indexOf(':');
                        String ns=colon<0?"":e.namespace(key.substring(0,colon));
                        if(!expanded.add(ns+"\u0000"+key.substring(colon+1)))throw badXml();
                    }
                    if(stack.isEmpty()){if(root!=null)throw badXml();root=e;}
                    else{stack.peek().children.add(e);stack.peek().content.add(e);}
                    if(!empty)stack.push(e);
                }else{
                    int end=input.indexOf('<',p);if(end<0)end=input.length();
                    String value=input.substring(p,end);p=end;text(value,false);
                }
            }
            if(root==null||!stack.isEmpty())throw badXml();return root;
        }
    }
    private static Element parseXml(String s){return new Xml(s).parse();}
    static final class Action {
        final String service,name;final Map<String,String> args;
        Action(String s,String n,Map<String,String> a){service=s;name=n;args=Collections.unmodifiableMap(a);}
        String get(String key){return args.getOrDefault(key,"");}
    }
    static Action parseSoap(String xml){
        Element env=parseXml(xml),body=env.child("Body",SOAP);
        if(!"Envelope".equals(env.local)||!SOAP.equals(env.ns)||body==null||body.children.size()!=1)
            throw new IllegalArgumentException("SOAP");
        Element action=body.children.get(0);
        String service=action.ns,name=action.local;
        if(!AV.equals(service)&&!RC.equals(service)&&!CM.equals(service))throw new IllegalArgumentException("SOAP service");
        Map<String,String> args=new LinkedHashMap<>();
        for(Element arg:action.children){
            if(args.size()>=24||args.put(arg.local,arg.text().trim())!=null)throw new IllegalArgumentException("SOAP arguments");
        }
        return new Action(service,name,args);
    }
    static final class Metadata{
        final String title,artist;
        Metadata(String t,String a){title=t;artist=a;}
    }
    static String text(String s,int max){
        if(s==null)return "";StringBuilder out=new StringBuilder();
        for(int i=0;i<s.length()&&out.length()<max;i++){
            char c=s.charAt(i);if(Character.isISOControl(c))out.append(' ');else out.append(c);
        }
        if(out.length()>0&&Character.isHighSurrogate(out.charAt(out.length()-1)))out.setLength(out.length()-1);
        return out.toString().trim();
    }
    static Metadata metadata(String raw){
        if(raw==null||raw.isEmpty()||raw.length()>32768)return new Metadata("","");
        try{
            String s=raw.trim();
            for(int i=0;i<2&&!s.startsWith("<")&&s.startsWith("&");i++)
                s=decode(s).trim();
            Element d=parseXml(s),title=d.find("title"),artist=d.find("artist");
            return new Metadata(text(title==null?"":title.text(),256),text(artist==null?"":artist.text(),256));
        }catch(Exception e){return new Metadata("","");}
    }
    static long parseTime(String value){
        if(value==null||value.length()<7||value.length()>11)throw new IllegalArgumentException("time");
        int hoursEnd=value.length()-6,hours=0;
        for(int i=0;i<hoursEnd;i++){
            char ch=value.charAt(i);if(ch<'0'||ch>'9')throw new IllegalArgumentException("time");
            hours=hours*10+ch-'0';
        }
        if(value.charAt(hoursEnd)!=':'||value.charAt(hoursEnd+3)!=':')throw new IllegalArgumentException("time");
        int minutes=twoDigits(value,hoursEnd+1),seconds=twoDigits(value,hoursEnd+4);
        if(minutes>59||seconds>59)throw new IllegalArgumentException("time");
        return (hours*3600L+minutes*60+seconds)*1000;
    }
    private static int twoDigits(String s,int offset){
        char a=s.charAt(offset),b=s.charAt(offset+1);
        if(a<'0'||a>'9'||b<'0'||b>'9')throw new IllegalArgumentException("time");
        return (a-'0')*10+b-'0';
    }
    static String time(long ms){
        long s=Math.max(0,ms)/1000;return String.format(Locale.ROOT,"%02d:%02d:%02d",s/3600,s/60%60,s%60);
    }
    static int volume(String s){
        if(!decimal(s,0,1,3))throw new IllegalArgumentException("volume");
        int n=Integer.parseInt(s);if(n>100)throw new IllegalArgumentException("volume");return n;
    }
    static boolean mute(String s){
        if("1".equals(s)||"true".equalsIgnoreCase(s))return true;
        if("0".equals(s)||"false".equalsIgnoreCase(s))return false;
        throw new IllegalArgumentException("mute");
    }
    static String response(Action a,String... pairs){
        StringBuilder b=new StringBuilder("<u:"+a.name+"Response xmlns:u=\""+a.service+"\">");
        for(int i=0;i<pairs.length;i+=2)b.append('<').append(pairs[i]).append('>').append(escape(pairs[i+1])).append("</").append(pairs[i]).append('>');
        return envelope(b.append("</u:").append(a.name).append("Response>").toString());
    }
    private static String envelope(String body){
        return XML+"<s:Envelope xmlns:s=\""+SOAP+"\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body>"+body+"</s:Body></s:Envelope>";
    }
    static String fault(int code,String reason){
        return envelope("<s:Fault><faultcode>s:Client</faultcode><faultstring>UPnPError</faultstring><detail><UPnPError xmlns=\"urn:schemas-upnp-org:control-1-0\"><errorCode>"
                +code+"</errorCode><errorDescription>"+escape(reason)+"</errorDescription></UPnPError></detail></s:Fault>");
    }
    // Compact SCPD table: action | in arguments | out arguments. Each variable is
    // declared once; LastChange is evented through GENA.
    private static final String[][] AV_ACTIONS={
        {"SetAVTransportURI","InstanceID,CurrentURI,CurrentURIMetaData",""},
        {"Play","InstanceID,Speed",""},{"Pause","InstanceID",""},{"Stop","InstanceID",""},
        {"Seek","InstanceID,Unit,Target",""},{"Next","InstanceID",""},{"Previous","InstanceID",""},{"SetPlayMode","InstanceID,NewPlayMode",""},
        {"GetTransportInfo","InstanceID","CurrentTransportState,CurrentTransportStatus,CurrentSpeed"},
        {"GetPositionInfo","InstanceID","Track,TrackDuration,TrackMetaData,TrackURI,RelTime,AbsTime,RelCount,AbsCount"},
        {"GetMediaInfo","InstanceID","NrTracks,MediaDuration,CurrentURI,CurrentURIMetaData,NextURI,NextURIMetaData,PlayMedium,RecordMedium,WriteStatus"},
        {"GetDeviceCapabilities","InstanceID","PlayMedia,RecMedia,RecQualityModes"},
        {"GetCurrentTransportActions","InstanceID","Actions"},{"GetTransportSettings","InstanceID","PlayMode,RecQualityMode"}
    };
    private static final String[][] RC_ACTIONS={{"GetVolume","InstanceID,Channel","CurrentVolume"},{"SetVolume","InstanceID,Channel,DesiredVolume",""},
        {"GetMute","InstanceID,Channel","CurrentMute"},{"SetMute","InstanceID,Channel,DesiredMute",""},
        {"ListPresets","InstanceID","CurrentPresetNameList"},{"SelectPreset","InstanceID,PresetName",""}};
    private static final String[][] CM_ACTIONS={{"GetProtocolInfo","","Source,Sink"},{"GetCurrentConnectionIDs","","ConnectionIDs"},
        {"GetCurrentConnectionInfo","ConnectionID","RcsID,AVTransportID,ProtocolInfo,PeerConnectionManager,PeerConnectionID,Direction,Status"}};
    private static String variable(String arg){
        switch(arg){
            case "InstanceID":return "A_ARG_TYPE_InstanceID";
            case "Channel":return "A_ARG_TYPE_Channel";
            case "Unit":return "A_ARG_TYPE_SeekMode";
            case "Target":return "A_ARG_TYPE_SeekTarget";
            case "CurrentURI":return "AVTransportURI";
            case "CurrentURIMetaData":return "AVTransportURIMetaData";
            case "NextURI":return "NextAVTransportURI";
            case "NextURIMetaData":return "NextAVTransportURIMetaData";
            case "Speed":case "CurrentSpeed":return "TransportPlaySpeed";
            case "CurrentTransportState":return "TransportState";
            case "CurrentTransportStatus":return "TransportStatus";
            case "Track":return "CurrentTrack";
            case "TrackDuration":return "CurrentTrackDuration";
            case "TrackMetaData":return "CurrentTrackMetaData";
            case "TrackURI":return "CurrentTrackURI";
            case "RelTime":return "RelativeTimePosition";
            case "AbsTime":return "AbsoluteTimePosition";
            case "RelCount":return "RelativeCounterPosition";
            case "AbsCount":return "AbsoluteCounterPosition";
            case "NrTracks":return "NumberOfTracks";
            case "MediaDuration":return "CurrentMediaDuration";
            case "PlayMedium":return "PlaybackStorageMedium";
            case "RecordMedium":return "RecordStorageMedium";
            case "WriteStatus":return "RecordMediumWriteStatus";
            case "PlayMedia":return "PossiblePlaybackStorageMedia";
            case "RecMedia":return "PossibleRecordStorageMedia";
            case "RecQualityModes":return "PossibleRecordQualityModes";
            case "CurrentVolume":case "DesiredVolume":return "Volume";
            case "CurrentMute":case "DesiredMute":return "Mute";
            case "Source":return "SourceProtocolInfo";
            case "Sink":return "SinkProtocolInfo";
            case "Actions":return "CurrentTransportActions";
            case "PlayMode":case "NewPlayMode":return "CurrentPlayMode";
            case "PresetName":return "A_ARG_TYPE_PresetName";
            case "CurrentPresetNameList":return "PresetNameList";
            case "RecQualityMode":return "CurrentRecordQualityMode";
            case "ConnectionIDs":return "CurrentConnectionIDs";
            case "ConnectionID":case "PeerConnectionID":return "A_ARG_TYPE_ConnectionID";
            case "RcsID":return "A_ARG_TYPE_RcsID";
            case "AVTransportID":return "A_ARG_TYPE_AVTransportID";
            case "ProtocolInfo":return "A_ARG_TYPE_ProtocolInfo";
            case "PeerConnectionManager":return "A_ARG_TYPE_ConnectionManager";
            case "Direction":return "A_ARG_TYPE_Direction";
            case "Status":return "A_ARG_TYPE_ConnectionStatus";
            default:return arg;
        }
    }
    private static final String AV_SCPD=buildScpd(AV),RC_SCPD=buildScpd(RC),CM_SCPD=buildScpd(CM);
    static String scpd(String service){return AV.equals(service)?AV_SCPD:RC.equals(service)?RC_SCPD:CM_SCPD;}
    private static String buildScpd(String service){
        String[][] actions=AV.equals(service)?AV_ACTIONS:RC.equals(service)?RC_ACTIONS:CM_ACTIONS;
        StringBuilder b=new StringBuilder(XML+"<scpd xmlns=\"urn:schemas-upnp-org:service-1-0\"><specVersion><major>1</major><minor>0</minor></specVersion><actionList>");
        Set<String> vars=new LinkedHashSet<>();
        for(String[] a:actions){
            b.append("<action><name>").append(a[0]).append("</name>");
            if(!a[1].isEmpty()||!a[2].isEmpty()){
                b.append("<argumentList>");
                for(int i=1;i<=2;i++)if(!a[i].isEmpty())for(String arg:a[i].split(",")){
                    String var=variable(arg);vars.add(var);
                    b.append("<argument><name>").append(arg).append("</name><direction>").append(i==1?"in":"out")
                            .append("</direction><relatedStateVariable>").append(var).append("</relatedStateVariable></argument>");
                }
                b.append("</argumentList>");
            }
            b.append("</action>");
        }
        b.append("</actionList><serviceStateTable>");
        for(String v:vars){
            String type=v.equals("A_ARG_TYPE_InstanceID")||v.equals("CurrentTrack")||v.equals("NumberOfTracks")?"ui4":v.equals("Volume")?"ui2":v.equals("Mute")?"boolean":v.endsWith("CounterPosition")||v.equals("A_ARG_TYPE_ConnectionID")||v.equals("A_ARG_TYPE_RcsID")||v.equals("A_ARG_TYPE_AVTransportID")?"i4":"string";
            b.append("<stateVariable sendEvents=\"").append(CM.equals(service)&&(v.equals("SourceProtocolInfo")||v.equals("SinkProtocolInfo")||v.equals("CurrentConnectionIDs"))?"yes":"no").append("\"><name>").append(v).append("</name><dataType>").append(type).append("</dataType>");
            if(v.equals("Volume"))b.append("<allowedValueRange><minimum>0</minimum><maximum>100</maximum><step>1</step></allowedValueRange>");
            if(v.equals("A_ARG_TYPE_Channel"))b.append("<allowedValueList><allowedValue>Master</allowedValue></allowedValueList>");
            if(v.equals("A_ARG_TYPE_SeekMode"))b.append("<allowedValueList><allowedValue>REL_TIME</allowedValue></allowedValueList>");
            if(v.equals("A_ARG_TYPE_Direction"))b.append("<allowedValueList><allowedValue>Input</allowedValue><allowedValue>Output</allowedValue></allowedValueList>");
            if(v.equals("A_ARG_TYPE_ConnectionStatus"))b.append("<allowedValueList><allowedValue>OK</allowedValue><allowedValue>ContentFormatMismatch</allowedValue><allowedValue>InsufficientBandwidth</allowedValue><allowedValue>UnreliableChannel</allowedValue><allowedValue>Unknown</allowedValue></allowedValueList>");
            if(v.equals("CurrentPlayMode"))b.append("<allowedValueList><allowedValue>NORMAL</allowedValue></allowedValueList>");
            if(v.equals("A_ARG_TYPE_PresetName"))b.append("<allowedValueList><allowedValue>FactoryDefaults</allowedValue></allowedValueList>");
            b.append("</stateVariable>");
        }
        if(AV.equals(service)||RC.equals(service))b.append("<stateVariable sendEvents=\"yes\"><name>LastChange</name><dataType>string</dataType></stateVariable>");
        return b.append("</serviceStateTable></scpd>").toString();
    }

    static final class Callback{
        final InetAddress address;final int port;final String target;
        Callback(InetAddress address,int port,String target){this.address=address;this.port=port;this.target=target;}
    }
    static Callback callback(String header)throws Exception{
        if(header==null||header.length()>8192)throw new IllegalArgumentException("callback");
        int begin=header.indexOf('<'),end=header.indexOf('>',begin+1);
        if(begin<0||end<0||!header.substring(0,begin).trim().isEmpty()||end-begin-1>512)throw new IllegalArgumentException("callback");
        URI u=new URI(header.substring(begin+1,end));
        String host=u.getHost();
        if(!"http".equalsIgnoreCase(u.getScheme())||host==null
                ||u.getRawUserInfo()!=null||u.getRawFragment()!=null||u.getPort()==0||u.getPort()>65535)
            throw new IllegalArgumentException("callback");
        if(!u.getRawAuthority().equals(host+(u.getPort()<0?"":":"+u.getPort())))throw new IllegalArgumentException("callback");
        byte[] bytes=new byte[4];int start=0;
        for(int i=0;i<4;i++){
            int octetEnd=host.indexOf('.',start);
            if(i==3){if(octetEnd>=0)throw new IllegalArgumentException("callback");octetEnd=host.length();}
            int len=octetEnd-start;
            if(len<1||len>3||len>1&&host.charAt(start)=='0')throw new IllegalArgumentException("callback");
            int n=0;
            for(int j=start;j<octetEnd;j++){
                char ch=host.charAt(j);if(ch<'0'||ch>'9')throw new IllegalArgumentException("callback");
                n=n*10+ch-'0';
            }
            if(n>255)throw new IllegalArgumentException("callback");
            bytes[i]=(byte)n;start=octetEnd+1;
        }
        InetAddress ip=InetAddress.getByAddress(bytes);
        if(!LanMediaUrl.privateV4(ip))throw new IllegalArgumentException("callback");
        String path=u.getRawPath();if(path==null||path.isEmpty())path="/";
        if(u.getRawQuery()!=null)path+="?"+u.getRawQuery();
        for(int i=0;i<path.length();i++)if(path.charAt(i)<33||path.charAt(i)>126)throw new IllegalArgumentException("callback");
        return new Callback(ip,u.getPort()<0?80:u.getPort(),path);
    }
    static int timeout(String value){
        if(value==null||"Second-infinite".equalsIgnoreCase(value))return 1800;
        if(!value.regionMatches(true,0,"Second-",0,7)||!decimal(value,7,1,10))throw new IllegalArgumentException("timeout");
        long seconds=0;
        for(int i=7;i<value.length();i++)seconds=seconds*10+value.charAt(i)-'0';
        return (int)Math.max(300,Math.min(1800,seconds));
    }
    static boolean normalPlayMode(String mode){return "NORMAL".equals(mode);}
    static boolean factoryPreset(String preset){return "FactoryDefaults".equals(preset);}
    static String actions(boolean loaded){return loaded?"Play,Stop,Pause,Seek":"Play,Stop";}
    static String transportEvent(String state,String uri,String metadata,boolean loaded){
        return "<Event xmlns=\"urn:schemas-upnp-org:metadata-1-0/AVT/\"><InstanceID val=\"0\">"
                +val("TransportState",state)+val("TransportStatus","OK")+val("AVTransportURI",uri)
                +val("CurrentTrackURI",uri)+val("CurrentTrackMetaData",metadata)+val("CurrentTransportActions",actions(loaded))
                +"</InstanceID></Event>";
    }
    private static String val(String name,String value){return "<"+name+" val=\""+escape(value)+"\"/>";}
    static String renderingEvent(int volume,boolean mute){
        return "<Event xmlns=\"urn:schemas-upnp-org:metadata-1-0/RCS/\"><InstanceID val=\"0\"><Volume channel=\"Master\" val=\""
                +volume+"\"/><Mute channel=\"Master\" val=\""+(mute?1:0)+"\"/></InstanceID></Event>";
    }
    private static String property(String name,String value){return "<e:property><"+name+">"+escape(value)+"</"+name+"></e:property>";}
    static String lastChange(String event){return propertyset(property("LastChange",event));}
    static String connectionEvent(){return propertyset(property("SourceProtocolInfo","")+property("SinkProtocolInfo",SINK)+property("CurrentConnectionIDs","0"));}
    private static String propertyset(String properties){return XML+"<e:propertyset xmlns:e=\"urn:schemas-upnp-org:event-1-0\">"+properties+"</e:propertyset>";}
}
