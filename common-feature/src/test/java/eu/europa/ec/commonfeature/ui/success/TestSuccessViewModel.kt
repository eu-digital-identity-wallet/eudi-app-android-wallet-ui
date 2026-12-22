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

package eu.europa.ec.commonfeature.ui.success

import eu.europa.ec.commonfeature.config.SuccessUIConfig
import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.config.ConfigNavigation
import eu.europa.ec.uilogic.config.NavigationType
import eu.europa.ec.uilogic.serializer.UiSerializer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.whenever
import java.util.Locale

class TestSuccessViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var uiSerializer: UiSerializer

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(resourceProvider.getLocale()).thenReturn(Locale.UK)
        whenever(resourceProvider.getString(eq(descriptionResId), any()))
            .thenAnswer { invocation -> "Waiting for ${invocation.arguments[1]}" }
        whenever(
            uiSerializer.fromBase64(
                "config",
                SuccessUIConfig::class.java,
                SuccessUIConfig.Parser
            )
        ).thenReturn(
            SuccessUIConfig(
                textElementsConfig = SuccessUIConfig.TextElementsConfig(
                    text = "In progress",
                    descriptionResId = descriptionResId,
                    descriptionArgument = LocalizedLabel(
                        fallback = "issuer.example",
                        translations = listOf(
                            LocalizedLabel.Translation(locale = Locale.ENGLISH, text = "Issuer"),
                            LocalizedLabel.Translation(
                                locale = Locale.forLanguageTag("el"),
                                text = "Εκδότης",
                            ),
                        ),
                    ),
                ),
                imageConfig = SuccessUIConfig.ImageConfig(),
                buttonConfig = emptyList(),
                onBackScreenToNavigate = ConfigNavigation(NavigationType.Pop),
            )
        )
    }

    @After
    fun after() {
        closeable.close()
    }

    @Test
    fun `Given a success screen that names the issuer, When the language changes, Then its description follows`() {
        // Given
        val viewModel = SuccessViewModel(
            uiSerializer = uiSerializer,
            resourceProvider = resourceProvider,
            successConfig = "config",
        )
        val initialDescription = viewModel.viewState.value.description

        // When
        viewModel.handleEvents(Event.LanguageTagsChanged("el-GR,en-GB"))

        // Then
        assertEquals("Waiting for Issuer", initialDescription)
        assertEquals("Waiting for Εκδότης", viewModel.viewState.value.description)
    }

    private val descriptionResId =
        R.string.issuance_document_offer_deferred_success_description
}