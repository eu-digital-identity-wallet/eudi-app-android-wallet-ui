/*
 * Copyright (c) 2026 European Commission
 *
 * Licensed under the EUPL, Version 1.2 or - as soon they will be approved by the European
 * Commission - subsequent versions of the EUPL (the "Licence"); You may not use this work
 * except in compliance with the Licence.
 *
 * You may obtain a copy of the Licence at:
 * https://joinup.ec.europa.eu/software/page/eupl
 *
 * Unless required by applicable law or agreed to in writing, software distributed under
 * the Licence is distributed on an "AS IS" basis, WITHOUT WARRANTIES OR CONDITIONS OF
 * ANY KIND, either express or implied. See the Licence for the specific language
 * governing permissions and limitations under the Licence.
 */

package eu.europa.ec.storagelogic.extension

import androidx.room.Room
import eu.europa.ec.storagelogic.service.DatabaseService
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

private const val SYNCHRONOUS_EXTRA = 3

@RunWith(RobolectricTestRunner::class)
class TestDatabaseBuilderExtensions {

    private val database = Room.databaseBuilder(
        RuntimeEnvironment.getApplication(),
        DatabaseService::class.java,
        DatabaseService.DATABASE_NAME,
    ).allowMainThreadQueries().withDurableWrites().build()

    @After
    fun after() {
        database.close()
    }

    /**
     * 1. The database is opened from a file, with durable writes.
     *
     * Expected result:
     * It has no write-ahead log, and SQLite waits for the disk after each write.
     */
    @Test
    fun `Given durable writes, When the database is opened, Then each write waits for the disk`() {
        // When
        val openDatabase = database.openHelper.writableDatabase
        val synchronous = openDatabase.query("PRAGMA synchronous").use { cursor ->
            cursor.moveToFirst()
            cursor.getInt(0)
        }

        // Then
        assertFalse(openDatabase.isWriteAheadLoggingEnabled)
        assertEquals(SYNCHRONOUS_EXTRA, synchronous)
    }
}
