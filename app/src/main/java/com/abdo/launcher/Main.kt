package com.abdo.launcher

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

private fun Context.dp(v: Int): Int =
    (v * resources.displayMetrics.density).toInt()

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(24), dp(48), dp(24), dp(24))
        root.setBackgroundColor(Color.WHITE)

        val title = TextView(this)
        title.text = "Abdo Launcher"
        title.textSize = 26f
        title.setTextColor(Color.parseColor("#0D47A1"))
        title.setTypeface(null, Typeface.BOLD)
        root.addView(title)

        val info = TextView(this)
        info.text = "شغّل الزر العائم، وبعدين اسحبه لأي مكان على الشاشة. دوس عليه تفتح القائمة، واضغط مطوّل عليه تقفله."
        info.textSize = 16f
        info.setTextColor(Color.DKGRAY)
        info.setPadding(0, dp(16), 0, dp(32))
        root.addView(info)

        val startBtn = Button(this)
        startBtn.text = "تشغيل الزر العائم"
        startBtn.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "اسمح للتطبيق إنه يظهر فوق التطبيقات التانية", Toast.LENGTH_LONG).show()
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + packageName)
                    )
                )
            } else {
                val i = Intent(this, FloatingService::class.java)
                if (Build.VERSION.SDK_INT >= 26) {
                    startForegroundService(i)
                } else {
                    startService(i)
                }
                Toast.makeText(this, "الزر شغّال", Toast.LENGTH_SHORT).show()
            }
        }
        root.addView(startBtn)

        val stopBtn = Button(this)
        stopBtn.text = "إيقاف الزر"
        stopBtn.setOnClickListener {
            stopService(Intent(this, FloatingService::class.java))
        }
        root.addView(stopBtn)

        setContentView(root)
    }
}

class FloatingService : Service() {

