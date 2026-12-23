//  CallManagerScreen.kt
package com.radikkoplayer.Callmanager.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import com.radikkoplayer.SimplePlugin
import com.radikkoplayer.sip.CallHistoryStore

//import androidx.compose.ui.unit.IntOffset

//===============================
// データクラス定義（簡略版）
//===============================
enum class CallType { HISTORY, WHITELIST, BLACKLIST }

data class CallEntry(
    val id: Long,
    val number: String,
    val type: CallType,
    val count: Int = 1,
    val lastCall: Long = System.currentTimeMillis(),
    val risk: Int = -1,       // その番号の着信で出た一番重い迷惑判定
    val note: String = "",    // 直近の判定の説明
    val missed: Int = 0       // うち不在着信の回数
)

//===============================
// 管理画面本体（単体動作用）
//===============================


class SipPhoneScreen : SimplePlugin {

    override val id = "SIP電話"

    override fun onUnload() {
        // スレッド停止など
    }
}


@Composable
fun CallManagerScreen(
    onUserInteraction: () -> Unit,
    onClose: (() -> Unit)? = null,          // 電話画面から開いた時の「戻る」
    onDial: ((String) -> Unit)? = null,     // 選択番号を電話画面の番号欄へ
    onCall: ((String) -> Unit)? = null      // 選択番号へそのまま発信
) {
    val context = androidx.compose.ui.platform.LocalContext.current

    // --- 状態 ---
    var currentTab by remember { mutableStateOf(CallType.HISTORY) }
    var autoHangup by remember { mutableStateOf(CallHistoryStore.autoRejectBlack) }
    var selectedEntry by remember { mutableStateOf<CallEntry?>(null) }

    // --- 実データ: 着信履歴（番号ごとに集計）とホワイト／ブラックリスト ---
    val history by CallHistoryStore.recent.collectAsState()
    val lists by CallHistoryStore.lists.collectAsState()
    val listEntries by CallHistoryStore.listEntries.collectAsState()
    // 着信履歴を表示している間に来た不在着信も、見えているので確認済みにする
    LaunchedEffect(currentTab, history) {
        if (currentTab == CallType.HISTORY) CallHistoryStore.markMissedSeen()
    }
    val entries = remember(history, lists, currentTab) {
        when (currentTab) {
            CallType.HISTORY -> history.filter { it.direction != "out" }
                .groupBy { it.number }
                .map { (number, calls) ->
                    CallEntry(calls.first().id, number, CallType.HISTORY, calls.size, calls.maxOf { it.time },
                        risk = calls.maxOf { it.risk },
                        note = calls.firstOrNull { it.note.isNotBlank() }?.note.orEmpty(),
                        missed = calls.count { it.direction == "missed" })
                }
                .sortedByDescending { it.lastCall }
            // リストは番号順（取り込んだ多数の番号から探しやすいように）
            CallType.WHITELIST -> lists.filterValues { it == "white" }.keys.sorted()
                .mapIndexed { i, n -> CallEntry(i.toLong(), n, CallType.WHITELIST) }
            CallType.BLACKLIST -> lists.filterValues { it == "black" }.keys.sorted()
                .mapIndexed { i, n -> CallEntry(i.toLong(), n, CallType.BLACKLIST) }
        }
    }

    // --- レイアウト全体 ---
    Row(modifier = Modifier.fillMaxSize().background(Color(0xFF000010))) {

        //=====================
        // 左パネル：ボタン群
        //=====================
        Column(
            modifier = Modifier
                .width(240.dp)
                .fillMaxHeight()
                .background(Color(0xFF0A0A10))
                // 横向きだと高さが 340dp ほどしかなく、下のスイッチが見切れるのでスクロールできるようにする
                .verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 表示ボタン群
            Button(
                onClick = { currentTab = CallType.HISTORY; selectedEntry = null },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFFFAA33),
                    contentColor = Color.Black
                ),
                modifier = Modifier.fillMaxWidth()
            ) { Text("📜 着信履歴を表示", fontSize = 18.sp) }

            Button(
                onClick = { currentTab = CallType.WHITELIST; selectedEntry = null },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF7E57C2),
                    contentColor = Color.White
                ),
                modifier = Modifier.fillMaxWidth()
            ) { Text("🤍 ホワイトを表示", fontSize = 18.sp) }

            Button(
                onClick = { currentTab = CallType.BLACKLIST; selectedEntry = null },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF1565C0),
                    contentColor = Color.White
                ),
                modifier = Modifier.fillMaxWidth()
            ) { Text("⛔ ブラックを表示", fontSize = 18.sp) }

            Divider(color = Color(0x33FFFFFF))

            // 登録操作ボタン群（選択中の番号に対して）
            val selected = selectedEntry?.number
            Button(
                onClick = { selected?.let { CallHistoryStore.setKind(it, "white") }; onUserInteraction() },
                enabled = selected != null,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF8D6E63),
                    contentColor = Color.White
                ),
                modifier = Modifier.fillMaxWidth()
            ) { Text("🤍 ホワイトリストに入れる", fontSize = 16.sp) }

            Button(
                onClick = { selected?.let { CallHistoryStore.setKind(it, "black") }; onUserInteraction() },
                enabled = selected != null,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF006064),
                    contentColor = Color.White
                ),
                modifier = Modifier.fillMaxWidth()
            ) { Text("⛔ ブラックリストに入れる", fontSize = 16.sp) }

            if (currentTab != CallType.HISTORY) {
                Button(
                    onClick = { selected?.let { CallHistoryStore.setKind(it, null) }; selectedEntry = null },
                    enabled = selected != null,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF555566)),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("リストから外す", fontSize = 16.sp) }
            }

            com.radikkoplayer.sip.ListImportButtons(onUserInteraction)

            if (onDial != null) {
                Button(
                    onClick = { selected?.let(onDial) },
                    enabled = selected != null,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF33AA66)),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("📞 番号欄へ", fontSize = 16.sp) }
            }

            if (onCall != null) {
                Button(
                    onClick = { selected?.let(onCall) },
                    enabled = selected != null,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF22AA44)),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("📞 発信", fontSize = 16.sp) }
            }

            // 連絡先アプリの新規登録画面を番号入りで開く（アプリに連絡先の書き込み権限は要らない）
            Button(
                onClick = {
                    selected?.let { number ->
                        val intent = android.content.Intent(android.provider.ContactsContract.Intents.Insert.ACTION).apply {
                            type = android.provider.ContactsContract.RawContacts.CONTENT_TYPE
                            putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, number)
                            selectedEntry?.note?.takeIf { it.isNotBlank() }
                                ?.let { putExtra(android.provider.ContactsContract.Intents.Insert.NOTES, it) }
                        }
                        runCatching { context.startActivity(intent) }.onFailure {
                            android.widget.Toast.makeText(context, "連絡先アプリが見つかりません", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                    onUserInteraction()
                },
                enabled = selected != null,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5577AA)),
                modifier = Modifier.fillMaxWidth()
            ) { Text("👤 電話帳に登録", fontSize = 16.sp) }

            // 自動拒否スイッチ群は間を詰める（左パネルの高さが足りず最後の行が見切れていた）
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = autoHangup,
                        onCheckedChange = {
                            autoHangup = it
                            CallHistoryStore.setAutoRejectBlack(context, it)
                            onUserInteraction()
                        }
                    )
                    Text("ブラック番号は自動切断", color = Color.White, fontSize = 13.sp)
                }
                // 番号の形による自動拒否（ホワイトリストの番号は対象外）
                val filter = com.radikkoplayer.sip.CallFilter
                var rejectInvalid by remember { mutableStateOf(filter.rejectInvalid(context)) }
                var rejectIntl by remember { mutableStateOf(filter.rejectInternational(context)) }
                var rejectAnon by remember { mutableStateOf(filter.rejectAnonymous(context)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = rejectInvalid, onCheckedChange = {
                        rejectInvalid = it; filter.setRejectInvalid(context, it); onUserInteraction()
                    })
                    Text("偽装番号は自動拒否", color = Color.White, fontSize = 13.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = rejectIntl, onCheckedChange = {
                        rejectIntl = it; filter.setRejectInternational(context, it); onUserInteraction()
                    })
                    Text("海外番号は自動拒否", color = Color.White, fontSize = 13.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = rejectAnon, onCheckedChange = {
                        rejectAnon = it; filter.setRejectAnonymous(context, it); onUserInteraction()
                    })
                    Text("非通知は自動拒否", color = Color.White, fontSize = 13.sp)
                }
                var autoWeb by remember { mutableStateOf(com.radikkoplayer.sip.IncomingCallInspector.autoWebLookup(context)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = autoWeb,
                        onCheckedChange = {
                            autoWeb = it
                            com.radikkoplayer.sip.IncomingCallInspector.setAutoWebLookup(context, it)
                        }
                    )
                    Column {
                        Text("着信画面に番号のWeb情報を表示", color = Color.White, fontSize = 13.sp)
                        Text("JPNumberのページを表示（番号を外部サイトへ送信）", color = Color.Gray, fontSize = 11.sp)
                    }
                }
            }

            if (onClose != null) {
                Button(
                    onClick = onClose,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFCC99CC), contentColor = Color.Black),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("電話画面へ戻る", fontSize = 16.sp) }
            }
        }

        //=====================
        // 右側：リスト＋スクロールバー
        //=====================
        val listState = rememberLazyListState()

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(Color(0xFF0E0E18))
                .padding(8.dp)
        ) {
            // --- リスト本体 ---
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = 40.dp) // ✅ タイトル分だけ下げる
            ) {
                items(entries) { entry ->
                    val isSelected = entry.number == selectedEntry?.number
                    val mark = when (lists[entry.number]) {
                        "white" -> "🤍 "
                        "black" -> "⛔ "
                        else -> ""
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (isSelected) Color(0xFF3366CC) else Color.Transparent
                            )
                            .padding(vertical = 6.dp)
                            .clickable {
                            selectedEntry = if (isSelected) null else entry
                            onUserInteraction()
                            },
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(mark + entry.number,
                                color = if (isSelected) Color.White else Color(0xFFECECEC),
                                fontSize = 22.sp, fontFamily = FontFamily.Monospace)
                            // リストの番号はコメント、登録日時、着信回数を出す
                            if (entry.type != CallType.HISTORY) listEntries[entry.number]?.let { info ->
                                Text(
                                    listOf(info.comment, "登録 " + SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.JAPAN).format(Date(info.time)),
                                        "着信 ${info.rings}回").filter { it.isNotBlank() }.joinToString("  "),
                                    color = Color(0xFFBBBBBB), fontSize = 14.sp, maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                            // 着信時の迷惑判定と説明（判定が付いている時だけ）
                            val judged = com.radikkoplayer.sip.riskLabel(entry.risk)
                            if (entry.type == CallType.HISTORY && (judged != null || entry.note.isNotBlank())) {
                                Text(
                                    listOfNotNull(judged?.let { "⚠" + it.first }, entry.note.ifBlank { null }).joinToString("  "),
                                    color = judged?.let { Color(it.second) } ?: Color(0xFFBBBBBB),
                                    fontSize = 14.sp, maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (entry.type == CallType.HISTORY) {
                            // 不在の有無や回数の桁で日時の位置がずれないよう、等幅フォント＋欄の幅を固定
                            Text(if (entry.missed > 0) "不在${entry.missed}" else "",
                                color = Color(0xFFFF7766), fontSize = 18.sp, fontFamily = FontFamily.Monospace,
                                modifier = Modifier.width(80.dp).align(Alignment.CenterVertically))
                            Text(
                                SimpleDateFormat("MM/dd HH:mm", Locale.JAPAN)
                                    .format(Date(entry.lastCall)),
                                color = if (isSelected) Color(0xFFFFEEAA) else Color(0xFF66CCFF),
                                fontSize = 20.sp, fontFamily = FontFamily.Monospace
                            )
                            Text("(${entry.count}回)",
                                color = if (isSelected) Color.White else Color(0xFFFFCC66),
                                fontSize = 20.sp, fontFamily = FontFamily.Monospace,
                                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                                modifier = Modifier.width(100.dp).padding(end = 12.dp))
                        }
                    }
                    Divider(color = Color(0x22FFFFFF))
                }
            }
            if (entries.isEmpty()) {
                Text("（まだありません）", color = Color.Gray, fontSize = 18.sp,
                    modifier = Modifier.align(Alignment.Center))
            }

            // スクロールバー
            val layoutInfo = listState.layoutInfo
            val total = layoutInfo.totalItemsCount
            val visible = layoutInfo.visibleItemsInfo
            if (total > 0 && visible.isNotEmpty()) {
                val first = listState.firstVisibleItemIndex
                val frac = visible.size.toFloat() / total.toFloat()
                val offsetFrac = first.toFloat() / total.toFloat()

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .width(6.dp)
                        .fillMaxHeight(frac)
                        .offset {
                            IntOffset(0, (offsetFrac * layoutInfo.viewportEndOffset).toInt())
                        }
                        .background(
                            color = Color(0xFFFFAA33).copy(alpha = 0.6f),
                            shape = RoundedCornerShape(3.dp)
                        )
                )
            }

            // タイトル
            Text(
                when (currentTab) {
                    CallType.HISTORY -> "INCOMING  HISTORY"
                    CallType.WHITELIST -> "WHITE  LIST"
                    CallType.BLACKLIST -> "BLACK  LIST"
                },
                color = Color(0xFFFFAA33),
                fontSize = 22.sp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 4.dp)
            )
        }
    }
}

