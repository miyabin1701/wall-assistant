// SipManager.kt



package com.radikkoplayer.sip

import com.radikkoplayer.App
import android.util.Log
//import org.pjsip.pjsua2.*
import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.radikkoplayer.CallDatabaseHelper


// SipManager.kt

//package com.radikkoplayer.sip

//import com.radikkoplayer.App
//import android.util.Log
//import android.content.Context
import kotlinx.coroutines.*
//import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
//import com.radikkoplayer.CallDatabaseHelper


// -----------------------------
// ★ 追加：複数ラインの状態モデル
// -----------------------------
data class SipLineState(
    val number: String,
    val status: String   // "未接続" / "登録中" / "接続中" / "切断" など
)

data class SipChannelState(
    val channel: Int,
    val status: String = "IDLE",
    val remote: String = "",
    val account: Int = 0          // どの発信番号（アカウント）の通話か
)

/** 発信番号（SIP アカウント）ごとの登録状態 */
data class SipAccountState(
    val slot: Int,
    val user: String,
    val label: String,
    val status: String = "未接続"
)


/**
 * Unified PJSIP manager
 */
object SipManager {
    private const val TAG = "SipManager"
    private lateinit var db: CallDatabaseHelper



    init {
        try {
            System.loadLibrary("pjsip_bridge")
            Log.i(TAG, "PJSIP lib loaded")
        } catch (e: UnsatisfiedLinkError) {
            Log.e(TAG, "Failed to load pjsua lib", e)
        }
    }

    // JNI
    external fun nativeInit(): Boolean
    external fun nativeRegister(slot: Int, user: String, pass: String, domain: String, authUser: String, external: Boolean): Boolean
    external fun nativeUnregister(slot: Int)
    external fun nativeGetStatus(): String
    external fun nativeGetAccountStatus(slot: Int): String
    external fun nativeDestroy()
    external fun nativeMakeCall(channel: Int, slot: Int, number: String): Boolean
    external fun nativeAnswer(channel: Int): Boolean
    external fun nativeReject(channel: Int)
    external fun nativeHangup(channel: Int)
    external fun nativeSetHold(channel: Int, hold: Boolean): Boolean
    external fun nativeSetHoldMode(slot: Int, mode: Int, wavPath: String)
    external fun nativeSendDtmf(channel: Int, digits: String): Boolean
    external fun nativeSetOptions(stun: String, tcp: Boolean, randomPort: Boolean,
                                  authUser: String, proxy: String, srtp: Int)
    external fun nativeHandleIpChange(): Boolean
    external fun nativeStartRecording(channel: Int, path: String): Boolean
    external fun nativeStopRecording()
    external fun nativePlayWaitingBeep()
    external fun nativeStopWaitingBeep()
    external fun nativeSetMicGain(level: Float)
    external fun nativeReopenSound(): Boolean

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _status = MutableStateFlow("未接続")
    val status = _status.asStateFlow()

    // -----------------------------
    // ★ 追加：複数ラインの状態保持
    // -----------------------------
    private val _lineStates = MutableStateFlow<List<SipLineState>>(emptyList())
    val sipLines = _lineStates.asStateFlow()

    private val _channels = MutableStateFlow(
        listOf(SipChannelState(0), SipChannelState(1))
    )
    val channels = _channels.asStateFlow()
    private var activeChannel = -1

    private fun updateChannel(channel: Int, status: String, remote: String? = null, account: Int? = null) {
        _channels.value = _channels.value.map {
            if (it.channel == channel) it.copy(status = status, remote = remote ?: it.remote, account = account ?: it.account) else it
        }
    }

    // ---- 発信番号（アカウント）: 0 = 主（例 内線 91001 = 1001）、1 = 2つ目（例 91002 = 1002） ----
    private val _accounts = MutableStateFlow<List<SipAccountState>>(emptyList())
    val accounts = _accounts.asStateFlow()
    private val _selectedAccount = MutableStateFlow(0)
    /** 次に発信する番号（アカウント）。押した状態のまま残る */
    val selectedAccount = _selectedAccount.asStateFlow()
    @Volatile private var pendingOutgoingAccount = 0

    private fun setAccountStatus(slot: Int, status: String) {
        _accounts.value = _accounts.value.map { if (it.slot == slot) it.copy(status = status) else it }
    }

    /** そのチャンネルの通話が「外部の IP 電話サービス」の回線のものか */
    fun isExternalChannel(channel: Int): Boolean =
        lastAccounts[_channels.value.firstOrNull { it.channel == channel }?.account ?: -1]?.external == true

    /** その回線が「外部の IP 電話サービス」の回線か */
    fun isExternalSlot(slot: Int): Boolean = lastAccounts[slot]?.external == true

