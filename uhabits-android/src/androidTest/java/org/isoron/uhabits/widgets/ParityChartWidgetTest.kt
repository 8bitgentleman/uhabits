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

import android.appwidget.AppWidgetHostView
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import androidx.test.filters.SdkSuppress
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.MatcherAssert.assertThat
import org.isoron.platform.time.DayOfWeek
import org.isoron.uhabits.BaseViewTest
import org.isoron.uhabits.R
import org.isoron.uhabits.core.models.Habit
import org.junit.Test
import org.junit.runner.RunWith

/** Tests what is common to all widgets that show a single habit. */
@RunWith(AndroidJUnit4::class)
@MediumTest
class ParityChartWidgetTest : BaseViewTest() {

    private fun createWidgets(isStacked: Boolean = false): List<BaseWidget> {
        val yesNoHabit = fixtures.createVeryLongHabit()
        val numericalHabit = fixtures.createLongNumericalHabit()
        return createWidgets(yesNoHabit, isStacked) +
            createWidgets(numericalHabit, isStacked) +
            TargetWidget(targetContext, 0, numericalHabit, isStacked)
    }

    private fun createWidgets(habit: Habit, isStacked: Boolean): List<BaseWidget> = listOf(
        CheckmarkWidget(targetContext, 0, habit, isStacked),
        HistoryWidget(targetContext, 0, habit, isStacked),
        ScoreWidget(targetContext, 0, habit, isStacked),
        StreakWidget(targetContext, 0, habit, isStacked),
        FrequencyWidget(targetContext, 0, habit, DayOfWeek.SUNDAY, isStacked)
    )

    private fun getGround(view: FrameLayout): ImageView = view.findViewById(R.id.parityWidgetGround)

    private fun getLayers(view: FrameLayout): List<ImageView> =
        ParityCanvas.Layer.entries.map { view.findViewById(it.viewId) }

    @Test
    fun testOpacityFadesOnlyTheGround() {
        prefs.widgetOpacity = 51
        for (widget in createWidgets()) {
            val view = convertToView(widget, 400, 400)
            assertThat(getGround(view).imageAlpha, equalTo(51))
            for (layer in getLayers(view)) assertThat(layer.imageAlpha, equalTo(255))
        }
    }

    @Test
    fun testStackedCardsStayOpaque() {
        // Otherwise, the cards behind the first one would show through
        prefs.widgetOpacity = 51
        for (widget in createWidgets(isStacked = true)) {
            val view = convertToView(widget, 400, 400)
            assertThat(getGround(view).imageAlpha, equalTo(255))
        }
    }

    @Test
    fun testDrawsAtAnySize() {
        val sizes = listOf(0 to 0, 40 to 40, 80 to 80, 80 to 200, 200 to 100, 100 to 800, 800 to 80)
        for (widget in createWidgets()) {
            for ((width, height) in sizes) convertToView(widget, width, height)
        }
    }

    @Test
    fun testDrawsHabitWithoutEntries() {
        val habit = fixtures.createEmptyHabit()
        for (widget in createWidgets(habit, isStacked = false)) convertToView(widget, 400, 400)
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.S)
    fun testIsNotStretchedByLaunchersThatReportLessSpace() {
        val padding = 2 * dpToPixels(8).toInt()
        for (widget in createWidgets()) {
            widget.setDimensions(WidgetDimensions(300, 400, 500, 200))
            for ((width, height) in listOf(300 to 400, 500 to 200)) {
                for (extra in listOf(0, padding)) {
                    val bitmap = getBitmaps(showInLauncher(widget, width + extra, height + extra)).first()
                    assertThat(bitmap.width, equalTo(width + extra))
                    assertThat(bitmap.height, equalTo(height + extra))
                }
            }
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = Build.VERSION_CODES.S)
    fun testBitmapsFitInMemoryLimit() {
        val metrics = targetContext.resources.displayMetrics
        val limit = 1.5 * 4 * metrics.widthPixels * metrics.heightPixels
        val padding = 2 * dpToPixels(8).toInt()
        val (long, short) = metrics.heightPixels to metrics.widthPixels
        for (widget in createWidgets()) {
            widget.setDimensions(WidgetDimensions(short, long, long, short))
            val size = listOf(short to long, long to short)
                .flatMap { (w, h) -> listOf(w to h, w + padding to h + padding) }
                .flatMap { (w, h) -> getBitmaps(showInLauncher(widget, w, h)) }
                .sumOf { it.allocationByteCount }
            assertThat(size <= limit, equalTo(true))
        }
    }

    private fun getBitmaps(view: View): List<Bitmap> =
        ParityCanvas.Layer.entries
            .map { view.findViewById<ImageView>(it.viewId) }
            .mapNotNull { (it.drawable as? BitmapDrawable)?.bitmap }

    private fun showInLauncher(widget: BaseWidget, width: Int, height: Int): View {
        val hostView = AppWidgetHostView(targetContext)
        hostView.layout(0, 0, width, height)
        hostView.updateAppWidget(widget.remoteViews)
        return hostView
    }
}
