package tom.friday;

/** Worker-owned standalone WebRTC VAD. Reset by creating one instance per turn. */
final class WebRtcVad implements AutoCloseable {
    static { System.loadLibrary("microwakeword"); }
    private long handle;
    WebRtcVad(int mode){
        handle=nativeCreate(mode);
        if(handle==0)throw new IllegalStateException("VAD initialization failed");
    }
    boolean speech(short[] frame){
        if(handle==0||frame.length!=160)throw new IllegalStateException("VAD frame");
        int result=nativeProcess(handle,frame);
        if(result<0)throw new IllegalStateException("VAD process failed");
        return result==1;
    }
    @Override public void close(){if(handle!=0){nativeDestroy(handle);handle=0;}}
    private static native long nativeCreate(int mode);
    private static native int nativeProcess(long handle,short[] frame);
    private static native void nativeDestroy(long handle);
}
