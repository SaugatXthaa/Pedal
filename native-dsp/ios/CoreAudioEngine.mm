// CoreAudioEngine.mm — iOS RemoteIO duplex engine + AVAudioSession config.
// 64-frame callback @48 kHz, Measurement mode for the flattest instrument path.
// USB class-compliant interfaces hot-plug via AVAudioSessionRouteChangeNotification
// (handled Kotlin-side in UsbAudioDriver.ios.kt; engine reopens on demand).
#import <AudioToolbox/AudioToolbox.h>
#import <AVFoundation/AVFoundation.h>
#import <mach/mach_time.h>
#include <atomic>
#include <cstring>
#include <vector>

#include "../include/RigEngineCABI.h"

namespace {
void* g_engine = nullptr;
std::atomic<bool> g_running{ false };
AudioUnit g_rio = nullptr;
std::vector<float> g_inStale;   /* last input block (interleaved stereo) */
int g_inStaleFrames = 0;
double g_sampleRate = 48000.0;

OSStatus renderCallback(void* /*ref*/, AudioUnitRenderActionFlags* flags,
                        const AudioTimeStamp*, UInt32 bus, UInt32 frames,
                        AudioBufferList* ioData) {
    if (!g_engine || !g_running.load() || !ioData || ioData->mNumberBuffers < 2) {
        for (UInt32 b = 0; b < (ioData ? ioData->mNumberBuffers : 0); ++b)
            std::memset(ioData->mBuffers[b].mData, 0, ioData->mBuffers[b].mDataByteSize);
        return noErr;
    }
    /* pull fresh input on bus 1 */
    AudioBufferList inList;
    AudioBuffer inBuf;
    static std::vector<float> inScratch;
    inScratch.resize(frames);
    inBuf.mNumberChannels = 1;
    inBuf.mDataByteSize = (UInt32)(frames * sizeof(float));
    inBuf.mData = inScratch.data();
    inList.mNumberBuffers = 1;
    inList.mBuffers[0] = inBuf;
    AudioUnitRender(g_rio, flags, nullptr, 1, frames, &inList);

    float* outL = (float*)ioData->mBuffers[0].mData;
    float* outR = (float*)ioData->mBuffers[1].mData;
    /* interleave into engine scratch (engine API is interleaved) */
    static std::vector<float> interleaved;
    interleaved.resize((size_t)frames * 2);
    for (UInt32 i = 0; i < frames; ++i) {
        interleaved[2 * i]     = inScratch[i];      /* mono input duplicated */
        interleaved[2 * i + 1] = inScratch[i];
    }
    rig_process(g_engine, interleaved.data(), (int)frames);
    for (UInt32 i = 0; i < frames; ++i) {
        outL[i] = interleaved[2 * i];
        outR[i] = interleaved[2 * i + 1];
    }
    (void)bus; (void)g_inStaleFrames;
    return noErr;
}
} // namespace

extern "C" {

void* rig_ios_create(double sampleRate, int maxFrames) {
    g_sampleRate = sampleRate;
    return rig_create(sampleRate, maxFrames);
}

void rig_ios_destroy(void* h) { rig_destroy(h); }

bool rig_ios_start(void* h, double sampleRate) {
    g_engine = h;
    AVAudioSession* session = [AVAudioSession sharedInstance];
    [session setCategory:AVAudioSessionCategoryPlayAndRecord
             mode:AVAudioSessionModeMeasurement        /* flattest instrument path */
          options:AVAudioSessionCategoryOptionAllowBluetooth |
                  AVAudioSessionCategoryOptionDefaultToSpeaker
                    error:nil];
    [session setPreferredSampleRate:sampleRate error:nil];
    [session setPreferredIOBufferDuration:64.0 / sampleRate error:nil];  /* 64 frames */
    [session setActive:YES error:nil];
    g_sampleRate = session.sampleRate;

    AudioComponentDescription cd{};
    cd.componentType = kAudioUnitType_Output;
    cd.componentSubType = kAudioUnitSubType_RemoteIO;
    cd.componentManufacturer = kAudioUnitManufacturer_Apple;
    AudioComponent comp = AudioComponentFindNext(nullptr, &cd);
    if (!comp) return false;
    if (AudioComponentInstanceNew(comp, &g_rio) != noErr) return false;

    UInt32 enable = 1;
    AudioUnitSetProperty(g_rio, kAudioOutputUnitProperty_EnableIO,
                         kAudioUnitScope_Input, 1, &enable, sizeof(enable));
    AudioUnitSetProperty(g_rio, kAudioOutputUnitProperty_EnableIO,
                         kAudioUnitScope_Output, 0, &enable, sizeof(enable));

    AURenderCallbackStruct cb{};
    cb.inputProc = renderCallback;
    cb.inputProcRefCon = nullptr;
    /* output pull: render callback on bus 0 pulls the mic itself via
     * AudioUnitRender(bus 1) inside it — the canonical RemoteIO duplex
     * pattern. (kAudioUnitProperty_SetInputCallback is a long-removed
     * property; modern SDKs fail to compile against it, and the canonical
     * duplex pattern never needed it.) */
    AudioUnitSetProperty(g_rio, kAudioUnitProperty_SetRenderCallback,
                         kAudioUnitScope_Input, 0, &cb, sizeof(cb));

    AudioStreamBasicDescription asbd{};
    asbd.mSampleRate = (Float64)g_sampleRate;
    asbd.mFormatID = kAudioFormatLinearPCM;
    asbd.mFormatFlags = kAudioFormatFlagIsFloat | kAudioFormatFlagIsPacked;
    asbd.mFramesPerPacket = 1;
    asbd.mChannelsPerFrame = 1;
    asbd.mBytesPerFrame = sizeof(float);
    asbd.mBitsPerChannel = 32;
    asbd.mBytesPerPacket = sizeof(float);
    AudioUnitSetProperty(g_rio, kAudioUnitProperty_StreamFormat,
                         kAudioUnitScope_Input, 0, &asbd, sizeof(asbd));
    AudioUnitSetProperty(g_rio, kAudioUnitProperty_StreamFormat,
                         kAudioUnitScope_Output, 1, &asbd, sizeof(asbd));

    g_running.store(true);
    if (AudioUnitInitialize(g_rio) != noErr) { g_running.store(false); return false; }
    if (AudioOutputUnitStart(g_rio) != noErr) { g_running.store(false); return false; }
    return true;
}

void rig_ios_stop(void*) {
    g_running.store(false);
    if (g_rio) { AudioOutputUnitStop(g_rio); AudioUnitUninitialize(g_rio); AudioComponentInstanceDispose(g_rio); g_rio = nullptr; }
}

} /* extern "C" */
