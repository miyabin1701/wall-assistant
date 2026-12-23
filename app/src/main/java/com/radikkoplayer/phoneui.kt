//phoneui.kt

package com.radikkoplayer.phone

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.heightIn
import android.content.Context
import android.media.AudioManager
import android.util.Log
import androidx.compose.animation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.layout.onGloballyPositioned

import com.radikkoplayer.playback.PlaybackManager
import com.radikkoplayer.sip.SipManager
import com.radikkoplayer.sip.SipSettingsScreen
import com.radikkoplayer.sip.IncomingCallOverlay
import com.radikkoplayer.ui.LcarsColors

/*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
//import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp


import androidx.compose.material3.*
//import androidx.compose.ui.Modifier
//import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
//import androidx.compose.foundation.shape.RoundedCornerShape
import com.radikkoplayer.ui.ClockOverlayController

//import androidx.compose.ui.Alignment

//import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
//import android.media.AudioManager
import android.util.Log
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
//import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
//import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
//import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.radikkoplayer.playback.PlaybackManager
//import com.radikkoplayer.radar.RadarScreen
//import com.radikkoplayer.clock.ClockOverlayController
//import androidx.compose.foundation.gestures
//import androidx.compose.foundation.gestures.detectTapGestures

//package com.radikkoplayer

import android.content.Context
import android.media.AudioManager
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.radikkoplayer.sip.*
import com.radikkoplayer.sip.SipManager
import com.radikkoplayer.sip.SipLineState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset

// 追加インポート（なければ入れてください）
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Rect
//import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.radikkoplayer.ui.LcarsColors
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned

//import androidx.compose.ui.graphics.Path
//import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
//import androidx.compose.ui.graphics.drawscope.Stroke
//import androidx.compose.ui.graphics.Color
//import androidx.compose.ui.geometry.Offset
//import androidx.compose.ui.geometry.Rect
//import androidx.compose.ui.geometry.Size

//import androidx.compose.ui.graphics.Path
//import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
//import androidx.compose.ui.graphics.drawscope.Fill
//import androidx.compose.ui.graphics.drawscope.Stroke
//import androidx.compose.ui.graphics.Color
//import androidx.compose.ui.geometry.Offset
//import androidx.compose.ui.geometry.Rect
//import androidx.compose.ui.geometry.Size
//import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawStyle
*/



// ===============================
// SIP UI Models
// ===============================
data class SipState(
    val lines: List<SipLineState> = emptyList(),
    val activeLine: String = ""
)

data class SipLineState(
    val number: String,
    val status: String
)


