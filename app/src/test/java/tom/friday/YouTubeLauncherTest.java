package tom.friday;

import org.junit.Test;
import java.net.URI;
import java.net.URLDecoder;
import java.util.Collections;
import static org.junit.Assert.*;

public class YouTubeLauncherTest {
    @Test public void validYoutubeHostsAndCanonicalUri(){
        for(String url:new String[]{"https://youtube.com/watch?v=abc123","https://www.youtube.com/shorts/abc123",
                "https://m.youtube.com/watch?v=abc123","https://music.youtube.com/watch?v=abc123","https://youtu.be/abc123"}){
            assertEquals(url,YouTubeLauncher.normalizeYoutubeUrl(url));
        }
        assertEquals("https://www.youtube.com/watch?v=abc%2F123",
                YouTubeLauncher.normalizeYoutubeUrl("HTTPS://WWW.YOUTUBE.COM:443/watch?v=abc%2F123"));
        assertEquals("https://youtube.com/",YouTubeLauncher.normalizeYoutubeUrl("https://youtube.com"));
    }
    @Test public void rejectsWrongOriginAndAmbiguousUrls(){
        for(String url:new String[]{null,"","http://youtube.com/watch?v=a","https://example.invalid/watch?v=a",
                "https://evil-youtube.com/a","https://youtube.com.evil.com/a","https://www.youtube.com.evil.com/a",
                "https://not.youtube.com/a","https://youtube.com./a","https://youtube.com@evil.example/a",
                "https://user@youtube.com/a","https://youtube.com:444/a","https://youtube.com:/a",
                "https://youtube.com:0443/a","https://youtube.com/a#other","https://youtu.be/a#",
                "https://youtube.com\\@evil.example/a","https://%79outube.com/a","//youtube.com/a",
                "https://youtube.com/a\n","https://youtube.com/"+String.join("",Collections.nCopies(1024,"x"))})
            assertNull(url,YouTubeLauncher.normalizeYoutubeUrl(url));
    }
    @Test public void searchEncodesUtf8AndKeepsModeSeparate()throws Exception{
        String expected="https://www.youtube.com/results?search_query=Caff%C3%A8+%26+musica%2B%3F";
        assertEquals(expected,YouTubeLauncher.searchUrl("  Caffè & musica+?  ",false));
        assertEquals(expected+"&method=play",YouTubeLauncher.searchUrl("Caffè & musica+?",true));
        String injected=YouTubeLauncher.searchUrl("a&method=play",false);
        assertEquals("search_query=a%26method%3Dplay",new URI(injected).getRawQuery());
        assertEquals("search_query=a&method=play",URLDecoder.decode(new URI(injected).getRawQuery(),"UTF-8"));
        assertEquals("https://www.youtube.com/results?search_query=ab+c&method=play",
                YouTubeLauncher.searchUrl("a\nb\t c\u0000",true));
        assertEquals("AC: DC",YouTubeLauncher.sanitizeQuery("AC: DC"));
    }
    @Test public void searchBoundsAndRejectsRawUrls(){
        for(String query:new String[]{null,""," \t\n","\u2003","https://youtu.be/abc","http://example.invalid",
                "www.youtube.com/watch?v=a","youtu.be/a","youtube.com/a","intent://x",
                String.join("",Collections.nCopies(201,"a"))})
            assertNull(query,YouTubeLauncher.searchUrl(query,true));
        assertNotNull(YouTubeLauncher.searchUrl(String.join("",Collections.nCopies(200,"a")),false));
        String unicode=String.join("",Collections.nCopies(200,"界"));
        assertTrue(YouTubeLauncher.searchUrl(unicode,true).length()>1024);
    }
}
