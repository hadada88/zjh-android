package com.zjh.game

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

// ---------- 工具 ----------
fun cardsFromJson(any: Any?): List<Card> {
    val obj = (any as? JSONObject) ?: return emptyList()
    val arr = obj.optJSONArray("cards") ?: return emptyList()
    val out = mutableListOf<Card>()
    for (i in 0 until arr.length()) {
        val c = arr.optJSONObject(i) ?: continue
        val r = c.optInt("r")
        if (r < 2 || r > 14) continue
        val suit = when (c.optString("s")) {
            "s" -> Suit.SPADE; "h" -> Suit.HEART; "c" -> Suit.CLUB; else -> Suit.DIAMOND
        }
        out.add(Card(suit, r))
    }
    return out
}
fun typeName(t: String) = when (t) {
    "baozi" -> "豹子"; "shunjin" -> "顺金"; "jinhua" -> "金花"
    "shunzi" -> "顺子"; "duizi" -> "对子"; else -> "单张"
}

// ---------- 联机状态 ----------
enum class Stage { MENU, AUTH, LOBBY, ROOM }

class OnlineModel(private val ctx: Context) {
    var stage by mutableStateOf(Stage.MENU)
    var token by mutableStateOf(ctx.getSharedPreferences("zjh", Context.MODE_PRIVATE).getString(NetConfig.TOKEN_KEY, "") ?: "")
    var user by mutableStateOf(AuthUser())
    val ws = WsClient()
    var roomCodeInput by mutableStateOf("")
    var toast by mutableStateOf("")
    var busy by mutableStateOf(false)
    var currentRoom by mutableStateOf("")
    var state by mutableStateOf(JSONObject())
    private val scope = CoroutineScope(Dispatchers.Main)

    init {
        ws.onState = { state = it }
        ws.onStatus = { _, _ -> }
        if (token.isNotEmpty()) restore()
    }

    fun say(m: String) {
        toast = m
        Toast.makeText(ctx, m, Toast.LENGTH_SHORT).show()
    }

    fun restore() {
        scope.launch {
            try {
                user = withContext(Dispatchers.IO) { HttpAPI.me(token) }
                ws.connect(token)
                stage = Stage.LOBBY
            } catch (e: Exception) {
                token = ""
                ctx.getSharedPreferences("zjh", Context.MODE_PRIVATE).edit().remove(NetConfig.TOKEN_KEY).apply()
                stage = Stage.AUTH
            }
        }
    }

    fun login(u: String, p: String, register: Boolean) {
        if (u.length < 3 || p.length < 4) { say("账号至少3位，密码至少4位"); return }
        busy = true
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) {
                    if (register) HttpAPI.register(u, p) else HttpAPI.login(u, p)
                }
                token = r.first; user = r.second
                ctx.getSharedPreferences("zjh", Context.MODE_PRIVATE).edit().putString(NetConfig.TOKEN_KEY, token).apply()
                ws.connect(token)
                stage = Stage.LOBBY
            } catch (e: Exception) { say(e.message ?: "登录失败") }
            busy = false
        }
    }

    fun logout() {
        token = ""
        ctx.getSharedPreferences("zjh", Context.MODE_PRIVATE).edit().remove(NetConfig.TOKEN_KEY).apply()
        ws.disconnect()
        stage = Stage.AUTH
    }

    fun createRoom() {
        busy = true
        scope.launch {
            try {
                val code = withContext(Dispatchers.IO) { HttpAPI.createRoom(token) }
                enterRoom(code)
            } catch (e: Exception) { say(e.message ?: "创建失败") }
            busy = false
        }
    }

    fun enterRoom(raw: String) {
        val code = raw.trim().lowercase()
        if (code.isEmpty()) { say("请输入房间号"); return }
        currentRoom = code
        state = JSONObject()
        stage = Stage.ROOM
        scope.launch { try { ws.request("room.join", JSONObject().put("code", code)) } catch (e: Exception) { say(e.message ?: "进入失败") } }
    }

    fun act(action: String, data: JSONObject = JSONObject()) {
        scope.launch { try { ws.request(action, data) } catch (e: Exception) { say(e.message ?: "操作失败") } }
    }

    fun leaveRoom() { ws.disconnect(); stage = Stage.LOBBY }
}