    /** 表示名（例 "1002"）。未設定ならユーザー名 */
    fun accountLabel(slot: Int): String =
        _accounts.value.firstOrNull { it.slot == slot }?.label ?: ""

    fun selectAccount(slot: Int) {
        if (_accounts.value.none { it.slot == slot }) return
        _selectedAccount.value = slot
        App.context.getSharedPreferences("sip_connection", Context.MODE_PRIVATE).edit().putInt("selected_account", slot).apply()
        updateSipLineState()
    }

    /** 番号ボタン: 押すたびに次の番号へ */
    fun cycleOutgoingAccount() {
        val list = _accounts.value
        if (list.size < 2) return
        val i = list.indexOfFirst { it.slot == _selectedAccount.value }
        // 登録できていない回線（灰色）は飛ばす。どれも登録できていなければ変えない
        (1..list.size).map { list[(i + it).mod(list.size)] }
            .firstOrNull { it.status == "接続中" && it.slot != _selectedAccount.value }
            ?.let { selectAccount(it.slot) }
    }

    // 着信チャンネル → (番号, 応答したか)。切断時に「着信」か「不在着信」として履歴へ残す
    private val incomingCalls = java.util.concurrent.ConcurrentHashMap<Int, Pair<String, Boolean>>()

    @JvmStatic
    fun onNativeIncomingCall(channel: Int, value: String) {
        // ネイティブからは「アカウント番号|相手」で来る
        val account = value.substringBefore('|').toIntOrNull() ?: 0
        val remote = value.substringAfter('|')
        updateChannel(channel, "IDLE", account = account)
        val number = CallHistoryStore.numberOf(remote)
        // リストの番号は着信の形（+81 なら 0 へ）にそろえて照合する
        val listed = IncomingCallInspector.normalizeCallerId(remote).ifBlank { number }
        CallHistoryStore.noteListedRing(listed)
        if (CallHistoryStore.autoRejectBlack && CallHistoryStore.kindOf(listed) == "black") {
            Log.i(TAG, "auto reject black number $number")
            CallHistoryStore.add(number, "blocked", accountLabel(account), risk = 3, note = "ブラックリスト")
            nativeReject(channel)
            return
        }
        // あり得ない番号・海外・非通知（着信管理の設定で拒否する時）
        val ctx = App.instance.applicationContext
        CallFilter.rejectReason(ctx, IncomingCallInspector.normalizeCallerId(remote), remote,
            lastAccounts[account]?.external == true)?.let { reason ->
            Log.i(TAG, "auto reject ($reason) $remote")
            CallHistoryStore.add(number.ifBlank { "非通知" }, "blocked", accountLabel(account),
                risk = if (reason == "あり得ない番号") 3 else 2, note = "$reason のため自動拒否")
            nativeReject(channel)
            return
        }
        incomingCalls[channel] = number to false
        // 他の回線が通話中・保留中ならキャッチホン（割り込み音）
        val callWaiting = _channels.value.any { it.channel != channel && it.status != "IDLE" }
        updateChannel(channel, "INCOMING", remote)
        CallRinger.start(App.instance.applicationContext, channel, callWaiting)
        updatePlaybackForCall()
        IncomingCallInspector.inspect(App.instance.applicationContext, channel, remote)
        SipTelecomBridge.reportIncoming(App.instance.applicationContext, channel, remote)
    }

    @JvmStatic
    fun onNativeCallState(channel: Int, state: String) {
        Log.i(TAG, "call state ch$channel -> $state")
        if (state == "CONFIRMED" || state == "DISCONNECTED") {
            CallRinger.stop(channel)
            IncomingCallNotifier.cancel(channel)
        }
        updateChannel(channel, state)
        if (state == "CONFIRMED") {
            activeChannel = channel
            incomingCalls[channel]?.let { incomingCalls[channel] = it.first to true }
        }
        if (state == "DISCONNECTED") {
            // ネイティブ側で録音チャンネルの切断時に録音は止まっている
            if (recChannel == channel) { _recording.value = false; recChannel = -1; convertRecording() }
            incomingCalls.remove(channel)?.let { (number, answered) ->
                val account = _channels.value.firstOrNull { it.channel == channel }?.account ?: 0
                CallHistoryStore.add(number, if (answered) "in" else "missed", accountLabel(account))
            }
            updateChannel(channel, "IDLE", "")
            if (activeChannel == channel) activeChannel = -1
            // 通話中に割り込み音で鳴っていた着信は、他の回線が空いたら普通の着信音に切り替える
            val ringing = _channels.value.firstOrNull { it.status == "INCOMING" }
            if (ringing != null && _channels.value.none { it.status != "IDLE" && it.status != "INCOMING" }) {
                CallRinger.start(App.instance.applicationContext, ringing.channel, callWaiting = false)
            }
        }
        // 相手が呼び出しをやめた・応答して通話になったら着信表示を閉じる
        if (state == "DISCONNECTED" || state == "CONFIRMED") IncomingCallInspector.dismissChannel(channel)
        SipTelecomBridge.onNativeCallState(channel, state)
        updatePlaybackForCall()
    }

