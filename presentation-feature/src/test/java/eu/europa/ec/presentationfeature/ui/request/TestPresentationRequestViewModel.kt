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

package eu.europa.ec.presentationfeature.ui.request

import android.content.Intent
import androidx.lifecycle.ViewModelStore
import eu.europa.ec.commonfeature.config.PresentationMode
import eu.europa.ec.commonfeature.config.RequestUriConfig
import eu.europa.ec.commonfeature.ui.request.Effect
import eu.europa.ec.commonfeature.ui.request.Event
import eu.europa.ec.commonfeature.ui.request.RequestBottomSheetContent
import eu.europa.ec.commonfeature.ui.request.model.DocumentFormatDomain
import eu.europa.ec.commonfeature.ui.request.model.DocumentPayloadDomain
import eu.europa.ec.commonfeature.ui.request.model.RequestCombinationUi
import eu.europa.ec.commonfeature.ui.request.model.RequestDataUi
import eu.europa.ec.commonfeature.ui.request.model.RequestDocumentItemUi
import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.presentationfeature.interactor.PresentationRequestInteractor
import eu.europa.ec.presentationfeature.interactor.PresentationRequestInteractorPartialState
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testfeature.util.mockedGenericErrorMessage
import eu.europa.ec.testfeature.util.mockedRelyingPartyDomain
import eu.europa.ec.testlogic.extension.runFlowTest
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.wrap.ExpandableListItemUi
import eu.europa.ec.uilogic.navigation.helper.IntentAction
import eu.europa.ec.uilogic.navigation.helper.IntentType
import eu.europa.ec.uilogic.serializer.UiSerializer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class TestPresentationRequestViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var interactor: PresentationRequestInteractor

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var uiSerializer: UiSerializer

    private val store = ViewModelStore()

    private lateinit var viewModel: PresentationRequestViewModel

    private lateinit var closeable: AutoCloseable

    /**
     * Starts an empty Koin graph: clearing the view model closes the presentation scope, which it
     * looks up through Koin.
     */
    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        startKoin {}

        whenever(resourceProvider.genericErrorMessage()).thenReturn(mockedGenericErrorMessage)
        whenever(resourceProvider.getString(R.string.request_relying_party_default_name))
            .thenReturn(mockedDefaultName)
        mockConfig(mode = remoteMode)

        viewModel = PresentationRequestViewModel(
            interactor = interactor,
            resourceProvider = resourceProvider,
            uiSerializer = uiSerializer,
            requestUriConfigRaw = "config",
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
    fun `Given a Digital Credential API request without its intent, When the screen opens, Then the generic error stays and nothing is loaded`() =
        coroutineRule.runTest {
            // Given
            mockConfig(mode = PresentationMode.DcApi(initiatorRoute = mockedInitiatorRoute))

            // When
            viewModel.handleEvents(Event.Init(intentAction = null))
            coroutineRule.testScope.runCurrent()

            // Then
            assertEquals(mockedGenericErrorMessage, viewModel.viewState.value.error?.errorSubTitle)
            assertFalse(viewModel.viewState.value.isLoading)
            verify(interactor, never()).setConfig(any(), anyOrNull())
            verify(interactor, never()).getRequestDocuments()
        }

    @Test
    fun `Given a Digital Credential API request with its intent, When the screen opens, Then the request is loaded`() =
        coroutineRule.runTest {
            // Given
            val mode = PresentationMode.DcApi(initiatorRoute = mockedInitiatorRoute)
            val intentAction = IntentAction(intent = Intent(), type = IntentType.DC_API)
            mockConfig(mode = mode)

            // When
            open(
                response = PresentationRequestInteractorPartialState.NoData(
                    mockedRelyingPartyDomain
                ),
                intentAction = intentAction,
            )

            // Then
            verify(interactor).setConfig(RequestUriConfig(mode), intentAction)
            assertEquals(RequestDataUi.NoData, viewModel.viewState.value.requestDataUi)
            assertNull(viewModel.viewState.value.error)
        }

    @Test
    fun `Given a request that can be answered, When it is loaded, Then its first option is the one to share`() =
        coroutineRule.runTest {
            // Given
            val combination = RequestCombinationUi(
                documents = emptyList(),
                matches = emptyList(),
                transactionData = null,
            )

            // When
            open(
                response = PresentationRequestInteractorPartialState.Success(
                    relyingParty = mockedRelyingPartyDomain,
                    combinationsUi = listOf(combination),
                    claimsAreSelectable = false,
                )
            )

            // Then
            assertEquals(
                RequestDataUi.Single(combination),
                viewModel.viewState.value.requestDataUi
            )
            assertFalse(viewModel.viewState.value.claimsAreSelectable)
            verify(interactor).updateRequestedDocuments(selectedCombination = combination)
        }

    @Test
    fun `Given the wallet declines a request, When it is loaded, Then the reason is shown and Share is off`() =
        coroutineRule.runTest {
            // When
            open(
                response = PresentationRequestInteractorPartialState.Declined(
                    relyingParty = mockedRelyingPartyDomain,
                    reason = mockedReason,
                )
            )

            // Then
            assertEquals(
                RequestDataUi.Declined(mockedReason),
                viewModel.viewState.value.requestDataUi
            )
            assertFalse(viewModel.viewState.value.allowShare)
        }

    @Test
    fun `Given a verifier that is not trusted, When its request is loaded, Then the session stops and closing sends no refusal`() =
        coroutineRule.runTest {
            viewModel.effect.runFlowTest {
                // When
                open(response = PresentationRequestInteractorPartialState.VerifierNotTrusted)

                // Then
                assertEquals(Effect.ShowBottomSheet, awaitItem())
                assertEquals(
                    RequestBottomSheetContent.VerifierNotTrusted,
                    viewModel.viewState.value.sheetContent
                )
                verify(interactor).stopPresentation()

                // When
                viewModel.handleEvents(Event.BottomSheet.FinishedClosing)

                // Then
                assertEquals(Effect.Navigation.Pop, awaitItem())
                verify(interactor, never()).declineRequest()
            }
        }

    @Test
    fun `Given a request that fails, When Try again is pressed, Then it is loaded again`() =
        coroutineRule.runTest {
            // Given
            open(response = PresentationRequestInteractorPartialState.Failure(mockedReason))
            assertEquals(mockedReason, viewModel.viewState.value.error?.errorSubTitle)

            // When
            requireNotNull(viewModel.viewState.value.error?.onRetry).invoke()
            coroutineRule.testScope.runCurrent()

            // Then
            verify(interactor, times(2)).getRequestDocuments()
        }

    @Test
    fun `Given a session that ends, When the request is on screen, Then the screen closes`() =
        coroutineRule.runTest {
            viewModel.effect.runFlowTest {
                // When
                open(response = PresentationRequestInteractorPartialState.Disconnect)

                // Then
                assertEquals(Effect.Navigation.Pop, awaitItem())
            }
        }

    @Test
    fun `Given a request on screen, When the user goes back, Then the request is declined and the screen closes`() =
        coroutineRule.runTest {
            // Given
            open(
                response = PresentationRequestInteractorPartialState.NoData(
                    mockedRelyingPartyDomain
                )
            )

            viewModel.effect.runFlowTest {
                // When
                viewModel.handleEvents(Event.OnBack)

                // Then
                assertEquals(Effect.Navigation.Pop, awaitItem())
                verify(interactor).declineRequest()
            }
        }

    @Test
    fun `Given a request on screen, When the screen is removed without Back, Then the session stops and no refusal is sent`() =
        coroutineRule.runTest {
            // Given
            open(
                response = PresentationRequestInteractorPartialState.NoData(
                    mockedRelyingPartyDomain
                )
            )

            // When
            store.clear()

            // Then
            verify(interactor).stopPresentation()
            verify(interactor, never()).declineRequest()
        }

    @Test
    fun `Given a request on screen, When the language changes, Then Share waits until the names have followed`() =
        coroutineRule.runTest {
            // Given
            val names = CompletableDeferred<RequestDataUi>()
            whenever(interactor.updateLocalizedNames(any(), eq("el-GR"), eq(false)))
                .doSuspendableAnswer { names.await() }
            openRequest(englishCombination)

            viewModel.effect.runFlowTest {
                // When
                changeLanguage(languageTags = "el-GR")
                viewModel.handleEvents(Event.StickyButtonPressed)
                coroutineRule.testScope.runCurrent()

                // Then
                assertTrue(viewModel.viewState.value.isLoading)
                expectNoEvents()

                // When
                names.complete(RequestDataUi.Single(greekCombination))
                coroutineRule.testScope.runCurrent()

                // Then
                assertFalse(viewModel.viewState.value.isLoading)
                assertEquals(
                    RequestDataUi.Single(greekCombination),
                    viewModel.viewState.value.requestDataUi
                )
            }
        }

    @Test
    fun `Given names being resolved, When another option is chosen, Then the names are resolved again and the choice stays`() =
        coroutineRule.runTest {
            // Given
            val lateNames = CompletableDeferred<RequestDataUi>()
            val firstChoice = RequestDataUi.Multiple(
                combinations = listOf(englishCombination, otherCombination),
                selectedIndex = 0,
            )
            val secondChoice = firstChoice.copy(selectedIndex = 1)
            val localizedChoice = secondChoice.copy(
                combinations = listOf(greekCombination, otherCombination),
            )
            whenever(interactor.updateLocalizedNames(firstChoice, "el-GR", false))
                .doSuspendableAnswer { lateNames.await() }
            whenever(interactor.updateLocalizedNames(secondChoice, "el-GR", false))
                .thenReturn(localizedChoice)
            openRequest(englishCombination, otherCombination)
            changeLanguage(languageTags = "el-GR")

            // When
            viewModel.handleEvents(Event.CombinationSelected(index = 1))
            lateNames.complete(firstChoice)
            coroutineRule.testScope.runCurrent()

            // Then
            assertEquals(localizedChoice, viewModel.viewState.value.requestDataUi)
            assertFalse(viewModel.viewState.value.isLoading)
        }

    @Test
    fun `Given names being resolved, When the language changes again, Then only the last language is shown`() =
        coroutineRule.runTest {
            // Given
            val lateNames = CompletableDeferred<RequestDataUi>()
            val lastNames = CompletableDeferred<RequestDataUi>()
            whenever(interactor.updateLocalizedNames(any(), eq("el-GR"), eq(false)))
                .doSuspendableAnswer { lateNames.await() }
            whenever(interactor.updateLocalizedNames(any(), eq("en-GB"), eq(false)))
                .doSuspendableAnswer { lastNames.await() }
            openRequest(englishCombination)
            changeLanguage(languageTags = "el-GR")

            // When
            changeLanguage(languageTags = "en-GB")
            lateNames.complete(RequestDataUi.Single(greekCombination))
            coroutineRule.testScope.runCurrent()
            val isLoadingAfterLateNames = viewModel.viewState.value.isLoading
            lastNames.complete(RequestDataUi.Single(englishCombination))
            coroutineRule.testScope.runCurrent()

            // Then
            assertTrue(isLoadingAfterLateNames)
            assertEquals(
                RequestDataUi.Single(englishCombination),
                viewModel.viewState.value.requestDataUi
            )
            assertFalse(viewModel.viewState.value.isLoading)
        }

    @Test
    fun `Given names being resolved, When the request is loaded again, Then the late names do not end its loading`() =
        coroutineRule.runTest {
            // Given
            val lateNames = CompletableDeferred<RequestDataUi>()
            whenever(interactor.updateLocalizedNames(any(), eq("el-GR"), eq(false)))
                .doSuspendableAnswer { lateNames.await() }
            openRequest(englishCombination)
            changeLanguage(languageTags = "el-GR")
            whenever(interactor.getRequestDocuments()).thenReturn(MutableSharedFlow())

            // When
            viewModel.handleEvents(Event.DoWork)
            lateNames.complete(RequestDataUi.Single(greekCombination))
            coroutineRule.testScope.runCurrent()

            // Then
            assertTrue(viewModel.viewState.value.isLoading)
            assertEquals(RequestDataUi.Initial, viewModel.viewState.value.requestDataUi)
        }

    private fun openRequest(vararg combinations: RequestCombinationUi) {
        open(
            response = PresentationRequestInteractorPartialState.Success(
                relyingParty = mockedRelyingPartyDomain,
                combinationsUi = combinations.toList(),
                claimsAreSelectable = false,
            )
        )
    }

    private fun changeLanguage(languageTags: String) {
        viewModel.handleEvents(Event.LanguageTagsChanged(languageTags))
        coroutineRule.testScope.runCurrent()
    }

    private fun combination(documentName: String, documentId: String = "pid") =
        RequestCombinationUi(
            documents = listOf(
                RequestDocumentItemUi(
                    domainPayload = DocumentPayloadDomain(
                        docName = LocalizedLabel(documentName),
                        docId = documentId,
                        docFormatDomain = DocumentFormatDomain.MsoMdoc,
                        docClaimsDomain = emptyList(),
                        queryId = "query",
                    ),
                    headerUi = ExpandableListItemUi.NestedListItem(
                        header = ListItemDataUi(
                            itemId = documentId,
                            mainContentData = ListItemMainContentDataUi.Text(text = documentName),
                        ),
                        nestedItems = emptyList(),
                        isExpanded = false,
                    ),
                    userImageItemIds = emptySet(),
                    isChosen = null,
                )
            ),
            matches = emptyList(),
            transactionData = null,
        )

    private val englishCombination = combination(documentName = "Identity card")
    private val greekCombination = combination(documentName = "Ταυτότητα")
    private val otherCombination = combination(documentName = "Passport", documentId = "passport")

    private fun mockConfig(mode: PresentationMode) {
        whenever(
            uiSerializer.fromBase64(
                "config",
                RequestUriConfig::class.java,
                RequestUriConfig.Parser
            )
        ).thenReturn(RequestUriConfig(mode))
    }

    private fun open(
        response: PresentationRequestInteractorPartialState,
        intentAction: IntentAction? = null,
    ) {
        whenever(interactor.getRequestDocuments()).thenReturn(flowOf(response))
        viewModel.handleEvents(Event.Init(intentAction = intentAction))
        coroutineRule.testScope.runCurrent()
    }

    private val mockedInitiatorRoute = "DASHBOARD"
    private val mockedDefaultName = "Relying party"
    private val mockedReason = "The request cannot be shown"

    private val remoteMode = PresentationMode.OpenId4Vp(
        uri = "eudi-openid4vp://verifier.example",
        initiatorRoute = mockedInitiatorRoute,
    )
}
