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

package org.kiwix.kiwixmobile.reader

import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.kiwix.kiwixmobile.core.utils.dialog.ALERT_DIALOG_CONFIRM_BUTTON_TESTING_TAG
import org.kiwix.kiwixmobile.core.utils.dialog.ALERT_DIALOG_DISMISS_BUTTON_TESTING_TAG
import org.kiwix.kiwixmobile.core.utils.dialog.ALERT_DIALOG_NATURAL_BUTTON_TESTING_TAG
import org.kiwix.kiwixmobile.core.utils.dialog.AlertDialogShower
import org.kiwix.kiwixmobile.core.utils.dialog.DialogHost
import org.kiwix.kiwixmobile.core.utils.dialog.KiwixDialog
import kotlin.math.abs

private const val DEFAULT_FONT_SCALE = "1.0"
private const val CONFIG_WAIT_TIMEOUT_MS = 5_000L
private const val FLOAT_TOLERANCE = 0.01f

/**
 * Integration tests rendering the actual [DialogHost] / `BasicAlertDialog` window.
 */
class ExternalLinkDialogLayoutTest {
  @Rule
  @JvmField
  val composeTestRule = createComposeRule()

  private var originalFontScale: String? = null
  private var originalAppLocales: String? = null
  private var changedAppLocales = false

  private val targetPackage: String
    get() = InstrumentationRegistry.getInstrumentation().targetContext.packageName

