package tom.friday;

/** Bounded PCM queue. Reader, inference and policy worker share only short
 * critical sections. Any discontinuity invalidates the entire previous epoch. */
final class WakeBlockQueue {
    static final class Block {
        final short[] pcm;
        int samples;
        long firstFrame, firstNs, enqueuedNs, epoch;
        boolean anchored;
        Block(int samples){pcm=new short[samples];}
    }
    private final Block[] slots;
    private int head,size,highWater;
    private long epoch,droppedBlocks,droppedSamples,discontinuities,overflows,staleBlocks;
    private boolean closed,blocked;
    WakeBlockQueue(int capacity,int samples){
        if(capacity<=0||samples<=0)throw new IllegalArgumentException();
        slots=new Block[capacity];for(int i=0;i<capacity;i++)slots[i]=new Block(samples);
    }
    synchronized long epoch(){return epoch;}
    synchronized boolean current(long value){return !closed&&!blocked&&epoch==value;}
    synchronized long droppedBlocks(){return droppedBlocks;}
    synchronized long droppedSamples(){return droppedSamples;}
    synchronized long discontinuities(){return discontinuities;}
    synchronized long overflows(){return overflows;}
    synchronized long staleBlocks(){return staleBlocks;}
    synchronized int highWater(){return highWater;}
    synchronized int size(){return size;}
    private void countDrop(int samples){droppedBlocks++;droppedSamples+=samples;}
    private void clear(){
        for(int i=0;i<size;i++)countDrop(slots[(head+i)%slots.length].samples);
        head=size=0;
    }
    private void gap(){clear();epoch++;discontinuities++;notifyAll();}
    synchronized void invalidate(){if(!closed)gap();}
    synchronized void policy(boolean blocked,boolean changed){
        if(closed)return;
        if(changed||this.blocked!=blocked){this.blocked=blocked;gap();}
    }
    synchronized boolean offer(short[] data,int n,long firstFrame,long firstNs,boolean anchored,long enqueue,long expectedEpoch){
        if(n<=0||n>data.length||n>slots[0].pcm.length)throw new IllegalArgumentException("Invalid block size");
        if(closed||blocked||expectedEpoch!=epoch){countDrop(n);return false;}
        if(size==slots.length){overflows++;gap();}
        Block b=slots[(head+size)%slots.length];
        System.arraycopy(data,0,b.pcm,0,n);
        b.samples=n;b.firstFrame=firstFrame;b.firstNs=firstNs;b.anchored=anchored;b.enqueuedNs=enqueue;b.epoch=epoch;
        size++;highWater=Math.max(highWater,size);notifyAll();return true;
    }
    synchronized boolean poll(Block out,long timeoutMs) throws InterruptedException {
        if(size==0&&!closed)wait(timeoutMs);
        if(size==0||closed)return false;
        Block b=slots[head];System.arraycopy(b.pcm,0,out.pcm,0,b.samples);
        out.samples=b.samples;out.firstFrame=b.firstFrame;out.firstNs=b.firstNs;out.anchored=b.anchored;
        out.enqueuedNs=b.enqueuedNs;out.epoch=b.epoch;
        head=(head+1)%slots.length;size--;return true;
    }
    synchronized void discard(Block b){staleBlocks++;countDrop(b.samples);if(!closed&&b.epoch==epoch)gap();}
    synchronized void close(){if(!closed){closed=true;clear();epoch++;notifyAll();}}
}
