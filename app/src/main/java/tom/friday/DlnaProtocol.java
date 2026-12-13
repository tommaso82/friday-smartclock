package tom.friday;

import java.io.*;
import java.util.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;
import org.xml.sax.InputSource;

/** Small, bounded UPnP MediaRenderer wire codec. No Android dependency. */
final class DlnaProtocol {
    static final String DEVICE="urn:schemas-upnp-org:device:MediaRenderer:1";
    static final String AV="urn:schemas-upnp-org:service:AVTransport:1";
    static final String RC="urn:schemas-upnp-org:service:RenderingControl:1";
    static final String CM="urn:schemas-upnp-org:service:ConnectionManager:1";
    static final String SOAP="http://schemas.xmlsoap.org/soap/envelope/";
    static final String SERVER="Android/10 UPnP/1.0 Friday/0.7.0";
    static final String SINK="http-get:*:video/mp4:*,http-get:*:video/x-matroska:*,http-get:*:video/webm:*,http-get:*:application/vnd.apple.mpegurl:*,http-get:*:audio/mpeg:*,http-get:*:audio/mp4:*,http-get:*:audio/aac:*,http-get:*:audio/flac:*,http-get:*:audio/ogg:*,http-get:*:audio/wav:*";
    private static final String XML="<?xml version=\"1.0\" encoding=\"UTF-8\"?>";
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
    static String description(String udn){
        return XML+"<root xmlns=\"urn:schemas-upnp-org:device-1-0\"><specVersion><major>1</major><minor>0</minor></specVersion>"
                +"<device><deviceType>"+DEVICE+"</deviceType><friendlyName>Friday Smart Clock</friendlyName>"
                +"<manufacturer>Friday</manufacturer><modelName>Friday Smart Clock</modelName><modelNumber>0.7.0</modelNumber><UDN>"+escape(udn)+"</UDN>"
                +"<serviceList>"+service(AV,"AVTransport","avtransport")+service(RC,"RenderingControl","rendering")
                +service(CM,"ConnectionManager","connection")+"</serviceList><presentationURL>/</presentationURL></device></root>";
    }
    private static String service(String type,String id,String path){
        return "<service><serviceType>"+type+"</serviceType><serviceId>urn:upnp-org:serviceId:"+id+"</serviceId><SCPDURL>/"+path
                +".xml</SCPDURL><controlURL>/"+path+"/control</controlURL><eventSubURL>/"+path+"/event</eventSubURL></service>";
    }
    static String[] targets(String udn){return new String[]{"upnp:rootdevice",udn,DEVICE,AV,RC,CM};}
    static String usn(String udn,String target){return udn.equals(target)?udn:udn+"::"+target;}
    static List<String> searchTargets(String request,String udn){
        if(request==null||request.length()>8192)return Collections.emptyList();
        String[] lines=request.split("\\r?\\n");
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
                +"\r\nSERVER: "+SERVER+"\r\nST: "+target+"\r\nUSN: "+usn(udn,target)+"\r\n\r\n";
    }
    static String notify(String udn,String target,String location,boolean alive){
        return "NOTIFY * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nNT: "+target+"\r\nNTS: ssdp:"
                +(alive?"alive":"byebye")+"\r\nUSN: "+usn(udn,target)
                +(alive?"\r\nCACHE-CONTROL: max-age=60\r\nLOCATION: "+location+"\r\nSERVER: "+SERVER:"")+"\r\n\r\n";
    }
    private static Document parseXml(String s)throws Exception{
        if(s==null||s.length()>32768||s.toUpperCase(Locale.ROOT).contains("<!DOCTYPE")||
                s.toUpperCase(Locale.ROOT).contains("<!ENTITY"))throw new IllegalArgumentException("XML");
        DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);f.setExpandEntityReferences(false);
        for(String feature:new String[]{"http://xml.org/sax/features/external-general-entities","http://xml.org/sax/features/external-parameter-entities"}){
            try{f.setFeature(feature,false);}catch(javax.xml.parsers.ParserConfigurationException ignored){}
        }
        javax.xml.parsers.DocumentBuilder b=f.newDocumentBuilder();
        b.setEntityResolver((pub,sys)->{throw new org.xml.sax.SAXException("External entity");});
        b.setErrorHandler(new org.xml.sax.helpers.DefaultHandler(){
            @Override public void error(org.xml.sax.SAXParseException e)throws org.xml.sax.SAXException{throw e;}
            @Override public void fatalError(org.xml.sax.SAXParseException e)throws org.xml.sax.SAXException{throw e;}
        });
        Document doc=b.parse(new InputSource(new StringReader(s)));
        // Bound tree traversal before getTextContent() (which may recurse).
        Node root=doc.getDocumentElement(),n=root;int depth=1,count=0;
        while(n!=null){
            if(depth>32||++count>4096)throw new IllegalArgumentException("XML structure");
            if(n.getFirstChild()!=null){n=n.getFirstChild();depth++;continue;}
            while(n!=root&&n.getNextSibling()==null){n=n.getParentNode();depth--;}
            if(n==root)break;
            n=n.getNextSibling();
        }
        return doc;
    }
    private static Element child(Element parent,String local){
        for(Node n=parent.getFirstChild();n!=null;n=n.getNextSibling())
            if(n instanceof Element&&(local.equals(n.getLocalName())||local.equals(n.getNodeName())))return (Element)n;
        return null;
    }
    static final class Action {
        final String service,name;final Map<String,String> args;
        Action(String s,String n,Map<String,String> a){service=s;name=n;args=Collections.unmodifiableMap(a);}
        String get(String key){return args.getOrDefault(key,"");}
    }
    static Action parseSoap(String xml)throws Exception{
        Element env=parseXml(xml).getDocumentElement(),body=child(env,"Body");
        if(!"Envelope".equals(env.getLocalName())||!SOAP.equals(env.getNamespaceURI())||body==null||!SOAP.equals(body.getNamespaceURI()))
            throw new IllegalArgumentException("SOAP");
        Element action=null;
        for(Node n=body.getFirstChild();n!=null;n=n.getNextSibling())if(n instanceof Element){
            if(action!=null)throw new IllegalArgumentException("SOAP action");action=(Element)n;
        }
        if(action==null)throw new IllegalArgumentException("SOAP action");
        String service=action.getNamespaceURI(),name=action.getLocalName();
        if(!AV.equals(service)&&!RC.equals(service)&&!CM.equals(service))throw new IllegalArgumentException("SOAP service");
        Map<String,String> args=new LinkedHashMap<>();
        for(Node n=action.getFirstChild();n!=null;n=n.getNextSibling())if(n instanceof Element){
            String key=n.getLocalName();if(key==null)key=n.getNodeName();
            if(args.size()>=24||args.put(key,n.getTextContent().trim())!=null)throw new IllegalArgumentException("SOAP arguments");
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
        if(raw==null||raw.isEmpty())return new Metadata("","");
        try{
            String s=raw.trim();
            for(int i=0;i<2&&!s.startsWith("<")&&s.startsWith("&");i++)
                s=parseXml("<x>"+s+"</x>").getDocumentElement().getTextContent().trim();
            Document d=parseXml(s);
            NodeList titles=d.getElementsByTagNameNS("*","title"),artists=d.getElementsByTagNameNS("*","artist");
            return new Metadata(text(titles.getLength()==0?"":titles.item(0).getTextContent(),256),
                    text(artists.getLength()==0?"":artists.item(0).getTextContent(),256));
        }catch(Exception e){return new Metadata("","");}
    }
    static long parseTime(String value){
        if(value==null||!value.matches("[0-9]{1,5}:[0-5][0-9]:[0-5][0-9]"))throw new IllegalArgumentException("time");
        String[] a=value.split(":");return (Long.parseLong(a[0])*3600+Integer.parseInt(a[1])*60+Integer.parseInt(a[2]))*1000;
    }
    static String time(long ms){
        long s=Math.max(0,ms)/1000;return String.format(Locale.ROOT,"%02d:%02d:%02d",s/3600,s/60%60,s%60);
    }
    static int volume(String s){
        if(s==null||!s.matches("[0-9]{1,3}"))throw new IllegalArgumentException("volume");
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
    // declared once; minimal non-evented renderer (no GENA subscriptions).
    private static final String[][] AV_ACTIONS={
        {"SetAVTransportURI","InstanceID,CurrentURI,CurrentURIMetaData",""},
        {"Play","InstanceID,Speed",""},{"Pause","InstanceID",""},{"Stop","InstanceID",""},
        {"Seek","InstanceID,Unit,Target",""},
        {"GetTransportInfo","InstanceID","CurrentTransportState,CurrentTransportStatus,CurrentSpeed"},
        {"GetPositionInfo","InstanceID","Track,TrackDuration,TrackMetaData,TrackURI,RelTime,AbsTime,RelCount,AbsCount"},
        {"GetMediaInfo","InstanceID","NrTracks,MediaDuration,CurrentURI,CurrentURIMetaData,NextURI,NextURIMetaData,PlayMedium,RecordMedium,WriteStatus"},
        {"GetDeviceCapabilities","InstanceID","PlayMedia,RecMedia,RecQualityModes"}
    };
    private static final String[][] RC_ACTIONS={{"GetVolume","InstanceID,Channel","CurrentVolume"},{"SetVolume","InstanceID,Channel,DesiredVolume",""},
        {"GetMute","InstanceID,Channel","CurrentMute"},{"SetMute","InstanceID,Channel,DesiredMute",""}};
    private static final String[][] CM_ACTIONS={{"GetProtocolInfo","","Source,Sink"}};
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
            default:return arg;
        }
    }
    static String scpd(String service){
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
            String type=v.equals("A_ARG_TYPE_InstanceID")||v.equals("CurrentTrack")||v.equals("NumberOfTracks")?"ui4":v.equals("Volume")?"ui2":v.equals("Mute")?"boolean":v.endsWith("CounterPosition")?"i4":"string";
            b.append("<stateVariable sendEvents=\"no\"><name>").append(v).append("</name><dataType>").append(type).append("</dataType>");
            if(v.equals("Volume"))b.append("<allowedValueRange><minimum>0</minimum><maximum>100</maximum><step>1</step></allowedValueRange>");
            if(v.equals("A_ARG_TYPE_Channel"))b.append("<allowedValueList><allowedValue>Master</allowedValue></allowedValueList>");
            if(v.equals("A_ARG_TYPE_SeekMode"))b.append("<allowedValueList><allowedValue>REL_TIME</allowedValue></allowedValueList>");
            b.append("</stateVariable>");
        }
        return b.append("</serviceStateTable></scpd>").toString();
    }
}
