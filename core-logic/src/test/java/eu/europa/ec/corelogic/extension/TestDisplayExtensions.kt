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

package eu.europa.ec.corelogic.extension

import eu.europa.ec.eudi.openid4vci.CredentialMetadata
import eu.europa.ec.eudi.openid4vci.Display
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class TestDisplayExtensions {

    //region toLocalizedLabel

    /**
     * Case 1:
     * 1. The issuer provides Greek and English names, in that order.
     *
     * Case 1 Expected Result:
     * The same label resolves both languages and falls back to the first published name.
     */
    @Test
    fun `Given multiple display names, When the locale changes, Then the label resolves the matching translation`() {
        // Given
        val metadata = CredentialMetadata(
            display = listOf(
                Display(name = "Άδεια οδήγησης", locale = Locale.forLanguageTag("el")),
                Display(name = "Driving licence", locale = Locale.ENGLISH),
            )
        )

        // When
        val label = metadata.toLocalizedLabel(fallback = "mdl")

        // Then
        assertEquals("Driving licence", label.resolve(Locale.UK))
        assertEquals("Άδεια οδήγησης", label.resolve(Locale.forLanguageTag("el-GR")))
        assertEquals("Άδεια οδήγησης", label.resolve(Locale.FRENCH))
    }

    /**
     * Case 2:
     * 1. The configuration has no credential metadata.
     *
     * Case 2 Expected Result:
     * The configuration identifier remains available as the fallback.
     */
    @Test
    fun `Given no credential metadata, When the label is resolved, Then it uses the configuration ID`() {
        // Given
        val metadata: CredentialMetadata? = null

        // When
        val label = metadata.toLocalizedLabel(fallback = "mdl")

        // Then
        assertEquals("mdl", label.resolve(Locale.ENGLISH))
    }

    //endregion
}
