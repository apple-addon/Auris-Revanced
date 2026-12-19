cmake_minimum_required(VERSION 3.22.1)

set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(WITH_OPENMP OFF CACHE BOOL "" FORCE)
set(WITH_PFFFT ON CACHE BOOL "" FORCE)
set(WITH_LSR_BINDINGS OFF CACHE BOOL "" FORCE)
set(BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(BUILD_LSR_TESTS OFF CACHE BOOL "" FORCE)
set(BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/../third_party/soxr
                 ${CMAKE_CURRENT_BINARY_DIR}/soxr EXCLUDE_FROM_ALL)
# The resampler is real-time code: the debug variant (the installed APK)
# otherwise builds it with no optimisation and SoX runs slower than real time.
target_compile_options(soxr PRIVATE -O3)

add_library(aurisdsp SHARED
    aurisdsp_core.cpp
    aurisdsp_jni.cpp
    auris_dsd_modulator.cpp
)
target_compile_features(aurisdsp PRIVATE cxx_std_20)
target_include_directories(aurisdsp PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${CMAKE_CURRENT_SOURCE_DIR}/../third_party/soxr/src
)
target_compile_options(aurisdsp PRIVATE
    -O3 -fno-math-errno -fno-trapping-math -fvisibility=hidden
)
target_link_options(aurisdsp PRIVATE
    "-Wl,-z,relro" "-Wl,-z,now"
    "-Wl,-z,max-page-size=16384" "-Wl,-z,common-page-size=16384"
)
target_link_libraries(aurisdsp PRIVATE soxr log)
