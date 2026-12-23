package com.radikkoplayer.climate

import android.content.Context
import com.radikkoplayer.data.weather.HomeAssistant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** エアコンへの指示 */
enum class AcAction(val label: String) { COOL("冷房"), HEAT("暖房"), OFF("停止") }

/**
 * エアコンを操作する方法・温度を測る方法の差し替え口
 * 今は Home Assistant 経由だけ。HA の無い人向けに、ラトックへ直接・Nature Remo・SwitchBot を足せるようにしておく
 */
interface ClimateBackend {
    /** 部屋の温度（℃）。読めなければ null */
    suspend fun temperature(context: Context, room: RoomClimate): Double?
    /** 部屋の明るさ（lx）。読めなければ null（照明が点いたかの確認用） */
    suspend fun light(context: Context, room: RoomClimate): Double?
    /** エアコンに指示を送る。送れたら true（エアコンが受け取ったかは温度の変化で確かめる） */
    suspend fun send(context: Context, room: RoomClimate, action: AcAction): Boolean

    companion object {
        fun of(kind: String): ClimateBackend = when (kind) {
            else -> HomeAssistantClimate
        }
    }
}

/** Home Assistant 経由: 温度・明るさはセンサー、操作はスクリプトの実行 */
object HomeAssistantClimate : ClimateBackend {
    override suspend fun temperature(context: Context, room: RoomClimate): Double? =
        read(context, room.tempEntity)

    override suspend fun light(context: Context, room: RoomClimate): Double? =
        read(context, room.lightEntity)

    override suspend fun send(context: Context, room: RoomClimate, action: AcAction): Boolean {
        val script = when (action) {
            AcAction.COOL -> room.coolScript
            AcAction.HEAT -> room.heatScript
            AcAction.OFF -> room.offScript
        }
        if (script.isBlank()) return false
        return withContext(Dispatchers.IO) {
            HomeAssistant.callService(context, "script", "turn_on", JSONObject().put("entity_id", script))
        }
    }

    private suspend fun read(context: Context, entity: String): Double? =
        if (entity.isBlank()) null else withContext(Dispatchers.IO) { HomeAssistant.readState(context, entity) }
}
