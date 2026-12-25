/*
 * Copyright (C) 2016-2025 Álinson Santos Xavier <git@axavier.org>
 *
 * This file is part of Loop Habit Tracker.
 *
 * Loop Habit Tracker is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by the
 * Free Software Foundation, either version 3 of the License, or (at your
 * option) any later version.
 *
 * Loop Habit Tracker is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for
 * more details.
 *
 * You should have received a copy of the GNU General Public License along
 * with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.isoron.uhabits.widgets

import android.content.Context
import android.content.res.Configuration.UI_MODE_NIGHT_MASK
import android.content.res.Configuration.UI_MODE_NIGHT_YES
import android.graphics.Paint.Align
import android.os.Build
import android.util.SizeF
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import org.isoron.platform.gui.Color
import org.isoron.platform.gui.toInt
import org.isoron.platform.time.DayOfWeek
import org.isoron.platform.time.JavaLocalDateFormatter
import org.isoron.platform.time.LocalDate
import org.isoron.platform.time.getWeekdaySequence
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import org.isoron.uhabits.core.ui.views.DarkTheme
import org.isoron.uhabits.core.ui.views.LightTheme
import org.isoron.uhabits.core.ui.views.Theme
import org.isoron.uhabits.utils.InterfaceUtils.dpToPixels
import org.isoron.uhabits.widgets.ParityCanvas.Companion.CAPTION
import org.isoron.uhabits.widgets.ParityCanvas.Companion.LABEL
import org.isoron.uhabits.widgets.ParityCanvas.Companion.TEXT_MARGIN
import org.isoron.uhabits.widgets.ParityCanvas.Companion.TITLE
import org.isoron.uhabits.widgets.ParityCanvas.Layer
import org.isoron.uhabits.widgets.ParityCanvas.TextStyle
import java.time.Month
import java.time.format.TextStyle.NARROW_STANDALONE
import java.util.Locale

/**
 * Widget about a single habit, in the visual style of the Parity launcher. Like [ParityWidget], it
 * is only the body of a card, but it uses the color of the habit.
 */