@Composable
fun PhoneUi(
    playbackManager: PlaybackManager,
    onUserInteraction: () -> Unit
) {
    val context = LocalContext.current

    // --- SIP状態（仮） ---
    val sipState = remember {
        SipState(
            lines = listOf(
                SipLineState(number = "6001", status = "接続中"),
                SipLineState(number = "6002", status = "未接続")
            ),
            activeLine = "6001"
        )
    }

    // 非通話中 = false / 通話中 = true
    var inCall by remember { mutableStateOf(false) }

    // 相手側で切れた・着信が来た場合も通話中表示を実際の回線状態に合わせる
    val sipChannels by SipManager.channels.collectAsState()
    LaunchedEffect(sipChannels) {
        val busy = sipChannels.any { it.status != "IDLE" }
        if (busy) inCall = true
        else if (inCall && sipChannels.all { it.status == "IDLE" }) inCall = false
    }

    // 発信番号
    var outgoingLine by remember { mutableStateOf(SipManager.defaultLineId()) }

    // 入力中番号（発信前のみ有効）
    var dialInput by remember { mutableStateOf("") }
    var cursorPos by remember { mutableStateOf(0) }

    // 通話が終わったら（全回線が空いたら）入力した番号を消す
    var wasInCall by remember { mutableStateOf(false) }
    LaunchedEffect(inCall) {
        if (wasInCall && !inCall) {
            dialInput = ""
            cursorPos = 0
        }
        wasInCall = inCall
    }

    // 発着信履歴（↑↓で送る位置: -1 = 履歴を出していない）
    val history by com.radikkoplayer.sip.CallHistoryStore.recent.collectAsState()
    var historyIndex by remember { mutableStateOf(-1) }
    var showHistory by remember { mutableStateOf(false) }
    // 上部の「不在着信」表示から来た時は履歴を開く。履歴を開いたら不在着信は確認済み
    val showHistoryRequest by com.radikkoplayer.sip.CallHistoryStore.showHistoryRequest.collectAsState()
    LaunchedEffect(showHistoryRequest) {
        if (showHistoryRequest && history.isNotEmpty()) showHistory = true
        com.radikkoplayer.sip.CallHistoryStore.consumeShowHistoryRequest()
    }
    LaunchedEffect(showHistory) {
        if (showHistory) com.radikkoplayer.sip.CallHistoryStore.markMissedSeen()
    }
    fun setDial(number: String) {
        dialInput = number
        cursorPos = number.length
    }
    // 履歴（リダイヤル・履歴の一覧）から出した番号。そのまま発信したら、その相手と最後に話した回線からかける
    var dialFromHistory by remember { mutableStateOf<String?>(null) }
    // ABC: 外部の IP 電話サービスの回線がある時だけ、キーボードで名前（yourname@sip.linphone.org など）を入れられる
    val sipAccounts by SipManager.accounts.collectAsState()
    val hasExternalLine = sipAccounts.any { SipManager.isExternalSlot(it.slot) }
    var showAbcInput by remember { mutableStateOf(false) }
    if (showAbcInput) {
        var text by remember { mutableStateOf(dialInput) }
        val focus = remember { androidx.compose.ui.focus.FocusRequester() }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showAbcInput = false },
            title = { Text("相手の名前（SIPアドレス）") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.OutlinedTextField(
                        value = text, onValueChange = { text = it.trim() }, singleLine = true,
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 22.sp),
                        placeholder = { Text("例 name@sip.linphone.org") },
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                            // Uri だと Gboard が日本語（ローマ字かな）のまま開くので、英字だけのキーボードにする
                            keyboardType = androidx.compose.ui.text.input.KeyboardType.Ascii,
                            capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.None,
                            autoCorrect = false,
                            imeAction = androidx.compose.ui.text.input.ImeAction.Done),
                        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = {
                            setDial(text); showAbcInput = false
                        }),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus)
                    )
                    Text("@ から後ろを省くと、外部の IP 電話サービスの回線の登録先宛てになります。", fontSize = 13.sp)
                }
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { setDial(text); showAbcInput = false }) { Text("決定") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { showAbcInput = false }) { Text("やめる") } }
        )
        // ダイアログの窓ができてからでないとフォーカスが取れず、キーボードが出ない
        val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(300)
            runCatching { focus.requestFocus() }
            keyboard?.show()
        }
    }

    var lineStatus1 by remember { mutableStateOf("未使用") }
    var lineStatus2 by remember { mutableStateOf("使用中") }
    var dialPadWidthDp by remember { mutableStateOf(260.dp) }
    var showSipSettings by remember { mutableStateOf(false) }
    var askSettingsPin by remember { mutableStateOf(false) }
    var showRecordings by remember { mutableStateOf(false) }
    var showCallManager by remember { mutableStateOf(false) }

    // 電話帳: Android の連絡先から番号を1件選んで番号欄へ（READ_CONTACTS 権限は不要）
    val contactPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        context.contentResolver.query(
            uri, arrayOf(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null
        )?.use { c ->
            if (c.moveToFirst()) {
                val number = c.getString(0).orEmpty().filter { it.isDigit() || it == '+' || it == '*' || it == '#' }
                dialInput = number
                cursorPos = number.length
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
//            .padding(8.dp)
    ) {

        // ★★★ 最初に横３分割する Row ★★★
        Row(modifier = Modifier.fillMaxSize()) {

            // -----------------------------------------------------
            // 左パネル（固定幅）
            // -----------------------------------------------------
            LeftSideButtons(
                inCall = inCall,
                dialInput = dialInput,
                onSipSettings = { askSettingsPin = true },
                onRecordings = { showRecordings = true },
                onCallManager = { showCallManager = true },
                onContacts = {
                    runCatching {
                        contactPicker.launch(
                            android.content.Intent(
                                android.content.Intent.ACTION_PICK,
                                android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI
                            )
                        )
                    }
                },
                onCall = {
                    onUserInteraction()
                    if (dialInput.isEmpty()) {
                        // リダイヤル: 番号が空なら最後にかけた番号を出す（もう一度押すと発信）
                        history.firstOrNull { it.direction == "out" }?.let { setDial(it.number); dialFromHistory = it.number }
                    } else if (dialInput == dialFromHistory) {
                        SipManager.callBack(outgoingLine, dialInput)
                        inCall = true
                    } else {
                        SipManager.makeCall(outgoingLine, dialInput)
                        inCall = true
                    }
                },
                onHangup = {
                    onUserInteraction()
                    SipManager.hangup()
                    inCall = false
                },
                // 最後の着信（不在含む）へかけ直す
                onCallback = {
                    com.radikkoplayer.sip.CallHistoryStore.lastIncomingNumber()?.let { number ->
                        setDial(number)
                        SipManager.callBack(outgoingLine, number)   // 着信した回線からかけ直す
                        inCall = true
                    }
                },
                modifier = Modifier.width(140.dp)   // ← 左幅固定
            )

            // ★LCARS風ジョイントパネル描画★
            // ← ダイヤルの上のライン＋Rコーナー
//            LcarsSeparator(
//                leftPanelWidthDp = 170.dp
//            )

            /*            LcarsJointShape(
                            modifier = Modifier
                                .matchParentSize()   // ← 中央エリア全体に広げておく
                        )
                        */
/*            LcarsSectionDivider(
/            modifier = Modifier
                .matchParentSize()   // ← 中央エリア全体に広げておく
/
            )
*/

                // -----------------------------------------------------
            // 中央（ダイヤル、番号編集など）
            // -----------------------------------------------------
            Column(
                modifier = Modifier
                    .weight(1f)               // ← ★中央は余り全部
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // ダイヤルボタンと同じ横幅を計算
                // 100dp（ボタン幅）×3列 + 14dp（間隔）×2
                val dialButtonWidth = 100.dp
                val dialButtonSpacing = 14.dp
                val editorWidth = dialButtonWidth * 3f + dialButtonSpacing * 2f

                LcarsTopJointShape(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp),   // 必要に応じて調整
                    barHeight = 32.dp,
                    radius = 52.dp,
                    leftWidth = 0.dp,  // 左パネルの幅に合わせる
                    barY = 40.dp         // バー中心の Y
                )

//                Spacer(Modifier.height(12.dp))

                LcarsDialEditorGroup(
                    lineStatus1 = lineStatus1,
                    lineConnected1 = true,
                    lineStatus2 = lineStatus2,
                    lineConnected2 = false,
                    number = dialInput,
                    cursorPos = cursorPos,
                    onNumberChange = { dialInput = it },
                    onCursorChange = { cursorPos = it },
                    // ↑: 古い履歴へ / ↓: 新しい履歴へ、最新より先は入力クリア
                    onHistoryUp = {
                        if (!inCall && history.isNotEmpty()) {
                            historyIndex = (historyIndex + 1).coerceAtMost(history.size - 1)
                            setDial(history[historyIndex].number)
                        }
                    },
                    onHistoryDown = {
                        if (!inCall) {
                            if (historyIndex > 0) {
                                historyIndex--
                                setDial(history[historyIndex].number)
                            } else {
                                historyIndex = -1
                                setDial("")
                            }
                        }
                    },
                    onBackspace = {
                        if (cursorPos > 0) {
                            dialInput = dialInput.removeRange(cursorPos - 1, cursorPos)
                            cursorPos--
                        }
                    },
                    onBackspaceLong = {
                        historyIndex = -1
                        setDial("")
                    },
                    onNumberFieldClick = { if (!inCall && history.isNotEmpty()) showHistory = true },
                    historyItems = history,
                    showHistory = showHistory,
                    onDismissHistory = { showHistory = false },
                    onPickHistory = { entry ->
                        historyIndex = history.indexOf(entry)
                        setDial(entry.number)
                        dialFromHistory = entry.number
                        showHistory = false
                    },
                    onDeleteHistory = { entry -> com.radikkoplayer.sip.CallHistoryStore.delete(entry.id) },
                    // L1/L2 = SIP の2チャンネル（キャッチホン）。押した回線を通話にし、他方は保留
                    isAnalogTwoLine = inCall,
                    selectedLine = sipChannels.firstOrNull { it.status == "CONFIRMED" }?.channel?.plus(1) ?: 0,
                    onSelectLine = { line -> SipManager.switchToChannel(line - 1) },
                    lineStates = sipChannels.map { it.status },
                    onAbc = if (hasExternalLine && !inCall) ({ showAbcInput = true }) else null,
                    modifier = Modifier
//                    width = editorWidth   // ← DialPad 幅と合わせるなら計算できます
                )

/*
                DialEditorGroup(
                    line1State = lineStatus1,
                    line2State = lineStatus2,
                    number = dialInput,
                    cursorPos = cursorPos,
                    onNumberChange = { dialInput = it },
                    onCursorChange = { cursorPos = it },
                    onHistoryUp = { /* TODO: 前回履歴へ */ },
                    onHistoryDown = { /* TODO: 次の履歴 or クリア */ },
                    onBackspace = {
                        if (cursorPos > 0) {
                            dialInput = dialInput.removeRange(cursorPos - 1, cursorPos)
                            cursorPos--
                        }
                    },
                    width = editorWidth   // ← DialPad 幅と合わせるなら計算できます
                )
                */
/*
                                PhoneNumberEditor(
                                    number = dialInput,
                                    cursorPos = cursorPos,
                                    widthDp = editorWidth,          // ★ ダイヤル3列分の幅を渡す
                                    onNumberChange = { dialInput = it },
                                    onCursorChange = { cursorPos = it },
                                    enabled = !inCall
                                )
*/
                Spacer(Modifier.height(8.dp))

//                LcarsDivider(color = LcarsColors.DARK_YOUNG_GRASS)   // 区切りバー！

                // 2) LCARS 接続ラインを上から重ねる（中央ペインに限定して配置）
                // LCARS 接続ライン（中央の 0.35 の位置）
//                LcarsConnectorBar(
//                    leftPanelWidthDp = 170.dp,
//                    barYRatio = 0.40f     // ← ここで上下位置調整可能
//                )

                LcarsJointShape(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),   // 円弧全体のキャンバス高さ
//                    yPosition = 40.dp    // キャンバスの中央に描く
                )

                Spacer(Modifier.height(12.dp))

                DialPad(
                    inCall = inCall,
                    onDigit = { digit ->
                        onUserInteraction()
                        if (!inCall) {
                            // 編集モード：カーソル位置に挿入
                            dialInput =
                                dialInput.substring(0, cursorPos) +
                                        digit +
                                        dialInput.substring(cursorPos)
                            cursorPos++
                        } else {
                            // 通話中 → DTMF送信
                            SipManager.sendDtmf(outgoingLine, digit)
                        }
                    }
                )

                // 2) LCARS 接続ラインを上から重ねる（中央ペインに限定して配置）
                // LCARS 接続ライン（中央の 0.35 の位置）
/*
                LcarsConnectorBar(
                    leftPanelWidthDp = 170.dp,
                    barYRatio = 0.60f     // ← ここで上下位置調整可能
                )
*/
                /*
                LcarsJointShape(
                    modifier = Modifier
                        .fillMaxSize(),         // ← CenterArea だけ
                    barY = 0.2f //0.60f               // ← コールバックと電話帳の間あたり
                )
*/
                /*
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // …上側：ラインステータス＋番号入力＋ダイヤルパッド…

                    Spacer(Modifier.height(16.dp))

                    // 🔻 LCARS風ジョイント＋スロットバー
                    LcarsJointShape(
                        modifier = Modifier.fillMaxSize(),
//                        modifier = Modifier.matchParentSize(),
                        leftWidth = 0.dp
                    )
                }
*/
            }

            // -----------------------------------------------------
            // 右パネル（固定幅） ← これでダイヤルに潰されない
            // -----------------------------------------------------
            Column(
                modifier = Modifier
                    .width(90.dp)       // ← ★先に幅確保
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("受話音量", color = Color.White)
                CallVolumeSlider(Modifier.weight(1f).padding(vertical = 8.dp))

                    /*
                    VerticalVolumeSlider(
                        onVolumeChange = { v ->
                            SipManager.setCallVolume(v)
                        }
                    )
                     */
            }
        }
        if (askSettingsPin) {
            com.radikkoplayer.sip.SettingsPinDialog(
                onOk = { askSettingsPin = false; showSipSettings = true },
                onDismiss = { askSettingsPin = false }
            )
        }

        if (showSipSettings) {
            SipSettingsScreen(onClose = { showSipSettings = false })
        }
        if (showRecordings) {
            com.radikkoplayer.sip.RecordingsScreen(onClose = { showRecordings = false })
        }
        if (showCallManager) {
            com.radikkoplayer.Callmanager.ui.CallManagerScreen(
                onUserInteraction = onUserInteraction,
                onClose = { showCallManager = false },
                onDial = { number ->
                    dialInput = number
                    cursorPos = number.length
                    showCallManager = false
                },
                // コールバックボタンと同じく、番号欄に出してから、その相手と最後に話した回線で発信
                onCall = { number ->
                    setDial(number)
                    showCallManager = false
                    SipManager.callBack(outgoingLine, number)
                    inCall = true
                }
            )
        }
        // 着信表示は MainActivity で全画面の上に出す
    }
}


