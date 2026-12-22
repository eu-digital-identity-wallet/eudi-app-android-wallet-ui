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

package eu.europa.ec.commonfeature.config

import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProviderImpl
import eu.europa.ec.uilogic.config.ConfigNavigation
import eu.europa.ec.uilogic.config.NavigationType
import eu.europa.ec.uilogic.serializer.UiSerializerImpl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class TestSuccessUIConfig {

    //region resolveDescription

    // Case 1:
    // 1. A deferred offer has an English and a Greek issuer name.
    // 2. The success configuration is serialized and decoded before the language changes.
    //
    // Case 1 Expected Result:
    // The same description uses the first requested language, falling back to the first display.
    @Test
    fun `Given a deferred offer, When the language changes after navigation, Then the issuer name changes`() {
        // Given
        val context = RuntimeEnvironment.getApplication()
        val resourceProvider = ResourceProviderImpl(context)
        val serializer = UiSerializerImpl()
        val descriptionResId = R.string.issuance_document_offer_deferred_success_description
        val issuer = LocalizedLabel(
            fallback = "issuer.example",
            translations = listOf(
                LocalizedLabel.Translation(locale = Locale.ENGLISH, text = "Issuer"),
                LocalizedLabel.Translation(locale = Locale.forLanguageTag("el"), text = "Εκδότης"),
            ),
        )
        val config = SuccessUIConfig(
            textElementsConfig = SuccessUIConfig.TextElementsConfig(
                text = context.getString(R.string.issuance_document_offer_deferred_success_text),
                descriptionResId = descriptionResId,
                descriptionArgument = issuer,
            ),
            imageConfig = SuccessUIConfig.ImageConfig(),
            buttonConfig = emptyList(),
            onBackScreenToNavigate = ConfigNavigation(navigationType = NavigationType.Pop),
        )

        // When
        val encoded = serializer.toBase64(config, SuccessUIConfig.Parser)
        val decoded = requireNotNull(
            serializer.fromBase64(encoded, SuccessUIConfig::class.java, SuccessUIConfig.Parser)
        )
        val text = decoded.textElementsConfig
        val english = text.resolveDescription(resourceProvider, "en-GB")
        val greek = text.resolveDescription(resourceProvider, "el-GR,en-GB")
        val fallback = text.resolveDescription(resourceProvider, "fr-FR")
        val englishAgain = text.resolveDescription(resourceProvider, "en-GB")

        // Then
        assertEquals(config, decoded)
        assertEquals(context.getString(descriptionResId, "Issuer"), english)
        assertEquals(context.getString(descriptionResId, "Εκδότης"), greek)
        assertEquals(english, fallback)
        assertEquals(english, englishAgain)
    }

    // Case 2:
    // 1. Add Document and PIN use descriptions without a formatting argument.
    //
    // Case 2 Expected Result:
    // Each description uses the original string resource unchanged.
    @Test
    fun `Given a plain description, When no argument is supplied, Then the original text is returned`() {
        // Given
        val context = RuntimeEnvironment.getApplication()
        val resourceProvider = ResourceProviderImpl(context)
        val descriptions = listOf(
            R.string.issuance_add_document_deferred_success_description,
            R.string.quick_pin_create_success_description,
            R.string.quick_pin_create_success_no_activation_description,
            R.string.quick_pin_change_success_description,
        )

        descriptions.forEach { descriptionResId ->
            val config = SuccessUIConfig.TextElementsConfig(
                text = context.getString(R.string.generic_success),
                descriptionResId = descriptionResId,
            )

            // When
            val description = config.resolveDescription(resourceProvider, "el-GR")

            // Then
            assertNull(config.descriptionArgument)
            assertEquals(context.getString(descriptionResId), description)
        }
    }

    //endregion
}