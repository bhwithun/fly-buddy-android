package com.brian.flybuddy.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import androidx.glance.unit.ColorProvider
import androidx.compose.runtime.Composable
import com.brian.flybuddy.MainActivity
import com.brian.flybuddy.data.AppStorage
import com.brian.flybuddy.domain.WidgetFlight
import com.brian.flybuddy.domain.arrivalPlaceLine
import com.brian.flybuddy.domain.websiteFlightUrl
import com.brian.flybuddy.domain.widgetTimeLine

class FlightWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val storage = AppStorage(context.applicationContext)
        val flight = storage.readWidgetFlight()
        val paired = storage.readAppliedUpdatedAt().isNotBlank()
        val openApp = if (paired) {
            val trip = storage.readTrip()
            val url = websiteFlightUrl(trip.ident, trip.mode, trip.legId)
            actionStartActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                },
            )
        } else {
            actionStartActivity(
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
            )
        }
        provideContent {
            FlightWidgetContent(context = context, flight = flight, openApp = openApp)
        }
    }
}

@Composable
private fun FlightWidgetContent(
    context: Context,
    flight: WidgetFlight?,
    openApp: androidx.glance.action.Action,
) {
    val size = LocalSize.current
    val density = context.resources.displayMetrics.density
    val widthPx = (size.width.value * density).toInt().coerceAtLeast(1)
    val heightPx = (size.height.value * density).toInt().coerceAtLeast(1)
    val bitmap = FlightCardBitmap.render(flight, widthPx, heightPx, density)
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(28.dp)
            .background(ColorProvider(Color(0xFF090D16)))
            .clickable(openApp),
    ) {
        Image(
            provider = ImageProvider(bitmap),
            contentDescription = description(flight),
            contentScale = ContentScale.FillBounds,
            modifier = GlanceModifier.fillMaxSize(),
        )
    }
}

private fun description(flight: WidgetFlight?): String {
    if (flight == null) return "No flight is watched yet."
    val route = listOf(flight.originCode, flight.destinationCode).filter { it.isNotBlank() }
    return buildString {
        append(flight.ident)
        if (route.size == 2) append(" ${route[0]} to ${route[1]}")
        append(". ")
        append(widgetTimeLine("Dep", flight.departure, flight.originZone))
        append(". ")
        append(widgetTimeLine("Arr", flight.arrival, flight.destinationZone))
        append(". ")
        append(arrivalPlaceLine(flight.terminalName, flight.terminal, flight.gate))
    }
}

class FlightWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FlightWidget()
}
