package tom.friday;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Lightweight bedside view. The service owns the only MediaPlayer. */
public final class PlayerActivity extends Activity implements SurfaceHolder.Callback {
    private static final int BG=0xff0a0c10,FG=0xffedf4fa,MUTED=0xffa4b4c5,ACCENT=0xff38bdf8;
    private final RadioPlayer player=RadioPlayer.INSTANCE;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private FrameLayout root,videoFrame;
    private SurfaceView surface;
    private LinearLayout audio,overlay;
    private TextView clock,date,source,title,subtitle,audioTime,videoTitle,videoTime;
    private SeekBar audioSeek,videoSeek;
    private Button audioPlay,videoPlay;
    private boolean started,resumed,video,dragAudio,dragVideo;
    private int fittedWidth=-1,fittedHeight=-1;
    private final SimpleDateFormat clockFormat=new SimpleDateFormat("HH:mm",Locale.getDefault());
    private final SimpleDateFormat dateFormat=new SimpleDateFormat("EEE d MMM",Locale.getDefault());
    private final Runnable changed=this::render;
    private final Runnable tick=new Runnable(){public void run(){if(started){render();if(started)ui.postDelayed(this,1000);}}};
    private final Runnable hide=()->{if(video&&overlay!=null)overlay.setVisibility(View.GONE);};

    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        root=new FrameLayout(this);root.setBackgroundColor(BG);
        videoFrame=new FrameLayout(this);videoFrame.setBackgroundColor(Color.BLACK);
        surface=new SurfaceView(this);surface.getHolder().addCallback(this);
        videoFrame.addView(surface,new FrameLayout.LayoutParams(1,1,Gravity.CENTER));
        videoFrame.addOnLayoutChangeListener((v,l,t,r,bt,ol,ot,or,ob)->fit(player.snapshot()));
        videoFrame.setOnClickListener(v->toggleOverlay());surface.setOnClickListener(v->toggleOverlay());
        root.addView(videoFrame,new FrameLayout.LayoutParams(-1,-1));

        audio=new LinearLayout(this);audio.setOrientation(LinearLayout.VERTICAL);audio.setGravity(Gravity.CENTER_HORIZONTAL);
        audio.setPadding(dp(14),dp(6),dp(14),dp(8));audio.setBackgroundColor(BG);
        root.addView(audio,new FrameLayout.LayoutParams(-1,-1));
        source=label(13,ACCENT);audio.addView(source);
        clock=label(70,FG);clock.setIncludeFontPadding(false);audio.addView(clock);
        date=label(14,MUTED);audio.addView(date);
        title=label(24,FG);title.setMaxLines(2);title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        audio.addView(title,new LinearLayout.LayoutParams(-1,0,1));
        subtitle=label(14,MUTED);subtitle.setMaxLines(2);subtitle.setEllipsize(android.text.TextUtils.TruncateAt.END);audio.addView(subtitle);
        audioSeek=seek(false);audio.addView(audioSeek,new LinearLayout.LayoutParams(-1,dp(28)));
        audioTime=label(12,MUTED);audio.addView(audioTime);
        LinearLayout ar=row();audio.addView(ar);
        audioPlay=button(ar,"Pausa",this::togglePlay);
        button(ar,"Stop",()->player.stopExternal());
        button(ar,"Vol −",()->volume(-1));button(ar,"Vol +",()->volume(1));
        button(ar,"Orologio",this::clockHome);

