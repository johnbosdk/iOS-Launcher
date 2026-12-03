package com.iosstyle.launcher

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.View

data class AppInfo(val label: String, val pkg: String, val activity: String, val category: Int)

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun clr(s: String): Int = Color.parseColor(s)

fun roundBg(color: Int, radius: Int): GradientDrawable = GradientDrawable().apply {
    setColor(color)
    cornerRadius = radius.toFloat()
}

fun ovalBg(color: Int): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.OVAL
    setColor(color)
}

object AppRepo {
    fun load(ctx: Context): List<AppInfo> {
        val pm = ctx.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(main, 0)
            .filter { it.activityInfo.packageName != ctx.packageName }
            .map { ri ->
                AppInfo(
                    ri.loadLabel(pm).toString(),
                    ri.activityInfo.packageName,
                    ri.activityInfo.name,
                    ri.activityInfo.applicationInfo.category
                )
            }
            .sortedBy { it.label.lowercase() }
    }

    fun launch(ctx: Context, app: AppInfo, anchor: View? = null) {
        val i = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(app.pkg, app.activity))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            if (anchor != null && anchor.width > 0) {
                val o = ActivityOptions.makeScaleUpAnimation(anchor, 0, 0, anchor.width, anchor.height)
                ctx.startActivity(i, o.toBundle())
            } else {
                ctx.startActivity(i)
            }
        } catch (e: Exception) {
        }
    }

    /** Package name of the default handler of an intent, or null. */
    fun defaultPackage(ctx: Context, intent: Intent): String? {
        return try {
            ctx.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
                .firstOrNull()?.activityInfo?.packageName
        } catch (e: Exception) {
            null
        }
    }
}

object IconFactory {
    private val cache = HashMap<String, Bitmap>()

    fun clear() = cache.clear()

    fun get(ctx: Context, app: AppInfo, size: Int): Bitmap {
        val key = app.pkg + "/" + app.activity + "/" + size
        return cache.getOrPut(key) { render(ctx, app, size) }
    }

    private fun render(ctx: Context, app: AppInfo, size: Int): Bitmap {
        val pm = ctx.packageManager
        val d: Drawable = try {
            pm.getActivityIcon(ComponentName(app.pkg, app.activity))
        } catch (e: Exception) {
            pm.defaultActivityIcon
        }
        // 1) draw the app icon into a square bitmap on a white base
        val inner = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val ic = Canvas(inner)
        ic.drawColor(Color.WHITE)
        d.setBounds(0, 0, size, size)
        d.draw(ic)
        // 2) re-draw it through an anti-aliased iOS-style rounded rectangle
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val oc = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = BitmapShader(inner, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        val r = size * 0.2237f
        oc.drawRoundRect(RectF(0f, 0f, size.toFloat(), size.toFloat()), r, r, paint)
        return out
    }
}
