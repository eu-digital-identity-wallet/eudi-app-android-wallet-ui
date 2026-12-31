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

package eu.europa.ec.dashboardfeature.ui.transactions.list

import androidx.lifecycle.ViewModelStore
import eu.europa.ec.businesslogic.util.localDateToUtcMillis
import eu.europa.ec.businesslogic.validator.model.FilterableList
import eu.europa.ec.businesslogic.validator.model.SortOrder
import eu.europa.ec.dashboardfeature.interactor.TransactionInteractorFilterPartialState
import eu.europa.ec.dashboardfeature.interactor.TransactionInteractorGetTransactionsPartialState
import eu.europa.ec.dashboardfeature.interactor.TransactionsInteractor
import eu.europa.ec.dashboardfeature.ui.transactions.list.model.FilterDateRangeSelectionUi
import eu.europa.ec.dashboardfeature.ui.transactions.list.model.TransactionCategoryUi
import eu.europa.ec.dashboardfeature.ui.transactions.list.model.TransactionFilterIds
import eu.europa.ec.dashboardfeature.ui.transactions.list.model.TransactionUi
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.extension.toFlow
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
import eu.europa.ec.uilogic.component.wrap.ExpandableListItemUi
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
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.LocalDate
import java.time.LocalDateTime

class TestTransactionsViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var interactor: TransactionsInteractor

    private val store = ViewModelStore()

    private val filterResults = MutableSharedFlow<TransactionInteractorFilterPartialState>()

    private val effects = mutableListOf<Effect>()

    private lateinit var viewModel: TransactionsViewModel

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(interactor.onFilterStateChange()).thenReturn(filterResults)
        whenever(interactor.getTransactions()).thenReturn(
            TransactionInteractorGetTransactionsPartialState.Success(
                allTransactions = mockedTransactions,
                availableDates = FIRST_DATE to LAST_DATE,
            ).toFlow()
        )
        viewModel = TransactionsViewModel(interactor = interactor)
        store.put("transactions", viewModel)
        coroutineRule.testScope.backgroundScope.launch { viewModel.effect.toList(effects) }
        handle(Event.Init)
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

    /** A party that is new to the history has no filter yet, and its entries would stay hidden. */
    @Test
    fun `Given the history on the screen, When it is read again, Then the filters are prepared for the new list`() =
        coroutineRule.runTest {
            // Given
            handle(Event.OnResume)

            // When
            handle(Event.OnDayChanged)

            // Then
            inOrder(interactor) {
                verify(interactor).initializeFilters(mockedTransactions)
                verify(interactor).applyFilters()
                verify(interactor).initializeFilters(mockedTransactions)
                verify(interactor).applyFilters()
            }
            assertFalse(viewModel.viewState.value.isLoading)
            assertEquals(
                FilterDateRangeSelectionUi(startDate = FIRST_DATE, endDate = LAST_DATE),
                viewModel.viewState.value.datePickerLimits
            )
        }

    @Test
    fun `Given entries on the screen, When it resumes, Then they stay without a loading indicator`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getTransactions()).thenReturn(MutableSharedFlow())
            handle(Event.OnResume)
            val isLoadingWhenEmpty = viewModel.viewState.value.isLoading
            emit(applyResult())

            // When
            handle(Event.OnResume)

            // Then
            assertTrue(isLoadingWhenEmpty)
            assertFalse(viewModel.viewState.value.isLoading)
        }

    @Test
    fun `Given the history on the screen, When the day changes, Then it is read again`() =
        coroutineRule.runTest {
            // Given
            handle(Event.OnResume)

            // When
            handle(Event.OnDayChanged)

            // Then
            verify(interactor, times(2)).getTransactions()
        }

    @Test
    fun `Given the first load still running, When the day changes, Then the history is read again`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getTransactions()).thenReturn(MutableSharedFlow())
            handle(Event.OnResume)

            // When
            handle(Event.OnDayChanged)

            // Then
            verify(interactor, times(2)).getTransactions()
        }

    @Test
    fun `Given a history that could not be read again, When the day changes, Then it is read once more`() =
        coroutineRule.runTest {
            // Given
            handle(Event.OnResume)
            handle(Event.OnPause)
            whenever(interactor.getTransactions()).thenReturn(
                TransactionInteractorGetTransactionsPartialState.Failure("Database").toFlow()
            )
            handle(Event.OnResume)

            // When
            handle(Event.OnDayChanged)

            // Then
            verify(interactor, times(3)).getTransactions()
        }

    /** It is read again anyway when the screen resumes. */
    @Test
    fun `Given a paused screen, When the day changes, Then the history is not read`() =
        coroutineRule.runTest {
            // Given
            handle(Event.OnResume)
            handle(Event.OnPause)

            // When
            handle(Event.OnDayChanged)

            // Then
            verify(interactor, times(1)).getTransactions()
        }

    /**
     * 1. The user chooses filters and leaves the app before the choice is applied.
     * 2. The user returns, and the day changes.
     * 3. The user closes the sheet without Apply.
     *
     * Expected result:
     * The history is read again once, after the choice was taken back.
     */
    @Test
    fun `Given filters chosen but not applied, When the screen resumes and the day changes, Then the history waits for the sheet to close`() =
        coroutineRule.runTest {
            // Given
            handle(Event.OnResume)
            emit(applyResult())
            openFilters()
            handle(Event.OnFilterSelectionChanged(filterId = "filterId", groupId = GROUP_ID))

            // When
            handle(Event.OnPause)
            handle(Event.OnResume)
            handle(Event.OnDayChanged)

            // Then
            verify(interactor, times(1)).getTransactions()
            verify(interactor, times(1)).applyFilters()

            // When
            handle(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))

            // Then
            inOrder(interactor) {
                verify(interactor).revertFilters()
                verify(interactor).getTransactions()
                verify(interactor).applyFilters()
            }
            verify(interactor, times(2)).getTransactions()

            // When
            handle(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))

            // Then
            verify(interactor, times(2)).getTransactions()
        }

    @Test
    fun `Given a history that waits for the sheet, When the user confirms or resets the filters, Then it is read after that`() =
        coroutineRule.runTest {
            val closings = mapOf<Event, (TransactionsInteractor) -> Unit>(
                Event.OnFiltersApply to { it.applyFilters() },
                Event.OnFiltersReset to { it.resetFilters() },
            )
            closings.forEach { (event, confirmation) ->
                // Given
                handle(Event.OnResume)
                emit(applyResult())
                openFilters()
                handle(Event.OnPause)
                handle(Event.OnResume)
                clearInvocations(interactor)

                // When
                handle(event)
                handle(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))

                // Then
                inOrder(interactor) {
                    confirmation(verify(interactor))
                    verify(interactor).getTransactions()
                    verify(interactor).applyFilters()
                }
                verify(interactor, times(1)).getTransactions()
            }
        }

    @Test
    fun `Given a load still running, When the user opens Filters, Then its history waits for the sheet to close`() =
        coroutineRule.runTest {
            // Given
            val load = MutableSharedFlow<TransactionInteractorGetTransactionsPartialState>()
            whenever(interactor.getTransactions()).thenReturn(load)
            emit(applyResult())
            handle(Event.OnResume)
            openFilters()

            // When
            load.emit(loaded(FIRST_DATE))
            runCurrent()

            // Then
            verify(interactor, never()).applyFilters()

            // When
            handle(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))
            load.emit(loaded(FIRST_DATE))
            runCurrent()

            // Then
            verify(interactor, times(2)).getTransactions()
            verify(interactor).applyFilters()
            assertFalse(viewModel.viewState.value.isLoading)
        }

    @Test
    fun `Given Filters opened before the first history, When it arrives, Then it fills the open sheet`() =
        coroutineRule.runTest {
            // Given
            val load = MutableSharedFlow<TransactionInteractorGetTransactionsPartialState>()
            whenever(interactor.getTransactions()).thenReturn(load)
            handle(Event.OnResume)
            openFilters()

            // When
            load.emit(loaded(FIRST_DATE))
            runCurrent()

            // Then
            verify(interactor).initializeFilters(mockedTransactions)
            verify(interactor).applyFilters()

            // When
            handle(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))

            // Then
            verify(interactor, times(1)).getTransactions()
        }

    /**
     * 1. A load of the history starts.
     * 2. A second one starts, and ends before the first.
     *
     * Expected result:
     * The history of the second load stays on the screen.
     */
    @Test
    fun `Given a load still running, When a newer one ends before it, Then only the newer history is shown`() =
        coroutineRule.runTest {
            // Given
            val older = MutableSharedFlow<TransactionInteractorGetTransactionsPartialState>()
            whenever(interactor.getTransactions()).thenReturn(older)
            handle(Event.OnResume)
            val newer = MutableSharedFlow<TransactionInteractorGetTransactionsPartialState>()
            whenever(interactor.getTransactions()).thenReturn(newer)
            handle(Event.OnResume)

            // When
            newer.emit(loaded(LAST_DATE))
            older.emit(loaded(FIRST_DATE))
            runCurrent()

            // Then
            assertEquals(LAST_DATE, viewModel.viewState.value.datePickerLimits.startDate)
            verify(interactor, times(1)).applyFilters()
        }

    /** The history is read again when the screen resumes. */
    @Test
    fun `Given a load still running, When the screen pauses, Then its history is not shown`() =
        coroutineRule.runTest {
            // Given
            val load = MutableSharedFlow<TransactionInteractorGetTransactionsPartialState>()
            whenever(interactor.getTransactions()).thenReturn(load)
            handle(Event.OnResume)

            // When
            handle(Event.OnPause)
            load.emit(loaded(FIRST_DATE))
            runCurrent()

            // Then
            verify(interactor, never()).applyFilters()
            assertTrue(viewModel.viewState.value.isFromOnPause)
        }

    @Test
    fun `Given a history that cannot be read, When the user retries, Then it is read again`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getTransactions()).thenReturn(
                TransactionInteractorGetTransactionsPartialState.Failure("Database").toFlow()
            )
            handle(Event.OnResume)
            val error = requireNotNull(viewModel.viewState.value.error)
            assertEquals("Database", error.errorSubTitle)

            // When
            requireNotNull(error.onRetry).invoke()
            runCurrent()

            // Then
            verify(interactor, times(2)).getTransactions()

            // When
            error.onCancel()

            // Then
            assertNull(viewModel.viewState.value.error)
            assertTrue(viewModel.viewState.value.showNoResultsFound)
        }

    @Test
    fun `Given entries on the screen, When the message of a failed reload is closed, Then they stay`() =
        coroutineRule.runTest {
            // Given
            handle(Event.OnResume)
            emit(applyResult())
            whenever(interactor.getTransactions()).thenReturn(
                TransactionInteractorGetTransactionsPartialState.Failure("Database").toFlow()
            )
            handle(Event.OnResume)

            // When
            requireNotNull(viewModel.viewState.value.error).onCancel()

            // Then
            assertNull(viewModel.viewState.value.error)
            assertFalse(viewModel.viewState.value.showNoResultsFound)
        }

    @Test
    fun `Given a transaction, When it is tapped, Then its details open`() =
        coroutineRule.runTest {
            // When
            handle(Event.TransactionItemPressed("id"))

            // Then
            assertEquals(
                listOf<Effect>(
                    Effect.Navigation.SwitchScreen("TRANSACTION_DETAILS?transactionId=id")
                ),
                effects
            )
        }

    @Test
    fun `Given a search, When nothing matches, Then the screen says so`() =
        coroutineRule.runTest {
            // Given
            handle(Event.OnSearchQueryChanged("bank"))

            // When
            emit(applyResult(transactions = emptyList()))

            // Then
            verify(interactor).applySearch("bank")
            assertEquals("bank", viewModel.viewState.value.searchText)
            assertTrue(viewModel.viewState.value.showNoResultsFound)
        }

    @Test
    fun `Given filters, When a result arrives, Then filtering counts as active unless all are at their default`() =
        coroutineRule.runTest {
            // When
            emit(applyResult(allDefaultFiltersAreSelected = true))
            val isActiveAtDefault = viewModel.viewState.value.isFilteringActive
            emit(applyResult(allDefaultFiltersAreSelected = false))

            // Then
            assertFalse(isActiveAtDefault)
            assertTrue(viewModel.viewState.value.isFilteringActive)
            assertEquals(mockedEntries, viewModel.viewState.value.transactionsUi)
        }

    @Test
    fun `Given an open filter group, When the filters change, Then the group stays open until the sheet opens again`() =
        coroutineRule.runTest {
            // Given
            emit(applyResult())
            handle(Event.OnFilterGroupExpansionChanged(GROUP_ID))

            // When
            emit(
                TransactionInteractorFilterPartialState.FilterUpdateResult(
                    filters = listOf(mockedFilterGroup),
                    sortOrder = SortOrder.Descending(isDefault = true),
                )
            )
            val isOpenAfterTheChange = viewModel.viewState.value.filtersUi.single().isExpanded
            handle(Event.FiltersPressed)

            // Then
            assertTrue(isOpenAfterTheChange)
            assertFalse(viewModel.viewState.value.filtersUi.single().isExpanded)
            assertEquals(listOf<Effect>(Effect.ShowBottomSheet), effects)
        }

    @Test
    fun `Given a changed filter, When the sheet closes without Apply, Then the change is taken back`() =
        coroutineRule.runTest {
            // Given
            openFilters()
            handle(Event.OnFilterSelectionChanged(filterId = "filterId", groupId = GROUP_ID))

            // When
            handle(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))

            // Then
            verify(interactor).updateFilter(filterGroupId = GROUP_ID, filterId = "filterId")
            verify(interactor).revertFilters()
            assertFalse(viewModel.viewState.value.isBottomSheetOpen)
        }

    @Test
    fun `Given a start and an end date, When the user applies them, Then they are kept and count as a filter`() =
        coroutineRule.runTest {
            // Given
            handle(Event.OnResume)
            openFilters()
            handle(Event.OnStartDateSelected(localDateToUtcMillis(START_DATE)))
            handle(Event.OnEndDateSelected(localDateToUtcMillis(END_DATE)))

            // When
            handle(Event.OnFiltersApply)
            handle(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))
            emit(applyResult(allDefaultFiltersAreSelected = true))

            // Then
            verifyDateFilter(from = START_DATE, to = LAST_DATE)
            verifyDateFilter(from = START_DATE, to = END_DATE)
            verify(interactor, never()).revertFilters()
            assertEquals(
                FilterDateRangeSelectionUi(startDate = START_DATE, endDate = END_DATE),
                viewModel.viewState.value.filterDateRangeSelectionUi
            )
            assertTrue(viewModel.viewState.value.isFilteringActive)
        }

    @Test
    fun `Given the dates of the whole history applied, When later entries arrive, Then the dates are removed before the filters apply`() =
        coroutineRule.runTest {
            // Given
            handle(Event.OnResume)
            openFilters()
            handle(Event.OnStartDateSelected(localDateToUtcMillis(FIRST_DATE)))
            handle(Event.OnFiltersApply)
            handle(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))
            whenever(interactor.getTransactions()).thenReturn(
                loaded(
                    FIRST_DATE,
                    LATER_DATE
                ).toFlow()
            )

            // When
            handle(Event.OnResume)
            emit(applyResult(allDefaultFiltersAreSelected = true))

            // Then
            inOrder(interactor) {
                verify(interactor).updateDateFilterById(
                    filterGroupId = TransactionFilterIds.FILTER_BY_TRANSACTION_DATE_GROUP_ID,
                    filterId = TransactionFilterIds.FILTER_BY_TRANSACTION_DATE_RANGE,
                    lowerLimitDate = LocalDate.MIN.atStartOfDay(),
                    upperLimitDate = LocalDate.MAX.atStartOfDay(),
                )
                verify(interactor).applyFilters()
            }
            assertTrue(viewModel.viewState.value.filterDateRangeSelectionUi.isEmpty)
            assertFalse(viewModel.viewState.value.isFilteringActive)
        }

    @Test
    fun `Given some dates of the history applied, When later entries arrive, Then the dates are kept`() =
        coroutineRule.runTest {
            // Given
            handle(Event.OnResume)
            openFilters()
            handle(Event.OnStartDateSelected(localDateToUtcMillis(START_DATE)))
            handle(Event.OnFiltersApply)
            handle(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))
            whenever(interactor.getTransactions()).thenReturn(
                loaded(
                    FIRST_DATE,
                    LATER_DATE
                ).toFlow()
            )

            // When
            handle(Event.OnResume)
            emit(applyResult(allDefaultFiltersAreSelected = true))

            // Then
            verify(interactor, times(1)).updateDateFilterById(any(), any(), any(), any())
            assertEquals(
                FilterDateRangeSelectionUi(startDate = START_DATE, endDate = LAST_DATE),
                viewModel.viewState.value.filterDateRangeSelectionUi
            )
            assertTrue(viewModel.viewState.value.isFilteringActive)
        }

    @Test
    fun `Given a chosen date, When the sheet closes without Apply, Then the date is forgotten`() =
        coroutineRule.runTest {
            // Given
            handle(Event.OnResume)
            openFilters()
            handle(Event.OnStartDateSelected(localDateToUtcMillis(START_DATE)))

            // When
            handle(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))

            // Then
            verify(interactor).revertFilters()
            assertTrue(viewModel.viewState.value.filterDateRangeSelectionUi.isEmpty)
            assertTrue(viewModel.viewState.value.snapshotFilterDateRangeSelectionUi.isEmpty)
        }

    @Test
    fun `Given applied dates, When the filters are reset, Then the dates are removed and the sheet closes`() =
        coroutineRule.runTest {
            // Given
            handle(Event.OnResume)
            openFilters()
            handle(Event.OnStartDateSelected(localDateToUtcMillis(START_DATE)))
            handle(Event.OnFiltersApply)
            effects.clear()

            // When
            handle(Event.OnFiltersReset)

            // Then
            verify(interactor).resetFilters()
            assertTrue(viewModel.viewState.value.filterDateRangeSelectionUi.isEmpty)
            assertEquals(listOf<Effect>(Effect.CloseBottomSheet), effects)
        }

    private fun loaded(startDate: LocalDate, endDate: LocalDate = LAST_DATE) =
        TransactionInteractorGetTransactionsPartialState.Success(
            allTransactions = mockedTransactions,
            availableDates = startDate to endDate,
        )

    private fun openFilters() {
        handle(Event.FiltersPressed)
        handle(Event.BottomSheet.UpdateBottomSheetState(isOpen = true))
    }

    private fun verifyDateFilter(from: LocalDate, to: LocalDate) {
        verify(interactor).updateDateFilterById(
            filterGroupId = TransactionFilterIds.FILTER_BY_TRANSACTION_DATE_GROUP_ID,
            filterId = TransactionFilterIds.FILTER_BY_TRANSACTION_DATE_RANGE,
            lowerLimitDate = from.atStartOfDay(),
            upperLimitDate = to.atStartOfDay(),
        )
    }

    private suspend fun emit(result: TransactionInteractorFilterPartialState) {
        filterResults.emit(result)
        runCurrent()
    }

    private fun handle(event: Event) {
        viewModel.handleEvents(event)
        runCurrent()
    }

    private fun runCurrent() = coroutineRule.testScope.runCurrent()

    private fun applyResult(
        transactions: List<Pair<TransactionCategoryUi, List<TransactionUi>>> = mockedEntries,
        allDefaultFiltersAreSelected: Boolean = true,
    ) = TransactionInteractorFilterPartialState.FilterApplyResult(
        transactions = transactions,
        filters = listOf(mockedFilterGroup),
        sortOrder = SortOrder.Descending(isDefault = true),
        allDefaultFiltersAreSelected = allDefaultFiltersAreSelected,
    )

    private val mockedTransactions = FilterableList(items = emptyList())

    private val mockedEntries =
        listOf<Pair<TransactionCategoryUi, List<TransactionUi>>>(
            TransactionCategoryUi.Month(LocalDateTime.of(2026, 11, 2, 10, 0)) to emptyList()
        )

    private val mockedFilterGroup = ExpandableListItemUi.NestedListItem(
        header = ListItemDataUi(
            itemId = GROUP_ID,
            mainContentData = ListItemMainContentDataUi.Text(text = "Status"),
            trailingContentData = ListItemTrailingContentDataUi.Icon(
                iconData = AppIcons.KeyboardArrowDown,
            ),
        ),
        nestedItems = emptyList(),
        isExpanded = false,
    )

    private companion object {
        const val GROUP_ID = "groupId"
        val FIRST_DATE: LocalDate = LocalDate.of(2026, 11, 1)
        val START_DATE: LocalDate = LocalDate.of(2026, 11, 5)
        val END_DATE: LocalDate = LocalDate.of(2026, 11, 20)
        val LAST_DATE: LocalDate = LocalDate.of(2026, 11, 30)
        val LATER_DATE: LocalDate = LocalDate.of(2026, 12, 1)
    }
}