        overlay=new LinearLayout(this);overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setPadding(dp(10),dp(8),dp(10),dp(8));overlay.setBackgroundColor(0x50000000);
        overlay.setOnClickListener(v->toggleOverlay());
        root.addView(overlay,new FrameLayout.LayoutParams(-1,-1));
        videoTitle=label(20,FG);videoTitle.setMaxLines(2);videoTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);overlay.addView(videoTitle);
        overlay.addView(new View(this),new LinearLayout.LayoutParams(-1,0,1));
        videoSeek=seek(true);overlay.addView(videoSeek,new LinearLayout.LayoutParams(-1,dp(32)));
        videoTime=label(13,FG);overlay.addView(videoTime);
        LinearLayout vr=row();overlay.addView(vr);
        button(vr,"−15s",()->relative(-15000));videoPlay=button(vr,"Pausa",this::togglePlay);
        button(vr,"+15s",()->relative(15000));button(vr,"Vol −",()->volume(-1));button(vr,"Vol +",()->volume(1));
        button(vr,"Stop",()->player.stopExternal());button(vr,"Chiudi",this::clockHome);
        videoFrame.setVisibility(View.GONE);overlay.setVisibility(View.GONE);
        setContentView(root);immersive();
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView label(int size,int color){
        TextView t=new TextView(this);t.setTextColor(color);t.setTextSize(size);t.setGravity(Gravity.CENTER);return t;
    }
    private LinearLayout row(){LinearLayout r=new LinearLayout(this);r.setGravity(Gravity.CENTER);return r;}
    private Button button(LinearLayout row,String text,Runnable run){
        Button b=new Button(this);b.setText(text);b.setTextColor(FG);b.setTextSize(12);b.setAllCaps(false);
        b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(2),0,dp(2),0);
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xff202a36);bg.setCornerRadius(dp(7));b.setBackground(bg);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(46),1);lp.setMargins(dp(2),dp(3),dp(2),0);
        row.addView(b,lp);b.setOnClickListener(v->{run.run();if(video)showOverlay();});return b;
    }
    private SeekBar seek(boolean v){
        SeekBar bar=new SeekBar(this);bar.setMax(1000);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int progress,boolean user){}
            public void onStartTrackingTouch(SeekBar s){if(v)dragVideo=true;else dragAudio=true;ui.removeCallbacks(hide);}
            public void onStopTrackingTouch(SeekBar s){
                RadioPlayer.Snapshot snap=player.snapshot();
                if(!snap.isLive&&snap.durationMs>0)player.seekMs(snap.durationMs*s.getProgress()/1000);
                if(v){dragVideo=false;showOverlay();}else dragAudio=false;
            }
        });return bar;
    }
    private void immersive(){getWindow().getDecorView().setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            |View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_STABLE);}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(focus)immersive();}
    @Override protected void onStart(){super.onStart();started=true;player.playerVisible(true);player.setListener(changed);
        if(surface.getHolder().getSurface()!=null&&surface.getHolder().getSurface().isValid())player.attachSurface(surface.getHolder());tick.run();}
    @Override protected void onResume(){super.onResume();resumed=true;render();}
    @Override protected void onPause(){resumed=false;super.onPause();}
    @Override protected void onStop(){started=false;ui.removeCallbacks(tick);ui.removeCallbacks(hide);
        player.removeListener(changed);player.detachSurface(surface.getHolder());player.playerVisible(false);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);super.onStop();}
    @Override public void surfaceCreated(SurfaceHolder holder){if(started)player.attachSurface(holder);}
    @Override public void surfaceChanged(SurfaceHolder holder,int format,int w,int h){if(started)player.attachSurface(holder);}
    @Override public void surfaceDestroyed(SurfaceHolder holder){player.detachSurface(holder);}
    private void togglePlay(){
        if(player.snapshot().state==RadioPlayer.State.PLAYING)player.pauseExternal();else player.resumeExternal();
        render();
    }
    private void relative(long delta){
        RadioPlayer.Snapshot s=player.snapshot();
        if(!s.isLive&&s.durationMs>0)player.seekMs(Math.max(0,Math.min(s.durationMs,s.positionMs+delta)));
    }
    private void volume(int direction){
        AudioManager a=getSystemService(AudioManager.class);
        if(a!=null)a.adjustStreamVolume(AudioManager.STREAM_MUSIC,direction>0?AudioManager.ADJUST_RAISE:AudioManager.ADJUST_LOWER,0);
    }
    private void clockHome(){player.dismissUi();launchClock();finish();}
    private void launchClock(){
        try{startActivity(new Intent("launch_quartz_action").setClassName("com.google.assistant.launcher",
                "com.google.assistant.surfaces.clock.launcher.AssistantLauncherActivity").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));}
        catch(RuntimeException ignored){}
    }
    @Override public void onBackPressed(){player.dismissUi();finish();}
    private void showOverlay(){if(!video)return;overlay.setVisibility(View.VISIBLE);ui.removeCallbacks(hide);ui.postDelayed(hide,4000);}
    private void toggleOverlay(){if(!video)return;if(overlay.getVisibility()==View.VISIBLE){ui.removeCallbacks(hide);overlay.setVisibility(View.GONE);}else showOverlay();}
    private void fit(RadioPlayer.Snapshot s){
        int w=videoFrame.getWidth(),h=videoFrame.getHeight();
        if(!s.hasVideo||w<=0||h<=0)return;
        double scale=Math.min(w/(double)s.videoWidth,h/(double)s.videoHeight);
        int width=Math.max(1,(int)Math.round(s.videoWidth*scale)),height=Math.max(1,(int)Math.round(s.videoHeight*scale));
        if(width!=fittedWidth||height!=fittedHeight){
            fittedWidth=width;fittedHeight=height;
            surface.setLayoutParams(new FrameLayout.LayoutParams(width,height,Gravity.CENTER));
        }
    }
    private static String time(long ms){long sec=Math.max(0,ms)/1000;return String.format(Locale.ROOT,"%02d:%02d",sec/60,sec%60);}
    private void render(){
        if(!started||isFinishing())return;
        RadioPlayer.Snapshot s=player.snapshot();
        if(s.state==RadioPlayer.State.IDLE){
            if(resumed&&FridayPrefs.returnToClockOnIdle(this))launchClock();
            finish();return;
        }
        if(video!=s.hasVideo){
            video=s.hasVideo;audio.setVisibility(video?View.GONE:View.VISIBLE);
            videoFrame.setVisibility(video?View.VISIBLE:View.GONE);
            if(video)showOverlay();else{overlay.setVisibility(View.GONE);ui.removeCallbacks(hide);}
        }
        boolean playing=s.state==RadioPlayer.State.PLAYING,canSeek=!s.isLive&&s.durationMs>0;
        if(video&&playing)getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if(video)fit(s);
        Date now=new Date();clock.setText(clockFormat.format(now));date.setText(dateFormat.format(now));
        source.setText("friday_radio".equals(s.source)?"RADIO FRIDAY":"dlna".equals(s.source)?"DLNA":"WEB LAN");
        title.setText(s.title);videoTitle.setText(s.title);
        String state=playing?"In riproduzione":s.state==RadioPlayer.State.PREPARING?"Caricamento…":"In pausa";
        subtitle.setText(s.subtitle.isEmpty()?state:s.subtitle+" · "+state);
        audioPlay.setText(playing?"Pausa":"Play");videoPlay.setText(playing?"Pausa":"Play");
        String elapsed=canSeek?time(s.positionMs)+" / "+time(s.durationMs):s.isLive?"LIVE":"";
        audioTime.setText(elapsed);videoTime.setText(elapsed);
        audioSeek.setVisibility(canSeek?View.VISIBLE:View.GONE);videoSeek.setVisibility(canSeek?View.VISIBLE:View.INVISIBLE);
        int pos=canSeek?(int)Math.min(1000,s.positionMs*1000/s.durationMs):0;
        if(!dragAudio)audioSeek.setProgress(pos);if(!dragVideo)videoSeek.setProgress(pos);
    }
}
