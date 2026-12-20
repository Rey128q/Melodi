package com.example.astralite

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import kotlin.math.abs

class OverlayService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var brain: Brain
    private lateinit var lp: WindowManager.LayoutParams
    private var root: LinearLayout? = null
    private lateinit var bubble: TextView
    private lateinit var inputRow: LinearLayout
    private lateinit var input: EditText
    private var recognizer: SpeechRecognizer? = null
    private val main = Handler(Looper.getMainLooper())
    private val hideBubble = Runnable { bubble.visibility = View.GONE }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startFg()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        brain = Brain(this)
        buildOverlay()
    }

    override fun onDestroy() {
        recognizer?.destroy()
        root?.let { runCatching { wm.removeView(it) } }
        super.onDestroy()
    }

    private fun startFg() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel("melodi", "Melodi", NotificationManager.IMPORTANCE_MIN)
        )
        val n = Notification.Builder(this, "melodi")
            .setContentTitle("Melodi на экране")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
    }

    private fun buildOverlay() {
        val d = resources.displayMetrics.density
        fun dp(x: Int) = (x * d).toInt()

        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val character = ImageView(this).apply {
            setImageBitmap(loadChar())
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(dp(130), dp(130))
        }

        bubble = TextView(this).apply {
            setTextColor(Color.BLACK)
            textSize = 14f
            maxWidth = dp(240)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply {
                setColor(0xF2FFFFFF.toInt()); cornerRadius = dp(14).toFloat()
            }
            visibility = View.GONE
        }

        input = EditText(this).apply {
            hint = "Скажи что-нибудь"
            setSingleLine()
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(dp(150), LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        val mic = Button(this).apply { text = "🎤"; setOnClickListener { startListening() } }
        val send = Button(this).apply {
            text = "➤"
            setOnClickListener { send(input.text.toString()) }
        }
        inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(6), dp(4), dp(6), dp(4))
            background = GradientDrawable().apply {
                setColor(0xF2FFFFFF.toInt()); cornerRadius = dp(14).toFloat()
            }
            addView(input); addView(mic); addView(send)
            visibility = View.GONE
        }

        box.addView(character)
        box.addView(bubble)
        box.addView(inputRow)
        root = box

        lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(20); y = dp(200)
        }

        var sx = 0; var sy = 0; var tx = 0f; var ty = 0f; var moved = false
        character.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    sx = lp.x; sy = lp.y; tx = e.rawX; ty = e.rawY; moved = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - tx).toInt()
                    val dy = (e.rawY - ty).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    if (moved) {
                        lp.x = sx + dx; lp.y = sy + dy
                        wm.updateViewLayout(box, lp)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> { if (!moved) toggleInput(); true }
                else -> false
            }
        }

        wm.addView(box, lp)
        say("Привет! Тапни меня, поболтаем.")
    }

    private fun loadChar(): Bitmap {
        val f = File(filesDir, "char.png")
        if (f.exists()) BitmapFactory.decodeFile(f.absolutePath)?.let { return it }
        // Заглушка, пока своя картинка не выбрана
        val bmp = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0xFFFFD9C7.toInt(); c.drawCircle(150f, 150f, 140f, p)
        p.color = Color.BLACK
        c.drawCircle(105f, 130f, 14f, p); c.drawCircle(195f, 130f, 14f, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 8f
        c.drawArc(100f, 150f, 200f, 220f, 20f, 140f, false, p)
        return bmp
    }

    private fun toggleInput() {
        val show = inputRow.visibility != View.VISIBLE
        inputRow.visibility = if (show) View.VISIBLE else View.GONE
        lp.flags = if (show) {
            lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        } else {
            lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        }
        wm.updateViewLayout(root, lp)
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        if (show) {
            input.requestFocus()
            input.post { imm.showSoftInput(input, 0) }
        } else {
            imm.hideSoftInputFromWindow(input.windowToken, 0)
        }
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            say("Распознавание речи недоступно на этом устройстве.")
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            say("Сначала разреши доступ к микрофону в приложении.")
            return
        }

        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    say("Слушаю…")
                }

                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    say("Обрабатываю речь…")
                }

                override fun onError(error: Int) {
                    say("Не удалось распознать речь (код $error).")
                }

                override fun onResults(results: Bundle?) {
                    val text = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    if (text.isNotBlank()) {
                        input.setText(text)
                        send(text)
                    } else {
                        say("Не удалось распознать речь. Попробуй ещё раз.")
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        try {
            recognizer?.startListening(intent)
        } catch (e: RuntimeException) {
            say("Не удалось запустить распознавание речи: ${e.message}")
        }
    }

    private fun send(text: String) {
        val prompt = text.trim()
        if (prompt.isEmpty()) return

        input.text.clear()
        say("Думаю…")
        brain.ask(prompt) { reply -> say(reply) }
    }

    private fun say(text: String) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { say(text) }
            return
        }
        bubble.text = text
        bubble.visibility = View.VISIBLE
        main.removeCallbacks(hideBubble)
        main.postDelayed(hideBubble, 8000)
    }
}