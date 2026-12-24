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

package eu.europa.ec.uilogic.component.wrap

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h800dp")
class TestWrapModalBottomSheet {

    @get:Rule
    val composeRule = createComposeRule()

    @OptIn(ExperimentalMaterial3Api::class)
    private lateinit var sheetState: SheetState

    private lateinit var coroutineScope: CoroutineScope

    private var isOpen by mutableStateOf(true)

    private var removals = 0

    //region outside tap dismissal

    // Case 1:
    // 1. A short bottom sheet is fully expanded.
    // Case 1 Expected Result:
    // Tapping near the top of the scrim dismisses the sheet exactly once.
    @Test
    fun `Given a short sheet, When the upper scrim is tapped, Then the sheet is dismissed`() {
        // Then
        assertUpperScrimDismissesSheet(sheetHeight = 120.dp)
    }

    // Case 2:
    // 1. A taller bottom sheet is fully expanded.
    // Case 2 Expected Result:
    // The same upper scrim tap still dismisses the sheet exactly once.
    @Test
    fun `Given a taller sheet, When the upper scrim is tapped, Then the sheet is dismissed`() {
        // Then
        assertUpperScrimDismissesSheet(sheetHeight = 300.dp)
    }

    //endregion

    //region opening

    // Case 3:
    // 1. A bottom sheet taller than half the screen opens.
    // Case 3 Expected Result:
    // It settles fully expanded, never partially expanded.
    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun `Given a sheet taller than half the screen, When it opens, Then it is fully expanded`() {
        // Given
        lateinit var sheetState: SheetState
        composeRule.setContent {
            MaterialTheme {
                sheetState = rememberWrapModalBottomSheetState()
                WrapModalBottomSheet(
                    onDismissRequest = {},
                    sheetState = sheetState,
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(600.dp)
                    )
                }
            }
        }

        // When
        composeRule.waitForIdle()

        // Then
        composeRule.runOnIdle { assertEquals(SheetValue.Expanded, sheetState.currentValue) }
    }

    //endregion

    //region closing

    /**
     * 1. A button of the sheet has started to close it.
     * 2. Nobody touches the sheet.
     *
     * Expected result:
     * The sheet stays until its animation has ended, and is then removed once.
     */
    @Test
    fun `Given a sheet that closes, When its animation ends, Then it is removed`() {
        // Given
        setClosableSheet()
        startClosing()
        composeRule.runOnUiThread { assertEquals(0, removals) }

        // When
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        // Then
        composeRule.onNode(isDialog()).assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, removals) }
    }

    /**
     * 1. A button of the sheet has started to close it.
     * 2. The user touches the sheet again before it is gone, as with two quick taps.
     *
     * Expected result:
     * The touch stops the animation, but the sheet is removed and does not come back.
     */
    @Test
    fun `Given a sheet that closes, When it is touched, Then it is removed`() {
        // Given
        setClosableSheet()

        // When
        touchSheetWhileItCloses()

        // Then
        composeRule.onNode(isDialog()).assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, removals) }
    }

    /**
     * 1. A sheet was touched while it closed.
     * 2. It is opened again.
     *
     * Expected result:
     * It is shown in full.
     */
    @OptIn(ExperimentalMaterial3Api::class)
    @Test
    fun `Given a sheet that was touched while it closed, When it opens again, Then it is shown in full`() {
        // Given
        setClosableSheet()
        val offsetWhenOpen = composeRule.runOnIdle { sheetState.requireOffset() }
        touchSheetWhileItCloses()

        // When
        composeRule.runOnIdle { isOpen = true }

        // Then
        composeRule.onNode(isDialog()).assertExists()
        composeRule.runOnIdle { assertEquals(offsetWhenOpen, sheetState.requireOffset()) }
    }

    //endregion

    //region helper functions

    /** A sheet that is removed as every screen of the wallet removes it: with [hide]. */
    @OptIn(ExperimentalMaterial3Api::class)
    private fun setClosableSheet() {
        composeRule.setContent {
            MaterialTheme {
                sheetState = rememberWrapModalBottomSheetState()
                coroutineScope = rememberCoroutineScope()
                if (isOpen) {
                    WrapModalBottomSheet(
                        onDismissRequest = {},
                        sheetState = sheetState,
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(300.dp)
                                .testTag(SHEET_CONTENT)
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    /**
     * Closes the sheet and stops the clock early in the animation: from there a touch brings the
     * sheet back, while later it falls shut by itself.
     */
    @OptIn(ExperimentalMaterial3Api::class)
    private fun startClosing() {
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread {
            sheetState.hide(coroutineScope) {
                removals++
                isOpen = false
            }
        }
        composeRule.mainClock.advanceTimeBy(TIME_INTO_THE_ANIMATION)
        composeRule.runOnUiThread { assertTrue(sheetState.isAnimationRunning) }
    }

    /** The touch stops the animation, so the sheet itself still counts as open afterwards. */
    @OptIn(ExperimentalMaterial3Api::class)
    private fun touchSheetWhileItCloses() {
        startClosing()
        composeRule.onNodeWithTag(SHEET_CONTENT).performTouchInput { click(topCenter) }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertTrue(sheetState.isVisible) }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    private fun assertUpperScrimDismissesSheet(sheetHeight: Dp) {
        // Given
        var dismissals = 0
        composeRule.setContent {
            MaterialTheme {
                var isOpen by remember { mutableStateOf(true) }
                if (isOpen) {
                    WrapModalBottomSheet(
                        onDismissRequest = {
                            dismissals++
                            isOpen = false
                        },
                        sheetState = rememberWrapModalBottomSheetState(),
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(sheetHeight)
                        )
                    }
                }
            }
        }

        // When
        composeRule.onNode(isDialog()).performTouchInput {
            click(Offset(centerX, 80.dp.toPx()))
        }

        // Then
        composeRule.runOnIdle { assertEquals(1, dismissals) }
        composeRule.onNode(isDialog()).assertDoesNotExist()
    }

    //endregion

    private companion object {
        const val SHEET_CONTENT = "sheet content"
        const val TIME_INTO_THE_ANIMATION = 32L
    }
}