/*
// --- データモデル ---
data class CallEntry(
    val id: Long,
    val number: String,
    val lastCall: Long,
    val type: CallType,
    val count: Int
)

enum class CallType {
    HISTORY,
    WHITELIST,
    BLACKLIST
}
*/

@Composable
fun LcarsButton(label: String, color: Color, active: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(topEnd = 40.dp, bottomEnd = 40.dp)
    val bg = if (active) color else color.copy(alpha = 0.4f)
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .padding(vertical = 6.dp),
        colors = ButtonDefaults.buttonColors(containerColor = bg),
        shape = shape
    ) {
        Text(
            text = label,
            color = Color.Black,
            fontSize = 18.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}


@Composable
fun LcarsSwitch(label: String, value: Boolean, color: Color, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(
            checked = value,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = color,
                uncheckedThumbColor = color.copy(alpha = 0.4f)
            )
        )
        Text(label, color = Color.White, modifier = Modifier.padding(start = 8.dp))
    }
}


/*
@Composable
fun CallManagerScreen(onUserInteraction: () -> Unit) {
    // --- ダミーデータ ---
    var currentTab by remember { mutableStateOf(CallType.HISTORY) }
    var autoHangup by remember { mutableStateOf(false) }
    var selectedEntry by remember { mutableStateOf<CallEntry?>(null) }
// /*
    val allEntries = remember {
        mutableStateListOf(
            CallEntry(1, "09012345678", CallType.HISTORY, 2),
            CallEntry(2, "0120345678", CallType.WHITELIST, 1),
            CallEntry(3, "08001234567", CallType.BLACKLIST, 3),
            CallEntry(4, "03-1234-5678", CallType.HISTORY, 1)
        )
    }
// */
    // 仮データでテスト
    val allEntries = remember {
        (1..30).map {
            CallEntry(
                id = it.toLong(),
                number = "090-1234-56%02d".format(it),
                lastCall = System.currentTimeMillis() - (it * 60000L),
                type = CallType.HISTORY,
                count = it
            )
        }
    }

    val entries = allEntries.filter { it.type == currentTab }


    //===============================
    // UI部分
    //===============================
    Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {

        // --- タブ切替 ---
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
// /*            Button(
                onClick = {
                    onUserInteraction()
                    currentTab = CallType.HISTORY },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (currentTab == CallType.HISTORY)
                        MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
                )
            ) { Text("📜 履歴") }
