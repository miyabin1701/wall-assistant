//
// Created on 2025/11/09.
//
// app/src/main/cpp/native-lib.cpp
// ※ コメントは日本語。必要なら英語版にもできます。
#include <jni.h>
#include <string>
#include <cstring>
#include <mutex>
#include <set>
#include <android/log.h>
#include <sys/system_properties.h>
#include <thread>
#include <chrono>

#include <pjsua-lib/pjsua.h>

// pj_android_jni_dev.c: PJSIP がマイクを開く時の AudioSource（0 なら通話用 7）
extern "C" int pj_android_mic_source;

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  "PJSIPJNI", __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN,  "PJSIPJNI", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "PJSIPJNI", __VA_ARGS__)

//static std::mutex   g_mtx;
static bool         g_inited   = false;
static bool         g_started  = false;
// 発信番号ごとのアカウント（例: 内線 91001 = 1001、91002 = 1002）。0 が主アカウント
// 回線（発信番号）の数。ひかり電話2番号＋外部 IP 電話など、回線ごとに登録先が別でもよい
static constexpr int MAX_ACCOUNTS = 4;
static pjsua_acc_id g_acc_ids[MAX_ACCOUNTS] = {PJSUA_INVALID_ID, PJSUA_INVALID_ID, PJSUA_INVALID_ID, PJSUA_INVALID_ID};
static std::string  g_acc_status[MAX_ACCOUNTS] = {"未接続", "未接続", "未接続", "未接続"};
static std::string  g_status   = "未接続";
static constexpr int MAX_CALL_CHANNELS = 2;
static pjsua_call_id g_calls[MAX_CALL_CHANNELS] = {PJSUA_INVALID_ID, PJSUA_INVALID_ID};
static int g_active_channel = -1;
static int g_call_acc[MAX_CALL_CHANNELS] = {0, 0};   // 通話チャンネルがどのアカウントの通話か

// 通話録音（WAV）: 録音中のチャンネルと pjsua のレコーダー
static int g_rec_channel = -1;
static pjsua_recorder_id g_rec_id = PJSUA_INVALID_ID;

static void stop_recording() {
    if (g_rec_id != PJSUA_INVALID_ID) {
        pjsua_recorder_destroy(g_rec_id);
        LOGI("recording stopped (ch%d)", g_rec_channel);
    }
    g_rec_id = PJSUA_INVALID_ID;
    g_rec_channel = -1;
}

// キャッチホンの割り込み音（プッ、プッ）: 通話音声と同じ会議ブリッジでスピーカー側（スロット0）だけに流す。
// Android の別トラック（ToneGenerator）では BT ヘッドセットの通話経路に混ざらなかったため
static pj_pool_t*          g_tone_pool = nullptr;
static pjmedia_port*       g_tone_port = nullptr;
static pjsua_conf_port_id  g_tone_slot = PJSUA_INVALID_ID;

static bool ensure_tonegen() {
    if (g_tone_slot != PJSUA_INVALID_ID) return true;
    pjsua_conf_port_info snd;
    if (pjsua_conf_get_port_info(0, &snd) != PJ_SUCCESS) return false;
    g_tone_pool = pjsua_pool_create("tone", 512, 512);
    pj_status_t st = pjmedia_tonegen_create(g_tone_pool, snd.clock_rate, 1,
                                            snd.samples_per_frame / snd.channel_count, 16, 0, &g_tone_port);
    if (st == PJ_SUCCESS) st = pjsua_conf_add_port(g_tone_pool, g_tone_port, &g_tone_slot);
    if (st != PJ_SUCCESS) {
        LOGE("tonegen create failed %d", st);
        if (g_tone_port) { pjmedia_port_destroy(g_tone_port); g_tone_port = nullptr; }
        pj_pool_release(g_tone_pool); g_tone_pool = nullptr;
        g_tone_slot = PJSUA_INVALID_ID;
        return false;
    }
    return true;
}

static void destroy_tonegen() {
    if (g_tone_slot != PJSUA_INVALID_ID) pjsua_conf_remove_port(g_tone_slot);
    if (g_tone_port) pjmedia_port_destroy(g_tone_port);
    if (g_tone_pool) pj_pool_release(g_tone_pool);
    g_tone_slot = PJSUA_INVALID_ID; g_tone_port = nullptr; g_tone_pool = nullptr;
}

// 保留のしかた（発信番号＝アカウントごと）: 0=アプリで保留音を流す 1=交換機に任せる（sendonly の re-INVITE） 2=無音
// 0 と 2 は交換機に保留を知らせず、こちらで音声のつなぎ替えだけをする（ひかり電話ルーター直結だと交換機が保留音を流さないため）
static int         g_hold_mode[MAX_ACCOUNTS] = {};
static std::string g_hold_file[MAX_ACCOUNTS];                 // 保留音の WAV（16bit PCM）
static bool        g_local_hold[MAX_CALL_CHANNELS] = {false, false};
static pjsua_player_id g_hold_player[MAX_CALL_CHANNELS] = {PJSUA_INVALID_ID, PJSUA_INVALID_ID};

static void stop_hold_music(int channel) {
    if (g_hold_player[channel] != PJSUA_INVALID_ID) pjsua_player_destroy(g_hold_player[channel]);
    g_hold_player[channel] = PJSUA_INVALID_ID;
}

// 保留音を通話の送信側（相手に聞こえる側）だけにつなぐ。WAV は繰り返し再生
static void start_hold_music(int channel, pjsua_conf_port_id call_slot) {
    stop_hold_music(channel);
    const std::string& path = g_hold_file[g_call_acc[channel]];
    if (path.empty()) return;
    pj_str_t file = pj_str(const_cast<char*>(path.c_str()));
    if (pjsua_player_create(&file, 0, &g_hold_player[channel]) != PJ_SUCCESS) {
        LOGE("hold music player create failed: %s", path.c_str());
        g_hold_player[channel] = PJSUA_INVALID_ID;
        return;
    }
    pjsua_conf_connect(pjsua_player_get_conf_port(g_hold_player[channel]), call_slot);
}

static pj_status_t hold_channel(int channel) {
    int mode = g_hold_mode[g_call_acc[channel]];
    if (mode == 1) return pjsua_call_set_hold(g_calls[channel], nullptr);
    g_local_hold[channel] = true;
    pjsua_call_info info;
    if (pjsua_call_get_info(g_calls[channel], &info) == PJ_SUCCESS && info.conf_slot != PJSUA_INVALID_ID) {
        pjsua_conf_disconnect(info.conf_slot, 0);
        pjsua_conf_disconnect(0, info.conf_slot);
        if (mode == 0) start_hold_music(channel, info.conf_slot);
    }
    LOGI("local hold ch%d (mode %d)", channel, mode);
    return PJ_SUCCESS;
}

static pj_status_t unhold_channel(int channel) {
    if (!g_local_hold[channel]) {
        pj_status_t st = pjsua_call_reinvite(g_calls[channel], PJ_TRUE, nullptr);
        if (st == PJ_SUCCESS) g_active_channel = channel;
        return st;
    }
    stop_hold_music(channel);
    g_local_hold[channel] = false;
    g_active_channel = channel;
    pjsua_call_info info;
    if (pjsua_call_get_info(g_calls[channel], &info) == PJ_SUCCESS && info.conf_slot != PJSUA_INVALID_ID
        && info.media_status == PJSUA_CALL_MEDIA_ACTIVE) {
        pjsua_conf_connect(info.conf_slot, 0);
        pjsua_conf_connect(0, info.conf_slot);
    }
    LOGI("local unhold ch%d", channel);
    return PJ_SUCCESS;
}

