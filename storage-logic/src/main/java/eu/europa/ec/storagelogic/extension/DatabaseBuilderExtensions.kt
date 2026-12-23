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

import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import eu.europa.ec.storagelogic.service.DatabaseService

/**
 * Has every write on disk before it returns. With a write-ahead log, SQLCipher leaves the latest
 * writes in the memory of the system for a while, and a sudden loss of power would take the latest
 * entries of the history with it. Without the log, the database has a single connection, so the
 * setting of [DurableWritesCallback] applies to every write.
 */
internal fun RoomDatabase.Builder<DatabaseService>.withDurableWrites():
        RoomDatabase.Builder<DatabaseService> =
    setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
        .addCallback(DurableWritesCallback)

/**
 * Has SQLite wait for the disk after each write, and after the removal of the journal that ends it.
 */
private object DurableWritesCallback : RoomDatabase.Callback() {

    override fun onOpen(db: SupportSQLiteDatabase) {
        db.execSQL("PRAGMA synchronous = EXTRA")
    }
}