    // 発着信中はラジオ・音楽を一時停止し、全回線が空いたら再開する
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private fun updatePlaybackForCall() {
        val busy = _channels.value.any { it.status != "IDLE" }
        // 防犯の見張りは通話中はマイクを通話に譲る
        com.radikkoplayer.security.SecurityWatch.updateListening()
        mainHandler.post {
            val pm = com.radikkoplayer.playback.PlaybackManager.getInstance(App.instance.applicationContext)
            if (busy) pm.pauseForCall() else pm.resumeAfterCall()
        }
    }

    // 登録状態の変化（code は SIP ステータスコード、text は表示用文字列）
    @JvmStatic
    fun onNativeRegState(code: Int, value: String) {
        // ネイティブからは「アカウント番号|状態」で来る
        val slot = value.substringBefore('|').toIntOrNull() ?: 0
        val text = value.substringAfter('|')
        Log.i(TAG, "reg state acc$slot $code: $text")
        setAccountStatus(slot, text)
        if (slot == 0) _status.value = text
        updateSipLineState()
    }

    // 再接続用（アカウントごと）
    private data class StoredAccount(val user: String, val pass: String, val domain: String, val authUser: String, val external: Boolean)
    private val lastAccounts = java.util.concurrent.ConcurrentHashMap<Int, StoredAccount>()


    private var initialized = false

    fun initialize(context: Context) {
        if (initialized) return
        db = CallDatabaseHelper(context)
        CallHistoryStore.init(context)
        GeoGate.init(context)
        SipTelecomBridge.register(context)
        applyOptions(SipSettingsStore.loadAdvanced(context))   // STUN・通信方式・ポートは初期化前に渡す
        HoldMusic.applyAll(context)
        EngageVoice.prepare(context)
        if (nativeInit()) {
            initialized = true
            MicGain.apply(context)
            _status.value = "初期化完了"
            updateSipLineState()
            startWatchdog()
            // ネットワークが戻ったか IP が変わったら、すぐ登録し直す（待っていると次の再試行まで最大30秒かかる）
            val reRegister = Runnable {
                if (lastAccounts.isNotEmpty()) {
                    Log.i(TAG, "network back / ip changed -> re-register")
                    _status.value = "再接続中..."
                    nativeHandleIpChange()
                }
            }
            com.radikkoplayer.NetworkMonitor.addListener { online ->
                if (online) {
                    mainHandler.removeCallbacks(reRegister)   // 復帰と IP の変化が続けて来たら 1 回にまとめる
                    mainHandler.postDelayed(reRegister, 1500)   // DHCP / 経路が落ち着くのを少し待つ
                } else {
                    _status.value = "ネット切断中"
                    updateSipLineState()
                }
            }
            // 保存済みの設定があれば起動時に自動登録（2つ目の番号も）
            _selectedAccount.value = context.getSharedPreferences("sip_connection", Context.MODE_PRIVATE).getInt("selected_account", 0)
            registerStored(context)
        } else {
            _status.value = "初期化失敗"
        }
    }


    internal fun applyOptions(adv: SipAdvancedSettings) =
        nativeSetOptions(adv.stun, adv.tcp, adv.randomPort, "", adv.proxy, adv.srtp)   // 認証IDは番号ごとに registerAccount で渡す

    /** 保存済みの設定で全部の回線を登録し直す（オフ・未入力の回線は外す） */
    fun registerStored(context: Context) {
        SipSettingsStore.loadLines(context).forEachIndexed { slot, line ->
            if (line.usable()) registerAccount(slot, line.user, line.password, line.registrar(), line.label, line.authUser, line.external)
            else unregisterAccount(slot)
        }
    }

    fun register(user: String, pass: String, domain: String) = registerAccount(0, user, pass, domain, "")

    // 国の確認待ちの回線（確かめられなかった時に後でやり直す）
    private val geoPending = java.util.concurrent.ConcurrentHashMap<Int, kotlinx.coroutines.Job>()

