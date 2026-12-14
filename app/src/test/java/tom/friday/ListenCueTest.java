package tom.friday;
import org.junit.Test;
import static org.junit.Assert.*;
public class ListenCueTest {
    private static int peak(short[] p){int max=0;for(short v:p)max=Math.max(max,Math.abs((int)v));return max;}
    @Test public void durationAndVolume(){
        short[] full=ListenCue.pcm(100),half=ListenCue.pcm(50);
        assertEquals(3360,full.length);assertEquals(6720,full.length*2);
        assertEquals(0,peak(ListenCue.pcm(0)));assertTrue(peak(full)>26000);assertTrue(peak(full)<=27852);
        for(int i=0;i<full.length;i++)assertEquals(full[i]/2.0,half[i],1.0);
        assertThrows(IllegalArgumentException.class,()->ListenCue.pcm(101));
    }
    @Test public void noteBoundariesAndFade(){
        short[] p=ListenCue.pcm(100);
        for(int i:new int[]{0,1319,1320,3359})assertEquals(0,p[i]);
        for(int i:new int[]{1,1318,1321,3358})assertTrue(Math.abs(p[i])<=5);
        assertTrue(peak(java.util.Arrays.copyOfRange(p,192,1128))>26000);
        assertTrue(peak(java.util.Arrays.copyOfRange(p,1512,3168))>26000);
    }
    @Test public void singleEntryReadOnlyCache(){
        short[] original=ListenCue.pcm(73),expected=original.clone();
        assertSame(original,ListenCue.pcm(73));
        assertThrows(IllegalArgumentException.class,()->ListenCue.pcm(-1));
        assertSame(original,ListenCue.pcm(73));
        short[] other=ListenCue.pcm(42);
        assertNotSame(original,other);assertSame(other,ListenCue.pcm(42));
        short[] regenerated=ListenCue.pcm(73);
        assertNotSame(original,regenerated);assertArrayEquals(expected,regenerated);
        assertArrayEquals(expected,original);assertSame(regenerated,ListenCue.pcm(73));
    }
}
