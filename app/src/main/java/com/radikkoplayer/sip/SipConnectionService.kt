package com.radikkoplayer.sip

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.OutcomeReceiver
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.CallEndpointException
import android.telecom.Connection
import android.telecom.ConnectionRequest
import android.telecom.ConnectionService
import android.telecom.DisconnectCause
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val ACCOUNT_ID = "radikko-sip"
private const val EXTRA_CHANNEL = "com.radikkoplayer.sip.CHANNEL"
private const val EXTRA_REMOTE = "com.radikkoplayer.sip.REMOTE"
private const val EXTRA_BUTTON_TEST = "com.radikkoplayer.sip.BUTTON_TEST"

object SipTelecomBridge {
    private const val TAG = "SipTelecom"

    // チャンネル番号 → Telecom の Connection（PJSIP 側の状態変化を Telecom へ伝えるため）
    private val connections = ConcurrentHashMap<Int, Connection>()

    internal fun attach(channel: Int, connection: Connection) { connections[channel] = connection }
    internal fun detach(channel: Int, connection: Connection) { connections.remove(channel, connection) }

    // スピーカー切替（通話中の全 Connection に適用）
    fun toggleSpeaker() {
        connections.values.forEach { (it as? SipTelecomConnection)?.toggleSpeaker() }
    }

    // 電話画面の切り替えボタンの表示用: 今の出力先（CallEndpoint.TYPE_*、通話していなければ null）と、
    // ヘッドセット（Bluetooth・有線）を選べるか
    private val _routeType = MutableStateFlow<Int?>(null)
    val routeType = _routeType.asStateFlow()
    private val _headsetAvailable = MutableStateFlow(false)
    val headsetAvailable = _headsetAvailable.asStateFlow()

    internal fun publishRoute(type: Int?, headset: Boolean) {
        _routeType.value = type
        _headsetAvailable.value = headset
    }

    // アプリ側で保留・保留解除した時に Telecom の状態も合わせる
    fun setHeld(channel: Int, held: Boolean) {
        connections[channel]?.let { if (held) it.setOnHold() else it.setActive() }
    }

    fun onNativeCallState(channel: Int, state: String) {
        val connection = connections[channel] ?: return
        Log.i(TAG, "ch$channel $state -> telecom")
        when (state) {
            "CONFIRMED" -> connection.setActive()
            "DISCONNECTED" -> {
                // 相手側で切れた / 着信が取り消された
                val cause = if (connection.state == Connection.STATE_RINGING) DisconnectCause.MISSED
                            else DisconnectCause.REMOTE
                connection.setDisconnected(DisconnectCause(cause))
                connection.destroy()
                connections.remove(channel)
            }
        }
    }

    private fun handle(context: Context) = PhoneAccountHandle(
        ComponentName(context, SipConnectionService::class.java),
        ACCOUNT_ID
    )

    fun register(context: Context) {
        val telecom = context.getSystemService(TelecomManager::class.java)
        val account = PhoneAccount.builder(handle(context), "ウォールアシスタント")
            .setCapabilities(PhoneAccount.CAPABILITY_SELF_MANAGED)
            .setSupportedUriSchemes(listOf(PhoneAccount.SCHEME_SIP, PhoneAccount.SCHEME_TEL))
            .build()
        telecom.registerPhoneAccount(account)
    }

    fun reportIncoming(context: Context, channel: Int, remote: String) {
        val extras = Bundle().apply {
            putInt(EXTRA_CHANNEL, channel)
            putString(EXTRA_REMOTE, remote)
        }
        context.getSystemService(TelecomManager::class.java)
            .addNewIncomingCall(handle(context), extras)
    }

    // ヘッドセットのボタンテスト用の擬似着信（SIP の回線は使わない）
    fun reportButtonTest(context: Context) {
        val extras = Bundle().apply { putBoolean(EXTRA_BUTTON_TEST, true) }
        context.getSystemService(TelecomManager::class.java)
            .addNewIncomingCall(handle(context), extras)
    }

