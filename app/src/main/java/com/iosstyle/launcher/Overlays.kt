package com.iosstyle.launcher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/** Spotlight style search that appears when you swipe down on the home screen. */
class Spotlight(
    ctx: Context,
    private val apps: List<AppInfo>,
    topInset: Int,
    private val onLaunch: (AppInfo, View) -> Unit,
    private val onClose: () -> Unit
) : FrameLayout(ctx) {

    private val edit = EditText(ctx)
    private val results = LinearLayout(ctx)

    init {
        setBackgroundColor(clr("#59000000"))
        isClickable = true
        setOnClickListener { onClose() }

        val col = LinearLayout(ctx)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(ctx.dp(16), topInset + ctx.dp(16), ctx.dp(16), 0)

        edit.hint = "Search"
        edit.setHintTextColor(clr("#99FFFFFF"))
        edit.setTextColor(Color.WHITE)
        edit.textSize = 17f
        edit.isSingleLine = true
        edit.background = roundBg(clr("#4DFFFFFF"), ctx.dp(14))
        edit.setPadding(ctx.dp(14), 0, ctx.dp(14), 0)
        ctx.getDrawable(R.drawable.ic_search)?.let {
            val d = it.mutate()
            d.setTint(clr("#B3FFFFFF"))
            edit.setCompoundDrawablesWithIntrinsicBounds(d, null, null, null)
        }
        edit.compoundDrawablePadding = ctx.dp(8)
        col.addView(edit, LinearLayout.LayoutParams(MATCH, ctx.dp(44)))

        results.orientation = LinearLayout.VERTICAL
        results.background = roundBg(clr("#8C1C1C1E"), ctx.dp(18))
        results.setPadding(ctx.dp(4), ctx.dp(4), ctx.dp(4), ctx.dp(4))
        val sv = ScrollView(ctx)
        sv.isVerticalScrollBarEnabled = false
        sv.addView(results, LayoutParams(MATCH, WRAP))
        val svLp = LinearLayout.LayoutParams(MATCH, WRAP)
        svLp.topMargin = ctx.dp(14)
        col.addView(sv, svLp)

        addView(col, LayoutParams(MATCH, MATCH))

        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                refresh(s?.toString() ?: "")
            }
        })
        refresh("")

        post {
            edit.requestFocus()
            val imm = ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun refresh(q: String) {
        val c = context
        results.removeAllViews()
        val list = if (q.isBlank()) apps.take(6)
        else apps.filter { it.label.contains(q.trim(), ignoreCase = true) }.take(12)
        if (list.isEmpty()) {
            results.visibility = View.GONE
            return
        }
        results.visibility = View.VISIBLE
        if (q.isBlank()) {
            val h = TextView(c)
            h.text = "Suggestions"
            h.setTextColor(clr("#99FFFFFF"))
            h.textSize = 13f
            h.setPadding(c.dp(12), c.dp(8), c.dp(12), c.dp(4))
            results.addView(h)
        }
        for (app in list) {
            val row = LinearLayout(c)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(c.dp(10), c.dp(8), c.dp(10), c.dp(8))
            val iv = ImageView(c)
            iv.setImageBitmap(IconFactory.get(c, app, c.dp(40)))
            row.addView(iv, LinearLayout.LayoutParams(c.dp(40), c.dp(40)))
            val tv = TextView(c)
            tv.text = app.label
            tv.setTextColor(Color.WHITE)
            tv.textSize = 17f
            tv.maxLines = 1
            val lp = LinearLayout.LayoutParams(WRAP, WRAP)
            lp.leftMargin = c.dp(12)
            row.addView(tv, lp)
            row.setOnClickListener { onLaunch(app, iv) }
            results.addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        }
    }
}

