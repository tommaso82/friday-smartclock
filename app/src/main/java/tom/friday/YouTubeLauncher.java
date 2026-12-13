package tom.friday;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import java.net.URI;
import java.net.URLEncoder;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

/** Explicit handoff to an installed YouTube client; no direct stream extraction. */
final class YouTubeLauncher {
    private static final String[] PACKAGES={"org.smarttube.beta","org.smarttube.stable",
            "com.teamsmart.videomanager.tv","org.schabi.newpipe"};
    private static final AtomicLong HANDOFF=new AtomicLong();
    private static volatile long suppressedIdleGeneration=Long.MIN_VALUE;
    static long handoffSerial(){return HANDOFF.get();}
    static boolean suppressClockForIdle(long generation){return suppressedIdleGeneration==generation;}

    static String normalizeYoutubeUrl(String raw){
        if(raw==null||raw.isEmpty()||raw.length()>1024)return null;
        try{
            URI u=new URI(raw);String host=u.getHost();
            if(!"https".equalsIgnoreCase(u.getScheme())||host==null||u.getRawUserInfo()!=null
                    ||u.getRawFragment()!=null||(u.getPort()!=-1&&u.getPort()!=443))return null;
            if(!u.getRawAuthority().equalsIgnoreCase(host+(u.getPort()==443?":443":"")))return null;
            host=host.toLowerCase(Locale.ROOT);
            switch(host){
                case "youtube.com":case "www.youtube.com":case "m.youtube.com":case "music.youtube.com":case "youtu.be":break;
                default:return null;
            }
            String path=u.getRawPath();
            String normalized=new URI("https://"+host+(path==null||path.isEmpty()?"/":path)
                    +(u.getRawQuery()==null?"":"?"+u.getRawQuery())).normalize().toASCIIString();
            return normalized.length()<=1024?normalized:null;
        }catch(Exception e){return null;}
    }
    static String sanitizeQuery(String query){
        if(query==null||query.length()>200)return null;
        StringBuilder b=new StringBuilder(query.length());
        for(int i=0;i<query.length();){
            int c=query.codePointAt(i);i+=Character.charCount(c);
            if(c>=0xd800&&c<=0xdfff)return null;
            if(!Character.isISOControl(c))b.appendCodePoint(c);
        }
        String clean=b.toString().trim();
        if(clean.isEmpty())return null;
        boolean visible=false;
        for(int i=0;i<clean.length();i++)if(!Character.isWhitespace(clean.charAt(i))&&!Character.isSpaceChar(clean.charAt(i))){visible=true;break;}
        if(!visible)return null;
        String lower=clean.toLowerCase(Locale.ROOT);
        // Tool input is search text, not a direct URL.
        if(lower.matches("[a-z][a-z0-9+.-]*://.*")||lower.startsWith("http:")||lower.startsWith("https:")||lower.startsWith("intent:")||lower.startsWith("www.")||lower.startsWith("youtu.be/")
                ||lower.startsWith("youtube.com/")||lower.startsWith("m.youtube.com/")||lower.startsWith("music.youtube.com/"))return null;
        return clean;
    }
    static String searchUrl(String query,boolean instantPlay){
        String clean=sanitizeQuery(query);
        if(clean==null)return null;
        try{return "https://www.youtube.com/results?search_query="+URLEncoder.encode(clean,"UTF-8")+(instantPlay?"&method=play":"");}
        catch(java.io.UnsupportedEncodingException impossible){return null;}
    }
    static boolean openSearch(Context ctx,String query,boolean instantPlay){
        // Generated search URLs may exceed the direct-link limit after UTF-8 encoding.
        // They are still bounded by the validated 200-character query and fixed origin.
        return launch(ctx,searchUrl(query,instantPlay));
    }
    static boolean openUrl(Context ctx,String url){return launch(ctx,normalizeYoutubeUrl(url));}
    private static boolean launch(Context ctx,String uri){
        if(uri==null)return false;
        Intent launch=null;
        try{
            PackageManager pm=ctx.getPackageManager();
            for(String pkg:PACKAGES){
                Intent candidate=new Intent(Intent.ACTION_VIEW,Uri.parse(uri)).setPackage(pkg)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
                if(pm.resolveActivity(candidate,PackageManager.MATCH_DEFAULT_ONLY)!=null){launch=candidate;break;}
            }
            if(launch==null)return false;
            if(FridayPrefs.returnToClockOnIdle(ctx))launch.putExtra("finish_on_ended",true);
            HANDOFF.incrementAndGet();
            // The UI's IDLE callback must not race the explicit external-app launch.
            // Set the expected next generation under the existing player monitor.
            RadioPlayer player=RadioPlayer.INSTANCE;
            synchronized(player){
                suppressedIdleGeneration=player.snapshot().generation+1;
                player.stopExternal();
            }
            CastMedia.stopForRadio(ctx);
            ctx.startActivity(launch);
            return true;
        }catch(RuntimeException e){return false;}
    }
    static boolean openGoogleClock(Context ctx){
        try{
            ctx.startActivity(new Intent("launch_quartz_action").setClassName("com.google.assistant.launcher",
                    "com.google.assistant.surfaces.clock.launcher.AssistantLauncherActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        }catch(RuntimeException e){return false;}
    }
    private YouTubeLauncher(){}
}