    fun registerAccount(slot: Int, user: String, pass: String, domain: String, label: String,
                        authUser: String = "", external: Boolean = false) {
        // 外部のサーバーは、日本の中で設定されたかを確かめてから登録する（GeoGate）
        geoPending.remove(slot)?.cancel()
        geoPending[slot] = scope.launch(Dispatchers.IO) {
            while (isActive) {
                when (GeoGate.check(user, domain)) {
                    GeoGate.Verdict.ALLOWED -> {
                        withContext(Dispatchers.Main) { doRegisterAccount(slot, user, pass, domain, label, authUser, external) }
                        break
                    }
                    // 理由は出さず、普通の接続失敗と同じ表示にする
                    GeoGate.Verdict.BLOCKED -> {
                        withContext(Dispatchers.Main) { showAccountFailure(slot, user, label) }
                        break
                    }
                    GeoGate.Verdict.UNKNOWN -> {
                        withContext(Dispatchers.Main) { showAccountFailure(slot, user, label) }
                        delay(60_000)
                    }
                }
            }
            geoPending.remove(slot, coroutineContext[kotlinx.coroutines.Job])
        }
    }

    private fun showAccountFailure(slot: Int, user: String, label: String) {
        // 前の設定で登録済みなら外す
        if (lastAccounts.remove(slot) != null) nativeUnregister(slot)
        val state = SipAccountState(slot, user, label.ifBlank { user }, "接続失敗")
        _accounts.value = (_accounts.value.filter { it.slot != slot } + state).sortedBy { it.slot }
        if (slot == 0) _status.value = "接続失敗"
        updateSipLineState()
    }

    private fun doRegisterAccount(slot: Int, user: String, pass: String, domain: String, label: String,
                                  authUser: String, external: Boolean) {
        lastAccounts[slot] = StoredAccount(user, pass, domain, authUser, external)
        val ok = nativeRegister(slot, user, pass, domain, authUser, external)
        val status = if (ok) "登録中..." else "接続失敗"
        val state = SipAccountState(slot, user, label.ifBlank { user }, status)
        _accounts.value = (_accounts.value.filter { it.slot != slot } + state).sortedBy { it.slot }
        if (slot == 0) _status.value = status
        if (_accounts.value.none { it.slot == _selectedAccount.value }) _selectedAccount.value = 0
        updateSipLineState()
    }

    private fun unregisterAccount(slot: Int) {
        geoPending.remove(slot)?.cancel()
        if (lastAccounts.remove(slot) == null && _accounts.value.none { it.slot == slot }) return
        nativeUnregister(slot)
        _accounts.value = _accounts.value.filter { it.slot != slot }
        if (_selectedAccount.value == slot) _selectedAccount.value = 0
        updateSipLineState()
    }

    fun unregister() {
        geoPending.values.forEach { it.cancel() }
        geoPending.clear()
        nativeUnregister(-1)
        lastAccounts.clear()
        _accounts.value = _accounts.value.map { it.copy(status = "未接続") }
        _status.value = "未接続"
        updateSipLineState()
    }


    fun destroy() {
        scope.cancel()
        nativeDestroy()
        _status.value = "未接続"
        updateSipLineState()
    }


    fun refreshStatus() {
        _status.value = nativeGetStatus()
        updateSipLineState()
    }


    /**
     * 5秒毎に状態を表示へ反映。登録失敗の再試行は pjsua 側(reg_retry_interval)に任せ、
     * トランスポート切断時だけアカウントを作り直す
     */
    private fun startWatchdog() {
        scope.launch {
            while (isActive) {
                delay(5_000)
                val s = nativeGetStatus()
                _status.value = s
                _accounts.value.forEach { acc ->
                    nativeGetAccountStatus(acc.slot).takeIf { it.isNotEmpty() }?.let { setAccountStatus(acc.slot, it) }
                }

                updateSipLineState()

                if (s.contains("切断") && lastAccounts.isNotEmpty()) {
                    Log.w(TAG, "Re-registering due to status: $s")
                    withContext(Dispatchers.Main) {
                        lastAccounts.forEach { (slot, a) -> nativeRegister(slot, a.user, a.pass, a.domain, a.authUser, a.external) }
                    }
                    _status.value = "再接続中..."
                    updateSipLineState()
                }
            }
        }
    }


    // ----------------------------------------
    // ★ 追加：PhoneUi が使うライン情報 Flow 更新
    // ----------------------------------------
    private fun updateSipLineState() {
        _lineStates.value = _accounts.value.map { SipLineState(number = it.label, status = it.status) }
    }


    // ----------------------------------------
    // ★ PhoneUi 用：デフォルト発信ライン（主アカウントのユーザー名）
    // ----------------------------------------
    fun defaultLineId(): String {
        return _accounts.value.firstOrNull { it.slot == 0 }?.user ?: ""
    }


