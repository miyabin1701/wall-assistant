// NormalPlaybackPane.kt
package com.radikkoplayer.ui

import android.content.Context
import kotlinx.coroutines.launch
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.combinedClickable
//import androidx.compose.material.icons.Icons
//import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import com.radikkoplayer.settings.ConfigManager
import com.radikkoplayer.settings.SettingsData
import com.radikkoplayer.playback.PlaybackManager
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
// --- Android 標準 ---
//import android.content.Context
//import android.net.Uri
//import android.util.Log

// --- Kotlin コルーチン ---
//import kotlinx.coroutines.CoroutineScope
//import kotlinx.coroutines.Dispatchers
//import kotlinx.coroutines.Job
//import kotlinx.coroutines.delay
//import kotlinx.coroutines.isActive
//import kotlinx.coroutines.launch

// --- Kotlin 標準関数 ---
//import kotlin.math.max

// --- ExoPlayer ---
//import androidx.media3.common.MediaItem
//import androidx.media3.exoplayer.ExoPlayer

// --- Google Cast SDK ---
//import com.google.android.gms.cast.MediaInfo
//import com.google.android.gms.cast.MediaStatus
//import com.google.android.gms.cast.framework.CastContext
//import com.google.android.gms.cast.framework.CastSession
//import com.google.android.gms.cast.framework.media.MediaLoadRequestData
//import com.google.android.gms.cast.framework.media.RemoteMediaClient
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.radikkoplayer.SimplePlugin
import com.radikkoplayer.phone.PhoneSideButton
import com.radikkoplayer.playback.PlaybackManager.Companion.RADIO_SRC
import com.radikkoplayer.phone.LcarsJointShape
import com.radikkoplayer.phone.LcarsTopJointShape
import com.radikkoplayer.phone.LcarsDivider
// ★ フォルダー選択に必要
import androidx.activity.compose.rememberLauncherForActivityResult
//import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.ActivityResultLauncher
import android.content.Intent
import android.provider.MediaStore
import java.io.File


// ★ Uri のため
//import android.net.Uri

data class NormalPlaybackState(
    val isPlaying: Boolean = false,
    val random: Boolean = false,
    val loop: Boolean = false,

    // 参照フォルダー関連
    val referenceFolderUri: String? = null,
//    val referenceFolderHistory: MutableList<String> = mutableListOf(),
    val referenceFolderHistory: List<String> = emptyList(),
    val referenceFiles: List<String> = emptyList(),   // ★追加
)


class NormalPlaybackScreen : SimplePlugin {

    override val id = "normal"

    override fun onUnload() {
        // スレッド停止など
    }
}