// インバンド DTMF 用のトーン発生器（相手に聞こえる側へつなぐ）
static pj_pool_t*         g_dtmf_pool = nullptr;
static pjmedia_port*      g_dtmf_port = nullptr;
static pjsua_conf_port_id g_dtmf_slot = PJSUA_INVALID_ID;

static pj_status_t play_inband_dtmf(int channel, const char* digits) {
    pjsua_call_info info;
    if (pjsua_call_get_info(g_calls[channel], &info) != PJ_SUCCESS || info.conf_slot == PJSUA_INVALID_ID) return PJ_EINVAL;
    if (g_dtmf_slot == PJSUA_INVALID_ID) {
        pjsua_conf_port_info snd;
        if (pjsua_conf_get_port_info(0, &snd) != PJ_SUCCESS) return PJ_EINVAL;
        g_dtmf_pool = pjsua_pool_create("dtmf", 512, 512);
        pj_status_t st = pjmedia_tonegen_create(g_dtmf_pool, snd.clock_rate, 1,
                                                snd.samples_per_frame / snd.channel_count, 16, 0, &g_dtmf_port);
        if (st == PJ_SUCCESS) st = pjsua_conf_add_port(g_dtmf_pool, g_dtmf_port, &g_dtmf_slot);
        if (st != PJ_SUCCESS) {
            if (g_dtmf_port) { pjmedia_port_destroy(g_dtmf_port); g_dtmf_port = nullptr; }
            pj_pool_release(g_dtmf_pool); g_dtmf_pool = nullptr;
            g_dtmf_slot = PJSUA_INVALID_ID;
            return st;
        }
    }
    pjsua_conf_connect(g_dtmf_slot, info.conf_slot);
    pjmedia_tone_digit tones[16];
    unsigned n = 0;
    for (const char* p = digits; *p && n < PJ_ARRAY_SIZE(tones); ++p) {
        tones[n].digit = *p;
        tones[n].on_msec = 100;
        tones[n].off_msec = 80;
        tones[n].volume = 0;   // 既定の音量
        ++n;
    }
    LOGI("inband DTMF ch%d: %s", channel, digits);
    return pjmedia_tonegen_play_digits(g_dtmf_port, n, tones, 0);
}

static void destroy_dtmf_tonegen() {
    if (g_dtmf_slot != PJSUA_INVALID_ID) pjsua_conf_remove_port(g_dtmf_slot);
    if (g_dtmf_port) pjmedia_port_destroy(g_dtmf_port);
    if (g_dtmf_pool) pj_pool_release(g_dtmf_pool);
    g_dtmf_slot = PJSUA_INVALID_ID; g_dtmf_port = nullptr; g_dtmf_pool = nullptr;
}

// JavaVM は pjlib 側の JNI_OnLoad が pj_jni_jvm に保存する（自前の JNI_OnLoad は重複定義になるため持たない）
extern "C" JavaVM* pj_jni_jvm;
// PJSIP スレッドから FindClass するとアプリのクラスが見えないので、nativeInit 時にグローバル参照を作っておく
static jclass g_mgr_cls = nullptr;

// Java 側スレッドから pjsua API を呼ぶ前に pjlib へスレッド登録する
static void ensure_pj_thread() {
    if (!g_inited || pj_thread_is_registered()) return;
    static thread_local pj_thread_desc desc;
    pj_thread_t* thread = nullptr;
    pj_bzero(desc, sizeof(desc));
    pj_thread_register("jni", desc, &thread);
}

static pj_status_t reopen_sound();

/* ===== 試験用: 通話中にエコー消しとマイクの種類を adb から切り替える =====
 *   adb shell setprop debug.wa.ec "webrtc,40"   方式 = webrtc / speex / simple / off、後ろは tail(ms)
 *   adb shell setprop debug.wa.micsrc 7          マイクの AudioSource（1 = MIC、7 = 通話用）。音声デバイスを開き直す
 * 1 秒ごとに見て、変わった時だけ反映する */
static void ec_prop_watch()
{
    ensure_pj_thread();
    char last_ec[PROP_VALUE_MAX] = "", last_src[PROP_VALUE_MAX] = "";
    for (unsigned tick = 1;; ++tick) {
        std::this_thread::sleep_for(std::chrono::seconds(1));
        // 通話中は 5 秒ごとに WebRTC AEC が推定したエコーの遅れを出す
        if (tick % 5 == 0 && pjsua_snd_is_active()) {
            pjmedia_echo_stat es;
            pj_bzero(&es, sizeof(es));
            if (pjsua_get_ec_stat(&es) == PJ_SUCCESS)
                LOGI("ec stat: delay=%d ms std=%d frac=%.2f", es.delay, es.std, (double)es.frac_delay);
        }
        char v[PROP_VALUE_MAX] = "";
        __system_property_get("debug.wa.ec", v);
        if (v[0] && strcmp(v, last_ec) != 0) {
            strcpy(last_ec, v);
            char method[16] = "";
            unsigned tail = 0;
            sscanf(v, "%15[^,],%u", method, &tail);
            unsigned opt = 0;
            if (!strcmp(method, "webrtc"))
                opt = PJMEDIA_ECHO_WEBRTC | PJMEDIA_ECHO_USE_NOISE_SUPPRESSOR | PJMEDIA_ECHO_AGGRESSIVENESS_AGGRESSIVE;
            else if (!strcmp(method, "speex"))  opt = PJMEDIA_ECHO_SPEEX;
            else if (!strcmp(method, "simple")) opt = PJMEDIA_ECHO_SIMPLE;
            else tail = 0;  // off
            // 音声が流れている最中に入れ替えると、録音側のスレッドが古いエコー消しを使ったまま落ちる。
            // いったん音声デバイスを閉じてから入れ替え、開き直す
            bool active = pjsua_snd_is_active();
            int cap = PJMEDIA_AUD_DEFAULT_CAPTURE_DEV, play = PJMEDIA_AUD_DEFAULT_PLAYBACK_DEV;
            if (active) {
                pjsua_get_snd_dev(&cap, &play);
                pjsua_set_null_snd_dev();
            }
            pj_status_t st = pjsua_set_ec(tail, opt);
            if (active) pjsua_set_snd_dev(cap, play);
            LOGI("ec test: %s -> method=%s tail=%u st=%d", v, method, tail, st);
        }
        v[0] = 0;
        __system_property_get("debug.wa.micsrc", v);
        if (v[0] && strcmp(v, last_src) != 0) {
            strcpy(last_src, v);
            pj_android_mic_source = atoi(v);
            pj_status_t st = pjsua_snd_is_active() ? reopen_sound() : PJ_SUCCESS;
            LOGI("ec test: mic source %d, reopen -> %d", pj_android_mic_source, st);
        }
    }
}