@Composable
fun LcarsJointShape(
    modifier: Modifier = Modifier,
    barHeight: Dp = 28.dp,
    radius: Dp = 48.dp,          // ← この半径を変えると「膨らみ量」が変わる
    leftWidth: Dp = 0.dp       // 左ペイン幅
) {
    Canvas(modifier = modifier) {

        val barH = barHeight.toPx()
        val r = radius.toPx()
        val leftX = leftWidth.toPx()

        // --- 1) 上の半円（右に膨らむ）
        drawArc(
            color = LcarsColors.frameColor,
            startAngle = 180f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(leftX/* - r*/ - barH / 2f, size.height * 0.2f /*- barH / 2 - r*/),
            size = Size(r * 2, r * 2),
            style = Stroke(barH, cap = StrokeCap.Round)
        )

        // --- 2) 下の半円（右に膨らむ）
        drawArc(
            color = LcarsColors.frameColor,
            startAngle = 90f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(leftX /*- r*/ - barH / 2f, size.height * 0.2f /*+ barH / 2*/ - 2*r),
            size = Size(r * 2, r * 2),
            style = Stroke(barH, cap = StrokeCap.Round)
        )

        // --- 3) 横ライン（中央 → 右端）
        val y = size.height * 0.2f
        drawLine(
            color = LcarsColors.frameColor,
            start = Offset(leftX, y),
            end = Offset(size.width, y),
            strokeWidth = barH,
            cap = StrokeCap.Round
        )
    }
}


/*
@Composable
fun LcarsJointSlotBar(
    modifier: Modifier = Modifier,
    barColor: Color = LcarsColors.YOUNG_GRASS,
    // 左ペインの右端位置（6001ボタン列と中央エリアの境界）
    leftPanelWidthDp: Dp = 170.dp,
    // 横バーの太さ
    barThicknessDp: Dp = 14.dp,
    // 扇状部分の高さ
    jointHeightDp: Dp = 60.dp,
    // 画面全体の高さに対する縦位置（0.0〜1.0）
    verticalPosRatio: Float = 0.62f,
) {
    Canvas(modifier = modifier.fillMaxSize()) {

        val barThickness = barThicknessDp.toPx()
        val jointHeight = jointHeightDp.toPx()
        val panelRight = leftPanelWidthDp.toPx()

        val y = size.height * verticalPosRatio

        val halfBar = barThickness / 2f
        val halfJoint = jointHeight / 2f

        // 横バーの開始位置（扇の首の部分）
        val neckX = panelRight + halfJoint      // 好きなバランスでOK
        val barStartX = neckX
        val barEndX = size.width - 8.dp.toPx()

        // 3️⃣ 横のスロットバー
        drawLine(
            color = barColor,
            start = Offset(barStartX, y),
            end   = Offset(barEndX, y),
            strokeWidth = barThickness,
            cap = StrokeCap.Round
        )

        // 2️⃣ 真ん中の「扇状部分」：ベジェ２本で左にふくらませる
        val fanPath = Path().apply {
            // 右上（バーの上端）から開始
            moveTo(neckX, y - halfBar)

            // 右上 → 左上カーブ（左へふくらむ）
            quadTo(
                /* control */ x1 = panelRight + halfJoint * 0.2f,
                y1 = y - halfJoint,
                /* end     */ x2 = panelRight,
                y2 = y
            )

            // 左上 → 左下カーブ（左にふくらんだまま下へ）
            quadTo(
                /* control */ x1 = panelRight + halfJoint * 0.2f,
                y1 = y + halfJoint,
                /* end     */ x2 = neckX,
                y2 = y + halfBar
            )

            // 右下 → 右上でもどって閉じる
            close()
        }
        drawPath(fanPath, barColor)

        // 1️⃣ 左ペイン側の「丸端の縦弧」
        //   → パネルと同じ色で描いておくと、
        //      「左の太い柱」＋「扇」＋「バー」が一体に見える
        val pillarRadius = halfJoint
        val pillarCenter = Offset(panelRight, y)

        // 左の円弧（丸く見せるだけなので半円で十分）
        drawArc(
            color = barColor,
            startAngle = 90f,          // 下側から反時計回りに
            sweepAngle = 180f,         // 上側まで描く（左にふくらむ半円）
            useCenter = true,
            topLeft = Offset(
                x = pillarCenter.x - pillarRadius,
                y = pillarCenter.y - pillarRadius
            ),
            size = Size(pillarRadius * 2f, pillarRadius * 2f)
        )
    }
}
*/

