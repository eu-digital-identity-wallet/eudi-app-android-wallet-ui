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

package eu.europa.ec.uilogic.serializer.kserializer

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class TestLocaleSerializer {

    //region serialization

    // Case 1:
    // 1. The locale includes a language, a script and a region.
    //
    // Case 1 Expected Result:
    // The JSON string contains the full language tag and restores the original locale.
    @Test
    fun `Given a locale with a script and region, When it is serialized, Then the full language tag is preserved`() {
        // Given
        val languageTag = "sr-Latn-RS"
        val locale = Locale.forLanguageTag(languageTag)
        val expectedJson = "\"$languageTag\""

        // When
        val encoded = Json.encodeToString(LocaleSerializer, locale)
        val decoded = Json.decodeFromString(LocaleSerializer, encoded)

        // Then
        assertEquals(expectedJson, encoded)
        assertEquals(locale, decoded)
    }

    //endregion
}