// pjsip の state_text は "DISCONNCTD" などの略称なので、Kotlin 側と取り決めた名前に変換する
static const char* state_name(pjsip_inv_state st) {
    switch (st) {
        case PJSIP_INV_STATE_CALLING:      return "CALLING";
        case PJSIP_INV_STATE_INCOMING:     return "INCOMING";
        case PJSIP_INV_STATE_EARLY:        return "EARLY";
        case PJSIP_INV_STATE_CONNECTING:   return "CONNECTING";
        case PJSIP_INV_STATE_CONFIRMED:    return "CONFIRMED";
        case PJSIP_INV_STATE_DISCONNECTED: return "DISCONNECTED";
        default:                           return "IDLE";
    }
}

// アカウントごとの登録先（発信先 URI の組み立てに使う）
static std::string  g_domains[MAX_ACCOUNTS];

static int slot_for_acc(pjsua_acc_id acc_id) {
    for (int i = 0; i < MAX_ACCOUNTS; ++i) if (g_acc_ids[i] == acc_id) return i;
    return -1;
}

// 詳細設定（外部 IP 電話サービス向け）。STUN・通信方式・ポートは nativeInit 時のみ反映
static std::string g_opt_stun, g_opt_auth_user, g_opt_proxy;
static bool g_opt_tcp = false, g_opt_random_port = false;
static int  g_opt_srtp = 0;                  // 0=使わない 1=相手次第 2=必須
// アカウントごとに別のローカルポート（5060 / 5062 / 5064 / 5066）。ひかり電話ルーターは同じ IP・ポートからの2つ目の内線登録を 403 で断るため
static pjsua_transport_id g_transport_ids[MAX_ACCOUNTS] = {PJSUA_INVALID_ID, PJSUA_INVALID_ID, PJSUA_INVALID_ID, PJSUA_INVALID_ID};

// 「外部の IP 電話サービス」の回線は、その事業者のサーバーから届いた要求（INVITE など）だけを受ける。
// ネット上のスキャナー（SIPVicious など）が事業者を通さずタブレットの IP・ポートへ直接 INVITE を送ってくる
// 「ゴースト着信」を、着信になる前に黙って捨てる。受けるのは、登録先・プロキシのドメインを引いた IP と、REGISTER に返事をしてきた IP
static bool g_external[MAX_ACCOUNTS] = {};
static std::set<std::string> g_trusted_ips[MAX_ACCOUNTS];
static std::mutex g_trusted_mtx;

static void add_trusted_ip(int slot, const std::string& ip) {
    std::lock_guard<std::mutex> lock(g_trusted_mtx);
    if (g_trusted_ips[slot].insert(ip).second) LOGI("acc%d: trusted server %s", slot, ip.c_str());
}

// ドメインを引いて IP を受け付け先に加える（"host:port" のポートは外す。IP そのままでもよい）
static void trust_host(int slot, std::string host) {
    if (host.rfind("sip:", 0) == 0) host = host.substr(4);
    host = host.substr(0, host.find_first_of(":;>"));
    if (host.empty()) return;
    pj_str_t h = pj_str(const_cast<char*>(host.c_str()));
    pj_addrinfo ai[8];
    unsigned count = PJ_ARRAY_SIZE(ai);
    if (pj_getaddrinfo(pj_AF_INET(), &h, &count, ai) != PJ_SUCCESS) { LOGW("acc%d: resolve %s failed", slot, host.c_str()); return; }
    for (unsigned i = 0; i < count; ++i) {
        char buf[PJ_INET6_ADDRSTRLEN];
        pj_sockaddr_print(&ai[i].ai_addr, buf, sizeof(buf), 0);
        add_trusted_ip(slot, buf);
    }
}

// 要求が届いたローカルポートから、どの回線宛てかを調べる（回線ごとに別のポート）
static bool request_allowed(pjsip_rx_data* rdata) {
    if (!rdata->tp_info.transport) return true;
    int port = rdata->tp_info.transport->local_name.port;
    std::string src = rdata->pkt_info.src_name;
    bool matched = false;
    for (int i = 0; i < MAX_ACCOUNTS; ++i) {
        if (g_transport_ids[i] == PJSUA_INVALID_ID) continue;
        pjsua_transport_info ti;
        if (pjsua_transport_get_info(g_transport_ids[i], &ti) != PJ_SUCCESS || ti.local_name.port != port) continue;
        if (g_acc_ids[i] == PJSUA_INVALID_ID) continue;
        matched = true;
        if (!g_external[i]) return true;   // 宅内の回線（FreePBX・ひかり電話ルーター）と共用のポートなら止めない
        std::lock_guard<std::mutex> lock(g_trusted_mtx);
        if (g_trusted_ips[i].count(src)) return true;
    }
    return !matched;
}

static pj_bool_t filter_on_rx_request(pjsip_rx_data* rdata) {
    if (request_allowed(rdata)) return PJ_FALSE;
    LOGW("dropped %.*s from %s:%d (not the provider's server)",
         (int)rdata->msg_info.msg->line.req.method.name.slen, rdata->msg_info.msg->line.req.method.name.ptr,
         rdata->pkt_info.src_name, rdata->pkt_info.src_port);
    return PJ_TRUE;   // 返事もせずに捨てる（スキャナーに「ここに電話がある」と知らせない）
}

// トランザクション層より前で見る（100 Trying なども返さない）
static pjsip_module g_filter_mod = {
    nullptr, nullptr, { const_cast<char*>("mod-provider-filter"), 19 }, -1,
    PJSIP_MOD_PRIORITY_TSX_LAYER - 1,
    nullptr, nullptr, nullptr, nullptr,
    &filter_on_rx_request, nullptr, nullptr, nullptr, nullptr
};

// REGISTER に返事をしてきたサーバー（事業者の実際の交換機）も受け付け先に加える
static void on_reg_state2(pjsua_acc_id acc_id, pjsua_reg_info* info) {
    int slot = slot_for_acc(acc_id);
    if (slot < 0 || !g_external[slot] || !info || !info->cbparam || !info->cbparam->rdata) return;
    if (info->cbparam->code / 100 == 2) add_trusted_ip(slot, info->cbparam->rdata->pkt_info.src_name);
}

// TCP の時は URI に ;transport=tcp を付ける
static std::string with_transport(const std::string& uri) {
    return g_opt_tcp ? uri + ";transport=tcp" : uri;
}

static void set_status(const char* s) {
//    std::lock_guard<std::mutex> lock(g_mtx);
    g_status = s;
}

static int channel_for_call(pjsua_call_id call_id) {
    for (int i = 0; i < MAX_CALL_CHANNELS; ++i) if (g_calls[i] == call_id) return i;
    return -1;
}

static int free_channel() {
    for (int i = 0; i < MAX_CALL_CHANNELS; ++i) if (g_calls[i] == PJSUA_INVALID_ID) return i;
    return -1;
}

