package tom.friday;

import org.junit.Test;
import org.json.JSONObject;
import static org.junit.Assert.*;
import java.util.*;
import java.nio.*;
import java.io.*;

/** Synthetic Android 10 Parcel wire fixtures, independent of Android runtime. */
public class CastParcelTest {
    private static final class W {
        final ByteArrayOutputStream out=new ByteArrayOutputStream();
        W i(int x){for(int j=0;j<4;j++)out.write(x>>>(8*j));return this;}
        W l(long x){for(int j=0;j<8;j++)out.write((int)(x>>>(8*j)));return this;}
        W d(double x){return l(Double.doubleToLongBits(x));}
        W raw(byte[] b){out.write(b,0,b.length);return this;}
        W s(String s){
            if(s==null)return i(-1);
            i(s.length());for(int j=0;j<s.length();j++){char c=s.charAt(j);out.write(c);out.write(c>>>8);}
            out.write(0);out.write(0);while(out.size()%4!=0)out.write(0);return this;
        }
        byte[] bytes(){return out.toByteArray();}
    }
    private static final class R implements CastParcel.Reader{
        final ByteBuffer b;
        R(byte[] bytes){b=ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);}
        public int readInt(){return b.getInt();}
        public long readLong(){return b.getLong();}
        public float readFloat(){return b.getFloat();}
        public double readDouble(){return b.getDouble();}
        public byte readByte(){return (byte)readInt();}
        public String readString(){
            int n=readInt();if(n<0)return null;
            char[] chars=new char[n];for(int i=0;i<n;i++)chars[i]=b.getChar();b.getChar();
            while(position()%4!=0)b.get();return new String(chars);
        }
        public int position(){return b.position();}
        public int size(){return b.limit();}
        public void setPosition(int p){b.position(p);}
    }
    private static byte[] bundle(W body){byte[] b=body.bytes();return new W().i(b.length).i(0x4C444E42).raw(b).bytes();}
    private static W key(W w,String k,int type){return w.s(k).i(type);}
    @Test public void castStatusAndNestedMedia()throws Exception{
        W cast=new W().i(5);
        key(cast,"CAST_STATE",1).i(2);key(cast,"APP_ID",0).s("fixture");
        key(cast,"DISPLAY_NAME",0).s("Test app");key(cast,"IDLE_SCREEN",9).i(0);key(cast,"LOCAL_PLAYBACK",9).i(1);
        W image=new W().i(2);key(image,"URL",0).s("https://example.invalid/image");key(image,"WIDTH",1).i(100);
        W metadata=new W().i(5);key(metadata,"TITLE",0).s("Brano");key(metadata,"SUBTITLE",0).s("Sottotitolo");
        key(metadata,"ARTIST",0).s("Artista");key(metadata,"ALBUM_NAME",0).s("Album");
        key(metadata,"IMAGES",11).i(1).i(4).s("com.google.cast.manager.Image").raw(bundle(image));
        W info=new W().i(3);key(info,"DURATION",8).d(180);key(info,"STREAM_TYPE",1).i(1);
        key(info,"METADATA",4).s("com.google.cast.manager.MediaMetadata").raw(bundle(metadata));
        W media=new W().i(5);key(media,"PLAYER_STATE",1).i(1);key(media,"IDLE_REASON",1).i(4);
        key(media,"CURRENT_TIME",8).d(12.5);key(media,"SUPPORTED_MEDIA_COMMANDS",6).l(195);
        key(media,"MEDIA_INFO",4).s("com.google.cast.manager.MediaInformation").raw(bundle(info));
        R cr=new R(bundle(cast)),mr=new R(bundle(media));
        Map<String,Object> cm=CastParcel.readBundle(cr),mm=CastParcel.readBundle(mr);
        assertEquals(cr.size(),cr.position());assertEquals(mr.size(),mr.position());
        Map<?,?> im=(Map<?,?>)((List<?>)((Map<?,?>)((Map<?,?>)mm.get("MEDIA_INFO")).get("METADATA")).get("IMAGES")).get(0);
        assertEquals(100,im.get("WIDTH"));
        CastMedia.Status status=new CastMedia.Status(cm,mm);
        JSONObject json=status.json(7,"test");
        assertEquals("READY_TO_CAST",json.getString("cast_state"));assertEquals("PLAYING",json.getString("player_state"));
        assertEquals("Brano",json.getString("title"));assertEquals("Album",json.getString("album"));
        assertEquals(12.5,json.getDouble("current_time_sec"),0);assertEquals(180,json.getDouble("duration_sec"),0);
        assertEquals(195,json.getLong("supported_commands_raw"));assertTrue(json.getBoolean("can_next"));assertTrue(json.getBoolean("can_previous"));
        assertFalse(json.has("IMAGES"));assertFalse(json.toString().contains("example.invalid"));
        assertTrue(status.active());
    }
    @Test public void emptyAndUnknownParcelableSkipToEnd(){
        R empty=new R(new W().i(0).i(42).bytes());
        assertTrue(CastParcel.readBundle(empty).isEmpty());assertEquals(4,empty.position());assertEquals(42,empty.readInt());
        W body=new W().i(3);
        key(body,"known",1).i(7);key(body,"external",4).s("other.Unknown").i(123);key(body,"after",1).i(8);
        R r=new R(new W().raw(bundle(body)).i(99).bytes());
        Map<String,Object> decoded=CastParcel.readBundle(r);
        assertEquals(Collections.singletonMap("known",7),decoded);assertEquals(99,r.readInt());
    }
    @Test public void nestedUnknownAndUnsupportedListAreContained(){
        W inner=new W().i(2);key(inner,"known",1).i(7);key(inner,"external",4).s("other.Unknown").i(123);
        W root=new W().i(2);key(root,"inner",3).raw(bundle(inner));key(root,"after",1).i(9);
        Map<String,Object> m=CastParcel.readBundle(new R(bundle(root)));
        assertEquals(9,m.get("after"));assertEquals(Collections.singletonMap("known",7),m.get("inner"));
        W list=new W().i(2);key(list,"known",1).i(7);key(list,"bad",11).i(65);
        R r=new R(bundle(list));assertEquals(Collections.singletonMap("known",7),CastParcel.readBundle(r));assertEquals(r.size(),r.position());
    }
    @Test public void lengthDepthCountAndStringBounds(){
        assertThrows(IllegalArgumentException.class,()->CastParcel.readBundle(new R(new W().i(65537).bytes())));
        assertThrows(IllegalArgumentException.class,()->CastParcel.readBundle(new R(new W().i(20).i(0x4C444E42).i(0).bytes())));
        assertThrows(IllegalArgumentException.class,()->CastParcel.readBundle(new R(bundle(new W().i(65)))));
        assertThrows(IllegalArgumentException.class,()->CastParcel.readBundle(new R(bundle(new W().i(1).i(Integer.MAX_VALUE)))));
        byte[] nested=bundle(new W().i(0));
        for(int i=0;i<5;i++)nested=bundle(key(new W().i(1),"nested",3).raw(nested));
        R deep=new R(nested);assertThrows(IllegalArgumentException.class,()->CastParcel.readBundle(deep));assertEquals(deep.size(),deep.position());
        R badMagic=new R(new W().i(4).i(123).i(0).i(99).bytes());
        assertThrows(IllegalArgumentException.class,()->CastParcel.readBundle(badMagic));assertEquals(99,badMagic.readInt());
    }
    @Test public void mediaArgsAndMaskCompatibility()throws Exception{
        assertEquals("seek",CastMedia.action(new JSONObject().put("action","seek")));
        assertEquals(12.5,CastMedia.position(new JSONObject().put("position_seconds",12.5),"seek"),0);
        assertThrows(IllegalArgumentException.class,()->CastMedia.position(new JSONObject(),"seek"));
        assertThrows(IllegalArgumentException.class,()->CastMedia.position(new JSONObject().put("position_seconds",-1),"seek"));
        assertThrows(IllegalArgumentException.class,()->CastMedia.position(new JSONObject().put("position_seconds","4"),"seek"));
        assertThrows(IllegalArgumentException.class,()->CastMedia.action(new JSONObject().put("action","launch")));
        for(int mask:new int[]{16,64})assertTrue((mask&CastParcel.NEXT)!=0);
        for(int mask:new int[]{32,128})assertTrue((mask&CastParcel.PREVIOUS)!=0);
        assertFalse(new CastMedia.Status(Collections.emptyMap(),Collections.emptyMap()).active());
        assertEquals("UNKNOWN",CastParcel.playerState(99));
    }
}
