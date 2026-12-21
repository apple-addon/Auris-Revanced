# Native libraries: DSD/DST decoding, the 64-bit DSP and the native outputs.

cmake_minimum_required(VERSION 3.22.1)
project(bitchord_native LANGUAGES C CXX)


set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# DSD playback (DSF/DFF). The decimator turns 1-bit DSD into float PCM for
# DsdExtractor; DST is the lossless compression SACD rips use inside DFF.
# DST is LGPL (see dsd/dst/NOTICE.md), so it is a library of its own that can
# be rebuilt or swapped without touching the rest.
add_library(bitchord_dsd SHARED dsd/dsd_decimator.cpp)
target_compile_options(bitchord_dsd PRIVATE -O3 -fno-fast-math -ffp-contract=off -fvisibility=hidden)
target_link_options(bitchord_dsd PRIVATE "-Wl,-z,max-page-size=16384"
    "-Wl,-z,common-page-size=16384"
    "-Wl,-z,relro"
    "-Wl,-z,now")

add_library(bitchord_dst SHARED dsd/dst/decoder.c dsd/dst/jni.cpp decoder/dst_raw_jni.cpp)
target_compile_options(bitchord_dst PRIVATE -O3 -fno-strict-aliasing -fvisibility=hidden)
target_link_options(bitchord_dst PRIVATE "-Wl,-z,max-page-size=16384"
    "-Wl,-z,common-page-size=16384"
    "-Wl,-z,relro"
    "-Wl,-z,now")

# Exact 64-bit double DSP engine (EQ/tone/MSEB/reverb/compressor/limiter/soxr/dither).
add_subdirectory(aurisdsp)

# Real AAudio/OpenSL ES PCM-float endpoints used by AurisAudioOutputProvider.
# Construction/open failures propagate to Media3; there is no silent fallback.
add_subdirectory(native_outputs)
