package com.clearpath.app

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.net.HttpURLConnection
import java.net.URL

// 201 = created, 409 = already exists (both fine), -1 = couldn't reach server
fun postSignup(idToken: String, onDone: (Int) -> Unit) = Thread {
    val code = try {
        val c = URL("${BuildConfig.API_URL}/signup").openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.setRequestProperty("Authorization", "Bearer $idToken")
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.doOutput = true
        c.outputStream.use { }      // empty body
        c.responseCode
    } catch (e: Exception) { -1 }
    Handler(Looper.getMainLooper()).post { onDone(code) }
}.start()

class ChatClient(private val myUid: String, token: String, private val onAuthExpired: () -> Unit) {
    val messages = mutableStateListOf<ChatMessage>()
    var connected by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set

    private val main = Handler(Looper.getMainLooper())
    private var nextId = 0L
    private val socket: io.socket.client.Socket = io.socket.client.IO.socket(
        BuildConfig.SOCKET_URL,
        io.socket.client.IO.Options().apply {
            path = BuildConfig.SOCKET_PATH
            auth = mapOf("token" to token)
        }
    )

    private fun parse(o: org.json.JSONObject) = ChatMessage(
        id = nextId++,
        text = o.getString("text"),
        time = null,   // server doesn't send timestamps yet
        isMine = o.getString("senderId") == myUid
    )

    fun connect() {
        socket.on(io.socket.client.Socket.EVENT_CONNECT) { main.post { connected = true; error = null } }
        socket.on(io.socket.client.Socket.EVENT_DISCONNECT) { main.post { connected = false } }
        socket.on(io.socket.client.Socket.EVENT_CONNECT_ERROR) { args ->
            val msg = args.firstOrNull()?.toString().orEmpty()
            main.post {
                connected = false
                when {
                    msg.contains("not logged in") -> onAuthExpired()
                    msg.contains("no case") -> error = "No case assigned yet. Ask an admin to assign you."
                    else -> error = "Can't reach the server: $msg\n${BuildConfig.SOCKET_URL}${BuildConfig.SOCKET_PATH}"
                }
            }
        }
        socket.on("history") { args ->
            val arr = args[0] as org.json.JSONArray
            main.post {
                messages.clear()
                for (i in 0 until arr.length()) messages.add(parse(arr.getJSONObject(i)))
            }
        }
        socket.on("chat message") { args ->
            val m = parse(args[0] as org.json.JSONObject)
            main.post { messages.add(m) }
        }
        socket.connect()
    }

    fun send(t: ScriptTemplate, blanks: List<String>) {
        socket.emit("chat message", org.json.JSONObject()
            .put("category", t.category)
            .put("index", t.index)
            .put("blanks", org.json.JSONArray(blanks)))
    }

    fun disconnect() { socket.disconnect(); socket.off() }
}
