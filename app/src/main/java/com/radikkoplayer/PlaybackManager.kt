// PlaybackManager.kt
package com.radikkoplayer.playback

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException

//import android.content.Context
//import android.media.AudioManager
//import android.net.Uri
//import android.util.Log
//import com.google.android.exoplayer2.ExoPlayer
//import com.google.android.exoplayer2.MediaItem
//import com.google.android.exoplayer2.Player
import java.util.ArrayDeque
//import android.media.AudioAttributes
//import com.google.android.exoplayer2.C
//import com.google.android.exoplayer2.PlaybackException
//import com.google.android.exoplayer2.Player
//import com.google.android.exoplayer2.C
//import com.google.android.exoplayer2.audio.AudioAttributes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * @brief 再生管理クラス（内部スピーカー／Bluetooth／ラジオ 含む）
 *
 * - 複数ソースの再生制御（優先度つき）
 * - ラジオ のセグメント方式に対応
 * - ストール検出 → プレーヤ再生成＋スタック調整
 * - pause/resume/play/stop の制御集中
 */
class PlaybackManager private constructor(
    private val context: Context
) {

    companion object {
        private const val TAG = "PlaybackManager"
        private const val MAX_STALLS = 6        ///< ラジオストール判定回数
        const val RADIO_SRC = "radio"         ///< ラジオ用ソース名
//    }
//    companion object {
        private var instance: PlaybackManager? = null

        fun getInstance(context: Context): PlaybackManager {
            if (instance == null) {
                instance = PlaybackManager(context.applicationContext)
            }
            return instance!!
        }

        fun unload() {
            instance?.unload()
            instance = null
        }
    }


    //==============================================================================================
    // データ構造
    //==============================================================================================

    /**
     * @brief 入れ子再生用のスタックエントリ
     *
     * @param source ソース文字列（radio / mp3等）
     * @param mediaPath ファイルパス（セグメント方式は null）
     */
    private data class StackEntry(
        val source: String,
        val mediaPath: String?,
        var positionMs: Long = 0L
    )

    private val stack = ArrayDeque<StackEntry>()   ///< 入れ子スタック（末尾が最上位）

    /**
     * @brief 各ソースの優先度マップ
     */
    private val priorityMap = mutableMapOf<String, Int>()

    /**
     * @brief ソース別コールバック（イベント通知）
     */
    private val callbackMap = mutableMapOf<String, ((String) -> Unit)?>()

    //==============================================================================================
    // ExoPlayer 管理
    //==============================================================================================
    // ExoPlayer 本体
    private var exoPlayer: ExoPlayer? = null

    // 音量を覚えておくための変数（0.0f〜1.0f）
    private var currentVolume: Float = 1.0f

    // 再起動時刻（STATE_IDLE 無視の猶予時間判定用）
    private var playerRestartedAt: Long = 0L

    /** 再起動直後に STATE_IDLE を無視する猶予時間 [ms] */
    private val IDLE_IGNORE_WINDOW_MS: Long = 2_000L

    private val stopCallbacks = mutableListOf<() -> Unit>()

    /** セッション停止コールバックを登録 */
    fun registerStopper(callback: () -> Unit) {
        stopCallbacks += callback
    }

    /** 全停止（STOPALL） */
    fun stopAll() {
        for (cb in stopCallbacks) {
            try { cb() } catch (_: Exception) {}
        }
        stopCallbacks.clear()
    }

    /**
     * @brief ExoPlayer を作る（出力は本体スピーカー）
     *
     * 壁掛けで使うので、ラジオ・MP3 は Bluetooth ヘッドセットがつながっていても本体スピーカーで鳴らす
     * （ヘッドセットは通話用。つないだままだと Android が音楽もそちらへ回してしまう）
     */
    private fun newPlayer(): ExoPlayer = ExoPlayer.Builder(context).build().also { player ->
        val am = context.getSystemService(android.media.AudioManager::class.java)
        am?.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)
            ?.firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            ?.let { player.setPreferredAudioDevice(it) }
    }

    private fun ensurePlayer() {
        if (exoPlayer != null) return

        exoPlayer = newPlayer().apply {
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    when (state) {
                        Player.STATE_ENDED -> {
                            val top = stack.lastOrNull() ?: return
                            fireEvent(top.source, "ended")
                            Log.i(TAG, "STATE_ENDED: ${top.source}")
                        }
                        Player.STATE_READY -> {
                            val top = stack.lastOrNull() ?: return
                            fireEvent(top.source, "ready")
                        }
                    }
                }
            })
            exoPlayer?.volume = currentVolume
        }

        Log.i(TAG, "ExoPlayer created")
    }

    /**
     * @brief ExoPlayer の破棄＆再生成（ラジオストール時）
     */
    /**
     * @brief ExoPlayer を一度破棄して再生成する（主にラジオのストール復旧用）
     *
     * - 旧プレーヤの音量を退避してから新プレーヤに復元する
     * - AudioAttributes を再設定する
     * - 再起動直後の STATE_IDLE は一定時間無視して onPlaybackEnded() を呼ばない
     * - stack.top が RADIO_SRC の場合は取り除いて整合性を保つ
     *
     * ※ ラジオの場合はプレーヤ内部キューは復元せず、新規セグメントから再生開始する想定
     */
    private fun restartExoPlayer() {
        val oldPlayer = exoPlayer

        // ① 旧プレーヤの音量を退避（旧プレーヤが null の場合は currentVolume を使用）
        val savedVolume: Float = oldPlayer?.volume ?: currentVolume

        try {
            // 念のため stop → release の順で解放
            oldPlayer?.stop()
            oldPlayer?.release()
        } catch (e: Exception) {
            Log.w(TAG, "restartExoPlayer(): error while releasing old ExoPlayer: ${e.message}")
        }

        exoPlayer = null

        // ④ ラジオのストールで呼ばれた場合は stack.top(radio) を取り除いておく
        val top = stack.lastOrNull()
        if (top?.source == RADIO_SRC) {
            stack.removeLast()
            Log.w(TAG, "restartExoPlayer(): removed RADIO_SRC entry from stack top")
        }

        // 新しい ExoPlayer を生成
        exoPlayer = newPlayer()
        playerRestartedAt = System.currentTimeMillis()

        exoPlayer?.apply {
            // ② AudioAttributes を必ず再設定
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true
            )

            // ① 退避しておいた音量を復元
            volume = savedVolume
            currentVolume = savedVolume
            Log.i(TAG, "restartExoPlayer(): restored volume = $savedVolume")

            // リスナ再登録
            addListener(object : Player.Listener {

                override fun onPlaybackStateChanged(state: Int) {
                    val now = System.currentTimeMillis()
                    val withinIgnoreWindow =
                        now - playerRestartedAt < IDLE_IGNORE_WINDOW_MS

                    when (state) {
                        Player.STATE_IDLE -> {
                            // ③ 再起動直後の IDLE は「プレーヤ準備中の一時的な状態」のことが多いので無視
                            if (withinIgnoreWindow) {
                                Log.d(TAG, "restartExoPlayer(): ignore IDLE (within grace window)")
                                return
                            }
                            Log.w(TAG, "restartExoPlayer(): ExoPlayer entered stable IDLE → treat as ended")
                            onPlaybackEnded?.invoke()
                        }

                        Player.STATE_READY -> {
                            Log.i(TAG, "restartExoPlayer(): ExoPlayer READY")
                        }

                        Player.STATE_ENDED -> {
                            Log.d(TAG, "restartExoPlayer(): playback ENDED → onPlaybackEnded()")
                            onPlaybackEnded?.invoke()
                        }
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    Log.e(TAG, "restartExoPlayer(): ExoPlayer error: ${error.message}")
                    // エラー時は再帰的に再起動（必要であればここもタイマー等で制限してOK）
                    restartExoPlayer()
                }
            })
        }

        Log.w(TAG, "restartExoPlayer(): ExoPlayer restarted")
    }

    /** 通常再生が完全に終わったときのコールバック */
    private var onPlaybackEnded: (() -> Unit)? = null

    fun setOnPlaybackEndedCallback(cb: (() -> Unit)?) {
        onPlaybackEnded = cb
    }

    //==============================================================================================
    // ソース登録
    //==============================================================================================

    /**
     * @brief ソース登録
     * @param source ソース名
     * @param priority 優先度（高いほど割り込み可能）
     * @param callback コールバック（イベント名が渡される）
     */
    fun registerSource(source: String, priority: Int, callback: ((String) -> Unit)? = null) {
        priorityMap[source] = priority
        callbackMap[source] = callback
        Log.i(TAG, "Registered source=$source priority=$priority")
    }

    /**
     * @brief コールバック発火
     */
    private fun fireEvent(source: String, event: String) {
        callbackMap[source]?.invoke(event)
    }

    //==============================================================================================
    // ラジオ / Segment チェック
    //==============================================================================================

    /**
     * @brief セグメント方式ソースか判定（mediaPath==null）
     */
    private fun isSegmentSource(source: String?): Boolean {
        val top = stack.lastOrNull() ?: return false
        if (top.source != source) return false
        return (top.mediaPath == null)
    }

    //==============================================================================================
    // スタック操作
    //==============================================================================================

    /**
     * @brief 再生開始（スタック更新＋ExoPlayer再生）
     *
     * @param source ソース名
     * @param mediaPath ファイル再生時のパス。ラジオなどセグメント再生は null。
     *
     * - ensurePlayer() は enqueueMedia() 内で済んでいる前提
     * - 再生開始時のみ stack を更新する
     */
    fun play(source: String, mediaPath: String?) {
        val top = stack.lastOrNull()
        // ファイル再生（mediaPath あり）はここで曲をプレーヤーに渡す（セグメント方式は enqueueMedia が渡す）
        val isFile = !mediaPath.isNullOrEmpty()

        //--- スタック空 → push
        if (top == null) {
            stack.addLast(StackEntry(source, mediaPath))
            if (isFile) setFileMedia(mediaPath!!)
            startPlayback()
            return
        }

        //--- 同じソース
        if (top.source == source) {
            if (!isSegmentSource(source)) {
                // 同じ曲を再生中なら拒否、別の曲（次の曲など）や止まっている時は差し替えて再生
                if (top.mediaPath == mediaPath && exoPlayer?.isPlaying == true) {
                    Log.w(TAG, "play(): same file-source already playing → reject")
                    return
                }
                if (isFile) {
                    stack.removeLast()
                    stack.addLast(StackEntry(source, mediaPath))
                    setFileMedia(mediaPath!!)
                    startPlayback()
                    Log.i(TAG, "play(): $source -> $mediaPath")
                }
                return
            }
            // ラジオなどセグメント方式 → 許可（ストール復帰）
            Log.i(TAG, "play(): same segment-source allowed (restart)")
            startPlayback()
            return
        }

        //--- 異なるソース → 優先度比較
        val newPri = priorityMap[source] ?: 0
        val topPri = priorityMap[top.source] ?: 0

        if (newPri > topPri) {
            // --- 割り込み ---
            pause(top.source)
            stack.addLast(StackEntry(source, mediaPath))
            // 割り込むファイルをプレーヤーに渡す（渡さないと下の曲の続きが鳴る）
            if (isFile) setFileMedia(mediaPath!!)
            startPlayback()
        } else {
            Log.w(TAG, "play(): priority reject new=$newPri top=$topPri")
        }
    }

    /** ファイル再生用: プレーヤーの中身をこの1曲にする */
    private fun setFileMedia(mediaPath: String) {
        ensurePlayer()
        exoPlayer?.setMediaItem(MediaItem.fromUri(mediaPath))
    }

    /**
     * @brief ExoPlayer を開始
     */
    private fun startPlayback() {
        applyOutput()
        exoPlayer?.let { player ->
            player.prepare()
            player.playWhenReady = true
            // ① 退避しておいた音量を復元
            player.volume = currentVolume
            player.play()
        }
    }

    //==============================================================================================
    // Pause / Resume
    //==============================================================================================

    // 通話のために一時停止したソース（通話後に再開する）
    private var pausedForCall: String? = null
    // ラジオは止めずにミュートする（生放送の細切れ再生は止めるとストール扱いで再起動を繰り返すため）
    private var volumeBeforeCall: Float? = null

    /** 通話開始時: 再生中ならラジオはミュート、それ以外は一時停止して覚えておく（メインスレッドで呼ぶ） */
    fun pauseForCall() {
        if (pausedForCall != null || volumeBeforeCall != null) return
        val top = stack.lastOrNull() ?: return
        if (exoPlayer?.isPlaying != true) return
        if (top.source == RADIO_SRC) {
            volumeBeforeCall = currentVolume
            exoPlayer?.volume = 0f
            Log.i(TAG, "Muted for call: radio")
        } else {
            pause(top.source)
            pausedForCall = top.source
            Log.i(TAG, "Paused for call: ${top.source}")
        }
    }

    /** 通話終了時: 通話のために止めた・消したものだけ元に戻す（メインスレッドで呼ぶ） */
    fun resumeAfterCall() {
        volumeBeforeCall?.let {
            volumeBeforeCall = null
            setVolume(it)   // 通話中にプレーヤーが再起動していても元の音量に戻す
            Log.i(TAG, "Unmuted after call: volume=$it")
        }
        val source = pausedForCall ?: return
        pausedForCall = null
        resume(source)
        Log.i(TAG, "Resumed after call: $source")
    }

    /**
     * @brief 一時停止
     */
    fun pause(source: String) {
        val top = stack.lastOrNull() ?: return
        if (top.source != source) return

        top.positionMs = exoPlayer?.currentPosition ?: 0L
        exoPlayer?.pause()
        fireEvent(source, "paused")
        Log.i(TAG, "Pause: $source pos=${top.positionMs}")
    }

    /**
     * @brief 再開
     */
    fun resume(source: String) {
        val top = stack.lastOrNull() ?: return
        if (top.source != source) return

        val pos = top.positionMs
        exoPlayer?.seekTo(pos)
        exoPlayer?.play()
        fireEvent(source, "resumed")
        Log.i(TAG, "Resume: $source pos=$pos")
    }

    //==============================================================================================
    // enqueueMedia() 新仕様
    //==============================================================================================

    /**
     * @brief メディアURL追加（ラジオ／通常共通）
     *
     * @param source ソース名（radio 等）
     * @param uri メディアURL
     *
     * - プレーヤ未生成時：ensurePlayer() のみ行う
     * - ポーズ中セグメント → 破棄
     * - 最初のURL追加後に play(source,null) を呼ぶ
     */
    fun enqueueMedia(source: String, uri: Uri) {

        ensurePlayer()
        val player = exoPlayer ?: return

        val top = stack.lastOrNull()

        //--- ラジオ中ポーズ → URL破棄
        if (top != null && top.source == source && isSegmentSource(source)) {
            if (!player.isPlaying && player.playWhenReady == false) {
                Log.w(TAG, "enqueueMedia(): source=$source paused → discard segment $uri")
                return
            }
        }

        //--- URL追加
        player.addMediaItem(MediaItem.fromUri(uri))
        Log.d(TAG, "enqueue: $uri")

        //--- 再生中でない → play(source,null)
        if (!player.isPlaying) {
            play(source, null) // ← セグメント方式：mediaPath=null
        }
    }

    //==============================================================================================
    // ラジオ ストール検出（既存のキュー残数ロジック）
    //==============================================================================================