// */
            Button(
                onClick = {
                    onUserInteraction()
                    currentTab = CallType.WHITELIST },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFEEEEEE),
                    contentColor = Color(0xFF303030)
                )
// /*                colors = ButtonDefaults.buttonColors(
                    containerColor = if (currentTab == CallType.WHITELIST)
                        MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
                )
// */
            ) { Text("🤍 ホワイトリストに入れる") }

            Button(
                onClick = {
                    onUserInteraction()
                    currentTab = CallType.BLACKLIST },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFB71C1C), // 濃い赤
                        contentColor = Color.White
                    )
//                        /*
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (currentTab == CallType.BLACKLIST)
                                MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
                        )
//                 */
            ) { Text("⛔ ブラックリストに入れる") }
        }

        Spacer(Modifier.height(10.dp))

        // --- 操作ボタン ---
// --- タブ切替 + 自動切断チェック（同一行）---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(onClick = {
                onUserInteraction()
                currentTab = CallType.HISTORY
            }) { Text("📜 履歴を観る") }

            Spacer(Modifier.width(8.dp))

            Button(onClick = {
                onUserInteraction()
                currentTab = CallType.WHITELIST
            }) { Text("🤍 ホワイトリストを観る") }

            Spacer(Modifier.width(8.dp))

            Button(onClick = {
                onUserInteraction()
                currentTab = CallType.BLACKLIST
            }) { Text("⛔ ブラックリストを観る") }

            // 右端へ押し出す
            Spacer(Modifier.weight(1f))

            // 右側に自動切断チェックボックス
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = autoHangup,
                    onCheckedChange = { checked ->
                        autoHangup = checked
                        onUserInteraction()   // ← スクリーンセーバ抑制
                        // TODO: 必要なら永続化（SharedPreferences 等）
                    }
                )
                Text("ブラック番号は自動切断")
            }
        }

        Divider()

        // --- リスト表示 ---
