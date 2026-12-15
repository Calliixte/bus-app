package fr.mesarrets.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Badges de ligne dessinés en Bitmap pour RemoteViews.
 *
 * - Prochain départ (en-tête transparent) : « B · Arrondi » — carré 40 dp,
 *   rayon 12 dp, couleur officielle pleine, sans bordure.
 * - Hero des autres formats (prochain départ) : « B · Arrondi » compact —
 *   rayon 6 dp, sans bordure.
 * - Départs suivants (secondary + lignes) : « F · Capsule One UI » — pilule
 *   de 20 dp, filet blanc discret et reflet supérieur.
 * - Sélecteur d'arrêts : même capsule F, compactée (20 dp, padding 4 dp) pour
 *   tenir à 4 badges par rangée dans les tuiles de 158 dp.
 */
object BadgeRenderer {
    enum class Style {
        HEADER_ROUNDED,
        HERO_ROUNDED,
        PILL,
        SELECTOR_PILL
    }

    private data class Spec(
        val fixedWidthDp: Int? = null,
        val heightDp: Int = 20,
        val minWidthDp: Int = 28,
        val radiusDp: Float = 10f,
        val textSizeSp: Float = 10f,
        val paddingHorizontalDp: Float = 8f,
        val borderDp: Float = 0f,
        val borderAlpha: Float = 0f,
        val highlight: Boolean = false,
        val maxTextWidthDp: Float? = null
    )

    private val cache = ConcurrentHashMap<String, Bitmap>()

    private fun specFor(style: Style): Spec = when (style) {
        Style.HEADER_ROUNDED -> Spec(
            fixedWidthDp = 40,
            heightDp = 40,
            minWidthDp = 40,
            radiusDp = 12f,
            textSizeSp = 11.5f,
            paddingHorizontalDp = 4f,
            maxTextWidthDp = 32f
        )
        Style.HERO_ROUNDED -> Spec(
            heightDp = 18,
            minWidthDp = 26,
            radiusDp = 6f,
            textSizeSp = 10f,
            paddingHorizontalDp = 5f
        )
        Style.PILL -> Spec(
            heightDp = 20,
            minWidthDp = 28,
            radiusDp = 10f,
            textSizeSp = 10f,
            paddingHorizontalDp = 8f,
            borderDp = 1f,
            borderAlpha = 0.32f,
            highlight = true
        )
        Style.SELECTOR_PILL -> Spec(
            heightDp = 20,
            minWidthDp = 24,
            radiusDp = 10f,
            textSizeSp = 9f,
            paddingHorizontalDp = 4f,
            borderDp = 1f,
            borderAlpha = 0.32f,
            highlight = true
        )
    }

    private fun safeColor(hex: String?, fallback: String): Int = try {
        if (!hex.isNullOrEmpty() && hex.startsWith("#")) Color.parseColor(hex)
        else Color.parseColor(fallback)
    } catch (_: Exception) {
        Color.parseColor(fallback)
    }

    private fun render(
        context: Context,
        label: String,
        color: String,
        textColor: String,
        style: Style
    ): Bitmap {
        val spec = specFor(style)
        val dm = context.resources.displayMetrics
        val density = dm.density
        val scaledDensity = dm.scaledDensity
        val key = "${style.name}|$label|$color|$textColor|${dm.densityDpi}|$scaledDensity"
        cache[key]?.let { return it }

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            textSize = spec.textSizeSp * scaledDensity
            textAlign = Paint.Align.CENTER
            this.color = safeColor(textColor, "#FFFFFF")
        }
        val maxTextWidthPx = spec.maxTextWidthDp?.let { it * density }
        var measured = textPaint.measureText(label)
        if (maxTextWidthPx != null && measured > maxTextWidthPx && measured > 0f) {
            textPaint.textSize *= maxTextWidthPx / measured
            measured = textPaint.measureText(label)
        }

        val heightPx = max(1, ceil(spec.heightDp * density).toInt())
        val widthPx = spec.fixedWidthDp?.let { ceil(it * density).toInt() } ?: max(
            ceil(spec.minWidthDp * density).toInt(),
            ceil(measured + 2f * spec.paddingHorizontalDp * density).toInt()
        )
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val rect = RectF(0f, 0f, widthPx.toFloat(), heightPx.toFloat())
        val radius = spec.radiusDp * density

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
            this.color = safeColor(color, "#667785")
        }
        canvas.drawRoundRect(rect, radius, radius, fillPaint)

        if (spec.highlight) {
            val clip = Path().apply {
                addRoundRect(rect, radius, radius, Path.Direction.CW)
            }
            canvas.save()
            canvas.clipPath(clip)
            val gradient = LinearGradient(
                0f, 0f, 0f, heightPx * 0.58f,
                Color.argb(52, 255, 255, 255),
                Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
            val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = gradient }
            canvas.drawRect(rect, highlightPaint)
            canvas.restore()
        }

        if (spec.borderDp > 0f) {
            val strokeWidth = spec.borderDp * density
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                this.strokeWidth = strokeWidth
                this.color = Color.argb(
                    (spec.borderAlpha * 255f).roundToInt().coerceIn(0, 255),
                    255, 255, 255
                )
            }
            val inset = strokeWidth / 2f
            val strokeRect = RectF(inset, inset, widthPx - inset, heightPx - inset)
            val strokeRadius = max(0f, radius - inset)
            canvas.drawRoundRect(strokeRect, strokeRadius, strokeRadius, strokePaint)
        }

        val fm = textPaint.fontMetrics
        val baseline = heightPx / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText(label, widthPx / 2f, baseline, textPaint)

        bitmap.setDensity(dm.densityDpi)
        if (cache.size > 240) cache.clear()
        cache[key] = bitmap
        return bitmap
    }

    fun headerBitmap(context: Context, label: String, color: String, textColor: String): Bitmap =
        render(context, label, color, textColor, Style.HEADER_ROUNDED)

    fun heroBitmap(context: Context, label: String, color: String, textColor: String): Bitmap =
        render(context, label, color, textColor, Style.HERO_ROUNDED)

    fun pillBitmap(context: Context, label: String, color: String, textColor: String): Bitmap =
        render(context, label, color, textColor, Style.PILL)

    fun selectorPillBitmap(context: Context, label: String, color: String, textColor: String): Bitmap =
        render(context, label, color, textColor, Style.SELECTOR_PILL)
}
