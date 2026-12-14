package com.abdo.launcher

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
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
        title.text = "Floating Launcher"
        title.textSize = 26f
        title.setTextColor(Color.BLACK)
        root.addView(title)

        val info = TextView(this)
        info.text = "شغّل الزر العائم، وبعدين اسحبه لأي مكان على الشاشة. دوس عليه تفتح قائمة تطبيقاتك."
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

    private fun buildNotification(): Notification {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val builder: Notification.Builder
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel("launcher", "Floating Launcher", NotificationManager.IMPORTANCE_LOW)
            )
            builder = Notification.Builder(this, "launcher")
        } else {
            builder = Notification.Builder(this)
        }
        val pi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        return builder
            .setContentTitle("Floating Launcher شغّال")
            .setContentText("دوس على الزر العائم تفتح تطبيقاتك")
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

        bubbleParams = WindowManager.LayoutParams(
            size, size, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        bubbleParams.gravity = Gravity.TOP or Gravity.START
        bubbleParams.x = dp(6)
        bubbleParams.y = dp(200)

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
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - downX).toInt()
                    val dy = (e.rawY - downY).toInt()
                    if (abs(dx) > dp(6) || abs(dy) > dp(6)) moved = true
                    bubbleParams.x = startX + dx
                    bubbleParams.y = startY + dy
                    wm.updateViewLayout(v, bubbleParams)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) togglePanel()
                    true
                }
                else -> false
            }
        }

        wm.addView(v, bubbleParams)
        bubble = v
    }

    private fun togglePanel() {
        val open = panel
        if (open != null) {
            try { wm.removeView(open) } catch (e: Exception) { }
            panel = null
            return
        }

        val scroll = ScrollView(this)
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        scroll.addView(list)

        val bg = GradientDrawable()
        bg.cornerRadius = dp(16).toFloat()
        bg.setColor(Color.parseColor("#F7FFFFFF"))
        scroll.background = bg

        val pm = packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null)
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(mainIntent, 0)
            .sortedBy { it.loadLabel(pm).toString() }

        for (info in apps) {
            val pkg = info.activityInfo?.packageName ?: continue

            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(12), dp(8), dp(12), dp(8))

            val icon = ImageView(this)
            icon.setImageDrawable(info.loadIcon(pm))
            row.addView(icon, LinearLayout.LayoutParams(dp(34), dp(34)))

            val label = TextView(this)
            label.text = info.loadLabel(pm).toString()
            label.setTextColor(Color.BLACK)
            label.textSize = 15f
            label.setPadding(dp(12), 0, 0, 0)
            row.addView(label)

            row.setOnClickListener {
                val li = pm.getLaunchIntentForPackage(pkg)
                if (li != null) {
                    li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try {
                        val dm = resources.displayMetrics
                        val w = (dm.widthPixels * 0.85).toInt()
                        val h = (dm.heightPixels * 0.6).toInt()
                        val left = (dm.widthPixels - w) / 2
                        val top = (dm.heightPixels - h) / 3
                        val opts = android.app.ActivityOptions.makeBasic()
                        opts.setLaunchBounds(android.graphics.Rect(left, top, left + w, top + h))
                        startActivity(li, opts.toBundle())
                    } catch (e: Exception) {
                        startActivity(li)
                    }
                }
                closePanel()
            }
            list.addView(row)
        }

        val params = WindowManager.LayoutParams(
            dp(230), dp(400), overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = dp(6)
        params.y = dp(264)

        wm.addView(scroll, params)
        panel = scroll
    }

    private fun closePanel() {
        val p = panel ?: return
        try { wm.removeView(p) } catch (e: Exception) { }
        panel = null
    }
}