@Composable
fun NormalPlaybackPane(
    playbackManager: PlaybackManager,
    onUserInteraction: () -> Unit
    // TODO: 後で ViewModel や状態クラスに差し替え
) {
    // 仮状態（まずは見た目だけ）
    var folderPath by remember { mutableStateOf("/storage/emulated/0/Music/Hyakunin") }
    val dummyPlaylist = remember {
        listOf(
            "001_きみがため…",
            "002_しのぶれど…",
            "003_ちはやぶる…",
            "004_すみのえの…"
        )
    }
    val dummyFolderFiles = remember {
        listOf(
            "001_きみがため.mp3",
            "002_しのぶれど.mp3",
            "003_ちはやぶる.mp3",
            "004_すみのえの.mp3",
            "005_あさぼらけありあけ.mp3"
        )
    }
    val context = LocalContext.current
    // 前回選んだフォルダーを復元（SAF の永続許可は選択時に取得済み）。許可が無くなっていたら忘れて選び直してもらう
    val prefs = remember { context.getSharedPreferences("normal_playback", Context.MODE_PRIVATE) }
    var uiState by remember {
        val saved = prefs.getString("folder", null)?.takeIf { com.radikkoplayer.util.hasTreeAccess(context, it) }
        if (saved == null) prefs.edit().remove("folder").apply()
        mutableStateOf(
            NormalPlaybackState(
                referenceFolderUri = saved,
                referenceFiles = saved?.let { loadFilesFromFolder(context, it) } ?: emptyList()
            )
        )
    }

    // ---- 再生制御 ----
    // PLAYLIST（左）は自分で作る曲順。FOLDER（右）でフォルダーを開き、曲をタップして PLAYLIST の下に足していく
    // ランダムは鳴らす順（order）だけを内部で混ぜ、表示は PLAYLIST の順のまま（百人一首で読む順が分からないように）
    var groups by remember { mutableStateOf(uiState.referenceFolderUri?.let { loadTrackGroups(context, it) } ?: emptyList()) }
    var browse by remember { mutableStateOf<TrackGroup?>(null) }          // FOLDER 欄で開いているフォルダー（null は一覧）
    var browseTracks by remember { mutableStateOf<List<AudioTrack>>(emptyList()) }
    var tracks by remember { mutableStateOf(loadPlaylist(context, prefs)) }   // PLAYLIST
    // 1曲目固定（百人一首の序歌など）: ランダムでも PLAYLIST の一番上の曲を必ず最初に
    var fixedFirst by remember { mutableStateOf(prefs.getBoolean("fixed_first", false)) }
    var order by remember { mutableStateOf<List<AudioTrack>>(emptyList()) }   // 鳴らす順（表示しない）
    var index by remember { mutableStateOf(-1) }
    var playing by remember { mutableStateOf(playbackManager.isPlaying("normal")) }

    // ---- かるた練習（払いで一時停止・リモコン/手拍子/自動で再開・曲間の待ち）。設定は practice/KarutaPractice.kt ----
    var karuta by remember { mutableStateOf(com.radikkoplayer.practice.KarutaSettings.load(context)) }
    var showKaruta by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(false) }
    var pendingNext by remember { mutableStateOf(false) }   // 曲間の待ち中に止めた（再開したら次の曲から）
    var pausedAt by remember { mutableStateOf(0L) }
    var gapEndsAt by remember { mutableStateOf<Long?>(null) }
    var autoResumeAt by remember { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()
    var gapJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var autoJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val doubleTap = remember { com.radikkoplayer.practice.DoubleTap() }

    fun cancelPracticeTimers() {
        gapJob?.cancel(); gapJob = null; gapEndsAt = null
        autoJob?.cancel(); autoJob = null; autoResumeAt = null
    }

    fun playAt(i: Int) {
        val t = order.getOrNull(i) ?: return
        index = i
        playing = true
        paused = false
        pendingNext = false
        cancelPracticeTimers()
        playbackManager.play("normal", t.uri.toString())
    }

    // ランダムの並び（1曲目固定なら先頭はそのまま、残りだけ混ぜる）
    fun shuffledTracks(): List<AudioTrack> =
        if (fixedFirst && tracks.size > 1) listOf(tracks[0]) + tracks.drop(1).shuffled() else tracks.shuffled()

    /** 次の曲へ（最後ならループか停止） */
    fun advance() {
        when {
            index + 1 < order.size -> playAt(index + 1)
            uiState.loop -> { order = if (uiState.random) shuffledTracks() else tracks; playAt(0) }
            else -> { playing = false; index = -1; cancelPracticeTimers(); playbackManager.stop("normal") }
        }
    }

    fun resumePractice() {
        if (!paused) return
        paused = false
        autoJob?.cancel(); autoJob = null; autoResumeAt = null
        if (pendingNext) { pendingNext = false; advance() } else playbackManager.resume("normal")
    }

    /** 自動再開の数え始め（止まっている間にもう一度払ったら数え直す） */
    fun scheduleAutoResume() {
        autoJob?.cancel(); autoJob = null; autoResumeAt = null
        if (!karuta.autoResume) return
        val ms = karuta.autoResumeSec * 1000L
        autoResumeAt = System.currentTimeMillis() + ms
        autoJob = scope.launch { kotlinx.coroutines.delay(ms); autoJob = null; autoResumeAt = null; resumePractice() }
    }

    fun pausePractice() {
        if (!playing || paused) return
        paused = true
        pausedAt = System.currentTimeMillis()
        doubleTap.reset()
        if (gapJob != null) {
            gapJob?.cancel(); gapJob = null; gapEndsAt = null
            pendingNext = true
        } else playbackManager.pause("normal")
        scheduleAutoResume()
    }

    fun startFrom(first: AudioTrack?) {
        if (tracks.isEmpty()) return
        order = if (uiState.random) {
            val shuffled = shuffledTracks().toMutableList()
            first?.let { if (shuffled.remove(it)) shuffled.add(0, it) }
            shuffled
        } else tracks
        RadioSession.updateStationPlayTimeAndSwitch("")   // ラジオ再生中なら止める
        playbackManager.registerSource("normal", 1) { event ->
            if (event != "ended") return@registerSource
            // 曲間の待ち: 次の曲があれば決めた秒数おいてから
            val gap = karuta.gapSec
            if (gap > 0 && (index + 1 < order.size || uiState.loop)) {
                gapJob?.cancel()
                gapEndsAt = System.currentTimeMillis() + gap * 1000L
                gapJob = scope.launch { kotlinx.coroutines.delay(gap * 1000L); gapJob = null; gapEndsAt = null; advance() }
            } else advance()
        }
        playAt(if (first == null) 0 else order.indexOf(first).coerceAtLeast(0))
    }

    fun savePlaylist(list: List<AudioTrack>) {
        tracks = list
        val arr = org.json.JSONArray()
        list.forEach { arr.put(org.json.JSONObject().put("n", it.name).put("u", it.uri.toString())) }
        prefs.edit().putString("playlist", arr.toString()).apply()
    }

    /** PLAYLIST の下に足す（同じ曲は二重に入れない）。再生中なら鳴らす順にも足す */
    fun addTracks(list: List<AudioTrack>) {
        val add = list.filter { it !in tracks }
        if (add.isEmpty()) return
        savePlaylist(tracks + add)
        if (playing) order = order + if (uiState.random) add.shuffled() else add
    }

    /** PLAYLIST から外す。鳴っている曲を外した時は、その曲は最後まで鳴らして次へ */
    fun removeTrack(t: AudioTrack) {
        savePlaylist(tracks - t)
        val pos = order.indexOf(t)
        if (pos >= 0) {
            order = order - t
            if (pos <= index) index--
        }
    }

    // マイク: 払い・手拍子を使う設定で、再生中か練習設定を開いている間だけ（通話中は除く）
    val sipChannels by com.radikkoplayer.sip.SipManager.channels.collectAsState()
    val inCall = sipChannels.any { it.status != "IDLE" }
    val micWanted = !inCall && karuta.usesMic && (playing || showKaruta)
    DisposableEffect(micWanted) {
        if (micWanted) com.radikkoplayer.practice.KarutaListener.start(context, "normal")
        onDispose { com.radikkoplayer.practice.KarutaListener.stop("normal") }
    }
    LaunchedEffect(karuta.sensitivityDb) {
        com.radikkoplayer.practice.KarutaListener.sensitivityDb = karuta.sensitivityDb.toDouble()
    }
    LaunchedEffect(Unit) {
        com.radikkoplayer.practice.KarutaListener.taps.collect { t ->
            if (!playing || showKaruta) return@collect          // 設定画面では試しだけ
            if (!paused) {
                if (karuta.slapPause) pausePractice()
            } else if (t - pausedAt >= 2500) {                  // 止めた直後の続けての払いは無視
                if (karuta.clap && doubleTap.onTap(t)) resumePractice()
                else scheduleAutoResume()
            }
        }
    }
    // 出だしを欠けさせない: 練習中（一時停止・曲間も）は聞こえない音を流して音の出口を起こしておく
    val keepWanted = !inCall && playing && karuta.keepAlive
    DisposableEffect(keepWanted) {
        if (keepWanted) {
            val out = com.radikkoplayer.playback.PlaybackOutput.get(context, "normal")
            com.radikkoplayer.practice.SilenceKeeper.start(
                com.radikkoplayer.playback.PlaybackOutput.device(context, out)
                    ?: com.radikkoplayer.playback.PlaybackOutput.device(context, com.radikkoplayer.playback.PlaybackOutput.SPEAKER)
            )
        }
        onDispose { com.radikkoplayer.practice.SilenceKeeper.stop() }
    }
    // リモコン: 押すたびに一時停止・再開
    DisposableEffect(karuta.remote, playing) {
        com.radikkoplayer.practice.KarutaRemote.handler =
            if (karuta.remote && playing) ({ if (paused) resumePractice() else pausePractice() }) else null
        onDispose { com.radikkoplayer.practice.KarutaRemote.handler = null }
    }
    // 残り秒数の表示
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(gapEndsAt, autoResumeAt) {
        while (gapEndsAt != null || autoResumeAt != null) { nowMs = System.currentTimeMillis(); kotlinx.coroutines.delay(250) }
    }
    fun secsLeft(at: Long) = ((at - nowMs + 999) / 1000).coerceAtLeast(0)
    val practiceStatus = when {
        !playing -> null
        paused && autoResumeAt != null -> "一時停止中\n再開まで ${secsLeft(autoResumeAt!!)} 秒"
        paused -> "一時停止中"
        gapEndsAt != null -> "次まで ${secsLeft(gapEndsAt!!)} 秒"
        else -> null
    }
    if (showKaruta) {
        com.radikkoplayer.practice.KarutaSettingsDialog(
            settings = karuta,
            onChange = { karuta = it; com.radikkoplayer.practice.KarutaSettings.save(context, it) },
            onDismiss = { showKaruta = false },
        )
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
//            .background(Color(0xFF777777)) // ← 仮色（後でラジオ色に合わせる）
    ) {
        // 左：縦ボタン列
        NormalLeftButtons(
            isPlaying = playing,
            isRandom = uiState.random,
            isLoop = uiState.loop,
            onPlay = { onUserInteraction(); startFrom(null) },
            onStop = {
                onUserInteraction()
                cancelPracticeTimers(); paused = false; pendingNext = false
                playbackManager.stop("normal"); playing = false; index = -1
            },
            isPaused = paused,
            onPauseResume = { onUserInteraction(); if (paused) resumePractice() else pausePractice() },
            practiceOn = karuta.slapPause || karuta.remote || karuta.clap || karuta.autoResume || karuta.gapSec > 0 || karuta.keepAlive,
            practiceStatus = practiceStatus,
            onOpenPractice = { onUserInteraction(); showKaruta = true },
            onToggleRandom = {
                uiState = uiState.copy(random = !uiState.random)
                // 再生中なら、今の曲はそのまま、まだ鳴っていない残りだけを並べ替える（オンで混ぜる・オフで PLAYLIST の順）
                if (playing && index in order.indices) {
                    val done = order.take(index + 1)
                    val rest = order.drop(index + 1)
                    val sorted = tracks.filter { it in rest }
                    order = done + if (!uiState.random) sorted else {
                        // 1曲目固定の曲がまだ残っていれば、残りの先頭に置く
                        val fixed = tracks.firstOrNull()?.takeIf { fixedFirst && it in rest }
                        listOfNotNull(fixed) + (rest - setOfNotNull(fixed)).shuffled()
                    }
                }
            },
            onToggleLoop = { uiState = uiState.copy(loop = !uiState.loop )},
            isFixedFirst = fixedFirst,
            onToggleFixedFirst = {
                fixedFirst = !fixedFirst
                prefs.edit().putBoolean("fixed_first", fixedFirst).apply()
                // ランダムで再生中にオンにしたら、固定の曲がまだ鳴っていなければ次に回す（鳴った後なら次のループの頭から）
                val fixed = tracks.firstOrNull()
                if (fixedFirst && uiState.random && playing && fixed != null && order.indexOf(fixed) > index) {
                    order = order.take(index + 1) + fixed + (order.drop(index + 1) - fixed)
                }
            }
        )

        // ▼ 左右を分けるグレーセパレータ
//        GraySeparatorVertical(width = 14.dp)

        // 右側
        Column(
            modifier = Modifier
                .weight(1f)
                .padding( /*end = 12.dp, */top = 0.dp)
        ) {
            LcarsTopJointShape(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp),   // 必要に応じて調整
                barHeight = 32.dp,
                radius = 52.dp,
                leftWidth = 0.dp,  // 左パネルの幅に合わせる
                barY = 40.dp         // バー中心の Y
            )
            //            FolderSelectorHeader()
            // ★ ここが右上（参照フォルダー部分）
/*            ReferenceFolderHeader(
                state = uiState,
                onStateChanged = { uiState = uiState.copy() }
            )
*/
            ReferenceFolderHeader(
                currentFolder = uiState.referenceFolderUri,
                folderHistory = uiState.referenceFolderHistory,
                onFolderSelected = { path ->
                    val files = loadFilesFromFolder(context, path)
                    prefs.edit().putString("folder", path).apply()
                    groups = loadTrackGroups(context, path)
                    browse = null

                    uiState = uiState.copy(
                        referenceFolderUri = path,
                        referenceFolderHistory = updateFolderHistory(
                            uiState.referenceFolderHistory,
                            path,
                        ),
                        referenceFiles = files
                    )
                }
            )

            // 出す先（タブレット／Bluetooth）
            androidx.compose.foundation.layout.Box(
                Modifier.fillMaxWidth().background(Color.Black).padding(horizontal = 20.dp, vertical = 4.dp)
            ) { com.radikkoplayer.playback.PlaybackOutputSelector("normal") }

            // ▼ 上パネルと黒パネルの間のセパレータ
//            GraySeparatorHorizontal(height = 14.dp)

            LcarsJointShape(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),   // 円弧全体のキャンバス高さ
//                    yPosition = 40.dp    // キャンバスの中央に描く
            )

            // ▼ 黒パネル（内部でPLAYLISTとFOLDERを区分）
            val folderItems = browse?.let { b ->
                listOf("↑ 戻る（${b.name}）", "＋ 全部追加") + browseTracks.map { (if (it in tracks) "✓ " else "　") + it.name }
            } ?: groups.map { "📁 " + it.name }
            PlaybackPanels(
                uiState.copy(referenceFiles = folderItems),
                playlist = tracks.map { t -> (if (playing && order.getOrNull(index) == t) "▶ " else "　") + t.name },
                // 鳴り終わった曲は灰色、1曲目固定の曲は「1曲目固定」ボタンと同じ色
                playlistItemColor = { i ->
                    val t = tracks.getOrNull(i)
                    when {
                        playing && t != null && order.indexOf(t) in 0 until index -> Color.Gray
                        fixedFirst && i == 0 -> LcarsColors.channelHighlight
                        else -> Color.White
                    }
                },
                onFolderItemClick = { i ->
                    onUserInteraction()
                    val b = browse
                    when {
                        b == null -> groups.getOrNull(i)?.let { g ->
                            // フォルダーを開いて中の曲を出す
                            browse = g
                            browseTracks = uiState.referenceFolderUri?.let { loadAudioTracks(context, it, g.docId) } ?: emptyList()
                        }
                        i == 0 -> {
                            browse = null
                            // 後からフォルダーを足しても出るよう、戻るたびに読み直す
                            groups = uiState.referenceFolderUri?.let { loadTrackGroups(context, it) } ?: emptyList()
                        }
                        i == 1 -> addTracks(browseTracks)
                        else -> browseTracks.getOrNull(i - 2)?.let { addTracks(listOf(it)) }
                    }
                },
                onPlaylistItemClick = { i ->
                    // タップした曲をすぐ鳴らす。まだ鳴っていない曲は飛ばさず、そのあとに残す
                    tracks.getOrNull(i)?.let { t ->
                        onUserInteraction()
                        if (!playing) startFrom(t) else {
                            val before = order.take(index + 1) - t
                            order = before + t + (order - before.toSet() - t)
                            playAt(before.size)
                        }
                    }
                },
                onPlaylistItemLongClick = { i ->
                    onUserInteraction()
                    tracks.getOrNull(i)?.let { removeTrack(it) }
                },
                onClearPlaylist = {
                    onUserInteraction()
                    cancelPracticeTimers(); paused = false; pendingNext = false
                    if (playing) { playbackManager.stop("normal"); playing = false }
                    index = -1
                    order = emptyList()
                    savePlaylist(emptyList())
                }
            )
        }
    }
}


