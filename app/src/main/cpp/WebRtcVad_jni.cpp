#include <jni.h>
#include <cstdint>
extern "C" {
#include "fvad.h"
}
extern "C" JNIEXPORT jlong JNICALL
Java_tom_friday_WebRtcVad_nativeCreate(JNIEnv*, jclass, jint mode) {
    Fvad* vad=fvad_new();
    if (!vad) return 0;
    if (fvad_set_sample_rate(vad,16000)!=0 || fvad_set_mode(vad,mode)!=0) {
        fvad_free(vad); return 0;
    }
    return reinterpret_cast<jlong>(vad);
}
extern "C" JNIEXPORT jint JNICALL
Java_tom_friday_WebRtcVad_nativeProcess(JNIEnv* env,jclass,jlong handle,jshortArray frame) {
    if (!handle || !frame || env->GetArrayLength(frame)!=160) return -1;
    jshort pcm[160];
    env->GetShortArrayRegion(frame,0,160,pcm);
    if (env->ExceptionCheck()) return -1;
    static_assert(sizeof(jshort)==sizeof(int16_t),"PCM16");
    return fvad_process(reinterpret_cast<Fvad*>(handle),pcm,160);
}
extern "C" JNIEXPORT void JNICALL
Java_tom_friday_WebRtcVad_nativeDestroy(JNIEnv*,jclass,jlong handle) {
    if (handle) fvad_free(reinterpret_cast<Fvad*>(handle));
}
