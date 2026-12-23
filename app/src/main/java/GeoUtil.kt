// GeoUtil.kt
//package your.pkg.geo
package com.radikkoplayer.data.weather

import android.content.Context
import android.location.Address
import android.location.Geocoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.plus
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.ranges.contains
//import android.location.Address  // ✅ これを明示
//import android.location.Address
//import android.location.Geocoder
import android.os.Build
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
//import kotlinx.coroutines.Dispatchers
import kotlin.coroutines.resume


data class JpPlace(
    val prefecture: String?,     // 例: 東京都 / 北海道 / 大阪府 / 京都府
    val municipality: String?,   // 例: 新宿区 / 横浜市西区 / 秦野市 / 南富良野町
    val city: String?,           // 例: 横浜市 / 札幌市 / 秦野市
    val ward: String?,           // 例: 西区 / 中央区（あれば）
    val town: String?            // 例: 〇〇町/△△丁目（あれば）
)

suspend fun reversePrefAndMunicipality(
    context: Context,
    lat: Double,
    lon: Double
): JpPlace? = withContext(Dispatchers.IO) {

    val geocoder = Geocoder(context, Locale.JAPAN)

    val results: List<Address> = try {
        if (Build.VERSION.SDK_INT >= 33) {
            suspendCancellableCoroutine { cont ->
                geocoder.getFromLocation(lat, lon, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) {
                        cont.resume(addresses)
                    }
                    override fun onError(errorMessage: String?) {
                        cont.resume(emptyList())
                    }
                })
            }
        } else {
            @Suppress("DEPRECATION")
            geocoder.getFromLocation(lat, lon, 1) ?: emptyList()
        }
    } catch (_: Exception) { emptyList() }

    val a = results.firstOrNull() ?: return@withContext null

    JpPlace(
        prefecture = a.adminArea,
        municipality = a.locality ?: a.subAdminArea,
        city = a.subAdminArea,
        ward = a.subLocality,
        town = a.thoroughfare ?: a.subThoroughfare
    )
}