@Composable
fun PlaybackPanels(
    state: NormalPlaybackState,
    playlist: List<String> = emptyList(),
    playlistItemColor: (Int) -> Color = { Color.White },
    onFolderItemClick: (Int) -> Unit = {},
    onPlaylistItemClick: (Int) -> Unit = {},
    onPlaylistItemLongClick: (Int) -> Unit = {},
    onClearPlaylist: () -> Unit = {}
) {
    var leftPaneWidthPx by remember { mutableStateOf(0f) }

    Column(modifier = Modifier.fillMaxSize()) {

/*
        LcarsJointShape(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
        )
*/

        Box(modifier = Modifier.fillMaxSize()) {

            // ================================
            // 🔥 背景Canvas（分離バーより前に描画）
            // ================================
            Canvas(modifier = Modifier.matchParentSize()) {

                if (leftPaneWidthPx > 0f) {

                    // 分離バーの中心（画面内の絶対Y位置）
                    val barTopY = with(this) { 130.dp.toPx() }
                    val barThickness = with(this) { 25.dp.toPx() }
                    val fillStart = barTopY + barThickness / 2f

                    // 左ペインの幅だけ塗る
                    drawRect(
//                    color = Color(0xFF333333),
                        color = Color(0xFF2A2A2A),
                        topLeft = Offset(0f, fillStart),
                        size = Size(leftPaneWidthPx, size.height - fillStart)
                    )
                }
            }

            Row(
                modifier = Modifier
//                    .weight(1f)             // ← ★必須！！！（これが無いと消える）
                    .fillMaxSize()
                    .background(Color.Black)
//            .background(Color.Black, RoundedCornerShape(26.dp))
                    .clip(RectangleShape)   // ★これが効く
//            .clip(RoundedCornerShape(30.dp))   // ★外枠をクリップ
                    .padding(16.dp)
                    .onGloballyPositioned {
                        leftPaneWidthPx = it.size.width.toFloat()
                    }
            ) {
                // PLAYLIST パネル（少しだけ明るい黒）
                PanelList(
                    title = "PLAYLIST",
                    items = playlist,
                    itemColor = playlistItemColor,
                    onItemClick = onPlaylistItemClick,
                    onItemLongClick = onPlaylistItemLongClick,
                    titleAction = if (playlist.isEmpty()) null else ({
                        Text("全部外す", color = Color(0xFFFF9966), fontSize = 16.sp,
                            modifier = Modifier.clickable { onClearPlaylist() }.padding(horizontal = 8.dp))
                    }),
                    emptyText = "右の FOLDER でフォルダーを開いて、曲をタップすると、ここに追加されます。長押しで外せます。",
                    modifier = Modifier
                        .weight(1f)
                        .background(Color(0xFF1D1D1D))
                        .padding(12.dp)
                )

                Spacer(Modifier.width(20.dp))

                // FOLDER パネル（完全な黒）
                PanelList(
                    title = "FOLDER",
                    items = state.referenceFiles,
                    onItemClick = onFolderItemClick,
                    modifier = Modifier
                        .weight(1f)
                        .background(Color(0xFF000000))
//                    .background(Color(0xFF000000), RoundedCornerShape(20.dp))
                        .padding(12.dp)
                )
            }
        }
    }
}


