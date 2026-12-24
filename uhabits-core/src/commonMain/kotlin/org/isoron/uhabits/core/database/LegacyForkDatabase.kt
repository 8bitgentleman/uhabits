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
package org.isoron.uhabits.core.database

import org.isoron.platform.io.Database
import org.isoron.platform.io.getVersion
import org.isoron.platform.io.query
import org.isoron.platform.io.setVersion

/**
 * Handles main databases written by the first builds of this fork.
 *
 * Those builds used migration 26 to create the sync outbox. Upstream later
 * published a different migration 26, which adds the category column to Habits.
 * A database created by the old builds therefore claims to be at version 26, but
 * is really an upstream version 25 database with one extra table.
 *
 * The outbox now lives in a database of its own (see [SyncQueueRepository]), and
 * the version of the main database is controlled exclusively by upstream. Do not
 * add fork-specific migrations to assets/main/migrations.
 */
object LegacyForkDatabase {
    private const val LEGACY_VERSION = 26
    private const val UPSTREAM_VERSION = 25

    /**
     * If the given database was written by an old build of the fork, relabels it as
     * version 25, so that the regular migrations bring it up to date. Must be called
     * before migrating. Does nothing for any other database.
     */
    fun rewindIfNeeded(db: Database): Boolean {
        if (db.getVersion() != LEGACY_VERSION) return false
        if (hasCategoryColumn(db)) return false
        db.setVersion(UPSTREAM_VERSION)
        return true
    }

    private fun hasCategoryColumn(db: Database): Boolean {
        var found = false
        db.query("PRAGMA table_info(Habits)") { stmt ->
            if (stmt.getText(1).equals("category", ignoreCase = true)) found = true
        }
        return found
    }
}
