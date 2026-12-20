package com.example.astralite

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File

class MainActivity : Activity() {

    private val reqImage = 1
    private val reqModel = 2
    private lateinit var base: EditText
    private lateinit var key: EditText
    private lateinit var model: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = getSharedPreferences("cfg", MODE_PRIVATE)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        fun label(t: String) {
            col.addView(TextView(this).apply { text = t; textSize = 13f })
        }
        fun field(hint: String, k: String, secret: Boolean = false): EditText =
            EditText(this).apply {
                this.hint = hint
                setText(p.getString(k, ""))
                setSingleLine()
                if (secret) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                col.addView(this)
            }
        fun btn(t: String, f: () -> Unit) {
            col.addView(Button(this).apply { text = t; setOnClickListener { f() } })
        }

        label("Онлайн-мозги (любой API формата OpenAI: Gemini, DeepSeek и т.д.). Пусто = только офлайн.")
        base = field("Адрес API, напр. https://api.deepseek.com", "base")
        key = field("API-ключ", "key", secret = true)
        model = field("Название модели, напр. deepseek-chat", "model")

        fun save() {
            p.edit()
                .putString("base", base.text.toString())
                .putString("key", key.text.toString())
                .putString("model", model.text.toString())
                .apply()
        }

        btn("Сохранить настройки") { save(); toast("Сохранено") }
        btn("1. Выбрать картинку персонажа") { pick(reqImage, "image/*") }
        btn("2. Выбрать офлайн-модель (.task)") { pick(reqModel, "*/*") }
        btn("3. Разрешить поверх экрана") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        btn("4. Разрешить микрофон и уведомления") {
            val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
            requestPermissions(perms.toTypedArray(), 10)
        }
        btn("ЗАПУСТИТЬ") {
            save()
            if (!Settings.canDrawOverlays(this)) {
                toast("Сначала шаг 3: разреши показ поверх экрана")
            } else {
                stopService(Intent(this, OverlayService::class.java))
                startForegroundService(Intent(this, OverlayService::class.java))
                toast("Запущено. Тапни персонажа, чтобы поговорить")
            }
        }
        btn("Остановить") { stopService(Intent(this, OverlayService::class.java)) }

        setContentView(ScrollView(this).apply { addView(col) })
    }

    private fun pick(code: Int, mime: String) {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mime
        }
        startActivityForResult(i, code)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        val name = if (requestCode == reqImage) "char.png" else "model.task"
        toast("Копирую файл, подожди…")
        Thread {
            try {
                contentResolver.openInputStream(uri)?.use { input ->
                    File(filesDir, name).outputStream().use { input.copyTo(it) }
                }
                runOnUiThread { toast("Готово. Перезапусти персонажа кнопкой ЗАПУСТИТЬ") }
            } catch (e: Exception) {
                runOnUiThread { toast("Ошибка: ${e.message}") }
            }
        }.start()
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
}