@Composable
fun NormalLeftButtons(
    isPlaying: Boolean,
    isRandom: Boolean,
    isLoop: Boolean,
    onPlay: () -> Unit,
    onStop: () -> Unit,
    onToggleRandom: () -> Unit,
    onToggleLoop: () -> Unit,
    isFixedFirst: Boolean = false,
    onToggleFixedFirst: () -> Unit = {},
    isPaused: Boolean = false,
    onPauseResume: () -> Unit = {},
    practiceOn: Boolean = false,
    practiceStatus: String? = null,
    onOpenPractice: () -> Unit = {},
) {

    Column(
        modifier = Modifier
            .width(210.dp)                      // ← ラジオ と同じ幅
            .fillMaxHeight()
            .background(LcarsColors.frameColor) // ← 同じ背景色
            .padding(20.dp)
    ) {
/*
        // ■ タイトル（PHONE UI に合わせた LCARS パネル）
        PhoneSideButton(
            label = "通常再生",
            backgroundColor = LcarsColors.purple,
            width = 150.dp,
            enabled = false                     // ← 見た目固定ラベル
        ) {}

        Spacer(Modifier.height(18.dp))
*/

        // ■ STOP ボタン
        val stopColor =
            if (isPlaying) LcarsColors.stopRed         // 再生中 → 赤
            else LcarsColors.buttonOffGray             // 停止中 → OFFグレー

        PhoneSideButton(
            label = "停止 ⏹",
            backgroundColor = stopColor,
            width = 150.dp,
            enabled = isPlaying
        ) {
            if (isPlaying) onStop()
        }

        Spacer(Modifier.height(24.dp))

        // ■ PLAY ボタン（再生中は一時停止・再開）
        PhoneSideButton(
            label = when { !isPlaying -> "再生 ▶"; isPaused -> "再開 ▶"; else -> "一時停止 ⏸" },
            backgroundColor = if (isPaused) LcarsColors.channelHighlight else LcarsColors.channelPurple,
            width = 150.dp,
        ) {
            if (!isPlaying) onPlay() else onPauseResume()
        }

        Spacer(Modifier.height(12.dp))

        // ■ RANDOM トグル
        val randomColor =
            if (isRandom) LcarsColors.channelHighlight // ON → 黄色系ハイライト
            else LcarsColors.buttonOffGray

        PhoneSideButton(
            label = "ランダム",
            backgroundColor = randomColor,
            width = 150.dp
        ) {
            onToggleRandom()
        }

        Spacer(Modifier.height(12.dp))

        // ■ LOOP トグル
        val loopColor =
            if (isLoop) LcarsColors.channelHighlight
            else LcarsColors.buttonOffGray

        PhoneSideButton(
            label = "ループ",
            backgroundColor = loopColor,
            width = 150.dp
        ) {
            onToggleLoop()
        }

        Spacer(Modifier.height(12.dp))

        // ■ 1曲目固定トグル（フォルダーごと）
        PhoneSideButton(
            label = "1曲目固定",
            backgroundColor = if (isFixedFirst) LcarsColors.channelHighlight else LcarsColors.buttonOffGray,
            width = 150.dp
        ) {
            onToggleFixedFirst()
        }

        Spacer(Modifier.height(12.dp))

        // ■ かるた練習の設定（払いで一時停止・再開の方法・曲間の待ち）
        PhoneSideButton(
            label = "練習設定",
            backgroundColor = if (practiceOn) LcarsColors.channelHighlight else LcarsColors.buttonOffGray,
            width = 150.dp,
            height = 48.dp,
        ) {
            onOpenPractice()
        }

        practiceStatus?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, color = LcarsColors.channelHighlight, fontSize = 22.sp, lineHeight = 26.sp)
        }
    }
}


@Composable
fun GraySeparatorHorizontal(
    height: Dp = 12.dp,
    color: Color = Color(0xFF8A8A8A) // 仮色
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .background(color)
    )
}

@Composable
fun GraySeparatorVertical(
    width: Dp = 12.dp,
    color: Color = Color(0xFF8A8A8A) // 仮色
) {
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(width)
            .background(color)
    )
}

/*
@Composable
fun NormalLeftButtonColumn(playbackManager: PlaybackManager) {

    Column(
        Modifier
            .width(130.dp)
            .fillMaxHeight()
            .padding(8.dp)
    ) {
        PanelLabel("NORMAL")

        PhoneSideButton(
            label = "■ STOP",
            backgroundColor = stopColor,
            width = 150.dp
        )

        PhoneSideButton(
            label = "▶ PLAY",
            backgroundColor = stopColor,
            width = 150.dp
        )
                    LcarsLargeButton("▶ PLAY") { playbackManager.play() }
        LcarsLargeButton("■ STOP") { playbackManager.stop() }

        Spacer(Modifier.height(16.dp))

        LcarsToggleButton("RANDOM")
        LcarsToggleButton("LOOP")
    }
}
*/
/*
@Composable
fun PanelLabel(
    text: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(32.dp)
            .background(
                color = Color(0xFFB388FF),     // 仮の薄紫（後で調整）
                shape = RoundedCornerShape(16.dp)
            )
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = text,
            color = Color.Black,
            fontSize = 14.sp
        )
    }
}
*/

@Composable
fun FolderSelectorHeader(
    label: String = "再生フォルダー",
    folderPath: String = "/storage/emulated/0/Music/Hyakunin",
    onSelectFolder: () -> Unit = {}
) {
    Column(
        modifier = Modifier.fillMaxWidth()
//            .clip(RoundedCornerShape(30.dp))
            .background(Color.Black)
//            .border(2.dp, Color.Red)    // ← 上ペイン赤枠
            .padding( start = 20.dp)            // ← この padding の中にタイトルを入れる
//            .wrapContentHeight()
            .requiredHeightIn(max = 120.dp)
    ){

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black)
//                .border(2.dp, Color.Blue)    // ← 上ペイン赤枠
                .padding(start = 20.dp, end = 20.dp, /*top = 20.dp,*/ bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {

            // 上の黄色ラベル
            Text(
                text = label,
                color = Color(0xFFFFEB3B),  // 仮色（後で合わせる）
                fontSize = 18.sp,
//                modifier = Modifier.padding(bottom = 4.dp)
                        modifier = Modifier.weight(1f)
            )

            Spacer(modifier = Modifier.width(24.dp))

            PhoneSideButton(
                label = "参照",
                backgroundColor = LcarsColors.channelPurple,
                width = 120.dp
            ) {
                onSelectFolder()
            }
        }
/*
        // 入力エリア + ボタン
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
//                .background(Color(0xFF2C2C2C), RoundedCornerShape(24.dp))
                .padding(
                    top = 0.dp,      // ← 上の余白だけ減らす
                    start = 24.dp,   // ← 左の余白は維持
                    end = 24.dp,
                    bottom = 16.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {

 */
            // パス表示部分
            Text(
                text = folderPath,
                color = Color.White,
//                backgroundColor = LcarsColors.channelPurple,
                fontSize = 24.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
//                    .border(1.dp, Color.Green)   // ← パスの枠

            )
/*
            // 参照ボタン（紫）
            Box(
                modifier = Modifier
                    .background(Color(0xFF7C4DFF), RoundedCornerShape(16.dp))
                    .clickable { onSelectFolder() }
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "参照",
                    color = Color.White,
                    fontSize = 14.sp
                )
            }
        }
    */
    }
}


@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun PanelList(
    title: String,
    items: List<String>,
    modifier: Modifier = Modifier,
    itemColor: (Int) -> Color = { Color.White },
    onItemClick: (Int) -> Unit = {},
    onItemLongClick: ((Int) -> Unit)? = null,
    titleAction: (@Composable () -> Unit)? = null,
    emptyText: String? = null
) {
    Column(
        modifier = modifier
    ) {
        // タイトル（ラジオ画面と同様の黄色）
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                color = Color(0xFFFFCC66),  // 仮色（後で揃える）
                fontSize = 20.sp,
                modifier = Modifier.weight(1f)
            )
            titleAction?.invoke()
        }

        if (items.isEmpty() && emptyText != null) Text(emptyText, color = Color.Gray, fontSize = 15.sp)

        // リスト本体
        LazyColumn(
            modifier = Modifier.fillMaxSize()
        ) {
            itemsIndexed(items) { i, item ->
                Text(
                    text = item,
                    color = itemColor(i),
                    fontSize = 18.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = { onItemClick(i) },
                            onLongClick = onItemLongClick?.let { { it(i) } }
                        )
                        .padding(vertical = 4.dp)
                )
            }
        }
    }
}


