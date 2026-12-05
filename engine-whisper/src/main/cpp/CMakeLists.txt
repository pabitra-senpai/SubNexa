cmake_minimum_required(VERSION 3.10)

project(subnexa_whisper LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(WHISPER_LIB_DIR ${CMAKE_CURRENT_SOURCE_DIR}/../../../third_party/whisper.cpp)

if(NOT EXISTS "${WHISPER_LIB_DIR}/CMakeLists.txt")
    message(FATAL_ERROR "whisper.cpp submodule is missing. Run: git submodule update --init --recursive")
endif()

set(WHISPER_SOURCES
    ${WHISPER_LIB_DIR}/src/whisper.cpp
    ${WHISPER_LIB_DIR}/src/aneforge/whisper-aneforge.cpp
    ${CMAKE_CURRENT_SOURCE_DIR}/whisper_jni.cpp
)

find_library(LOG_LIB log)
find_package(Threads REQUIRED)

include(FetchContent)
FetchContent_Declare(ggml SOURCE_DIR ${WHISPER_LIB_DIR}/ggml)
FetchContent_MakeAvailable(ggml)

include_directories(${WHISPER_LIB_DIR})
include_directories(${WHISPER_LIB_DIR}/src)
include_directories(${WHISPER_LIB_DIR}/include)
include_directories(${WHISPER_LIB_DIR}/ggml/include)
include_directories(${WHISPER_LIB_DIR}/ggml/src)
include_directories(${WHISPER_LIB_DIR}/ggml/src/ggml-cpu)

function(subnexa_whisper_library target_name isa_flags)
    add_library(${target_name} SHARED ${WHISPER_SOURCES})
    target_link_libraries(${target_name} ${LOG_LIB} android ggml Threads::Threads)
    # whisper.cpp's own CMake sets these. We compile its sources directly so
    # the two ISA variants can be built from one tree; provide the same values
    # from upstream: CMakeLists.txt lines 6-21 (version, dev build OFF for a
    # release tag), line 216 (WHISPER_VERSION define) and src/CMakeLists.txt
    # lines 254-259 (WHISPER_SHARED / WHISPER_BUILD for shared libraries).
    target_compile_definitions(${target_name} PRIVATE
        GGML_USE_CPU
        WHISPER_VERSION="1.9.6"
        WHISPER_SHARED
        WHISPER_BUILD
    )
    # 16 KB page-size compatibility (Android 15+ requirement for arm64).
    target_link_options(${target_name} PRIVATE "-Wl,-z,max-page-size=16384")
    if(NOT "${isa_flags}" STREQUAL "")
        separate_arguments(ISA_LIST UNIX_COMMAND "${isa_flags}")
        target_compile_options(${target_name} PRIVATE ${ISA_LIST})
    endif()
    if(NOT CMAKE_BUILD_TYPE STREQUAL "Debug")
        target_compile_options(${target_name} PRIVATE
            -O3 -fvisibility=hidden -fvisibility-inlines-hidden
            -ffunction-sections -fdata-sections)
        target_link_options(${target_name} PRIVATE "-Wl,--gc-sections")
    endif()
endfunction()

# Baseline library: arm64-v8a (ARMv8-A + NEON, the standard variant) and
# armeabi-v7a with NEON (the lite variant).
if(ANDROID_ABI STREQUAL "armeabi-v7a")
    subnexa_whisper_library(subnexa_whisper "-mfpu=neon")
else()
    subnexa_whisper_library(subnexa_whisper "")
endif()

# Pro variant: arm64-v8a with ARMv8.2 dot-product and half-precision support.
# Built as a second library so a single APK can carry both baseline and pro
# native code and the launcher can select one after the CPU guard (see F9).
if(ANDROID_ABI STREQUAL "arm64-v8a")
    subnexa_whisper_library(subnexa_whisper_pro "-march=armv8.2-a+dotprod+fp16")
endif()