abstract class ParityChartWidget(
    context: Context,
    id: Int,
    protected val habit: Habit,
    stacked: Boolean
) : BaseWidget(context, id, stacked) {

    /** What the widget says, for people who can't see it. */
    protected abstract val description: String

    protected abstract fun draw(canvas: ParityCanvas)

    private var layoutCount = 2

    /**
     * Some launchers, such as Parity, subtract the default padding of widgets from the size that
     * they report, but don't add any padding, which would stretch the charts. Where Android lets
     * the launcher choose the layout that fits, also offer one without the padding.
     */
    override val remoteViews: RemoteViews
        get() {
            val sizes = with(dimensions) {
                listOf(portraitWidth to portraitHeight, landscapeWidth to landscapeHeight)
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || sizes.any { (w, h) -> w <= 0 || h <= 0 }) {
                return super.remoteViews
            }
            val padding = dpToPixels(context, 2 * DEFAULT_PADDING).toInt()
            val allSizes = (sizes + sizes.map { (w, h) -> w + padding to h + padding }).distinct()
            layoutCount = allSizes.size
            val density = context.resources.displayMetrics.density
            return RemoteViews(
                allSizes.associate { (w, h) -> SizeF(w / density, h / density) to getRemoteViews(w, h) }
            )
        }

    override fun getRemoteViews(width: Int, height: Int): RemoteViews {
        // Zero if the launcher does not tell
        val fallback = dpToPixels(context, FALLBACK_SIZE).toInt()
        val canvas = ParityCanvas(
            context,
            if (width > 0) width else fallback,
            if (height > 0) height else fallback,
            layoutCount
        )
        draw(canvas)

        val views = RemoteViews(context.packageName, R.layout.parity_chart_widget)
        if (stacked) {
            // A translucent card would show the cards behind it
            views.setImageViewResource(R.id.parityWidgetGround, R.drawable.parity_widget_stack_ground)
        } else {
            views.setInt(R.id.parityWidgetGround, "setImageAlpha", preferedBackgroundAlpha)
        }
        for (layer in Layer.entries) {
            views.setImageViewBitmap(layer.viewId, canvas.getBitmap(layer))
        }
        setColors(views)
        setLayerColor(views, Layer.HABIT) { it.color(habit.color) }
        setLayerColor(views, Layer.ON_HABIT) { getTextColorOn(it.color(habit.color)) }
        views.setContentDescription(R.id.button, description)
        getOnClickPendingIntent(context)?.let { views.setOnClickPendingIntent(R.id.button, it) }
        return views
    }

    /**
     * The layout has the same colors already, but launchers may keep a view when the phone switches
     * between light and dark mode. Without this, an update would then only change the other layers.
     */
    private fun setColors(views: RemoteViews) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val colors = mapOf(
            Layer.BOX.viewId to R.color.parity_widget_box,
            Layer.SOFT_INK.viewId to R.color.parity_widget_soft_ink,
            Layer.INK.viewId to R.color.parity_widget_ink
        )
        for ((viewId, color) in colors) views.setColor(viewId, "setColorFilter", color)
        if (!stacked) {
            views.setColor(R.id.parityWidgetGround, "setColorFilter", R.color.parity_widget_ground)
        }
    }

    private fun setLayerColor(views: RemoteViews, layer: Layer, getColor: (Theme) -> Color) {
        val light = getColor(LightTheme()).toInt()
        val dark = getColor(DarkTheme()).toInt()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            views.setColorInt(layer.viewId, "setColorFilter", light, dark)
        } else {
            val uiMode = context.resources.configuration.uiMode
            val isNight = uiMode and UI_MODE_NIGHT_MASK == UI_MODE_NIGHT_YES
            views.setInt(layer.viewId, "setColorFilter", if (isNight) dark else light)
        }
    }

    private fun getTextColorOn(background: Color): Color =
        listOf(Color.WHITE, Color(0x242424))
            .maxBy { ColorUtils.calculateContrast(it.toInt(), background.toInt()) }

    /** Draws a big number with a caption, and returns where the chart below it starts. */
    protected fun ParityCanvas.drawHero(value: String, caption: String): Float {
        val maxWidth = width - 2 * TEXT_MARGIN
        if (isShort) {
            val style = TextStyle(22f, 900, minSize = 14f)
            drawText(Layer.INK, value, TEXT_MARGIN, 28 * textScale, style, maxWidth = maxWidth)
            val rest = maxWidth - measureText(value, style) - 8
            if (rest >= MIN_CAPTION_WIDTH) {
                drawText(
                    Layer.SOFT_INK,
                    habit.name,
                    width - TEXT_MARGIN,
                    28 * textScale,
                    CAPTION,
                    Align.RIGHT,
                    rest
                )
            }
            return 40 * textScale
        }
        val style = TextStyle(if (isNarrow) 26f else 32f, 900, minSize = 16f)
        drawText(Layer.INK, value, TEXT_MARGIN, 40 * textScale, style, maxWidth = maxWidth)
        drawText(Layer.SOFT_INK, caption, TEXT_MARGIN, 62 * textScale, CAPTION, maxWidth = maxWidth)
        return 78 * textScale
    }

    /** Draws the name of the habit, and returns where the chart below it starts. */
    protected fun ParityCanvas.drawTitle(): Float {
        val style = if (isShort) TextStyle(14f, 900) else TITLE
        val baseline = (if (isShort) 20 else 32) * textScale
        drawText(Layer.INK, habit.name, TEXT_MARGIN, baseline, style, maxWidth = width - 2 * TEXT_MARGIN)
        return (if (isShort) 28 else 48) * textScale
    }

    /** Draws the days of the week to the right of a chart that has a row for each of them. */
    protected fun ParityCanvas.drawWeekdays(firstWeekday: DayOfWeek, top: Float, rowHeight: Float) {
        val formatter = JavaLocalDateFormatter(Locale.getDefault())
        val sunday = LocalDate(2026, 1, 4)
        val step = if (rowHeight < 12 * textScale) 2 else 1
        for ((row, weekday) in getWeekdaySequence(firstWeekday).withIndex()) {
            if (row % step != step - 1) continue
            drawText(
                Layer.SOFT_INK,
                formatter.narrowWeekdayName(sunday.plus(weekday.daysSinceSunday)),
                width - 14,
                top + rowHeight * (row + 0.5f) + 4 * textScale,
                LABEL,
                Align.CENTER
            )
        }
    }

    protected fun narrowMonthName(date: LocalDate): String =
        Month.of(date.month).getDisplayName(NARROW_STANDALONE, Locale.getDefault())

    companion object {
        private const val FALLBACK_SIZE = 180f

        /** On each side, see [android.appwidget.AppWidgetHostView.getDefaultPaddingForWidget] */
        private const val DEFAULT_PADDING = 8f
        private const val MIN_CAPTION_WIDTH = 24
    }
}