// --- リスト表示（スクロール検知＋クリック操作対応）---
        val listState = rememberLazyListState()

// ✅ スクロール操作を検知してスクリーンセーバー抑制
        LaunchedEffect(
            listState.firstVisibleItemIndex,
            listState.firstVisibleItemScrollOffset
        ) {
            onUserInteraction()
        }

// --- スクロール付きリスト本体 ---
        Box(
            modifier = Modifier.fillMaxSize()
        ) {
            // --- 通常リスト ---
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize()
            ) {
                items(entries) { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(entry.number)
                        Text(
                            SimpleDateFormat("MM/dd HH:mm", Locale.JAPAN)
                                .format(Date(entry.lastCall))
                        )
                        Text("(${entry.count}回)")
                    }
                    Divider()
                }
            }

            // --- スクロールバー（右端に重ねる） ---
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val visibleItems = layoutInfo.visibleItemsInfo

            if (totalItems > 0 && visibleItems.isNotEmpty()) {
                val firstVisibleIndex = listState.firstVisibleItemIndex
                val visibleCount = visibleItems.size
                val fraction = visibleCount.toFloat() / totalItems.toFloat()
                val offsetFraction = firstVisibleIndex.toFloat() / totalItems.toFloat()

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .width(6.dp)
                        .fillMaxHeight(fraction)
                        .offset {
                            IntOffset(
                                0,
                                (offsetFraction * layoutInfo.viewportEndOffset).toInt()
                            )
                        }
                        .background(
                            color = Color.Gray.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(3.dp)
                        )
                )
            }
        }

        selectedEntry?.let {
            Text("選択中番号: ${it.number}", Modifier.padding(4.dp))
        }
    }
}
*/

//===============================
// プレビュー
//===============================
@Preview(showBackground = true, widthDp = 400, heightDp = 600)
@Composable
fun PreviewCallManagerScreen() {
    CallManagerScreen(
        onUserInteraction = {}
    )
}

/*
@Composable
fun LcarsButton(
    label: String,
    color: Color,
    active: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(topEnd = 40.dp, bottomEnd = 40.dp)
    val bg = if (active) color else color.copy(alpha = 0.4f)

    // 背景色の明るさをざっくり判定（加重平均法）
    val brightness = (0.299f * bg.red + 0.587f * bg.green + 0.114f * bg.blue)
    val textColor = if (brightness < 0.5f) Color.White else Color.Black

    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .padding(vertical = 6.dp),
        colors = ButtonDefaults.buttonColors(containerColor = bg),
        shape = shape,
        contentPadding = PaddingValues(horizontal = 12.dp)
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 18.sp,
            fontFamily = FontFamily.Monospace,
            // 🔹 軽くシャドウを入れて視認性UP
            style = TextStyle(
                shadow = Shadow(
                    color = Color.Black.copy(alpha = 0.5f),
                    offset = Offset(2f, 2f),
                    blurRadius = 4f
                )
            )
        )
    }
}
*/