    private lateinit var wm: WindowManager
    private var bubble: View? = null
    private var panel: View? = null
    private lateinit var bubbleParams: WindowManager.LayoutParams
    private var torchOn = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        startForeground(1, buildNotification())
        addBubble()
    }

    override fun onDestroy() {
        super.onDestroy()
        bubble?.let { v -> try { wm.removeView(v) } catch (e: Exception) { } }
        panel?.let { v -> try { wm.removeView(v) } catch (e: Exception) { } }
        bubble = null
        panel = null
    }

    private fun overlayType(): Int =
        if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else WindowManager.LayoutParams.TYPE_PHONE

    private fun toast(m: String) {
        Toast.makeText(this, m, Toast.LENGTH_SHORT).show()
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val builder: Notification.Builder
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel("launcher", "Abdo Launcher", NotificationManager.IMPORTANCE_LOW)
            )
            builder = Notification.Builder(this, "launcher")
        } else {
            builder = Notification.Builder(this)
        }
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        return builder
            .setContentTitle("Abdo Launcher شغّال")
            .setContentText("دوس على الزر العائم تفتح القائمة")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    private fun addBubble() {
        val size = dp(56)
        val v = TextView(this)
        v.text = "☰"
        v.textSize = 24f
        v.gravity = Gravity.CENTER
        v.setTextColor(Color.WHITE)
        val bg = GradientDrawable()
        bg.shape = GradientDrawable.OVAL
        bg.setColor(Color.parseColor("#1E88E5"))
        bg.setStroke(dp(2), Color.WHITE)
        v.background = bg

        val prefs = getSharedPreferences("launcher", Context.MODE_PRIVATE)

        bubbleParams = WindowManager.LayoutParams(
            size, size, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        bubbleParams.gravity = Gravity.TOP or Gravity.START
        bubbleParams.x = prefs.getInt("x", dp(6))
        bubbleParams.y = prefs.getInt("y", dp(200))

        val handler = Handler(Looper.getMainLooper())
        var longRunnable: Runnable? = null
        var longPressed = false
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        v.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    startX = bubbleParams.x
                    startY = bubbleParams.y
                    moved = false
                    longPressed = false
                    longRunnable = Runnable {
                        longPressed = true
                        toast("تم إغلاق الزر")
                        stopSelf()
                    }
                    handler.postDelayed(longRunnable!!, 700)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - downX).toInt()
                    val dy = (e.rawY - downY).toInt()
                    if (abs(dx) > dp(8) || abs(dy) > dp(8)) {
                        moved = true
                        longRunnable?.let { handler.removeCallbacks(it) }
                    }
                    bubbleParams.x = startX + dx
                    bubbleParams.y = startY + dy
                    wm.updateViewLayout(v, bubbleParams)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    longRunnable?.let { handler.removeCallbacks(it) }
                    if (moved) {
                        val dm = resources.displayMetrics
                        if (bubbleParams.x < 0) bubbleParams.x = 0
                        if (bubbleParams.y < 0) bubbleParams.y = 0
                        if (bubbleParams.x > dm.widthPixels - size) bubbleParams.x = dm.widthPixels - size
                        if (bubbleParams.y > dm.heightPixels - size) bubbleParams.y = dm.heightPixels - size
                        wm.updateViewLayout(v, bubbleParams)
                        prefs.edit().putInt("x", bubbleParams.x).putInt("y", bubbleParams.y).apply()
                    } else if (!longPressed) {
                        togglePanel()
                    }
                    true
                }
                else -> false
            }
        }

        wm.addView(v, bubbleParams)
        bubble = v
    }

    private fun weight(): LinearLayout.LayoutParams {
        val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        lp.setMargins(dp(2), 0, dp(2), 0)
        return lp
    }

    private fun quickTile(emoji: String, label: String, action: () -> Unit): LinearLayout {
        val t = LinearLayout(this)
        t.orientation = LinearLayout.VERTICAL
        t.gravity = Gravity.CENTER
        t.setPadding(0, dp(8), 0, dp(8))
        val bg = GradientDrawable()
        bg.cornerRadius = dp(14).toFloat()
        bg.setColor(Color.parseColor("#EEF3FF"))
        t.background = bg

        val e = TextView(this)
        e.text = emoji
        e.textSize = 18f
        e.gravity = Gravity.CENTER
        t.addView(e)

        val l = TextView(this)
        l.text = label
        l.textSize = 9f
        l.setTextColor(Color.parseColor("#334155"))
        l.gravity = Gravity.CENTER
        t.addView(l)

        t.setOnClickListener { action() }
        return t
    }

    private fun open(i: Intent) {
        try {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        } catch (e: Exception) {
            toast("مش موجود على الجهاز")
        }
        closePanel()
    }

    private fun openDnd() {
        try {
            startActivity(
                Intent("android.settings.ZEN_MODE_SETTINGS")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e: Exception) {
            try {
                startActivity(
                    Intent(Settings.ACTION_SOUND_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (e2: Exception) {
                toast("مش موجود على الجهاز")
            }
        }
        closePanel()
    }

    private fun toggleTorch() {
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            var id: String? = null
            for (c in cm.cameraIdList) {
                val ch = cm.getCameraCharacteristics(c)
                val has = ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) ?: false
                if (has) {
                    id = c
                    break
                }
            }
            if (id == null) {
                toast("مفيش كشاف في الموبايل")
                return
            }
            torchOn = !torchOn
            cm.setTorchMode(id, torchOn)
        } catch (e: Exception) {
            toast("مش قادر أشغّل الكشاف")
        }
    }

    private fun statusText(): String {
        return try {
            val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val bi = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val raw = bi?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            val temp = Math.round(raw / 10.0 * 10.0) / 10.0
            "🔋 " + level + "%      🌡️ " + temp + "°C"
        } catch (e: Exception) {
            ""
        }
    }

    private fun togglePanel() {
        if (panel != null) {
            closePanel()
            return
        }

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.setPadding(dp(12), dp(12), dp(12), dp(6))
        val cardBg = GradientDrawable()
        cardBg.cornerRadius = dp(22).toFloat()
        cardBg.setColor(Color.WHITE)
        card.background = cardBg
        card.elevation = dp(14).toFloat()

        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL

        val title = TextView(this)
        title.text = "Abdo Launcher"
        title.setTextColor(Color.parseColor("#0D47A1"))
        title.textSize = 16f
        title.setTypeface(null, Typeface.BOLD)
        header.addView(title, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val close = TextView(this)
        close.text = "✕"
        close.textSize = 18f
        close.setTextColor(Color.parseColor("#777777"))
        close.setPadding(dp(10), dp(2), dp(6), dp(6))
        close.setOnClickListener { closePanel() }
        header.addView(close)
        card.addView(header)

        val status = TextView(this)
        status.text = statusText()
        status.textSize = 12f
        status.setTextColor(Color.parseColor("#555555"))
        status.setPadding(dp(2), dp(6), 0, 0)
        card.addView(status)

        val row1 = LinearLayout(this)
        row1.orientation = LinearLayout.HORIZONTAL
        row1.setPadding(0, dp(8), 0, 0)
        row1.addView(quickTile("🔦", "كشاف") { toggleTorch() }, weight())
        row1.addView(quickTile("📶", "واي فاي") { open(Intent(Settings.ACTION_WIFI_SETTINGS)) }, weight())
        row1.addView(quickTile("🔵", "بلوتوث") { open(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }, weight())
        row1.addView(quickTile("📡", "نقطة اتصال") { open(Intent(Settings.ACTION_WIRELESS_SETTINGS)) }, weight())
        card.addView(row1)

        val row2 = LinearLayout(this)
        row2.orientation = LinearLayout.HORIZONTAL
        row2.setPadding(0, dp(6), 0, 0)
        row2.addView(quickTile("📷", "كاميرا") { open(Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) }, weight())
        row2.addView(quickTile("☎️", "اتصال") { open(Intent(Intent.ACTION_DIAL)) }, weight())
        row2.addView(quickTile("🎮", "وضع اللعب") { openDnd() }, weight())
        row2.addView(quickTile("⚙️", "إعدادات") { open(Intent(Settings.ACTION_SETTINGS)) }, weight())
        card.addView(row2)

        val search = EditText(this)
        search.hint = "ابحث عن تطبيق..."
        search.textSize = 13f
        search.setSingleLine(true)
        val sBg = GradientDrawable()
        sBg.cornerRadius = dp(14).toFloat()
        sBg.setColor(Color.parseColor("#F1F3F6"))
        search.background = sBg
        search.setPadding(dp(12), dp(8), dp(12), dp(8))
        val sLp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        sLp.topMargin = dp(10)
        card.addView(search, sLp)

        val scroller = ScrollView(this)
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        scroller.addView(list)
        card.addView(
            scroller,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        val pm = packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null)
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(mainIntent, 0)
            .sortedBy { it.loadLabel(pm).toString() }

        val entries = ArrayList<Pair<View, String>>()
        for (info in apps) {
            val pkg = info.activityInfo?.packageName ?: continue
            val name = info.loadLabel(pm).toString()

            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(8), dp(7), dp(8), dp(7))

            val icon = ImageView(this)
            icon.setImageDrawable(info.loadIcon(pm))
            row.addView(icon, LinearLayout.LayoutParams(dp(32), dp(32)))

            val label = TextView(this)
            label.text = name
            label.setTextColor(Color.parseColor("#222222"))
            label.textSize = 14f
            label.setPadding(dp(12), 0, 0, 0)
            row.addView(label)

            row.setOnClickListener {
                val li = pm.getLaunchIntentForPackage(pkg)
                if (li != null) {
                    li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try { startActivity(li) } catch (e: Exception) { }
                }
                closePanel()
            }
            list.addView(row)
            entries.add(Pair(row, name))
        }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) { }
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s?.toString()?.trim()?.lowercase() ?: ""
                for (e in entries) {
                    e.first.visibility =
                        if (q.isEmpty() || e.second.lowercase().contains(q)) View.VISIBLE else View.GONE
                }
            }
            override fun afterTextChanged(s: Editable?) { }
        })

        val params = WindowManager.LayoutParams(
            dp(280), dp(500), overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = dp(4)
        params.y = dp(110)

        wm.addView(card, params)
        panel = card
    }

    private fun closePanel() {
        val p = panel ?: return
        try { wm.removeView(p) } catch (e: Exception) { }
        panel = null
    }
}
