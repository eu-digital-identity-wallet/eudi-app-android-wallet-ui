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

package eu.europa.ec.dashboardfeature.ui.transactions.history

import androidx.lifecycle.ViewModelStore
import eu.europa.ec.dashboardfeature.interactor.TransactionHistoryInteractor
import eu.europa.ec.dashboardfeature.interactor.TransactionHistoryInteractorPartialState
import eu.europa.ec.dashboardfeature.ui.transactions.detail.model.TransactionDataProtectionAction
import eu.europa.ec.dashboardfeature.ui.transactions.history.model.TransactionHistoryUi
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class TestTransactionHistoryViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var interactor: TransactionHistoryInteractor

    private val store = ViewModelStore()

    private val responses = MutableSharedFlow<TransactionHistoryInteractorPartialState>()

    private val effects = mutableListOf<Effect>()

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(interactor.observeHistory(any(), any())).thenReturn(responses)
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
    fun `Given a link without a known action or presentation, When the screen opens, Then it closes and reads nothing`() =
        coroutineRule.runTest {
            // Given
            val viewModels = listOf(
                viewModel(actionType = "Unknown"),
                viewModel(transactionId = " "),
            )

            // When
            viewModels.forEach { viewModel -> viewModel.handleEvents(Event.Init) }
            runCurrent()

            // Then
            assertEquals(listOf<Effect>(Effect.Pop, Effect.Pop), effects)
            verify(interactor, never()).observeHistory(any(), any())
        }

    @Test
    fun `Given the reports of a presentation, When they change, Then the latest are shown`() =
        coroutineRule.runTest {
            // Given
            val viewModel = viewModel()
            viewModel.handleEvents(Event.Init)
            runCurrent()

            // When
            emit(TransactionHistoryInteractorPartialState.Loading)
            val wasLoading = viewModel.viewState.value.isLoading
            emit(TransactionHistoryInteractorPartialState.Success(history("One request")))
            emit(TransactionHistoryInteractorPartialState.Success(history("Two requests")))

            // Then
            assertTrue(wasLoading)
            assertFalse(viewModel.viewState.value.isLoading)
            assertEquals(history("Two requests"), viewModel.viewState.value.history)
            verify(interactor).observeHistory(
                presentationId = TRANSACTION_ID,
                action = TransactionDataProtectionAction.RequestDataDeletion,
            )
        }

    @Test
    fun `Given a presentation deleted meanwhile, When the screen learns of it, Then it returns to the dashboard and stops listening`() =
        coroutineRule.runTest {
            // Given
            val viewModel = viewModel()
            viewModel.handleEvents(Event.Init)
            runCurrent()
            emit(TransactionHistoryInteractorPartialState.Success(history("One request")))

            // When
            emit(TransactionHistoryInteractorPartialState.ParentNotFound)
            emit(TransactionHistoryInteractorPartialState.Success(history("One request")))

            // Then
            assertEquals(listOf<Effect>(Effect.PopToDashboard), effects)
            assertNull(viewModel.viewState.value.history)
            assertEquals(0, responses.subscriptionCount.value)
        }

    @Test
    fun `Given a history that cannot be read, When the user retries, Then it is read again`() =
        coroutineRule.runTest {
            // Given
            val viewModel = viewModel()
            viewModel.handleEvents(Event.Init)
            runCurrent()
            emit(TransactionHistoryInteractorPartialState.Failure("Database"))
            val error = requireNotNull(viewModel.viewState.value.error)
            assertEquals("Database", error.errorSubTitle)

            // When
            requireNotNull(error.onRetry).invoke()
            runCurrent()
            emit(TransactionHistoryInteractorPartialState.Success(history("One request")))

            // Then
            verify(interactor, times(2)).observeHistory(any(), any())
            assertEquals(1, responses.subscriptionCount.value)
            assertNull(viewModel.viewState.value.error)
            assertEquals(history("One request"), viewModel.viewState.value.history)
        }

    @Test
    fun `Given an open history, When the user goes back, Then the screen closes and stops listening`() =
        coroutineRule.runTest {
            // Given
            val viewModel = viewModel()
            viewModel.handleEvents(Event.Init)
            runCurrent()

            // When
            viewModel.handleEvents(Event.Pop)
            runCurrent()

            // Then
            assertEquals(listOf<Effect>(Effect.Pop), effects)
            assertEquals(0, responses.subscriptionCount.value)
        }

    private fun viewModel(
        transactionId: String = TRANSACTION_ID,
        actionType: String = TransactionDataProtectionAction.RequestDataDeletion.name,
    ): TransactionHistoryViewModel {
        val viewModel = TransactionHistoryViewModel(
            interactor = interactor,
            transactionId = transactionId,
            actionType = actionType,
        )
        store.put("$transactionId $actionType", viewModel)
        coroutineRule.testScope.backgroundScope.launch { viewModel.effect.toList(effects) }
        return viewModel
    }

    private suspend fun emit(response: TransactionHistoryInteractorPartialState) {
        responses.emit(response)
        runCurrent()
    }

    private fun runCurrent() = coroutineRule.testScope.runCurrent()

    private fun history(title: String) = TransactionHistoryUi(
        title = title,
        disclaimer = "Disclaimer",
        authority = null,
        introduction = "Introduction",
        items = emptyList(),
    )

    private companion object {
        const val TRANSACTION_ID = "transactionId"
    }
}