/*
@Composable
fun LcarsJointBar(
    modifier: Modifier = Modifier,
    barHeightDp: Dp = 14.dp,          // 横バーの太さ
    leftArcRadiusDp: Dp = 40.dp,      // 左端の縦丸弧半径
    barColor: Color = LcarsColors.YOUNG_GRASS
) {
    Canvas(modifier = modifier) {

        val barHeight = barHeightDp.toPx()
        val radius = leftArcRadiusDp.toPx()

        val leftX = 0f
        val y = size.height / 2

        val barStartX = radius        // 扇状の右端
        val barEndX = size.width      // 横バー右端

        // ========= ① 左端の縦丸弧（円弧） =========
        drawArc(
            color = barColor,
            startAngle = -90f,        // 上 → 下へ180°
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(leftX - radius, y - radius),
            size = Size(radius * 2, radius * 2)
        )

        // ========= ② 扇状パーツ（縦弧 → 横バーをつなぐ） =========
        val path = Path().apply {
            moveTo(radius, y - barHeight / 2)       // 横バー上端の左
            lineTo(radius, y + barHeight / 2)       // 横バー下端の左
            lineTo(barEndX, y + barHeight / 2)      // 下 → 右
            lineTo(barEndX, y - barHeight / 2)      // 上 → 右
            close()
        }
        drawPath(
            path = path,
            color = barColor
        )

        // ========= ③ 横のスロットバー =========
        drawLine(
            color = barColor,
            start = Offset(barStartX, y),
            end = Offset(barEndX, y),
            strokeWidth = barHeight,
            cap = StrokeCap.Round
        )
    }
}
*/

/*
@Composable
fun LcarsJointShape(
    modifier: Modifier = Modifier,
    barY: Float,                // 0.0〜1.0（CenterArea内の割合）
//    leftPanelWidthDp: Dp = 170.dp
      leftPanelWidthDp: Dp = 0.dp
) {
    Canvas(modifier = modifier) {

        val leftX = leftPanelWidthDp.toPx()
        val lineY = size.height * barY      // ← これが“縦位置”になる
        val barHeight = 6.dp.toPx()
        val radius = barHeight * 2  //0.55f      // 丸み
        val color = LcarsColors.YOUNG_GRASS

        // 横ライン
        drawLine(
            color = color,
            start = Offset(leftX, lineY),
            end = Offset(size.width, lineY),
            strokeWidth = barHeight,
            cap = StrokeCap.Butt   // ← これが決定的に重要
//            cap = StrokeCap.Round
        )

        // 扇状パス
        val path = Path().apply {

            // 上端から開始
            moveTo(leftX, lineY - barHeight / 2)

            // 左側の丸カーブ（扇状）
            arcTo(
                Rect(
                    left = leftX - radius,
                    top = lineY - radius,
                    right = leftX + radius,
                    bottom = lineY + radius
                ),
                startAngleDegrees = -90f,   // 上から開始
                sweepAngleDegrees = 180f,   // 左方向に 180°
                forceMoveTo = false
            )

            // 下端へ戻る
            lineTo(leftX, lineY + barHeight / 2)

            close()
        }
//      drawPath(path, paint)

        drawPath(
            path = path,
            color = color
        )
    }
}
*/

/*
@Composable
fun LcarsConnectorBar(
    leftPanelWidthDp: Dp = 170.dp,   // 左メニュー幅と合わせる
    barYRatio: Float = 0.35f,        // 高さの比率（0.0〜1.0）
    barHeightDp: Dp = 26.dp,         // 扇部分の高さ
    lineStrokeDp: Dp = 14.dp         // 横ラインの太さ
) {
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { canvasSize = it.size }
    ) {

        if (canvasSize.height == 0) return@Canvas

        val leftX = leftPanelWidthDp.toPx()        // 左メニュー幅
        val y = canvasSize.height * barYRatio      // 配置位置（中央あたり）
        val pxH = barHeightDp.toPx()               // 扇の縦サイズ
        val pxW = 72.dp.toPx()                     // 扇の横伸び量（固定）
        val stroke = lineStrokeDp.toPx()           // 横バーの太さ

        val color = LcarsColors.YOUNG_GRASS

        // ============================
        // ① 扇状（くびれ）左接続パーツ
        // ============================
        val path = Path().apply {
            moveTo(leftX, y - pxH / 2)           // 左上
            cubicTo(
                leftX + pxW * 0.1f, y - pxH / 2,
                leftX + pxW * 0.9f, y - pxH * 0.1f,
                leftX + pxW, y
            )                                     // 中央
            cubicTo(
                leftX + pxW * 0.9f, y + pxH * 0.1f,
                leftX + pxW * 0.1f, y + pxH / 2,
                leftX, y + pxH / 2                // 左下
            )
            close()
        }

        drawPath(
            path = path,
            color = color,
            style = Fill
        )

        // ============================
        // ② 横バー（中央〜右）
        // ============================
        drawLine(
            color = color,
            start = Offset(leftX + pxW, y),
            end = Offset(canvasSize.width.toFloat(), y),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}
*/

/*
@Composable
fun LcarsSeparator(
    leftPanelWidthDp: Dp = 170.dp,   // 左ボタン列の実幅（あなたのUIでは170dp）
    lineYPercent: Float = 0.28f,     // 中央エリア内の高さ位置（0.0〜1.0）
    color: Color = LcarsColors.YOUNG_GRASS,
    lineWidth: Dp = 12.dp,
    cornerRadiusDp: Dp = 38.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxWidth().height(80.dp)) {

        val leftPanelWidth = leftPanelWidthDp.toPx()
        val strokeWidth = lineWidth.toPx()
        val radius = cornerRadiusDp.toPx()
        val y = size.height * lineYPercent

        // ● 横線（ダイヤルの上）
        drawLine(
            color = color,
            start = Offset(leftPanelWidth, y),
            end = Offset(size.width, y),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )

        // ● 左側 Rコーナー（扇状 / TNG風）
        drawRoundRect(
            color = color,
            topLeft = Offset(leftPanelWidth - radius, y - radius),
            size = Size(radius, radius * 2),
            cornerRadius = CornerRadius(radius, radius)
        )
    }
}
*/

