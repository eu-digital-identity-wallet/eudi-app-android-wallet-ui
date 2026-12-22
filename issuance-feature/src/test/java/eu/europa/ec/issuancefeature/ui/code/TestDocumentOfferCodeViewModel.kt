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

package eu.europa.ec.issuancefeature.ui.code

import androidx.lifecycle.ViewModelStore
import eu.europa.ec.commonfeature.config.OfferCodeUiConfig
import eu.europa.ec.issuancefeature.interactor.DocumentOfferInteractor
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.config.ConfigNavigation
import eu.europa.ec.uilogic.config.NavigationType
import eu.europa.ec.uilogic.serializer.UiSerializer
import kotlinx.coroutines.test.runCurrent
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

class TestDocumentOfferCodeViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var interactor: DocumentOfferInteractor

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var uiSerializer: UiSerializer

    private val store = ViewModelStore()

    private lateinit var viewModel: DocumentOfferCodeViewModel

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(resourceProvider.getString(eq(R.string.issuance_code_title), any()))
            .thenAnswer { invocation -> "Code from ${invocation.arguments[1]}" }
        whenever(resourceProvider.getString(eq(R.string.issuance_code_caption), any()))
            .thenReturn("caption")
        whenever(
            uiSerializer.fromBase64(
                "config",
                OfferCodeUiConfig::class.java,
                OfferCodeUiConfig.Parser
            )
        ).thenReturn(
            OfferCodeUiConfig(
                offerUri = OFFER_URI,
                txCodeLength = 5,
                issuerName = "Issuer",
                onSuccessNavigation = ConfigNavigation(NavigationType.Pop),
            )
        )

        viewModel = DocumentOfferCodeViewModel(
            resourceProvider = resourceProvider,
            uiSerializer = uiSerializer,
            offerCodeSerializedConfig = "config",
            documentOfferInteractor = interactor,
        )
        store.put("code", viewModel)
    }

    @After
    fun after() {
        try {
            store.clear()
            coroutineRule.testScope.runCurrent()
        } finally {
            closeable.close()
        }
    }

    @Test
    fun `Given the code screen, When the language changes, Then its title names the issuer in that language`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getLocalizedIssuerName(OFFER_URI, "el-GR")).thenReturn("Εκδότης")

            // When
            changeLanguage(languageTags = "el-GR")

            // Then
            assertEquals("Code from Εκδότης", viewModel.viewState.value.screenTitle)
            assertEquals("Εκδότης", viewModel.viewState.value.offerCodeUiConfig.issuerName)
        }

    @Test
    fun `Given an offer that is no longer available, When the language changes, Then the title keeps the issuer's name`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getLocalizedIssuerName(OFFER_URI, "el-GR")).thenReturn(null)

            // When
            changeLanguage(languageTags = "el-GR")

            // Then
            assertEquals("Code from Issuer", viewModel.viewState.value.screenTitle)
        }

    private fun changeLanguage(languageTags: String) {
        viewModel.handleEvents(Event.LanguageTagsChanged(languageTags))
        coroutineRule.testScope.runCurrent()
    }

    private companion object {
        const val OFFER_URI =
            "openid-credential-offer://?credential_offer_uri=https%3A%2F%2Fissuer.example"
    }
}