// ---------- 联机根 ----------
@Composable
fun OnlineScreen(onOffline: () -> Unit) {
    val ctx = LocalContext.current
    val model = remember { OnlineModel(ctx) }
    val bg = Brush.verticalGradient(listOf(Color(0xFF0D5A33), Color(0xFF042015)))
    Box(Modifier.fillMaxSize().background(bg)) {
        when (model.stage) {
            Stage.MENU -> OnlineMenu(model, onOffline)
            Stage.AUTH -> AuthScreen(model)
            Stage.LOBBY -> LobbyScreen(model)
            Stage.ROOM -> OnlineRoomScreen(model)
        }
    }
}

@Composable
fun OnlineMenu(model: OnlineModel, onOffline: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(1f))
        Text("炸金花", color = Color(0xFFFFD54F), fontSize = 52.sp, fontWeight = FontWeight.Black)
        Text("联网对战 · 与好友同场竞技", color = Color.White.copy(0.7f), fontSize = 14.sp)
        Spacer(Modifier.height(40.dp))
        Button(onClick = { if (model.token.isEmpty()) model.stage = Stage.AUTH else model.restore() },
            Modifier.fillMaxWidth().height(54.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F))) {
            Text("联网对战", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(14.dp))
        Button(onClick = onOffline, Modifier.fillMaxWidth().height(54.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(0.15f))) {
            Text("单机练习", fontSize = 18.sp, color = Color.White)
        }
        Spacer(Modifier.weight(1f))
    }
}

@Composable
fun AuthScreen(model: OnlineModel) {
    var u by remember { mutableStateOf("") }
    var p by remember { mutableStateOf("") }
    var reg by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(60.dp))
        Text("炸金花", color = Color(0xFFFFD54F), fontSize = 46.sp, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(24.dp))
        Text(if (reg) "注册新账号" else "登录账号", color = Color.White, fontSize = 20.sp)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(u, { u = it }, label = { Text("账号（3-16位字母数字）") }, singleLine = true,
            modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(p, { p = it }, label = { Text("密码（至少4位）") }, singleLine = true,
            modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(24.dp))
        Button(onClick = { model.login(u, p, reg) }, Modifier.fillMaxWidth().height(52.dp),
            enabled = !model.busy, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F))) {
            Text(if (model.busy) "请稍候…" else if (reg) "注册并进入" else "登录", fontSize = 17.sp)
        }
        TextButton(onClick = { reg = !reg }) { Text(if (reg) "已有账号？去登录" else "没有账号？去注册", color = Color(0xFFFFD54F)) }
        TextButton(onClick = { model.stage = Stage.MENU }) { Text("返回", color = Color.White.copy(0.6f)) }
    }
}