static void notify_kotlin(const char* method_name, int channel, const std::string& value) {
    if (!pj_jni_jvm || !g_mgr_cls) return;
    JNIEnv* env = nullptr;
    bool detach = false;
    if (pj_jni_jvm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
        if (pj_jni_jvm->AttachCurrentThread(&env, nullptr) != JNI_OK) return;
        detach = true;
    }
    jmethodID method = env->GetStaticMethodID(g_mgr_cls, method_name, "(ILjava/lang/String;)V");
    if (method) {
        jstring text = env->NewStringUTF(value.c_str());
        env->CallStaticVoidMethod(g_mgr_cls, method, channel, text);
        env->DeleteLocalRef(text);
    }
    if (env->ExceptionCheck()) { env->ExceptionDescribe(); env->ExceptionClear(); }
    if (detach) pj_jni_jvm->DetachCurrentThread();
}

static void on_incoming_call(pjsua_acc_id acc_id, pjsua_call_id call_id, pjsip_rx_data*) {
    int channel = free_channel();
    if (channel < 0) { pjsua_call_answer(call_id, 486, nullptr, nullptr); return; }
    pjsua_call_info info;
    if (pjsua_call_get_info(call_id, &info) != PJ_SUCCESS) return;
    g_calls[channel] = call_id;
    // すぐ 180 Ringing を返す。ひかり電話ルーターは 100 Trying だけだと約5秒で CANCEL してくる
    pjsua_call_answer(call_id, 180, nullptr, nullptr);
    int slot = slot_for_acc(acc_id);
    g_call_acc[channel] = slot < 0 ? 0 : slot;
    // Kotlin へは「アカウント番号|相手」で渡す（どの番号宛ての着信か）
    notify_kotlin("onNativeIncomingCall", channel,
                  std::to_string(g_call_acc[channel]) + "|" + std::string(info.remote_info.ptr, info.remote_info.slen));
}

static void on_call_state(pjsua_call_id call_id, pjsip_event*) {
    int channel = channel_for_call(call_id);
    if (channel < 0) return;
    pjsua_call_info info;
    if (pjsua_call_get_info(call_id, &info) != PJ_SUCCESS) return;
    LOGI("call ch%d state=%s (%d %.*s)", channel, state_name(info.state), info.last_status,
         (int)info.last_status_text.slen, info.last_status_text.ptr);
    if (info.state == PJSIP_INV_STATE_DISCONNECTED) {
        if (g_rec_channel == channel) stop_recording();   // 通話が終わったら録音も止める
        stop_hold_music(channel);
        g_local_hold[channel] = false;
        g_calls[channel] = PJSUA_INVALID_ID;
        if (g_active_channel == channel) g_active_channel = -1;
    }
    notify_kotlin("onNativeCallState", channel, state_name(info.state));
}

static void on_call_media_state(pjsua_call_id call_id) {
    int channel = channel_for_call(call_id);
    if (channel < 0) return;
    pjsua_call_info info;
    if (pjsua_call_get_info(call_id, &info) != PJ_SUCCESS) return;
    // アプリ側で保留中は、相手からの re-INVITE などで音声が張り直されてもマイク・スピーカーにつながない
    if (g_local_hold[channel]) {
        if (info.conf_slot != PJSUA_INVALID_ID) {
            pjsua_conf_disconnect(info.conf_slot, 0);
            pjsua_conf_disconnect(0, info.conf_slot);
            if (g_hold_player[channel] != PJSUA_INVALID_ID)
                pjsua_conf_connect(pjsua_player_get_conf_port(g_hold_player[channel]), info.conf_slot);
        }
    } else if (info.media_status == PJSUA_CALL_MEDIA_ACTIVE && channel == g_active_channel) {
        pjsua_conf_connect(info.conf_slot, 0);
        pjsua_conf_connect(0, info.conf_slot);
    } else if (info.conf_slot != PJSUA_INVALID_ID) {
        pjsua_conf_disconnect(info.conf_slot, 0);
        pjsua_conf_disconnect(0, info.conf_slot);
    }
}

// 送る SDP をひかり電話ルーターが送ってくる形に寄せる（余計な行があると 488 "Media type not available" で断られた）
// b= 行・a=rtcp・a=X-nat・a=ssrc を外し、a=ptime:20 を付ける（telephone-event は残してよい。ルーターは返事で外してくる）
static void on_call_sdp_created(pjsua_call_id call_id, pjmedia_sdp_session* sdp, pj_pool_t* pool, const pjmedia_sdp_session* rem_sdp) {
    // 外部の回線で暗号化「相手次第」のまま、名前宛て（yourname@sip.linphone.org など SIP 同士の相手）にかける時は、
    // 最初から暗号化の形（RTP/SAVP）で申し込む。暗号化なしの形（RTP/AVP）に鍵を添えるだけだと、暗号化必須の相手
    // （Linphone など）は 488 で断ってくる。番号宛て（事業者経由で電話網へ）は暗号化を使わないのがふつうなので今のまま。
    // （pjsip の「両方並べて申し込む」srtp_optional_dup_offer は、このバージョンでは無効にされている）
    if (!rem_sdp) {
        pjsua_call_info ci;
        int slot = pjsua_call_get_info(call_id, &ci) == PJ_SUCCESS ? slot_for_acc(ci.acc_id) : -1;
        if (slot >= 0 && g_external[slot] && g_opt_srtp == 1) {
            std::string remote(ci.remote_info.ptr, ci.remote_info.slen);
            size_t b = remote.find("sip:");
            std::string user = b == std::string::npos ? "" : remote.substr(b + 4, remote.find_first_of("@;>", b + 4) - (b + 4));
            bool name = !user.empty() && user.find_first_not_of("0123456789+*#") != std::string::npos;
            if (name) {
                for (unsigned i = 0; i < sdp->media_count; ++i) {
                    pjmedia_sdp_media* m = sdp->media[i];
                    if (pj_stricmp2(&m->desc.transport, "RTP/AVP") == 0 && pjmedia_sdp_media_find_attr2(m, "crypto", nullptr))
                        pj_strdup2(pool, &m->desc.transport, "RTP/SAVP");
                }
            }
        }
    }
    sdp->bandw_count = 0;
    pjmedia_sdp_attr_remove_all(&sdp->attr_count, sdp->attr, "X-nat");
    for (unsigned i = 0; i < sdp->media_count; ++i) {
        pjmedia_sdp_media* m = sdp->media[i];
        m->bandw_count = 0;
        pjmedia_sdp_media_remove_all_attr(m, "rtcp");
        pjmedia_sdp_media_remove_all_attr(m, "ssrc");
        // 接続先アドレスはセッション全体の c= に書く（ルーターはそちらしか見ていない可能性）
        if (!sdp->conn && m->conn) sdp->conn = m->conn;
        if (sdp->conn && m->conn && pj_strcmp(&sdp->conn->addr, &m->conn->addr) == 0) m->conn = nullptr;
        if (!pjmedia_sdp_media_find_attr2(m, "ptime", nullptr)) {
            pj_str_t v = pj_str(const_cast<char*>("20"));
            pjmedia_sdp_media_add_attr(m, pjmedia_sdp_attr_create(pool, "ptime", &v));
        }
    }
}

