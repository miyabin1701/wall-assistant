cmake_minimum_required(VERSION 3.10.2)
project(pjsipjni)

# Gradle の externalNativeBuild から毎回ビルドされ、生成された .so は自動で APK に入る。
# （以前は jniLibs へコピーした手動ビルド品を使っていたが、古い .so が残る原因になったので廃止）

# PJ_ROOT は Gradle から渡す（local.properties の pjsip.dir、または環境変数 PJSIP_DIR）
if(NOT PJ_ROOT)
    message(FATAL_ERROR "PJSIP location is not set. Add pjsip.dir=<path to pjproject> to local.properties (or set PJSIP_DIR).")
endif()
if(NOT EXISTS "${PJ_ROOT}/pjsip/lib/libpjsua2-aarch64-unknown-linux-android.a")
    message(FATAL_ERROR "PJSIP libraries not found under ${PJ_ROOT}. Build pjproject for Android arm64 first (see README).")
endif()
set(PJ_SUFFIX "aarch64-unknown-linux-android")

add_definitions(-DPJ_IS_LITTLE_ENDIAN=1 -DPJ_IS_BIG_ENDIAN=0)

include_directories(
    ${PJ_ROOT}/pjlib/include
    ${PJ_ROOT}/pjlib-util/include
    ${PJ_ROOT}/pjnath/include
    ${PJ_ROOT}/pjmedia/include
    ${PJ_ROOT}/pjsip/include
)

# JNIブリッジ（自作 cpp）
add_library(pjsip_bridge SHARED sip_jni.cpp native-lib.cpp pj_android_jni_dev.c)

# PJSIP の Android 音声デバイスの写し（マイクの種類を選べるように変えた物）。ライブラリ側の同じ物より優先される
set_source_files_properties(pj_android_jni_dev.c PROPERTIES
    COMPILE_DEFINITIONS "PJMEDIA_AUDIO_DEV_HAS_ANDROID_JNI=1")

find_library(log-lib log)

target_link_libraries(pjsip_bridge
    ${PJ_ROOT}/pjsip/lib/libpjsua2-${PJ_SUFFIX}.a
    ${PJ_ROOT}/pjsip/lib/libpjsua-${PJ_SUFFIX}.a
    ${PJ_ROOT}/pjsip/lib/libpjsip-ua-${PJ_SUFFIX}.a
    ${PJ_ROOT}/pjsip/lib/libpjsip-simple-${PJ_SUFFIX}.a
    ${PJ_ROOT}/pjsip/lib/libpjsip-${PJ_SUFFIX}.a
    ${PJ_ROOT}/pjmedia/lib/libpjmedia-codec-${PJ_SUFFIX}.a
    ${PJ_ROOT}/pjmedia/lib/libpjmedia-videodev-${PJ_SUFFIX}.a
    ${PJ_ROOT}/pjmedia/lib/libpjmedia-audiodev-${PJ_SUFFIX}.a
    ${PJ_ROOT}/pjmedia/lib/libpjmedia-${PJ_SUFFIX}.a
    ${PJ_ROOT}/pjmedia/lib/libpjsdp-${PJ_SUFFIX}.a
    ${PJ_ROOT}/pjnath/lib/libpjnath-${PJ_SUFFIX}.a
    ${PJ_ROOT}/pjlib-util/lib/libpjlib-util-${PJ_SUFFIX}.a
    ${PJ_ROOT}/pjlib/lib/libpj-${PJ_SUFFIX}.a
    ${PJ_ROOT}/third_party/lib/libresample-${PJ_SUFFIX}.a
    ${PJ_ROOT}/third_party/lib/libwebrtc-${PJ_SUFFIX}.a
    ${PJ_ROOT}/third_party/lib/libspeex-${PJ_SUFFIX}.a
    ${PJ_ROOT}/third_party/lib/libgsmcodec-${PJ_SUFFIX}.a
    ${PJ_ROOT}/third_party/lib/libilbccodec-${PJ_SUFFIX}.a
    ${PJ_ROOT}/third_party/lib/libg7221codec-${PJ_SUFFIX}.a
    ${PJ_ROOT}/third_party/lib/libsrtp-${PJ_SUFFIX}.a
    ${PJ_ROOT}/third_party/lib/libyuv-${PJ_SUFFIX}.a
    log
    android
    OpenSLES
    mediandk
)
