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

package eu.europa.ec.proximityfeature.ui.request

import androidx.lifecycle.ViewModelStore
import eu.europa.ec.commonfeature.ui.request.Effect
import eu.europa.ec.commonfeature.ui.request.Event
import eu.europa.ec.commonfeature.ui.request.RequestBottomSheetContent
import eu.europa.ec.commonfeature.ui.request.model.RequestCombinationUi
import eu.europa.ec.commonfeature.ui.request.model.RequestDataUi
import eu.europa.ec.proximityfeature.interactor.ProximityRequestInteractor
import eu.europa.ec.proximityfeature.interactor.ProximityRequestInteractorPartialState
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testfeature.util.mockedRelyingPartyDomain
import eu.europa.ec.testlogic.extension.runFlowTest
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.serializer.UiSerializer
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class TestProximityRequestViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var interactor: ProximityRequestInteractor

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var uiSerializer: UiSerializer

    private val store = ViewModelStore()

    private lateinit var viewModel: ProximityRequestViewModel

    private lateinit var closeable: AutoCloseable

    /**
     * Starts an empty Koin graph: clearing the view model closes the presentation scope, which it
     * looks up through Koin.
     */
    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        startKoin {}

        whenever(resourceProvider.getString(R.string.request_relying_party_default_name))
            .thenReturn("Relying party")

        viewModel = ProximityRequestViewModel(
            interactor = interactor,
            resourceProvider = resourceProvider,
            uiSerializer = uiSerializer,
            presentationScopeId = mockedScopeId,
        )
        store.put("request", viewModel)
    }

    @After
    fun after() {
        try {
            store.clear()
            coroutineRule.testScope.runCurrent()
        } finally {
            stopKoin()
            closeable.close()
        }
    }

    @Test
    fun `Given a reader that asks for nothing the wallet has, When its request is loaded, Then Share is off`() =
        coroutineRule.runTest {
            // When
            open(response = ProximityRequestInteractorPartialState.NoData(mockedRelyingPartyDomain))

            // Then
            assertEquals(RequestDataUi.NoData, viewModel.viewState.value.requestDataUi)
            assertFalse(viewModel.viewState.value.allowShare)
            verify(interactor).setScopeId(mockedScopeId)
        }

    @Test
    fun `Given a reader that is not trusted, When its request is loaded, Then the session stops and the user is told`() =
        coroutineRule.runTest {
            viewModel.effect.runFlowTest {
                // When
                open(response = ProximityRequestInteractorPartialState.VerifierNotTrusted)

                // Then
                assertEquals(Effect.ShowBottomSheet, awaitItem())
                assertEquals(
                    RequestBottomSheetContent.VerifierNotTrusted,
                    viewModel.viewState.value.sheetContent
                )
                verify(interactor).stopPresentation()
            }
        }

    @Test
    fun `Given a reader that disconnects, When the request is on screen, Then the screen closes`() =
        coroutineRule.runTest {
            viewModel.effect.runFlowTest {
                // When
                open(response = ProximityRequestInteractorPartialState.Disconnect)

                // Then
                assertEquals(Effect.Navigation.Pop, awaitItem())
            }
        }

    @Test
    fun `Given a request on screen, When the screen is removed, Then the session stops`() =
        coroutineRule.runTest {
            // Given
            open(response = ProximityRequestInteractorPartialState.NoData(mockedRelyingPartyDomain))

            // When
            store.clear()

            // Then
            verify(interactor).stopPresentation()
        }

    @Test
    fun `Given a request on screen, When the language changes, Then the names follow and the loading ends`() =
        coroutineRule.runTest {
            // Given
            val combination = RequestCombinationUi(
                documents = emptyList(),
                matches = emptyList(),
                transactionData = null,
            )
            val localizedRequest = RequestDataUi.Single(combination = combination.copy())
            whenever(
                interactor.updateLocalizedNames(
                    request = RequestDataUi.Single(combination),
                    languageTags = "el-GR",
                    claimsAreSelectable = true,
                )
            ).thenReturn(localizedRequest)
            open(
                response = ProximityRequestInteractorPartialState.Success(
                    relyingParty = mockedRelyingPartyDomain,
                    combinationsUi = listOf(combination),
                    claimsAreSelectable = true,
                )
            )

            // When
            viewModel.handleEvents(Event.LanguageTagsChanged("el-GR"))
            val isLoadingMeanwhile = viewModel.viewState.value.isLoading
            coroutineRule.testScope.runCurrent()

            // Then
            assertTrue(isLoadingMeanwhile)
            assertFalse(viewModel.viewState.value.isLoading)
            assertSame(localizedRequest, viewModel.viewState.value.requestDataUi)
        }

    private fun open(response: ProximityRequestInteractorPartialState) {
        whenever(interactor.getRequestDocuments()).thenReturn(flowOf(response))
        viewModel.handleEvents(Event.Init(intentAction = null))
        coroutineRule.testScope.runCurrent()
    }

    private val mockedScopeId = "session"
}
