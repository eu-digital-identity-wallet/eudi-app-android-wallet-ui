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

package eu.europa.ec.dashboardfeature.ui.transactions.detail

import androidx.lifecycle.ViewModelStore
import eu.europa.ec.dashboardfeature.interactor.TransactionDetailsInteractor
import eu.europa.ec.dashboardfeature.interactor.TransactionDetailsInteractorDeleteTransactionPartialState
import eu.europa.ec.dashboardfeature.interactor.TransactionDetailsInteractorPartialState
import eu.europa.ec.dashboardfeature.ui.transactions.detail.model.PresentationActionCountsUiState
import eu.europa.ec.dashboardfeature.ui.transactions.detail.model.TransactionContactUi
import eu.europa.ec.dashboardfeature.ui.transactions.detail.model.TransactionDataProtectionAction
import eu.europa.ec.dashboardfeature.ui.transactions.detail.model.TransactionDetailsBodyUi
import eu.europa.ec.dashboardfeature.ui.transactions.detail.model.TransactionDetailsCardUi
import eu.europa.ec.dashboardfeature.ui.transactions.detail.model.TransactionDetailsGroupUi
import eu.europa.ec.dashboardfeature.ui.transactions.detail.model.TransactionDetailsMetadataUi
import eu.europa.ec.dashboardfeature.ui.transactions.detail.model.TransactionDetailsSectionUi
import eu.europa.ec.dashboardfeature.ui.transactions.detail.model.TransactionDetailsUi
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.extension.toFlow
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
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
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TestTransactionDetailsViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var interactor: TransactionDetailsInteractor

    @Mock
    private lateinit var resources: ResourceProvider

    private val store = ViewModelStore()

    private val actionCounts = MutableSharedFlow<PresentationActionCountsUiState>()

    private val effects = mutableListOf<Effect>()

    private lateinit var viewModel: TransactionDetailsViewModel

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(resources.getString(any())).thenReturn("Transaction")
        whenever(interactor.observePresentationActionCounts(any())).thenReturn(actionCounts)
        whenever(interactor.deleteTransaction(any())).thenReturn(
            TransactionDetailsInteractorDeleteTransactionPartialState.Success.toFlow()
        )
        mockDetails(details())
        viewModel = TransactionDetailsViewModel(
            interactor = interactor,
            resourceProvider = resources,
            transactionId = TRANSACTION_ID,
        )
        store.put("details", viewModel)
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
    fun `Given a transaction that cannot be read, When the user retries, Then it is read again`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getTransactionDetails(TRANSACTION_ID)).thenReturn(
                TransactionDetailsInteractorPartialState.Failure("Not found").toFlow(),
                TransactionDetailsInteractorPartialState.Success(details()).toFlow(),
            )
            handle(Event.Init)
            val error = requireNotNull(viewModel.viewState.value.error)
            assertEquals("Not found", error.errorSubTitle)

            // When
            requireNotNull(error.onRetry).invoke()
            runCurrent()

            // Then
            assertNull(viewModel.viewState.value.error)
            assertEquals(
                TRANSACTION_ID,
                viewModel.viewState.value.transactionDetailsUi?.transactionId
            )
        }

    @Test
    fun `Given open groups and an open card, When the same transaction is read again, Then they stay open`() =
        coroutineRule.runTest {
            // Given
            handle(Event.Init)
            handle(Event.ExpandOrCollapseGroupItem(GROUP_ID))
            handle(Event.ExpandOrCollapseCard)

            // When
            handle(Event.Init)

            // Then
            assertEquals(setOf(GROUP_ID), viewModel.viewState.value.expandedGroupIds)
            assertEquals(AppIcons.KeyboardArrowUp, groupIcon())
            assertTrue(viewModel.viewState.value.isCardExpanded)
        }

    @Test
    fun `Given an open group, When it is tapped again, Then it closes`() =
        coroutineRule.runTest {
            // Given
            handle(Event.Init)
            handle(Event.ExpandOrCollapseGroupItem(GROUP_ID))

            // When
            handle(Event.ExpandOrCollapseGroupItem(GROUP_ID))

            // Then
            assertTrue(viewModel.viewState.value.expandedGroupIds.isEmpty())
            assertEquals(AppIcons.KeyboardArrowDown, groupIcon())
        }

    @Test
    fun `Given a card without more to show, When it is tapped, Then it stays closed`() =
        coroutineRule.runTest {
            // Given
            mockDetails(details(metadata = emptyList()))
            handle(Event.Init)

            // When
            handle(Event.ExpandOrCollapseCard)

            // Then
            assertFalse(viewModel.viewState.value.isCardExpanded)
        }

    @Test
    fun `Given a presentation, When its number of requests changes, Then the new number is shown`() =
        coroutineRule.runTest {
            // Given
            val counts = PresentationActionCountsUiState.Content(
                dataDeletionRequests = 2,
                dpaReports = 1,
            )
            handle(Event.Init)

            // When
            emitCounts(counts)

            // Then
            assertEquals(counts, presentation().actionCounts)
        }

    @Test
    fun `Given the number of requests cannot be read, When the user retries, Then it is read again by one listener`() =
        coroutineRule.runTest {
            // Given
            handle(Event.Init)
            emitCounts(PresentationActionCountsUiState.Failure("Database"))

            // When
            handle(Event.RetryPresentationActionCounts)

            // Then
            verify(interactor, times(2)).observePresentationActionCounts(TRANSACTION_ID)
            assertEquals(1, actionCounts.subscriptionCount.value)
        }

    @Test
    fun `Given a transaction that is not a presentation, When it is shown, Then no requests are counted`() =
        coroutineRule.runTest {
            // Given
            mockDetails(details(body = TransactionDetailsBodyUi.Issuance(credentials = null)))

            // When
            handle(Event.Init)

            // Then
            verify(interactor, never()).observePresentationActionCounts(any())
        }

    @Test
    fun `Given the transaction is not loaded, When delete is tapped, Then no confirmation opens`() =
        coroutineRule.runTest {
            // When
            handle(Event.DeletePressed)

            // Then
            assertTrue(effects.isEmpty())
        }

    @Test
    fun `Given the confirmation, When the user confirms twice, Then the entry is deleted once and the screen closes`() =
        coroutineRule.runTest {
            // Given
            openDeleteConfirmation()

            // When
            handle(Event.BottomSheet.Delete.PrimaryButtonPressed)
            handle(Event.BottomSheet.Delete.PrimaryButtonPressed)

            // Then
            verify(interactor).deleteTransaction(TRANSACTION_ID)
            assertEquals(
                listOf(Effect.CloseBottomSheet, Effect.Navigation.Pop),
                effects
            )
        }

    @Test
    fun `Given the confirmation, When the user cancels, Then the entry stays`() =
        coroutineRule.runTest {
            // Given
            openDeleteConfirmation()

            // When
            handle(Event.BottomSheet.Delete.SecondaryButtonPressed)

            // Then
            verify(interactor, never()).deleteTransaction(any())
            assertEquals(listOf<Effect>(Effect.CloseBottomSheet), effects)
        }

    @Test
    fun `Given no confirmation is open, When a confirmation arrives, Then the entry stays`() =
        coroutineRule.runTest {
            // Given
            handle(Event.Init)

            // When
            handle(Event.BottomSheet.Delete.PrimaryButtonPressed)

            // Then
            verify(interactor, never()).deleteTransaction(any())
        }

    @Test
    fun `Given an entry that is not deleted, When the user retries, Then the confirmation opens again`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.deleteTransaction(TRANSACTION_ID)).thenReturn(
                TransactionDetailsInteractorDeleteTransactionPartialState.Failure(
                    "Database"
                ).toFlow()
            )
            openDeleteConfirmation()
            handle(Event.BottomSheet.Delete.PrimaryButtonPressed)
            handle(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))
            effects.clear()
            val error = requireNotNull(viewModel.viewState.value.error)
            assertEquals("Database", error.errorSubTitle)
            assertFalse(viewModel.viewState.value.isDeleting)

            // When
            requireNotNull(error.onRetry).invoke()
            runCurrent()

            // Then
            assertEquals(listOf<Effect>(Effect.ShowBottomSheet), effects)
            verify(interactor).deleteTransaction(TRANSACTION_ID)
        }

    @Test
    fun `Given a deletion is under way, When the user goes back, Then the screen stays`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.deleteTransaction(TRANSACTION_ID)).thenReturn(MutableSharedFlow())
            openDeleteConfirmation()
            handle(Event.BottomSheet.Delete.PrimaryButtonPressed)
            effects.clear()

            // When
            handle(Event.Pop)

            // Then
            assertTrue(effects.isEmpty())
        }

    @Test
    fun `Given a presentation with contacts, When a request or a report is chosen, Then its screen opens for this transaction`() =
        coroutineRule.runTest {
            // Given
            handle(Event.Init)

            // When
            handle(Event.RequestDataDeletionPressed)
            handle(Event.ReportSuspiciousTransactionPressed)

            // Then
            assertEquals(
                listOf<Effect>(
                    Effect.Navigation.SwitchScreen(
                        "DATA_DELETION_REQUEST?transactionId=$ENCODED_TRANSACTION_ID"
                    ),
                    Effect.Navigation.SwitchScreen(
                        "DPA_REPORT?transactionId=$ENCODED_TRANSACTION_ID"
                    ),
                ),
                effects
            )
        }

    @Test
    fun `Given a presentation without contacts, When a request or a report is chosen, Then nothing opens`() =
        coroutineRule.runTest {
            // Given
            mockDetails(details(body = presentationBody(contacts = emptyList())))
            handle(Event.Init)

            // When
            handle(Event.RequestDataDeletionPressed)
            handle(Event.ReportSuspiciousTransactionPressed)

            // Then
            assertTrue(effects.isEmpty())
        }

    @Test
    fun `Given one kind of request was made, When both histories are chosen, Then only that one opens`() =
        coroutineRule.runTest {
            // Given
            handle(Event.Init)
            emitCounts(
                PresentationActionCountsUiState.Content(dataDeletionRequests = 1, dpaReports = 0)
            )

            // When
            handle(
                Event.HistoryPressed(TransactionDataProtectionAction.ReportSuspiciousTransaction)
            )
            handle(Event.HistoryPressed(TransactionDataProtectionAction.RequestDataDeletion))

            // Then
            assertEquals(
                listOf<Effect>(
                    Effect.Navigation.SwitchScreen(
                        "TRANSACTION_HISTORY?transactionId=$ENCODED_TRANSACTION_ID" +
                                "&actionType=RequestDataDeletion"
                    )
                ),
                effects
            )
        }

    @Test
    fun `Given a link, When it is tapped before and after the transaction is loaded, Then it opens once`() =
        coroutineRule.runTest {
            // When
            handle(Event.OpenLink(LINK))
            handle(Event.Init)
            handle(Event.OpenLink(LINK))

            // Then
            assertEquals(listOf<Effect>(Effect.Navigation.OpenUrlExternally(LINK)), effects)
        }

    private fun openDeleteConfirmation() {
        handle(Event.Init)
        handle(Event.DeletePressed)
        assertEquals(listOf<Effect>(Effect.ShowBottomSheet), effects)
        handle(Event.BottomSheet.UpdateBottomSheetState(isOpen = true))
        effects.clear()
    }

    private fun mockDetails(details: TransactionDetailsUi) {
        whenever(interactor.getTransactionDetails(TRANSACTION_ID)).thenReturn(
            TransactionDetailsInteractorPartialState.Success(details).toFlow()
        )
    }

    private suspend fun emitCounts(counts: PresentationActionCountsUiState) {
        actionCounts.emit(counts)
        runCurrent()
    }

    private fun handle(event: Event) {
        viewModel.handleEvents(event)
        runCurrent()
    }

    private fun runCurrent() = coroutineRule.testScope.runCurrent()

    private fun presentation() =
        viewModel.viewState.value.transactionDetailsUi
            ?.body as TransactionDetailsBodyUi.Presentation

    private fun groupIcon() =
        (presentation().requested.groups.single().header.trailingContentData
                as ListItemTrailingContentDataUi.Icon).iconData

    private fun details(
        body: TransactionDetailsBodyUi = presentationBody(),
        metadata: List<TransactionDetailsMetadataUi> =
            listOf(TransactionDetailsMetadataUi(fields = emptyList())),
    ) = TransactionDetailsUi(
        transactionId = TRANSACTION_ID,
        transactionDetailsCardUi = TransactionDetailsCardUi(
            transactionTypeLabel = "Presentation",
            transactionStatusLabel = "Completed",
            transactionIsCompleted = true,
            transactionDate = "Today",
            partyName = "Verifier",
            providerType = null,
            nonCompletionReason = null,
            metadata = metadata,
        ),
        body = body,
    )

    private fun presentationBody(
        contacts: List<TransactionContactUi> =
            listOf(TransactionContactUi(label = "Website", url = LINK)),
    ) = TransactionDetailsBodyUi.Presentation(
        requested = section(
            groups = listOf(
                TransactionDetailsGroupUi(
                    header = ListItemDataUi(
                        itemId = GROUP_ID,
                        mainContentData = ListItemMainContentDataUi.Text(text = "PID"),
                        trailingContentData = ListItemTrailingContentDataUi.Icon(
                            iconData = AppIcons.KeyboardArrowDown,
                        ),
                    ),
                    items = emptyList(),
                )
            )
        ),
        shared = section(groups = emptyList()),
        transactionData = null,
        deletionContacts = contacts,
        reportContacts = contacts,
        actionCounts = PresentationActionCountsUiState.Loading,
    )

    private fun section(groups: List<TransactionDetailsGroupUi>) = TransactionDetailsSectionUi(
        title = "Section",
        items = emptyList(),
        groups = groups,
        emptyItem = null,
    )

    private companion object {
        const val TRANSACTION_ID = "transaction/1"
        const val ENCODED_TRANSACTION_ID = "transaction%2F1"
        const val GROUP_ID = "groupId"
        const val LINK = "https://verifier.example"
    }
}
