package tom.friday;

import java.util.Arrays;

/**
 * Session-scoped, bounded PCM fan-out. The wake worker is the producer and
 * the Live transport has its own cursor. Idle PCM is never retained here.
 * Each slot owns its samples; neither inference nor network holds this lock.
 * A full or stale queue aborts the session instead of replaying/truncating it.
 */
final class FrameBus {
    static final int SAMPLES=160, CAPACITY=400;
    // Match the bounded startup preamble capacity; do not replay older PCM.
    static final long MAX_AGE_NS=4_000_000_000L;
    static final class Frame {
        final short[] pcm=new short[SAMPLES];
        long sequence, epoch, captureNs, enqueuedNs;
        boolean anchored;
    }
    private final Frame[] slots;
    private int head,size,highWater;
    private long generation,epoch,sequence,watermark;
    private boolean open,collecting;
    private String reason="closed";

    FrameBus(){this(CAPACITY);}
    FrameBus(int capacity){
        if(capacity<=0)throw new IllegalArgumentException("capacity");
        slots=new Frame[capacity];
        for(int i=0;i<capacity;i++)slots[i]=new Frame();
    }
    synchronized long open(long captureEpoch,long notBeforeNs){
        if(open)throw new IllegalStateException("PCM session already open");
        clear();generation++;epoch=captureEpoch;watermark=notBeforeNs;
        open=collecting=true;reason="none";highWater=0;
        return generation;
    }
    synchronized boolean valid(long token){return open&&generation==token;}
    synchronized String reason(){return reason;}
    synchronized int size(){return size;}
    synchronized int highWater(){return highWater;}
    synchronized void pause(long token){
        if(valid(token))collecting=false;
    }
    // Preserve approved pre-cue frames, but exclude the cue and its acoustic tail.
    synchronized void resume(long token,long notBeforeNs){
        if(valid(token)){watermark=Math.max(watermark,notBeforeNs);collecting=true;}
    }
    // Start clean after the initial cue/echo guard, unlike resume which preserves prehistory.
    synchronized void resetTurn(long token,long notBeforeNs){
        if(valid(token)){
            clear();watermark=Math.max(watermark,notBeforeNs);collecting=true;notifyAll();
        }
    }
    synchronized boolean endTurn(long token){
        if(!valid(token))return false;
        collecting=false;clear();notifyAll();return true;
    }
    synchronized boolean collecting(){return collecting;}
    synchronized boolean invalidateSoft(String why){
        boolean wasCollecting=collecting;
        invalidate(why);
        return wasCollecting;
    }
    synchronized void close(long token){
        if(valid(token))invalidate("closed");
    }
    synchronized void invalidate(String why){
        if(!open)return;
        collecting=open=false;reason=why;clear();notifyAll();
    }
    private void clear(){
        for(int i=0;i<size;i++)Arrays.fill(slots[(head+i)%slots.length].pcm,(short)0);
        head=size=0;
    }
    synchronized boolean offer(short[] pcm,long captureEpoch,long captureNs,long enqueueNs,boolean anchored){
        if(pcm.length!=SAMPLES)throw new IllegalArgumentException("PCM frame");
        if(!open)return false;
        if(captureEpoch!=epoch){invalidate("capture_epoch");return false;}
        if(!collecting||captureNs<watermark)return false;
        if(size==slots.length){invalidate("live_overflow");return false;}
        Frame f=slots[(head+size)%slots.length];
        System.arraycopy(pcm,0,f.pcm,0,SAMPLES);
        f.epoch=epoch;f.sequence=++sequence;f.captureNs=captureNs;
        f.enqueuedNs=enqueueNs;f.anchored=anchored;
        size++;highWater=Math.max(highWater,size);notifyAll();
        return true;
    }
    synchronized boolean poll(long token,Frame out,long timeoutMs) throws InterruptedException{
        if(valid(token)&&size==0&&timeoutMs>0)wait(timeoutMs);
        if(!valid(token)||size==0)return false;
        Frame f=slots[head];
        if(System.nanoTime()-f.enqueuedNs>MAX_AGE_NS){invalidate("live_stale");return false;}
        System.arraycopy(f.pcm,0,out.pcm,0,SAMPLES);
        out.epoch=f.epoch;out.sequence=f.sequence;out.captureNs=f.captureNs;
        out.enqueuedNs=f.enqueuedNs;out.anchored=f.anchored;
        Arrays.fill(f.pcm,(short)0);head=(head+1)%slots.length;size--;
        return true;
    }
}
