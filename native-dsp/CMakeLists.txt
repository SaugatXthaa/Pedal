# native-dsp — Scriptura Stage real-time engine (C++17, RT-safe)
# Debug builds are forced to -O3 -ffast-math: the audio callback never runs
# unoptimised. ARM NEON is auto-vectorised by clang from the SIMD-friendly loops.
cmake_minimum_required(VERSION 3.22)
project(rigdsp LANGUAGES CXX)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# ── hard RT flags: no exceptions across the C ABI, no debug penalty ──
set(RIG_FLAGS "-O3 -ffast-math -fno-math-errno -fvectorize -fno-stack-protector")
set(CMAKE_CXX_FLAGS_DEBUG   "${RIG_FLAGS}")   # Debug == Release for the DSP core
set(CMAKE_CXX_FLAGS_RELEASE "${RIG_FLAGS}")
if(CMAKE_SYSTEM_PROCESSOR MATCHES "arm|aarch64")
    add_compile_options(-ffp-contract=fast)
endif()

add_library(rigdsp STATIC
    src/RigEngine.cpp
    src/Effects.cpp
    src/NamModel.cpp
    src/IRLoader.cpp
)
target_include_directories(rigdsp PUBLIC include)
target_compile_options(rigdsp PRIVATE -fvisibility=hidden)

# ── Android JNI bridge: librigdsp.so (System.loadLibrary("rigdsp")) ──
# OboeAudioEngine.cpp exports Java_com_scriptura_metropulse_rig_
# RigEngineBridge_native* over the C ABI above and drives the Oboe duplex
# streams (AAudio on API 26+, OpenSL fallback on 24/25). Oboe is vendored
# offline at third_party/oboe (google/oboe 1.9.0, Apache-2.0).
if(ANDROID)
    add_subdirectory(third_party/oboe)
    add_library(rigdspjni SHARED
        android/OboeAudioEngine.cpp
    )
    # the Kotlin side loads "rigdsp" — emit librigdsp.so from the JNI target
    set_target_properties(rigdspjni PROPERTIES OUTPUT_NAME "rigdsp")
    target_link_libraries(rigdspjni PRIVATE rigdsp oboe log android)
    target_include_directories(rigdspjni PRIVATE include)
endif()

# ── vendored third_party (offline; no network fetch at build time) ──
#   third_party/json/single_include/nlohmann/json.hpp   (nlohmann, MIT)
#   third_party/libFLAC                                 (libFLAC, BSD) — optional
#   third_party/fftconvolver                            (HiFi-LoFi, MIT) — optional upgrade
#   third_party/NeuralAmpModelerCore                    (Keith Bloemer, GPL-3.0) — optional
#   third_party/Eigen                                   (MPL2) — optional GEMM backend
if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/third_party/libFLAC/CMakeLists.txt")
    set(BUILD_PROGRAMS OFF CACHE BOOL "" FORCE)
    set(BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
    set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
    set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
    add_subdirectory(third_party/libFLAC EXCLUDE_FROM_ALL)
    target_compile_definitions(rigdsp PUBLIC RIG_HAVE_LIBFLAC=1)
    target_include_directories(rigdsp PUBLIC third_party/libFLAC/include)
    target_link_libraries(rigdsp PUBLIC FLAC)
endif()
if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/third_party/Eigen")
    target_include_directories(rigdsp PUBLIC third_party/Eigen)
    target_compile_definitions(rigdsp PUBLIC RIG_HAVE_EIGEN=1)
endif()

find_library(FLAC_SYS_LIB FLAC)
if(NOT EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/third_party/libFLAC/CMakeLists.txt" AND FLAC_SYS_LIB)
    target_compile_definitions(rigdsp PUBLIC RIG_HAVE_LIBFLAC=1)
    target_link_libraries(rigdsp PUBLIC ${FLAC_SYS_LIB})
endif()

# ── smoke test (desktop only) ────────────────────────────────────────
if(NOT ANDROID AND NOT IOS)
    add_executable(rigsmoke smoke_main.cpp)
    target_link_libraries(rigsmoke rigdsp pthread)
endif()
