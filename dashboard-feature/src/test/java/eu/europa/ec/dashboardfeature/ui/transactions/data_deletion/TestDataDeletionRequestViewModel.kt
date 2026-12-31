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

package eu.europa.ec.dashboardfeature.ui.transactions.data_deletion

import androidx.lifecycle.ViewModelStore
import eu.europa.ec.corelogic.controller.RecordTransactionPartialState
import eu.europa.ec.corelogic.model.CommunicationMethodDomain
import eu.europa.ec.dashboardfeature.interactor.TransactionDetailsInteractor
import eu.europa.ec.dashboardfeature.interactor.TransactionDetailsInteractorDataDeletionPartialState
import eu.europa.ec.dashboardfeature.interactor.TransactionDetailsInteractorDataProtectionPartialState
import eu.europa.ec.dashboardfeature.ui.transactions.data_deletion.model.DataDeletionRequestUi
import eu.europa.ec.dashboardfeature.ui.transactions.detail.model.PendingTransactionActionUi
import eu.europa.ec.dashboardfeature.ui.transactions.detail.model.TransactionDataProtectionAction
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.extension.toFlow
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class TestDataDeletionRequestViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var interactor: TransactionDetailsInteractor

    @Mock
    private lateinit var resources: ResourceProvider

    private val store = ViewModelStore()

    private val effects = mutableListOf<Effect>()

    private lateinit var viewModel: DataDeletionRequestViewModel

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(resources.getString(R.string.transaction_details_action_open_failed))
            .thenReturn(OPEN_FAILED)
        whenever(resources.getString(R.string.transaction_details_action_save_failed))
            .thenReturn(SAVE_FAILED)
        whenever(interactor.getDataDeletionRequest(TRANSACTION_ID)).thenReturn(
            TransactionDetailsInteractorDataDeletionPartialState.Success(
                mockedDataDeletionRequest
            ).toFlow()
        )
        whenever(interactor.prepareDataProtectionAction(any(), any(), any())).thenReturn(
            TransactionDetailsInteractorDataProtectionPartialState.Success(mockedPendingAction)
                .toFlow()
        )
        whenever(interactor.recordDataProtectionAction(any()))
            .thenReturn(RecordTransactionPartialState.Success.toFlow())
        viewModel = DataDeletionRequestViewModel(
            interactor = interactor,
            resourceProvider = resources,
            transactionId = TRANSACTION_ID,
        )
        store.put("data_deletion", viewModel)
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
    fun `Given a recorded presentation, When the screen opens, Then its data deletion request is shown`() =
        coroutineRule.runTest {
            // When
            handle(Event.Init)

            // Then
            assertEquals(mockedDataDeletionRequest, viewModel.viewState.value.request)
            assertFalse(viewModel.viewState.value.isLoading)
        }

    @Test
    fun `Given a data deletion request that cannot be read, When the user retries, Then it is read again`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getDataDeletionRequest(TRANSACTION_ID)).thenReturn(
                TransactionDetailsInteractorDataDeletionPartialState.Failure("Not found").toFlow(),
                TransactionDetailsInteractorDataDeletionPartialState.Success(
                    mockedDataDeletionRequest
                ).toFlow(),
            )
            handle(Event.Init)
            val error = requireNotNull(viewModel.viewState.value.error)
            assertEquals("Not found", error.errorSubTitle)

            // When
            requireNotNull(error.onRetry).invoke()
            runCurrent()

            // Then
            assertNull(viewModel.viewState.value.error)
            assertEquals(mockedDataDeletionRequest, viewModel.viewState.value.request)
        }

    @Test
    fun `Given a contact page, When the user taps twice, Then it opens once`() =
        coroutineRule.runTest {
            // Given
            handle(Event.Init)

            // When
            handle(Event.Continue)
            handle(Event.Continue)

            // Then
            verify(interactor).prepareDataProtectionAction(
                transactionId = TRANSACTION_ID,
                action = TransactionDataProtectionAction.RequestDataDeletion,
                contactUrl = CONTACT_URL,
            )
            assertEquals(
                listOf<Effect>(Effect.OpenChannel(actionId = ACTION_ID, url = LAUNCH_URL)),
                effects
            )
        }

    @Test
    fun `Given the contact page opened, When the screen hears of it twice, Then the request is recorded once and the screen closes`() =
        coroutineRule.runTest {
            // Given
            val recorded = argumentCaptor<PendingTransactionActionUi>()
            openContactPage()

            // When
            handle(Event.ChannelOpened(actionId = ACTION_ID, opened = true))
            handle(Event.ChannelOpened(actionId = ACTION_ID, opened = true))

            // Then
            verify(interactor).recordDataProtectionAction(recorded.capture())
            assertNotNull(recorded.firstValue.launchedAt)
            assertEquals(
                mockedPendingAction,
                recorded.firstValue.copy(launchedAt = null)
            )
            assertEquals(listOf<Effect>(Effect.Pop), effects)
        }

    @Test
    fun `Given the contact page of one request, When another request reports, Then nothing is recorded`() =
        coroutineRule.runTest {
            // Given
            openContactPage()

            // When
            handle(Event.ChannelOpened(actionId = "another", opened = true))

            // Then
            verify(interactor, never()).recordDataProtectionAction(any())
            assertTrue(effects.isEmpty())
        }

    @Test
    fun `Given a contact page that does not open, When the user retries, Then nothing is recorded and it opens again`() =
        coroutineRule.runTest {
            // Given
            openContactPage()
            handle(Event.ChannelOpened(actionId = ACTION_ID, opened = false))
            val error = requireNotNull(viewModel.viewState.value.error)
            assertEquals(OPEN_FAILED, error.errorSubTitle)

            // When
            requireNotNull(error.onRetry).invoke()
            runCurrent()

            // Then
            verify(interactor, never()).recordDataProtectionAction(any())
            verify(interactor, times(2)).prepareDataProtectionAction(
                transactionId = TRANSACTION_ID,
                action = TransactionDataProtectionAction.RequestDataDeletion,
                contactUrl = CONTACT_URL,
            )
            assertEquals(
                listOf<Effect>(Effect.OpenChannel(actionId = ACTION_ID, url = LAUNCH_URL)),
                effects
            )
        }

    /**
     * 1. The contact page opens, but the history cannot record it.
     * 2. The user retries.
     *
     * Expected result:
     * The same request is recorded with the time it was first opened, and the page does not open
     * again.
     */
    @Test
    fun `Given a request that was not recorded, When the user retries, Then only the recording is repeated`() =
        coroutineRule.runTest {
            // Given
            val recorded = argumentCaptor<PendingTransactionActionUi>()
            whenever(interactor.recordDataProtectionAction(any())).thenReturn(
                RecordTransactionPartialState.Failure("Database").toFlow(),
                RecordTransactionPartialState.Success.toFlow(),
            )
            openContactPage()
            handle(Event.ChannelOpened(actionId = ACTION_ID, opened = true))
            val error = requireNotNull(viewModel.viewState.value.error)
            assertEquals(SAVE_FAILED, error.errorSubTitle)

            // When
            requireNotNull(error.onRetry).invoke()
            runCurrent()

            // Then
            verify(interactor, times(2)).recordDataProtectionAction(recorded.capture())
            assertEquals(recorded.firstValue, recorded.secondValue)
            verify(interactor).prepareDataProtectionAction(any(), any(), any())
            assertEquals(listOf<Effect>(Effect.Pop), effects)
        }

    @Test
    fun `Given the contact page is opening, When the user goes back, Then the screen stays`() =
        coroutineRule.runTest {
            // Given
            openContactPage()

            // When
            handle(Event.Pop)

            // Then
            assertTrue(effects.isEmpty())
        }

    @Test
    fun `Given nothing is under way, When the user goes back, Then the screen closes`() =
        coroutineRule.runTest {
            // Given
            handle(Event.Init)

            // When
            handle(Event.Pop)

            // Then
            assertEquals(listOf<Effect>(Effect.Pop), effects)
        }

    /** Asks for the contact page and forgets the effect that opens it. */
    private fun openContactPage() {
        handle(Event.Init)
        handle(Event.Continue)
        effects.clear()
    }

    private fun handle(event: Event) {
        viewModel.handleEvents(event)
        runCurrent()
    }

    private fun runCurrent() = coroutineRule.testScope.runCurrent()

    private val mockedDataDeletionRequest = DataDeletionRequestUi(
        description = "Description",
        responsibility = "Responsibility",
        retentionNotice = "Retention",
        buttonText = "Continue",
        contactUrl = CONTACT_URL,
    )

    private val mockedPendingAction = PendingTransactionActionUi(
        id = ACTION_ID,
        presentation = mock(),
        action = TransactionDataProtectionAction.RequestDataDeletion,
        contactUrl = CONTACT_URL,
        launchUrl = LAUNCH_URL,
        communicationMethod = CommunicationMethodDomain.Website,
        authority = null,
        launchedAt = null,
    )

    private companion object {
        const val TRANSACTION_ID = "transactionId"
        const val ACTION_ID = "actionId"
        const val CONTACT_URL = "https://verifier.example/contact"
        const val LAUNCH_URL = "https://verifier.example/contact?opened"
        const val OPEN_FAILED = "The page could not be opened"
        const val SAVE_FAILED = "The request could not be saved"
    }
}
