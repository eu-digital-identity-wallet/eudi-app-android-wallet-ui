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

package eu.europa.ec.proximityfeature.ui.success

import androidx.lifecycle.ViewModelStore
import eu.europa.ec.commonfeature.ui.document_success.Effect
import eu.europa.ec.commonfeature.ui.document_success.Event
import eu.europa.ec.proximityfeature.interactor.ProximitySuccessInteractor
import eu.europa.ec.proximityfeature.interactor.ProximitySuccessInteractorGetUiItemsPartialState
import eu.europa.ec.testfeature.util.mockedDocumentSuccessHeaderConfig
import eu.europa.ec.testfeature.util.mockedDocumentSuccessItemUi
import eu.europa.ec.testfeature.util.mockedPidId
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.extension.toFlow
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.navigation.DashboardScreens
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class TestProximitySuccessViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var interactor: ProximitySuccessInteractor

    private val store = ViewModelStore()

    private val effects = mutableListOf<Effect>()

    private lateinit var viewModel: ProximitySuccessViewModel

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        viewModel = ProximitySuccessViewModel(
            interactor = interactor,
            presentationScopeId = SCOPE_ID,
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

    @Test
    fun `Given an open document, When the language changes, Then the documents of this session are read again and it stays open`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getUiItems())
                .thenReturn(success(bannerText = "Shared"), success(bannerText = "Shared 2"))
            handle(Event.DoWork(languageTags = "en"))
            handle(Event.ExpandOrCollapseSuccessDocumentItem(itemId = mockedPidId))

            // When
            handle(Event.DoWork(languageTags = "el"))

            // Then
            val state = viewModel.viewState.value
            assertEquals(mockedDocumentSuccessHeaderConfig, state.headerConfig)
            assertEquals("Shared 2", state.bannerText)
            assertTrue(state.items.single().isExpanded)
            assertFalse(state.isLoading)
            inOrder(interactor) {
                verify(interactor).setScopeId(SCOPE_ID)
                verify(interactor).getUiItems()
            }
        }

    @Test
    fun `Given documents that cannot be read, When the screen loads, Then loading ends`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getUiItems())
                .thenReturn(
                    ProximitySuccessInteractorGetUiItemsPartialState.Failed("Error").toFlow()
                )

            // When
            handle(Event.DoWork(languageTags = "en"))

            // Then
            assertFalse(viewModel.viewState.value.isLoading)
            assertTrue(viewModel.viewState.value.items.isEmpty())
        }

    @Test
    fun `Given the documents were shared, When the user continues, Then the dashboard comes back`() =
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
    fun `Given the screen is shown, When it closes for good, Then the session ends`() {
        // Given
        verify(interactor, never()).stopPresentation()

        // When
        store.clear()

        // Then
        verify(interactor).stopPresentation()
    }

    private fun success(bannerText: String) =
        ProximitySuccessInteractorGetUiItemsPartialState.Success(
            documentsUi = listOf(mockedDocumentSuccessItemUi),
            headerConfig = mockedDocumentSuccessHeaderConfig,
            bannerText = bannerText,
        ).toFlow()

    private fun handle(event: Event) {
        viewModel.handleEvents(event)
        runCurrent()
    }

    private fun runCurrent() = coroutineRule.testScope.runCurrent()

    private companion object {
        const val SCOPE_ID = "scopeId"
    }
}
