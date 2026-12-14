package tom.friday;

import org.junit.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.xml.parsers.DocumentBuilderFactory;
import org.xml.sax.InputSource;
import static org.junit.Assert.*;

public class DlnaProtocolTest {
    private static final String UDN="uuid:00000000-0000-4000-8000-000000000001";
    private static String soap(String service,String action,String args){
        return "<env:Envelope xmlns:env=\""+DlnaProtocol.SOAP+"\"><env:Body><alt:"+action+" xmlns:alt=\""+service+"\">"
                +args+"</alt:"+action+"></env:Body></env:Envelope>";
    }
    @Test public void descriptionAndScpdAreXml()throws Exception{
        String description=DlnaProtocol.description(UDN);
        assertTrue(description.contains("Friday Smart Clock"));assertTrue(description.contains(UDN));assertTrue(description.contains(DlnaProtocol.DEVICE));
        for(String service:new String[]{DlnaProtocol.AV,DlnaProtocol.RC,DlnaProtocol.CM}){
            assertTrue(description.contains(service));
            String scpd=DlnaProtocol.scpd(service);
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new InputSource(new StringReader(scpd)));
            assertTrue(scpd.contains("<serviceStateTable>"));assertTrue(scpd.contains("<actionList>"));
        }
        assertTrue(DlnaProtocol.scpd(DlnaProtocol.AV).contains("SetAVTransportURI"));
        assertTrue(DlnaProtocol.scpd(DlnaProtocol.RC).contains("SetVolume"));
        assertTrue(DlnaProtocol.scpd(DlnaProtocol.CM).contains("GetProtocolInfo"));
        assertTrue(DlnaProtocol.SINK.contains("video/webm"));assertTrue(DlnaProtocol.SINK.contains("audio/flac"));
    }
    @Test public void discoverySpecificAndAll(){
        String search="M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 2\r\nST: ";
        assertEquals(Collections.singletonList(DlnaProtocol.DEVICE),DlnaProtocol.searchTargets(search+DlnaProtocol.DEVICE+"\r\n\r\n",UDN));
        assertEquals(6,DlnaProtocol.searchTargets(search+"ssdp:all\r\n\r\n",UDN).size());
        assertEquals(Collections.singletonList(UDN),DlnaProtocol.searchTargets(search+UDN+"\r\n\r\n",UDN));
        assertTrue(DlnaProtocol.searchTargets(search+"unknown",UDN).isEmpty());
        assertTrue(DlnaProtocol.searchTargets(search.replace("ssdp:discover","invalid")+DlnaProtocol.DEVICE,UDN).isEmpty());
        String loc="http://192.168.1.20:8200/description.xml";
        String reply=DlnaProtocol.searchReply(UDN,DlnaProtocol.DEVICE,loc);
        assertTrue(reply.startsWith("HTTP/1.1 200 OK\r\n"));assertTrue(reply.contains("EXT:\r\n"));
        assertTrue(reply.contains("LOCATION: "+loc));assertTrue(reply.contains("USN: "+UDN+"::"+DlnaProtocol.DEVICE));
        String alive=DlnaProtocol.notify(UDN,"upnp:rootdevice",loc,true);
        assertTrue(alive.contains("NTS: ssdp:alive"));assertTrue(alive.contains("NT: upnp:rootdevice"));assertTrue(alive.contains(loc));
        String bye=DlnaProtocol.notify(UDN,UDN,loc,false);
        assertTrue(bye.contains("NTS: ssdp:byebye"));assertFalse(bye.contains("LOCATION:"));assertTrue(bye.contains("USN: "+UDN+"\r\n"));
    }
    @Test public void soapUriAndDoubleEscapedMetadata()throws Exception{
        String uri="http://192.168.1.20:8096/video?x=1&y=2";
        String didl="<DIDL-Lite xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\"><item>"
                +"<dc:title>Rock &amp; Roll &#x26; &#65; &quot;B&quot; &apos;C&apos; &lt;D&gt;</dc:title><upnp:artist>Test Artist</upnp:artist></item></DIDL-Lite>";
        for(String metadata:new String[]{DlnaProtocol.escape(didl),DlnaProtocol.escape(DlnaProtocol.escape(didl))}){
            DlnaProtocol.Action a=DlnaProtocol.parseSoap(soap(DlnaProtocol.AV,"SetAVTransportURI","<InstanceID>0</InstanceID><CurrentURI>"
                    +DlnaProtocol.escape(uri)+"</CurrentURI><CurrentURIMetaData>"+metadata+"</CurrentURIMetaData>"));
            assertEquals("SetAVTransportURI",a.name);assertEquals(DlnaProtocol.AV,a.service);
            assertEquals(uri,a.get("CurrentURI"));
            DlnaProtocol.Metadata m=DlnaProtocol.metadata(a.get("CurrentURIMetaData"));
            assertEquals("Rock & Roll & A \"B\" 'C' <D>",m.title);assertEquals("Test Artist",m.artist);
            String response=DlnaProtocol.response(a,"Fixture",uri);
            assertTrue(response.contains("SetAVTransportURIResponse"));assertTrue(response.contains("&amp;y=2"));
        }
    }
    @Test public void rejectsInvalidXmlAndArguments(){
        assertThrows(IllegalArgumentException.class,()->DlnaProtocol.parseSoap("<!DOCTYPE x><x/>"));
        assertThrows(IllegalArgumentException.class,()->DlnaProtocol.parseSoap(soap(DlnaProtocol.AV,"Play","<Speed>1</Speed><Speed>2</Speed>")));
        assertThrows(IllegalArgumentException.class,()->DlnaProtocol.parseSoap(soap("urn:invalid","Play","")));
        assertEquals("",DlnaProtocol.metadata("<!DOCTYPE x><x/>").title);
        assertTrue(DlnaProtocol.fault(710,"Seek not supported").contains("<errorCode>710</errorCode>"));
        String deep="<x>"+String.join("",Collections.nCopies(40,"<x>"))+"text"+String.join("",Collections.nCopies(40,"</x>"))+"</x>";
        assertEquals("",DlnaProtocol.metadata(deep).title);
    }
    @Test public void seekVolumeAndMute()throws Exception{
        DlnaProtocol.Action seek=DlnaProtocol.parseSoap(soap(DlnaProtocol.AV,"Seek","<InstanceID>0</InstanceID><Unit>REL_TIME</Unit><Target>01:02:03</Target>"));
        assertEquals("REL_TIME",seek.get("Unit"));assertEquals(3723000L,DlnaProtocol.parseTime(seek.get("Target")));
        assertEquals("01:02:03",DlnaProtocol.time(3723999));assertEquals("00:00:00",DlnaProtocol.time(-1));
        assertThrows(IllegalArgumentException.class,()->DlnaProtocol.parseTime("00:60:00"));
        assertThrows(IllegalArgumentException.class,()->DlnaProtocol.parseTime("-01:02:03"));
        DlnaProtocol.Action volume=DlnaProtocol.parseSoap(soap(DlnaProtocol.RC,"SetVolume","<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredVolume>75</DesiredVolume>"));
        assertEquals(75,DlnaProtocol.volume(volume.get("DesiredVolume")));
        assertEquals(0,DlnaProtocol.volume("0"));assertEquals(100,DlnaProtocol.volume("100"));
        assertThrows(IllegalArgumentException.class,()->DlnaProtocol.volume("101"));
        assertThrows(IllegalArgumentException.class,()->DlnaProtocol.volume("-1"));
        assertTrue(DlnaProtocol.mute("1"));assertFalse(DlnaProtocol.mute("false"));
    }
    private static LanMediaServer.Request request(String raw)throws Exception{
        return LanMediaServer.readRequest(new ByteArrayInputStream(raw.getBytes(StandardCharsets.UTF_8)));
    }
    private static String repeated(int n){char[] chars=new char[n];Arrays.fill(chars,'x');return new String(chars);}
    @Test public void pinAndOrigin(){
        assertEquals("0582",LanMediaServer.sanitizePin("bad"));assertEquals("0582",LanMediaServer.sanitizePin("bad pin"));
        assertEquals("0582",LanMediaServer.sanitizePin("test\u00e0"));assertEquals("0582",LanMediaServer.sanitizePin(repeated(13)));
        assertEquals("aB23!",LanMediaServer.sanitizePin("aB23!"));
        assertTrue(LanMediaServer.pinMatches("aB23!","aB23!"));assertFalse(LanMediaServer.pinMatches("ab23!","aB23!"));
        assertFalse(LanMediaServer.pinMatches("aB23","aB23!"));assertFalse(LanMediaServer.pinMatches(null,"aB23!"));
        assertTrue(LanMediaServer.originAllowed(null,"192.168.1.20:8200"));
        assertTrue(LanMediaServer.originAllowed("http://192.168.1.20:8200","192.168.1.20:8200"));
        assertFalse(LanMediaServer.originAllowed("https://192.168.1.20:8200","192.168.1.20:8200"));
        assertFalse(LanMediaServer.originAllowed("http://other.invalid:8200","192.168.1.20:8200"));
        assertFalse(LanMediaServer.originAllowed("null","192.168.1.20:8200"));
    }
    @Test public void boundedJsonNesting()throws Exception{
        LanMediaServer.checkJsonDepth("{\"title\":\"[{}]\"}");
        assertThrows(LanMediaServer.HttpError.class,()->LanMediaServer.checkJsonDepth("{\"a\":"+String.join("",Collections.nCopies(9,"["))+String.join("",Collections.nCopies(9,"]"))+"}"));
    }
    @Test public void httpBoundsAndSingleRequest()throws Exception{
        String host="Host: 192.168.1.20:8200\r\n";
        LanMediaServer.Request get=request("GET /api/status HTTP/1.1\r\n"+host+"X-Friday-Pin: test\r\n\r\n");
        assertEquals("/api/status",get.path);assertEquals("test",get.header("x-friday-pin"));assertEquals("",get.body);
        String payload=repeated(LanMediaServer.MAX_BODY);
        LanMediaServer.Request post=request("POST /api/play HTTP/1.1\r\n"+host+"Content-Length: "+payload.length()+"\r\n\r\n"+payload);
        assertEquals(LanMediaServer.MAX_BODY,post.body.length());
        assertEquals(413,assertThrows(LanMediaServer.HttpError.class,()->request("POST / HTTP/1.1\r\n"+host+"Content-Length: 32769\r\n\r\n")).code);
        assertEquals(431,assertThrows(LanMediaServer.HttpError.class,()->request("GET / HTTP/1.1\r\nX-Test: "+repeated(8192)+"\r\n\r\n")).code);
        assertEquals(400,assertThrows(LanMediaServer.HttpError.class,()->request("POST / HTTP/1.1\r\n"+host+"Content-Length: 1\r\nContent-Length: 2\r\n\r\na")).code);
        assertEquals(400,assertThrows(LanMediaServer.HttpError.class,()->request("POST / HTTP/1.1\r\n"+host+"Transfer-Encoding: chunked\r\n\r\n")).code);
        assertEquals(411,assertThrows(LanMediaServer.HttpError.class,()->request("POST / HTTP/1.1\r\n"+host+"\r\n")).code);
        assertEquals(400,assertThrows(LanMediaServer.HttpError.class,()->request("POST / HTTP/1.1\r\n"+host+"Content-Length: 2\r\n\r\nx")).code);
    }
    @Test public void namespacesPrologCommentsCdataAndEmptyArguments(){
        String xml="<?xml version='1.0' encoding='UTF-8'?><!--before-->"
                +"<Envelope xmlns='"+DlnaProtocol.SOAP+"'><Body><GetTransportInfo xmlns='"+DlnaProtocol.AV+"'>"
                +"<InstanceID>0</InstanceID><Extra xmlns=''><![CDATA[a&b<x>]]><!--inside-->&#x1F600;</Extra>"
                +"<Empty/></GetTransportInfo></Body></Envelope><!--after-->";
        DlnaProtocol.Action a=DlnaProtocol.parseSoap(xml);
        assertEquals(DlnaProtocol.AV,a.service);assertEquals("GetTransportInfo",a.name);
        assertEquals("0",a.get("InstanceID"));assertEquals("a&b<x>"+new String(Character.toChars(0x1f600)),a.get("Extra"));
        assertTrue(a.args.containsKey("Empty"));assertEquals("",a.get("Empty"));
        String inherited="<s:Envelope xmlns:s='"+DlnaProtocol.SOAP+"' xmlns:v='"+DlnaProtocol.CM+"'><s:Body><v:GetProtocolInfo/></s:Body></s:Envelope>";
        assertEquals(DlnaProtocol.CM,DlnaProtocol.parseSoap(inherited).service);
        String scope="<s:Envelope xmlns:s='"+DlnaProtocol.SOAP+"' xmlns:v='urn:wrong'><s:Body><v:GetVolume xmlns:v='"+DlnaProtocol.RC+"'><InstanceID>0</InstanceID></v:GetVolume></s:Body></s:Envelope>";
        assertEquals(DlnaProtocol.RC,DlnaProtocol.parseSoap(scope).service);
        DlnaProtocol.Metadata m=DlnaProtocol.metadata("<d xmlns='urn:didl'><item><title><![CDATA[A & B]]></title><x:artist xmlns:x='urn:artist'>A&#32;B</x:artist></item></d>");
        assertEquals("A & B",m.title);assertEquals("A B",m.artist);
    }
    @Test public void xmlLimitsAndMalformedInputs(){
        for(String xml:new String[]{"<!DOCTYPE x><x/>","<!ENTITY x 'test'><x/>","<x><!DOCTYPE a></x>",
                "<x><!ENTITY y 'test'></x>","<x/> <y/>","<x><y></x>","<x a='1' a='2'/>","<p:x/>",
                "<x a='&unknown;'/>","<x>&#0;</x>","<x>&#xD800;</x>","<x>&#x110000;</x>",
                "<x>&amp</x>","<x><![CDATA[unfinished</x>","<x><!--bad--comment--></x>"})
            assertThrows(IllegalArgumentException.class,()->DlnaProtocol.parseSoap(xml));
        for(String entity:new String[]{"&unknown;","&#0;","&#xD800;","&#x110000;"})
            assertThrows(IllegalArgumentException.class,()->DlnaProtocol.parseSoap(soap(DlnaProtocol.AV,"Play","<Speed>"+entity+"</Speed>")));
        String depthOk=String.join("",Collections.nCopies(29,"<a>"))+String.join("",Collections.nCopies(29,"</a>"));
        assertEquals("Play",DlnaProtocol.parseSoap(soap(DlnaProtocol.AV,"Play",depthOk)).name);
        String depthBad="<a>"+depthOk+"</a>";
        assertThrows(IllegalArgumentException.class,()->DlnaProtocol.parseSoap(soap(DlnaProtocol.AV,"Play",depthBad)));
        String nodes=String.join("",Collections.nCopies(4097,"<a/>"));
        assertThrows(IllegalArgumentException.class,()->DlnaProtocol.parseSoap(soap(DlnaProtocol.AV,"Play","<Args>"+nodes+"</Args>")));
        StringBuilder args=new StringBuilder();for(int i=0;i<24;i++)args.append("<a").append(i).append("/>");
        assertEquals(24,DlnaProtocol.parseSoap(soap(DlnaProtocol.AV,"Play",args.toString())).args.size());
        assertThrows(IllegalArgumentException.class,()->DlnaProtocol.parseSoap(soap(DlnaProtocol.AV,"Play",args+"<extra/>")));
        assertThrows(IllegalArgumentException.class,()->DlnaProtocol.parseSoap(soap(DlnaProtocol.AV,"Play","<a>"+repeated(32768)+"</a>")));
        assertEquals("",DlnaProtocol.metadata("&lt;!DOCTYPE x&gt;&lt;x&gt;&lt;title&gt;bad&lt;/title&gt;&lt;/x&gt;").title);
    }
    @Test public void windowsDescriptionAndEventedScpd(){
        String desc=DlnaProtocol.description(UDN);
        for(String token:new String[]{"DMR-1.50","MS_DigitalMediaDeviceClass_DMR_V001","Multimedia.DMR",
                "xmlns:dlna=","xmlns:pnpx=","xmlns:df=","Friday Smart Clock Media Renderer","<serialNumber>00000000000040008000000000000001</serialNumber>","<modelNumber>0.7.2</modelNumber>"})
            assertTrue(token,desc.contains(token));
        String av=DlnaProtocol.scpd(DlnaProtocol.AV),rc=DlnaProtocol.scpd(DlnaProtocol.RC),cm=DlnaProtocol.scpd(DlnaProtocol.CM);
        for(String action:new String[]{"GetCurrentTransportActions","GetTransportSettings"})assertTrue(av.contains("<name>"+action+"</name>"));
        for(String action:new String[]{"GetCurrentConnectionIDs","GetCurrentConnectionInfo"})assertTrue(cm.contains("<name>"+action+"</name>"));
        String last="<stateVariable sendEvents=\"yes\"><name>LastChange</name><dataType>string</dataType></stateVariable>";
        assertTrue(av.contains(last));assertTrue(rc.contains(last));
        for(String mime:new String[]{"video/mpeg","video/3gpp","audio/x-m4a","audio/L16"})assertTrue(DlnaProtocol.SINK.contains(mime));
        assertEquals("Play,Stop,Pause,Seek",DlnaProtocol.actions(true));assertEquals("Play,Stop",DlnaProtocol.actions(false));
        String reply=DlnaProtocol.searchReply(UDN,DlnaProtocol.DEVICE,"http://192.168.1.20:8200/description.xml");
        assertTrue(reply.contains("SERVER: Android/10 UPnP/1.0 Friday/0.7.2\r\n"));assertTrue(reply.contains("CONTENT-LENGTH: 0\r\n"));
        assertTrue(reply.matches("(?s).*DATE: [A-Z][a-z]{2}, [0-9]{2} [A-Z][a-z]{2} [0-9]{4} [0-9:]{8} GMT\r\n.*"));
    }
    @Test public void bodylessMethods(){
        for(String method:new String[]{"HEAD","SUBSCRIBE","UNSUBSCRIBE"}){
            String header=method+" /avtransport/event HTTP/1.1\r\nHost: 192.168.1.20:8200\r\n";
            assertEquals(method,assertRequest(header+"\r\n").method);
            assertEquals("",assertRequest(header+"Content-Length: 0\r\n\r\n").body);
            assertEquals(400,assertThrows(LanMediaServer.HttpError.class,()->request(header+"Content-Length: 1\r\n\r\nx")).code);
            assertEquals(400,assertThrows(LanMediaServer.HttpError.class,()->request(header+"Transfer-Encoding: chunked\r\n\r\n")).code);
        }
    }
    private static LanMediaServer.Request assertRequest(String s){try{return request(s);}catch(Exception e){throw new AssertionError(e);}}
    @Test public void genaCallbackAndTimeoutPolicy()throws Exception{
        DlnaProtocol.Callback cb=DlnaProtocol.callback("<http://192.168.1.20:9876/event?a=1&b=2> <http://10.0.0.1/other>");
        assertEquals("192.168.1.20",cb.address.getHostAddress());assertEquals(9876,cb.port);assertEquals("/event?a=1&b=2",cb.target);
        assertEquals(80,DlnaProtocol.callback("<http://172.16.0.2>").port);
        for(String url:new String[]{"https://192.168.1.20/e","http://example.invalid/e","http://8.8.8.8/e","http://127.0.0.1/e",
                "http://169.254.0.1/e","http://224.0.0.1/e","http://0.0.0.0/e","http://172.32.0.1/e","http://[::1]/e",
                "http://user@192.168.1.20/e","http://192.168.1.20/e#x","http://192.168.1.20:0/e","http://192.168.1.20:/e","http://192.168.1.20:65536/e","http://192.168.001.20/e",
                "http://192.168.1.20/"+repeated(512)})
            assertThrows(Exception.class,()->DlnaProtocol.callback("<"+url+">"));
        assertEquals(300,DlnaProtocol.timeout("Second-1"));assertEquals(1800,DlnaProtocol.timeout("Second-9999"));
        assertEquals(1800,DlnaProtocol.timeout("Second-infinite"));assertEquals(600,DlnaProtocol.timeout("Second-600"));
        assertThrows(IllegalArgumentException.class,()->DlnaProtocol.timeout("invalid"));
    }
    @Test public void subscriptionLifecycleAndPeerBinding()throws Exception{
        GenaSubscriptions gena=new GenaSubscriptions(s->"");
        try{
            DlnaProtocol.Callback cb=DlnaProtocol.callback("<http://192.168.1.20:9876/event>");
            java.net.InetAddress other=java.net.InetAddress.getByAddress(new byte[]{(byte)192,(byte)168,1,21});
            assertNull(gena.add(DlnaProtocol.AV,cb,other,300));
            GenaSubscriptions.Subscription first=gena.add(DlnaProtocol.AV,cb,cb.address,300);
            assertNotNull(first);assertEquals(0,first.seq);assertFalse(first.ready);
            for(int i=0;i<4;i++)assertNotNull(gena.add(DlnaProtocol.AV,cb,cb.address,300));
            assertFalse(gena.renew(DlnaProtocol.AV,first.sid,cb.address,600));
            GenaSubscriptions.Subscription rc=gena.add(DlnaProtocol.RC,cb,cb.address,300);
            assertTrue(gena.renew(DlnaProtocol.RC,rc.sid,cb.address,600));
            assertFalse(gena.remove(DlnaProtocol.AV,rc.sid,cb.address));
            assertFalse(gena.remove(DlnaProtocol.RC,rc.sid,other));
            assertTrue(gena.remove(DlnaProtocol.RC,rc.sid,cb.address));
            assertFalse(gena.remove(DlnaProtocol.RC,rc.sid,cb.address));
        }finally{gena.stop();}
    }
    @Test public void lastChangeEscapesNestedXml()throws Exception{
        String uri="http://192.168.1.20/media?a=1&b=2",metadata="<item><title>A &amp; B</title></item>";
        String event=DlnaProtocol.transportEvent("PLAYING",uri,metadata,true);
        String outer=DlnaProtocol.lastChange(event);
        DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);
        org.w3c.dom.Document d=f.newDocumentBuilder().parse(new InputSource(new StringReader(outer)));
        assertEquals("urn:schemas-upnp-org:event-1-0",d.getDocumentElement().getNamespaceURI());
        assertEquals(event,d.getElementsByTagName("LastChange").item(0).getTextContent());
        org.w3c.dom.Document inner=f.newDocumentBuilder().parse(new InputSource(new StringReader(event)));
        assertEquals(uri,inner.getElementsByTagNameNS("*","AVTransportURI").item(0).getAttributes().getNamedItem("val").getNodeValue());
        assertEquals(metadata,inner.getElementsByTagNameNS("*","CurrentTrackMetaData").item(0).getAttributes().getNamedItem("val").getNodeValue());
        assertTrue(DlnaProtocol.renderingEvent(75,true).contains("<Volume channel=\"Master\" val=\"75\"/>"));
        assertTrue(DlnaProtocol.renderingEvent(75,true).contains("<Mute channel=\"Master\" val=\"1\"/>"));
        assertTrue(DlnaProtocol.connectionEvent().contains("<CurrentConnectionIDs>0</CurrentConnectionIDs>"));
    }
    @Test public void initialAndIncrementalEventsAreSequencedAndCoalesced()throws Exception{
        java.util.concurrent.atomic.AtomicReference<String> body=new java.util.concurrent.atomic.AtomicReference<>("initial");
        java.util.concurrent.BlockingQueue<String> sent=new java.util.concurrent.LinkedBlockingQueue<>();
        GenaSubscriptions gena=new GenaSubscriptions(service->body.get(),(sub,text)->{
            sent.add(sub.seq+":"+text);return !"failed".equals(text);
        });
        try{
            DlnaProtocol.Callback cb=DlnaProtocol.callback("<http://192.168.1.20/event>");
            GenaSubscriptions.Subscription sub=gena.add(DlnaProtocol.AV,cb,cb.address,300);
            assertNotNull(sub);
            gena.request();
            assertNull(sent.poll(100,java.util.concurrent.TimeUnit.MILLISECONDS));
            gena.activate(sub);
            assertEquals("0:initial",sent.poll(2,java.util.concurrent.TimeUnit.SECONDS));
            for(int i=0;i<30;i++)gena.request();
            assertNull(sent.poll(100,java.util.concurrent.TimeUnit.MILLISECONDS));
            body.set("changed");gena.request();
            assertEquals("1:changed",sent.poll(2,java.util.concurrent.TimeUnit.SECONDS));
            body.set("failed");gena.request();
            assertEquals("2:failed",sent.poll(2,java.util.concurrent.TimeUnit.SECONDS));
            body.set("later");gena.request();
            assertNull(sent.poll(200,java.util.concurrent.TimeUnit.MILLISECONDS));
            assertFalse(gena.renew(DlnaProtocol.AV,sub.sid,cb.address,600));
        }finally{gena.stop();}
    }
    @Test public void requiredActionsAndWindowsProfiles()throws Exception{
        String desc=DlnaProtocol.description(UDN,"http://192.168.1.20:8200");
        assertTrue(desc.contains("<URLBase>http://192.168.1.20:8200</URLBase>"));
        assertTrue(desc.contains("<dlna:X_DLNADOC xmlns:dlna=\"urn:schemas-dlna-org:device-1-0\">DMR-1.50</dlna:X_DLNADOC>"));
        assertTrue(desc.contains("<dlna:X_DLNACAP xmlns:dlna=\"urn:schemas-dlna-org:device-1-0\"/>"));
        assertFalse(DlnaProtocol.description(UDN).contains("<URLBase>"));
        DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);
        org.w3c.dom.Document d=f.newDocumentBuilder().parse(new InputSource(new StringReader(desc)));
        assertEquals("http://192.168.1.20:8200",d.getElementsByTagNameNS("*","URLBase").item(0).getTextContent());
        String av=DlnaProtocol.scpd(DlnaProtocol.AV),rc=DlnaProtocol.scpd(DlnaProtocol.RC),cm=DlnaProtocol.scpd(DlnaProtocol.CM);
        for(String action:new String[]{"Next","Previous","SetPlayMode"})assertTrue(av.contains("<name>"+action+"</name>"));
        for(String action:new String[]{"ListPresets","SelectPreset"})assertTrue(rc.contains("<name>"+action+"</name>"));
        assertTrue(av.contains("<name>NewPlayMode</name><direction>in</direction><relatedStateVariable>CurrentPlayMode</relatedStateVariable>"));
        assertTrue(rc.contains("<name>PresetName</name><direction>in</direction><relatedStateVariable>A_ARG_TYPE_PresetName</relatedStateVariable>"));
        assertTrue(rc.contains("<name>CurrentPresetNameList</name><direction>out</direction><relatedStateVariable>PresetNameList</relatedStateVariable>"));
        for(String value:new String[]{"Input","Output","OK","ContentFormatMismatch","InsufficientBandwidth","UnreliableChannel","Unknown"})
            assertTrue(cm.contains("<allowedValue>"+value+"</allowedValue>"));
        for(String mime:new String[]{"video/mp4","video/x-matroska","video/webm","video/mpeg","video/3gpp",
                "application/vnd.apple.mpegurl","audio/mpeg","audio/mp4","audio/aac","audio/x-m4a","audio/flac","audio/ogg","audio/wav","audio/L16",
                "video/x-ms-wmv","video/x-ms-asf","video/mp2ts","audio/x-ms-wma","audio/x-wav"})
            assertTrue(Arrays.asList(DlnaProtocol.SINK.split(",")).contains("http-get:*:"+mime+":*"));
        String[] profiles={"video/mp4:AVC_MP4_MP_SD_AAC_MULT5","video/mpeg:MPEG_PS_PAL","audio/mpeg:MP3","audio/L16:LPCM"};
        for(String profile:profiles){
            String[] parts=profile.split(":");
            assertTrue(Arrays.asList(DlnaProtocol.SINK.split(",")).contains("http-get:*:"+parts[0]+":DLNA.ORG_PN="+parts[1]+";DLNA.ORG_OP=01;DLNA.ORG_FLAGS=01700000000000000000000000000000"));
        }
        for(String action:new String[]{"Next","Previous"}){
            DlnaProtocol.Action a=DlnaProtocol.parseSoap(soap(DlnaProtocol.AV,action,"<InstanceID>0</InstanceID>"));
            assertEquals(action,a.name);assertTrue(DlnaProtocol.response(a).contains(action+"Response"));
        }
        DlnaProtocol.Action mode=DlnaProtocol.parseSoap(soap(DlnaProtocol.AV,"SetPlayMode","<InstanceID>0</InstanceID><NewPlayMode>NORMAL</NewPlayMode>"));
        assertTrue(DlnaProtocol.normalPlayMode(mode.get("NewPlayMode")));assertFalse(DlnaProtocol.normalPlayMode("REPEAT_ALL"));
        DlnaProtocol.Action list=DlnaProtocol.parseSoap(soap(DlnaProtocol.RC,"ListPresets","<InstanceID>0</InstanceID>"));
        assertTrue(DlnaProtocol.response(list,"CurrentPresetNameList","FactoryDefaults").contains("<CurrentPresetNameList>FactoryDefaults</CurrentPresetNameList>"));
        DlnaProtocol.Action preset=DlnaProtocol.parseSoap(soap(DlnaProtocol.RC,"SelectPreset","<InstanceID>0</InstanceID><PresetName>FactoryDefaults</PresetName>"));
        assertTrue(DlnaProtocol.factoryPreset(preset.get("PresetName")));assertFalse(DlnaProtocol.factoryPreset("Other"));
    }
    @Test public void continueIsFlushedBeforeBody()throws Exception{
        String header="POST /connection/control HTTP/1.1\r\nHost: 192.168.1.20:8200\r\nExpect: 100-continue\r\nContent-Length: 3\r\n\r\n";
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        InputStream input=new ByteArrayInputStream((header+"abc").getBytes(StandardCharsets.US_ASCII)){
            @Override public synchronized int read(byte[] b,int off,int len){
                assertEquals("HTTP/1.1 100 Continue\r\n\r\n",new String(out.toByteArray(),StandardCharsets.US_ASCII));
                return super.read(b,off,len);
            }
        };
        assertEquals("abc",LanMediaServer.readRequest(input,out).body);
        for(String tail:new String[]{"Content-Length: 32769\r\n\r\n","Transfer-Encoding: chunked\r\n\r\n","\r\n",
                "Content-Length: 3\r\nContent-Length: 3\r\n\r\nabc"}){
            ByteArrayOutputStream rejected=new ByteArrayOutputStream();
            assertThrows(LanMediaServer.HttpError.class,()->LanMediaServer.readRequest(new ByteArrayInputStream(
                    ("POST /connection/control HTTP/1.1\r\nExpect: 100-continue\r\n"+tail).getBytes(StandardCharsets.US_ASCII)),rejected));
            assertEquals(0,rejected.size());
        }
    }
    @Test public void duplicateHeadersKeepSafeFirstAndRejectCritical()throws Exception{
        LanMediaServer.Request req=request("GET /description.xml HTTP/1.1\r\nHost: 192.168.1.20:8200\r\nAccept: text/xml\r\naccept: */*\r\nCache-Control: no-cache\r\nCache-Control: max-age=0\r\n\r\n");
        assertEquals("text/xml",req.header("accept"));assertEquals("no-cache",req.header("cache-control"));
        for(String key:new String[]{"host","content-length","transfer-encoding","origin","x-friday-pin","soapaction",
                "callback","sid","nt","timeout","content-type","expect"}){
            LanMediaServer.HttpError error=assertThrows(LanMediaServer.HttpError.class,()->request(
                    "GET /description.xml HTTP/1.1\r\n"+key+": value\r\n"+key.toUpperCase(Locale.ROOT)+": value\r\n\r\n"));
            assertEquals(400,error.code);assertEquals("dup_header",error.reason);
            assertEquals("GET",error.method);assertEquals("/description.xml",error.path);
        }
    }
    @Test public void xmlResponseHeadersAndWebSecurity()throws Exception{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        LanMediaServer.reply(out,200,"text/xml","<x/>",false,true);
        String response=new String(out.toByteArray(),StandardCharsets.UTF_8);
        assertTrue(response.contains("Content-Type: text/xml; charset=\"utf-8\"\r\n"));
        assertTrue(response.contains("DATE: "));assertTrue(response.contains("SERVER: "+DlnaProtocol.SERVER+"\r\n"));
        assertTrue(response.contains("\r\nEXT:\r\n"));assertTrue(response.endsWith("\r\n\r\n<x/>"));
        out.reset();LanMediaServer.reply(out,200,"text/xml","<x/>",true,false);
        response=new String(out.toByteArray(),StandardCharsets.UTF_8);
        assertTrue(response.contains("Content-Length: 4\r\n"));assertFalse(response.contains("\r\nEXT:"));assertTrue(response.endsWith("\r\n\r\n"));
        out.reset();LanMediaServer.reply(out,500,"text/xml","<Fault/>",false,true);
        assertFalse(new String(out.toByteArray(),StandardCharsets.UTF_8).contains("\r\nEXT:"));
        out.reset();LanMediaServer.reply(out,200,"application/json","{}",false,false);
        response=new String(out.toByteArray(),StandardCharsets.UTF_8);
        for(String header:new String[]{"Cache-Control: no-store","X-Content-Type-Options: nosniff","Content-Security-Policy:"})assertTrue(response.contains(header));
    }
    @Test public void httpLogOnlyFixedTokens(){
        assertEquals("http_rejected method=POST path=/connection/control status=400 reason=dup_header",
                FridayLog.rejectionLine("POST","/connection/control",400,"dup_header"));
        assertEquals("http_rejected method=OTHER path=other status=400 reason=invalid",
                FridayLog.rejectionLine("POST\nsecret","/unknown?private",123,"secret"));
        assertEquals("http_rejected method=OTHER path=other status=403 reason=invalid",
                FridayLog.rejectionLine(null,null,403,null));
        assertEquals("http_rejected method=HEAD path=/description.xml status=404 reason=not_found",
                FridayLog.rejectionLine("HEAD","/description.xml",404,"not_found"));
    }
    @Test public void acceptsDlnaExtensionHeadersAndKeepsStrictFraming()throws Exception{
        LanMediaServer.Request req=request("GET /description.xml HTTP/1.1\r\nHost: 192.168.1.20:8200\r\n"
                +"transferMode.dlna.org: Streaming\r\nBOOTID.UPNP.ORG: 1\r\nfriendlyName.dlna.org: Friday\r\nx_client-id: example\r\n\r\n");
        assertEquals("Streaming",req.header("transfermode.dlna.org"));
        assertEquals("1",req.header("bootid.upnp.org"));
        assertEquals("Friday",req.header("friendlyname.dlna.org"));
        assertEquals("example",req.header("x_client-id"));
        for(String name:new String[]{"","bad key","bad\tkey","bad/key","bad@key","bad+key","bad\rkey","bad\nkey","bad\u0000key"}){
            assertFalse(LanMediaServer.validHeaderName(name));
            assertEquals(400,assertThrows(LanMediaServer.HttpError.class,()->request(
                    "GET /description.xml HTTP/1.1\r\n"+name+": value\r\n\r\n")).code);
        }
        for(String value:new String[]{"a\rb","a\nb"}){
            assertEquals(400,assertThrows(LanMediaServer.HttpError.class,()->request(
                    "GET /description.xml HTTP/1.1\r\nx_test: "+value+"\r\n\r\n")).code);
        }
        assertEquals("dup_header",assertThrows(LanMediaServer.HttpError.class,()->request(
                "GET /description.xml HTTP/1.1\r\nHost: 192.168.1.20:8200\r\nHOST: 192.168.1.20:8200\r\n\r\n")).reason);
        assertEquals("dup_header",assertThrows(LanMediaServer.HttpError.class,()->request(
                "POST /api/play HTTP/1.1\r\nContent-Length: 0\r\nCONTENT-LENGTH: 0\r\n\r\n")).reason);
        assertEquals("chunked",assertThrows(LanMediaServer.HttpError.class,()->request(
                "POST /api/play HTTP/1.1\r\nTransfer-Encoding: chunked\r\n\r\n")).reason);
    }
    @Test public void cachedScpdsAndRfc1123Date()throws Exception{
        DocumentBuilderFactory factory=DocumentBuilderFactory.newInstance();factory.setNamespaceAware(true);
        for(String service:new String[]{DlnaProtocol.AV,DlnaProtocol.RC,DlnaProtocol.CM}){
            String xml=DlnaProtocol.scpd(service);
            assertSame(xml,DlnaProtocol.scpd(service));
            assertEquals("urn:schemas-upnp-org:service-1-0",factory.newDocumentBuilder()
                    .parse(new InputSource(new StringReader(xml))).getDocumentElement().getNamespaceURI());
        }
        assertNotSame(DlnaProtocol.scpd(DlnaProtocol.AV),DlnaProtocol.scpd(DlnaProtocol.RC));
        String date=DlnaProtocol.httpDate();
        assertTrue(date.matches("[A-Z][a-z]{2}, [0-9]{2} [A-Z][a-z]{2} [0-9]{4} [0-9:]{8} GMT"));
        java.time.ZonedDateTime parsed=java.time.ZonedDateTime.parse(date,java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME);
        assertEquals(java.time.ZoneOffset.UTC,parsed.getOffset());
        assertTrue(Math.abs(java.time.Duration.between(parsed.toInstant(),java.time.Instant.now()).getSeconds())<5);
    }
    @Test public void asciiValidatorsAndNumericEdges()throws Exception{
        assertTrue(DlnaProtocol.decimal("0000000000",0,1,10));
        for(String s:new String[]{"","-1","+1","1.0","1 2","12345678901","\u0661","1\n"})
            assertFalse(DlnaProtocol.decimal(s,0,1,10));
        assertEquals(0,DlnaProtocol.parseTime("0:00:00"));
        assertEquals(359999999000L,DlnaProtocol.parseTime("99999:59:59"));
        for(String s:new String[]{"1:2:03","1:00:60","000000:00:00","1:60:00","+1:00:00","\u0661:00:00","1:00:00\n"})
            assertThrows(IllegalArgumentException.class,()->DlnaProtocol.parseTime(s));
        assertEquals(100,DlnaProtocol.volume("100"));assertEquals(1,DlnaProtocol.volume("001"));
        for(String s:new String[]{"0000","101","+1","1\n","\u0661"})
            assertThrows(IllegalArgumentException.class,()->DlnaProtocol.volume(s));
        assertEquals(300,DlnaProtocol.timeout("sEcOnD-0000000000"));
        assertEquals(1800,DlnaProtocol.timeout("Second-9999999999"));
        for(String s:new String[]{"Second-","Second--1","Second-12345678901","Second-\u0661","Second-300\n"})
            assertThrows(IllegalArgumentException.class,()->DlnaProtocol.timeout(s));
        assertEquals("A",DlnaProtocol.metadata("<x><title>&#00000000065;</title></x>").title);
        assertEquals("A",DlnaProtocol.metadata("<x><title>&#x000041;</title></x>").title);
        for(String s:new String[]{"&#x;","&#;","&#x110000;","&#9999999999999;","&#xD800;","&#x+41;"})
            assertThrows(IllegalArgumentException.class,()->DlnaProtocol.parseSoap(soap(DlnaProtocol.AV,"Play","<Speed>"+s+"</Speed>")));
        for(String host:new String[]{"192.168.1","192.168.1.256","192.168.01.2","192.168.1.2.3","192.168.1.2.","192.168..2","192.168.1.a"})
            assertThrows(Exception.class,()->DlnaProtocol.callback("<http://"+host+"/event>"));
        assertEquals(80,DlnaProtocol.callback("<http://192.168.0.255/event>").port);
        assertEquals(0,request("POST /api/play HTTP/1.1\r\nContent-Length: 0000000000\r\n\r\n").body.length());
        for(String length:new String[]{"-1","+0","0,0","00000000000","1.0","1 0"})
            assertEquals(400,assertThrows(LanMediaServer.HttpError.class,()->request(
                    "POST /api/play HTTP/1.1\r\nContent-Length: "+length+"\r\n\r\n")).code);
    }
    @Test public void youtubeSearchAcceptsValidatedDirectLinks(){
        assertEquals("https://youtu.be/abc123",LanMediaServer.youtubeSearchLink("https://youtu.be/abc123"));
        assertEquals("https://www.youtube.com/watch?v=abc",LanMediaServer.youtubeSearchLink("HTTPS://WWW.YOUTUBE.COM:443/watch?v=abc"));
        for(Object query:new Object[]{null,123,"Queen music","http://youtube.com/watch?v=abc","https://youtube.com.example.invalid/a",
                "https://youtube.com/a#x","https://user@youtube.com/a"})
            assertNull(LanMediaServer.youtubeSearchLink(query));
    }
    @Test public void genaFastFlagTracksRemovalExpiryAndStop()throws Exception{
        GenaSubscriptions gena=new GenaSubscriptions(service->"");
        try{
            DlnaProtocol.Callback cb=DlnaProtocol.callback("<http://192.168.1.20/event>");
            assertFalse(gena.hasSubscriptions());
            GenaSubscriptions.Subscription first=gena.add(DlnaProtocol.AV,cb,cb.address,300);
            assertNotNull(first);assertTrue(gena.hasSubscriptions());
            gena.discard(first);assertFalse(gena.hasSubscriptions());
            GenaSubscriptions.Subscription expired=gena.add(DlnaProtocol.AV,cb,cb.address,300);
            assertTrue(gena.hasSubscriptions());expired.expires=Long.MIN_VALUE;
            assertFalse(gena.renew(DlnaProtocol.AV,expired.sid,cb.address,300));assertFalse(gena.hasSubscriptions());
            GenaSubscriptions.Subscription last=gena.add(DlnaProtocol.RC,cb,cb.address,300);
            assertTrue(gena.remove(DlnaProtocol.RC,last.sid,cb.address));assertFalse(gena.hasSubscriptions());
            assertNotNull(gena.add(DlnaProtocol.CM,cb,cb.address,300));assertTrue(gena.hasSubscriptions());
        }finally{gena.stop();}
        assertFalse(gena.hasSubscriptions());
    }
}
