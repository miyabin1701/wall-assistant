package com.radikkoplayer


interface SimplePlugin {
    /** プラグイン固有のID 例: "radio" */
    val id: String

    /** 終了処理（スレッド・コルーチンなど停止） */
    fun onUnload()
}

object PluginManager {

    private val pluginList = mutableListOf<SimplePlugin>()

    fun register(plugin: SimplePlugin) {
        pluginList += plugin
    }

    fun unloadAll() {
        pluginList.forEach { plugin ->
            try {
                plugin.onUnload()
            } catch (_: Exception) {}
        }
    }
}
