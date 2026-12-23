# Scriptura Stage — Full Rig (offline multi-instrument FX / amp / NAM / looper)

100% offline addition to MetroPulse: 4-lane frosted-glass rig UI (Compose Multiplatform),
shared C++17 real-time DSP core, USB/BT MIDI, 10-minute looper, FLAC 24-bit recorder.
No network, no keys, no new runtime dependencies — same Kotlin/CMP architecture.

## Layout
```
native-dsp/                      C++17 RT core (built by CMake / NDK / Xcode)
  include/RigEngineCABI.h        stable extern "C" ABI (threading contract documented)
  include/{RigModules,DSPUtils,Effects,NamModel,IRLoader}.h
  src/RigEngine.cpp              4-lane router · soundstage · limiter · looper · C ABI
  src/Effects.cpp                gate/LA-2A/808/Klon/RAT/Fuzz/Darkglass/Metal/amps/EQ7/mod/delay/pitch/reverbs
  src/NamModel.cpp               .nam WaveNet/LSTM/Linear loader + inference (nlohmann JSON vendored)
  src/IRLoader.cpp               24-bit WAV IR parse + partitioned-FFT convolution (256-tap blocks)
  android/OboeAudioEngine.cpp    Oboe AAudio duplex, Exclusive + LowLatency + Unprocessed, JNI
  ios/CoreAudioEngine.mm         RemoteIO duplex, Measurement mode, 64 frames
  ios/RigEngineCABI.def          cinterop definition
  smoke_test.py / smoke_main.cpp verified: 2 s stereo rig chain processed in ~12 ms (165× RT headroom)
composeApp/
  src/commonMain/kotlin/com/scriptura/metropulse/rig/
    RigModels.kt        catalog + serialisable preset/rigpack models
    LiveRigManager.kt   single source of truth; every UI edit pushes deltas to native
    MidiMappingEngine.kt  1-key MIDI Learn (CC/note → knob or transport)
    PresetRepository.kt   presets/*.json + .rigpack codec (kotlinx-serialization)
  src/androidMain/.../rig/   JNI bridge, MidiManager driver, AudioDeviceCallback USB driver
  src/iosMain/.../rig/       cinterop bridge, CoreMIDI driver, route-change driver
  src/commonMain/.../ui/rig/ GlassStudioTheme · HardwareRotaryKnob · FourLaneMatrixBoard ·
                             StudioTopConsole · ModuleCatalogSheet · LooperRecorderDock ·
                             FullRigWorkbenchScreen (context drawer hides when nothing selected)
```

## RT safety (enforced by design)
`rig_process()` never allocates, never locks, never touches disk: parameters are
`std::atomic<float>` relaxed writes; .nam/IR swaps are `std::atomic_load/store` on
`shared_ptr`; slot assignment happens off-thread. Debug builds still compile with
`-O3 -ffast-math` (CMakeLists) and auto-vectorise on ARM NEON.

## Vendoring (all optional, offline)
```
native-dsp/third_party/json/single_include/nlohmann/json.hpp   # REQUIRED (already vendored)
native-dsp/third_party/libFLAC                                 # optional; system libFLAC also detected
native-dsp/third_party/Eigen                                   # optional GEMM backend
native-dsp/third_party/fftconvolver, NeuralAmpModelerCore      # optional upgrades
```
Without libFLAC the recorder degrades gracefully to 24-bit WAV; the engine still
writes real `fLaC` when FLAC is present (verified in the smoke test).

## Building
* Android: nothing extra — `composeApp/build.gradle.kts` wires `externalNativeBuild` CMake (NDK).
* iOS: build `native-dsp` per-arch into `native-dsp/ios/librigdsp.a` (CMake or the Xcode
  target), then the `RigEngineCABI` cinterop picks it up (see `.def`).
* Desktop smoke test: `cmake -S native-dsp -B build && cmake --build build && ./build/rigsmoke`
  or `python3 native-dsp/smoke_test.py`.

## MIDI Learn (1 key)
Toggle MIDI LEARN → touch any knob/transport control (armTarget) → move the hardware
pedal → `MidiMappingEngine.onCC` binds it and stores it in the preset; PC 0–127
switches presets seamlessly via `onProgramChange`.

## Export paths
* `.rigpack` — self-contained JSON (preset + 4-lane matrix + MIDI map + asset manifest).
* Loop export — `rig_looper_export()` runs libFLAC (level 0–8, default 5) on a background
  encoder thread fed by a lock-free snapshot; poll with `rig_export_poll()`; hand the file
  to the system picker (Android `CreateDocument("audio/flac")`, iOS `UIDocumentPicker`).