@Composable
fun LcarsLeftControlBar(
    onPlay: () -> Unit,
    onStop: () -> Unit,
    onToggleRandom: (Boolean) -> Unit,
    onToggleLoop: (Boolean) -> Unit,
) {
    var randomEnabled by remember { mutableStateOf(false) }
    var loopEnabled by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .width(90.dp)
            .fillMaxHeight()
            .background(Color(0xFFCC6699)) // LCARS ピンク系
            .padding(vertical = 12.dp, horizontal = 8.dp),
        verticalArrangement = Arrangement.Top
    ) {
        Text(
            text = "NORMAL",
            color = Color.Black,
            fontSize = 14.sp,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        LcarsButton(label = "▶ PLAY") { onPlay() }
        Spacer(modifier = Modifier.height(8.dp))
        LcarsButton(label = "■ STOP") { onStop() }

        Spacer(modifier = Modifier.height(24.dp))

        LcarsToggleChip(
            label = "RANDOM",
            checked = randomEnabled,
            onCheckedChange = {
                randomEnabled = it
                onToggleRandom(it)
            }
        )

        Spacer(modifier = Modifier.height(8.dp))

        LcarsToggleChip(
            label = "LOOP",
            checked = loopEnabled,
            onCheckedChange = {
                loopEnabled = it
                onToggleLoop(it)
            }
        )
    }
}


@Composable
fun LcarsButton(
    label: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(Color(0xFFFF9966), RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp))
            .clickable { onClick() }
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = label,
            color = Color.Black,
            fontSize = 16.sp
        )
    }
}

@Composable
fun LcarsToggleChip(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val bgColor = if (checked) Color(0xFF6699CC) else Color(0xFF333333)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp)
            .background(bgColor, RoundedCornerShape(16.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 13.sp
        )
    }
}


@Composable
fun LcarsHeaderPanel(
    title: String,
    onClick: () -> Unit = {}
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(Color(0xFFFFCC66), RoundedCornerShape(18.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text = title,
            color = Color.Black,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}


@Composable
fun LcarsListPanel(
    title: String,
    items: List<String>,
    modifier: Modifier = Modifier,
    onItemClick: (String) -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(Color(0xFF222222), RoundedCornerShape(16.dp))
            .padding(8.dp)
    ) {
        Text(
            text = title,
            color = Color(0xFFFFCC66),
            fontSize = 15.sp,
            modifier = Modifier.padding(bottom = 4.dp)
        )

        Divider(color = Color(0xFF555555), thickness = 1.dp)

        Spacer(modifier = Modifier.height(4.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize()
        ) {
            items(items) { item ->
                Text(
                    text = item,
                    color = Color.White,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onItemClick(item) }
                        .padding(vertical = 4.dp, horizontal = 4.dp)
                )
            }
        }
    }
}


fun shortPath(path: String): String {
    return displayFolder(path).substringAfterLast('/')
}

/** SAF のフォルダー URI（%3A や %2F 入り）を「内部ストレージ/Download/Music」のような表示用文字列にする */
fun displayFolder(path: String): String {
    if (!path.startsWith("content://")) return path
    val docId = runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(path)) }
        .getOrNull() ?: return Uri.decode(path)
    val volume = docId.substringBefore(':')
    val rel = docId.substringAfter(':', "")
    val root = if (volume == "primary") "内部ストレージ" else "SDカード($volume)"
    return if (rel.isEmpty()) root else "$root/$rel"
}


fun takeFolderPermission(context: Context, uri: Uri) {
    try {
        val flags =
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        context.contentResolver.takePersistableUriPermission(uri, flags)

        Log.d("Folder", "Permission granted: $uri")
    } catch (e: Exception) {
        Log.e("Folder", "Permission denied: $uri", e)
    }
}

/*
fun takeFolderPermission(context: Context, uri:  Uri) {
//    val uri = Uri.parse(uriString)

    try {
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
        Log.d("Folder", "Permission granted: $$uri")

    } catch (e: SecurityException) {
        Log.e("Folder", "Permission denied: $$uri", e)
    }
}
*/

@Composable
fun ReferenceFolderHeader(
    currentFolder: String?,
    folderHistory: List<String>,
    onFolderSelected: (String) -> Unit,
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
// スクリーンセーバーの状態を ViewModel から受け取る

// ここで強制クローズ（重要）

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            takeFolderPermission(context, uri)
            onFolderSelected(uri.toString())
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Black)
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {

            Text(
                "参照フォルダー",
                fontSize = 16.sp,
                color = LcarsColors.orange,
                modifier = Modifier.weight(1f)
            )

            Box {
                FolderSelectButton(
                    label = if (currentFolder == null) "選択" else "変更",
                    backgroundColor = LcarsColors.channelPurple,
                    width = 220.dp
                ) { expanded = true }

                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {

                    // プリセット（/storage/emulated/0/Music など）は出さない。パスでは再生一覧（loadAudioTracks）が読めず、
                    // 本体直下の Music は曲の入っている Download/Music と別物で紛らわしいため。選ぶのは履歴かピッカーだけ

                    // --- ② 履歴 ---
                    folderHistory.forEach { path ->
                        DropdownMenuItem(
                            text = { Text(shortPath(path)) },
                            onClick = {
                                expanded = false
                                onFolderSelected(path)
                            }
                        )
                    }

                    Divider()

                    // --- ③ Picker ---
                    DropdownMenuItem(
                        text = { Text("フォルダーを選択…") },
                        onClick = {
                            expanded = false
                            folderPicker.launch(com.radikkoplayer.util.initialTreeUri("Download"))
                        }
                    )
                }
            }
        }

        Text(
            text = currentFolder?.let { displayFolder(it) } ?: "（未選択）",
            color = Color.LightGray,
            fontSize = 24.sp,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}


/*
@Composable
fun ReferenceFolderHeader(
    currentFolder: String?,
    folderHistory: List<String>,
    onFolderSelected: (String) -> Unit
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }

    // フォルダー選択ダイアログ
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            takeFolderPermission(context, uri)   // ★★★ 必須
            onFolderSelected(uri.toString())
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Black)
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {

            Text(
                "参照フォルダー",
                fontSize = 16.sp,
                color = LcarsColors.orange,
                modifier = Modifier.weight(1f)
            )

            Box {
                FolderSelectButton(
                    label = currentFolder ?: "選択",
                    backgroundColor = LcarsColors.channelPurple,
                    width = 220.dp
                ) { expanded = true }

                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    // ① プリセット
                    FolderPresets.forEach { preset ->
                        DropdownMenuItem(
                            text = { Text(preset.label) },
                            onClick = {
                                expanded = false
                                takeFolderPermission(context, Uri.parse(preset.uri)) // ★
                                onFolderSelected(preset.uri)
                            }
                        )
                    }

                    Divider()

                    // ② 履歴
                    folderHistory.forEach { path ->
                        DropdownMenuItem(
                            text = { Text(shortPath(path)) },
                            onClick = {
                                expanded = false
                                takeFolderPermission(context, Uri.parse(path)) // ★
                                onFolderSelected(path)
                            }
                        )
                    }

                    Divider()

                    // ③ フォルダーピッカー
                    DropdownMenuItem(
                        text = { Text("フォルダーを選択…") },
                        onClick = {
                            expanded = false
                            folderPicker.launch(null)
                        }
                    )
                }
            }
        }

        Text(
            text = currentFolder ?: "（未選択）",
            color = Color.LightGray,
            fontSize = 24.sp,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}
*/