//    private var lastQueueCount = -1
//    private var stallCount = 0
    private var lastChangeTime: Long = 0L
    private var lastQueueCount: Int = -1
    private var firstCheck = true
    private var stallTimeoutMs = 9000L   // ← 9秒以上（ラジオ向け設定）


    /**
     * @brief ExoPlayer の内部キュー残数を返す＋ストール検出
     *
     * ラジオ上位が毎秒呼ぶ前提。
     */

    fun getQueueCount(): Int {
        val player = exoPlayer ?: return 0
        val count = player.mediaItemCount - (player.currentMediaItemIndex + 1)
        val now = System.currentTimeMillis()

        // --- 最初のチェックは無条件に初期化して終了（重要） ---
        if (firstCheck) {
            firstCheck = false
            lastChangeTime = now
            lastQueueCount = count
            return count
        }

        // ラジオ（セグメント方式）を再生していない時はストール判定しない
        // （ファイル再生中にラジオ側の監視が呼ばれても再起動しないように）
        if (stack.lastOrNull()?.source != RADIO_SRC) {
            lastChangeTime = now
            lastQueueCount = count
            return count
        }

        // --- 普通のストールチェック ---
        if (count == lastQueueCount) {
            // キュー変化なし → 時間チェック
            if (now - lastChangeTime >= stallTimeoutMs) {
                Log.e(TAG, "Queue stalled for ${now - lastChangeTime} ms → restarting ExoPlayer")
                restartExoPlayer()
                // 状態リセット
                lastChangeTime = now
                lastQueueCount = -1
                firstCheck = true   // ← 再起動後の1回目はまた初期化
            }
        } else {
            // キューが変化したので時刻更新
            lastChangeTime = now
            lastQueueCount = count
        }
        return count
    }

    /**
     * @brief Set stall timeout for queue stall detection.
     * @param timeoutMs Stall timeout in milliseconds (default = 7000ms)
     *
     * This value controls how long the queue can remain unchanged
     * before the player is considered stalled and restarted.
     */
    fun setStallTimeout(timeoutMs: Long) {
        stallTimeoutMs = timeoutMs
    }


    /**
     * @brief 指定ソースの停止
     *
     * - 最上位ソースと一致する時のみ有効
     * - 下層に積まれているソースは自動 resume
     */
    fun stop(source: String) {
        val top = stack.lastOrNull() ?: return
        if (top.source != source) {
            Log.w(TAG, "stop(): requested=$source but top is ${top.source} → ignore")
            return
        }

        // --- 最上位ソースを停止 ---
        exoPlayer?.stop()
        exoPlayer?.clearMediaItems()
        exoPlayer?.seekTo(0)  // デコーダのポインタ初期化
        exoPlayer?.release()  // ←これが一番重要。バッファ完全消去
        exoPlayer = null      // 解放済みのプレーヤーを使い回さない（次の再生で作り直す）
        Log.i(TAG, "Stopped: $source")

        // --- スタックから削除 ---
        stack.removeLast()

        // --- 下層ソースを再開 ---
        val next = stack.lastOrNull()
        if (next != null) {
            val resumeSource = next.source
            val pos = next.positionMs

            Log.i(TAG, "Resuming lower source: $resumeSource")

            ensurePlayer()
            // ファイル再生なら mediaItems を再セット
            if (next.mediaPath != null) {
                exoPlayer?.addMediaItem(MediaItem.fromUri(next.mediaPath!!))
            }

            applyOutput()
            exoPlayer?.prepare()
            exoPlayer?.seekTo(pos)
            exoPlayer?.play()
        }
    }

    // Bluetooth が無いお知らせを出したソース（つながるまで同じソースでは出し直さない。曲ごとに出ないように）
    private val warnedNoBluetooth = mutableSetOf<String>()

    /**
     * @brief 今いちばん上のソースの設定（通常再生・時刻再生ごと）に合わせて出す先を切り替える
     *
     * Bluetooth を選んでいてつながっていない時は、本体スピーカーで鳴らして画面で知らせる
     */
    fun applyOutput() {
        val player = exoPlayer ?: return
        val source = stack.lastOrNull()?.source ?: return
        val output = PlaybackOutput.get(context, source)
        var device = PlaybackOutput.device(context, output)
        if (output == PlaybackOutput.BLUETOOTH) {
            if (device == null) {
                if (warnedNoBluetooth.add(source)) {
                    val name = if (source == "interrupt") "時刻再生" else "通常再生"
                    PlaybackOutputNotice.show("${name}の出力が Bluetooth になっていますが、Bluetooth の機器がつながっていません。タブレットのスピーカーで鳴らしています。")
                }
                device = PlaybackOutput.device(context, PlaybackOutput.SPEAKER)
            } else {
                warnedNoBluetooth.remove(source)
            }
        }
        player.setPreferredAudioDevice(device)
        Log.i(TAG, "applyOutput: $source -> $output (${device?.productName})")
    }


    /**
     * @brief ソース名から優先度を取得するヘルパー
     */
    private fun getPriority(source: String): Int {
        return priorityMap[source] ?: 0   // 未登録なら0（最も低い）扱い
    }

    /**
     * @brief 指定ソースの優先度以下をすべて停止する（安全な ALL STOP）
     */
    /**
     * @brief Stop all sources whose priority is <= callerSource.
     *
     * Used for:
     * - ラジオ channel switching
     * - Global STOP from UI
     * - Source interruption management
     */
    suspend fun stopAllFrom(callerSource: String) {
        val callerPrio = getPriority(callerSource)
        Log.i(TAG, "stopAllFrom: caller=$callerSource (prio=$callerPrio)")

        // --- ① 優先度が caller 以下の source を stack から除去 ---
        val removed = stack.removeAll { entry ->
            getPriority(entry.source) <= callerPrio
        }
        Log.i(TAG, "stopAllFrom: removed entries = $removed")

        // ② ExoPlayer が存在すれば停止
        CoroutineScope(Dispatchers.Main).launch {
            exoPlayer?.let { player ->
                try {
                    player.stop()
                    delay(50)   // AudioTrack 排出待ち（必須）
                    player.release()
                } catch (_: Exception) {
                }
            }
            exoPlayer = null
        }
/*
        // --- ③ 再生完了まで待機（STOP → PLAY 衝突防止） ---
        val timeoutMs = 2000L
        val intervalMs = 20L
        var waited = 0L

        while (isPlaying(callerSource) && waited < timeoutMs) {
            delay(intervalMs)
            waited += intervalMs
        }
        Log.i(TAG, "stopAllFrom: fully stopped (wait=${waited}ms)")
*/
    }

    /**
     * @brief 内部用：指定ソース群を完全停止
     */
