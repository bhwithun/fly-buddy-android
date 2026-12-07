package com.brian.flybuddy.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.brian.flybuddy.domain.ActualTone
import com.brian.flybuddy.domain.TimeSet
import com.brian.flybuddy.domain.WidgetFlight
import com.brian.flybuddy.domain.actualInstant
import com.brian.flybuddy.domain.actualTone
import com.brian.flybuddy.domain.expectedInstant
import com.brian.flybuddy.domain.formatClock

/**
 * Site card from fly-buddy globals.css, drawn to the widget's exact pixel size.
 * Glance only displays the bitmap.
 */
object FlightCardBitmap {
    private const val MAX_BITMAP_BYTES = 350_000

    fun render(flight: WidgetFlight?, widthPx: Int, heightPx: Int, density: Float): Bitmap {
        val width = widthPx.coerceAtLeast(1)
        val height = heightPx.coerceAtLeast(1)
        val fitted = fitBitmap(width, height)
        val bitmap = Bitmap.createBitmap(fitted.width, fitted.height, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        val scale = density.coerceAtLeast(1f) * fitted.factor
        drawBackdrop(canvas, fitted.width.toFloat(), fitted.height.toFloat(), scale)
        if (flight == null) {
            drawCentered(canvas, "No flight is watched yet.", fitted.width.toFloat(), fitted.height.toFloat(), scale, CREAM)
        } else {
            drawFlight(canvas, flight, fitted.width.toFloat(), fitted.height.toFloat(), scale)
        }
        return bitmap
    }

    /** RGB_565 is 2 bytes per pixel. Stay under the app-widget binder limit. */
    private fun fitBitmap(width: Int, height: Int): FittedBitmap {
        val bytes = width.toLong() * height.toLong() * 2L
        if (bytes <= MAX_BITMAP_BYTES) return FittedBitmap(width, height, 1f)
        var factor = kotlin.math.sqrt(MAX_BITMAP_BYTES.toDouble() / bytes.toDouble()).toFloat()
        var drawWidth = (width * factor).toInt().coerceAtLeast(1)
        var drawHeight = (height * factor).toInt().coerceAtLeast(1)
        while (drawWidth.toLong() * drawHeight.toLong() * 2L > MAX_BITMAP_BYTES) {
            val previousWidth = drawWidth
            val previousHeight = drawHeight
            factor *= 0.99f
            drawWidth = (width * factor).toInt().coerceAtLeast(1)
            drawHeight = (height * factor).toInt().coerceAtLeast(1)
            if (drawWidth == previousWidth && drawHeight == previousHeight) {
                if (drawWidth >= drawHeight && drawWidth > 1) drawWidth-- else if (drawHeight > 1) drawHeight-- else break
            }
        }
        return FittedBitmap(drawWidth, drawHeight, factor)
    }

    private data class FittedBitmap(val width: Int, val height: Int, val factor: Float)

    private fun drawBackdrop(canvas: Canvas, width: Float, height: Float, scale: Float) {
        canvas.drawColor(INK)
        val amber = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width * 0.5f,
                height * -0.12f,
                width * 1.15f,
                intArrayOf(argb(0.16f, 240, 180, 41), 0),
                floatArrayOf(0f, 0.60f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width, height, amber)
        val cool = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width * 1.10f,
                height * 1.10f,
                width * 0.95f,
                intArrayOf(argb(0.12f, 120, 150, 210), 0),
                floatArrayOf(0f, 0.55f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, width, height, cool)
        val hairline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = scale.coerceAtLeast(1f)
            color = argb(0.10f, 244, 240, 230)
        }
        val inset = hairline.strokeWidth
        val radius = 28f * scale
        canvas.drawRoundRect(
            RectF(inset, inset, width - inset, height - inset),
            radius,
            radius,
            hairline,
        )
    }

    private fun drawFlight(canvas: Canvas, flight: WidgetFlight, width: Float, height: Float, scale: Float) {
        val padX = 16f * scale
        val padY = 12f * scale
        val identPaint = sans(16f * scale, CREAM, bold = true, tracking = 0.06f)
        val route = routeLabel(flight.originCode, flight.destinationCode)
        val routePaint = sans(12f * scale, MUTED, tracking = 0.04f)
        val routeWidth = if (route == null) 0f else routePaint.measureText(route)
        val identMax = (width - padX * 2f - routeWidth - if (route == null) 0f else 8f * scale).coerceAtLeast(24f * scale)
        val ident = ellipsize(flight.ident, identPaint, identMax)
        var y = padY
        canvas.drawText(ident, padX, identPaint.baseline(y), identPaint)
        if (route != null) {
            val routeTop = y + (identPaint.lineHeight() - routePaint.lineHeight()) / 2f
            canvas.drawText(route, width - padX - routeWidth, routePaint.baseline(routeTop), routePaint)
        }
        y += identPaint.lineHeight() + 8f * scale

        val pillHeight = 36f * scale
        val pillTop = height - padY - pillHeight
        val blockHeight = (pillTop - y - 8f * scale).coerceAtLeast(36f * scale)
        val columnWidth = (width - padX * 2f) / 2f
        drawColumn(canvas, "DEP", flight.departure, flight.originZone, padX, y, columnWidth, blockHeight, scale)
        drawColumn(canvas, "ARR", flight.arrival, flight.destinationZone, padX + columnWidth, y, columnWidth, blockHeight, scale)
        drawPlace(canvas, flight, padX, pillTop, width - padX * 2f, pillHeight, scale)
    }