/*

@Composable
fun ReferenceFolderHeader(
    currentFolder: String?,
    folderHistory: List<String>,
    onFolderSelected: (String) -> Unit,
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }

    // ★ここ！ folderPicker をこの関数の中で作る
    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            onFolderSelected(uri.toString())
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Black)
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {

            Text(
                "参照フォルダー",
                fontSize = 16.sp,
                color = LcarsColors.orange,
                modifier = Modifier.weight(1f)
            )

            Box {
                FolderSelectButton(
                    label = currentFolder ?: "選択",
                    backgroundColor = LcarsColors.channelPurple,
                    width = 220.dp
                ) { expanded = true }

                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    // --- ① プリセットをまず表示 ---
                    FolderPresets.forEach { preset ->
                        DropdownMenuItem(
                            text = { Text(preset.label) },
                            onClick = {
                                expanded = false
                                onFolderSelected(preset.uri)
                            }
                        )
                    }
                    /*
                    FolderPresets.forEach { path ->
                        DropdownMenuItem(
                            text = { Text(shortPath(path)) },
                            onClick = {
                                expanded = false
                                onFolderSelected(path)
                            }
                        )
                    }

                     */

                    Divider()

                    // --- ② 履歴を表示 ---
                    folderHistory.forEach { path ->
                        DropdownMenuItem(
                            text = { Text(shortPath(path)) },
                            onClick = {
                                expanded = false
                                onFolderSelected(path)
                            }
                        )
                    }

                    Divider()

                    // --- ③ フォルダー選択ダイアログ ---
                    DropdownMenuItem(
                        text = { Text("フォルダーを選択…") },
                        onClick = {
                            expanded = false
                            folderPicker.launch(null)
                        }
                    )
                }
            }
        }

        Text(
            text = currentFolder ?: "（未選択）",
            color = Color.LightGray,
            fontSize = 24.sp,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}
*/



/*
@Composable
fun ReferenceFolderHeader(
    state: NormalPlaybackState,
    onStateChanged: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val folderPicker = rememberFolderPickerLauncher { pickedUri ->
//        state.referenceFolderUri = pickedUri
        state = state.copy(referenceFolderUri = pickedUri)
        addFolderHistory(state, pickedUri)
        onStateChanged()
    }

    val folderList = FolderPresets + state.referenceFolderHistory

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.Black)
            .padding(
                start = 20.dp,
                end   = 20.dp,
                top   = 0.dp,   // ★ 上はほぼゼロでOK（上のR付きパネルが作ってくれている）
                bottom= 12.dp   // ★ 下だけ少し余裕
            )
    ) {

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            // 左のタイトル
            Text(
                "参照フォルダー",
                color = LcarsColors.orange,
                fontSize = 18.sp,
                modifier = Modifier.weight(1f)
            )

            // 右のドロップダウンボタン
            Box {
                FolderSelectButton(
                    label = state.referenceFolderUri?.let { shortPath(it) } ?: "選択",
                    backgroundColor = LcarsColors.channelPurple,
                    width = 220.dp
                ) { expanded = true }

                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    folderList.forEach { path ->
                        DropdownMenuItem(
                            text = { Text(shortPath(path)) },
                            onClick = {
//                                state.referenceFolderUri = path
//                                state.referenceFiles = loadFilesFromFolder(context, path)  // ★ファイル一覧更新
                                val files = loadFilesFromFolder(context, path)
                                state = state.copy(
                                    referenceFolderUri = path,
                                    referenceFiles = files
                                )
                                addFolderHistory(state, path)
                                onStateChanged()
                                expanded = false
                            }
                        )
                    }

                    Divider()

                    DropdownMenuItem(
                        text = { Text("フォルダーを選択…") },
                        onClick = {
                            expanded = false
                            folderPicker.launch(null)
                        }
                    )
                }
            }
        }

        // 下にフルパスを表示
        Text(
            text = state.referenceFolderUri ?: "（未選択）",
            color = Color.LightGray,
            fontSize = 24.sp,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}
*/

@Composable
fun FolderSelectButton(
    label: String,
    backgroundColor: Color,
    width: Dp,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .width(width)
            .height(38.dp),             // ← ★ここだけ縦幅固定（他へ影響なし）
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = backgroundColor,
            contentColor = Color.Black
        ),
        shape = RoundedCornerShape(30.dp) // LCARS 風の丸み
    ) {
        Text(
            text = label,
            fontSize = 18.sp,
            maxLines = 1,
        )
    }
}


@Composable
fun rememberFolderPickerLauncher(
    onPicked: (String) -> Unit
): ActivityResultLauncher<Uri?> {

    return rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let { onPicked(it.toString()) }
    }
}

/*
fun addFolderHistory(state: NormalPlaybackState, folder: String) {

    if (FolderPresets.contains(folder)) return  // プリセットは履歴に入れない

    state.referenceFolderHistory.remove(folder)
    state.referenceFolderHistory.add(0, folder)

    // 最大5件
    while (state.referenceFolderHistory.size > 5) {
        state.referenceFolderHistory.removeAt(state.referenceFolderHistory.lastIndex)
    }
}
*/

/*
fun updateFolderHistory(
    oldHistory: List<String>,
    newFolder: String
): List<String> {

    // プリセットは履歴に入れない
    if (FolderPresets.contains(newFolder)) return oldHistory

    // 同じフォルダがあれば除去して先頭に追加
    val cleaned = oldHistory.filter { it != newFolder }

    // 先頭に新フォルダ、最大5件
    return (listOf(newFolder) + cleaned).take(5)
}
*/


fun isPresetFolder(path: String): Boolean {
    return FolderPresets.any { it.path == path }
}

fun updateFolderHistory(
    oldHistory: List<String>,
    newFolder: String
): List<String> {

    // プリセットは履歴に入れない
    if (isPresetFolder(newFolder)) return oldHistory

    val cleaned = oldHistory.filter { it != newFolder }
    return (listOf(newFolder) + cleaned).take(5)
}

/*
fun loadFilesFileApi(path: String): List<FileItem> {
    val folder = File(path)
    if (!folder.exists() || !folder.isDirectory) return emptyList()

    return folder.listFiles()?.map {
        FileItem(
            name = it.name,
            path = it.absolutePath
        )
    } ?: emptyList()
}


fun loadFilesSaf(context: Context, uri: Uri): List<FileItem> {
    val result = mutableListOf<FileItem>()

    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
        uri,
        DocumentsContract.getTreeDocumentId(uri)
    )

    val cursor = context.contentResolver.query(
        childrenUri,
        arrayOf(
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_DOCUMENT_ID
        ),
        null, null, null
    )

    cursor?.use {
        while (cursor.moveToNext()) {
            val name = cursor.getString(0)
            val docId = cursor.getString(1)
            val fileUri = DocumentsContract.buildDocumentUriUsingTree(uri, docId)

            result.add(
                FileItem(
                    name = name,
                    path = fileUri.toString()
                )
            )
        }
    }

    return result
}
*/

data class FolderPreset(
    val label: String,
    val path: String
)

/*
val FolderPresets = listOf(
    FolderPreset("Downloads", "/storage/emulated/0/Downloads"),
    FolderPreset("Music", "/storage/emulated/0/Music"),
    FolderPreset("内部ストレージ", "/storage/emulated/0")
)
*/

val FolderPresets = listOf(
    FolderPreset("Downloads", "/storage/emulated/0/Downloads"),
    FolderPreset("Music", "/storage/emulated/0/Music"),
    FolderPreset("内部ストレージ", "/storage/emulated/0")
)


/*
val FolderPresets = listOf(
    "/storage/emulated/0/Downloads",
    "/storage/emulated/0/Music",
//    "/storage/emulated/0",
    "/storage/sdcard1"
)
*/


// --- ① 外から呼ぶのはこれだけでOK -----------------
fun loadFilesFromFolder(context: Context, path: String): List<String> {

    return when {
        path.startsWith("content://") ->
            loadFilesFromSaf(context, Uri.parse(path))

        path.endsWith("/Downloads") ->
            loadDownloads(context)

        path.endsWith("/Music") ->
            loadMusic(context)

        else ->
            emptyList()  // ルートなどは非対応にする
    }
}


private fun loadDownloads(context: Context): List<String> {
    val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI

    val projection = arrayOf(
        MediaStore.Downloads.DISPLAY_NAME,
        MediaStore.Downloads.RELATIVE_PATH
    )

    val result = mutableListOf<String>()

    context.contentResolver.query(
        collection,
        projection,
        null,
        null,
        null
    )?.use { cursor ->
        val nameIndex = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
        val pathIndex = cursor.getColumnIndexOrThrow(MediaStore.Downloads.RELATIVE_PATH)

        while (cursor.moveToNext()) {
            val relPath = cursor.getString(pathIndex) ?: continue

            // 端末によって "Download/" or "Downloads/" の違いがあるので両方見る
            if (relPath.startsWith("Download/") || relPath.startsWith("Downloads/")) {
                val name = cursor.getString(nameIndex)
                result.add(name)
            }
        }
    }

    return result
}