/*    private fun stopSources(targets: List<String>) {
        // --- スタックから削除 ---
        stack.removeAll { entry ->
            entry.source in targets
        }

        // --- ExoPlayer を停止 ---
        try {
            exoPlayer?.stop()
            exoPlayer?.clearMediaItems()
        } catch (_: Exception) {}

        Log.w(TAG, "Stopped sources: $targets")
    }
*/
    /**
     * @brief 再生が完全に止まるまで待機（必要に応じて）
     */
/*    suspend fun stopAndWait(timeoutMs: Long = 1500L) {
        val start = System.currentTimeMillis()
        while (isAnyPlaying() && System.currentTimeMillis() - start < timeoutMs) {
            delay(20)
        }
    }
*/
    /**
     * @brief どれか再生中なら true
     */
    fun isAnyPlaying(): Boolean = exoPlayer?.isPlaying == true

    /**
     * @brief プレーヤを準備状態に戻す（通常は不要）
     */
    fun prepare() {
        exoPlayer?.prepare()
        Log.i(TAG, "Prepared")
    }

    /**
     * @brief ExoPlayer 完全破棄
     */
    fun release() {
        exoPlayer?.release()
        exoPlayer = null
        stack.clear()
        Log.i(TAG, "Released ExoPlayer")
    }

    fun isPlaying(source: String): Boolean {
        // stackに存在するだけで「再生中扱い」
        return stack.any { it.source == source }
    }

    /**
     * @brief Set playback volume (0.0f ～ 1.0f)
     */
    fun setVolume(volume: Float) {
        exoPlayer?.volume = volume
        currentVolume = volume
    }


    fun recreatePlayer() {
        exoPlayer?.stop()
        exoPlayer?.release()
        exoPlayer = newPlayer()
    }

    fun unload() {
        exoPlayer?.stop()
        exoPlayer?.release()
        exoPlayer = null
    }

    fun getPlayer(): ExoPlayer? = exoPlayer

}





