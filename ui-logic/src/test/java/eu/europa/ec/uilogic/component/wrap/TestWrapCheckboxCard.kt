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

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tests what the title row and the content of a [WrapCheckboxCard] do and read. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h800dp")
class TestWrapCheckboxCard {

    @get:Rule
    val composeRule = createComposeRule()

    private val title = "Share this document"
    private val documentName = "PID (SD-JWT VC)"

    /** The title row reads as one checkbox that names the document. */
    @Test
    fun `Given a checked card, When accessibility services read its title, Then it reads as a checked checkbox with the name`() {
        // When
        setCard(isChecked = true)

        // Then
        titleRow()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
            .assertIsOn()
            .assertIsEnabled()
    }

    /** A tap on the title row asks for the other state once. */
    @Test
    fun `Given an unchecked card, When its title is tapped, Then the choice changes`() {
        // Given
        var changes = 0
        setCard(isChecked = false, onCheckedChange = { changes++ })

        // When
        titleRow().assertIsOff().performTouchInput { click() }

        // Then
        composeRule.runOnIdle { assertEquals(1, changes) }
    }

    /** A card the user cannot change reads as disabled, and a tap on its title does nothing. */
    @Test
    fun `Given a disabled card, When its title is tapped, Then nothing changes`() {
        // Given
        var changes = 0
        setCard(isChecked = true, isEnabled = false, onCheckedChange = { changes++ })

        // When
        titleRow().assertIsOn().assertIsNotEnabled().performTouchInput { click() }

        // Then
        composeRule.runOnIdle { assertEquals(0, changes) }
    }

    /** A tap on the content reaches the content only, so opening the details never ticks. */
    @Test
    fun `Given an unchecked card, When its content is tapped, Then only the content handles the tap`() {
        // Given
        var changes = 0
        var contentClicks = 0
        setCard(
            isChecked = false,
            onCheckedChange = { changes++ },
            onContentClick = { contentClicks++ },
        )

        // When
        composeRule.onNodeWithText(documentName).performTouchInput { click() }

        // Then
        composeRule.runOnIdle {
            assertEquals(0, changes)
            assertEquals(1, contentClicks)
        }
    }

    private fun titleRow() = composeRule.onNodeWithContentDescription("$title, $documentName")

    private fun setCard(
        isChecked: Boolean,
        isEnabled: Boolean = true,
        onCheckedChange: () -> Unit = {},
        onContentClick: () -> Unit = {},
    ) {
        composeRule.setContent {
            MaterialTheme {
                WrapCheckboxCard(
                    title = title,
                    contentName = documentName,
                    isChecked = isChecked,
                    isEnabled = isEnabled,
                    onCheckedChange = onCheckedChange,
                ) {
                    WrapListItem(
                        item = ListItemDataUi(
                            itemId = "0",
                            mainContentData = ListItemMainContentDataUi.Text(text = documentName),
                        ),
                        onItemClick = { onContentClick() },
                        throttleClicks = false,
                    )
                }
            }
        }
    }
}