    fun placeOutgoing(context: Context, remote: String) {
        val extras = Bundle().apply {
            putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, handle(context))
        }
        context.getSystemService(TelecomManager::class.java)
            .placeCall(Uri.fromParts(PhoneAccount.SCHEME_SIP, remote, null), extras)
    }
}

class SipConnectionService : ConnectionService() {
    override fun onCreateIncomingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest
    ): Connection {
        if (request.extras.getBoolean(EXTRA_BUTTON_TEST)) {
            return ButtonTestConnection().apply {
                setCallerDisplayName("ボタンテスト", TelecomManager.PRESENTATION_ALLOWED)
                setRinging()
                HeadsetButtonTest.attach(this)
            }
        }
        val channel = request.extras.getInt(EXTRA_CHANNEL, -1)
        val remote = request.extras.getString(EXTRA_REMOTE).orEmpty()
        return SipTelecomConnection(channel).apply {
            setAddress(Uri.parse(remote), TelecomManager.PRESENTATION_ALLOWED)
            setCallerDisplayName(remote, TelecomManager.PRESENTATION_ALLOWED)
            setRinging()
        }
    }

    override fun onCreateOutgoingConnection(
        connectionManagerPhoneAccount: PhoneAccountHandle?,
        request: ConnectionRequest
    ): Connection {
        val remote = request.address?.schemeSpecificPart.orEmpty()
        val channel = SipManager.startNativeOutgoing(remote)
        if (channel < 0) return Connection.createFailedConnection(DisconnectCause(DisconnectCause.ERROR))
        return SipTelecomConnection(channel).apply {
            setAddress(request.address, TelecomManager.PRESENTATION_ALLOWED)
            setDialing()
        }
    }
}

internal open class SipTelecomConnection(private val channel: Int) : Connection() {
    init {
        connectionProperties = PROPERTY_SELF_MANAGED
        connectionCapabilities = CAPABILITY_SUPPORT_HOLD or CAPABILITY_HOLD
        audioModeIsVoip = true
        SipTelecomBridge.attach(channel, this)
    }

    override fun onStateChanged(state: Int) {
        if (state == STATE_DISCONNECTED) {
            SipTelecomBridge.detach(channel, this)
            SipTelecomBridge.publishRoute(null, false)
        }
        // 応答した時にも、ヘッドセットに向いているかを確かめ直す
        if (state == STATE_ACTIVE && !userChoseRoute) applyPreferredRoute()
    }

    // ---- 音声出力先 ----
    // タブレットは既定ルートが「受話口」になり実質聞こえないので、
    // Bluetooth ヘッドセットがあればそれ、無ければスピーカーを選ぶ
    private var endpoints: List<CallEndpoint> = emptyList()
    private var current: CallEndpoint? = null
    private var userChoseRoute = false
    // ヘッドセットの音の経路(SCO)がつながらず Telecom がスピーカー等へ戻した時に、ヘッドセットへ戻す回数の上限
    // （つながらないヘッドセットとの間で行ったり来たりし続けないように）
    private var autoRetries = 0

    private fun headsetEndpoint() =
        endpoints.firstOrNull { it.endpointType == CallEndpoint.TYPE_BLUETOOTH }
            ?: endpoints.firstOrNull { it.endpointType == CallEndpoint.TYPE_WIRED_HEADSET }

    private fun isHeadset(e: CallEndpoint?) =
        e?.endpointType == CallEndpoint.TYPE_BLUETOOTH || e?.endpointType == CallEndpoint.TYPE_WIRED_HEADSET

    private fun publish() = SipTelecomBridge.publishRoute(current?.endpointType, headsetEndpoint() != null)

