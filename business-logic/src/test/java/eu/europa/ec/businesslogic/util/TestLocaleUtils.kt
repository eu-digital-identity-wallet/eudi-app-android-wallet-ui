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

package eu.europa.ec.businesslogic.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class TestLocaleUtils {

    @Test
    fun `Given several language tags, When getLocaleFromLanguageTags is called, Then the first one is used`() {
        // Given
        val languageTags = "el-GR,en-GB"

        // When
        val locale = LocaleUtils.getLocaleFromLanguageTags(languageTags)

        // Then
        assertEquals(Locale.forLanguageTag("el-GR"), locale)
    }

    @Test
    fun `Given one language tag, When getLocaleFromLanguageTags is called, Then it is used`() {
        // When
        val locale = LocaleUtils.getLocaleFromLanguageTags("en-GB")

        // Then
        assertEquals(Locale.UK, locale)
    }
}