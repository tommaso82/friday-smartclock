package tom.friday;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.os.SystemClock;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import javax.net.ssl.SSLSocketFactory;

/** One socket per conversation. Persistent mode consumes only authorized FrameBus PCM; legacy owns its recorder. */
final class GeminiLiveClient implements VoiceSession {
    private static final int RATE=16000, OUTPUT_RATE=24000, PLAYBACK_BUFFER_BYTES=24000, PLAYBACK_PREBUFFER_BYTES=7680;
    private static final long SESSION_MS=8*60_000L;
    private final Context context;
    private final String key,model,voiceName,wakeModel,persona,personaSource;
    private final int captureSource;
    private final VoiceSession.Listener listener;
    private final FrameBus shared;
    private final long sharedToken;
    private volatile boolean cancelled,finish,stopFollowUp;
    private long sessionDeadline;
    private String phase="connect";
    private final DeviceTools tools;
    private final boolean timed,webSearch;
    private boolean castAutoPaused,radioStartRequested;
    private long radioVoiceToken;
    // Worker-owned, reset for each turn. No user text or tool arguments in these signals.
    private boolean hadMutatingToolVerified,hadStatusToolVerified,hadListToolVerified,hadToolFailure;
    private void resetTurnTools(){
        hadMutatingToolVerified=hadStatusToolVerified=hadListToolVerified=hadToolFailure=radioStartRequested=false;
    }
    private void recordToolResult(String name,String status){
        if("verified".equals(status)){
            if("play_radio".equals(name))radioStartRequested=true;
            if(TurnPolicy.isMutatingTool(name))hadMutatingToolVerified=true;
            else if("get_device_status".equals(name)||"get_media_status".equals(name))hadStatusToolVerified=true;
            else if("list_events".equals(name))hadListToolVerified=true;
        }else hadToolFailure=true;
    }
    private TurnPolicy.TurnSignals turnSignals(Socket socket,boolean empty,boolean error,boolean isFollowUp){
        return socket.transcript.snapshot(hadMutatingToolVerified,hadStatusToolVerified,
                hadListToolVerified,hadToolFailure,empty,error,isFollowUp);
    }
    private TurnPolicy.Decision decideTurn(TurnPolicy policy,TurnPolicy.UserMode userMode,TurnPolicy.TurnSignals signals){
        TurnPolicy.Decision next=shared!=null&&!shared.valid(sharedToken)&&!signals.errorOrCancelled
                ?TurnPolicy.complete("capture_discontinuity"):radioStartRequested&&!signals.errorOrCancelled
                ?TurnPolicy.complete("radio_ready"):policy.decide(signals,SystemClock.elapsedRealtime());
        event("turn_policy","mode="+next.mode+" reason="+next.reason+" user_mode="+userMode+
                " window_ms="+next.listenWindowMs+" transcript="+(signals.transcriptPresent?"present":"absent")+
                " question="+signals.endedWithQuestion+" closing="+signals.closingReply+
                " input_speech="+signals.hadInputSpeech+" empty="+signals.emptyTurn);
        return next;
    }
    private final java.util.LinkedHashMap<String,JSONObject> completedTools=new java.util.LinkedHashMap<>();