/*
@Composable
fun LcarsJointShape(modifier: Modifier = Modifier) {

    Canvas(modifier = modifier) {

        val strokeWidth = 14.dp.toPx()
        val cornerRadius = 32.dp.toPx()

        val borderColor = LcarsColors.YOUNG_GRASS  // ← 線の色

        // 左列の右端位置（あなたのUIでは 170dp）
        val leftPanelWidth = 170.dp.toPx()

        // 上部の横線
        drawLine(
            color = borderColor,
            start = Offset(leftPanelWidth, size.height * 0.18f),
            end = Offset(size.width, size.height * 0.18f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )

        // 下部の横線
        drawLine(
            color = borderColor,
            start = Offset(leftPanelWidth, size.height * 0.52f),
            end = Offset(size.width, size.height * 0.52f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )

        // 左端Rコーナー（TNG風の“くびれ丸”）
        drawRoundRect(
            color = borderColor,
            topLeft = Offset(leftPanelWidth - cornerRadius, size.height * 0.18f),
            size = Size(cornerRadius, size.height * 0.34f),
            cornerRadius = CornerRadius(cornerRadius, cornerRadius)
        )
    }
}
*/
/*
@Composable
fun LcarsSectionDivider(/*modifier: Modifier = Modifier*/) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(20.dp)        // LCARS風バーの高さ
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {

            val r = size.height / 2f

            // 横バー
            drawRoundRect(
                color = LcarsColors.YELLOW_GREEN,
                size = Size(size.width, size.height),
                cornerRadius = CornerRadius(0f, 0f)
            )

            // 左端に R コーナーを付ける
            drawRoundRect(
                color = LcarsColors.YELLOW_GREEN,
                size = Size(r * 2, size.height),
                cornerRadius = CornerRadius(r, r)
            )
        }
    }
}
*/

@Composable
fun OutgoingLineSelector(
    currentLine: String,
    sipState: SipState,
    onSelectLine: (String) -> Unit,
    modifier: Modifier = Modifier.width(120.dp)
) {
    var expanded by remember { mutableStateOf(false) }

    // 現在選択中のライン情報
    val current = sipState.lines.firstOrNull { it.number == currentLine }
    val currentStatus = current?.status ?: ""
    val currentColor = if (currentStatus.contains("接続")) Color.Green else Color.Red

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = "発信番号",
            color = Color.White,
            fontSize = 16.sp
        )

        Box {
            // ▼ 閉じている時に見える部分
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.DarkGray)
                    .clickable { expanded = true }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = currentLine,
                    color = currentColor,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
                Text("▼", color = Color.White)
            }

            // ▼ ドロップダウンの中身
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                sipState.lines.forEach { line ->
                    val color =
                        if (line.status.contains("接続")) Color.Green else Color.Red

                    DropdownMenuItem(
                        text = {
                            Text(
                                text = line.number,
                                color = color,
                                fontSize = 18.sp
                            )
                        },
                        onClick = {
                            onSelectLine(line.number)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}


/**
 * 電話画面右端の受話音量（タブレットの通話音量 STREAM_VOICE_CALL を直接変える）。
 * 通話音量はスピーカー・Bluetooth ヘッドセットで別々に覚えられていて、ヘッドセットのボタンでも変わるので、
 * 表示は1秒ごとに今の値へ合わせる
 */
@Composable
fun CallVolumeSlider(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val stream = AudioManager.STREAM_VOICE_CALL
    val max = remember { audio.getStreamMaxVolume(stream).coerceAtLeast(1) }
    var level by remember { mutableStateOf(audio.getStreamVolume(stream)) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            if (!dragging) level = audio.getStreamVolume(stream)
            kotlinx.coroutines.delay(1000)
        }
    }
    Text("$level/$max", color = Color.Gray, fontSize = 15.sp)
    VerticalVolumeSlider(
        value = level.toFloat() / max,
        onDraggingChange = { dragging = it },
        onValueChange = { v ->
            val newLevel = Math.round(v * max)
            if (newLevel != level) {
                level = newLevel
                // 通話中以外や、端末の都合で変えられないこともあるので失敗しても落とさない
                runCatching { audio.setStreamVolume(stream, newLevel, 0) }
            }
        },
        modifier = modifier
    )
}

@Composable
fun VerticalVolumeSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onDraggingChange: (Boolean) -> Unit = {}
) {
    val knobSize = 28.dp
    var sliderHeightPx by remember { mutableStateOf(1f) }
    val knobPx = with(LocalDensity.current) { knobSize.toPx() }

    Box(
        modifier = modifier
            .width(40.dp)
            .background(Color.DarkGray, RoundedCornerShape(20.dp))
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.first()
                        onDraggingChange(change.pressed)
                        if (change.pressed) {
                            // ノブの中心が上端〜下端を動く範囲で 0〜1 にする
                            val travel = (sliderHeightPx - knobPx).coerceAtLeast(1f)
                            val newValue = 1f - (change.position.y - knobPx / 2) / travel
                            onValueChange(newValue.coerceIn(0f, 1f))
                            change.consume()
                        }
                    }
                }
            }
            .onGloballyPositioned {
                sliderHeightPx = it.size.height.toFloat()
            }
    ) {
        // ノブ描画（value 0 = 下端、1 = 上端）
        val travelDp = with(LocalDensity.current) { (sliderHeightPx - knobPx).coerceAtLeast(0f).toDp() }
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .offset(y = -travelDp * value.coerceIn(0f, 1f))
                .size(knobSize)
                .background(Color.White, CircleShape)
        )
    }
}


/*
@Composable
fun VerticalVolumeSlider(
    modifier: Modifier = Modifier,
    initialValue: Float = 0.5f,
    onVolumeChange: (Float) -> Unit
) {
    var value by remember { mutableStateOf(initialValue.coerceIn(0f, 1f)) }

    val trackWidth: Dp = 6.dp
    val knobRadius: Dp = 10.dp
    val density = LocalDensity.current
    val knobRadiusPx = with(density) { knobRadius.toPx() }

    Box(
        modifier = modifier
            .width(40.dp)         // スライダの「太さ」
            .fillMaxHeight()      // 右カラムの縦いっぱいまで伸びる
            .pointerInput(Unit) {
                detectDragGestures(
                    onDrag = { change: PointerInputChange, dragAmount: Offset ->
                        change.consume()

                        val h = size.height.toFloat()
                        if (h > 0f) {
                            // dragAmount.y: 下方向が + なのでマイナスで反転
                            val delta = -dragAmount.y / h
                            val newValue = (value + delta).coerceIn(0f, 1f)
                            if (newValue != value) {
                                value = newValue
                                onVolumeChange(value)
                            }
                        }
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxHeight().width(40.dp)) {
            val w = size.width
            val h = size.height
            val centerX = w / 2f
            val trackPx = with(density) { trackWidth.toPx() }

            // トラック
            drawRoundRect(
                color = Color.DarkGray,
                topLeft = Offset(centerX - trackPx / 2f, 0f),
                size = Size(trackPx, h),
                cornerRadius = CornerRadius(trackPx / 2f, trackPx / 2f)
            )

            // ノブ位置（value: 0f = 下, 1f = 上 にしている）
            val knobY = (1f - value) * h
            val clampedY = knobY.coerceIn(knobRadiusPx, h - knobRadiusPx)

            drawCircle(
                color = Color.White,
                radius = knobRadiusPx,
                center = Offset(centerX, clampedY)
            )
        }
    }
}
*/


@Composable
fun Size(x0: Float, x1: Float) {
    TODO("Not yet implemented")
}


