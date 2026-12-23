package com.example.core.service

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.example.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object FloatingCockpitController {
    private val _isFloatingServiceRunning = MutableStateFlow(false)
    val isFloatingServiceRunning: StateFlow<Boolean> = _isFloatingServiceRunning.asStateFlow()

    private val _inAppHudVisible = MutableStateFlow(true)
    val inAppHudVisible: StateFlow<Boolean> = _inAppHudVisible.asStateFlow()

    var onQuickKillSwitch: (() -> Unit)? = null
    var onQuickCyclePair: (() -> Unit)? = null

    val currentPair = MutableStateFlow("EUR/USD (OTC)")
    val isDemoVerified = MutableStateFlow(false)
    val agentRunStatus = MutableStateFlow("প্রস্তুত")

    fun setFloatingRunning(running: Boolean) {
        _isFloatingServiceRunning.value = running
    }

    fun toggleInAppHud(visible: Boolean? = null) {
        _inAppHudVisible.value = visible ?: !_inAppHudVisible.value
    }

    fun canDrawOverlays(context: Context): Boolean {
        return Settings.canDrawOverlays(context)
    }

    fun startOverlay(context: Context) {
        if (!canDrawOverlays(context)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:${context.packageName}")
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startActivity(intent)
            return
        }
        val serviceIntent = Intent(context, FloatingCockpitService::class.java)
        context.startService(serviceIntent)
    }

    fun stopOverlay(context: Context) {
        val serviceIntent = Intent(context, FloatingCockpitService::class.java)
        context.stopService(serviceIntent)
    }
}

class FloatingCockpitService : Service() {

    private var windowManager: WindowManager? = null
    private var floatingView: View? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        FloatingCockpitController.setFloatingRunning(true)
        createFloatingHud()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createFloatingHud() {
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 200
        }

        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(24, 16, 24, 16)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FAFFFFFF"))
                setStroke(3, Color.parseColor("#0F52BA"))
                cornerRadius = 32f
            }
            elevation = 12f
            gravity = Gravity.CENTER_VERTICAL
        }

        val statusDot = View(this).apply {
            val size = 20
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                marginEnd = 16
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (FloatingCockpitController.isDemoVerified.value) Color.parseColor("#047857") else Color.parseColor("#B45309"))
            }
        }
        rootLayout.addView(statusDot)

        val pairText = TextView(this).apply {
            text = FloatingCockpitController.currentPair.value
            setTextColor(Color.parseColor("#0F172A"))
            textSize = 12f
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = 16 }
        }
        rootLayout.addView(pairText)

        val cycleBtn = Button(this).apply {
            text = "NEXT"
            textSize = 10f
            setTextColor(Color.parseColor("#0F52BA"))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EBF2FE"))
                setStroke(2, Color.parseColor("#CBD5E1"))
                cornerRadius = 16f
            }
            setPadding(16, 4, 16, 4)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = 12 }
            setOnClickListener {
                FloatingCockpitController.onQuickCyclePair?.invoke()
                pairText.text = FloatingCockpitController.currentPair.value
            }
        }
        rootLayout.addView(cycleBtn)

        val killBtn = Button(this).apply {
            text = "STOP"
            textSize = 10f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#DC2626"))
                cornerRadius = 16f
            }
            setPadding(16, 4, 16, 4)
            setOnClickListener {
                FloatingCockpitController.onQuickKillSwitch?.invoke()
                statusDot.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.parseColor("#DC2626"))
                }
            }
        }
        rootLayout.addView(killBtn)

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var isClick = false

        rootLayout.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    isClick = true
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (kotlin.math.abs(dx) > 10 || kotlin.math.abs(dy) > 10) {
                        isClick = false
                    }
                    params.x = initialX + dx
                    params.y = initialY + dy
                    windowManager?.updateViewLayout(rootLayout, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (isClick) {
                        val launchIntent = Intent(this, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                        startActivity(launchIntent)
                    }
                    true
                }
                else -> false
            }
        }

        floatingView = rootLayout
        windowManager?.addView(floatingView, params)
    }

    override fun onDestroy() {
        super.onDestroy()
        FloatingCockpitController.setFloatingRunning(false)
        floatingView?.let {
            windowManager?.removeView(it)
            floatingView = null
        }
    }
}
