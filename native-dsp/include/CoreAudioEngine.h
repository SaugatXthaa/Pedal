/* CoreAudioEngine.h — extern "C" iOS facade (referenced by cinterop .def). */
#ifndef RIG_COREAUDIO_ENGINE_H
#define RIG_COREAUDIO_ENGINE_H
#include "RigEngineCABI.h"
#include <stdbool.h>  /* C-mode bool (C++ builds get it from the language) */

#ifdef __cplusplus
extern "C" {
#endif

void* rig_ios_create(double sampleRate, int maxFrames);
void  rig_ios_destroy(void* h);
bool  rig_ios_start(void* h, double sampleRate);
void  rig_ios_stop(void* h);

#ifdef __cplusplus
}
#endif
#endif /* RIG_COREAUDIO_ENGINE_H */
