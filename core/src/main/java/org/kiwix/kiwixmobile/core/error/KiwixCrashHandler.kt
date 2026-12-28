/*
 * Kiwix Android
 * Copyright (c) 2019 Kiwix <android.kiwix.org>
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

package org.kiwix.kiwixmobile.core.error

import android.content.Context
import android.content.Intent
import android.os.Process
import org.kiwix.kiwixmobile.core.main.KIWIX_INTERNAL_ERROR
import java.io.PrintWriter
import java.io.StringWriter
import kotlin.system.exitProcess

internal class KiwixCrashHandler(
  context: Context,
  private val existingHandler: Thread.UncaughtExceptionHandler?,
  private val terminateProcess: () -> Unit = {
    Process.killProcess(Process.myPid())
    exitProcess(KIWIX_INTERNAL_ERROR)
  }
) : Thread.UncaughtExceptionHandler {
  private val appContext = context.applicationContext

  override fun uncaughtException(thread: Thread, throwable: Throwable) {
    try {
      val intent = Intent(appContext, ErrorActivity::class.java).apply {
        putExtra(ErrorActivity.EXCEPTION_KEY, toStackTraceString(throwable))
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
      appContext.startActivity(intent)
    } finally {
      try {
        existingHandler?.uncaughtException(thread, throwable)
      } finally {
        terminateProcess()
      }
    }
  }

  private fun toStackTraceString(throwable: Throwable): String =
    try {
      StringWriter().apply {
        throwable.printStackTrace(PrintWriter(this))
      }.toString()
    } catch (_: Exception) {
      // Some exceptions thrown by coroutines do not have a stack trace.
      // These exceptions contain the full error message in the exception object itself.
      // To handle these cases, log the full exception message as it contains the
      // main cause of the error.
      StringWriter().append("$throwable").toString()
    }

  companion object {
    @Synchronized
    fun install(context: Context) {
      val existingHandler = Thread.getDefaultUncaughtExceptionHandler()

      if (existingHandler !is KiwixCrashHandler) {
        Thread.setDefaultUncaughtExceptionHandler(
          KiwixCrashHandler(context, existingHandler)
        )
      }
    }
  }
}
