#!/usr/bin/env python3
"""Smoke test of librigtest.so — the Scriptura native-dsp core."""
import ctypes as ct, math, struct, sys

lib = ct.CDLL("/tmp/librigtest.so")
lib.rig_create.restype = ct.c_void_p
lib.rig_create.argtypes = [ct.c_double, ct.c_int]
lib.rig_process.argtypes = [ct.c_void_p, ct.POINTER(ct.c_float), ct.c_int]
lib.rig_assign_slot.argtypes = [ct.c_void_p] + [ct.c_int]*3
lib.rig_set_param.argtypes = [ct.c_void_p, ct.c_int, ct.c_int, ct.c_int, ct.c_float]
lib.rig_load_nam_model.argtypes = [ct.c_void_p, ct.c_char_p, ct.c_int, ct.c_int]
lib.rig_looper_allocate.argtypes = [ct.c_void_p, ct.c_double]
lib.rig_looper_transport.argtypes = [ct.c_void_p, ct.c_int]
lib.rig_looper_head_seconds.restype = ct.c_double
lib.rig_looper_head_seconds.argtypes = [ct.c_void_p]
lib.rig_looper_export.argtypes = [ct.c_void_p, ct.c_char_p, ct.c_int, ct.c_int]
lib.rig_export_poll.argtypes = [ct.c_void_p, ct.c_int]
lib.rig_peak_dbfs.restype = ct.c_float
lib.rig_peak_dbfs.argtypes = [ct.c_void_p, ct.c_int]

SR = 48000
h = lib.rig_create(SR, 512)
assert h, "engine create failed"

# route: L1 gate->808->amp(plexi)->cab, L2 delay, L3 hall
rig = [
 (0,0,1),(0,1,7),(0,2,11),(0,3,23),   # gate, ts808, plexi, 4x12 (module ids from RigModules.h)
 (1,0,29),                             # bbd echo
 (2,0,34),                             # spring
]
for lane,slot,mid in rig: lib.rig_assign_slot(h, lane, slot, mid)
lib.rig_set_param(h, 0, 1, 0, 0.6)     # drive
lib.rig_set_param(h, 0, 2, 0, 0.6)     # gain

# 2 seconds of test guitar-ish signal (rich saw + pluck)
n = SR*2
buf = (ct.c_float*(n*2))()
for i in range(n):
    t = i/SR
    s = 0.35*math.sin(2*math.pi*82.4*t) + 0.2*math.sin(2*math.pi*164.8*t) \
        + 0.15*math.sin(2*math.pi*247*t) * max(0, 1-(t % 0.5)*3)
    buf[2*i] = s; buf[2*i+1] = s

# process in 256-frame blocks
FR = 256
import time
t0 = time.time()
off = 0
while off < n*2:
    lib.rig_process(h, ct.cast(ct.byref(buf, off), ct.POINTER(ct.c_float)), FR)
    off += FR*2
dt = time.time() - t0
pl = lib.rig_peak_dbfs(h, 0); pr = lib.rig_peak_dbfs(h, 1)
print(f"PROCESSED 2s in {dt*1000:.1f} ms (RT budget 2000 ms) peaks L={pl:.1f} dB R={pr:.1f} dB")
assert dt < 0.5, "too slow for real-time!"

# looper: allocate 30s, record the processed stream (simulate: re-run through engine while REC)
lib.rig_looper_allocate(h, 30.0)
lib.rig_looper_transport(h, 1)  # REC
off = 0
while off < n*2:
    lib.rig_process(h, ct.cast(ct.byref(buf, off), ct.POINTER(ct.c_float)), FR)
    off += FR*2
lib.rig_looper_transport(h, 0)  # stop
head = lib.rig_looper_head_seconds(h)
print(f"LOOP captured {head:.2f}s head")

# export FLAC 24-bit level 5 (system libFLAC present)
job = lib.rig_looper_export(h, b"/tmp/rigtest_loop.flac", 0, 5)
assert job >= 0, "export job not queued"
import os
for _ in range(300):
    st = lib.rig_export_poll(h, job)
    if st != 0: break
    time.sleep(0.05)
sz = os.path.getsize("/tmp/rigtest_loop.flac")
print(f"FLAC export state={st} size={sz} bytes ({sz/1024:.0f} KB) rate={'FLAC' if open('/tmp/rigtest_loop.flac','rb').read(4)==b'fLaC' else 'WAV-fallback'}")

lib.rig_destroy(h)
print("SMOKE TEST PASS")
