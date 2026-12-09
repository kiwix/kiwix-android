/*
 * Kiwix Android
 * Copyright (c) 2026 Kiwix <android.kiwix.org>
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 *
 */

package org.kiwix.kiwixmobile.core.data

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import org.kiwix.kiwixmobile.core.utils.files.Log

internal object DowngradeOpenHelperFactory : SupportSQLiteOpenHelper.Factory {
  private const val TAG = "RoomDowngrade"

  override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper {
    val room = configuration.callback
    val callback = object : SupportSQLiteOpenHelper.Callback(room.version) {
      override fun onConfigure(db: SupportSQLiteDatabase) = room.onConfigure(db)
      override fun onCreate(db: SupportSQLiteDatabase) = room.onCreate(db)
      override fun onOpen(db: SupportSQLiteDatabase) = room.onOpen(db)
      override fun onCorruption(db: SupportSQLiteDatabase) = room.onCorruption(db)
      override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) =
        room.onUpgrade(db, oldVersion, newVersion)

      override fun onDowngrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
        Log.w(
          TAG,
          "Downgrade detected from version $oldVersion to $newVersion. Backing up user data."
        )
        // SQLiteOpenHelper runs this callback and the version change in one transaction.
        val snapshot = RoomDowngradeBackupHelper.createSnapshot(db)
        room.onDowngrade(db, oldVersion, newVersion)
        RoomDowngradeBackupHelper.restoreSnapshot(db, snapshot)
      }
    }
    val config = SupportSQLiteOpenHelper.Configuration.builder(configuration.context)
      .name(configuration.name)
      .callback(callback)
      .noBackupDirectory(configuration.useNoBackupDirectory)
      .allowDataLossOnRecovery(configuration.allowDataLossOnRecovery)
      .build()
    return FrameworkSQLiteOpenHelperFactory().create(config)
  }
}