@Composable
fun LeftSideButtons(
    inCall: Boolean,
    onCall: () -> Unit,
    onHangup: () -> Unit,
    dialInput: String,
    onSipSettings: () -> Unit,
    onCallback: () -> Unit = {},
    onRecordings: () -> Unit = {},
    onCallManager: () -> Unit = {},
    onContacts: () -> Unit = {},
    modifier: Modifier = Modifier.width(120.dp)
) {
    val recording by SipManager.recording.collectAsState()
    // 発信番号ボタン: 通話していない時は選択中の番号（押すたびに切替）、通話中は通話している番号
    val accounts by SipManager.accounts.collectAsState()
    val selectedAccount by SipManager.selectedAccount.collectAsState()
    val channelsNow by SipManager.channels.collectAsState()
    val callAccount = channelsNow.firstOrNull { it.status == "CONFIRMED" }?.account
        ?: channelsNow.firstOrNull { it.status != "IDLE" }?.account
    val shownAccount = accounts.firstOrNull { it.slot == (if (inCall) callAccount ?: selectedAccount else selectedAccount) }
    val numberLabel = (shownAccount?.label ?: "") + if (!inCall && accounts.size > 1) " ⇄" else ""
    val numberColor = if (shownAccount?.status == "接続中") Color(0xFF33CC66) else Color.DarkGray

    Column(
        modifier = Modifier
            .width(210.dp)              // 左幅
            .widthIn(min = 150.dp)
            .background(LcarsColors.frameColor)    // ← LCARSフレーム色に変更
            .padding(top = 0.dp)             // ← ★ これを追加する！
            .padding(top = 20.dp)      // ← ★ ボタンだけ下げる
            .fillMaxHeight(),
//        verticalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.Top,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {

        if (!inCall) {
            // 非通話中ボタン
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {

                PhoneSideButton(
                    label = numberLabel,
                    backgroundColor = numberColor,   // 緑 = 登録済み（オンライン）、灰 = 未接続
                    width = 150.dp
                ) {
                    // オンフック時: 押すたびに発信番号を切り替え（2つ目の番号を登録している時）
                    SipManager.cycleOutgoingAccount()
                }

                PhoneSideButton("\uD83D\uDCDE", Color(0xFF33CC66), width = 150.dp) {
                    onCall()   // 📞 受話器マーク（番号が空ならリダイヤル番号を出す）
                }

                PhoneSideButton("コールバック", width = 150.dp) {
                    onCallback()
                }

                PhoneSideButton("電話帳", width = 150.dp) {
                    onContacts()
                }

                PhoneSideButton("録音一覧", width = 150.dp) {
                    onRecordings()
                }

                PhoneSideButton("着信管理", width = 150.dp) {
                    onCallManager()
                }

                // 長押しだけで開く。短く押しても何も起きないので、開き方を知らない人には分からない
                PhoneSideButton("SIP設定", width = 150.dp, onLongClick = onSipSettings) { }
            }
        } else {

            // 通話中ボタン（番号表示も同じ Column に入れて非通話中と同じ間隔にそろえる）
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {

                PhoneSideButton(
                    label = numberLabel,
                    backgroundColor = numberColor,
                    width = 150.dp
                ) {
                    // inCall 中は何もしない（通話している番号の表示だけ）
                }

                PhoneSideButton("切断", Color.Red, width = 150.dp) {
                    onHangup()
                }

                PhoneSideButton(
                    if (recording) "● 録音停止" else "録音",
                    backgroundColor = if (recording) Color(0xFFCC3333) else Color(0xFFCC8844),
                    width = 150.dp
                ) {
                    SipManager.toggleRecording()
                }

                PhoneSideButton("保留", width = 150.dp) {
                    SipManager.toggleHold()
                }

                // 今の出力先を表示し、押すとヘッドセット ⇔ スピーカーを切り替える
                val routeType by com.radikkoplayer.sip.SipTelecomBridge.routeType.collectAsState()
                val headsetAvailable by com.radikkoplayer.sip.SipTelecomBridge.headsetAvailable.collectAsState()
                val onHeadset = routeType == android.telecom.CallEndpoint.TYPE_BLUETOOTH ||
                    routeType == android.telecom.CallEndpoint.TYPE_WIRED_HEADSET
                PhoneSideButton(
                    if (onHeadset) "🎧 ヘッドセット" else "🔊 スピーカー",
                    // ヘッドセットがつながっているのにスピーカーで話している時は目立たせる
                    backgroundColor = when {
                        onHeadset -> Color(0xFF3366AA)
                        headsetAvailable -> Color(0xFF8844CC)
                        else -> Color(0xFFCC8844)
                    },
                    width = 150.dp
                ) {
                    SipManager.toggleSpeaker()
                }

                // 送話音量: 相手に「声が大きい／小さい」と言われた時に通話しながら変える（すぐ効き、次の通話にも残る）
                val ctx = androidx.compose.ui.platform.LocalContext.current
                var gainDb by remember { mutableStateOf(com.radikkoplayer.sip.MicGain.load(ctx)) }
                Column(Modifier.width(170.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("送話音量 " + (if (gainDb > 0) "+" else "") + "${gainDb}dB",
                        color = Color.White, fontSize = 16.sp)
                    Slider(
                        value = gainDb.toFloat(),
                        onValueChange = { v ->
                            val d = v.toInt()
                            if (d != gainDb) { gainDb = d; com.radikkoplayer.sip.MicGain.set(ctx, d) }
                        },
                        valueRange = com.radikkoplayer.sip.MicGain.MIN_DB.toFloat()..com.radikkoplayer.sip.MicGain.MAX_DB.toFloat(),
                        steps = com.radikkoplayer.sip.MicGain.MAX_DB - com.radikkoplayer.sip.MicGain.MIN_DB - 1,
                        colors = SliderDefaults.colors(thumbColor = Color(0xFFFF9966), activeTrackColor = Color(0xFFFF9966),
                            inactiveTrackColor = Color(0xFF443B4F))
                    )
                }
            }
        }
        // ▼ 最後に空白を追加して下までぴったり埋める
//        Spacer(modifier = Modifier.weight(1f))
    }
}


@Composable
fun LcarsTopJointShape(
    modifier: Modifier = Modifier,
    barHeight: Dp = 28.dp,
    radius: Dp = 48.dp,
    leftWidth: Dp = 170.dp,   // 左パネル幅
    barY: Dp = 0.dp           // 上部バーの Y 位置
) {
    Canvas(modifier = modifier) {

        val barH = barHeight.toPx()
        val r = radius.toPx()
        val leftX = leftWidth.toPx()
        val y = barY.toPx()

        // --- 1) 上の半円（左に膨らむ）
        // 上へはみ出した分は上部バー（同じ灰色）に重なって、そこにある不在着信ボタンなどを欠けさせるので切り取る
        clipRect(
            left = -size.width, top = 0f, right = size.width * 2f, bottom = size.height + r * 4f
        ) {
        drawArc(
            color = LcarsColors.frameColor,
            startAngle = 180f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(leftX/* - r*/ - barH / 2f, /*size.height * 0.2f*/ - barH / 2f /*- barH / 2 - r*/),
            size = Size(r * 2, r * 2),
            style = Stroke(barH, cap = StrokeCap.Round)
        )
        }
/*
        // --- 2) 下の半円（右に膨らむ）
        drawArc(
            color = LcarsColors.YOUNG_GRASS,
            startAngle = 90f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(leftX /*- r*/ - barH / 2f, size.height * 0.2f /*+ barH / 2*/ - 2*r),
            size = Size(r * 2, r * 2),
            style = Stroke(barH, cap = StrokeCap.Round)
        )
        */
/*
        // --- 上側の半円（右に膨らむ）
        drawArc(
            color = Color(0xFF757575),  // 上のバーと同じ色
            startAngle = 90f,           // ← 上向きに変更
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(leftX - r, y - r),
            size = Size(r * 2, r * 2),
            style = Stroke(barH, cap = StrokeCap.Round)
        )

 */
    }
}


