package com.iosstyle.launcher

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/** One app icon with an optional label, with the iOS "press shrink" feel. */
@SuppressLint("ClickableViewAccessibility")
class IconCell(
    ctx: Context,
    val app: AppInfo,
    iconSize: Int,
    label: Boolean,
    topPad: Int = 0
) : LinearLayout(ctx) {
    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(0, topPad, 0, 0)

        val iv = ImageView(ctx)
        iv.setImageBitmap(IconFactory.get(ctx, app, iconSize))
        addView(iv, LayoutParams(iconSize, iconSize))

        if (label) {
            val tv = TextView(ctx)
            tv.text = app.label
            tv.setTextColor(Color.WHITE)
            tv.textSize = 11f
            tv.maxLines = 1
            tv.ellipsize = TextUtils.TruncateAt.END
            tv.gravity = Gravity.CENTER
            tv.setShadowLayer(6f, 0f, 1f, clr("#99000000"))
            val lp = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            lp.topMargin = ctx.dp(5)
            lp.leftMargin = ctx.dp(3)
            lp.rightMargin = ctx.dp(3)
            addView(tv, lp)
        }

        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN ->
                    v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
            }
            false
        }
    }
}

/** Simple fixed-cell grid: [cols] columns, every cell [cellH] tall. */
class IconGrid(ctx: Context, private val cols: Int, private val cellH: Int) : ViewGroup(ctx) {

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val width = MeasureSpec.getSize(wSpec)
        val cellW = width / cols
        val rows = (childCount + cols - 1) / cols
        for (i in 0 until childCount) {
            getChildAt(i).measure(
                MeasureSpec.makeMeasureSpec(cellW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(cellH, MeasureSpec.EXACTLY)
            )
        }
        setMeasuredDimension(width, rows * cellH)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val cellW = (r - l) / cols
        for (i in 0 until childCount) {
            val col = i % cols
            val row = i / cols
            getChildAt(i).layout(col * cellW, row * cellH, (col + 1) * cellW, (row + 1) * cellH)
        }
    }
}

/** iOS Control Center style vertical slider. */
@SuppressLint("ViewConstructor")
class VSlider(
    ctx: Context,
    iconRes: Int,
    initial: Float,
    private val onChange: (Float) -> Unit
) : View(ctx) {

    private var value = initial.coerceIn(0f, 1f)
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = clr("#59FFFFFF") }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val icon = ctx.getDrawable(iconRes)!!.mutate()
    private val path = Path()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = context.dp(26).toFloat()
        path.reset()
        path.addRoundRect(0f, 0f, w, h, r, r, Path.Direction.CW)
        c.drawPath(path, track)
        c.save()
        c.clipPath(path)
        c.drawRect(0f, h * (1f - value), w, h, fill)
        c.restore()

        val s = (w * 0.42f).toInt()
        val cx = (w / 2f).toInt()
        val bottom = (h - w * 0.22f).toInt()
        icon.setBounds(cx - s / 2, bottom - s, cx + s / 2, bottom)
        val covered = (bottom - s / 2) > h * (1f - value)
        icon.setTint(if (covered) clr("#3A3A3C") else Color.WHITE)
        icon.draw(c)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent.requestDisallowInterceptTouchEvent(true)
                value = (1f - e.y / height).coerceIn(0f, 1f)
                onChange(value)
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                parent.requestDisallowInterceptTouchEvent(false)
        }
        return true
    }
}

/** Every page is a pre-built view; each position has its own view type. */
class PageAdapter(private val pages: List<View>) : RecyclerView.Adapter<PageAdapter.VH>() {
    class VH(v: View) : RecyclerView.ViewHolder(v)

    override fun getItemCount() = pages.size
    override fun getItemViewType(position: Int) = position
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val v = pages[viewType]
        v.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        return VH(v)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {}
}