    // JNI → Kotlin コールバック
    @JvmStatic
    fun onIncomingCall(number: String) {
        val ctx = App.instance.applicationContext
        handleIncomingNumber(number, ctx)
    }
    // ---- 通話録音 ----
    private val _recording = MutableStateFlow(false)
    private var recChannel = -1
    val recording = _recording.asStateFlow()

    /** 録音ファイルの保存先（PC からは Android/data/<applicationId>/files/CallRec に見える） */
    fun recordingDir(context: Context): java.io.File =
        java.io.File(context.getExternalFilesDir(null), "CallRec").apply { mkdirs() }

    fun startRecording() {
        if (activeChannel < 0) return
        val remote = _channels.value.firstOrNull { it.channel == activeChannel }?.remote.orEmpty()
        val number = CallHistoryStore.numberOf(remote).ifBlank { "call" }.replace(Regex("[^0-9A-Za-z+_-]"), "_")   // * や # は Windows のファイル名に使えない
        val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.JAPAN).format(java.util.Date())
        val file = java.io.File(recordingDir(App.instance.applicationContext), "${stamp}_$number.wav")
        _recording.value = nativeStartRecording(activeChannel, file.absolutePath)
        if (_recording.value) { recChannel = activeChannel; recFile = file }
        Log.i(TAG, "startRecording -> ${_recording.value} ${file.name}")
    }

    fun stopRecording() {
        nativeStopRecording()
        _recording.value = false
        recChannel = -1
        convertRecording()
    }

    // 録音が終わったら WAV を AAC(.m4a) へ変換する
    private var recFile: java.io.File? = null
    private fun convertRecording() {
        recFile?.let { RecordingConverter.convertLater(it) }
        recFile = null
    }

    fun toggleRecording() = if (_recording.value) stopRecording() else startRecording()
    fun rejectCall() {
        // 着信中なら拒否、それ以外（発信中・通話中）は切断
        val incoming = _channels.value.firstOrNull { it.status == "INCOMING" }?.channel
        when {
            incoming != null -> rejectChannel(incoming)
            activeChannel >= 0 -> nativeHangup(activeChannel)
        }
    }

    fun startNativeOutgoing(number: String): Int {
        val channel = _channels.value.firstOrNull { it.status == "IDLE" }?.channel ?: return -1
        val account = pendingOutgoingAccount
        if (!nativeMakeCall(channel, account, number)) return -1
        activeChannel = channel
        updateChannel(channel, "CALLING", number, account)
        updatePlaybackForCall()
        return channel
    }

    // 受話した時点で端末がまだ通話モードでないと、マイクが BT ヘッドセットにつながらない経路で開き、
    // 相手に声が届かない(11-09 13:13 に発生)。通話モードに変わったらマイクを開き直す。
    // モード変更の通知(addOnModeChangedListener)は Android 12 からなので、どの端末でも動くよう 0.2 秒ごとに見る。
    // 開き直しても、通話モードで自動的に切り替わる端末では一瞬途切れるだけ
    private var modeWaitUntil = 0L
    private val modeWatch = object : Runnable {
        override fun run() {
            val am = App.instance.getSystemService(android.media.AudioManager::class.java) ?: return
            val inCallMode = am.mode == android.media.AudioManager.MODE_IN_COMMUNICATION ||
                am.mode == android.media.AudioManager.MODE_IN_CALL
            when {
                _channels.value.none { it.status == "CONFIRMED" } -> Log.i(TAG, "call ended before call mode")
                inCallMode -> Log.i(TAG, "call mode reached (mode=${am.mode}) -> reopen sound ${nativeReopenSound()}")
                android.os.SystemClock.uptimeMillis() > modeWaitUntil -> Log.w(TAG, "call mode not reached, sound not reopened")
                else -> mainHandler.postDelayed(this, 200)
            }
        }
    }

    // 通話中にヘッドセット ⇔ スピーカーを切り替えた時、マイクが前の経路のまま残らないよう開き直す。
    // 切り替えの通知は続けて来ることがあるので、落ち着いてから1回だけ
    private val routeReopen = Runnable {
        if (_channels.value.any { it.status == "CONFIRMED" })
            Log.i(TAG, "route changed -> reopen sound ${nativeReopenSound()}")
    }

    fun reopenSoundForRouteChange() {
        mainHandler.removeCallbacks(routeReopen)
        mainHandler.postDelayed(routeReopen, 700)
    }

    // ヘッドセットと本体で同時に着信音を鳴らしている間、音声ドライバー(MediaTek)の出力先は両者の間を行き来している。
    // その途中で応答して通話の音を開くと、Android の記録はヘッドセットなのに本体のスピーカーから出たままになることがあった(11-24)。
    // 着信音を先に止め、出力先が落ち着いてから応答する
    fun answerChannel(channel: Int): Boolean {
        if (CallRinger.isDualRinging(channel)) {
            Log.i(TAG, "answer ch$channel: stop dual ring first, answer after the route settles")
            CallRinger.stop(channel)
            mainHandler.postDelayed({ answerNow(channel) }, 700)
            return true
        }
        return answerNow(channel)
    }

    private fun answerNow(channel: Int): Boolean {
        // ネイティブ側で通話中の回線は自動的に保留になる
        val other = activeChannel.takeIf { it >= 0 && it != channel }
        val am = App.instance.getSystemService(android.media.AudioManager::class.java)
        val answeredBeforeCallMode = am != null && am.mode != android.media.AudioManager.MODE_IN_COMMUNICATION &&
            am.mode != android.media.AudioManager.MODE_IN_CALL
        if (answeredBeforeCallMode) Log.i(TAG, "answer before call mode (mode=${am?.mode}) -> reopen sound when it changes")
        val ok = nativeAnswer(channel)
        if (ok) {
            CallRinger.stop(channel)
            IncomingCallNotifier.cancel(channel)
            other?.let { updateChannel(it, "HOLD"); SipTelecomBridge.setHeld(it, true) }
            activeChannel = channel
            updateChannel(channel, "CONFIRMED")
            if (answeredBeforeCallMode) {
                modeWaitUntil = android.os.SystemClock.uptimeMillis() + 10_000
                mainHandler.removeCallbacks(modeWatch)
                mainHandler.postDelayed(modeWatch, 200)
            }
        }
        return ok
    }

    /** キャッチホン: 指定回線を通話にし、もう一方の通話中回線を保留にする */
    fun switchToChannel(channel: Int) {
        val target = _channels.value.firstOrNull { it.channel == channel } ?: return
        when (target.status) {
            "INCOMING" -> answerChannel(channel)
            "HOLD" -> {
                if (activeChannel >= 0 && activeChannel != channel) {
                    if (nativeSetHold(activeChannel, true)) {
                        updateChannel(activeChannel, "HOLD")
                        SipTelecomBridge.setHeld(activeChannel, true)
                    }
                }
                if (nativeSetHold(channel, false)) {
                    activeChannel = channel
                    updateChannel(channel, "CONFIRMED")
                    SipTelecomBridge.setHeld(channel, false)
                }
            }
        }
    }

    fun rejectChannel(channel: Int) {
        CallRinger.stop(channel)
        IncomingCallNotifier.cancel(channel)
        nativeReject(channel)
    }
    fun hangupChannel(channel: Int) = nativeHangup(channel)
    fun setChannelHold(channel: Int, hold: Boolean): Boolean = nativeSetHold(channel, hold)
    // ====== UI Navigation Hooks (あとで画面が実装されたら書き換える) ======

    fun openCallManagement() {
        Log.i(TAG, "openCallManagement() called - TODO: implement navigation")
    }

    fun openContacts() {
        Log.i(TAG, "openContacts() called - TODO: implement navigation")
    }

    fun openRecordings() {
        Log.i(TAG, "openRecordings() called - TODO: implement navigation")
    }

    fun openSipSettings() {
        Log.i(TAG, "openSipSettings() called - TODO: implement navigation")
    }

    fun sendDtmf(lineId: Int, digit: String) {
        Log.i("SipManager", "DTMF send request: line=$lineId digit=$digit")
        if (activeChannel >= 0) nativeSendDtmf(activeChannel, digit)
    }

    // ダミー: 登録する関数
    fun nativeRegisterAccount(user: String, pass: String, domain: String): Int {
        // 実際は PJSIP でアカウントID が返る
        return user.hashCode() and 0xFFFF
    }

    // ダミー: DTMF送信
    fun debugSendDtmf(accId: Int, digit: String) {
        println("DTMF [$digit] → AccountID[$accId]")
    }

    private val accountMap = mutableMapOf<String, Int>()
    // 例:  "6001" → 0,  "6002" → 1

    fun registerLine(number: String, user: String, pass: String, domain: String) {
        val accId = nativeRegisterAccount(user, pass, domain)
        accountMap[number] = accId
    }

    fun sendDtmf(number: String, digit: String) {
        val channel = if (activeChannel >= 0) activeChannel else return
        nativeSendDtmf(channel, digit)
    }

    // 発信は Telecom 経由（SipConnectionService.onCreateOutgoingConnection → startNativeOutgoing）
    // 発信番号は選択中のアカウント（番号ボタン）。account を渡せばその番号から
    /**
     * 履歴からかけ直す: その相手と最後に話した回線（着信なら受けた回線）から発信する。
     * 例えば 1002 宛ての着信には 1002 から、Linhome で受けた相手には Linhome の回線から。わからなければ選んでいる回線
     */
    fun callBack(lineId: String, number: String) {
        val label = CallHistoryStore.lastLineOf(number)
        val account = _accounts.value.firstOrNull { label != null && it.label == label }?.slot ?: _selectedAccount.value
        makeCall(lineId, number, account)
    }

    fun makeCall(lineId: String, number: String, selected: Int = _selectedAccount.value) {
        android.util.Log.i("SipManager", "📞 makeCall line=$lineId account=$selected number=$number")
        if (number.isBlank()) return
        // 名前（yourname@sip.linphone.org など）宛ては、外部の IP 電話サービスの回線からしかかからない。
        // 選んでいる回線が宅内（FreePBX・ひかり電話ルーター）なら、外部の回線に切り替えて発信する
        val isSipName = '@' in number || number.any { it.isLetter() }
        val account = if (isSipName && lastAccounts[selected]?.external != true)
            lastAccounts.entries.filter { it.value.external }.minByOrNull { it.key }?.key ?: selected
        else selected
        pendingOutgoingAccount = account
        CallHistoryStore.add(number, "out", accountLabel(account))
        // 「Engage.」を言い終えてから発信（先に発信すると通話の音声経路に切り替わって声が途切れる）
        EngageVoice.play(App.instance.applicationContext) {
            pendingOutgoingAccount = account
            SipTelecomBridge.placeOutgoing(App.instance.applicationContext, number)
        }
    }

    // 呼出中・通話中なら切断、着信中なら拒否（通話中の回線が無ければ保留中の回線を切る）
    fun hangup() {
        android.util.Log.i("SipManager", "📴 hangup")
        val incoming = _channels.value.firstOrNull { it.status == "INCOMING" }?.channel
        val held = _channels.value.firstOrNull { it.status == "HOLD" }?.channel
        when {
            activeChannel >= 0 -> nativeHangup(activeChannel)
            incoming != null -> rejectChannel(incoming)
            held != null -> nativeHangup(held)
        }
    }

    fun openCallback() {
        android.util.Log.i("SipManager", "📴 hangup")
        // TODO
    }

    fun toggleHold() {
        if (activeChannel < 0) return
        val held = _channels.value.first { it.channel == activeChannel }.status == "HOLD"
        if (nativeSetHold(activeChannel, !held)) {
            updateChannel(activeChannel, if (held) "CONFIRMED" else "HOLD")
        }
        android.util.Log.i("SipManager", "📴 hangup")
        // TODO
    }

    fun toggleSpeaker() {
        android.util.Log.i("SipManager", "🔊 toggleSpeaker")
        SipTelecomBridge.toggleSpeaker()
    }

    // ★ UI が使う：「選択中の発信番号を取得」
    fun selectedOutgoingNumber(): String = accountLabel(_selectedAccount.value)

    // ★ UI が使う：「指定した番号（表示名）の SIP 接続ステータスを取得」
    fun isLineConnected(label: String): Boolean =
        _accounts.value.any { it.label == label && it.status == "接続中" }

    // 「現在選択中の番号が接続中か？」
    fun isSelectedLineConnected(): Boolean =
        _accounts.value.any { it.slot == _selectedAccount.value && it.status == "接続中" }

    // ここに native コールバックから lineStatusMap を更新する処理を後で足していく想定

}


