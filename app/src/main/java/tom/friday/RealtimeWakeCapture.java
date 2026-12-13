package tom.friday;

import android.content.Context;
import android.content.BroadcastReceiver;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTimestamp;
import android.os.Debug;
import android.os.Process;
import android.os.SystemClock;
import io.homeassistant.companion.android.microwakeword.MicroWakeWord;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Wake-only stock-inspired capture: one recorder, dedicated blocking reader,
 * caller owns inference, separate control worker owns periodic Android IPC/logs.
 * Direct/read/copy buffers are reused; the queue has a fixed capacity.
 */
final class RealtimeWakeCapture {
    private static final int QUEUE_BLOCKS=30;
    private static final long MAX_WAIT_NS=400_000_000L,MAX_PCM_AGE_NS=600_000_000L;
    private final Context context;
    private final BooleanSupplier stopped;
    private final Runnable ready;
    private final Consumer<String> log;
    private final Consumer<Boolean> policy;
    private final WakeTrial trial;
    private final ConversationController conversation;
    private final int source,profile,channel,rate,channels,blockFrames,blockSamples,blockBytes;
    private final float cutoff;
    private final int window;
    private final ByteBuffer model;
    private final boolean detailed,rapid;
    private final RapidWakeGate gate;
    private boolean checkedResetAllowed;
    private volatile long timestampRejected,timestampErrors;
    private volatile String timestampReason="none";
    private final WakeBlockQueue queue;
    private final AudioManager audio;
    private final RealtimeWakeMetrics metrics=new RealtimeWakeMetrics();
    private volatile AudioRecord recorder;
    private volatile boolean closing,muted,rateValidated;
    private volatile String failure,silenced="unknown",lastRoute="";
    private volatile long readyEpoch=-1,framesRead,shortReads,zeroReads,lastReadNs,driftNs,timestampUpdates;
    private volatile long readySerial,rateGeneration,validatedGeneration=-1;
    private BroadcastReceiver muteReceiver;
    private volatile double rateMeasured;
    private volatile int readerPriority=Integer.MAX_VALUE;
    private Thread reader,control;
    private WakeEffects effects;
    private WakeMonitor monitor;
    private long engine;

