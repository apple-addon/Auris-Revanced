# The Windows media-key library (SMTC), built for the desktop.

cmake_minimum_required(VERSION 3.16)

if(POLICY CMP0091)
    cmake_policy(SET CMP0091 NEW)
endif()

project(bitchord_native LANGUAGES CXX)

set(CMAKE_MSVC_RUNTIME_LIBRARY "MultiThreaded$<$<CONFIG:Debug>:Debug>")

get_filename_component(REPO_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../.." ABSOLUTE)

foreach(suffix "" _DEBUG _RELEASE _RELWITHDEBINFO _MINSIZEREL)
    set(CMAKE_LIBRARY_OUTPUT_DIRECTORY${suffix} ${CMAKE_BINARY_DIR})
    set(CMAKE_RUNTIME_OUTPUT_DIRECTORY${suffix} ${CMAKE_BINARY_DIR})
endforeach()

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

include(CheckCXXSourceCompiles)
if(MINGW)
    # The media-key library is written against the raw WinRT ABI headers, which MinGW ships in
    # full only from v13 on: before that, the timeline interface and the random-access-stream
    # statics the library uses are missing, and a header that is merely present is no promise
    # that the library compiles. So the check compiles a piece that uses what the library needs —
    # complete types, and the two TimeSpans that older headers make ambiguous.
    #
    # An older MinGW therefore skips the library, and the app runs without the media keys; what
    # it must not do is fail the build.
    set(CMAKE_REQUIRED_DEFINITIONS -D____FIReference_1_BYTE_INTERFACE_DEFINED__)
    check_cxx_source_compiles("
#include <roapi.h>
#include <winstring.h>
#include <systemmediatransportcontrolsinterop.h>
#include <windows.foundation.h>
#include <windows.media.h>
#include <windows.storage.streams.h>
using namespace ABI::Windows::Foundation;
using namespace ABI::Windows::Media;
using namespace ABI::Windows::Storage::Streams;
int main() {
    IRandomAccessStreamReferenceStatics* statics = nullptr;
    (void)sizeof(*statics);
    ISystemMediaTransportControlsTimelineProperties* timeline = nullptr;
    (void)sizeof(*timeline);
    TimeSpan span{0};
    (void)span;
    return 0;
}
" BITCHORD_HAVE_SMTC_ABI)
    unset(CMAKE_REQUIRED_DEFINITIONS)
endif()
if(MINGW AND BITCHORD_HAVE_SMTC_ABI)
    add_library(bitchord_smtc SHARED ${CMAKE_CURRENT_SOURCE_DIR}/smtc/smtc_abi.cpp)
    set_target_properties(bitchord_smtc PROPERTIES PREFIX "")
    if(DEFINED ENV{JAVA_HOME})
        target_include_directories(bitchord_smtc PRIVATE $ENV{JAVA_HOME}/include $ENV{JAVA_HOME}/include/win32)
    else()
        find_package(JNI REQUIRED)
        target_include_directories(bitchord_smtc PRIVATE ${JNI_INCLUDE_DIRS})
    endif()
    if(NOT CMAKE_HOST_WIN32)
        target_include_directories(bitchord_smtc PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/win32)
    endif()
    target_compile_options(bitchord_smtc PRIVATE -O2)
    target_link_libraries(bitchord_smtc PRIVATE runtimeobject ole32 user32)
    # Loaded from the app's private runtime directory, where MinGW's own DLLs are not.
    target_link_options(bitchord_smtc PRIVATE -static -static-libgcc -static-libstdc++)
elseif(MSVC)
    add_library(bitchord_smtc SHARED ${CMAKE_CURRENT_SOURCE_DIR}/smtc/smtc_jni.cpp)
    # C++20 rather than 17: under 17, C++/WinRT reaches for
    # <experimental/coroutine>, and current MSVC refuses to compile that header
    # at all. C++20 gives it the standard <coroutine> instead.
    set_target_properties(bitchord_smtc PROPERTIES PREFIX "" CXX_STANDARD 20 CXX_STANDARD_REQUIRED ON)
    if(DEFINED ENV{JAVA_HOME})
        target_include_directories(bitchord_smtc PRIVATE $ENV{JAVA_HOME}/include $ENV{JAVA_HOME}/include/win32)
    else()
        find_package(JNI REQUIRED)
        target_include_directories(bitchord_smtc PRIVATE ${JNI_INCLUDE_DIRS})
    endif()
    # The WinRT umbrella import library.
    target_link_libraries(bitchord_smtc PRIVATE windowsapp gdi32)
endif()
