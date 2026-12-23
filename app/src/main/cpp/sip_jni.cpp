//  sip_jni.c

#include <jni.h>
#include <pjlib.h>
#include <pjsua-lib/pjsua.h>
#include <android/log.h>

#define LOG_TAG "PJSIP_JNI"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

extern "C" JNIEXPORT void JNICALL
Java_com_radikkoplayer_SipClient_startSipClient(
    JNIEnv* env, jobject /* this */,
    jstring server, jstring user, jstring password)
{
    const char* c_server = env->GetStringUTFChars(server, nullptr);
    const char* c_user = env->GetStringUTFChars(user, nullptr);
    const char* c_password = env->GetStringUTFChars(password, nullptr);

    LOGI("PJSIP init start");

    pj_status_t status;

    status = pjsua_create();
    if (status != PJ_SUCCESS) {
        LOGE("pjsua_create failed");
        return;
    }

    pjsua_config cfg;
    pjsua_logging_config log_cfg;
    pjsua_media_config media_cfg;

    pjsua_config_default(&cfg);
    pjsua_logging_config_default(&log_cfg);
    pjsua_media_config_default(&media_cfg);

    status = pjsua_init(&cfg, &log_cfg, &media_cfg);
    if (status != PJ_SUCCESS) {
        LOGE("pjsua_init failed");
        pjsua_destroy();
        return;
    }

    LOGI("PJSIP init OK");
    pjsua_destroy();

    env->ReleaseStringUTFChars(server, c_server);
    env->ReleaseStringUTFChars(user, c_user);
    env->ReleaseStringUTFChars(password, c_password);
}
