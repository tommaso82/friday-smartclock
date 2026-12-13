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
}