@Composable
fun LobbyScreen(model: OnlineModel) {
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("大厅", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(model.user.nickname, color = Color.White.copy(0.7f), fontSize = 14.sp)
        }
        Spacer(Modifier.height(30.dp))
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("🟢 在线", color = Color(0xFF69F0AE), fontSize = 14.sp)
        }
        Spacer(Modifier.height(30.dp))
        Button(onClick = { model.createRoom() }, Modifier.fillMaxWidth().height(54.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F))) {
            Text("＋ 创建房间", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(model.roomCodeInput, { model.roomCodeInput = it }, label = { Text("输入8位房间号") },
                singleLine = true, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            Button(onClick = { model.enterRoom(model.roomCodeInput) }, Modifier.height(56.dp)) { Text("加入") }
        }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = { model.logout() }, Modifier.fillMaxWidth()) {
            Text("退出登录", color = Color.White.copy(0.5f))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlineRoomScreen(model: OnlineModel) {
    val st = model.state
    val hand = st.optJSONObject("hand") ?: JSONObject()
    val seats = st.optJSONArray("seats")
    val me = st.optJSONObject("me") ?: JSONObject()
    val mySeat = me.optInt("seatIndex", -1)
    val phase = st.optString("phase", "")
    val isOwner = me.optBoolean("isOwner")
    val actions = hand.optJSONObject("actions") ?: JSONObject()
    val players = hand.optJSONArray("players")
    val pot = hand.optInt("pot")
    val currentBet = hand.optInt("currentBet")
    val turnSeat = hand.optInt("turnSeat", -1)
    val myTurn = turnSeat == mySeat && mySeat >= 0
    val myCards = cardsFromJson(hand.opt("myCards"))
    val myLabel = (hand.optJSONObject("myCards")?.optString("label")) ?: ""

    fun playerAt(i: Int): JSONObject? {
        val arr = players ?: return null
        for (k in 0 until arr.length()) {
            val p = arr.optJSONObject(k) ?: continue
            if (p.optInt("seatIndex") == i) return p
        }
        return null
    }
    fun visibleAt(i: Int): JSONObject? {
        val arr = hand.optJSONArray("visible") ?: return null
        for (k in 0 until arr.length()) {
            val v = arr.optJSONObject(k) ?: continue
            if (v.optInt("seatIndex") == i) return v
        }
        return null
    }
    fun targets(): List<Int> {
        val out = mutableListOf<Int>()
        val a = actions.optJSONArray("targets") ?: return out
        for (k in 0 until a.length()) out.add(a.optInt(k))
        return out
    }

    Column(Modifier.fillMaxSize()) {
        // 顶栏
        Row(Modifier.fillMaxWidth().background(Color.Black.copy(0.3f)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { model.leaveRoom() }) { Text("‹ 返回", color = Color.White, fontSize = 16.sp) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("房间 ${model.currentRoom.uppercase()}", color = Color.White, fontWeight = FontWeight.Bold)
                Text("第 ${st.optInt("handNo")} 局", color = Color.White.copy(0.6f), fontSize = 11.sp)
            }
            TextButton(onClick = { model.say("房间号：${model.currentRoom.uppercase()}") }) { Text("复制", color = Color(0xFFFFD54F)) }
        }

        if (seats == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color.White)
                    Spacer(Modifier.height(12.dp))
                    Text("正在进入房间…", color = Color.White.copy(0.7f))
                }
            }
        } else {
            Column(Modifier.fillMaxSize().padding(12.dp).verticalScroll(rememberScrollState())) {
                // 奖池
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("奖池", color = Color.White.copy(0.6f), fontSize = 12.sp)
                    Text("$pot", color = Color(0xFFFFD54F), fontSize = 34.sp, fontWeight = FontWeight.Black)
                    if (phase == "playing") Text("当前注 $currentBet", color = Color.White.copy(0.5f), fontSize = 11.sp)
                }
                Spacer(Modifier.height(12.dp))

                // 座位网格
                val count = maxOf(seats.length(), 2)
                val seatList = mutableListOf<Int>()
                for (i in 0 until count) seatList.add(i)
                LazyVerticalGrid(GridCells.Fixed(2), Modifier.height(220.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(seatList) { _, i ->
                        val s = if (i < seats.length()) seats.optJSONObject(i) else null
                        SeatBox(model, s, i, mySeat, playerAt(i), visibleAt(i), myTurn, targets(), phase) {
                            if (mySeat < 0) model.act("seat.sit", JSONObject().put("seatIndex", i))
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))

                // 我的手牌
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (myCards.isEmpty()) {
                        Text(if (phase == "playing") "闷牌中（点看牌）" else "等待开局", color = Color.White.copy(0.6f), fontSize = 14.sp)
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
                            myCards.forEach { CardFace(it, true, 52) }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text("我的牌型：${typeName(myLabel)}", color = Color(0xFFFFD54F), fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(12.dp))

                // 操作区
                if (myTurn) {
                    val call = actions.optJSONObject("call")
                    val allIn = actions.optJSONObject("allIn")
                    val raise = actions.optJSONArray("raise")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (hand.optBoolean("canLook")) OpBtn("看牌", Color(0xFF1976D2), Modifier.weight(1f)) { model.act("game.look") }
                        if (call != null) OpBtn("跟注 ${call.optInt("cost")}", Color(0xFF388E3C), Modifier.weight(1f)) { model.act("game.call") }
                        if (hand.optBoolean("canFold")) OpBtn("弃牌", Color.Gray, Modifier.weight(1f)) { model.act("game.fold") }
                    }
                    if (raise != null && raise.length() > 0) {
                        Spacer(Modifier.height(8.dp))
                        Text("加注到", color = Color.White.copy(0.6f), fontSize = 11.sp, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (k in 0 until raise.length()) {
                                val to = raise.optJSONObject(k)?.optInt("to") ?: 0
                                OpBtn("$to", Color(0xFFD32F2F), Modifier.weight(1f)) { model.act("game.raise", JSONObject().put("to", to)) }
                            }
                        }
                    }
                } else if (phase == "playing") {
                    Text("等待其他玩家操作…", color = Color.White.copy(0.5f), fontSize = 12.sp, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                Spacer(Modifier.height(12.dp))

                // 阶段按钮
                if (phase == "waiting") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (mySeat >= 0 && !isOwner) {
                            val s = if (mySeat < seats.length()) seats.optJSONObject(mySeat) else null
                            val ready = s?.optBoolean("ready") ?: false
                            OpBtn(if (ready) "取消准备" else "准备", Color(0xFF388E3C), Modifier.weight(1f)) {
                                model.act("room.ready", JSONObject().put("ready", !ready))
                            }
                        } else if (mySeat < 0) {
                            OpBtn("坐下", Color(0xFF1976D2), Modifier.weight(1f)) {
                                var idx = 0
                                for (i in 0 until seats.length()) if (seats.isNull(i)) { idx = i; break }
                                model.act("seat.sit", JSONObject().put("seatIndex", idx))
                            }
                        }
                        if (isOwner) OpBtn("开始", Color(0xFFD32F2F), Modifier.weight(1f)) { model.act("room.start") }
                    }
                    if (isOwner) {
                        Spacer(Modifier.height(8.dp))
                        OpBtn("＋ 添加机器人", Color(0xFF7B1FA2), Modifier.fillMaxWidth()) { model.act("room.addBot") }
                    }
                } else if (phase == "finished") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isOwner) OpBtn("下一局", Color(0xFFD32F2F), Modifier.weight(1f)) { model.act("room.restart") }
                        OpBtn("返回大厅", Color.Gray, Modifier.weight(1f)) { model.leaveRoom() }
                    }
                    st.optJSONObject("summary")?.let { sum ->
                        Spacer(Modifier.height(12.dp))
                        Text("本局结算", color = Color(0xFFFFD54F), fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        val deltas = sum.optJSONArray("deltas")
                        if (deltas != null) for (k in 0 until deltas.length()) {
                            val d = deltas.optJSONObject(k) ?: continue
                            val net = d.optInt("net")
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)) {
                                Text(d.optString("nickname"), color = Color.White, fontSize = 13.sp)
                                Spacer(Modifier.weight(1f))
                                Text(if (net >= 0) "+$net" else "$net", color = if (net >= 0) Color(0xFF69F0AE) else Color(0xFFFF5252), fontSize = 13.sp)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
fun SeatBox(model: OnlineModel, s: JSONObject?, i: Int, mySeat: Int, player: JSONObject?, visible: JSONObject?, myTurn: Boolean, targets: List<Int>, phase: String, onClick: () -> Unit) {
    val isMe = i == mySeat
    val nickname = s?.optString("nickname") ?: "空位"
    val chips = s?.optInt("chips") ?: 0
    val online = s?.optBoolean("online") ?: false
    val isBot = s?.optBoolean("isBot") ?: false
    val ready = s?.optBoolean("ready") ?: false
    val bet = player?.optInt("bet") ?: 0
    val folded = player?.optString("state") == "folded"
    val showCards = visible != null && player != null
    val compareMode = myTurn && targets.contains(i)
    Column(
        Modifier.fillMaxWidth().height(100.dp)
            .background(if (isMe) Color.White.copy(0.16f) else Color.White.copy(0.07f), RoundedCornerShape(12.dp))
            .border(if (isMe) 1.5.dp else 0.dp, if (isMe) Color(0xFFFFD54F) else Color.Transparent, RoundedCornerShape(12.dp))
            .clickable(onClick = { if (s == null) onClick() else if (compareMode) model.act("game.compare", JSONObject().put("targetSeat", i)) })
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceEvenly
    ) {
        if (s == null) {
            Text("＋", color = Color.White.copy(0.4f), fontSize = 24.sp)
            Text("空位", color = Color.White.copy(0.5f), fontSize = 11.sp)
        } else {
            Text("${if (isBot) "🤖" else if (online) "🟢" else "⚪"} ${nickname}", color = if (isMe) Color(0xFFFFD54F) else Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (showCards) {
                Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                    cardsFromJson(visible).forEach { CardFace(it, true, 28) }
                }
            } else if (player != null && !folded) {
                Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                    repeat(3) { CardFace(null, false, 28) }
                }
            } else {
                val status = if (folded) "已弃牌" else if (phase == "waiting") (if (ready) "已准备" else "未准备") else ""
                Text(status, color = Color.White.copy(0.5f), fontSize = 11.sp)
            }
            Text("${if (bet > 0) "注$bet · " else ""}$chips", color = Color(0xFFFFB74D), fontSize = 11.sp)
            if (compareMode) Text("点我比牌", color = Color(0xFFCE93D8), fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun OpBtn(text: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = modifier.height(46.dp), colors = ButtonDefaults.buttonColors(containerColor = color),
        contentPadding = PaddingValues(horizontal = 6.dp)) {
        Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}