  @Before
  fun saveDeviceConfiguration() {
    originalFontScale = runShell("settings get system font_scale")
      .takeIf { it.isNotBlank() && it != "null" }
      ?: DEFAULT_FONT_SCALE
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val raw = runShell("cmd locale get-app-locales $targetPackage")
      originalAppLocales = parseAppLocales(raw)
    }
  }

  @After
  fun restoreDeviceConfiguration() {
    try {
      originalFontScale?.let { runShell("settings put system font_scale $it") }
    } finally {
      if (changedAppLocales && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val localesArg = originalAppLocales.orEmpty().ifBlank { "empty" }
        runShell("cmd locale set-app-locales $targetPackage --locales $localesArg")
      }
    }
  }

  private fun runShell(command: String): String {
    val pfd = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
    return ParcelFileDescriptor.AutoCloseInputStream(pfd).bufferedReader().use {
      it.readText().trim()
    }
  }

  private fun parseAppLocales(rawOutput: String): String {
    val match = Regex("""\[(.*)]""").find(rawOutput) ?: return ""
    return match.groupValues[1].trim()
  }

  private fun applySystemFontScale(fontScale: Float) {
    runShell("settings put system font_scale $fontScale")
  }

  private fun applyAppLocale(languageTag: String) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      changedAppLocales = true
      runShell("cmd locale set-app-locales $targetPackage --locales $languageTag")
    }
  }

  private fun getTextLayoutResult(tag: String): TextLayoutResult? {
    val semanticsNode = runCatching {
      composeTestRule
        .onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, tag))
        .fetchSemanticsNodes()
        .firstOrNull()
    }.getOrNull() ?: return null
    val textResults = mutableListOf<TextLayoutResult>()
    semanticsNode.config.getOrNull(SemanticsActions.GetTextLayoutResult)
      ?.action
      ?.invoke(textResults)
    return textResults.firstOrNull()
  }

  private fun waitForSystemFontScale(expectedFontScale: Float) {
    val deadline = android.os.SystemClock.uptimeMillis() + CONFIG_WAIT_TIMEOUT_MS
    while (android.os.SystemClock.uptimeMillis() < deadline) {
      val currentScale = InstrumentationRegistry.getInstrumentation()
        .targetContext
        .resources
        .configuration
        .fontScale
      if (abs(currentScale - expectedFontScale) <= FLOAT_TOLERANCE) {
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        return
      }
      android.os.SystemClock.sleep(50L)
    }
    InstrumentationRegistry.getInstrumentation().waitForIdleSync()
  }

  private fun setExternalLinkDialog(
    fontScale: Float = 1.0f,
    languageTag: String? = null,
    expectedNeutralText: String? = null,
    layoutDirection: LayoutDirection = LayoutDirection.Ltr,
    onConfirm: () -> Unit = {},
    onDismiss: () -> Unit = {},
    onNeutral: () -> Unit = {}
  ): AlertDialogShower {
    applySystemFontScale(fontScale)
    if (languageTag != null) {
      applyAppLocale(languageTag)
    }
    waitForSystemFontScale(fontScale)

    val alertDialogShower = AlertDialogShower()
    alertDialogShower.show(
      KiwixDialog.ExternalLinkPopup,
      onConfirm,
      onDismiss,
      onNeutral,
      uri = Uri.parse("https://example.org/test")
    )
    composeTestRule.setContent {
      CompositionLocalProvider(
        LocalLayoutDirection provides layoutDirection
      ) {
        DialogHost(alertDialogShower = alertDialogShower)
      }
    }
    composeTestRule.waitUntil(timeoutMillis = CONFIG_WAIT_TIMEOUT_MS) {
      val tlr = getTextLayoutResult(ALERT_DIALOG_NATURAL_BUTTON_TESTING_TAG) ?: return@waitUntil false
      val scaleMatches = abs(tlr.layoutInput.density.fontScale - fontScale) <= FLOAT_TOLERANCE
      val textMatches = expectedNeutralText == null || tlr.layoutInput.text.text == expectedNeutralText
      scaleMatches && textMatches
    }
    composeTestRule.waitForIdle()
    return alertDialogShower
  }

  private fun assertButtonsVisibleWithinDialog(
    expectedFontScale: Float,
    expectedLayoutDirection: LayoutDirection = LayoutDirection.Ltr,
    singleLineTags: Set<String> = setOf(
      ALERT_DIALOG_DISMISS_BUTTON_TESTING_TAG,
      ALERT_DIALOG_CONFIRM_BUTTON_TESTING_TAG
    )
  ) {
    val dialogBounds = composeTestRule
      .onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle))
      .fetchSemanticsNode()
      .boundsInRoot
    assertTrue("Dialog pane must have positive width", dialogBounds.width > 0f)
    assertTrue("Dialog pane must have positive height", dialogBounds.height > 0f)

    listOf(
      ALERT_DIALOG_NATURAL_BUTTON_TESTING_TAG,
      ALERT_DIALOG_DISMISS_BUTTON_TESTING_TAG,
      ALERT_DIALOG_CONFIRM_BUTTON_TESTING_TAG
    ).forEach { tag ->
      val node = composeTestRule.onNodeWithTag(tag)
      node.assertIsDisplayed()
      val semanticsNode = node.fetchSemanticsNode()
      val bounds = semanticsNode.boundsInRoot
      assertTrue("Button $tag must have positive width", bounds.width > 0f)
      assertTrue("Button $tag must have positive height", bounds.height > 0f)
      assertTrue("Button $tag left edge clipped", bounds.left >= dialogBounds.left - 1f)
      assertTrue("Button $tag right edge clipped", bounds.right <= dialogBounds.right + 1f)
      assertTrue("Button $tag top edge clipped", bounds.top >= dialogBounds.top - 1f)
      assertTrue("Button $tag bottom edge clipped", bounds.bottom <= dialogBounds.bottom + 1f)

      val textResults = mutableListOf<TextLayoutResult>()
      semanticsNode.config.getOrNull(SemanticsActions.GetTextLayoutResult)
        ?.action
        ?.invoke(textResults)
      val layoutResult = requireNotNull(textResults.firstOrNull()) {
        "Missing TextLayoutResult for button $tag"
      }
      assertEquals(
        "Effective fontScale inside dialog for $tag must match requested scale",
        expectedFontScale,
        layoutResult.layoutInput.density.fontScale,
        FLOAT_TOLERANCE
      )
      assertEquals(
        "Effective layoutDirection inside dialog for $tag must match requested direction",
        expectedLayoutDirection,
        layoutResult.layoutInput.layoutDirection
      )
      val maxLineWidth = (0 until layoutResult.lineCount)
        .maxOfOrNull { layoutResult.getLineRight(it) - layoutResult.getLineLeft(it) }
        ?: 0f
      assertTrue(
        "Button $tag rendered line overflowed width: " +
          "maxLineWidth=$maxLineWidth, sizeWidth=${layoutResult.size.width}, " +
          "lineCount=${layoutResult.lineCount}",
        maxLineWidth <= layoutResult.size.width + 1f
      )
      assertFalse("Button $tag text overflowed height", layoutResult.didOverflowHeight)
      if (tag in singleLineTags) {
        assertEquals(
          "Short action label $tag must stay on one line",
          1,
          layoutResult.lineCount
        )
      }
    }
  }

  @Test
  fun dialogHost_atLargeFontScale_keepsAllButtonsVisibleWithinDialog() {
    setExternalLinkDialog(fontScale = 1.8f)
    assertButtonsVisibleWithinDialog(expectedFontScale = 1.8f)
  }

  @Test
  fun dialogHost_withGermanLocale_resolvesLabelsAndRemainsReadable() {
    assumeTrue(
      "Per-app locale commands require API 33+",
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    )
    setExternalLinkDialog(
      fontScale = 1.5f,
      languageTag = "de",
      expectedNeutralText = "NICHT MEHR NACHFRAGEN"
    )
    assertButtonsVisibleWithinDialog(expectedFontScale = 1.5f)

    composeTestRule.onNodeWithTag(ALERT_DIALOG_NATURAL_BUTTON_TESTING_TAG)
      .assertTextEquals("NICHT MEHR NACHFRAGEN")
    composeTestRule.onNodeWithTag(ALERT_DIALOG_DISMISS_BUTTON_TESTING_TAG)
      .assertTextEquals("NEIN")
    composeTestRule.onNodeWithTag(ALERT_DIALOG_CONFIRM_BUTTON_TESTING_TAG)
      .assertTextEquals("JA")
  }

  @Test
  fun dialogHost_inRtl_keepsAllButtonsVisibleWithinDialog() {
    setExternalLinkDialog(
      fontScale = 1.5f,
      layoutDirection = LayoutDirection.Rtl
    )
    assertButtonsVisibleWithinDialog(
      expectedFontScale = 1.5f,
      expectedLayoutDirection = LayoutDirection.Rtl
    )
  }

  @Test
  fun dialogHost_allThreeButtons_dispatchExpectedCallbacks() {
    val calls = mutableListOf<String>()
    val alertDialogShower = setExternalLinkDialog(
      fontScale = 1.8f,
      onConfirm = { calls.add("confirm") },
      onDismiss = { calls.add("dismiss") },
      onNeutral = { calls.add("neutral") }
    )

    composeTestRule.onNodeWithTag(ALERT_DIALOG_CONFIRM_BUTTON_TESTING_TAG).performClick()
    composeTestRule.waitForIdle()
    assertNull(alertDialogShower.dialogState.value)
    composeTestRule.onNodeWithTag(ALERT_DIALOG_CONFIRM_BUTTON_TESTING_TAG).assertDoesNotExist()

    alertDialogShower.show(
      KiwixDialog.ExternalLinkPopup,
      { calls.add("confirm") },
      { calls.add("dismiss") },
      { calls.add("neutral") },
      uri = Uri.parse("https://example.org/test")
    )
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag(ALERT_DIALOG_DISMISS_BUTTON_TESTING_TAG).performClick()
    composeTestRule.waitForIdle()
    assertNull(alertDialogShower.dialogState.value)
    composeTestRule.onNodeWithTag(ALERT_DIALOG_DISMISS_BUTTON_TESTING_TAG).assertDoesNotExist()

    alertDialogShower.show(
      KiwixDialog.ExternalLinkPopup,
      { calls.add("confirm") },
      { calls.add("dismiss") },
      { calls.add("neutral") },
      uri = Uri.parse("https://example.org/test")
    )
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag(ALERT_DIALOG_NATURAL_BUTTON_TESTING_TAG).performClick()
    composeTestRule.waitForIdle()
    assertNull(alertDialogShower.dialogState.value)
    composeTestRule.onNodeWithTag(ALERT_DIALOG_NATURAL_BUTTON_TESTING_TAG).assertDoesNotExist()

    assertEquals(listOf("confirm", "dismiss", "neutral"), calls)
  }
}
