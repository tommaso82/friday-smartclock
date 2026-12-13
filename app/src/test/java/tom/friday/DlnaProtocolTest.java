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
                "xmlns:dlna=","xmlns:pnpx=","xmlns:df=","Friday Smart Clock Media Renderer","<serialNumber>00000000000040008000000000000001</serialNumber>","<modelNumber>0.7.1</modelNumber>"})
            assertTrue(token,desc.contains(token));
        String av=DlnaProtocol.scpd(DlnaProtocol.AV),rc=DlnaProtocol.scpd(DlnaProtocol.RC),cm=DlnaProtocol.scpd(DlnaProtocol.CM);
        for(String action:new String[]{"GetCurrentTransportActions","GetTransportSettings"})assertTrue(av.contains("<name>"+action+"</name>"));
        for(String action:new String[]{"GetCurrentConnectionIDs","GetCurrentConnectionInfo"})assertTrue(cm.contains("<name>"+action+"</name>"));
        String last="<stateVariable sendEvents=\"yes\"><name>LastChange</name><dataType>string</dataType></stateVariable>";
        assertTrue(av.contains(last));assertTrue(rc.contains(last));
        for(String mime:new String[]{"video/mpeg","video/3gpp","audio/x-m4a","audio/L16"})assertTrue(DlnaProtocol.SINK.contains(mime));
        assertEquals("Play,Stop,Pause,Seek",DlnaProtocol.actions(true));assertEquals("Play,Stop",DlnaProtocol.actions(false));
        String reply=DlnaProtocol.searchReply(UDN,DlnaProtocol.DEVICE,"http://192.168.1.20:8200/description.xml");
        assertTrue(reply.contains("SERVER: Android/10 UPnP/1.0 Friday/0.7.1\r\n"));assertTrue(reply.contains("CONTENT-LENGTH: 0\r\n"));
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
}
