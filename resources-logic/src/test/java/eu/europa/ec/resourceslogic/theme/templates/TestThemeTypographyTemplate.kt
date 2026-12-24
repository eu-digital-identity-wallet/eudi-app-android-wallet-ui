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

package eu.europa.ec.resourceslogic.theme.templates

import androidx.compose.ui.graphics.Color
import eu.europa.ec.resourceslogic.theme.templates.ThemeTextStyle.Companion.toTextStyle
import org.junit.Assert.assertEquals
import org.junit.Test

class TestThemeTypographyTemplate {

    @Test
    fun `Given a text colour, When toTextStyle is called, Then the background stays unspecified`() {
        // Given
        val style = ThemeTextStyle(color = 0xFF1D1B20)

        // When
        val result = style.toTextStyle()

        // Then
        assertEquals(Color(0xFF1D1B20), result.color)
        assertEquals(Color.Unspecified, result.background)
    }

    @Test
    fun `Given a text colour and a background, When toTextStyle is called, Then each is used for itself`() {
        // Given
        val style = ThemeTextStyle(color = 0xFF1D1B20, background = 0xFFFFFFFF)

        // When
        val result = style.toTextStyle()

        // Then
        assertEquals(Color(0xFF1D1B20), result.color)
        assertEquals(Color.White, result.background)
    }
}
