# native-dsp — Scriptura Stage real-time engine (C++17, RT-safe)
# Debug builds are forced to -O3 -ffast-math: the audio callback never runs
# unoptimised. ARM NEON is auto-vectorised by clang from the SIMD-friendly loops.
cmake_minimum_required(VERSION 3.22)
project(rigdsp LANGUAGES CXX)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
# static FLAC/oboe objects are linked INTO the Android shared lib — everything
# must be -fPIC or the arm64 link fails with R_X86_64_32S-style relocations
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

# ── hard RT flags: no exceptions across the C ABI, no debug penalty ──
set(RIG_FLAGS "-O3 -ffast-math -fno-math-errno -fvectorize -fno-stack-protector")
set(CMAKE_CXX_FLAGS_DEBUG   "${RIG_FLAGS}")   # Debug == Release for the DSP core
set(CMAKE_CXX_FLAGS_RELEASE "${RIG_FLAGS}")
if(CMAKE_SYSTEM_PROCESSOR MATCHES "arm|aarch64")
    add_compile_options(-ffp-contract=fast)
endif()

# ── the DSP core ─────────────────────────────────────────────────────────
#   Android → SHARED librigdsp.so + the Oboe JNI/audio bridge in
#   android/OboeAudioEngine.cpp (RigEngineJni.kt does
#   System.loadLibrary("rigdsp") — a static-only target never ships a .so and
#   the app crashed with UnsatisfiedLinkError at first rig use).
#   Desktop → STATIC library for the rigsmoke test harness.
if(ANDROID)
    add_library(rigdsp SHARED
        src/RigEngine.cpp
        src/Effects.cpp
        src/NamModel.cpp
        src/IRLoader.cpp
        android/OboeAudioEngine.cpp
    )
    add_subdirectory(third_party/oboe EXCLUDE_FROM_ALL)
    target_link_libraries(rigdsp PRIVATE oboe log android)
else()
    add_library(rigdsp STATIC
        src/RigEngine.cpp
        src/Effects.cpp
        src/NamModel.cpp
        src/IRLoader.cpp
    )
endif()
target_include_directories(rigdsp PUBLIC include)
target_compile_options(rigdsp PRIVATE -fvisibility=hidden)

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
