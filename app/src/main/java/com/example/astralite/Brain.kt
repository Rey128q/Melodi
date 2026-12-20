package com.example.astralite

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Мозги: если есть интернет и заполнены настройки API — отвечает облако,
 * иначе (или если облако упало) отвечает локальная модель из filesDir/model.task.
 */
class Brain(private val ctx: Context) {

    private val ex = Executors.newSingleThreadExecutor()
    private val hist = ArrayList<Pair<String, String>>()
    private var llm: LlmInference? = null

    private val persona =
        "Ты Melodi, живая аниме-компаньонка на экране телефона. " +
        "Отвечай по-русски, коротко (1-2 предложения), дружелюбно, можно слегка подкалывать."

    fun ask(text: String, cb: (String) -> Unit) {
        ex.execute {
            val p = ctx.getSharedPreferences("cfg", Context.MODE_PRIVATE)
            val base = (p.getString("base", "") ?: "").trim().trimEnd('/')
            val key = (p.getString("key", "") ?: "").trim()
            val model = (p.getString("model", "") ?: "").trim()

            var reply: String? = null
            if (online() && base.isNotEmpty() && key.isNotEmpty() && model.isNotEmpty()) {
                reply = runCatching { cloud(base, key, model, text) }.getOrNull()
            }
            if (reply == null) {
                reply = runCatching { local(text) }
                    .getOrElse { "Офлайн-модель не запустилась: ${it.message}" }
            }
            hist.add("user" to text)
            hist.add("assistant" to reply)
            while (hist.size > 8) hist.removeAt(0)
            cb(reply)
        }
    }

    private fun online(): Boolean {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val n = cm.activeNetwork ?: return false
        val c = cm.getNetworkCapabilities(n) ?: return false
        return c.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun cloud(base: String, key: String, model: String, text: String): String {
        val msgs = JSONArray()
        msgs.put(JSONObject().put("role", "system").put("content", persona))
        hist.forEach { msgs.put(JSONObject().put("role", it.first).put("content", it.second)) }
        msgs.put(JSONObject().put("role", "user").put("content", text))
        val body = JSONObject().put("model", model).put("messages", msgs).toString()

        val c = URL("$base/chat/completions").openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 8000
        c.readTimeout = 30000
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("Authorization", "Bearer $key")
        c.outputStream.use { it.write(body.toByteArray()) }
        if (c.responseCode !in 200..299) throw RuntimeException("HTTP ${c.responseCode}")
        val resp = c.inputStream.bufferedReader().readText()
        return JSONObject(resp).getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message").getString("content").trim()
    }

    private fun local(text: String): String {
        val f = File(ctx.filesDir, "model.task")
        if (!f.exists()) return "Офлайн-модели нет. В приложении нажми «Выбрать офлайн-модель»."
        if (llm == null) {
            llm = LlmInference.createFromOptions(
                ctx,
                LlmInference.LlmInferenceOptions.builder()
                    .setModelPath(f.absolutePath)
                    .setMaxTokens(1024)
                    .build()
            )
        }
        val sb = StringBuilder()
        sb.append("<start_of_turn>user\n$persona<end_of_turn>\n<start_of_turn>model\nОк.<end_of_turn>\n")
        hist.forEach {
            val role = if (it.first == "user") "user" else "model"
            sb.append("<start_of_turn>$role\n${it.second}<end_of_turn>\n")
        }
        sb.append("<start_of_turn>user\n$text<end_of_turn>\n<start_of_turn>model\n")
        return llm!!.generateResponse(sb.toString()).trim()
    }
}