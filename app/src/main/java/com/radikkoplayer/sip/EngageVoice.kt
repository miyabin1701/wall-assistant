package com.radikkoplayer.sip

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale

/**
 * 発信ボタンを押した時に「Engage.」としゃべる（お遊び。設定で切れる）
 * 音声ファイルは持たず、端末の音声合成でしゃべらせる。英語の声が無い端末では日本語で「エンゲージ」
 */
object EngageVoice {
    private const val TAG = "EngageVoice"
    private const val PREFS = "sip_connection"
    private const val KEY = "engage_voice"
    private var tts: TextToSpeech? = null
    private var ready = false
    private var english = true
    private var pending = false     // 準備ができる前に押されたら、できた時にしゃべる
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var onDone: (() -> Unit)? = null

    private fun finish() = handler.post {
        handler.removeCallbacksAndMessages(null)
        onDone?.let { onDone = null; it() }
    }

    fun enabled(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)

    fun setEnabled(context: Context, on: Boolean) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()

    /** 起動時に呼んでおくと、最初の発信でも待たずにしゃべれる */
    fun prepare(context: Context) {
        if (tts != null) return
        tts = TextToSpeech(context.applicationContext) { status ->
            val t = tts ?: return@TextToSpeech
            if (status != TextToSpeech.SUCCESS) { Log.w(TAG, "tts init failed $status"); finish(); return@TextToSpeech }
            // 艦長風: イギリス英語の男性の声を優先（無ければイギリス英語→アメリカ英語→日本語）
            english = t.setLanguage(Locale.UK) >= TextToSpeech.LANG_AVAILABLE ||
                t.setLanguage(Locale.US) >= TextToSpeech.LANG_AVAILABLE
            if (english) runCatching {
                t.voices?.filter { it.locale.language == "en" && !it.isNetworkConnectionRequired }
                    ?.sortedByDescending { (if (it.locale.country == "GB") 2 else 0) + (if (it.name.contains("male") && !it.name.contains("female")) 1 else 0) }
                    ?.firstOrNull()?.let { t.voice = it; Log.i(TAG, "voice ${it.name}") }
            } else t.setLanguage(Locale.JAPAN)
            t.setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build())
            t.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) = finish().let {}
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) = finish().let {}
            })
            t.setPitch(0.7f)        // 低く落ち着いた声で
            t.setSpeechRate(0.8f)   // ゆっくり、きっぱり
            ready = true
            if (pending) { pending = false; speakNow() }
        }
    }

    /**
     * しゃべり終わってから after を呼ぶ（発信の音声経路に切り替わると途中で途切れるので、言い終えてから発信する）。
     * 切ってある・声が出せない時はすぐ呼ぶ。終わりの知らせが来なくても3秒で呼ぶ
     */
    fun play(context: Context, after: () -> Unit = {}) {
        if (!enabled(context)) { after(); return }
        val done = Runnable { onDone?.let { onDone = null; it() } }
        onDone?.invoke()                // 前の発信の待ちが残っていれば先に済ませる
        onDone = after
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed(done, 3_000)
        prepare(context)
        if (ready) speakNow() else pending = true
    }

    private fun speakNow() {
        tts?.speak(if (english) "Engage." else "エンゲージ", TextToSpeech.QUEUE_FLUSH, null, "engage")
    }
}
