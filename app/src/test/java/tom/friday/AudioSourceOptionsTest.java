package tom.friday;
import org.junit.Test;
import static org.junit.Assert.*;
public class AudioSourceOptionsTest {
    @Test public void choicesRoundTrip(){
        assertEquals(6,AudioSourceOptions.DEFAULT);
        int[] expected={6,7,1,9,0};
        assertEquals(expected.length,AudioSourceOptions.labels().length);
        for(int i=0;i<expected.length;i++){
            int id=expected[i];assertEquals(id,AudioSourceOptions.at(i));
            assertEquals(i,AudioSourceOptions.index(id));assertEquals(id,AudioSourceOptions.sanitize(id));
        }
    }
    @Test public void rejectUnknownAndPrivileged(){
        for(int id:new int[]{-1,2,3,4,5,8,10,1999,2000,9999})assertEquals(6,AudioSourceOptions.sanitize(id));
        assertEquals(6,AudioSourceOptions.at(-1));assertEquals(6,AudioSourceOptions.at(5));
        String[] labels=AudioSourceOptions.labels();labels[0]="modified";assertNotEquals("modified",AudioSourceOptions.labels()[0]);
    }
}
