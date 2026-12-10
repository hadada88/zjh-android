package com.zjh.game

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object NetConfig {
    const val BASE = "https://a18b94715f62f9633.app.workbuddy.host"
    const val SHARECODE = "TC6ESOBIAY"
    const val TOKEN_KEY = "zjh_online_token"

    fun url(path: String, token: String? = null): String {
        var u = "$BASE$path?sharecode=$SHARECODE"
        if (!token.isNullOrEmpty()) u += "&token=$token"
        return u
    }
    fun wsUrl(token: String) = "$BASE/ws?token=$token&sharecode=$SHARECODE"
}

data class AuthUser(val userId: String = "", val username: String = "", val nickname: String = "")

class ApiException(val code: Int, message: String) : Exception(message)

object HttpAPI {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
    private val JSON = "application/json".toMediaType()

    suspend fun request(path: String, method: String = "GET", body: JSONObject? = null, token: String? = null): JSONObject =
        withContext(Dispatchers.IO) {
            val reqBody = (body?.toString() ?: "").toRequestBody(JSON)
            val req = Request.Builder()
                .url(NetConfig.url(path, token))
                .method(method, if (method == "GET" || method == "HEAD") null else reqBody)
                .build()
            val resp = client.newCall(req).execute()
            val text = resp.body?.string() ?: ""
            resp.close()
            var obj = JSONObject()
            try { obj = JSONObject(text) } catch (_: Exception) {}
            if (!resp.isSuccessful || obj.optBoolean("ok", true) == false) {
                val e = obj.optJSONObject("error")
                val msg = e?.optString("message")?.takeIf { it.isNotEmpty() } ?: "请求失败（${resp.code}）"
                throw ApiException(resp.code, msg)
            }
            obj
        }

    suspend fun login(u: String, p: String): Pair<String, AuthUser> {
        val o = request("/api/login", "POST", JSONObject().put("username", u).put("password", p))
        return parseAuth(o)
    }
    suspend fun register(u: String, p: String): Pair<String, AuthUser> {
        val o = request("/api/register", "POST", JSONObject().put("username", u).put("password", p))
        return parseAuth(o)
    }
    suspend fun me(token: String): AuthUser {
        val o = request("/api/me", token = token)
        val u = o.optJSONObject("user") ?: JSONObject()
        return AuthUser(u.optString("userId"), u.optString("username"), u.optString("nickname"))
    }
    suspend fun createRoom(token: String): String {
        val o = request("/api/rooms", "POST", JSONObject().put("config", JSONObject()), token)
        return o.optString("code")
    }
    private fun parseAuth(o: JSONObject): Pair<String, AuthUser> {
        val u = o.optJSONObject("user") ?: JSONObject()
        return o.optString("token") to AuthUser(u.optString("userId"), u.optString("username"), u.optString("nickname"))
    }
}

// WebSocket 客户端
class WsClient {
    private var client: WebSocket? = null
    private var httpClient: OkHttpClient? = null
    private var token = ""
    private var seq = 0
    private val pending = HashMap<String, (Result<JSONObject>) -> Unit>()
    private var wanted = false
    private var roomCode: String? = null
    private var retry = 0

    var onState: ((JSONObject) -> Unit)? = null
    var onEvent: ((JSONObject) -> Unit)? = null
    var onStatus: ((String, Boolean) -> Unit)? = null // text, connected

    fun connect(token: String) {
        this.token = token
        wanted = true
        open()
    }

    fun disconnect() {
        wanted = false
        roomCode = null
        client?.cancel()
        client = null
        val p = pending.values.toList(); pending.clear()
        p.forEach { it.invoke(Result.failure(IOException("连接已断开"))) }
        onStatus?.invoke("未连接", false)
    }

    private fun open() {
        if (!wanted || token.isEmpty()) return
        val listener = object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                retry = 0
                onStatus?.invoke("已连接", true)
            }
            override fun onMessage(ws: WebSocket, text: String) {
                try { handle(JSONObject(text)) } catch (e: Exception) { Log.e("WsClient", "msg", e) }
            }
            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                val p = pending.values.toList(); pending.clear()
                p.forEach { it.invoke(Result.failure(IOException(t.message ?: "连接失败"))) }
                onStatus?.invoke("连接中…", false)
                if (wanted) {
                    retry++
                    val delay = minOf((1 shl minOf(retry, 4)) * 1000L, 10000L)
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ open() }, delay)
                }
            }
            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                onFailure(ws, IOException(reason.ifEmpty { "连接已关闭" }), null)
            }
        }
        httpClient = OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).build()
        val req = Request.Builder().url(NetConfig.wsUrl(token)).build()
        client = httpClient!!.newWebSocket(req, listener)
    }

    private fun handle(o: JSONObject) {
        when (o.optString("type")) {
            "res" -> {
                val id = o.optString("id")
                val cb = pending.remove(id) ?: return
                if (o.optBoolean("ok")) cb(Result.success(o.optJSONObject("data") ?: JSONObject()))
                else {
                    val e = o.optJSONObject("error")
                    cb(Result.failure(IOException(e?.optString("message")?.takeIf { it.isNotEmpty() } ?: "操作失败")))
                }
            }
            "state" -> { onStatus?.invoke("已连接", true); onState?.invoke(o.optJSONObject("data") ?: JSONObject()) }
            "event" -> onEvent?.invoke(o.optJSONObject("data") ?: JSONObject())
            "replaced" -> { wanted = false; client?.cancel(); onStatus?.invoke("账号在别处登录", false) }
        }
    }

    fun ping() { client?.send("{\"type\":\"ping\"}") }

    suspend fun request(action: String, data: JSONObject = JSONObject()): JSONObject =
        suspendCancellableCoroutine { cont ->
            val c = client
            if (c == null) { cont.resumeWithException(IOException("连接中，请稍后再试")); return@suspendCancellableCoroutine }
            seq++
            val id = "c-$seq"
            val msg = JSONObject().put("type", "req").put("id", id).put("action", action).put("data", data)
            pending[id] = { r -> try { cont.resume(r.getOrThrow()) } catch (e: Throwable) { cont.resumeWithException(e) } }
            c.send(msg.toString())
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                if (pending.remove(id) != null) cont.resumeWithException(IOException("请求超时"))
            }, 10000)
        }
}