/* ===== コールバック ===== */
static void on_reg_state(pjsua_acc_id acc_id)
{
    pjsua_acc_info info;
    pj_status_t st = pjsua_acc_get_info(acc_id, &info);
    if (st != PJ_SUCCESS) {
        LOGW("on_reg_state: get_info failed");
        return;
    }
    LOGI("Account %d: status=%d (%.*s)",
         acc_id,
         info.status,
         (int)info.status_text.slen, info.status_text.ptr);

    // 再試行は pjsua の reg_retry_interval に任せる（コールバック内で sleep すると PJSIP 全体が止まる）
    int slot = slot_for_acc(acc_id);
    if (slot < 0) return;
    std::string text(info.status_text.ptr, info.status_text.slen);
    if (info.has_registration && info.status/100 == 2 && info.expires > 0) {
        g_acc_status[slot] = "接続中";
    } else if (info.status/100 == 2) {
        g_acc_status[slot] = "未接続";
    } else {
        g_acc_status[slot] = "登録失敗 " + std::to_string(info.status) + " " + text;
    }
    if (slot == 0) set_status(g_acc_status[0].c_str());
    // Kotlin へは「アカウント番号|状態」で渡す
    notify_kotlin("onNativeRegState", info.status, std::to_string(slot) + "|" + g_acc_status[slot]);
}

static void on_transport_state(pjsip_transport *tp,
                               pjsip_transport_state state,
                               const pjsip_transport_state_info *info)
{
    PJ_UNUSED_ARG(tp);
    PJ_UNUSED_ARG(info);
    LOGI("transport_state=%d", state);
    if (state == PJSIP_TP_STATE_DISCONNECTED) {
        set_status("切断");
        // pjsua が内部で再解決/再登録するが、必要ならここで追加の再登録処理を入れてもOK
    }
}

// pjsua のログ（REGISTER の送受信内容など）を logcat の "PJSIP" タグへ流す
static void log_to_logcat(int level, const char* data, int len) {
    int prio = level <= 1 ? ANDROID_LOG_ERROR : level == 2 ? ANDROID_LOG_WARN : ANDROID_LOG_DEBUG;
    // 長い SIP メッセージ（SDP 付きの INVITE など）は1回で流すと途中で切れるので、行ごとに分けて流す
    const char* p = data;
    const char* end = data + len;
    while (p < end) {
        const char* nl = static_cast<const char*>(memchr(p, '\n', end - p));
        const char* stop = nl ? nl : end;
        int n = static_cast<int>(stop - p);
        if (n > 0 && p[n - 1] == '\r') n--;
        if (n > 0) __android_log_print(prio, "PJSIP", "%.*s", n, p);
        p = nl ? nl + 1 : end;
    }
}

/* ===== 詳細設定 ===== */
extern "C" JNIEXPORT void JNICALL
Java_com_radikkoplayer_sip_SipManager_nativeSetOptions(JNIEnv* env, jobject,
        jstring jstun, jboolean tcp, jboolean randomPort, jstring jauth, jstring jproxy, jint srtp)
{
    auto str = [&](jstring js) {
        const char* c = env->GetStringUTFChars(js, nullptr);
        std::string v(c);
        env->ReleaseStringUTFChars(js, c);
        return v;
    };
    g_opt_stun = str(jstun);
    g_opt_tcp = tcp;
    g_opt_random_port = randomPort;
    g_opt_auth_user = str(jauth);
    g_opt_proxy = str(jproxy);
    g_opt_srtp = srtp;
    LOGI("options: stun=%s tcp=%d randomPort=%d proxy=%s srtp=%d",
         g_opt_stun.c_str(), g_opt_tcp, g_opt_random_port, g_opt_proxy.c_str(), g_opt_srtp);
}

/* ===== 初期化 & 起動 ===== */
extern "C" JNIEXPORT jboolean JNICALL
Java_com_radikkoplayer_sip_SipManager_nativeInit(JNIEnv* env, jobject thiz)
{
//    std::lock_guard<std::mutex> lock(g_mtx);
    if (g_inited) return JNI_TRUE;
    LOGI("nativeInit start");
    if (!g_mgr_cls) {
        jclass cls = env->GetObjectClass(thiz);
        g_mgr_cls = static_cast<jclass>(env->NewGlobalRef(cls));
        env->DeleteLocalRef(cls);
    }
#if 1
//    std::lock_guard<std::mutex> lock(g_mtx);

    pj_status_t st = pjsua_create();
    LOGI("after pjsua_create");

    if (st != PJ_SUCCESS) { LOGE("pjsua_create failed"); return JNI_FALSE; }

    pjsua_config cfg;            pjsua_config_default(&cfg);
    pjsua_logging_config logcfg; pjsua_logging_config_default(&logcfg);
    pjsua_media_config mcfg;     pjsua_media_config_default(&mcfg);

    // エコー消しは PJSIP の WebRTC AECM（携帯向け、遅れのずれを自分で追う）だけで行う。
    // ・Android 側（マイクを通話用で開くと自動で付く）と PJSIP の Speex を重ねると、相手側に不明瞭なエコーが返った
    // ・Android 側だけにすると、ネックスピーカーで時間が経つほどエコーが大きくなった（BT の遅れがずれていく）
    // そこでマイクは MIC(1) で開いて Android 側を付けず、雑音抑制も AECM 側で行う
    // ec_tail_len は AECM では「遅れの見込み」。実際より大きいと参照が遅れすぎて消せない
    // （200 では消えなかった）ので小さくして、残りは AECM の遅れ推定（約 400ms まで）に探させる
    pj_android_mic_source = 1;
    mcfg.ec_options = PJMEDIA_ECHO_WEBRTC | PJMEDIA_ECHO_USE_NOISE_SUPPRESSOR |
                      PJMEDIA_ECHO_AGGRESSIVENESS_AGGRESSIVE;
    mcfg.ec_tail_len = 40;

    logcfg.console_level = 4; logcfg.level = 4;
    logcfg.cb = &log_to_logcat;
    cfg.cb.on_reg_state = &on_reg_state;
    cfg.cb.on_reg_state2 = &on_reg_state2;
    cfg.cb.on_transport_state = &on_transport_state;
    cfg.cb.on_incoming_call = &on_incoming_call;
    cfg.cb.on_call_state = &on_call_state;
    cfg.cb.on_call_media_state = &on_call_media_state;
    cfg.cb.on_call_sdp_created = &on_call_sdp_created;
    // NAT 越え用 STUN サーバー（外部の IP 電話サービス向け、宅内なら空で良い）
    if (!g_opt_stun.empty()) {
        cfg.stun_srv_cnt = 1;
        cfg.stun_srv[0] = pj_str(const_cast<char*>(g_opt_stun.c_str()));
    }

    st = pjsua_init(&cfg, &logcfg, &mcfg);
    LOGI("after pjsua_init");

    if (st != PJ_SUCCESS) { LOGE("pjsua_init failed"); return JNI_FALSE; }

    // 使う音声形式を G.711 μ-law（PCMU）だけに絞る。全部並べると INVITE が 1500 バイトを超え、
    // ひかり電話ルーターが 513 Message Too Large で断る。G.722 を入れると 488 になったため外す
    {
        pjsua_codec_info codecs[32];
        unsigned count = PJ_ARRAY_SIZE(codecs);
        if (pjsua_enum_codecs(codecs, &count) == PJ_SUCCESS) {
            for (unsigned i = 0; i < count; ++i) {
                std::string id(codecs[i].codec_id.ptr, codecs[i].codec_id.slen);
                pj_uint8_t prio = id.rfind("PCMU/", 0) == 0 ? 250 : 0;   // ひかり電話は PCMU（μ-law）
                pjsua_codec_set_priority(&codecs[i].codec_id, prio);
            }
        }
    }

    // 既定は UDP 5060。ルーターの SIP ALG 誤動作を避けたい時はランダムポート（0 = OS任せ）
    pjsua_transport_config tcfg; pjsua_transport_config_default(&tcfg);
    for (int i = 0; i < MAX_ACCOUNTS; ++i) {
        tcfg.port = g_opt_random_port ? 0 : 5060 + 2 * i;
        st = pjsua_transport_create(g_opt_tcp ? PJSIP_TRANSPORT_TCP : PJSIP_TRANSPORT_UDP, &tcfg, &g_transport_ids[i]);
        if (st != PJ_SUCCESS) {
            LOGE("transport_create failed (port %d)", tcfg.port);
            if (i == 0) return JNI_FALSE;
            g_transport_ids[i] = g_transport_ids[0];   // 2つ目以降が作れなければ共用（FreePBX なら問題ない）
        }
    }
    if (pjsip_endpt_register_module(pjsua_get_pjsip_endpt(), &g_filter_mod) != PJ_SUCCESS)
        LOGE("filter module register failed");
    LOGI("next pjsua_start()");

    st = pjsua_start();
    if (st != PJ_SUCCESS) { LOGE("pjsua_start failed"); return JNI_FALSE; }

    g_inited = true; g_started = true;
    set_status("初期化完了");
    LOGI("PJSUA started");
    std::thread(ec_prop_watch).detach();
#endif
    LOGI("nativeInit() LEAVE (dummy)");
    return JNI_TRUE;
}

