package com.radikkoplayer

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address

/**
 * ネットワークの切断／復帰を見張る
 * - 復帰したら登録済みの処理（SIP 再登録、天気・HA・レーダーの再取得など）をすぐ呼ぶ
 * - つながったまま IP アドレスだけ変わった時（固定 IP への変更など）も、復帰と同じ処理を呼ぶ
 * - 画面には online を表示（切断中の表示）
 * - Wi-Fi の省電力を抑える WifiLock も持つ（壁掛けで給電している前提。
 *   「無通信による切断」をルーターにされにくくする）
 */
object NetworkMonitor {
    private const val TAG = "NetworkMonitor"

    private val _online = MutableStateFlow(true)
    val online = _online.asStateFlow()

    private val listeners = mutableListOf<(Boolean) -> Unit>()
    private var started = false
    private var wifiLock: WifiManager.WifiLock? = null
    private val ipWatch = IpChangeWatch()

    /** 復帰・切断のたびに呼ばれる処理を登録（true = 復帰、または IP アドレスの変化） */
    fun addListener(listener: (Boolean) -> Unit) = synchronized(listeners) { listeners += listener }

    fun start(context: Context) {
        if (started) return
        started = true
        val cm = context.getSystemService(ConnectivityManager::class.java)
        _online.value = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = changed(true, "available $network")
            override fun onLost(network: Network) = changed(false, "lost $network")
            // 切断も復帰も来ないまま IP だけ変わることがある。放っておくと SIP が古い IP で登録されたままになり、着信が届かない
            override fun onLinkPropertiesChanged(network: Network, link: LinkProperties) {
                val ip = link.linkAddresses.map { it.address }
                    .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress
                if (ipWatch.changed(ip) && _online.value) {
                    Log.i(TAG, "ip address changed")
                    notifyListeners(true)
                }
            }
        })

        // Wi-Fi の省電力（スリープ）を抑える
        runCatching {
            val wm = context.applicationContext.getSystemService(WifiManager::class.java)
            wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "WallAssistant").apply {
                setReferenceCounted(false)
                acquire()
            }
        }.onFailure { Log.w(TAG, "wifi lock failed: ${it.message}") }
    }

    private fun changed(isOnline: Boolean, why: String) {
        if (_online.value == isOnline) return
        _online.value = isOnline
        Log.i(TAG, if (isOnline) "network back ($why)" else "network lost ($why)")
        notifyListeners(isOnline)
    }

    private fun notifyListeners(isOnline: Boolean) {
        val copy = synchronized(listeners) { listeners.toList() }
        copy.forEach { runCatching { it(isOnline) }.onFailure { e -> Log.w(TAG, "listener failed", e) } }
    }
}

/** IPv4 アドレスが前と変わったかを見る。最初の 1 回と、アドレスが無い間（切り替えの途中）は変化とみなさない */
internal class IpChangeWatch {
    private var last: String? = null

    fun changed(ip: String?): Boolean {
        if (ip == null) return false
        val before = last
        last = ip
        return before != null && before != ip
    }
}
