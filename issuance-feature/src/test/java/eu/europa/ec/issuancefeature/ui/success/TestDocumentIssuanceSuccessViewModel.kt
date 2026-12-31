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

package eu.europa.ec.issuancefeature.ui.success

import androidx.lifecycle.ViewModelStore
import eu.europa.ec.commonfeature.config.IssuanceSuccessUiConfig
import eu.europa.ec.commonfeature.ui.document_success.Effect
import eu.europa.ec.commonfeature.ui.document_success.Event
import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.issuancefeature.interactor.DocumentIssuanceSuccessInteractor
import eu.europa.ec.issuancefeature.interactor.DocumentIssuanceSuccessInteractorGetUiItemsPartialState
import eu.europa.ec.testfeature.util.mockedDocumentSuccessHeaderConfig
import eu.europa.ec.testfeature.util.mockedDocumentSuccessItemUi
import eu.europa.ec.testfeature.util.mockedPidId
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.extension.toFlow
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.config.ConfigNavigation
import eu.europa.ec.uilogic.config.NavigationType
import eu.europa.ec.uilogic.navigation.DashboardScreens
import eu.europa.ec.uilogic.serializer.UiSerializer
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever

class TestDocumentIssuanceSuccessViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var interactor: DocumentIssuanceSuccessInteractor

    @Mock
    private lateinit var uiSerializer: UiSerializer

    private val store = ViewModelStore()

    private val effects = mutableListOf<Effect>()

    private lateinit var viewModel: DocumentIssuanceSuccessViewModel

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        mockConfig(mockedConfig)
        viewModel = DocumentIssuanceSuccessViewModel(
            interactor = interactor,
            uiSerializer = uiSerializer,
            issuanceSuccessSerializedConfig = SERIALIZED_CONFIG,
        )
        store.put("success", viewModel)
        coroutineRule.testScope.backgroundScope.launch { viewModel.effect.toList(effects) }
    }

    @After
    fun after() {
        try {
            store.clear()
            runCurrent()
        } finally {
            closeable.close()
        }
    }

    /**
     * 1. One document was issued and another was not. The screen shows both facts.
     * 2. The user opens the document, and the language of the device changes.
     *
     * Expected result:
     * The texts are read again and the document stays open.
     */
    @Test
    fun `Given an issued document and one that was not, When the language changes, Then the warning is shown and the open document stays open`() =
        coroutineRule.runTest {
            // Given
            whenever(
                interactor.getUiItems(
                    documentIds = mockedConfig.documentIds,
                    notIssuedDocuments = mockedConfig.notIssuedDocuments,
                )
            ).thenReturn(success(warningText = "Not issued"), success(warningText = "Not issued 2"))
            handle(Event.DoWork(languageTags = "en"))
            handle(Event.ExpandOrCollapseSuccessDocumentItem(itemId = mockedPidId))

            // When
            handle(Event.DoWork(languageTags = "el"))

            // Then
            val state = viewModel.viewState.value
            assertEquals(mockedDocumentSuccessHeaderConfig, state.headerConfig)
            assertEquals("Banner", state.bannerText)
            assertEquals("Not issued 2", state.warningText)
            assertTrue(state.items.single().isExpanded)
            assertFalse(state.isLoading)
        }

    @Test
    fun `Given documents that cannot be read, When the screen loads, Then loading ends`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getUiItems(any(), any())).thenReturn(
                DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Failed("Error").toFlow()
            )

            // When
            handle(Event.DoWork(languageTags = "en"))

            // Then
            assertFalse(viewModel.viewState.value.isLoading)
            assertTrue(viewModel.viewState.value.items.isEmpty())
        }

    @Test
    fun `Given the navigation of the configuration, When the user continues, Then it is followed`() =
        coroutineRule.runTest {
            // When
            handle(Event.StickyButtonPressed)

            // Then
            assertEquals(
                listOf<Effect>(
                    Effect.Navigation.PopBackStackUpTo(
                        screenRoute = DashboardScreens.Dashboard.screenRoute,
                        inclusive = false,
                    )
                ),
                effects
            )
        }

    @Test
    fun `Given a missing configuration, When the screen loads, Then it fails`() {
        // Given
        mockConfig(null)

        // When
        val failure = assertThrows(RuntimeException::class.java) {
            viewModel.handleEvents(Event.DoWork(languageTags = "en"))
        }

        // Then
        assertEquals("IssuanceSuccessUiConfig:: is Missing or invalid", failure.message)
    }

    private fun mockConfig(config: IssuanceSuccessUiConfig?) {
        whenever(
            uiSerializer.fromBase64(
                payload = SERIALIZED_CONFIG,
                model = IssuanceSuccessUiConfig::class.java,
                parser = IssuanceSuccessUiConfig.Parser,
            )
        ).thenReturn(config)
    }

    private fun success(warningText: String) =
        DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success(
            documentsUi = listOf(mockedDocumentSuccessItemUi),
            headerConfig = mockedDocumentSuccessHeaderConfig,
            bannerText = "Banner",
            warningText = warningText,
        ).toFlow()

    private fun handle(event: Event) {
        viewModel.handleEvents(event)
        runCurrent()
    }

    private fun runCurrent() = coroutineRule.testScope.runCurrent()

    private val mockedConfig = IssuanceSuccessUiConfig(
        documentIds = listOf(mockedPidId),
        onSuccessNavigation = ConfigNavigation(
            navigationType = NavigationType.PopTo(DashboardScreens.Dashboard),
        ),
        notIssuedDocuments = listOf(LocalizedLabel("mDL")),
    )

    private companion object {
        const val SERIALIZED_CONFIG = "config"
    }
}
