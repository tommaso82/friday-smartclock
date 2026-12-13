/* Host-only smoke test of the exact portable VAD revision built by CMake. */
#include <assert.h>
#include <stdint.h>
#include "fvad.h"
int main(void) {
    Fvad* v=fvad_new();
    assert(v);
    assert(fvad_set_sample_rate(v,16000)==0);
    assert(fvad_set_mode(v,2)==0);
    int16_t pcm[160]={0};
    for(int i=0;i<600;i++) assert(fvad_process(v,pcm,160)==0);
    assert(fvad_process(v,pcm,159)==-1);
    fvad_free(v);
    return 0;
}