    RealtimeWakeCapture(Context c,BooleanSupplier stopped,Runnable ready,Consumer<String> log,
            Consumer<Boolean> policy,WakeTrial trial,int source,int profile,int channel,
            ByteBuffer model,float cutoff,int window){
        this(c,stopped,ready,log,policy,trial,source,profile,channel,model,cutoff,window,null);
    }
    RealtimeWakeCapture(Context c,BooleanSupplier stopped,Runnable ready,Consumer<String> log,
            Consumer<Boolean> policy,WakeTrial trial,int source,int profile,int channel,
            ByteBuffer model,float cutoff,int window,ConversationController conversation){
        this.context=c;this.stopped=stopped;this.ready=ready;this.log=log;this.policy=policy;this.trial=trial;
        this.conversation=conversation;
        if(conversation!=null&&(trial!=null||profile!=WakeCaptureOptions.NATIVE))
            throw new IllegalArgumentException("Persistent capture requires native profile");
        this.source=source;this.profile=profile;this.channel=channel;this.model=model;this.cutoff=cutoff;this.window=window;
        rate=WakeCaptureOptions.rate(profile);channels=WakeCaptureOptions.channels(profile);
        blockFrames=rate/50;blockSamples=blockFrames*channels;blockBytes=blockSamples*2;
        queue=new WakeBlockQueue(QUEUE_BLOCKS,blockSamples);
        audio=(AudioManager)c.getSystemService(Context.AUDIO_SERVICE);
        rapid=FridayPrefs.rapidWake(c);gate=new RapidWakeGate(window,cutoff);
        detailed=log!=null&&(trial!=null||FridayPrefs.wakeDiagnostics(c));
    }
    private boolean active(){return !closing&&!muted&&!stopped.getAsBoolean()&&failure==null;}
    private void emit(String line){if(log!=null)log.accept(line);}
    private boolean rateValid(){return rateValidated&&(conversation==null||validatedGeneration==rateGeneration);}
    private void invalidateConversation(String reason){
        if(conversation==null)return;
        switch(reason){
            case "stale_pcm":case "persistent_stale_pcm":case "pcm_discontinuity":case "capture_epoch":
            case "capture_unavailable":case "timestamp_drift":case "repeated_discontinuity":
            case "capture_closed":conversation.onCaptureDiscontinuity(reason);break;
            default:conversation.invalidate(reason);
        }
    }
    private void invalidateQueue(String reason){queue.invalidate();invalidateConversation(reason);}
    private void discard(WakeBlockQueue.Block b){queue.discard(b);invalidateConversation("stale_pcm");}
    private void fail(String reason){if(failure==null)failure=reason;queue.close();invalidateConversation(reason);}
    private void newEngine(){
        if(engine!=0){long old=engine;engine=0;MicroWakeWord.nativeDestroy(old);}
        engine=MicroWakeWord.nativeCreate(model,16000,10,cutoff,window);
        if(engine==0)throw new IllegalStateException("Wake engine unavailable");
        if(rapid)MicroWakeWord.nativeEnableRawStream(engine);
        gate.reset();
    }
    private void resetEngine(){
        if(checkedResetAllowed&&engine!=0&&MicroWakeWord.nativeResetChecked(engine)){gate.reset();emit("wake_reset method=in_place");}
        else {newEngine();emit("wake_reset method=recreate");}
    }
    boolean listen(String selected) throws Exception {
        // All three models use checked reset, retaining recreation if native reset fails.
        checkedResetAllowed="friday".equals(selected)||"nabu".equals(selected)||"jarvis".equals(selected);
        try {
            if(!active()||audio.isMicrophoneMute())return false;
            newEngine();
            int mask=channels==2?AudioFormat.CHANNEL_IN_STEREO:AudioFormat.CHANNEL_IN_MONO;
            int min=AudioRecord.getMinBufferSize(rate,mask,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0)throw new IllegalStateException("Unsupported wake format");
            int buffer=Math.max(min*5,blockBytes);
            if(profile==WakeCaptureOptions.NATIVE)buffer=Math.max(buffer,9600*channels*2);
            recorder=new AudioRecord(source,rate,mask,AudioFormat.ENCODING_PCM_16BIT,buffer);
            if(recorder.getState()!=AudioRecord.STATE_INITIALIZED||recorder.getSampleRate()!=rate||
                recorder.getChannelCount()!=channels||recorder.getAudioFormat()!=AudioFormat.ENCODING_PCM_16BIT)
                throw new IllegalStateException("Wake recorder format mismatch");
            boolean preferred=false;
            for(AudioDeviceInfo d:audio.getDevices(AudioManager.GET_DEVICES_INPUTS)){
                if(d.getType()==AudioDeviceInfo.TYPE_BUILTIN_MIC){preferred=recorder.setPreferredDevice(d);break;}
            }
            effects=new WakeEffects(context,recorder,log);
            if(Build.VERSION.SDK_INT>=28){
                BroadcastReceiver receiver=new BroadcastReceiver(){
                    @Override public void onReceive(Context c,Intent intent){
                        if(AudioManager.ACTION_MICROPHONE_MUTE_CHANGED.equals(intent.getAction())){
                            // Any mute transition invalidates pending PCM, including a fast mute/unmute.
                            muted=true;queue.close();invalidateConversation("mute_transition");
                        }
                    }
                };
                context.registerReceiver(receiver,new IntentFilter(AudioManager.ACTION_MICROPHONE_MUTE_CHANGED));
                muteReceiver=receiver;
            }
            if(!active()||audio.isMicrophoneMute())return false;
            recorder.startRecording();
            if(recorder.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IllegalStateException("Wake recorder not recording");
            final String format="profile="+WakeCaptureOptions.name(profile)+" requested_source="+source+
                " source="+recorder.getAudioSource()+" session="+recorder.getAudioSessionId()+" rate="+rate+
                " channels="+channels+" block_bytes="+blockBytes+" buffer_frames="+recorder.getBufferSizeInFrames()+
                " preferred_builtin="+preferred+" channel="+WakeCaptureOptions.channelName(channel)+
                " persistent="+(conversation!=null);
            if(detailed)monitor=new WakeMonitor(SystemClock.elapsedRealtime(),log);
            if(trial!=null){trial.setVerboseLevels(false);trial.start(SystemClock.elapsedRealtime());}
            // Wait for the first policy snapshot. Never queue data across a policy epoch.
            queue.policy(true,false);
            lastReadNs=System.nanoTime();
            reader=new Thread(this::readLoop,"friday-capture");
            control=new Thread(()->controlLoop(format,selected),"friday-audio-control");
            reader.start();control.start();
            return consume();
        } catch(Exception e){
            emit("realtime_error "+e.getClass().getSimpleName()+" reason="+e.getMessage());
            throw e;
        } finally {
            closing=true;queue.close();
            if(conversation!=null){
                if(muted||stopped.getAsBoolean())conversation.invalidate(muted?"mute":"service_stop");
                else conversation.onCaptureDiscontinuity("capture_closed");
            }
            if(muteReceiver!=null)try{context.unregisterReceiver(muteReceiver);}catch(RuntimeException ignored){}
            // The caller, not the UI thread, stops the blocking reader.
            if(recorder!=null)try{recorder.stop();}catch(RuntimeException ignored){}
            if(control!=null)control.interrupt();
            if(reader!=null)reader.interrupt();
            join(reader,1500);join(control,1000);
            if(effects!=null)effects.close();
            if(recorder!=null)recorder.release();
            if(reader!=null&&reader.isAlive()){join(reader,500);if(reader.isAlive())emit("capture_reader_stop_timeout");}
            if(control!=null&&control.isAlive())emit("capture_control_stop_timeout");
            if(conversation!=null)conversation.shutdown();
            if(engine!=0){MicroWakeWord.nativeDestroy(engine);engine=0;}
            emit("capture_stopped profile="+WakeCaptureOptions.name(profile)+" muted="+muted+" read_frames="+framesRead+
                " dropped_blocks="+queue.droppedBlocks()+" dropped_samples="+queue.droppedSamples()+
                " discontinuities="+queue.discontinuities()+" overflows="+queue.overflows()+" stale_blocks="+queue.staleBlocks());
            if(reader!=null&&reader.isAlive())throw new IllegalStateException("Capture reader did not stop");
        }
    }
    private static void join(Thread thread,long ms){
        if(thread!=null)try{thread.join(ms);}catch(InterruptedException e){Thread.currentThread().interrupt();}
    }
    private void readLoop(){
        try{
            try{Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);}catch(RuntimeException ignored){}
            try{readerPriority=Process.getThreadPriority(Process.myTid());}catch(RuntimeException ignored){}
            ByteBuffer direct=ByteBuffer.allocateDirect(blockBytes).order(ByteOrder.nativeOrder());
            ShortBuffer shorts=direct.asShortBuffer();
            short[] raw=new short[blockSamples];
            AudioTimestamp stamp=new AudioTimestamp();WakeCaptureClock clock=new WakeCaptureClock(rate);
            long nextTimestamp=0,position=0,windowStart=0,windowFrames=0;
            int badWindows=0;
            long lastRateGeneration=-1;
            while(active()){
                long epoch=queue.epoch(),rateGen=rateGeneration;
                if(conversation!=null&&rateGen!=lastRateGeneration){
                    windowStart=0;windowFrames=position;badWindows=0;rateValidated=false;
                    lastRateGeneration=rateGen;
                }
                direct.clear();
                int bytes=recorder.read(direct,blockBytes,AudioRecord.READ_BLOCKING);
                long end=System.nanoTime();
                if(!active())break;
                if(bytes<0){fail("read_error="+bytes);break;}
                if(bytes==0){
                    zeroReads++;
                    if(end-lastReadNs>2_000_000_000L){fail("read_stalled");break;}
                    SystemClock.sleep(5);continue;
                }
                lastReadNs=end;
                if(bytes>blockBytes||bytes%(channels*2)!=0){fail("unaligned_read="+bytes);break;}
                if(bytes!=blockBytes)shortReads++;
                int samples=bytes/2,n=samples/channels;
                shorts.position(0);shorts.get(raw,0,samples);
                long first=position;position+=n;framesRead=position;
                if(end>=nextTimestamp){
                    nextTimestamp=end+250_000_000L;
                    try{
                        int rc=recorder.getTimestamp(stamp,AudioTimestamp.TIMEBASE_MONOTONIC);
                        long queryNow=System.nanoTime();
                        if(rc==AudioRecord.SUCCESS){
                            if(clock.update(stamp.framePosition,stamp.nanoTime,queryNow)){
                                driftNs=clock.driftNs();timestampUpdates++;
                                if(Math.abs(driftNs)>100_000_000L){invalidateQueue("timestamp_drift");}
                            }else{
                                timestampRejected++;timestampReason=clock.rejection();
                                if(timestampRejected<=3||timestampRejected%120==0)emit("wake_timestamp rejected="+timestampReason+" frame="+stamp.framePosition+" stamp_ns="+stamp.nanoTime+" now_ns="+queryNow+" delta_ns="+(queryNow-stamp.nanoTime));
                            }
                        }else {timestampErrors++;timestampReason="status_"+rc;}
                    }catch(RuntimeException ignored){timestampErrors++;timestampReason="exception";}
                }
                boolean anchored=clock.anchored(first,end);
                long firstNs=anchored?clock.time(first):clock.estimate(end,n);
                // Ignore first read (may have predated the rate window); allow startup burst.
                if(windowStart==0){windowStart=end;windowFrames=position;}
                else{
                    long elapsed=end-windowStart;
                    if(elapsed>=1_000_000_000L){
                        rateMeasured=(position-windowFrames)*1e9/elapsed;
                        rateValidated=Math.abs(rateMeasured/rate-1)<=.05;validatedGeneration=rateGen;
                        if(rateMeasured>rate*1.5){fail("sample_flood rate="+Math.round(rateMeasured)+" expected="+rate);break;}
                        if(elapsed>=5_000_000_000L){
                            badWindows=Math.abs(rateMeasured/rate-1)>.05?badWindows+1:0;
                            windowStart=end;windowFrames=position;
                            if(badWindows>=2){fail("rate_mismatch rate="+Math.round(rateMeasured)+" expected="+rate);break;}
                        }
                    }
                }
                queue.offer(raw,samples,first,firstNs,anchored,end,epoch);
                if(conversation!=null&&conversation.busy()&&!queue.current(epoch))invalidateConversation("capture_epoch");
            }
        }catch(RuntimeException e){if(active())fail("reader_"+e.getClass().getSimpleName());}
    }
    private void controlLoop(String format,String selected){
        try{
            emit("capture_started "+format+" routed="+WakeWordListener.routed(recorder));
            emit("wake_config model="+selected+" threshold="+cutoff+" effective_threshold="+((int)(cutoff*255f)/255f)+
                " "+effects.snapshot(recorder)+" active="+WakeWordListener.activeRecordings(context));
            String lastPolicy=null;long announced=-1,announcedSerial=-1,observedEpoch=-1,nextReport=SystemClock.elapsedRealtime()+1000;
            while(active()){
                if(audio.isMicrophoneMute()){muted=true;invalidateQueue("mute");emit("capture_muted");break;}
                String next=WakeWordListener.clientSilenced(recorder);
                String route=WakeWordListener.routed(recorder);
                boolean routeChanged=!route.equals(lastRoute);
                if(routeChanged&&!lastRoute.isEmpty()&&!"none".equals(lastRoute)&&!"?".equals(lastRoute)){
                    fail("route_changed old="+lastRoute+" new="+route);break;
                }
                boolean changed=!next.equals(lastPolicy)||routeChanged;
                boolean blocked=conversation==null?"true".equals(next):
                    !"false".equals(next)||!route.startsWith("15:");
                if(conversation!=null&&changed){
                    rateGeneration++;rateValidated=false;
                    invalidateConversation("capture_policy_or_route");
                }
                queue.policy(blocked,changed);
                silenced=next;lastRoute=route;
                if(changed){
                    emit("capture_policy source="+recorder.getAudioSource()+" session="+recorder.getAudioSessionId()+
                        " silenced="+next+" routed="+route);
                    if(active()&&policy!=null&&(conversation==null||!conversation.busy())&&
                        !next.equals(lastPolicy)&&!"unknown".equals(next))policy.accept(blocked);
                    lastPolicy=next;
                }
                if(System.nanoTime()-lastReadNs>2_000_000_000L){fail("capture_watchdog");break;}
                long currentEpoch=queue.epoch();
                if(observedEpoch!=currentEpoch){
                    observedEpoch=currentEpoch;
                    if(active()&&policy!=null&&(conversation==null||!conversation.busy())&&
                        !blocked&&!changed&&"false".equals(next))policy.accept(false);
                }
                long re=readyEpoch,serial=readySerial;
                if(re>=0&&(re!=announced||serial!=announcedSerial)&&queue.current(re)&&active()&&rateValid()&&
                    (conversation==null||!conversation.busy())){
                    announced=re;announcedSerial=serial;ready.run();
                    long rearm=conversation==null?0:conversation.rearmWatermark();
                    emit("wake_ready epoch="+re+" serial="+serial+(rearm>0?" rearm_ms="+Math.max(0,(System.nanoTime()-rearm)/1_000_000L):""));
                }
                long now=SystemClock.elapsedRealtime();
                if(now>=nextReport){
                    nextReport=now+1000;
                    if(monitor!=null&&monitor.due(now)){
                        String details="profile="+WakeCaptureOptions.name(profile)+" source="+source+" session="+recorder.getAudioSessionId()+
                            " reader_nice="+(readerPriority==Integer.MAX_VALUE?"n/d":Integer.toString(readerPriority))+" raw_frame_rate="+Math.round(rateMeasured)+" rate_valid="+rateValid()+" read_frames="+framesRead+
                            " rapid="+rapid+" timestamp_updates="+timestampUpdates+" timestamp_rejected="+timestampRejected+" timestamp_errors="+timestampErrors+" timestamp_reason="+timestampReason+" timestamp_drift_us="+driftNs/1000L+
                            " short_reads="+shortReads+" zero_reads="+zeroReads+" queued_blocks="+queue.size()+
                            " queue_high_water="+queue.highWater()+" dropped_blocks="+queue.droppedBlocks()+
                            " dropped_samples="+queue.droppedSamples()+" discontinuities="+queue.discontinuities()+
                            " overflows="+queue.overflows()+" stale_blocks="+queue.staleBlocks()+" "+metrics.report(channels);
                        monitor.report(now,false,details);
                    }
                }
                Thread.sleep(200);
            }
        }catch(InterruptedException ignored){}catch(RuntimeException e){if(active())fail("control_"+e.getClass().getSimpleName());}
    }
    private boolean consume() throws Exception {
        try{Process.setThreadPriority(-8);}catch(RuntimeException ignored){}
        WakeBlockQueue.Block b=new WakeBlockQueue.Block(blockSamples);
        StereoWakeFir fir=channels==2?new StereoWakeFir(channel):null;
        short[] mono=new short[blockFrames/(channels==2?3:1)],frame=new short[160];
        int offset=0,resets=0,stale=0;long lastEpoch=-1,expectedFrame=-1,frameTime=0,frameEnqueued=0,resetWindow=System.nanoTime();
        boolean frameAnchored=false,conversationWasActive=false;
        while(active()){
            if(trial!=null&&trial.advance(SystemClock.elapsedRealtime()))return false;
            if(!queue.poll(b,20))continue;
            long now=System.nanoTime();
            if(!queue.current(b.epoch))continue;
            if(now-b.enqueuedNs>MAX_WAIT_NS||(b.anchored&&now-b.firstNs>MAX_PCM_AGE_NS)){
                discard(b);if(++stale>=50){fail("persistent_stale_pcm");break;}continue;
            }
            stale=0;
            if(b.epoch!=lastEpoch||expectedFrame!=b.firstFrame){
                if(lastEpoch!=-1){
                    if(now-resetWindow>10_000_000_000L){resets=0;resetWindow=now;}
                    if(++resets>5){fail("repeated_discontinuity");break;}
                    invalidateConversation("pcm_discontinuity");
                    resetEngine();
                    emit("wake_discontinuity reset_engine epoch="+b.epoch);
                }
                lastEpoch=b.epoch;offset=0;readyEpoch=-1;if(fir!=null)fir.reset();
            }
            expectedFrame=b.firstFrame+b.samples/channels;
            if(!queue.current(b.epoch))continue;
            long cpu=detailed?Debug.threadCpuTimeNanos():0;
            if(detailed)metrics.block(b,channels,now);
            int firstOffset=fir==null?0:fir.firstOutputOffset();
            int count;
            if(fir==null){count=b.samples;System.arraycopy(b.pcm,0,mono,0,count);}
            else count=fir.process(b.pcm,b.samples,mono);
            for(int i=0;i<count&&active()&&queue.current(b.epoch);){
                if(offset==0){
                    long inputOffset=fir==null?i:firstOffset+3L*i-StereoWakeFir.DELAY;
                    frameTime=b.firstNs+inputOffset*1_000_000_000L/rate;
                    frameEnqueued=b.enqueuedNs;frameAnchored=b.anchored;
                }else frameAnchored&=b.anchored;
                int n=Math.min(160-offset,count-i);System.arraycopy(mono,i,frame,offset,n);i+=n;offset+=n;
                if(offset!=160)continue;
                offset=0;
                long begin=System.nanoTime();
                if(begin-frameEnqueued>MAX_WAIT_NS||(frameAnchored&&begin-frameTime>MAX_PCM_AGE_NS)){discard(b);break;}
                if(conversation!=null){
                    if(conversation.busy()){
                        conversationWasActive=true;
                        if(!rateValid()||!"false".equals(silenced)||!queue.current(b.epoch)||!active()){
                            invalidateConversation("capture_unavailable");
                        }else conversation.publish(frame,b.epoch,frameTime,frameEnqueued,frameAnchored);
                        continue; // half-duplex gate: no inference or hit while Live owns the turn
                    }
                    if(conversationWasActive){
                        resetEngine();readyEpoch=-1;readySerial++;conversationWasActive=false;
                        emit("persistent_rearm epoch="+b.epoch+" recorder_session="+recorder.getAudioSessionId());
                    }
                    // Frames read before the conversation ended can contain playback or a previous command.
                    if(frameTime<conversation.rearmWatermark())continue;
                    if(rateValid()&&queue.current(b.epoch)&&"false".equals(silenced)&&conversation.takeManual()){
                        if(audio.isMicrophoneMute()||!"false".equals(WakeWordListener.clientSilenced(recorder))||
                            !WakeWordListener.routed(recorder).equals(lastRoute)){
                            invalidateQueue("manual_policy");break;
                        }
                        readyEpoch=-1;
                        if(conversation.begin(b.epoch,System.nanoTime(),"manual")){
                            conversationWasActive=true;
                            if(!queue.current(b.epoch)||!active())invalidateConversation("activation_epoch");
                        }
                        continue;
                    }
                }
                boolean hit=MicroWakeWord.nativeProcessAudio(engine,frame);
                int raw=rapid?MicroWakeWord.nativeLastRaw(engine):-1;
                // Keep inference running during startup, but never accept a hit before rate validation.
                if(rapid)hit=gate.step(raw,rateValid());
                long finished=System.nanoTime();
                if(detailed)metrics.inference(finished-begin);
                if(!active()||!queue.current(b.epoch))break;
                float score=rapid?(raw<0?-1f:gate.lastScore()):MicroWakeWord.nativeLastWindowMean(engine);
                int ignore=rapid?(gate.ready()?0:-1):MicroWakeWord.nativeLastIgnoreWindows(engine);
                if(score>=0&&ignore>=0&&rateValid())readyEpoch=b.epoch;
                if(hit&&!rateValid()){emit("wake_rejected rate_unverified");invalidateQueue("rate_unverified");break;}
                // Reject a candidate whose frame became stale while inference was running.
                if(finished-frameEnqueued>MAX_WAIT_NS||(frameAnchored&&finished-frameTime>MAX_PCM_AGE_NS)){discard(b);break;}
                if(hit){
                    if(audio.isMicrophoneMute()){muted=true;invalidateQueue("mute");return false;}
                    String actualPolicy=WakeWordListener.clientSilenced(recorder);
                    if((conversation==null?"true".equals(actualPolicy):!"false".equals(actualPolicy))||
                        !WakeWordListener.routed(recorder).equals(lastRoute)){invalidateQueue("hit_policy");break;}
                    if(!active()||!queue.current(b.epoch))break;
                    long accepted=System.nanoTime();
                    if(accepted-frameEnqueued>MAX_WAIT_NS||(frameAnchored&&accepted-frameTime>MAX_PCM_AGE_NS)){discard(b);break;}
                    emit("wake_hit epoch="+b.epoch+" score="+score+" pcm_age_ms="+Math.max(0,(accepted-frameTime)/1_000_000L)+
                        " timestamp="+(frameAnchored?"hardware":"estimated")+" wait_ms="+(accepted-frameEnqueued)/1_000_000L);
                }
                if(monitor!=null)monitor.frame(frame,score,ignore,silenced);
                if(trial!=null){
                    if(trial.advance(SystemClock.elapsedRealtime()))return false;
                    trial.frame(frame,score,hit,silenced,channels==2?3:1);
                }else if(hit){
                    if(conversation==null)return active();
                    readyEpoch=-1;
                    if(active()&&queue.current(b.epoch)&&conversation.begin(b.epoch,System.nanoTime(),"wake")){
                        conversationWasActive=true;
                        if(!queue.current(b.epoch)||!active())invalidateConversation("activation_epoch");
                    }
                }
            }
            if(detailed)metrics.cpu(Debug.threadCpuTimeNanos()-cpu);
        }
        if(failure!=null)throw new IllegalStateException(failure);
        return false;
    }
}
