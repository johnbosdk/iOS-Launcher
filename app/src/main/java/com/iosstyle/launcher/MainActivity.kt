package com.iosstyle.launcher

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ScrollView
import android.text.Editable
import android.text.TextWatcher
import android.widget.TextClock
import android.widget.TextView
import androidx.viewpager2.widget.ViewPager2
import kotlin.math.abs
import kotlin.math.min

class MainActivity : Activity() {

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private lateinit var root: FrameLayout
    private lateinit var content: FrameLayout
    private var pager: ViewPager2? = null
    private var dockView: View? = null
    private var dotsView: View? = null
    private val dotViews = ArrayList<View>()

    private var topInset = 0
    private var bottomInset = 0
    private var built = false
    private var libIndex = 0
    private var allApps: List<AppInfo> = emptyList()
    private var overlay: View? = null

    private var downX = 0f
    private var downY = 0f
    private var tracking = false

    private val pkgReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            IconFactory.clear()
            if (built) buildContent()
        }
    }

    // ------------------------------------------------------------------ lifecycle

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION

        root = FrameLayout(this)
        content = FrameLayout(this)
        root.addView(content, FrameLayout.LayoutParams(MATCH, MATCH))
        setContentView(root)

        root.setOnApplyWindowInsetsListener { _, ins ->
            val t = ins.systemWindowInsetTop
            val b = ins.systemWindowInsetBottom
            if (!built || t != topInset || b != bottomInset) {
                topInset = t
                bottomInset = b
                built = true
                buildContent()
            }
            ins
        }
        root.requestApplyInsets()
        root.post {
            if (!built) {
                topInset = resDim("status_bar_height")
                bottomInset = 0
                built = true
                buildContent()
            }
        }

        val f = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(pkgReceiver, f, Context.RECEIVER_EXPORTED)
        else registerReceiver(pkgReceiver, f)
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(pkgReceiver)
        } catch (e: Exception) {
        }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        closeOverlay()
        pager?.setCurrentItem(0, true)
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (overlay != null) closeOverlay()
        else pager?.let { if (it.currentItem != 0) it.setCurrentItem(0, true) }
    }

    private fun resDim(name: String): Int {
        val id = resources.getIdentifier(name, "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else 0
    }

    // ------------------------------------------------------------------ gestures

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        val pg = pager
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                tracking = overlay == null && pg != null && pg.currentItem < libIndex
            }
            MotionEvent.ACTION_UP -> {
                if (tracking) {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (dy > dp(90) && abs(dx) < dy * 0.6f) {
                        val sw = resources.displayMetrics.widthPixels
                        val sh = resources.displayMetrics.heightPixels
                        if (downX > sw * 0.62f && downY < sh * 0.25f) showControlCenter()
                        else showSpotlight()
                    }
                }
                tracking = false
            }
            MotionEvent.ACTION_CANCEL -> tracking = false
        }
        return super.dispatchTouchEvent(ev)
    }

    // ------------------------------------------------------------------ overlays

    private fun setBlur(on: Boolean) {
        if (Build.VERSION.SDK_INT >= 31) {
            content.setRenderEffect(
                if (on) RenderEffect.createBlurEffect(40f, 40f, Shader.TileMode.CLAMP) else null
            )
        }
    }

    private fun openOverlay(v: View) {
        closeOverlay()
        overlay = v
        v.alpha = 0f
        root.addView(v, FrameLayout.LayoutParams(MATCH, MATCH))
        v.animate().alpha(1f).setDuration(180).start()
        setBlur(true)
    }

    private fun closeOverlay() {
        val v = overlay ?: return
        overlay = null
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(v.windowToken, 0)
        v.animate().alpha(0f).setDuration(150).withEndAction { root.removeView(v) }.start()
        setBlur(false)
    }

    private fun showSpotlight() {
        openOverlay(
            Spotlight(this, allApps, topInset, { app, _ ->
                closeOverlay()
                AppRepo.launch(this, app)
            }, { closeOverlay() })
        )
    }

    private fun showControlCenter() {
        openOverlay(ControlCenter(this, topInset) { closeOverlay() })
    }

    private fun showFolder(title: String, list: List<AppInfo>) {
        val sw = resources.displayMetrics.widthPixels
        val frame = FrameLayout(this)
        frame.setBackgroundColor(clr("#59000000"))
        frame.isClickable = true
        frame.setOnClickListener { closeOverlay() }

        val cardW = sw - dp(40)
        val pad = dp(14)
        val cellW = (cardW - 2 * pad) / 4
        val iconSize = (cellW * 0.62f).toInt()

        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = roundBg(clr("#B3262628"), dp(30))
        card.setPadding(pad, dp(16), pad, dp(10))
        card.isClickable = true

        val t = TextView(this)
        t.text = title
        t.setTextColor(Color.WHITE)
        t.textSize = 20f
        t.typeface = Typeface.DEFAULT_BOLD
        t.gravity = Gravity.CENTER
        card.addView(t, LinearLayout.LayoutParams(MATCH, WRAP))

        val grid = IconGrid(this, 4, iconSize + dp(34))
        for (a in list) {
            grid.addView(makeCell(a, iconSize, true, dp(10)) { closeOverlay() })
        }
        val sv = ScrollView(this)
        sv.isVerticalScrollBarEnabled = false
        sv.addView(grid, FrameLayout.LayoutParams(MATCH, WRAP))
        val svLp = LinearLayout.LayoutParams(MATCH, WRAP)
        svLp.topMargin = dp(8)
        card.addView(sv, svLp)

        val lp = FrameLayout.LayoutParams(cardW, WRAP, Gravity.CENTER)
        lp.topMargin = topInset + dp(40)
        lp.bottomMargin = bottomInset + dp(40)
        frame.addView(card, lp)
        openOverlay(frame)
    }

    // ------------------------------------------------------------------ building the UI

    private fun pickDock(all: List<AppInfo>): List<AppInfo> {
        val intents = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE),
            Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        )
        val picked = ArrayList<AppInfo>()
        for (i in intents) {
            val pkg = AppRepo.defaultPackage(this, i) ?: continue
            val app = all.firstOrNull { it.pkg == pkg } ?: continue
            if (picked.none { it.pkg == app.pkg }) picked.add(app)
        }
        for (a in all) {
            if (picked.size >= 4) break
            if (picked.none { it.pkg == a.pkg }) picked.add(a)
        }
        return picked.take(4)
    }

    private fun buildContent() {
        val keep = pager?.currentItem ?: 0
        content.removeAllViews()
        dotViews.clear()

        val dm = resources.displayMetrics
        val sw = dm.widthPixels
        val sh = dm.heightPixels
        val cellW = sw / 4
        val iconSize = (cellW * 0.62f).toInt()
        val dockH = iconSize + dp(24)
        val dockBottom = bottomInset + dp(8)
        val dotsBottom = dockBottom + dockH + dp(14)
        val padBottom = dotsBottom + dp(18)
        val cellH = ((sh - topInset - dp(10) - padBottom) * 0.98f / 6f).toInt()

        val all = AppRepo.load(this)
        allApps = all
        val dockApps = pickDock(all)
        val rest = all.filter { a -> dockApps.none { it.pkg == a.pkg && it.activity == a.activity } }

        // split into pages: first page has a clock widget (4 rows), others 6 rows
        val pagesApps = ArrayList<List<AppInfo>>()
        var idx = 0
        var cap = 16
        while (idx < rest.size || pagesApps.isEmpty()) {
            pagesApps.add(rest.subList(min(idx, rest.size), min(rest.size, idx + cap)))
            idx += cap
            cap = 24
        }

        val views = ArrayList<View>()
        pagesApps.forEachIndexed { i, list -> views.add(homePage(list, i == 0, iconSize, cellH)) }
        libIndex = views.size
        views.add(libraryPage(all, sw))

        // pager
        val pg = ViewPager2(this)
        pg.adapter = PageAdapter(views)
        pg.offscreenPageLimit = 1
        content.addView(pg, FrameLayout.LayoutParams(MATCH, MATCH))
        pager = pg

        // dots
        val dots = LinearLayout(this)
        dots.orientation = LinearLayout.HORIZONTAL
        for (i in 0 until libIndex) {
            val d = View(this)
            val lp = LinearLayout.LayoutParams(dp(7), dp(7))
            lp.leftMargin = dp(4)
            lp.rightMargin = dp(4)
            dots.addView(d, lp)
            dotViews.add(d)
        }
        val dotsLp = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        dotsLp.bottomMargin = dotsBottom
        content.addView(dots, dotsLp)
        dotsView = dots

        // dock
        val dock = LinearLayout(this)
        dock.orientation = LinearLayout.HORIZONTAL
        dock.gravity = Gravity.CENTER_VERTICAL
        dock.background = roundBg(clr("#47FFFFFF"), dp(32))
        dock.setPadding(dp(6), 0, dp(6), 0)
        for (a in dockApps) {
            val cell = makeCell(a, iconSize, false, 0)
            cell.gravity = Gravity.CENTER
            dock.addView(cell, LinearLayout.LayoutParams(0, MATCH, 1f))
        }
        val dockLp = FrameLayout.LayoutParams(MATCH, dockH, Gravity.BOTTOM)
        dockLp.leftMargin = dp(12)
        dockLp.rightMargin = dp(12)
        dockLp.bottomMargin = dockBottom
        content.addView(dock, dockLp)
        dockView = dock

        pg.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageScrolled(position: Int, offset: Float, px: Int) {
                applyChrome(position, offset)
            }

            override fun onPageSelected(position: Int) {
                updateDots(position)
            }
        })
        val start = min(keep, views.size - 1)
        pg.setCurrentItem(start, false)
        applyChrome(start, 0f)
        updateDots(start)
    }

    /** Fade dock + dots out when sliding to the App Library. */
    private fun applyChrome(position: Int, offset: Float) {
        val a = when {
            position >= libIndex -> 0f
            position == libIndex - 1 -> 1f - offset
            else -> 1f
        }
        for (v in listOf(dockView, dotsView)) {
            v ?: continue
            v.alpha = a
            v.visibility = if (a < 0.02f) View.INVISIBLE else View.VISIBLE
        }
    }

    private fun updateDots(sel: Int) {
        dotViews.forEachIndexed { i, v ->
            v.background = ovalBg(if (i == sel) Color.WHITE else clr("#66FFFFFF"))
        }
    }

    private fun makeCell(
        app: AppInfo,
        size: Int,
        label: Boolean,
        topPad: Int,
        onLaunched: (() -> Unit)? = null
    ): IconCell {
        val c = IconCell(this, app, size, label, topPad)
        c.setOnClickListener {
            onLaunched?.invoke()
            AppRepo.launch(this, app, c.getChildAt(0))
        }
        c.setOnLongClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            showAppMenu(it, app)
            true
        }
        return c
    }

    private fun homePage(list: List<AppInfo>, first: Boolean, iconSize: Int, cellH: Int): View {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(0, topInset + dp(10), 0, 0)
        if (first) {
            val lp = LinearLayout.LayoutParams(MATCH, 2 * cellH - dp(12))
            lp.setMargins(dp(14), 0, dp(14), dp(12))
            col.addView(clockWidget(), lp)
        }
        val grid = IconGrid(this, 4, cellH)
        for (a in list) grid.addView(makeCell(a, iconSize, true, dp(4)))
        col.addView(grid, LinearLayout.LayoutParams(MATCH, WRAP))
        return col
    }

    private fun clockWidget(): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.gravity = Gravity.CENTER_VERTICAL
        card.setPadding(dp(20), dp(10), dp(20), dp(10))
        card.background = roundBg(clr("#59000000"), dp(24))

        val time = TextClock(this)
        time.format12Hour = "h:mm"
        time.format24Hour = "HH:mm"
        time.setTextColor(Color.WHITE)
        time.textSize = 56f
        time.typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        card.addView(time, LinearLayout.LayoutParams(WRAP, WRAP))

        val date = TextClock(this)
        date.format12Hour = "EEEE, d MMMM"
        date.format24Hour = "EEEE, d MMMM"
        date.setTextColor(clr("#D9FFFFFF"))
        date.textSize = 16f
        card.addView(date, LinearLayout.LayoutParams(WRAP, WRAP))
        return card
    }

    private fun categoryName(a: AppInfo): String = when (a.category) {
        ApplicationInfo.CATEGORY_SOCIAL -> "Social"
        ApplicationInfo.CATEGORY_GAME -> "Games"
        ApplicationInfo.CATEGORY_AUDIO,
        ApplicationInfo.CATEGORY_VIDEO,
        ApplicationInfo.CATEGORY_IMAGE -> "Entertainment"
        ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Productivity"
        ApplicationInfo.CATEGORY_NEWS -> "Reading & News"
        ApplicationInfo.CATEGORY_MAPS -> "Travel"
        else -> "Utilities"
    }

    private fun libraryPage(all: List<AppInfo>, sw: Int): View {
        val scroll = ScrollView(this)
        scroll.isVerticalScrollBarEnabled = false

        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.setPadding(dp(14), topInset + dp(12), dp(14), bottomInset + dp(30))

        val search = EditText(this)
        search.hint = "App Library"
        search.setHintTextColor(clr("#99FFFFFF"))
        search.setTextColor(Color.WHITE)
        search.textSize = 16f
        search.isSingleLine = true
        search.gravity = Gravity.CENTER_VERTICAL
        search.background = roundBg(clr("#4DFFFFFF"), dp(14))
        search.setPadding(dp(14), 0, dp(14), 0)
        val sLp = LinearLayout.LayoutParams(MATCH, dp(42))
        sLp.bottomMargin = dp(16)
        column.addView(search, sLp)

        val tiles = LinearLayout(this)
        tiles.orientation = LinearLayout.VERTICAL
        column.addView(tiles, LinearLayout.LayoutParams(MATCH, WRAP))

        val resIcon = (sw / 4 * 0.62f).toInt()
        val results = IconGrid(this, 4, resIcon + dp(30))
        results.visibility = View.GONE
        column.addView(results, LinearLayout.LayoutParams(MATCH, WRAP))

        // category tiles
        val gap = dp(14)
        val tileW = (sw - dp(28) - gap) / 2
        val order = listOf(
            "Social", "Entertainment", "Games", "Productivity",
            "Reading & News", "Travel", "Utilities"
        )
        val groups = all.groupBy { categoryName(it) }
        for (pair in order.filter { groups.containsKey(it) }.chunked(2)) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            pair.forEachIndexed { i, name ->
                val lp = LinearLayout.LayoutParams(tileW, WRAP)
                if (i == 0) lp.rightMargin = gap
                row.addView(categoryTile(name, groups[name]!!, tileW), lp)
            }
            val rLp = LinearLayout.LayoutParams(MATCH, WRAP)
            rLp.bottomMargin = dp(16)
            tiles.addView(row, rLp)
        }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString()?.trim() ?: ""
                results.removeAllViews()
                if (q.isEmpty()) {
                    tiles.visibility = View.VISIBLE
                    results.visibility = View.GONE
                } else {
                    tiles.visibility = View.GONE
                    results.visibility = View.VISIBLE
                    for (a in all.filter { it.label.contains(q, ignoreCase = true) }) {
                        results.addView(makeCell(a, resIcon, true, dp(4)))
                    }
                }
            }
        })

        scroll.addView(column, FrameLayout.LayoutParams(MATCH, WRAP))
        return scroll
    }

    private fun categoryTile(title: String, list: List<AppInfo>, tileW: Int): View {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL

        val inner = tileW - dp(20)
        val miniCellW = inner / 2
        val mini = (miniCellW * 0.74f).toInt()
        val card = FrameLayout(this)
        card.background = roundBg(clr("#47FFFFFF"), dp(22))
        card.setPadding(dp(10), dp(6), dp(10), dp(6))
        card.setOnClickListener { showFolder(title, list) }

        val grid = IconGrid(this, 2, mini + dp(12))
        for (a in list.take(4)) grid.addView(makeCell(a, mini, false, dp(6)))
        card.addView(grid, FrameLayout.LayoutParams(MATCH, WRAP))
        wrap.addView(card, LinearLayout.LayoutParams(MATCH, WRAP))

        val t = TextView(this)
        t.text = title
        t.setTextColor(clr("#E6FFFFFF"))
        t.textSize = 12f
        t.gravity = Gravity.CENTER
        t.maxLines = 1
        val tLp = LinearLayout.LayoutParams(MATCH, WRAP)
        tLp.topMargin = dp(6)
        wrap.addView(t, tLp)
        return wrap
    }

    // ------------------------------------------------------------------ long-press menu

    private fun showAppMenu(anchor: View, app: AppInfo) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.background = roundBg(clr("#F2262628"), dp(14))
        var pw: PopupWindow? = null

        fun item(text: String, color: Int, divider: Boolean, action: () -> Unit) {
            val tv = TextView(this)
            tv.text = text
            tv.setTextColor(color)
            tv.textSize = 17f
            tv.setPadding(dp(16), dp(13), dp(16), dp(13))
            tv.setOnClickListener {
                pw?.dismiss()
                action()
            }
            box.addView(tv, LinearLayout.LayoutParams(MATCH, WRAP))
            if (divider) {
                val line = View(this)
                line.setBackgroundColor(clr("#33FFFFFF"))
                box.addView(line, LinearLayout.LayoutParams(MATCH, 1))
            }
        }

        item("App Info", Color.WHITE, true) {
            try {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + app.pkg))
                )
            } catch (e: Exception) {
            }
        }
        item("Remove App", clr("#FF453A"), false) {
            try {
                startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:" + app.pkg)))
            } catch (e: Exception) {
            }
        }

        val w = dp(220)
        val p = PopupWindow(box, w, WRAP, true)
        p.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        p.isOutsideTouchable = true
        p.elevation = dp(12).toFloat()
        pw = p
        p.showAsDropDown(anchor, -(w - anchor.width) / 2, dp(4))
    }
}