    GeminiLiveClient(Context context,String key,String model,VoiceSession.Listener listener){
        this(context,key,model,listener,false);
    }
    GeminiLiveClient(Context context,String key,String model,VoiceSession.Listener listener,boolean timed){
        this(context,key,model,listener,timed,null,0);
    }
    GeminiLiveClient(Context context,String key,String model,VoiceSession.Listener listener,boolean timed,
            FrameBus shared,long sharedToken){
        this.context=context.getApplicationContext();this.key=key;this.model=model;this.listener=listener;
        this.timed=timed;this.webSearch=FridayPrefs.webSearch(this.context);this.tools=new DeviceTools(this.context,timed);this.voiceName=FridayPrefs.voice(this.context);
        this.wakeModel=FridayPrefs.wake(this.context);this.persona=FridayPrefs.effectivePersona(this.context);this.personaSource=FridayPrefs.personaSource(this.context);
        this.captureSource=FridayPrefs.liveSource(this.context);this.shared=shared;this.sharedToken=sharedToken;
    }
    public void cancel(){cancelled=true;finish=true;}
    public void finishSpeech(){finish=true;}
    public void cancelFollowUp(){stopFollowUp=true;}
    private void state(String value){listener.onState(value);}
    private void event(String name,String detail){listener.onEvent(name,detail);}
    private final class Socket extends WebSocketClient {
        final ArrayBlockingQueue<JSONObject> messages=new ArrayBlockingQueue<>(128);
        final TurnPolicy.TranscriptTail transcript=new TurnPolicy.TranscriptTail();
        boolean emptyTurn; // worker-owned
        volatile String failure;
        Socket(URI uri){super(uri);}
        @Override public void onOpen(ServerHandshake handshake){}
        @Override public void onMessage(String text){
            try{
                if(text.length()>1_000_000){failure="Server message overflow";return;}
                JSONObject message=new JSONObject(text);
                if(!GeminiProtocol.retainServerMessage(message,transcript))return;
                if(!messages.offer(message))failure="Server message overflow";
            }catch(Exception e){failure="Invalid server message";}
        }
        @Override public void onMessage(ByteBuffer data){onMessage(StandardCharsets.UTF_8.decode(data).toString());}
        @Override public void onClose(int code,String reason,boolean remote){
            String clean=GeminiProtocol.sanitizeCloseReason(reason,key);
            failure="WebSocket closed ("+code+")"+(clean.isEmpty()?"":": "+clean);
        }
        @Override public void onError(Exception e){failure="WebSocket transport error ("+e.getClass().getSimpleName()+")";}
        void checkTransport() throws IOException{
            if(cancelled)throw new IOException("Cancelled");
            if(failure!=null)throw new IOException(failure);
            if(!isOpen())throw new IOException("WebSocket not open");
            if(SystemClock.elapsedRealtime()>=sessionDeadline)throw new IOException("Session limit");
        }
        void checkCapture() throws IOException{
            checkTransport();
            if(shared!=null&&!shared.valid(sharedToken))throw new IOException("Audio lease lost · "+shared.reason());
        }
        void json(JSONObject object) throws Exception{checkTransport();send(object.toString());}
        void captureJson(JSONObject object)throws Exception{checkCapture();send(object.toString());}
        JSONObject next(long deadline) throws Exception{return next(deadline,false);}
        JSONObject next(long deadline,boolean capture) throws Exception{
            while(SystemClock.elapsedRealtime()<deadline){
                if(capture)checkCapture();else checkTransport();
                JSONObject m=messages.poll(50,TimeUnit.MILLISECONDS);if(m!=null)return m;
            }throw new IOException("Gemini timeout · "+phase);
        }
    }
    private static final long CUE_GUARD_NS=300_000_000L,CAST_GUARD_NS=200_000_000L;
    private static final long STARTUP_JOIN_MS=1000;
    private boolean waitGuard(long untilNs)throws InterruptedException{
        while(!cancelled){
            if(Thread.currentThread().isInterrupted())throw new InterruptedException();
            long remaining=untilNs-System.nanoTime();
            if(remaining<=0)return true;
            Thread.sleep(Math.min(20,Math.max(1,TimeUnit.NANOSECONDS.toMillis(remaining))));
        }
        return false;
    }
    private static boolean joinStartup(Thread thread)throws InterruptedException{
        if(thread==null)return true;
        thread.join(STARTUP_JOIN_MS);
        return !thread.isAlive();
    }
    // A synchronous vendor Binder call cannot be forcibly interrupted. Keep the session
    // owned until the helper exits, even on an exceptional timeout, so no late pause or
    // cue/reset can escape into the next session. Restore caller interruption after cleanup.
    private boolean finishStartup(Thread cue,Thread cast){
        boolean interrupted=Thread.interrupted();
        boolean reported=false;
        for(int i=0;i<2;i++){
            Thread thread=i==0?cue:cast;
            if(thread==null)continue;
            while(thread.isAlive()){
                try{
                    thread.join(STARTUP_JOIN_MS);
                    if(thread.isAlive()&&!reported){
                        reported=true;try{event("startup_helper_wait","cleanup");}catch(RuntimeException ignored){}
                    }
                }catch(InterruptedException e){interrupted=true;thread.interrupt();}
            }
        }
        return interrupted;
    }
    @Override public void run(){
        if(cancelled)return;
        Socket socket=null;
        TurnPolicy.UserMode userMode=FridayPrefs.conversationMode(context);
        TurnPolicy policy=new TurnPolicy(userMode,FridayPrefs.followupReplySec(context),FridayPrefs.followupContinueSec(context),FridayPrefs.followupMax(context));
        TurnPolicy.Decision profile=TurnPolicy.initial(FridayPrefs.listenCue(context));
        boolean pendingDecision=false,isFollowUp=false;
        AudioManager manager=(AudioManager)context.getSystemService(Context.AUDIO_SERVICE);
        AudioManager.OnAudioFocusChangeListener focus=change->{if(change<0)cancel();};
        AudioFocusRequest focusRequest=null;
        boolean focusAcquired=false,cueHandled=false,castResultConsumed=false;
        Thread castThread=null,cueThread=null;
        AtomicBoolean castPaused=new AtomicBoolean(),cueReady=new AtomicBoolean(),startupClosing=new AtomicBoolean();
        AtomicLong castDoneNs=new AtomicLong();
        sessionDeadline=SystemClock.elapsedRealtime()+SESSION_MS;
        final long youtubeHandoff=YouTubeLauncher.handoffSerial();
        try{
            radioVoiceToken=RadioPlayer.INSTANCE.suspendForVoice();
            if(cancelled)throw new IOException("Cancelled");
            if(manager==null)throw new IOException("Audio focus unavailable");
            focusRequest=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setOnAudioFocusChangeListener(focus).build();
            focusAcquired=manager.requestAudioFocus(focusRequest)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            if(!focusAcquired)throw new IOException("Exclusive audio focus denied");
            if(cancelled)throw new IOException("Cancelled");
            if(shared!=null&&!shared.valid(sharedToken))throw new IOException("Audio lease lost · "+shared.reason());
            if(shared!=null&&profile.playCue)shared.pause(sharedToken);
            if(!RadioPlayer.INSTANCE.active()){
                castThread=new Thread(()->{
                    try{
                        if(!cancelled&&!startupClosing.get())
                            castPaused.set(CastMedia.suspendForVoice(context,detail->event("cast_suspend",detail)));
                    }finally{castDoneNs.set(System.nanoTime());}
                },"friday-cast-suspend");
                castThread.start();
            }
            if(shared!=null&&profile.playCue){
                final Thread pendingCast=castThread;
                cueThread=new Thread(()->{
                    try{
                        if(cancelled||startupClosing.get())return;
                        playListenCue();
                        if(!waitGuard(System.nanoTime()+CUE_GUARD_NS)||!joinStartup(pendingCast))return;
                        if(castPaused.get()&&!waitGuard(castDoneNs.get()+CAST_GUARD_NS))return;
                        if(!cancelled&&!startupClosing.get()&&!Thread.currentThread().isInterrupted()){
                            shared.resetTurn(sharedToken,System.nanoTime());
                            cueReady.set(shared.valid(sharedToken));
                        }
                    }catch(InterruptedException e){Thread.currentThread().interrupt();}
                    catch(RuntimeException ignored){}
                },"friday-listen-cue");
                cueThread.start();
            }
            if(shared!=null)event("conversation_state","CONNECTING");
            state("Connessione a Gemini Live…");
            URI uri=URI.create("wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key="+URLEncoder.encode(key,"UTF-8"));
            socket=new Socket(uri);
            socket.setSocketFactory(SSLSocketFactory.getDefault());
            if(!socket.connectBlocking(shared==null?12:2,TimeUnit.SECONDS))throw new IOException(socket.failure==null?"Connection timeout":socket.failure);
            phase="setup";
            socket.captureJson(GeminiProtocol.setup(model,timed,voiceName,shared!=null,webSearch,persona,wakeModel));
            long setupDeadline=SystemClock.elapsedRealtime()+15000;
            while(!socket.next(setupDeadline,true).has("setupComplete")){}
            event("gemini_connected","model="+model+" voice="+voiceName+" web_search="+webSearch+" persona="+personaSource);
            if(!joinStartup(cueThread)||!joinStartup(castThread))throw new IOException("Audio startup timeout");
            castAutoPaused=castPaused.get();castResultConsumed=true;
            if(cancelled)throw new IOException("Cancelled");
            socket.checkCapture();
            if(cueThread!=null){
                if(!cueReady.get())throw new IOException("Audio startup incomplete");
                cueHandled=true;
            }else if(castAutoPaused){
                if(!waitGuard(castDoneNs.get()+CAST_GUARD_NS))throw new IOException("Cancelled");
                if(shared!=null)shared.resetTurn(sharedToken,System.nanoTime());
            }
            socket.checkCapture();
            for(int turn=0;turn<20&&!cancelled&&SystemClock.elapsedRealtime()<sessionDeadline;turn++){
                if(turn>0&&(stopFollowUp||(shared!=null&&!shared.valid(sharedToken))))break;
                phase="capture";
                isFollowUp=turn>0;
                socket.emptyTurn=false;
                socket.transcript.clear();
                resetTurnTools();
                pendingDecision=true;
                JSONObject first=shared==null?capture(socket,turn>0,profile):captureShared(socket,turn>0,profile,cueHandled);
                if(first==null){
                    if(socket.emptyTurn||cancelled||stopFollowUp)
                        decideTurn(policy,userMode,turnSignals(socket,socket.emptyTurn,cancelled||stopFollowUp,isFollowUp));
                    pendingDecision=false;
                    break;
                }
                phase="playback";
                if(shared!=null)event("conversation_state","PLAYBACK");
                TurnPolicy.TurnSignals signals=play(socket,first,isFollowUp);
                TurnPolicy.Decision next=decideTurn(policy,userMode,signals);
                pendingDecision=false;
                if(next.mode==TurnPolicy.FollowUpMode.COMPLETE||cancelled||stopFollowUp||
                        turn==19||SystemClock.elapsedRealtime()>=sessionDeadline)break;
                profile=next;
                SystemClock.sleep(next.postPlaybackGuardMs); // after playback drain, only for reopening
            }
            if(!cancelled&&shared==null)state("Pronto");
        }catch(Exception e){
            if(e instanceof InterruptedException)Thread.currentThread().interrupt();
            if(pendingDecision&&socket!=null)
                decideTurn(policy,userMode,turnSignals(socket,socket.emptyTurn,true,isFollowUp));
            // Do not log URI, API key, server payload or conversation contents.
            if(!cancelled){
                String detail=e instanceof IOException?e.getMessage():e.getClass().getSimpleName();
                if(detail==null)detail=e.getClass().getSimpleName();
                if(!key.isEmpty())detail=detail.replace(key,"[redacted]");
                event("test_error","phase="+phase+" error="+detail);state("Gemini: "+detail);
            }
        }finally{
            startupClosing.set(true);
            if(cueThread!=null&&cueThread.isAlive())cueThread.interrupt();
            if(castThread!=null&&castThread.isAlive())castThread.interrupt();
            try{
                if(socket!=null){socket.transcript.clear();socket.close();}
            }finally{
                boolean interrupted=finishStartup(cueThread,castThread);
                if(!castResultConsumed)castAutoPaused=castPaused.get();
                try{
                    try{
                        if(focusAcquired)manager.abandonAudioFocusRequest(focusRequest);
                    }finally{
                        try{
                            try{if(castAutoPaused&&youtubeHandoff==YouTubeLauncher.handoffSerial()&&!RadioPlayer.INSTANCE.active())CastMedia.resumeAfterVoice(context);}
                            finally{RadioPlayer.INSTANCE.resumeAfterVoice(radioVoiceToken);}
                        }finally{
                            if(shared!=null)shared.endTurn(sharedToken);
                            event("ready",shared==null?"microphone_off":"capture_persistent");
                        }
                    }
                }finally{if(interrupted)Thread.currentThread().interrupt();}
            }
        }
    }
    private static boolean response(JSONObject m){
        if(m.has("toolCall"))return true;
        JSONObject c=m.optJSONObject("serverContent");
        return c!=null&&(c.has("modelTurn")||c.optBoolean("turnComplete")||c.optBoolean("generationComplete"));
    }
    private JSONObject capture(Socket socket,boolean followUp,TurnPolicy.Decision profile) throws Exception{
        finish=false;
        int min=AudioRecord.getMinBufferSize(RATE,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
        if(min<=0)throw new IOException("Microphone buffer unavailable");
        AudioRecord record=null;
        long start=SystemClock.elapsedRealtime(),lastVoice=start;
        boolean speech=false,started=false;
        String endReason="finish";
        int consecutive=0;double floor=12;
        AdaptiveDecimator decimator=new AdaptiveDecimator(RATE,800);
        short[] raw=new short[2048],pcm=new short[320];
        byte[] packet=new byte[3200];int used=0;long samples=0;
        JSONObject pending=null;
        AudioManager microphone=(AudioManager)context.getSystemService(Context.AUDIO_SERVICE);
        long muteCheck=0,silencedSince=-1;
        try{
            if(microphone.isMicrophoneMute())return null;
            record=new AudioRecord(captureSource,RATE,AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,Math.max(16384,min*4));
            if(record.getState()!=AudioRecord.STATE_INITIALIZED)throw new IOException("Microphone unavailable");
            // The socket setup and recorder initialization are complete. Play a short
            // cue before starting capture, so the cue cannot enter our own PCM.
            if(profile.playCue){
                playListenCue();
                if(cancelled||microphone.isMicrophoneMute())return null;
            }
            if(cancelled||(followUp&&stopFollowUp))return null;
            socket.transcript.begin();
            record.startRecording();
            if(record.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException("Microphone not recording");
            started=true;start=lastVoice=SystemClock.elapsedRealtime();
            event("microphone_started","requested_source="+captureSource+" source="+record.getAudioSource()+" rate=16000 session="+record.getAudioSessionId()+" routed="+WakeWordListener.routed(record));state(followUp?"Ti ascolto ancora…":"Ti ascolto…");
            while(!finish&&!cancelled&&!(followUp&&stopFollowUp&&!speech)){
                socket.checkCapture();
                JSONObject msg;
                while((msg=socket.messages.poll())!=null){
                    if(msg.has("goAway"))throw new IOException("Server session ending");
                    if(response(msg)){pending=msg;break;}
                    JSONObject activity=msg.optJSONObject("voiceActivity");
                    if(activity!=null&&"ACTIVITY_START".equals(activity.optString("type"))){speech=true;lastVoice=SystemClock.elapsedRealtime();}
                }
                if(pending!=null)break;
                long now=SystemClock.elapsedRealtime();
                if(now>=muteCheck){
                    muteCheck=now+300;
                    if(microphone.isMicrophoneMute()){cancel();break;}
                    String silenced=WakeWordListener.clientSilenced(record);
                    if("true".equals(silenced)){
                        if(silencedSince<0){silencedSince=now;event("capture_policy","source="+record.getAudioSource()+" silenced=true session="+record.getAudioSessionId());}
                        else if(now-silencedSince>=1200)throw new IOException("Microfono silenziato da Android");
                    }else if("false".equals(silenced)){
                        if(silencedSince>=0)event("capture_policy","source="+record.getAudioSource()+" silenced=false session="+record.getAudioSessionId());
                        silencedSince=-1;
                    }
                }
                if(now-start>=profile.maxCaptureMs){endReason="capture_limit";break;}
                if(!speech&&now-start>=profile.listenWindowMs){endReason="no_speech";break;}
                if(speech&&now-lastVoice>=1600){endReason="local_silence";break;}
                int count=record.read(raw,0,raw.length,AudioRecord.READ_NON_BLOCKING);
                if(count<0)throw new IOException("Microphone read failed: "+count);
                if(count>0)decimator.push(raw,count,now);
                int out;
                while((out=decimator.poll(pcm,0,pcm.length))>0){
                    double energy=0;
                    for(int i=0;i<out;i++){
                        int value=pcm[i];energy+=(double)value*value;
                        packet[used++]=(byte)value;packet[used++]=(byte)(value>>8);
                        if(used==packet.length){
                            socket.captureJson(GeminiProtocol.audio(Base64.encodeToString(packet,Base64.NO_WRAP)));used=0;
                        }
                    }
                    samples+=out;double rms=Math.sqrt(energy/out);
                    if(rms>Math.max(30,floor*2.5)){
                        if(++consecutive>=3){speech=true;lastVoice=now;}
                    }else{consecutive=0;if(!speech)floor=.98*floor+.02*rms;}
                }
                if(count==0)SystemClock.sleep(5);
            }
        }finally{
            if(record!=null){try{record.stop();}catch(Exception ignored){}record.release();}
            if(started)event("microphone_released","source="+captureSource+" samples="+samples+" decim="+decimator.factor()+" measured_rate="+Math.round(decimator.measuredRate()));
        }
        if(cancelled||(followUp&&stopFollowUp&&!speech))return null;
        event("capture_end","reason="+(pending!=null?"server_response":endReason)+" speech="+speech+" samples="+samples+" followup="+followUp);
        if(pending!=null){socket.json(GeminiProtocol.endAudio());return pending;}
        if(!speech&&!finish)return null;
        if(used>0)socket.captureJson(GeminiProtocol.audio(Base64.encodeToString(packet,0,used,Base64.NO_WRAP)));
        socket.json(GeminiProtocol.endAudio());phase="response";event("audio_end","samples="+samples);state("Elaborazione…");
        long deadline=SystemClock.elapsedRealtime()+45000;
        while(true){JSONObject msg=socket.next(deadline);if(msg.has("goAway"))throw new IOException("Server session ending");if(response(msg)){event("response_started","tool="+msg.has("toolCall"));return msg;}}
    }
    /** Manual activity mode: local classified speech, no streamEnd, no silent network turn. */
    private static boolean usefulResponse(JSONObject m){
        if(m.has("toolCall"))return true;
        JSONObject c=m.optJSONObject("serverContent");
        JSONObject t=c==null?null:c.optJSONObject("modelTurn");
        JSONArray parts=t==null?null:t.optJSONArray("parts");
        if(parts!=null)for(int i=0;i<parts.length();i++){
            JSONObject p=parts.optJSONObject(i),b=p==null?null:p.optJSONObject("inlineData");
            if(b!=null&&b.optString("mimeType").startsWith("audio/pcm")&&!b.optString("data").isEmpty())return true;
        }
        return false;
    }
    private void observe(JSONObject msg) throws IOException{
        if(msg.has("goAway"))throw new IOException("Server session ending");
        JSONObject c=msg.optJSONObject("serverContent");
        if(c!=null){
            if(c.optBoolean("interrupted"))throw new IOException("Gemini interrupted");
            if(c.optBoolean("waitingForInput"))event("server_event","waitingForInput");
            if(c.optBoolean("generationComplete"))event("server_event","generationComplete");
            if(c.optBoolean("turnComplete"))event("server_event","turnComplete");
            if(c.has("inputTranscription"))event("server_event","inputTranscription");
        }
        JSONObject va=msg.optJSONObject("voiceActivity");
        if(va!=null){
            String type=va.optString("type");
            if("ACTIVITY_START".equals(type)||"ACTIVITY_END".equals(type))event("server_vad",type);
        }
    }
    private final class PcmPackets {
        final Socket socket;
        final byte[] bytes=new byte[1600]; // 50 ms, bounded
        int used;
        long samples,bufferedSince;
        PcmPackets(Socket s){socket=s;}
        void add(short[] pcm,long enqueuedNs) throws Exception{
            if(System.nanoTime()-enqueuedNs>FrameBus.MAX_AGE_NS)throw new IOException("Live PCM stale");
            for(short value:pcm){bytes[used++]=(byte)value;bytes[used++]=(byte)(value>>8);}
            samples+=pcm.length;
            if(used==bytes.length)flush();
        }
        void flush() throws Exception{
            if(used==0)return;
            socket.checkCapture();
            long now=SystemClock.elapsedRealtime();
            // The library has an asynchronous write queue; stop a blocked writer
            // rather than adding unbounded audio to it.
            if(socket.hasBufferedData()){
                if(bufferedSince==0)bufferedSince=now;
                else if(now-bufferedSince>=1000)throw new IOException("Live send backlog");
            }else bufferedSince=0;
            socket.captureJson(GeminiProtocol.audio(Base64.encodeToString(bytes,0,used,Base64.NO_WRAP)));
            java.util.Arrays.fill(bytes,(byte)0);used=0;
        }
        void clear(){java.util.Arrays.fill(bytes,(byte)0);used=0;}
    }
    private JSONObject captureShared(Socket socket,boolean followUp,TurnPolicy.Decision profile,boolean cueHandled) throws Exception{
        finish=false;
        if(followUp){
            if(stopFollowUp)return null;
            shared.resume(sharedToken,System.nanoTime()); // new turn, no playback PCM
        }
        socket.checkCapture();
        if(profile.playCue&&!cueHandled){
            shared.pause(sharedToken);
            playListenCue();
            if(!waitGuard(System.nanoTime()+CUE_GUARD_NS))return null;
            shared.resetTurn(sharedToken,System.nanoTime());
        }
        socket.checkCapture();
        phase=followUp?"follow_up_wait":"wait_speech";
        event("conversation_state",followUp?"FOLLOW_UP_WAIT":"WAIT_SPEECH");
        state(followUp?"Ti ascolto ancora…":"Ti ascolto…");
        long start=SystemClock.elapsedRealtime(),firstSeq=-1,lastSeq=-1;
        final long noSpeechMs=profile.listenWindowMs;
        FrameBus.Frame frame=new FrameBus.Frame();
        SpeechTurnGate gate=new SpeechTurnGate(profile.startWindowFrames,profile.startVoicedFrames,profile.endQuietFrames);
        // Keep only the bounded profile's PCM preceding a local speech decision, all post-hit.
        short[][] lead=new short[profile.leadFrames][FrameBus.SAMPLES];
        long[] leadTime=new long[lead.length];
        int leadHead=0,leadSize=0;
        PcmPackets packets=new PcmPackets(socket);
        String endReason="finish";
        try(WebRtcVad vad=new WebRtcVad(profile.vadMode)){
            while(!finish&&!cancelled&&!(followUp&&stopFollowUp&&!gate.started())){
                socket.checkCapture();
                JSONObject msg;
                while((msg=socket.messages.poll())!=null){
                    observe(msg);
                    JSONObject c=msg.optJSONObject("serverContent");
                    // A manual turn cannot legally start generating before activityEnd.
                    // Do not execute a stale tool call or send another turn into it.
                    if(usefulResponse(msg)||(c!=null&&c.optBoolean("turnComplete")))
                        throw new IOException("Unexpected response before activityEnd");
                }
                long now=SystemClock.elapsedRealtime();
                long elapsed=now-start;
                if(elapsed>=profile.maxCaptureMs){endReason="capture_limit";break;}
                if(!gate.started()&&elapsed>=noSpeechMs&&
                        (!gate.onsetInProgress()||elapsed>=noSpeechMs+profile.onsetGraceMs)){
                    endReason="no_speech";break;
                }
                if(!shared.poll(sharedToken,frame,20))continue;
                socket.checkCapture();
                if(firstSeq<0)firstSeq=frame.sequence;lastSeq=frame.sequence;
                SpeechTurnGate.Event decision=gate.step(vad.speech(frame.pcm));
                if(decision==SpeechTurnGate.Event.WAIT||decision==SpeechTurnGate.Event.START){
                    int slot;
                    if(leadSize==lead.length){slot=leadHead;leadHead=(leadHead+1)%lead.length;}
                    else {slot=(leadHead+leadSize)%lead.length;leadSize++;}
                    System.arraycopy(frame.pcm,0,lead[slot],0,FrameBus.SAMPLES);
                    leadTime[slot]=frame.enqueuedNs;
                    if(decision==SpeechTurnGate.Event.START){
                        socket.transcript.begin();
                        socket.captureJson(GeminiProtocol.activityStart());
                        phase="user_speaking";event("conversation_state","USER_SPEAKING");
                        event("local_vad","START mode="+profile.vadMode);
                        for(int k=0;k<leadSize;k++){int s=(leadHead+k)%lead.length;packets.add(lead[s],leadTime[s]);}
                        for(short[] f:lead)java.util.Arrays.fill(f,(short)0);
                        leadHead=leadSize=0;
                    }
                }else{
                    packets.add(frame.pcm,frame.enqueuedNs);
                    if(decision==SpeechTurnGate.Event.END){endReason="local_vad_end";break;}
                }
            }
            if(cancelled)return null;
            socket.checkCapture();
            if(gate.started())packets.flush();
            if(!shared.endTurn(sharedToken))throw new IOException("Audio lease lost · "+shared.reason());
            if(!gate.started()){
                event("capture_end","reason=no_speech speech=false samples=0 followup="+followUp+
                    " observed_first_seq="+firstSeq+" observed_last_seq="+lastSeq);
                if(followUp)event("follow_up_quiet","window_ms="+noSpeechMs);
                return null;
            }
            socket.json(GeminiProtocol.activityEnd());
            event("local_vad","END reason="+endReason);
            event("capture_end","reason="+endReason+" speech=true samples="+packets.samples+" followup="+followUp+
                " observed_first_seq="+firstSeq+" observed_last_seq="+lastSeq);
            phase="response";event("conversation_state","WAIT_RESPONSE");state("Elaborazione…");
            long deadline=SystemClock.elapsedRealtime()+15000;
            while(true){
                JSONObject msg=socket.next(deadline);
                observe(msg);
                if(usefulResponse(msg)){event("response_started","tool="+msg.has("toolCall"));return msg;}
                JSONObject c=msg.optJSONObject("serverContent");
                if(c!=null&&c.optBoolean("turnComplete")){socket.emptyTurn=true;event("no_response","empty_turn");return null;}
            }
        }finally{
            shared.endTurn(sharedToken);
            packets.clear();java.util.Arrays.fill(frame.pcm,(short)0);
            for(short[] f:lead)java.util.Arrays.fill(f,(short)0);
        }
    }
    private void playListenCue(){
        if(cancelled||Thread.currentThread().isInterrupted())return;
        final int volume=FridayPrefs.listenCueVolume(context);
        short[] pcm=ListenCue.pcm(volume);AudioTrack track=null;
        try{
            track=new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(ListenCue.RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(pcm.length*2).setTransferMode(AudioTrack.MODE_STATIC).build();
            if(track.write(pcm,0,pcm.length,AudioTrack.WRITE_BLOCKING)!=pcm.length||track.getState()!=AudioTrack.STATE_INITIALIZED)
                throw new IOException("cue unavailable");
            if(cancelled||Thread.currentThread().isInterrupted())return;
            track.play();
            long until=SystemClock.elapsedRealtime()+500;
            while(!cancelled&&!Thread.currentThread().isInterrupted()&&(track.getPlaybackHeadPosition()&0xffffffffL)<pcm.length&&SystemClock.elapsedRealtime()<until)Thread.sleep(10);
            if(!cancelled&&!Thread.currentThread().isInterrupted()&&(track.getPlaybackHeadPosition()&0xffffffffL)>=pcm.length)
                event("listen_cue","started=true duration_ms=140 volume="+volume);
            else event("listen_cue","unavailable");
        }catch(InterruptedException e){Thread.currentThread().interrupt();}
        catch(Exception e){event("listen_cue","unavailable");}
        finally{if(track!=null)track.release();}
    }
    private void handleTools(Socket socket,JSONObject call) throws Exception{
        if(call==null)return;
        JSONArray calls=call.optJSONArray("functionCalls");if(calls==null||calls.length()>8)throw new IOException("Invalid tool calls");
        JSONArray responses=new JSONArray();
        for(int i=0;i<calls.length();i++){
            socket.checkTransport();JSONObject f=calls.getJSONObject(i);
            String id=f.optString("id"),name=f.optString("name");
            if(id.isEmpty()||id.length()>256||name.length()>80)throw new IOException("Invalid tool identifier");
            JSONObject cached=completedTools.get(id);
            if(cached==null){
                if(completedTools.size()>=64)throw new IOException("Tool limit");
                state("Esecuzione comando…");
                long toolStart=SystemClock.elapsedRealtime();
                String safeName=TurnPolicy.safeToolName(name);
                event("native_tool_start",safeName);
                JSONObject args=f.optJSONObject("args");
                if("play_radio".equals(name)||("control_media".equals(name)&&args!=null&&
                        ("pause".equals(args.optString("action"))||"stop".equals(args.optString("action"))||"close".equals(args.optString("action")))))castAutoPaused=false;
                JSONObject result=tools.execute(name,args,radioVoiceToken);
                cached=new JSONObject().put("id",id).put("name",name).put("response",result);completedTools.put(id,cached);
                String resultStatus=result.optString("status","unknown");
                if(!java.util.Arrays.asList("verified","rejected","unknown","unavailable").contains(resultStatus))resultStatus="unknown";
                event("native_tool",safeName+" status="+resultStatus+" elapsed_ms="+(SystemClock.elapsedRealtime()-toolStart));
            }
            // A cached result returned this turn also describes the current model exchange;
            // this does not execute the hardware command again.
            JSONObject returned=cached.optJSONObject("response");
            recordToolResult(cached.optString("name"),returned==null?"unknown":returned.optString("status","unknown"));
            responses.put(cached);
        }
        socket.json(new JSONObject().put("toolResponse",new JSONObject().put("functionResponses",responses)));
    }
    private TurnPolicy.TurnSignals play(Socket socket,JSONObject first,boolean isFollowUp) throws Exception{
        AudioTrack track=null;long frames=0;int prebufferTarget=0,prebuffered=0;boolean playing=false,complete=false;
        long deadline=SystemClock.elapsedRealtime()+90000;
        try{
            JSONObject msg=first;
            while(!cancelled){
                socket.checkTransport();
                if(msg.has("toolCall")){
                    if(track!=null&&!playing&&frames>0){
                        state("Sto rispondendo…");event("playback_started","PCM 24000");track.play();playing=true;
                    }
                    handleTools(socket,msg.optJSONObject("toolCall"));deadline=Math.min(sessionDeadline,SystemClock.elapsedRealtime()+90000);
                }
                JSONObject c=msg.optJSONObject("serverContent");
                if(c!=null){
                    JSONObject turn=c.optJSONObject("modelTurn");
                    JSONArray parts=turn==null?null:turn.optJSONArray("parts");
                    if(parts!=null)for(int i=0;i<parts.length();i++){
                        JSONObject part=parts.optJSONObject(i),blob=part==null?null:part.optJSONObject("inlineData");
                        if(blob==null||!blob.optString("mimeType").startsWith("audio/pcm"))continue;
                        String mime=blob.optString("mimeType");
                        if(mime.contains("rate=")&&!mime.contains("rate=24000"))throw new IOException("Unsupported PCM rate");
                        byte[] audio=Base64.decode(blob.getString("data"),Base64.DEFAULT);
                        if(audio.length%2!=0||audio.length>512000)throw new IOException("Invalid PCM chunk");
                        if(audio.length==0)continue;
                        if(track==null){
                            int min=AudioTrack.getMinBufferSize(OUTPUT_RATE,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT);
                            if(min<=0)throw new IOException("Speaker buffer unavailable");
                            int bufferBytes=Math.max(min,PLAYBACK_BUFFER_BYTES);
                            // Pre-fill at most half the track buffer so WRITE_BLOCKING cannot block before play().
                            prebufferTarget=(Math.min(bufferBytes/2,PLAYBACK_PREBUFFER_BYTES)&~1);
                            track=new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(OUTPUT_RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                                    .setBufferSizeInBytes(bufferBytes).setTransferMode(AudioTrack.MODE_STREAM).build();
                            if(track.getState()!=AudioTrack.STATE_INITIALIZED)throw new IOException("Speaker unavailable");
                        }
                        for(int offset=0;offset<audio.length&&!cancelled;){
                            socket.checkTransport();
                            if(SystemClock.elapsedRealtime()>deadline)throw new IOException("Playback timeout");
                            int maxChunk=playing?1920:Math.min(1920,prebufferTarget-prebuffered);
                            if(!playing&&maxChunk<=0){
                                state("Sto rispondendo…");event("playback_started","PCM 24000");track.play();playing=true;
                                maxChunk=1920;
                            }
                            int written=track.write(audio,offset,Math.min(maxChunk,audio.length-offset),AudioTrack.WRITE_BLOCKING);
                            if(written<=0||written%2!=0)throw new IOException("Speaker write failed: "+written);
                            offset+=written;frames+=written/2;
                            if(!playing){
                                prebuffered+=written;
                                if(prebuffered>=prebufferTarget){
                                    state("Sto rispondendo…");event("playback_started","PCM 24000");track.play();playing=true;
                                }
                            }
                        }
                    }
                    if(c.optBoolean("interrupted"))throw new IOException("Gemini interrupted");
                    if(c.optBoolean("turnComplete")){complete=true;break;}
                }
                if(msg.has("goAway"))throw new IOException("Server session ending");
                msg=socket.next(deadline);
            }
            if(track!=null&&!cancelled&&complete){
                if(!playing&&frames>0){
                    state("Sto rispondendo…");event("playback_started","PCM 24000");track.play();playing=true;
                }
                long drain=SystemClock.elapsedRealtime()+5000;
                while(!cancelled&&(track.getPlaybackHeadPosition()&0xffffffffL)<frames){
                    socket.checkTransport();
                    if(SystemClock.elapsedRealtime()>drain)throw new IOException("Speaker drain timeout");
                    SystemClock.sleep(20);
                }
                if(!cancelled)event("playback_completed","frames="+frames);
            }
            boolean empty=complete&&frames==0;
            if(empty)event("no_response","empty_turn");
            return turnSignals(socket,empty,cancelled||stopFollowUp||!complete||socket.failure!=null,isFollowUp);
        }finally{
            socket.transcript.clear();
            if(track!=null){try{track.pause();track.flush();track.stop();}catch(Exception ignored){}track.release();}
        }
    }
}