private fun loadMusic(context: Context): List<String> {
    val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

    val projection = arrayOf(
        MediaStore.Audio.Media.DISPLAY_NAME,
        MediaStore.Audio.Media.RELATIVE_PATH
    )

    val result = mutableListOf<String>()

    context.contentResolver.query(
        collection,
        projection,
        null,
        null,
        null
    )?.use { cursor ->
        val nameIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
        val pathIndex = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)

        while (cursor.moveToNext()) {
            val relPath = cursor.getString(pathIndex) ?: continue

            // "Music/" 配下だけ採用
            if (relPath.startsWith("Music/")) {
                val name = cursor.getString(nameIndex)
                result.add(name)
            }
        }
    }

    return result
}


/*
// --- ② 普通の File API で読むパターン ---------------
fun loadFilesFromFolderMs(context: Context, path: String): List<String> {

    val collection = MediaStore.Files.getContentUri("external")

    val selection = MediaStore.Files.FileColumns.DATA + " LIKE ?"
    val selectionArgs = arrayOf("$path/%")

    val projection = arrayOf(
        MediaStore.Files.FileColumns.DISPLAY_NAME
    )

    val result = mutableListOf<String>()

    context.contentResolver.query(
        collection,
        projection,
        selection,
        selectionArgs,
        null
    )?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)

        while (cursor.moveToNext()) {
            result.add(cursor.getString(nameIndex))
        }
    }

    return result
}
*/
/*
private fun loadFilesFromFileApi(path: String): List<String> {
    val dir = File(path)
    if (!dir.exists() || !dir.isDirectory) return emptyList()

    return dir.listFiles()
        ?.filter { it.isFile }
        ?.map { it.name ?: "(no name)" }
        ?: emptyList()
}
*/

// --- ③ SAF の Tree URI で読むパターン ---------------
/** 再生用: フォルダー内の音声ファイル（名前順） */
data class AudioTrack(val name: String, val uri: Uri)

private val AUDIO_EXT = setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "opus")

/** 覚えておいた PLAYLIST を読む（フォルダーの許可が無くなった曲は外す） */
fun loadPlaylist(context: Context, prefs: android.content.SharedPreferences): List<AudioTrack> = runCatching {
    val arr = org.json.JSONArray(prefs.getString("playlist", "[]"))
    (0 until arr.length()).mapNotNull { i ->
        val o = arr.getJSONObject(i)
        val uri = Uri.parse(o.getString("u"))
        val tree = runCatching {
            DocumentsContract.buildTreeDocumentUri(uri.authority, DocumentsContract.getTreeDocumentId(uri)).toString()
        }.getOrNull()
        if (tree != null && com.radikkoplayer.util.hasTreeAccess(context, tree)) AudioTrack(o.getString("n"), uri) else null
    }
}.getOrElse { emptyList() }

/** FOLDER 欄の1行: 参照フォルダーの直下（docId = 参照フォルダー自身）か、その中のサブフォルダー */
data class TrackGroup(val name: String, val docId: String)

/** 参照フォルダーの中のサブフォルダー（名前順）。直下に曲があれば先頭に参照フォルダー自身（その名前で）を入れる */
fun loadTrackGroups(context: Context, folder: String): List<TrackGroup> {
    if (!folder.startsWith("content://")) return emptyList()
    val tree = Uri.parse(folder)
    val rootId = DocumentsContract.getTreeDocumentId(tree)
    val subs = mutableListOf<TrackGroup>()
    runCatching {
        context.contentResolver.query(
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, rootId),
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE),
            null, null, null
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR && !name.startsWith(".")) subs += TrackGroup(name, id)
            }
        }
    }
    // docId は "primary:Download/Music" の形。最後の名前を出す（ストレージの一番上は「内部ストレージ」）
    val rootName = rootId.substringAfter(':').substringAfterLast('/').ifEmpty { "内部ストレージ" }
    val root = if (loadAudioTracks(context, folder).isNotEmpty()) listOf(TrackGroup(rootName, rootId)) else emptyList()
    return root + subs.sortedBy { it.name.lowercase() }
}

/** docId を省くと参照フォルダーの直下、指定するとそのサブフォルダーの曲 */
fun loadAudioTracks(context: Context, folder: String, docId: String? = null): List<AudioTrack> {
    if (!folder.startsWith("content://")) return emptyList()
    val tree = Uri.parse(folder)
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId ?: DocumentsContract.getTreeDocumentId(tree))
    val result = mutableListOf<AudioTrack>()
    runCatching {
        context.contentResolver.query(
            childrenUri,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                if (name.substringAfterLast('.', "").lowercase() !in AUDIO_EXT) continue
                result += AudioTrack(name, DocumentsContract.buildDocumentUriUsingTree(tree, id))
            }
        }
    }
    return result.sortedBy { it.name.lowercase() }
}

private fun loadFilesFromSaf(context: Context, uri: Uri): List<String> {
    val result = mutableListOf<String>()

    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
        uri,
        DocumentsContract.getTreeDocumentId(uri)
    )

    val projection = arrayOf(
        DocumentsContract.Document.COLUMN_DISPLAY_NAME
    )

    context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)

        while (cursor.moveToNext()) {
            val name = if (nameIndex >= 0) cursor.getString(nameIndex) else "(no name)"
            result.add(name)
        }
    }

    return result
}


/*
fun loadFilesFromFolder(context: Context, folderUri: String): List<String> {
    val doc = DocumentFile.fromTreeUri(context, Uri.parse(folderUri)) ?: return emptyList()

    return doc.listFiles()
        .filter { it.isFile }
        .map { it.name ?: "(no name)" }
}
*/