    override fun onAvailableCallEndpointsChanged(availableEndpoints: List<CallEndpoint>) {
        val hadHeadset = headsetEndpoint() != null
        endpoints = availableEndpoints
        Log.i("SipTelecom", "endpoints: " + availableEndpoints.joinToString { "${it.endpointType}:${it.endpointName}" })
        // 通話中にヘッドセットがつながったら、スピーカーを選んでいてもヘッドセットへ移す
        if (!hadHeadset && headsetEndpoint() != null) { userChoseRoute = false; autoRetries = 0 }
        if (!userChoseRoute) applyPreferredRoute()
        publish()
    }

    override fun onCallEndpointChanged(callEndpoint: CallEndpoint) {
        val before = current
        current = callEndpoint
        Log.i("SipTelecom", "endpoint now ${callEndpoint.endpointType}:${callEndpoint.endpointName}")
        publish()
        if (!userChoseRoute) {
            when {
                callEndpoint.endpointType == CallEndpoint.TYPE_EARPIECE -> applyPreferredRoute()
                // 自分で選んでいないのにヘッドセット以外へ移った（SCO の失敗など）→ 何回かはヘッドセットへ戻す
                !isHeadset(callEndpoint) && headsetEndpoint() != null && autoRetries < 3 -> {
                    autoRetries++
                    Log.w("SipTelecom", "moved off headset without user choice -> retry $autoRetries")
                    applyPreferredRoute()
                }
            }
        }
        // 通話中に出力先の種類が変わったら、マイクも合わせて開き直す（マイクは開いた時の経路のままのことがある）
        if (state == STATE_ACTIVE && before != null && before.endpointType != callEndpoint.endpointType)
            SipManager.reopenSoundForRouteChange()
    }

    private fun applyPreferredRoute() {
        val target = headsetEndpoint()
            ?: endpoints.firstOrNull { it.endpointType == CallEndpoint.TYPE_SPEAKER }
            ?: return
        changeEndpoint(target)
    }

    private fun changeEndpoint(target: CallEndpoint) {
        if (current?.identifier == target.identifier) return
        requestCallEndpointChange(target, { it.run() }, object : OutcomeReceiver<Void, CallEndpointException> {
            override fun onResult(result: Void?) { Log.i("SipTelecom", "route -> ${target.endpointName}") }
            override fun onError(error: CallEndpointException) { Log.w("SipTelecom", "route change failed", error) }
        })
    }

    // 電話画面のボタン: ヘッドセット ⇔ タブレットのスピーカー
    // （受話口はタブレットでは聞こえないので選ばない。ヘッドセットが無ければスピーカーのまま）
    fun toggleSpeaker() {
        val target = if (isHeadset(current)) {
            endpoints.firstOrNull { it.endpointType == CallEndpoint.TYPE_SPEAKER }
        } else {
            headsetEndpoint() ?: endpoints.firstOrNull { it.endpointType == CallEndpoint.TYPE_SPEAKER }
        }
        Log.i("SipTelecom", "user route -> ${target?.endpointType}:${target?.endpointName}")
        userChoseRoute = true
        autoRetries = 0
        target?.let(::changeEndpoint)
    }

    // 自己管理型の着信は表示をアプリが受け持つ（画面が裏なら応答／拒否付きの通知を出す）
    override fun onShowIncomingCallUi() {
        val remote = SipManager.channels.value.firstOrNull { it.channel == channel }?.remote.orEmpty()
        IncomingCallNotifier.show(channel, remote)
    }

    override fun onAnswer() {
        if (SipManager.answerChannel(channel)) setActive()
    }

    override fun onReject() {
        SipManager.rejectChannel(channel)
        setDisconnected(DisconnectCause(DisconnectCause.REJECTED))
        destroy()
    }

    override fun onDisconnect() {
        SipManager.hangupChannel(channel)
        setDisconnected(DisconnectCause(DisconnectCause.LOCAL))
        destroy()
    }

    override fun onHold() {
        if (SipManager.setChannelHold(channel, true)) setOnHold()
    }

    override fun onUnhold() {
        if (SipManager.setChannelHold(channel, false)) setActive()
    }
}
