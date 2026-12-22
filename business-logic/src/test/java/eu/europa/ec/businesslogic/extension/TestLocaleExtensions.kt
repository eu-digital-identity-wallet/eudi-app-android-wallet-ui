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

package eu.europa.ec.businesslogic.extension

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class TestLocaleExtensions {

    @Test
    fun `Given a name in the user's language, When getLocalizedString is called, Then it is returned`() {
        // Given
        val names = listOf(Locale.ENGLISH to "Identity card", greek to "Ταυτότητα")

        // When
        val name = names.localizedString(Locale.forLanguageTag("el-GR"))

        // Then
        assertEquals("Ταυτότητα", name)
    }

    @Test
    fun `Given a blank name in the user's language, When getLocalizedString is called, Then the first name is returned`() {
        // Given
        val names = listOf(Locale.ENGLISH to "Identity card", greek to " ")

        // When
        val name = names.localizedString(greek)

        // Then
        assertEquals("Identity card", name)
    }

    @Test
    fun `Given a blank first name, When getLocalizedString is called, Then the first name with text is returned`() {
        // Given
        val names = listOf(Locale.ENGLISH to "", Locale.GERMAN to null, greek to "Ταυτότητα")

        // When
        val englishName = names.localizedString(Locale.ENGLISH)
        val frenchName = names.localizedString(Locale.FRENCH)

        // Then
        assertEquals("Ταυτότητα", englishName)
        assertEquals("Ταυτότητα", frenchName)
    }

    @Test
    fun `Given no name with text, When the localized string is read, Then only the fallback is left`() {
        // Given
        val names = listOf(Locale.ENGLISH to "", greek to null)

        // When
        val name = names.localizedString(Locale.ENGLISH)
        val nameOrNull = names.getLocalizedStringOrNull(
            userLocale = Locale.ENGLISH,
            localeExtractor = { it.first },
            stringExtractor = { it.second },
        )

        // Then
        assertEquals("Fallback", name)
        assertNull(nameOrNull)
    }

    private fun List<Pair<Locale, String?>>.localizedString(userLocale: Locale): String =
        getLocalizedString(
            userLocale = userLocale,
            localeExtractor = { it.first },
            stringExtractor = { it.second },
            fallback = "Fallback",
        )

    private val greek = Locale.forLanguageTag("el")
}