/* ===== 登録（Keep-alive/再REGISTER 設定込み） ===== */
extern "C" JNIEXPORT jboolean JNICALL
Java_com_radikkoplayer_sip_SipManager_nativeRegister(JNIEnv* env, jobject, jint slot,
                                               jstring juser, jstring jpass, jstring jdomain, jstring jauth,
                                               jboolean external)
{
    ensure_pj_thread();
    if (slot < 0 || slot >= MAX_ACCOUNTS) return JNI_FALSE;
    const char* user   = env->GetStringUTFChars(juser,   nullptr);
    const char* pass   = env->GetStringUTFChars(jpass,   nullptr);
    const char* domain = env->GetStringUTFChars(jdomain, nullptr);
    // 認証ID（ひかり電話ルーターは内線番号 14 で名乗り、ユーザID 0004 で認証する）。空なら詳細設定の認証ID、それも空ならユーザー名
    const char* auth_c = env->GetStringUTFChars(jauth, nullptr);
    std::string auth_user = auth_c[0] ? auth_c : (g_opt_auth_user.empty() ? user : g_opt_auth_user);
    env->ReleaseStringUTFChars(jauth, auth_c);

    std::string id_uri    = std::string("sip:") + user + "@" + domain;
    std::string registrar = with_transport(std::string("sip:") + domain);
    // 詳細設定（プロキシ・STUN・SRTP）は「外部の IP 電話サービス」の回線だけに使う。
    // 宅内の FreePBX・ひかり電話ルーターに STUN の外向きアドレスを名乗ると、相手から音声が届かなくなる
    std::string proxy     = (!external || g_opt_proxy.empty()) ? "" : with_transport("sip:" + g_opt_proxy) + ";lr";

    {
//        std::lock_guard<std::mutex> lock(g_mtx);
        if (!g_inited) { env->ReleaseStringUTFChars(juser, user);
            env->ReleaseStringUTFChars(jpass, pass);
            env->ReleaseStringUTFChars(jdomain, domain);
            LOGW("nativeRegister: not initialized"); return JNI_FALSE; }

        // 同じ番号のアカウントを作り直す
        if (g_acc_ids[slot] != PJSUA_INVALID_ID) {
            pjsua_acc_del(g_acc_ids[slot]);
            g_acc_ids[slot] = PJSUA_INVALID_ID;
        }

        // 受け付ける事業者のサーバーを先に決めておく（REGISTER の返事が先に来ても取りこぼさないように）
        g_external[slot] = external;
        {
            std::lock_guard<std::mutex> lock(g_trusted_mtx);
            g_trusted_ips[slot].clear();
        }
        if (external) {
            trust_host(slot, domain);
            if (!g_opt_proxy.empty()) trust_host(slot, g_opt_proxy);
        }

        pjsua_acc_config acc; pjsua_acc_config_default(&acc);
        acc.id = pj_str(const_cast<char*>(id_uri.c_str()));
        acc.reg_uri = pj_str(const_cast<char*>(registrar.c_str()));
        if (g_transport_ids[slot] != PJSUA_INVALID_ID) acc.transport_id = g_transport_ids[slot];
        if (!proxy.empty()) {
            acc.proxy_cnt = 1;
            acc.proxy[0] = pj_str(const_cast<char*>(proxy.c_str()));
        }
        // 音声の暗号化（SRTP）
        const int srtp = external ? g_opt_srtp : 0;
        acc.use_srtp = srtp == 2 ? PJMEDIA_SRTP_MANDATORY
                     : srtp == 1 ? PJMEDIA_SRTP_OPTIONAL : PJMEDIA_SRTP_DISABLED;
        if (!external) {
            acc.sip_stun_use   = PJSUA_STUN_USE_DISABLED;
            acc.media_stun_use = PJSUA_STUN_USE_DISABLED;
        }
        acc.srtp_secure_signaling = 0;   // TLS 無しでも SRTP を使えるようにする

        // REGISTER 有効期限（秒）: ひかり電話ルーターが返す 3600 に合わせる（NAT の穴は ka_interval で維持）
        acc.reg_timeout = 3600;
        // Contact に ;ob（RFC5626）を付けない。古めの機器が嫌うことがあるため
        acc.use_rfc5626 = PJ_FALSE;

        // UDP/NAT Keep-alive（秒）: 15秒（多くの家庭用ルータで有効）
        acc.ka_interval = 15;

        // 登録失敗時の再試行間隔（秒）
        acc.reg_retry_interval = 30;

        // 認証
        pjsip_cred_info cred{}; // zero-init
        cred.scheme   = pj_str(const_cast<char*>("digest"));
        cred.realm    = pj_str(const_cast<char*>("*"));
        // 認証ID がユーザーIDと別のサービスがある
        cred.username = pj_str(const_cast<char*>(auth_user.c_str()));
        cred.data_type= PJSIP_CRED_DATA_PLAIN_PASSWD;
        cred.data     = pj_str(const_cast<char*>(pass));
        acc.cred_count = 1;
        acc.cred_info[0] = cred;

        // 主アカウント（0）を既定に。他は発信時に明示する
        pj_status_t st = pjsua_acc_add(&acc, slot == 0 ? PJ_TRUE : PJ_FALSE, &g_acc_ids[slot]);
        if (st != PJ_SUCCESS) {
            char err[PJ_ERR_MSG_SIZE];
            pj_strerror(st, err, sizeof(err));
            LOGE("pjsua_acc_add failed: %s (id=%s reg=%s)", err, id_uri.c_str(), registrar.c_str());
            g_acc_status[slot] = "接続失敗";
            if (slot == 0) set_status("接続失敗");
            env->ReleaseStringUTFChars(juser, user);
            env->ReleaseStringUTFChars(jpass, pass);
            env->ReleaseStringUTFChars(jdomain, domain);
            return JNI_FALSE;
        }

        g_domains[slot] = domain;
        g_acc_status[slot] = "登録中...";
        if (slot == 0) set_status("登録中...");
        LOGI("Account %d created: %s%s", (int)slot, id_uri.c_str(), external ? " (external)" : "");
    }

    env->ReleaseStringUTFChars(juser, user);
    env->ReleaseStringUTFChars(jpass, pass);
    env->ReleaseStringUTFChars(jdomain, domain);
    return JNI_TRUE;
}