/*
val sip = SipService()
sip.start(
    user = "6001",
    password = "6001",
    domain = "192.168.1.10",   // FreePBXサーバIP
    proxy = null
)
*/

/**
 * Unified PJSIP manager (init, register, status)
 *  - Single-file structure for clarity during early development
 */
/*
object SipManager {
    private const val TAG = "SipManager"
    private lateinit var db: CallDatabaseHelper

    init {
        try {
            System.loadLibrary("pjsip_jni") // or "pjsua2"
            Log.i(TAG, "PJSIP lib loaded")
        } catch (e: UnsatisfiedLinkError) {
            Log.e(TAG, "Failed to load pjsua lib", e)
        }
    }

    // JNI
    external fun nativeInit(): Boolean
    external fun nativeRegister(user: String, pass: String, domain: String): Boolean
    external fun nativeUnregister()
    external fun nativeGetStatus(): String
    external fun nativeDestroy()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _status = MutableStateFlow("未接続")
    val status = _status.asStateFlow()

    // 再接続で使う
    private var lastUser = ""
    private var lastPass = ""
    private var lastDomain = ""

    fun initialize(context: Context) {
        db = CallDatabaseHelper(context)
        if (nativeInit()) {
            _status.value = "初期化完了"
            startWatchdog()
        } else {
            _status.value = "初期化失敗"
        }
    }

    fun register(user: String, pass: String, domain: String) {
        lastUser = user; lastPass = pass; lastDomain = domain
        val ok = nativeRegister(user, pass, domain)
        _status.value = if (ok) "登録中..." else "接続失敗"
    }

    fun unregister() {
        nativeUnregister()
        _status.value = "未接続"
    }

    fun destroy() {
        scope.cancel()
        nativeDestroy()
        _status.value = "未接続"
    }

    fun refreshStatus() {
        _status.value = nativeGetStatus()
    }

    /** 15〜20秒毎に状態ポーリング → 切断/未接続なら再登録 */
    private fun startWatchdog() {
        scope.launch {
            while (isActive) {
                delay(20_000)
                val s = nativeGetStatus()
                _status.value = s
                if ((s.contains("切断") || s.contains("未接続")) &&
                    lastUser.isNotEmpty() && lastDomain.isNotEmpty()
                ) {
                    Log.w(TAG, "Re-registering due to status: $s")
                    nativeRegister(lastUser, lastPass, lastDomain)
                    _status.value = "再接続中..."
                }
            }
        }
    }

    // 着信コールバック (JNI → Kotlin)
    @JvmStatic
    fun onIncomingCall(number: String) {
        val ctx = App.instance.applicationContext
        handleIncomingNumber(number, ctx)
    }
