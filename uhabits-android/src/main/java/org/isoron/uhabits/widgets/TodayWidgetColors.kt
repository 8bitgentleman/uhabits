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
import android.os.Build.VERSION.SDK_INT
import android.os.Build.VERSION_CODES
import android.widget.RemoteViews
import org.isoron.platform.gui.Color
import org.isoron.platform.gui.toInt
import org.isoron.uhabits.core.preferences.Preferences
import org.isoron.uhabits.core.ui.ThemeSwitcher.Companion.THEME_DARK
import org.isoron.uhabits.core.ui.ThemeSwitcher.Companion.THEME_LIGHT
import org.isoron.uhabits.core.ui.views.DarkTheme
import org.isoron.uhabits.core.ui.views.LightTheme
import org.isoron.uhabits.core.ui.views.PureBlackTheme
import org.isoron.uhabits.core.ui.views.Theme

/**
 * Applies the colors of the application theme to a [RemoteViews]. If the user chose to follow the
 * system theme, then, where supported, the views are given both the light and the dark colors, so
 * that they change along with the system without having to be updated.
 */
class TodayWidgetColors(context: Context, prefs: Preferences) {
    private val dayTheme: Theme
    private val nightTheme: Theme
    private val isNight: Boolean

    init {
        val lightTheme = LightTheme()
        val darkTheme = if (prefs.isPureBlackEnabled) PureBlackTheme() else DarkTheme()
        dayTheme = if (prefs.theme == THEME_DARK) darkTheme else lightTheme
        nightTheme = if (prefs.theme == THEME_LIGHT) lightTheme else darkTheme
        val uiMode = context.resources.configuration.uiMode
        isNight = SDK_INT >= 29 && (uiMode and UI_MODE_NIGHT_MASK) == UI_MODE_NIGHT_YES
    }

    fun setTextColor(views: RemoteViews, viewId: Int, color: (Theme) -> Color) {
        setColor(views, viewId, "setTextColor", color)
    }

    fun setImageColor(views: RemoteViews, viewId: Int, color: (Theme) -> Color) {
        setColor(views, viewId, "setColorFilter", color)
    }

    private fun setColor(
        views: RemoteViews,
        viewId: Int,
        method: String,
        color: (Theme) -> Color
    ) {
        if (SDK_INT >= VERSION_CODES.S) {
            views.setColorInt(viewId, method, color(dayTheme).toInt(), color(nightTheme).toInt())
        } else {
            views.setInt(viewId, method, color(if (isNight) nightTheme else dayTheme).toInt())
        }
    }
}

/**
 * Color for small text and icons. The medium contrast color from the theme is too faint for them.
 */
val Theme.secondaryTextColor: Color
    get() = highContrastTextColor.blendWith(cardBackgroundColor, 0.35)
