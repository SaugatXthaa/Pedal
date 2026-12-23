/* OboeAudioEngine.cpp — Android JNI bridge: Oboe (AAudio) LowLatency +
 * Exclusive duplex streams, and the rig engine pump.
 * The real-time audio callback only calls rig_process() — zero allocation,
 * zero locks, zero JNI upcalls.
 *
 * USB hot-plug is handled Kotlin-side (AudioDeviceCallback in
 * UsbAudioDriver.android.kt) which calls nativeStop/nativeStart on re-route.
 */
#include <jni.h>
#include <oboe/Oboe.h>
#include <android/log.h>
#include <atomic>
#include <cstring>
#include <mutex>
#include <vector>

#include "../include/RigEngineCABI.h"

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "RigDsp", __VA_ARGS__)

namespace {

/* mono-to-stereo adapter: captures input block, duplicates to stereo,
 * pushes through the engine, keeps output ring for the output callback. */
struct RigAudio : public oboe::AudioStreamCallback {
    void* engine = nullptr;
    std::atomic<bool> running{ false };
    std::vector<float> lastInput;     /* scratch reused across callbacks */
    int lastInputFrames = 0;

    oboe::DataCallbackResult
    onAudioReady(oboe::AudioStream* stream, void* audioData, int32_t numFrames) override {
        auto* out = static_cast<float*>(audioData);
        if (!engine || !running.load(std::memory_order_relaxed)) {
            std::memset(out, 0, sizeof(float) * 2 * numFrames);
            return oboe::DataCallbackResult::Continue;
        }
        if (stream->getDirection() == oboe::Direction::Input) {
            /* input callback (mono): stash interleaved stereo copy */
            const auto* in = static_cast<const float*>(audioData);
            lastInputFrames = numFrames;
            lastInput.resize((size_t)numFrames * 2);
            for (int i = 0; i < numFrames; ++i) {
                lastInput[2 * i] = in[i];
                lastInput[2 * i + 1] = in[i];
            }
            return oboe::DataCallbackResult::Continue;
        }
        /* output callback: process the freshest input block, else silence */
        if (lastInputFrames == numFrames && !lastInput.empty()) {
            std::memcpy(out, lastInput.data(), sizeof(float) * 2 * numFrames);
            lastInputFrames = 0;
        } else {
            std::memset(out, 0, sizeof(float) * 2 * numFrames);
        }
        rig_process(engine, out, numFrames);
        return oboe::DataCallbackResult::Continue;
    }
    void onErrorAfterClose(oboe::AudioStream*, oboe::Result error) override {
        LOGI("oboe stream error: %s", oboe::convertToText(error));
    }
};

RigAudio g_cb;
std::shared_ptr<oboe::AudioStream> g_in, g_out;
std::mutex g_openMtx;

oboe::Result openDuplex(int sampleRate, int framesPerBurst) {
    std::lock_guard<std::mutex> lk(g_openMtx);
    if (!g_cb.engine) return oboe::Result::ErrorClosed;

    oboe::AudioStreamBuilder inB;
    inB.setDirection(oboe::Direction::Input)
       ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
       ->setSharingMode(oboe::SharingMode::Exclusive)
       ->setFormat(oboe::AudioFormat::Float)
       ->setChannelCount(oboe::ChannelCount::Mono)
       ->setSampleRate(sampleRate)
       ->setFramesPerCallback(framesPerBurst)
       ->setInputPreset(oboe::InputPreset::Unprocessed)  /* raw instrument path */
       ->setDataCallback(&g_cb);

    oboe::AudioStreamBuilder outB;
    outB.setDirection(oboe::Direction::Output)
        ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
        ->setSharingMode(oboe::SharingMode::Exclusive)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(oboe::ChannelCount::Stereo)
        ->setSampleRate(sampleRate)
        ->setFramesPerCallback(framesPerBurst)
        ->setUsage(oboe::Usage::Media)
        ->setDataCallback(&g_cb);

    auto rIn = inB.openStream(g_in);
    auto rOut = outB.openStream(g_out);
    if (rIn == oboe::Result::OK) g_in->requestStart();
    if (rOut == oboe::Result::OK) g_out->requestStart();
    if (rIn != oboe::Result::OK) LOGI("input open: %s (output-only OK)",
                                      oboe::convertToText(rIn));
    return rOut;
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeCreate(JNIEnv*, jobject, jdouble sr, jint maxFrames) {
    return (jlong)rig_create(sr, maxFrames);
}

JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeDestroy(JNIEnv*, jobject, jlong h) {
    rig_destroy((void*)h);
}

JNIEXPORT jboolean JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeStart(JNIEnv*, jobject, jlong h, jint sr, jint burst) {
    g_cb.engine = (void*)h;
    g_cb.running.store(true);
    return openDuplex(sr > 0 ? sr : 48000, burst > 0 ? burst : 128) == oboe::Result::OK;
}

JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeStop(JNIEnv*, jobject, jlong) {
    g_cb.running.store(false);
    if (g_in)  { g_in->stop();  g_in.reset();  }
    if (g_out) { g_out->stop(); g_out.reset(); }
}

JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeMidiBytes(JNIEnv* env, jobject, jlong h, jbyteArray data, jint len) {
    if (!h || len <= 0 || len > 256) return;
    jbyte tmp[256];
    env->GetByteArrayRegion(data, 0, len, tmp);
    rig_midi_in((void*)h, reinterpret_cast<const uint8_t*>(tmp), len);
}

JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeSetRouting(JNIEnv*, jobject, jlong h, jint mode, jfloat b12, jfloat b34) {
    rig_set_routing((void*)h, (RigRoutingMode)mode, b12, b34);
}

JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeSetInstrument(JNIEnv*, jobject, jlong h, jint inst) {
    rig_set_instrument((void*)h, (RigInstrument)inst);
}

JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeAssignSlot(JNIEnv*, jobject, jlong h, jint lane, jint slot, jint mod) {
    rig_assign_slot((void*)h, lane, slot, mod);
}

JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeClearSlot(JNIEnv*, jobject, jlong h, jint lane, jint slot) {
    rig_clear_slot((void*)h, lane, slot);
}

JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeSetParam(JNIEnv*, jobject, jlong h, jint lane, jint slot, jint pI, jfloat v) {
    rig_set_param((void*)h, lane, slot, pI, v);
}

JNIEXPORT jfloat JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeGetParam(JNIEnv*, jobject, jlong h, jint lane, jint slot, jint pI) {
    return rig_get_param((void*)h, lane, slot, pI);
}

JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeSetBypass(JNIEnv*, jobject, jlong h, jint lane, jint slot, jboolean b) {

JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeSetPhase(JNIEnv*, jobject, jlong h, jint lane, jint slot, jint ph) {
    rig_set_phase(reinterpret_cast<RigHandle>(h), lane, slot, ph);
}
    rig_set_bypass((void*)h, lane, slot, b ? 1 : 0);
}

JNIEXPORT jboolean JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeLoadNam(JNIEnv* env, jobject, jlong h, jstring path, jint lane, jint slot) {
    const char* p = env->GetStringUTFChars(path, nullptr);
    const int rc = rig_load_nam_model((void*)h, p, lane, slot);
    env->ReleaseStringUTFChars(path, p);
    return rc == 0;
}

JNIEXPORT jboolean JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeLoadIr(JNIEnv* env, jobject, jlong h, jstring path, jint lane, jint slot, jfloat lo, jfloat hi) {
    const char* p = env->GetStringUTFChars(path, nullptr);
    const int rc = rig_load_ir((void*)h, p, lane, slot, lo, hi);
    env->ReleaseStringUTFChars(path, p);
    return rc == 0;
}

JNIEXPORT jfloat JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativePeak(JNIEnv*, jobject, jlong h, jint ch) {
    return rig_peak_dbfs((void*)h, ch);
}

JNIEXPORT jfloat JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativePitch(JNIEnv*, jobject, jlong h) {
    return rig_detected_pitch_hz((void*)h);
}

JNIEXPORT jint JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeLooperAllocate(JNIEnv*, jobject, jlong h, jdouble sec) {
    return rig_looper_allocate((void*)h, sec);
}

JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeLooperTransport(JNIEnv*, jobject, jlong h, jint t) {
    rig_looper_transport((void*)h, (RigTransportState)t);
}

JNIEXPORT jdouble JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeLooperHead(JNIEnv*, jobject, jlong h) {
    return rig_looper_head_seconds((void*)h);
}

JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeLooperClear(JNIEnv*, jobject, jlong h) {
    rig_looper_clear((void*)h);
}

JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeLooperSetLevel(JNIEnv*, jobject, jlong h, jfloat v) {
    rig_looper_set_level((void*)h, v);
}

JNIEXPORT jint JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeLooperExport(JNIEnv* env, jobject, jlong h, jstring path, jint fmt, jint level) {
    const char* p = env->GetStringUTFChars(path, nullptr);
    const int job = rig_looper_export((void*)h, p, (RigLoopFormat)fmt, level);
    env->ReleaseStringUTFChars(path, p);
    return job;
}

JNIEXPORT jint JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeExportPoll(JNIEnv*, jobject, jlong h, jint job) {
    return rig_export_poll((void*)h, job);
}

JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeSetMaster(JNIEnv*, jobject, jlong h, jfloat v) { rig_set_master_volume((void*)h, v); }
JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeSetWidth(JNIEnv*, jobject, jlong h, jfloat pct) { rig_set_stereo_width((void*)h, pct); }
JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeSetAir(JNIEnv*, jobject, jlong h, jfloat pct) { rig_set_room_air((void*)h, pct); }
JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeSetLoopLevel(JNIEnv*, jobject, jlong h, jfloat v) { rig_set_loop_level((void*)h, v); }

JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeSetCrossover(JNIEnv*, jobject, jlong h, jfloat hz) { rig_set_crossover((void*)h, hz); }

JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeSetDrum(JNIEnv*, jobject, jlong h, jint style, jfloat bpm, jfloat level) { rig_set_drum((void*)h, style, bpm, level); }

JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeSetOutputEq(JNIEnv* env, jobject, jlong h, jfloatArray gains10) {
    jfloat g[10];
    if (gains10 != nullptr) { env->GetFloatArrayRegion(gains10, 0, 10, g); rig_set_output_eq((void*)h, g); }
}

JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeSetExpMap(JNIEnv*, jobject, jlong h, jint pedal, jint cc,
        jint lane, jint slot, jint paramIdx, jfloat lo, jfloat hi) {
    rig_set_exp_map((void*)h, pedal, cc, lane, slot, paramIdx, lo, hi);
}

JNIEXPORT void JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeLooperSetPlayback(JNIEnv*, jobject, jlong h, jint rev, jint half) { rig_looper_set_playback((void*)h, rev, half); }

JNIEXPORT jboolean JNICALL
Java_com_scriptura_metropulse_rig_RigEngineJni_nativeLooperUndo(JNIEnv*, jobject, jlong h, jint redo) { return rig_looper_undo((void*)h, redo) != 0; }

} /* extern "C" */