/*
    private fun showPopup(number: String, isSpam: Boolean) {
        val ctx = App.instance.applicationContext
        val popup = PopupManager()
        popup.showIncomingInfo(ctx, number, "調査中...", 0)
    }
*/
}
*/
/*
3) 使い方（メイン画面の例）
kotlin
コードをコピーする
// 初期化（Activity onCreate 等）
SipManager.initialize(this)

// 接続ボタン
Button(onClick = { SipManager.register("6001", "6001pass", "192.168.1.10") }) {
    Text("FreePBXに接続")
}

// ステータス表示（Compose）
val status by SipManager.status.collectAsState()
Text(
text = "SIP状態: $status",
color = when {
    status.contains("接続中") -> Color.Green
    status.contains("再接続") || status.contains("登録中") -> Color(0xFFFFC107) // Amber
    status.contains("失敗") -> Color.Red
    else -> Color.LightGray
}
)


// /*
class `SipManager.kt` : Account() {
    private val TAG = "SipService"
    private var endpoint: Endpoint? = null
    private var account: `SipManager.kt`? = null

    fun start(
        user: String,
        password: String,
        domain: String,
        proxy: String? = null,
        transportType: pjsip_transport_type_e = pjsip_transport_type_e.PJSIP_TRANSPORT_UDP
    ) {
        Log.i(TAG, "Initializing pjsua2...")

        endpoint = Endpoint()
        endpoint!!.libCreate()

        val epConfig = EpConfig()
        epConfig.logConfig.level = 4
        epConfig.logConfig.consoleLevel = 4
        endpoint!!.libInit(epConfig)

        // Transport (UDP or TCP)
        val tcfg = TransportConfig()
        tcfg.port = 5060
        endpoint!!.transportCreate(transportType, tcfg)

        endpoint!!.libStart()
        Log.i(TAG, "PJSIP started")

        // Account Config
        val accCfg = AccountConfig()
        accCfg.idUri = "sip:$user@$domain"
        accCfg.regConfig.registrarUri = "sip:$domain"
        accCfg.sipConfig.authCreds.add(AuthCredInfo("digest", "*", user, 0, password))
        accCfg.regConfig.timeoutSec = 300
        accCfg.regConfig.retryIntervalSec = 300

        // Optional proxy (FreePBXは不要なことが多い)
        proxy?.let {
            val proxyList = StringVector()
            proxyList.add("sip:$it")
            accCfg.sipConfig.proxies = proxyList
        }

        account = object : `SipManager.kt`() {
            override fun onRegState(prm: OnRegStateParam?) {
                val code = prm?.code ?: 0
                val reason = prm?.reason ?: ""
                val active = this.info().regIsActive
                Log.i(TAG, "Registration state: code=$code, active=$active, reason=$reason")
            }
        }
        account!!.create(accCfg)
        Log.i(TAG, "Account created: ${accCfg.idUri}")
    }

    fun stop() {
        Log.i(TAG, "Stopping pjsip...")
        try {
            account?.delete()
            endpoint?.libDestroy()
            endpoint = null
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping", e)
        }
    }
}
// */
*/
