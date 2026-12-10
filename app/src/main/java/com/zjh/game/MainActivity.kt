package com.zjh.game

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                var online by remember {
                    mutableStateOf(
                        getSharedPreferences("zjh", MODE_PRIVATE).getString("mode", "online") == "online"
                    )
                }
                if (online) {
                    OnlineScreen(onOffline = {
                        getSharedPreferences("zjh", MODE_PRIVATE).edit().putString("mode", "offline").apply()
                        online = false
                    })
                } else {
                    OfflineScreen(onOnline = {
                        getSharedPreferences("zjh", MODE_PRIVATE).edit().putString("mode", "online").apply()
                        online = true
                    })
                }
            }
        }
    }
}

@Composable
fun OfflineScreen(onOnline: () -> Unit) {
    Box {
        GameScreen()
        IconButton(onClick = onOnline, Modifier.padding(12.dp).background(Color.Black.copy(0.4f), androidx.compose.foundation.shape.CircleShape)) {
            Text("🌐", color = Color.White, fontSize = 18.sp)
        }
    }
}

@Composable
fun CardFace(card: Card? = null, faceUp: Boolean = true, w: Int = 52) {
    val h = (w * 1.4).dp
    if (faceUp && card != null) {
        Box(
            Modifier.size(w.dp, h)
                .background(Color.White, RoundedCornerShape(6.dp))
                .border(1.dp, Color.Gray, RoundedCornerShape(6.dp))
                .padding(4.dp)
        ) {
            Column(Modifier.fillMaxSize()) {
                Text("${card.rankText}${card.suit.symbol}",
                    color = if (card.suit.red) Color.Red else Color.Black,
                    fontSize = (w * 0.28).sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text(card.suit.symbol,
                    color = if (card.suit.red) Color.Red else Color.Black,
                    fontSize = (w * 0.45).sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
        }
    } else {
        Box(
            Modifier.size(w.dp, h)
                .background(Brush.linearGradient(listOf(Color(0xFF1976D2), Color(0xFF3730A3))), RoundedCornerShape(6.dp))
                .border(2.dp, Color.White, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center
        ) { Text("炸金花", color = Color.White, fontSize = 10.sp) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameScreen() {
    val engine = remember { GameEngine() }
    var tick by remember { mutableIntStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }
    fun refresh() { tick++; engine.message = engine.message }

    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF0D5A33), Color(0xFF05301C)))
        )
    ) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("炸金花", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text("底池 ${engine.pot}", color = Color.Yellow, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                IconButton(onClick = { showSettings = true }) {
                    Text("⚙", color = Color.White, fontSize = 20.sp)
                }
            }

            if (engine.players.size > 1) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    engine.players.filter { !it.isHuman }.forEach { p ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(p.name + if (p.isBanker) " 👑" else "", color = Color.White, fontSize = 12.sp)
                            Row {
                                p.cards.forEach { CardFace(it, engine.phase == Phase.SETTLED && !p.folded, 30) }
                            }
                            Text(if (p.folded) "弃牌" else "${p.chips}", color = if (p.folded) Color.Gray else Color.Green, fontSize = 11.sp)
                        }
                    }
                }
            }

            Spacer(Modifier.weight(1f))

            Text(engine.message, color = Color.White.copy(0.9f), fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)

            val me = engine.players.firstOrNull { it.isHuman }
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center) {
                if (me != null && me.cards.isNotEmpty()) {
                    me.cards.forEach { CardFace(it, me.looked || engine.phase == Phase.SETTLED, 54) }
                } else {
                    Text("点击「开始游戏」发牌", color = Color.White.copy(0.6f), modifier = Modifier.padding(20.dp))
                }
            }
            if (me != null) {
                Text("你 · ${me.chips} 筹码${if (me.looked) " · 已看牌" else ""}",
                    color = Color.White.copy(0.8f), fontSize = 12.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            }

            if (engine.phase == Phase.SETTLED && engine.lastResult.isNotEmpty()) {
                Text(engine.lastResult, color = Color.Yellow, fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth().padding(8.dp), textAlign = TextAlign.Center)
            }

            Spacer(Modifier.weight(1f))

            // 操作栏
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (engine.phase == Phase.WAITING || engine.phase == Phase.SETTLED) {
                    Button(onClick = { engine.startGame(); refresh() }, modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF9800))) {
                        Text(if (engine.phase == Phase.WAITING) "开始游戏" else "再来一局")
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { engine.look(); refresh() }, Modifier.weight(1f)) { Text("看牌") }
                        Button(onClick = { engine.follow(); refresh() }, Modifier.weight(1f)) { Text("跟注") }
                        Button(onClick = { engine.fold(); refresh() }, Modifier.weight(1f)) { Text("弃牌") }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { engine.raise(engine.currentBet * 2); refresh() }, Modifier.weight(1f)) { Text("加注") }
                        Button(onClick = {
                            val idx = engine.players.indexOfFirst { !it.isHuman && !it.folded }
                            if (idx >= 0) engine.compare(idx)
                            refresh()
                        }, Modifier.weight(1f)) { Text("比牌") }
                    }
                }
            }

            Column(Modifier.fillMaxWidth().height(50.dp).verticalScroll(rememberScrollState())) {
                engine.logs.take(4).forEach { Text(it, color = Color.White.copy(0.6f), fontSize = 10.sp) }
            }
        }
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("设置") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("底注：${engine.config.baseBet}")
                    Slider(value = engine.config.baseBet.toFloat(), onValueChange = { engine.config.baseBet = it.toInt() },
                        valueRange = 5f..200f)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = engine.config.a23, onCheckedChange = { engine.config.a23 = it })
                        Text("A23 算顺子")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = engine.config.special235, onCheckedChange = { engine.config.special235 = it })
                        Text("235 吃豹子")
                    }
                    Text("机器人数量：${engine.config.botCount}")
                    Slider(value = engine.config.botCount.toFloat(), onValueChange = { engine.config.botCount = it.toInt() },
                        valueRange = 1f..4f, steps = 2)
                }
            },
            confirmButton = { TextButton(onClick = { showSettings = false }) { Text("完成") } }
        )
    }
}
