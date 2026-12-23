/* ══════════════════════════════════════════════════════════════════════
   RigEngineCABI.h — stable extern "C" ABI over the real-time DSP core.

   THREADING CONTRACT (hard rules, enforced by design):
     • rig_process() / rig_midi_in() run on the REAL-TIME audio callback
       thread. They never allocate, never lock, never touch the disk and
       never call back into Kotlin / ObjC.
     • All parameter writes go through rig_set_param() using relaxed-order
       atomics; all model/IR/pedal swaps go through rig_load_asset() which
       swaps an atomic shared_ptr outside the callback.
     • One stereo interleaved block per call, 16..1024 frames.
   ══════════════════════════════════════════════════════════════════════ */
#ifndef RIG_ENGINE_C_ABI_H
#define RIG_ENGINE_C_ABI_H

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

#define RIG_LANES 4
#define RIG_SLOTS_PER_LANE 8
#define RIG_MAX_BLOCKS (RIG_LANES * RIG_SLOTS_PER_LANE)
#define RIG_MAX_PARAMS 12

typedef enum RigInstrument {
    RIG_INST_GUITAR = 0,
    RIG_INST_BASS   = 1,
    RIG_INST_UKULELE = 2,
    RIG_INST_PIANO_KEYS = 3
} RigInstrument;

typedef enum RigRoutingMode {
    RIG_ROUTING_SERIAL = 0,     /* L1 -> L2 -> L3 -> L4 */
    RIG_ROUTING_PARALLEL = 1,   /* (L1||L2) -> (L3||L4), balance per pair */
    RIG_ROUTING_CROSSOVER = 2,  /* (L1+L2)=low band, (L3+L4)=high band */
    RIG_ROUTING_WETDRY = 3      /* L1 dry · L2 wet-L · L3 wet-R · L4 aux */
} RigRoutingMode;

typedef enum RigLoopFormat {
    RIG_LOOP_FLAC24 = 0,        /* libFLAC level 0..8, default 5 */
    RIG_LOOP_FLAC16 = 1,
    RIG_LOOP_WAV24   = 2        /* 24-bit PCM WAV */
} RigLoopFormat;

typedef enum RigTransportState {
    RIG_TRANSPORT_STOPPED = 0,
    RIG_TRANSPORT_REC = 1,
    RIG_TRANSPORT_PLAY = 2,
    RIG_TRANSPORT_OVERDUB = 3
} RigTransportState;

/* slot descriptor — mirrors the Kotlin RigSlot model 1:1 */
typedef struct RigSlotC {
    int32_t lane;               /* 0..3  */
    int32_t index;              /* 0..7  */
    int32_t module_id;          /* engine module table id (see RigModules.h) */
    int32_t bypassed;
    float   params[RIG_MAX_PARAMS]; /* engine-native parameter values */
} RigSlotC;

typedef void* RigHandle;

/* ── lifecycle ─────────────────────────────────────────────────────── */
RigHandle rig_create(double sample_rate, int max_frames);
void      rig_destroy(RigHandle h);

/* ── real-time paths (audio thread — RT-safe, zero allocation) ─────── */
/* in/out: interleaved stereo float32, may be in-place. Returns frames. */
int       rig_process(RigHandle h, float* interleaved_stereo, int frames);
/* raw USB/BT MIDI bytes (parsed into a lock-free spsc fifo) */
void      rig_midi_in(RigHandle h, const uint8_t* bytes, int len);

/* ── parameters (relaxed atomics — safe from any thread) ───────────── */
void      rig_set_param(RigHandle h, int lane, int slot, int param_index, float value);
void      rig_set_phase(RigHandle h, int lane, int slot, int ph);   /* PHASE Ø polarity slot */
float     rig_get_param(RigHandle h, int lane, int slot, int param_index);
void      rig_set_bypass(RigHandle h, int lane, int slot, int bypassed);
void      rig_set_instrument(RigHandle h, RigInstrument inst);
void      rig_set_routing(RigHandle h, RigRoutingMode mode, float lane12_balance, float lane34_balance);
void      rig_assign_slot(RigHandle h, int lane, int slot, int module_id); /* atomic slot swap */
void      rig_clear_slot(RigHandle h, int lane, int slot);

/* ── assets: .nam / .wav IR — atomic shared_ptr hot swap ───────────── */
/* Parsing happens OFF the audio thread. Returns 0 on success.          */
int       rig_load_nam_model(RigHandle h, const char* path, int lane, int slot);
int       rig_load_ir(RigHandle h, const char* wav_path, int lane, int slot,
                      float low_cut_hz, float high_cut_hz);

/* ── metering / tuning (lock-free snapshots for the UI) ────────────── */
float     rig_peak_dbfs(RigHandle h, int channel); /* 0=L 1=R */
float     rig_detected_pitch_hz(RigHandle h);

/* ── looper / recorder ─────────────────────────────────────────────── */
int       rig_looper_allocate(RigHandle h, double seconds);
void      rig_looper_transport(RigHandle h, RigTransportState action);
double    rig_looper_head_seconds(RigHandle h);
void      rig_looper_set_level(RigHandle h, float level);
void      rig_looper_clear(RigHandle h);
/* Encodes to out_path on a background encoder thread (libFLAC / WAV).
   Returns job id >= 0, or -1 when nothing has been recorded.           */
int       rig_looper_export(RigHandle h, const char* out_path, RigLoopFormat fmt, int flac_level);
int       rig_export_poll(RigHandle h, int job_id); /* 0 busy · 1 done · -1 error */

/* ── master section ────────────────────────────────────────────────── */
void      rig_set_master_volume(RigHandle h, float v);
void      rig_set_stereo_width(RigHandle h, float pct /* 0..180 */);
void      rig_set_room_air(RigHandle h, float pct /* 0..100 */);
void      rig_set_loop_level(RigHandle h, float v);

/* ── workstation: crossover split, drum machine, output EQ, EXP map ── */
void      rig_set_crossover(RigHandle h, float hz /* 80..500 */);
/* style -1 = drum machine OFF; bpm 40..240; level 0..1 */
void      rig_set_drum(RigHandle h, int style, float bpm, float level);
/* 10-band master output EQ: gains in dB at 31/62/125/250/500/1k/2k/4k/8k/16k */
void      rig_set_output_eq(RigHandle h, const float* gains10);
/* EXP1/2 pedal matrix: binds a MIDI CC to a slot parameter range */
void      rig_set_exp_map(RigHandle h, int pedal /*0=EXP1 1=EXP2*/, int cc,
                           int lane, int slot, int param_index, float lo, float hi);

/* ── looper playback extras ────────────────────────────────────────── */
void      rig_looper_set_playback(RigHandle h, int reverse, int half_speed);
/* undo/redo the last punch segment (call OFF the audio thread) */
int       rig_looper_undo(RigHandle h, int redo);

#ifdef __cplusplus
} /* extern "C" */
#endif
#endif /* RIG_ENGINE_C_ABI_H */