@Composable
fun LcarsDialEditorGroup(
    lineStatus1: String,
    lineConnected1: Boolean,
    lineStatus2: String,
    lineConnected2: Boolean,
    number: String,
    cursorPos: Int,
    onNumberChange: (String) -> Unit,
    onCursorChange: (Int) -> Unit,
    onHistoryUp: () -> Unit,
    onHistoryDown: () -> Unit,
    onBackspace: () -> Unit,
    selectedLine: Int,              // ★ 追加：選択中ライン（1 or 2）
    onSelectLine: (Int) -> Unit,    // ★ 追加：ライン選択コールバック
    isAnalogTwoLine: Boolean,       // ★ 追加：選択可能かどうか
    modifier: Modifier = Modifier,
    onBackspaceLong: () -> Unit = {},                       // ⌫ 長押し: 全消去
    onNumberFieldClick: () -> Unit = {},                    // 番号欄タップ: 履歴ポップアップ
    historyItems: List<com.radikkoplayer.sip.CallHistoryEntry> = emptyList(),
    showHistory: Boolean = false,
    onDismissHistory: () -> Unit = {},
    onPickHistory: (com.radikkoplayer.sip.CallHistoryEntry) -> Unit = {},
    onDeleteHistory: (com.radikkoplayer.sip.CallHistoryEntry) -> Unit = {},
    lineStates: List<String> = emptyList(),                 // 各回線の状態（IDLE/INCOMING/CONFIRMED/HOLD…）
    onAbc: (() -> Unit)? = null                             // ABC: キーボードで名前（SIP アドレス）を入れる。外部の回線がある時だけ
) {

    Column(
        modifier = modifier
            // ABC ボタンがある時は広げる。名前（yourname@sip.linphone.org など）が長い時は、文字を小さくせず枠を横に広げる
            .width(when {
                number.length > 18 -> 800.dp
                onAbc != null -> 490.dp
                else -> 420.dp
            })
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {

        // ─────────────────────────────
        // 1行目：L1/L2 + 履歴/BSボタン
        // ─────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {

            // 左側：L1 / L2（上下矢印と同じミニボタンデザイン）
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {

                // L1
                LcarsMiniButtonSelectable(
                    label = "L1",
                    selected = (selectedLine == 1),
                    active = lineConnected1,
                    enabled = isAnalogTwoLine,
                    lineState = lineStates.getOrNull(0),
                ) { onSelectLine(1) }

                // L2
                LcarsMiniButtonSelectable(
                    label = "L2",
                    selected = (selectedLine == 2),
                    active = lineConnected2,
                    enabled = isAnalogTwoLine,
                    lineState = lineStates.getOrNull(1),
                ) { onSelectLine(2) }

                onAbc?.let { LcarsMiniButton("ABC", fontSize = 18.sp, onClick = it) }
            }

            // 右側：上下矢印 + BS
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LcarsMiniButton("↑") { onHistoryUp() }
                LcarsMiniButton("↓") { onHistoryDown() }
                LcarsMiniButton("⌫", onLongClick = onBackspaceLong) { onBackspace() }
            }
        }

        // ─────────────────────────────
        // 2行目：ダイヤル文字列表示
        // ─────────────────────────────
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .background(Color(0xFFFFCC99), RoundedCornerShape(18.dp))
                .clickable { onNumberFieldClick() }
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = number,
                color = Color.Black,
                // 長い時は枠を横に広げる（上の width）。それでも収まらないほど長い時だけ文字を小さくする
                fontSize = if (number.length > 36) 26.sp else 36.sp,
                maxLines = 1
            )
            CallHistoryPopup(
                expanded = showHistory,
                items = historyItems,
                onDismiss = onDismissHistory,
                onPick = onPickHistory,
                onDelete = onDeleteHistory
            )
        }
    }
}

