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
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.AnnotatedString
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tests what a [WrapSecurePinTextField] tells a screen reader. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h800dp")
class TestWrapSecurePinTextField {

    @get:Rule
    val composeRule = createComposeRule()

    private val hintText = "Type a PIN"

    /** The field shows only boxes, so its hint says what to type. */
    @Test
    fun `Given an empty field, When accessibility services read it, Then it says what to type`() {
        // Given
        setField()

        // Then
        field().assert(SemanticsMatcher.expectValue(SemanticsProperties.HintText, hintText))
    }

    /** The hint stays while the user types, and the field stays a password field. */
    @Test
    fun `Given some digits typed, When accessibility services read the field, Then it is a password field with its hint`() {
        // Given
        setField()
        field().performTextInput("135")

        // Then
        field()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.HintText, hintText))
    }

    /** A secure field of Compose gives accessibility services the digits; this one gives dots. */
    @Test
    fun `Given some digits typed, When accessibility services read the field, Then they get a dot for each digit`() {
        // Given
        setField()
        field().performTextInput("135")

        // Then
        field().assert(
            SemanticsMatcher.expectValue(
                key = SemanticsProperties.EditableText,
                expectedValue = AnnotatedString(text = "\u2022\u2022\u2022")
            )
        )
    }

    /** Android offers the last typed value for saving, also when the app has cleared the field. */
    @Test
    fun `Given the field, When autofill services look for fields, Then it is not one of them`() {
        // Given
        setField()

        // Then
        field().assert(
            SemanticsMatcher.expectValue(
                key = SemanticsProperties.ContentDataType,
                expectedValue = ContentDataType.None
            )
        )
    }

    private fun field() = composeRule.onNode(hasSetTextAction())

    private fun setField() {
        composeRule.setContent {
            MaterialTheme {
                WrapSecurePinTextField(
                    state = rememberSecurePinTextFieldState(expectedPinLength = 6),
                    hintText = hintText,
                    onPinLengthChanged = {},
                )
            }
        }
    }
}
