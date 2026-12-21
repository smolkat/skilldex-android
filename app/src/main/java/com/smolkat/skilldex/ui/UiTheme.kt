package com.smolkat.skilldex.ui

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.smolkat.skilldex.core.AccentPalette
import com.smolkat.skilldex.core.ThemeMode

data class Palette(
    val isLight: Boolean,
    val bg: Int,
    val surface: Int,
    val surfaceAlt: Int,
    val border: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val textMuted: Int,
    val accent: Int,
    val accentSoft: Int,
    val onAccent: Int,
    val good: Int,
    val warn: Int,
    val bad: Int,
    val info: Int
)

object UiTheme {

    fun resolve(context: Context, mode: ThemeMode, accent: AccentPalette): Palette {
        val sysDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val useLight = when (mode) {
            ThemeMode.LIGHT -> true
            ThemeMode.DARK, ThemeMode.AMOLED -> false
            ThemeMode.SYSTEM -> !sysDark
        }
        val acc = accent.hex.toInt()
        val accSoft = withAlpha(acc, if (useLight) 34 else 42)
        val onAcc = if (luminance(acc) > 0.55) 0xFF101218.toInt() else Color.WHITE

        return if (useLight) {
            Palette(
                isLight = true,
                bg = 0xFFF3F5F9.toInt(),
                surface = 0xFFFFFFFF.toInt(),
                surfaceAlt = 0xFFEBEEF4.toInt(),
                border = 0xFFD8DEE9.toInt(),
                textPrimary = 0xFF141824.toInt(),
                textSecondary = 0xFF475066.toInt(),
                textMuted = 0xFF737E96.toInt(),
                accent = if (accent == AccentPalette.GOLD) 0xFFC4820A.toInt() else acc,
                accentSoft = accSoft,
                onAccent = if (accent == AccentPalette.GOLD) Color.WHITE else onAcc,
                good = 0xFF0E9462.toInt(),
                warn = 0xFFCA720E.toInt(),
                bad = 0xFFCE3636.toInt(),
                info = 0xFF2563EB.toInt()
            )
        } else {
            val isAmoled = mode == ThemeMode.AMOLED
            Palette(
                isLight = false,
                bg = if (isAmoled) 0xFF000000.toInt() else 0xFF0D1017.toInt(),
                surface = if (isAmoled) 0xFF0C0E13.toInt() else 0xFF151924.toInt(),
                surfaceAlt = if (isAmoled) 0xFF141822.toInt() else 0xFF1E2332.toInt(),
                border = if (isAmoled) 0xFF222736.toInt() else 0xFF293044.toInt(),
                textPrimary = 0xFFF2F4F8.toInt(),
                textSecondary = 0xFFB0B8CC.toInt(),
                textMuted = 0xFF76809A.toInt(),
                accent = acc,
                accentSoft = accSoft,
                onAccent = onAcc,
                good = 0xFF34D399.toInt(),
                warn = 0xFFFB923C.toInt(),
                bad = 0xFFF87171.toInt(),
                info = 0xFF60A5FA.toInt()
            )
        }
    }

    fun skillColor(skill: String): Int = when (skill) {
        "Attack" -> 0xFFDC4C4C.toInt()
        "Strength" -> 0xFF22C55E.toInt()
        "Defence" -> 0xFF60A5FA.toInt()
        "Hitpoints" -> 0xFFEF4444.toInt()
        "Ranged" -> 0xFF84CC16.toInt()
        "Prayer" -> 0xFFE5E7EB.toInt()
        "Magic" -> 0xFF6366F1.toInt()
        "Cooking" -> 0xFFA855F7.toInt()
        "Woodcutting" -> 0xFF16A34A.toInt()
        "Fletching" -> 0xFF14B8A6.toInt()
        "Fishing" -> 0xFF38BDF8.toInt()
        "Firemaking" -> 0xFFF97316.toInt()
        "Crafting" -> 0xFFD97706.toInt()
        "Smithing" -> 0xFF94A3B8.toInt()
        "Mining" -> 0xFF64748B.toInt()
        "Herblore" -> 0xFF10B981.toInt()
        "Agility" -> 0xFF3B82F6.toInt()
        "Thieving" -> 0xFFC084FC.toInt()
        "Slayer" -> 0xFF9CA3AF.toInt()
        "Farming" -> 0xFF4ADE80.toInt()
        "Runecraft" -> 0xFFFBBF24.toInt()
        "Hunter" -> 0xFFA16207.toInt()
        "Construction" -> 0xFFF59E0B.toInt()
        "Sailing" -> 0xFF06B6D4.toInt()
        else -> 0xFF10B981.toInt()
    }