/** 発着信履歴のポップアップ（タップで番号欄へ、長押しで履歴から削除） */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun CallHistoryPopup(
    expanded: Boolean,
    items: List<com.radikkoplayer.sip.CallHistoryEntry>,
    onDismiss: () -> Unit,
    onPick: (com.radikkoplayer.sip.CallHistoryEntry) -> Unit,
    onDelete: (com.radikkoplayer.sip.CallHistoryEntry) -> Unit
) {
    val timeFormat = remember { java.text.SimpleDateFormat("MM/dd HH:mm", java.util.Locale.JAPAN) }
    // 名前（yourname@sip.linphone.org など）が入っている時は、折り返さないように一覧を横に広げる
    val rowWidth = if (items.take(20).any { it.number.length > 13 }) 780.dp else 400.dp
    androidx.compose.material3.DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.background(Color(0xFF101018)).heightIn(max = 420.dp)
    ) {
        items.take(20).forEach { entry ->
            val (mark, color) = when (entry.direction) {
                "out" -> "発信" to Color(0xFF99CCFF)
                "missed" -> "不在" to Color(0xFFFF7766)
                "blocked" -> "拒否" to Color(0xFF888888)
                else -> "着信" to Color(0xFF99FF99)
            }
            Row(
                modifier = Modifier
                    .width(rowWidth)
                    .combinedClickable(onClick = { onPick(entry) }, onLongClick = { onDelete(entry) })
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(mark, color = color, fontSize = 18.sp, modifier = Modifier.width(56.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(entry.number, color = Color.White, fontSize = 24.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    // 着信時の迷惑判定（確認推奨以上の時だけ）と、その説明
                    val judged = com.radikkoplayer.sip.riskLabel(entry.risk)
                    if (judged != null || entry.note.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            judged?.let { (label, argb) ->
                                Text("⚠$label", color = Color(argb), fontSize = 14.sp,
                                    modifier = Modifier.padding(end = 6.dp))
                            }
                            // 要注意（迷惑・勧誘）と危険（詐欺など）は説明も判定と同じ色にする
                            val noteColor = judged?.takeIf { entry.risk >= 2 }?.let { Color(it.second) } ?: Color(0xFFBBBBBB)
                            if (entry.note.isNotBlank()) Text(entry.note, color = noteColor, fontSize = 13.sp,
                                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                }
                // どの番号（発信番号の表示名）での通話か
                if (entry.line.isNotBlank()) Text(entry.line, color = Color(0xFFFFCC99), fontSize = 14.sp, modifier = Modifier.padding(end = 8.dp))
                Text(timeFormat.format(java.util.Date(entry.time)), color = Color.Gray, fontSize = 16.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
            }
        }
        Text(
            "タップで番号欄へ ／ 長押しで履歴から削除",
            color = Color.Gray, fontSize = 13.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
    }
}


@Composable
fun LcarsMiniButtonSelectable(
    label: String,
    selected: Boolean,   // アナログ2回線の選択中状態
    active: Boolean,     // 通話中の状態（光電話でも使う）
    enabled: Boolean,    // 押せるかどうか（光電話では false）
    lineState: String? = null,   // SIP回線の状態が分かる場合はこちらで色分け
    onClick: () -> Unit
) {
    val bgColor =
        when (lineState) {
            "CONFIRMED" -> Color(0xFFCC4444)                      // 通話中（赤）
            "HOLD" -> Color(0xFFFFDD33)                           // 保留中（黄）
            "INCOMING" -> Color(0xFF33CC66)                       // 着信中（緑）
            "CALLING", "EARLY", "CONNECTING" -> Color(0xFF6699FF) // 発信中（青）
            "IDLE" -> Color(0xFFFF9933)
            else -> when {
                active -> Color(0xFFCC4444)        // 通話中（赤系）
                selected -> Color(0xFFFFBB55)      // 選択中（明るいオレンジ）
                else -> Color(0xFFFF9933)          // 通常（LCARSオレンジ）
            }
        }

    val borderColor = Color(0xFFFFDD99)

    Box(
        modifier = Modifier
            .height(44.dp)
            .background(bgColor, RoundedCornerShape(22.dp))
            .border(3.dp, borderColor, RoundedCornerShape(22.dp))
            .padding(horizontal = 18.dp)
            .clickable(enabled = enabled) { if (enabled) onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.Black, fontSize = 20.sp)
    }
}


@Composable
fun LcarsLineStatus(text: String, connected: Boolean) {
    val color = if (connected) Color(0xFF33CC66) else Color(0xFFCC4444)

    Box(
        modifier = Modifier
            .width(320.dp)
            .height(28.dp)
            .background(color.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.CenterStart
    ) {
        Text(
            text,
            color = Color.White,
            fontSize = 18.sp,
            modifier = Modifier.padding(start = 12.dp)
        )
    }
}


@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun LcarsMiniButton(
    label: String,
    onLongClick: (() -> Unit)? = null,
    fontSize: androidx.compose.ui.unit.TextUnit = 26.sp,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .width(64.dp)
            .height(54.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFFFF9933))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.Black, fontSize = fontSize, fontWeight = FontWeight.Bold)
    }
}


@Composable
fun LcarsDivider(
    color: Color = LcarsColors.LCARS_BAR_ORANGE,
    thickness: Dp = 12.dp,
    modifier: Modifier = Modifier
) {
    Box(
        modifier
            .fillMaxWidth()
            .height(thickness)
            .background(color, RoundedCornerShape(4.dp))
    )
}


/*
@Composable
fun DialEditorGroup(
    line1State: String,
    line2State: String,
    number: String,
    cursorPos: Int,
    onNumberChange: (String) -> Unit,
    onCursorChange: (Int) -> Unit,
    onHistoryUp: () -> Unit,
    onHistoryDown: () -> Unit,
    onBackspace: () -> Unit,
    width: Dp
) {

    Row(
        modifier = Modifier
            .width(width)
            .background(Color(0x22222222), RoundedCornerShape(12.dp))
            .border(1.dp, Color.White, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {

        // 左側（ステータス2行 + 番号編集）
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.Start
        ) {

            Text(
                "LINE1: $line1State",
                color = Color.White,
                fontSize = 20.sp
            )
            Text(
                "LINE2: $line2State",
                color = Color.White,
                fontSize = 20.sp
            )

            Spacer(Modifier.height(4.dp))

            // 番号ボックス
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black, RoundedCornerShape(8.dp))
                    .border(1.dp, Color.Gray, RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(
                    text = number,
                    color = Color.White,
                    fontSize = 32.sp
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        // 右側（↑、BS、↓）
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            SmallCircleButton("↑") { onHistoryUp() }
            Spacer(Modifier.height(6.dp))
            SmallCircleButton("BS") { onBackspace() }
            Spacer(Modifier.height(6.dp))
            SmallCircleButton("↓") { onHistoryDown() }
        }
    }
}
*/


@Composable
fun SmallCircleButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .background(Color.DarkGray, CircleShape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White, fontSize = 20.sp)
    }
}

/*
@Composable
fun PhoneNumberEditor(
    number: String,
    cursorPos: Int,
    widthDp: Dp = 300.dp,          // ← 追加
    onNumberChange: (String) -> Unit,
    onCursorChange: (Int) -> Unit,
    enabled: Boolean
) {
    // ★ 枠サイズを固定（電話番号 20 桁ぶん＋余白）
//    val boxWidth = 280.dp
    val boxHeight = 56.dp

    if (!enabled) {
        // 通話中 → 編集不可
        Text(
            number,
            color = Color.White,
            fontSize = 36.sp
        )
        return
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // ★ 枠＋凹みっぽい感じの表示エリア
        // ★ 入力表示エリア（枠付き）
        // --- 表示枠付きの番号エリア ---
        Box(
            modifier = Modifier
                .width(widthDp)                      // ★ ダイヤル3列分の幅
                .height(56.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF202020))
                .border(
                    width = 1.dp,
                    color = Color.LightGray,
                    shape = RoundedCornerShape(12.dp)
                )
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = number,
                color = Color.White,
                fontSize = 32.sp,
                maxLines = 1
            )
        }

        Spacer(Modifier.height(8.dp))

        // --- 下の操作ボタン列（BS / ↑ / ↓） ---
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {

            // BS（バックスペース）
            PhoneSideButton("BS", Color.DarkGray, width = 80.dp) {
                if (enabled && cursorPos > 0) {
                    val new = number.removeRange(cursorPos - 1, cursorPos)
                    onNumberChange(new)
                    onCursorChange(cursorPos - 1)
                }
            }

            // 履歴↑（仮の処理：今は何もしない）
            PhoneSideButton("↑", Color.DarkGray, width = 60.dp) {
                // TODO: 発信履歴から前の番号を持ってくる処理を後で実装
            }

            // 履歴↓（仮の処理：今は何もしない）
            PhoneSideButton("↓", Color.DarkGray, width = 60.dp) {
                // TODO: 履歴で下に進む・最下段でクリア、などを後で実装
            }
        }
    }
}
*/

@Composable
fun DialPad(
    inCall: Boolean,
    onDigit: (String) -> Unit
) {
    val buttons = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf("*", "0", "#")
    )

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        buttons.forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                row.forEach { digit ->
                    Box(
                        modifier = Modifier
                            .width(100.dp)          // ←ご要望で長めに
                            .height(60.dp)
                            .clip(RoundedCornerShape(30.dp))
                            .background(Color(0xFF6699FF))
                            .clickable { onDigit(digit) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = digit,
                            color = Color.Black,
                            fontSize = if (digit == "*") 40.sp else 30.sp, // ← ＊だけ大きく
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}


// --- ボタン ---
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun PhoneSideButton(
    label: String,
    backgroundColor: Color = Color(0xFFCC8844),
    modifier: Modifier = Modifier,
    width: Dp = 110.dp,
    height: Dp = 60.dp,
    enabled: Boolean = true,         // ★ 追加！
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(50.dp))
            .background(backgroundColor)
            .then(
                // 長押しのボタンは押した時の波紋も出さない
                if (onLongClick != null) Modifier.combinedClickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null, onClick = onClick, onLongClick = onLongClick)
                else Modifier.clickable(onClick = onClick)
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = Color.Black,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

