cmake_minimum_required(VERSION 3.22.1)
project(altomagic LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(oboe REQUIRED CONFIG)

add_library(altomagic SHARED
        jni_bridge.cpp
        AudioEngine.cpp
        CrashHandler.cpp)

target_include_directories(altomagic PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})

target_compile_options(altomagic PRIVATE -O3 -ffast-math -funroll-loops)

if (ANDROID_ABI STREQUAL "armeabi-v7a")
    target_compile_options(altomagic PRIVATE -mfpu=neon -mfloat-abi=softfp)
endif ()

# Play requires 16 KB page support for 64-bit native libraries; NDK r27 still needs the flag.
target_link_options(altomagic PRIVATE
        "-Wl,-z,max-page-size=16384"
        "-Wl,-z,common-page-size=16384")

target_link_libraries(altomagic PRIVATE
        oboe::oboe
        android
        log)