    private fun luminance(color: Int): Double {
        val r = Color.red(color) / 255.0
        val g = Color.green(color) / 255.0
        val b = Color.blue(color) / 255.0
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    fun dp(context: Context, value: Float): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            context.resources.displayMetrics
        ).toInt()

    fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    fun roundedBg(color: Int, radiusPx: Float, strokeColor: Int = 0, strokePx: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(color)
            if (strokePx > 0 && strokeColor != 0) setStroke(strokePx, strokeColor)
        }

    fun rippleBg(
        fillColor: Int,
        rippleColor: Int,
        radiusPx: Float,
        strokeColor: Int = 0,
        strokePx: Int = 0
    ): RippleDrawable {
        val content = roundedBg(fillColor, radiusPx, strokeColor, strokePx)
        val mask = roundedBg(Color.WHITE, radiusPx)
        return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
    }

    fun label(
        context: Context,
        text: String,
        sizeSp: Float = 13.5f,
        color: Int,
        bold: Boolean = false,
        tabular: Boolean = false,
        maxLines: Int = 0
    ): TextView = TextView(context).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        if (tabular) fontFeatureSettings = "tnum"
        if (maxLines > 0) {
            this.maxLines = maxLines
            ellipsize = TextUtils.TruncateAt.END
        }
    }

    fun badge(
        context: Context,
        text: String,
        fg: Int,
        bg: Int,
        sizeSp: Float = 10.5f
    ): TextView = label(context, text, sizeSp, fg, bold = true, tabular = true, maxLines = 1).apply {
        background = roundedBg(bg, dp(context, 6f).toFloat())
        setPadding(dp(context, 7f), dp(context, 2.5f), dp(context, 7f), dp(context, 2.5f))
        gravity = Gravity.CENTER
    }

    fun chip(
        context: Context,
        text: String,
        selected: Boolean,
        palette: Palette,
        sizeSp: Float = 12f,
        padH: Float = 11f,
        padV: Float = 6f,
        onClick: () -> Unit
    ): TextView = label(
        context,
        text,
        sizeSp = sizeSp,
        color = if (selected) palette.onAccent else palette.textSecondary,
        bold = selected,
        maxLines = 1
    ).apply {
        gravity = Gravity.CENTER
        background = rippleBg(
            fillColor = if (selected) palette.accent else palette.surfaceAlt,
            rippleColor = withAlpha(palette.accent, 64),
            radiusPx = dp(context, 16f).toFloat(),
            strokeColor = if (selected) 0 else palette.border,
            strokePx = if (selected) 0 else dp(context, 1f).coerceAtLeast(1)
        )
        setPadding(dp(context, padH), dp(context, padV), dp(context, padH), dp(context, padV))
        attachPressScale(this)
        setOnClickListener { onClick() }
    }

    fun pillButton(
        context: Context,
        text: String,
        palette: Palette,
        primary: Boolean = true,
        sizeSp: Float = 12.5f,
        onClick: () -> Unit
    ): TextView = label(
        context,
        text,
        sizeSp = sizeSp,
        color = if (primary) palette.onAccent else palette.textPrimary,
        bold = true,
        maxLines = 1
    ).apply {
        gravity = Gravity.CENTER
        background = rippleBg(
            fillColor = if (primary) palette.accent else palette.surfaceAlt,
            rippleColor = withAlpha(if (primary) Color.WHITE else palette.accent, 64),
            radiusPx = dp(context, 20f).toFloat(),
            strokeColor = if (primary) 0 else palette.border,
            strokePx = if (primary) 0 else dp(context, 1f).coerceAtLeast(1)
        )
        setPadding(dp(context, 14f), dp(context, 9f), dp(context, 14f), dp(context, 9f))
        attachPressScale(this)
        setOnClickListener { onClick() }
    }

    fun card(context: Context, palette: Palette, padDp: Float = 12f, radiusDp: Float = 14f): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(
                color = palette.surface,
                radiusPx = dp(context, radiusDp).toFloat(),
                strokeColor = palette.border,
                strokePx = dp(context, 1f).coerceAtLeast(1)
            )
            val p = dp(context, padDp)
            setPadding(p, p, p, p)
        }

    fun divider(context: Context, palette: Palette): View = View(context).apply {
        setBackgroundColor(palette.border)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(context, 1f).coerceAtLeast(1)
        )
    }

    fun spacer(context: Context, heightDp: Float): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(context, heightDp))
    }

    fun hSpacer(context: Context, widthDp: Float): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(dp(context, widthDp), 1)
    }

    fun attachPressScale(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(75).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(105).start()
            }
            false
        }
    }
}