/** Control Center style panel: connectivity, brightness, volume, quick tiles. */
class ControlCenter(
    private val act: Activity,
    topInset: Int,
    private val onClose: () -> Unit
) : FrameLayout(act) {

    companion object {
        var torchOn = false
    }

    private val cam = act.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val camId: String? = try {
        cam.cameraIdList.firstOrNull {
            cam.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    } catch (e: Exception) {
        null
    }
    private var torchTile: ImageView? = null
    private var askedWrite = false

    private fun go(i: Intent) {
        try {
            act.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            onClose()
        } catch (e: Exception) {
        }
    }

    private fun setBrightness(f: Float) {
        if (Settings.System.canWrite(act)) {
            Settings.System.putInt(
                act.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(
                act.contentResolver, Settings.System.SCREEN_BRIGHTNESS,
                (f * 255).toInt().coerceIn(1, 255)
            )
        } else if (!askedWrite) {
            askedWrite = true
            go(
                Intent(
                    Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.parse("package:" + act.packageName)
                )
            )
        }
    }

    private fun toggleTorch() {
        val id = camId ?: return
        try {
            cam.setTorchMode(id, !torchOn)
            torchOn = !torchOn
            styleTorch()
        } catch (e: Exception) {
        }
    }

    private fun styleTorch() {
        val t = torchTile ?: return
        t.background = roundBg(if (torchOn) Color.WHITE else clr("#59FFFFFF"), act.dp(22))
        t.setColorFilter(if (torchOn) clr("#3A3A3C") else Color.WHITE)
    }

    private fun tile(size: Int, icon: Int, click: () -> Unit): ImageView {
        val iv = ImageView(act)
        iv.setImageResource(icon)
        iv.setPadding(size / 3, size / 3, size / 3, size / 3)
        iv.background = roundBg(clr("#59FFFFFF"), act.dp(22))
        iv.setOnClickListener { click() }
        return iv
    }

    private fun circle(d: Int, icon: Int, click: () -> Unit): ImageView {
        val iv = ImageView(act)
        iv.setImageResource(icon)
        iv.setPadding(d / 4, d / 4, d / 4, d / 4)
        iv.background = ovalBg(clr("#66000000"))
        iv.setOnClickListener { click() }
        return iv
    }

    init {
        setBackgroundColor(clr("#59000000"))
        isClickable = true
        setOnClickListener { onClose() }

        val sw = act.resources.displayMetrics.widthPixels
        val side = act.dp(18)
        val gap = act.dp(12)
        val cell = (sw - 2 * side - 3 * gap) / 4

        val col = LinearLayout(act)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(side, topInset + act.dp(36), side, 0)

        // ---- row 1: connectivity card + brightness + volume
        val row1 = LinearLayout(act)
        row1.orientation = LinearLayout.HORIZONTAL

        val card = LinearLayout(act)
        card.orientation = LinearLayout.VERTICAL
        card.gravity = Gravity.CENTER
        card.background = roundBg(clr("#59FFFFFF"), act.dp(28))
        card.isClickable = true
        val d = (cell * 0.72f).toInt()
        fun circleRow(a: Int, ia: () -> Unit, b: Int, ib: () -> Unit): LinearLayout {
            val r = LinearLayout(act)
            r.orientation = LinearLayout.HORIZONTAL
            r.gravity = Gravity.CENTER
            val lp1 = LinearLayout.LayoutParams(d, d)
            lp1.rightMargin = act.dp(10)
            r.addView(circle(d, a, ia), lp1)
            r.addView(circle(d, b, ib), LinearLayout.LayoutParams(d, d))
            return r
        }
        val r1 = circleRow(
            R.drawable.ic_airplane, { go(Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)) },
            R.drawable.ic_cellular, { go(Intent(Settings.ACTION_DATA_ROAMING_SETTINGS)) }
        )
        val r2 = circleRow(
            R.drawable.ic_wifi, { go(Intent(Settings.ACTION_WIFI_SETTINGS)) },
            R.drawable.ic_bluetooth, { go(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
        )
        card.addView(r1)
        val r2lp = LinearLayout.LayoutParams(WRAP, WRAP)
        r2lp.topMargin = act.dp(10)
        card.addView(r2, r2lp)
        row1.addView(card, LinearLayout.LayoutParams(2 * cell + gap, 2 * cell + gap))

        val am = act.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curBright = try {
            Settings.System.getInt(act.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
        } catch (e: Exception) {
            0.5f
        }

        val bright = VSlider(act, R.drawable.ic_brightness, curBright) { setBrightness(it) }
        val bLp = LinearLayout.LayoutParams(cell, 2 * cell + gap)
        bLp.leftMargin = gap
        row1.addView(bright, bLp)

        val vol = VSlider(
            act, R.drawable.ic_volume,
            am.getStreamVolume(AudioManager.STREAM_MUSIC) / maxVol.toFloat()
        ) { f ->
            am.setStreamVolume(AudioManager.STREAM_MUSIC, (f * maxVol).roundToInt(), 0)
        }
        val vLp = LinearLayout.LayoutParams(cell, 2 * cell + gap)
        vLp.leftMargin = gap
        row1.addView(vol, vLp)
        col.addView(row1)

        // ---- row 2: quick tiles
        val row2 = LinearLayout(act)
        row2.orientation = LinearLayout.HORIZONTAL

        val torch = tile(cell, R.drawable.ic_flash) { toggleTorch() }
        torchTile = torch
        styleTorch()
        val clock = tile(cell, R.drawable.ic_clock) { go(Intent(AlarmClock.ACTION_SHOW_ALARMS)) }
        val calc = tile(cell, R.drawable.ic_calculator) {
            go(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR))
        }
        val camera = tile(cell, R.drawable.ic_camera) {
            go(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        }
        for ((i, t) in listOf(torch, clock, calc, camera).withIndex()) {
            val lp = LinearLayout.LayoutParams(cell, cell)
            if (i > 0) lp.leftMargin = gap
            row2.addView(t, lp)
        }
        val row2Lp = LinearLayout.LayoutParams(MATCH, WRAP)
        row2Lp.topMargin = gap
        col.addView(row2, row2Lp)

        addView(col, LayoutParams(MATCH, WRAP))
    }
}