/* ===== 解除／破棄／ステータス ===== */
extern "C" JNIEXPORT void JNICALL
Java_com_radikkoplayer_sip_SipManager_nativeUnregister(JNIEnv*, jobject, jint slot)
{
    ensure_pj_thread();
    // slot = -1 なら全部
    for (int i = 0; i < MAX_ACCOUNTS; ++i) {
        if (slot >= 0 && i != slot) continue;
        if (g_acc_ids[i] != PJSUA_INVALID_ID) {
            pjsua_acc_set_registration(g_acc_ids[i], PJ_FALSE);
            pjsua_acc_del(g_acc_ids[i]);
            g_acc_ids[i] = PJSUA_INVALID_ID;
        }
        g_acc_status[i] = "未接続";
    }
    if (slot <= 0) set_status("未接続");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_radikkoplayer_sip_SipManager_nativeGetAccountStatus(JNIEnv* env, jobject, jint slot)
{
    if (slot < 0 || slot >= MAX_ACCOUNTS) return env->NewStringUTF("");
    return env->NewStringUTF(g_acc_ids[slot] == PJSUA_INVALID_ID ? "" : g_acc_status[slot].c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_radikkoplayer_sip_SipManager_nativeGetStatus(JNIEnv* env, jobject)
{
//    std::lock_guard<std::mutex> lock(g_mtx);
    return env->NewStringUTF(g_status.c_str());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_radikkoplayer_sip_SipManager_nativeMakeCall(JNIEnv* env, jobject, jint channel, jint slot, jstring jnumber)
{
    ensure_pj_thread();
    if (slot < 0 || slot >= MAX_ACCOUNTS || g_acc_ids[slot] == PJSUA_INVALID_ID) slot = 0;
    if (channel < 0 || channel >= MAX_CALL_CHANNELS || g_acc_ids[slot] == PJSUA_INVALID_ID || g_calls[channel] != PJSUA_INVALID_ID) return JNI_FALSE;
    const char* number = env->GetStringUTFChars(jnumber, nullptr);
    // ドメイン付き（yourname@sip.linphone.org）ならそのまま、番号や名前だけなら回線の登録先へ
    std::string target(number);
    if (target.rfind("sip:", 0) == 0) target = target.substr(4);
    std::string uri = with_transport("sip:" + (target.find('@') != std::string::npos ? target : target + "@" + g_domains[slot]));
    pj_str_t destination = pj_str(const_cast<char*>(uri.c_str()));
    g_call_acc[channel] = slot;
    // 文字のリアルタイム送信（m=text）は使わない。付けるとひかり電話ルーターが 488 "Media type not available" で断る
    pjsua_call_setting opt;
    pjsua_call_setting_default(&opt);
    opt.vid_cnt = 0;
    opt.txt_cnt = 0;
    pj_status_t st = pjsua_call_make_call(g_acc_ids[slot], &destination, &opt, nullptr, nullptr, &g_calls[channel]);
    env->ReleaseStringUTFChars(jnumber, number);
    if (st != PJ_SUCCESS) { g_calls[channel] = PJSUA_INVALID_ID; return JNI_FALSE; }
    g_active_channel = channel;
    return JNI_TRUE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_radikkoplayer_sip_SipManager_nativeAnswer(JNIEnv*, jobject, jint channel)
{
    ensure_pj_thread();
    if (channel < 0 || channel >= MAX_CALL_CHANNELS || g_calls[channel] == PJSUA_INVALID_ID) return JNI_FALSE;
    if (g_active_channel >= 0 && g_active_channel != channel && g_calls[g_active_channel] != PJSUA_INVALID_ID) hold_channel(g_active_channel);
    g_active_channel = channel;
    return pjsua_call_answer(g_calls[channel], 200, nullptr, nullptr) == PJ_SUCCESS ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_radikkoplayer_sip_SipManager_nativeReject(JNIEnv*, jobject, jint channel)
{
    ensure_pj_thread();
    if (channel >= 0 && channel < MAX_CALL_CHANNELS && g_calls[channel] != PJSUA_INVALID_ID) pjsua_call_answer(g_calls[channel], 486, nullptr, nullptr);
}

extern "C" JNIEXPORT void JNICALL
Java_com_radikkoplayer_sip_SipManager_nativeHangup(JNIEnv*, jobject, jint channel)
{
    ensure_pj_thread();
    if (channel >= 0 && channel < MAX_CALL_CHANNELS && g_calls[channel] != PJSUA_INVALID_ID) pjsua_call_hangup(g_calls[channel], 0, nullptr, nullptr);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_radikkoplayer_sip_SipManager_nativeSetHold(JNIEnv*, jobject, jint channel, jboolean hold)
{
    ensure_pj_thread();
    if (channel < 0 || channel >= MAX_CALL_CHANNELS || g_calls[channel] == PJSUA_INVALID_ID) return JNI_FALSE;
    pj_status_t st = hold ? hold_channel(channel) : unhold_channel(channel);
    return st == PJ_SUCCESS ? JNI_TRUE : JNI_FALSE;
}

/* ===== 保留のしかた（アカウントごと） ===== */
extern "C" JNIEXPORT void JNICALL
Java_com_radikkoplayer_sip_SipManager_nativeSetHoldMode(JNIEnv* env, jobject, jint slot, jint mode, jstring jpath)
{
    if (slot < 0 || slot >= MAX_ACCOUNTS) return;
    const char* path = env->GetStringUTFChars(jpath, nullptr);
    g_hold_mode[slot] = mode;
    g_hold_file[slot] = path;
    env->ReleaseStringUTFChars(jpath, path);
    LOGI("hold mode acc%d = %d (%s)", (int)slot, (int)mode, g_hold_file[slot].c_str());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_radikkoplayer_sip_SipManager_nativeSendDtmf(JNIEnv* env, jobject, jint channel, jstring jdigits)
{
    ensure_pj_thread();
    if (channel < 0 || channel >= MAX_CALL_CHANNELS || g_calls[channel] == PJSUA_INVALID_ID) return JNI_FALSE;
    const char* digits = env->GetStringUTFChars(jdigits, nullptr);
    pj_str_t value = pj_str(const_cast<char*>(digits));
    pj_status_t st = pjsua_call_dial_dtmf(g_calls[channel], &value);
    // 相手が telephone-event（RFC 2833）を受けない時（ひかり電話ルーターなど）はプッシュ音を通話の音声に混ぜる
    if (st != PJ_SUCCESS) st = play_inband_dtmf(channel, digits);
    env->ReleaseStringUTFChars(jdigits, digits);
    return st == PJ_SUCCESS ? JNI_TRUE : JNI_FALSE;
}

/* ===== ネットワーク復帰（IP アドレスが変わった可能性あり） ===== */
// トランスポートを作り直し、登録をやり直し、通話中なら re-INVITE で音声経路も張り直す
extern "C" JNIEXPORT jboolean JNICALL
Java_com_radikkoplayer_sip_SipManager_nativeHandleIpChange(JNIEnv*, jobject)
{
    ensure_pj_thread();
    if (!g_inited) return JNI_FALSE;
    pjsua_ip_change_param prm;
    pjsua_ip_change_param_default(&prm);
    pj_status_t st = pjsua_handle_ip_change(&prm);
    LOGI("handle_ip_change -> %d", st);
    return st == PJ_SUCCESS ? JNI_TRUE : JNI_FALSE;
}

/* ===== 通話録音 ===== */
// 相手の声（通話のスロット）と自分の声（マイク=スロット0）を同じ WAV に録る
extern "C" JNIEXPORT jboolean JNICALL
Java_com_radikkoplayer_sip_SipManager_nativeStartRecording(JNIEnv* env, jobject, jint channel, jstring jpath)
{
    ensure_pj_thread();
    if (channel < 0 || channel >= MAX_CALL_CHANNELS || g_calls[channel] == PJSUA_INVALID_ID) return JNI_FALSE;
    pjsua_call_info info;
    if (pjsua_call_get_info(g_calls[channel], &info) != PJ_SUCCESS || info.conf_slot == PJSUA_INVALID_ID) return JNI_FALSE;
    stop_recording();

    const char* path = env->GetStringUTFChars(jpath, nullptr);
    pj_str_t file = pj_str(const_cast<char*>(path));
    pj_status_t st = pjsua_recorder_create(&file, 0, nullptr, -1, 0, &g_rec_id);
    env->ReleaseStringUTFChars(jpath, path);
    if (st != PJ_SUCCESS) { g_rec_id = PJSUA_INVALID_ID; LOGE("recorder_create failed"); return JNI_FALSE; }

    pjsua_conf_port_id rec_slot = pjsua_recorder_get_conf_port(g_rec_id);
    pjsua_conf_connect(info.conf_slot, rec_slot);
    pjsua_conf_connect(0, rec_slot);
    g_rec_channel = channel;
    LOGI("recording started (ch%d)", channel);
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_radikkoplayer_sip_SipManager_nativeStopRecording(JNIEnv*, jobject)
{
    ensure_pj_thread();
    stop_recording();
}

/* ===== 送話音量: マイク(会議ブリッジのスロット0)から通話へ送る音の倍率。1.0 でそのまま ===== */
extern "C" JNIEXPORT void JNICALL
Java_com_radikkoplayer_sip_SipManager_nativeSetMicGain(JNIEnv*, jobject, jfloat level)
{
    ensure_pj_thread();
    if (!g_inited) return;
    pj_status_t st = pjsua_conf_adjust_rx_level(0, level);
    LOGI("mic gain %.2f -> %d", (double)level, st);
}

/* ===== 音声デバイスを開き直す =====
 * 受話直後は端末がまだ通話モードでなく、マイクが BT ヘッドセットにつながらない経路で開くことがある。
 * 同じデバイス番号だと何もしないので、いったん無音デバイスにしてから元に戻す */
extern "C" JNIEXPORT jboolean JNICALL
Java_com_radikkoplayer_sip_SipManager_nativeReopenSound(JNIEnv*, jobject)
{
    ensure_pj_thread();
    if (!g_inited) return JNI_FALSE;
    return reopen_sound() == PJ_SUCCESS ? JNI_TRUE : JNI_FALSE;
}

static pj_status_t reopen_sound()
{
    int cap = PJMEDIA_AUD_DEFAULT_CAPTURE_DEV, play = PJMEDIA_AUD_DEFAULT_PLAYBACK_DEV;
    pjsua_get_snd_dev(&cap, &play);
    pjsua_set_null_snd_dev();
    pj_status_t st = pjsua_set_snd_dev(cap, play);
    LOGI("reopen sound cap=%d play=%d -> %d", cap, play, st);
    return st;
}

/* ===== キャッチホンの割り込み音を1回鳴らす（プッ、プッ） ===== */
extern "C" JNIEXPORT void JNICALL
Java_com_radikkoplayer_sip_SipManager_nativePlayWaitingBeep(JNIEnv*, jobject)
{
    ensure_pj_thread();
    if (!g_inited || !ensure_tonegen()) return;
    pjmedia_tone_desc tones[2];
    pj_bzero(tones, sizeof(tones));
    for (auto& t : tones) {
        t.freq1 = 440;
        t.on_msec = 200;
        t.off_msec = 150;
        t.volume = 16000;
    }
    // つなぎっぱなしだと通話後もサウンドデバイスが閉じなくなるので、鳴らす間だけつなぐ
    pjsua_conf_connect(g_tone_slot, 0);
    pjmedia_tonegen_play(g_tone_port, 2, tones, 0);
}

extern "C" JNIEXPORT void JNICALL
Java_com_radikkoplayer_sip_SipManager_nativeStopWaitingBeep(JNIEnv*, jobject)
{
    ensure_pj_thread();
    if (!g_inited || g_tone_slot == PJSUA_INVALID_ID) return;
    pjmedia_tonegen_stop(g_tone_port);
    pjsua_conf_disconnect(g_tone_slot, 0);
}

extern "C" JNIEXPORT void JNICALL
Java_com_radikkoplayer_sip_SipManager_nativeDestroy(JNIEnv*, jobject)
{
    ensure_pj_thread();
    destroy_tonegen();
    destroy_dtmf_tonegen();
//    std::lock_guard<std::mutex> lock(g_mtx);
    for (int i = 0; i < MAX_CALL_CHANNELS; ++i) {
        stop_hold_music(i);
        g_local_hold[i] = false;
        if (g_calls[i] != PJSUA_INVALID_ID) pjsua_call_hangup(g_calls[i], 0, nullptr, nullptr);
        g_calls[i] = PJSUA_INVALID_ID;
    }
    g_active_channel = -1;
    for (auto& id : g_acc_ids) {
        if (id != PJSUA_INVALID_ID) pjsua_acc_del(id);
        id = PJSUA_INVALID_ID;
    }
    if (g_inited) {
        pjsua_destroy();
        g_inited = false; g_started = false;
    }
    set_status("未接続");
    LOGI("PJSUA destroyed");
}

/*
extern "C" {

    JNIEXPORT void JNICALL
    Java_com_radikkoplayer_sip_SipManager_nativeUnregister(
            JNIEnv *env,
            jobject thiz
    ) {
        // TODO: アンレジスト処理を書く（必要なら）
        LOGI("nativeUnregister called");
    }


    JNIEXPORT void JNICALL
    Java_com_radikkoplayer_sip_SipManager_nativeDestroy(
            JNIEnv *env,
            jobject thiz
    ) {
        // TODO: PJSIP終了処理やクリーンアップを書く
        LOGI("nativeDestroy called");
    }

}
*/