    private fun drawColumn(
        canvas: Canvas,
        label: String,
        times: TimeSet,
        zone: String?,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        scale: Float,
    ) {
        val labelPaint = sans(11f * scale, MUTED, tracking = 0.16f)
        val actualLabel = sans(11f * scale, MUTED)
        val gaps = 4f * scale
        val clockBudget = height - labelPaint.lineHeight() - actualLabel.lineHeight() - gaps * 2f
        val clockPaint = serif((clockBudget * 0.82f).coerceIn(14f * scale, 28f * scale), AMBER_2)
        var y = top
        canvas.drawText(label, left, labelPaint.baseline(y), labelPaint)
        y += labelPaint.lineHeight() + gaps
        val expected = expectedInstant(times)
        val clock = clockOrDash(expected, zone)
        canvas.drawText(ellipsize(clock, clockPaint, width - 4f * scale), left, clockPaint.baseline(y), clockPaint)
        y += clockPaint.lineHeight() + gaps
        val actualUnix = actualInstant(times)
        val tone = actualTone(expected, actualUnix)
        val actualPaint = sans(13f * scale, toneColor(tone))
        val actualText = if (tone == ActualTone.Missing) "—" else clockOrDash(actualUnix, zone)
        val word = "actual"
        canvas.drawText(word, left, actualLabel.baseline(y), actualLabel)
        val actualLeft = left + actualLabel.measureText(word) + 6f * scale
        canvas.drawText(
            ellipsize(actualText, actualPaint, (left + width - actualLeft).coerceAtLeast(8f * scale)),
            actualLeft,
            actualPaint.baseline(y + (actualLabel.lineHeight() - actualPaint.lineHeight()) / 2f),
            actualPaint,
        )
    }

    private fun drawPlace(
        canvas: Canvas,
        flight: WidgetFlight,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        scale: Float,
    ) {
        val terminal = posted(flight.terminalName) ?: posted(flight.terminal)
        val gate = posted(flight.gate)
        val leftText = terminal ?: gate
        val rightText = if (terminal != null && gate != null) gate else null
        if (leftText == null) {
            val paint = sans(17f * scale, MUTED)
            canvas.drawText(
                ellipsize("Gate not posted", paint, width),
                left,
                paint.baseline(top + (height - paint.lineHeight()) / 2f),
                paint,
            )
            return
        }
        val rect = RectF(left, top, left + width, top + height)
        canvas.drawRoundRect(rect, height / 2f, height / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CARD_2 })
        val paint = sans(17f * scale, CREAM)
        val inset = 12f * scale
        val baseline = paint.baseline(top + (height - paint.lineHeight()) / 2f)
        if (rightText == null) {
            canvas.drawText(ellipsize(leftText, paint, width - inset * 2f), left + inset, baseline, paint)
            return
        }
        val half = ((width - inset * 2f - 8f * scale) / 2f).coerceAtLeast(0f)
        canvas.drawText(ellipsize(leftText, paint, half), left + inset, baseline, paint)
        val shown = ellipsize(rightText, paint, half)
        canvas.drawText(shown, left + width - inset - paint.measureText(shown), baseline, paint)
    }

    private fun posted(value: String?): String? = value?.trim()?.takeIf { it.isNotEmpty() }

    private fun drawCentered(canvas: Canvas, text: String, width: Float, height: Float, scale: Float, color: Int) {
        val paint = sans(15f * scale, color)
        val shown = ellipsize(text, paint, width - 32f * scale)
        val x = (width - paint.measureText(shown)) / 2f
        val y = (height - paint.lineHeight()) / 2f
        canvas.drawText(shown, x, paint.baseline(y), paint)
    }

    private fun routeLabel(origin: String, destination: String): String? {
        val from = origin.trim()
        val to = destination.trim()
        if (from.isEmpty() || to.isEmpty()) return null
        return "$from  →  $to"
    }

    private fun clockOrDash(unixSeconds: Long?, zone: String?): String =
        if (unixSeconds == null) "—" else formatClock(unixSeconds, zone)

    private fun toneColor(tone: ActualTone): Int = when (tone) {
        ActualTone.Late -> LATE
        ActualTone.Early -> EARLY
        ActualTone.Missing -> MUTED
        ActualTone.OnTime -> CREAM
    }

    private fun sans(sizePx: Float, color: Int, bold: Boolean = false, tracking: Float = 0f): Paint =
        face(sizePx, color, Typeface.SANS_SERIF, bold, tracking)

    private fun serif(sizePx: Float, color: Int): Paint =
        face(sizePx, color, Typeface.SERIF, bold = false, tracking = 0f)

    private fun face(sizePx: Float, color: Int, family: Typeface, bold: Boolean, tracking: Float): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = sizePx
            typeface = Typeface.create(family, if (bold) Typeface.BOLD else Typeface.NORMAL)
            letterSpacing = tracking
        }

    private fun Paint.lineHeight(): Float = fontMetrics.descent - fontMetrics.ascent

    private fun Paint.baseline(top: Float): Float = top - fontMetrics.ascent

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (maxWidth <= 0f) return ""
        if (paint.measureText(text) <= maxWidth) return text
        val mark = "…"
        var end = text.length
        while (end > 0 && paint.measureText(text.substring(0, end) + mark) > maxWidth) end--
        return if (end == 0) mark else text.substring(0, end) + mark
    }

    private fun argb(alpha: Float, red: Int, green: Int, blue: Int): Int =
        android.graphics.Color.argb((alpha * 255f).toInt().coerceIn(0, 255), red, green, blue)

    private const val INK = 0xFF090D16.toInt()
    private const val CARD_2 = 0xFF1C2436.toInt()
    private const val CREAM = 0xFFF4F0E6.toInt()
    private const val MUTED = 0xFFA7B0C0.toInt()
    private const val AMBER_2 = 0xFFFFD78A.toInt()
    private const val LATE = 0xFFF0A06A.toInt()
    private const val EARLY = 0xFF8FD0B0.toInt()
}
