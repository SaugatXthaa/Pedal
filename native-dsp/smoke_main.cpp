/* smoke_main.cpp — desktop sanity harness (mirrors native-dsp/smoke_test.py). */
#include "../include/RigEngineCABI.h"
#include <cmath>
#include <cstdio>
#include <cstdlib>

int main() {
    const double SR = 48000;
    void* h = rig_create(SR, 256);
    if (!h) { std::printf("create failed\n"); return 1; }
    rig_assign_slot(h, 0, 0, 1);   /* gate */
    rig_assign_slot(h, 0, 1, 7);   /* ts808 */
    rig_assign_slot(h, 0, 2, 11);  /* plexi */
    rig_assign_slot(h, 0, 3, 23);  /* 4x12 */
    rig_set_param(h, 0, 1, 0, 0.6f);
    rig_set_param(h, 0, 2, 0, 0.6f);
    rig_looper_allocate(h, 30.0);
    rig_looper_transport(h, RIG_TRANSPORT_REC);

    const int N = SR * 2;
    float* buf = (float*)std::malloc(sizeof(float) * N * 2);
    for (int i = 0; i < N; ++i) {
        const double t = i / SR;
        const double s = 0.35 * std::sin(2 * M_PI * 82.4 * t)
                       + 0.20 * std::sin(2 * M_PI * 164.8 * t)
                       + 0.15 * std::sin(2 * M_PI * 247.0 * t) * std::max(0.0, 1 - std::fmod(t, 0.5) * 3);
        buf[2 * i] = (float)s; buf[2 * i + 1] = (float)s;
    }
    for (int off = 0; off < N; off += 256) rig_process(h, buf + 2 * off, 256);
    std::printf("peaks L=%.1f dB R=%.1f dB\n", rig_peak_dbfs(h, 0), rig_peak_dbfs(h, 1));

    const int job = rig_looper_export(h, "/tmp/rigsmoke.flac", RIG_LOOP_FLAC24, 5);
    if (job >= 0) { int st = 0; while ((st = rig_export_poll(h, job)) == 0) {} std::printf("flac poll=%d\n", st); }
    std::free(buf);
    rig_destroy(h);
    std::printf("SMOKE OK\n");
    return 0;
}