/*

@Composable
fun NormalPlaybackPane(
    playbackManager: PlaybackManager,
    onUserInteraction: () -> Unit
) {
    val context = LocalContext.current
    val settings = remember { ConfigManager.load(context) ?: SettingsData() }

    val documentUri = settings.documentFolderUri?.let { Uri.parse(it) }
    if (documentUri == null) {
        Text("📂 ドキュメントフォルダー未選択です。設定画面で選択してください。")
        return
    }
    val docFile = DocumentFile.fromTreeUri(context, documentUri)
    docFile?.listFiles()?.forEach {
        Log.d("FileList", "Found: ${it.name}")
    }

    val internalList0 by remember {
        mutableStateOf<List<Uri>>(
            DocumentFile.fromTreeUri(context, documentUri)
                ?.findFile("play")
                ?.listFiles()
                ?.filter { file ->
                    val name = file.name ?: return@filter false
                    Log.d("FileList", "Found file: $name")
                    file.isFile && (
                            name.endsWith(".mp3", ignoreCase = true) ||
                            name.endsWith(".aac", ignoreCase = true)
                            )
                }
                ?.map { it.uri }  // ← Uri を抽出
                ?: emptyList()
        )
    }

    // 再生リスト
    var internalList by remember {
        mutableStateOf<List<Uri>>(
            DocumentFile.fromTreeUri(context, documentUri)
                ?.findFile("play")
                ?.listFiles()
                ?.filter { it.isFile && it.name?.endsWith(".mp3", true) == true }
                ?.map { it.uri } ?: emptyList()
        )
    }

    // 状態
    var expandedMenuUri by remember { mutableStateOf<Uri?>(null) }
    var currentIndex by remember { mutableStateOf(0) }
    var currentUri by remember { mutableStateOf<Uri?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var isShuffle by remember { mutableStateOf(false) }
    var isLoop by remember { mutableStateOf(false) }
    var fixedFirstUri by remember { mutableStateOf<Uri?>(null) }

    // シャッフル管理
    var shuffledList by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var shuffledIndex by remember { mutableStateOf(0) }

    // 初期値
    LaunchedEffect(internalList) {
        if (currentUri == null && internalList.isNotEmpty()) {
            currentUri = internalList.first()
            currentIndex = 0
        }
    }

    // ファイル追加ランチャー
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            onUserInteraction()
            val copiedUris = uris.mapNotNull { sourceUri ->
                copyUriToPlayFolder(context, documentUri, sourceUri)
            }
            if (copiedUris.isNotEmpty()) {
                internalList = internalList + copiedUris
                if (currentUri == null) {
                    currentIndex = 0
                    currentUri = internalList.firstOrNull()
                }
            }
        }
    )

    // UI
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 再生・ポーズボタン
            Button(
                onClick = {
                    onUserInteraction()
                    if (isPlaying) {
                        playbackManager.pause("normal")
                        isPlaying = false
                        isPaused = true
                    } else {
                        if (isPaused) {
                            playbackManager.resume("normal")
                        } else {
                            RadioSession.updateStationPlayTimeAndSwitch("")
                            playbackManager.registerSource("normal", 1) { event ->
                                when (event) {
                                    "stopped" -> {
                                        // 完全停止 → callback解除
//                                        playbackManager.unregisterSource("normal")
                                        isPlaying = false
                                        isPaused = false
                                    }
                                    "ended" -> {
//                                        if (event != "ended") return@registerSource
                                        if (isShuffle) {
                                            // シャッフル再生
                                            if (shuffledIndex + 1 < shuffledList.size) {
                                                shuffledIndex++
                                                currentUri = shuffledList[shuffledIndex]
                                                playbackManager.play(
                                                    "normal",
                                                    currentUri!!.toString()
                                                )
                                                isPlaying = true
                                                isPaused = false
                                            } else if (isLoop) {
                                                // ループONで再シャッフル
                                                val reshuffled =
                                                    internalList.shuffled().toMutableList()
                                                fixedFirstUri?.let { fixed ->
                                                    if (reshuffled.remove(fixed)) {
                                                        reshuffled.add(0, fixed)
                                                    }
                                                }
                                                shuffledList = reshuffled
                                                shuffledIndex = 0
                                                currentUri = reshuffled[0]
                                                playbackManager.play(
                                                    "normal",
                                                    currentUri!!.toString()
                                                )
                                                isPlaying = true
                                                isPaused = false
                                            } else {
                                                // 再生終了
                                                isPlaying = false
                                                isPaused = false
                                            }
                                        } else {
                                            // 通常再生
                                            if (currentIndex + 1 < internalList.size) {
                                                currentIndex++
                                                currentUri = internalList[currentIndex]
                                                playbackManager.play(
                                                    "normal",
                                                    currentUri!!.toString()
                                                )
                                                isPlaying = true
                                                isPaused = false
                                            } else if (isLoop) {
                                                // ループON
                                                currentIndex = 0
                                                currentUri = internalList.firstOrNull()
                                                currentUri?.let {
                                                    playbackManager.play("normal", it.toString())
                                                    isPlaying = true
                                                    isPaused = false
                                                }
                                            } else {
                                                isPlaying = false
                                                isPaused = false
                                            }
                                        }
                                    }
                                }
                            }
                            // 初回再生
                            if (isShuffle) {
                                val shuffled = internalList.shuffled().toMutableList()
                                fixedFirstUri?.let { fixed ->
                                    if (shuffled.remove(fixed)) {
                                        shuffled.add(0, fixed)
                                    }
                                }
                                shuffledList = shuffled
                                shuffledIndex = 0
                                currentUri = shuffledList[0]
                            } else {
                                currentUri = internalList.getOrNull(currentIndex)
                            }
                            currentUri?.let {
                                playbackManager.play("normal",it.toString())
                            }
                        }
                        isPlaying = true
                        isPaused = false
                    }
                },
                enabled = currentUri != null
            ) {
                val label = if (isPlaying) "⏸ ポーズ" else "▶ 再生"
                Text(label)
            }

            // 停止ボタン
            Button(
                onClick = {
                    onUserInteraction()
                    playbackManager.stop("normal")
                    isPlaying = false
                    isPaused = false
                },
                enabled = isPlaying || isPaused
            ) {
                Text("⏹ 停止")
            }

            // シャッフル
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = isShuffle,
                    onCheckedChange = {
                        onUserInteraction()
                        isShuffle = it
                    }
                )
                Text("シャッフル")
            }

            // ループ
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = isLoop,
                    onCheckedChange = {
                        onUserInteraction()
                        isLoop = it
                    }
                )
                Text("ループ")
            }
        }

        // リスト
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(internalList) { uri ->
                val isExpanded = expandedMenuUri == uri

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onUserInteraction()
                            currentIndex = internalList.indexOf(uri)
                            currentUri = uri
                            expandedMenuUri = uri
                        }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 1曲目固定ラジオボタン
                    RadioButton(
                        selected = (uri == fixedFirstUri),
                        onClick = {
                            onUserInteraction()
                            fixedFirstUri = if (fixedFirstUri == uri) null else uri
                        }
                    )

                    Text(getFileNameFromUri(context, uri), fontSize = 18.sp)
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = {
                        onUserInteraction()
                        expandedMenuUri = uri
                    }) {
                        Icon(Icons.Default.MoreVert, contentDescription = null)
                    }
                }

                if (isExpanded) {
                    DropdownMenu(
                        expanded = true,
                        onDismissRequest = {
                            onUserInteraction()
                            expandedMenuUri = null
                        }
                    ) {
                        DropdownMenuItem(
                            text = { Text("📂 追加") },
                            onClick = {
                                onUserInteraction()
                                filePickerLauncher.launch(arrayOf("audio/*"))
                                expandedMenuUri = null
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("🗑 削除") },
                            onClick = {
                                onUserInteraction()

                                // 実ファイルの削除を追加
                                val playFolder = DocumentFile.fromTreeUri(context, documentUri)
                                    ?.findFile("play")

                                playFolder?.listFiles()
                                    ?.firstOrNull { it.uri == uri }
                                    ?.let { file ->
                                        val result = file.delete()
                                        Log.d("FileDelete", "Deleted file: ${file.name}, success = $result")
                                    }

                                // リストからも除外
                                val newList = internalList.filter { it != uri }
                                internalList = newList
                                currentUri = newList.getOrNull(currentIndex).also {
                                    if (it == null) currentIndex = 0
                                }
                                expandedMenuUri = null
                            }
                        )
                    }
                }
            }

            if (internalList.isEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onUserInteraction()
                                filePickerLauncher.launch(arrayOf("audio/*"))
                            }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("💡 登録・削除はポップアップメニューから操作できます。", color = Color.Gray)
                    }
                }
            }
        }
    }
}

// ファイル名取得
private fun getFileNameFromUri(context: Context, uri: Uri): String {
    val cursor = context.contentResolver.query(uri, null, null, null, null)
    cursor?.use {
        if (it.moveToFirst()) {
            val idx = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) return it.getString(idx)
        }
    }
    return uri.lastPathSegment ?: "unknown"
}

// ファイルコピー
private fun copyUriToPlayFolder(context: Context, docTreeUri: Uri, sourceUri: Uri): Uri? {
    return try {
        val root = DocumentFile.fromTreeUri(context, docTreeUri) ?: return null
        val playDir = root.findFile("play") ?: root.createDirectory("play")
        val fileName = getFileNameFromUri(context, sourceUri)
        // 拡張子からMIMEタイプを決定
        val mimeType = when {
            fileName.endsWith(".mp3", ignoreCase = true) -> "audio/mpeg"
            fileName.endsWith(".aac", ignoreCase = true) -> "audio/aac"
            else -> "application/octet-stream"  // 不明な拡張子
        }

// MIMEタイプを使って createFile
        val targetFile = playDir?.createFile(mimeType, fileName) ?: return null
//        val targetFile = playDir?.createFile("audio/mpeg", fileName) ?: return null

        context.contentResolver.openInputStream(sourceUri)?.use { input ->
            context.contentResolver.openOutputStream(targetFile.uri)?.use { output ->
                input.copyTo(output)
            }
        }

        targetFile.uri
    } catch (e: Exception) {
        e.printStackTrace()
        return null
    }
}


*/
*/
*/
