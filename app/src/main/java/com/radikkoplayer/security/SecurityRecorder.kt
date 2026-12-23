package com.radikkoplayer.security

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 検知したらタブレットのカメラ（部屋を向いている前面カメラ、無ければ背面）で録画する
 * 画面の有無に関係なく撮れるよう、録画の間だけ「常に動いている」ライフサイクルにカメラをつなぐ
 */
object SecurityRecorder {
    private const val TAG = "SecurityRecorder"
    private val main = Handler(Looper.getMainLooper())
    private var recording: Recording? = null
    private var owner: RecordingOwner? = null

    fun dir(context: Context): File = File(context.getExternalFilesDir(null), "SecurityRec").apply { mkdirs() }

    fun permitted(context: Context) =
        context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private class RecordingOwner : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry
    }

    /** 録画を始める（録画中なら何もしない）。終わったら onDone(ファイル) */
    @SuppressLint("MissingPermission")
    fun start(context: Context, seconds: Int, onDone: (File?) -> Unit) = main.post {
        if (recording != null) return@post
        if (!permitted(context)) { Log.w(TAG, "no camera permission"); onDone(null); return@post }
        val app = context.applicationContext
        val future = ProcessCameraProvider.getInstance(app)
        future.addListener({
            runCatching {
                val provider = future.get()
                val recorder = Recorder.Builder()
                    .setQualitySelector(QualitySelector.from(Quality.HD, FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)))
                    .build()
                val capture = VideoCapture.withOutput(recorder)
                val lifecycleOwner = RecordingOwner().also { owner = it }
                lifecycleOwner.registry.currentState = Lifecycle.State.RESUMED
                val selector = if (provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)) CameraSelector.DEFAULT_FRONT_CAMERA
                               else CameraSelector.DEFAULT_BACK_CAMERA
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, selector, capture)

                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.JAPAN).format(Date())
                val file = File(dir(app), "$stamp.mp4")
                val pending = capture.output.prepareRecording(app, FileOutputOptions.Builder(file).build())
                val withAudio = app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                recording = (if (withAudio) pending.withAudioEnabled() else pending)
                    .start(ContextCompat.getMainExecutor(app)) { event ->
                        if (event is VideoRecordEvent.Finalize) {
                            val ok = !event.hasError()
                            Log.i(TAG, "recorded ${file.name} ok=$ok err=${event.error}")
                            recording = null
                            lifecycleOwner.registry.currentState = Lifecycle.State.DESTROYED
                            provider.unbind(capture)
                            owner = null
                            onDone(if (ok || file.length() > 0) file else null)
                        }
                    }
                Log.i(TAG, "recording ${file.name} for ${seconds}s")
                main.postDelayed({ stop() }, seconds * 1000L)
            }.onFailure {
                Log.w(TAG, "record failed", it)
                recording = null
                onDone(null)
            }
        }, ContextCompat.getMainExecutor(app))
    }

    fun stop() = main.post { recording?.stop() }

    /** 録画ファイルの一覧（新しい順） */
    fun list(context: Context): List<File> =
        dir(context).listFiles { f -> f.extension == "mp4" }?.sortedByDescending { it.name }.orEmpty()
}
