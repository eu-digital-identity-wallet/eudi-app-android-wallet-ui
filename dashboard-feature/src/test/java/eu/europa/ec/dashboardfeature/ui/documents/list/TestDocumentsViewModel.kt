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

package eu.europa.ec.dashboardfeature.ui.documents.list

import androidx.lifecycle.ViewModelStore
import eu.europa.ec.businesslogic.validator.model.FilterableAttributes
import eu.europa.ec.businesslogic.validator.model.FilterableItem
import eu.europa.ec.businesslogic.validator.model.FilterableList
import eu.europa.ec.corelogic.model.DocumentCategory
import eu.europa.ec.corelogic.model.DocumentIdentifier
import eu.europa.ec.dashboardfeature.interactor.DocumentInteractorDeleteDocumentPartialState
import eu.europa.ec.dashboardfeature.interactor.DocumentInteractorFilterPartialState
import eu.europa.ec.dashboardfeature.interactor.DocumentInteractorGetDocumentsPartialState
import eu.europa.ec.dashboardfeature.interactor.DocumentsInteractor
import eu.europa.ec.dashboardfeature.ui.documents.detail.model.DocumentIssuanceStateUi
import eu.europa.ec.dashboardfeature.ui.documents.list.model.DocumentUi
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.testlogic.extension.runTest
import eu.europa.ec.testlogic.rule.CoroutineTestRule
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.navigation.DashboardScreens
import eu.europa.ec.uilogic.navigation.StartupScreens
import eu.europa.ec.uilogic.serializer.UiSerializer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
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
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class TestDocumentsViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var interactor: DocumentsInteractor

    @Mock
    private lateinit var resources: ResourceProvider

    @Mock
    private lateinit var uiSerializer: UiSerializer

    private val store = ViewModelStore()

    private val filterResults = MutableSharedFlow<DocumentInteractorFilterPartialState>()

    private val unseenDeferredIssuanceIds = MutableStateFlow(emptySet<String>())

    private val effects = mutableListOf<Effect>()

    private lateinit var viewModel: DocumentsViewModel

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(interactor.unseenDeferredIssuanceIds).thenReturn(unseenDeferredIssuanceIds)
        whenever(interactor.onFilterStateChange()).thenReturn(filterResults)
        whenever(interactor.getDocuments()).thenReturn(emptyFlow())
        whenever(interactor.deleteDocument(any())).thenReturn(emptyFlow())
        viewModel = DocumentsViewModel(
            interactor = interactor,
            resourceProvider = resources,
            uiSerializer = uiSerializer,
        )
        store.put("documents", viewModel)
        coroutineRule.testScope.backgroundScope.launch { viewModel.effect.toList(effects) }
        viewModel.handleEvents(Event.Init)
        runCurrent()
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
    fun `Given Filters closed, When an apply result arrives, Then the list is replaced`() =
        coroutineRule.runTest {
            // When
            filterResults.emit(mockedApplyResult)
            runCurrent()

            // Then
            assertEquals(mockedApplyResult.documents, viewModel.viewState.value.documentsUi)
            assertTrue(viewModel.viewState.value.isFilteringActive)
            assertFalse(viewModel.viewState.value.isRefreshPending)
        }

    /**
     * 1. Filters are open for editing.
     * 2. A queued apply result arrives.
     *
     * Expected result:
     * The list and the active-filter indication stay as they were and a refresh is pending.
     */
    @Test
    fun `Given Filters open, When an apply result arrives, Then only a refresh is marked`() =
        coroutineRule.runTest {
            // Given
            openFilters()

            // When
            filterResults.emit(mockedApplyResult)
            runCurrent()

            // Then
            val state = viewModel.viewState.value
            assertEquals(emptyList<Pair<DocumentCategory, List<DocumentUi>>>(), state.documentsUi)
            assertFalse(state.isFilteringActive)
            assertTrue(state.isEditingFilters)
            assertTrue(state.isRefreshPending)
            verify(interactor, never()).getDocuments()
        }

    /**
     * 1. An apply result arrived while Filters were open.
     * 2. Filters close, and the screen reports the closure a second time.
     *
     * Expected result:
     * The draft is reverted and the documents are loaded once.
     */
    @Test
    fun `Given a refresh waiting on Filters, When Filters close twice, Then documents load once`() =
        coroutineRule.runTest {
            // Given
            openFilters()
            filterResults.emit(mockedApplyResult)
            runCurrent()

            // When
            viewModel.handleEvents(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))
            viewModel.handleEvents(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))
            runCurrent()

            // Then
            verify(interactor, times(1)).getDocuments()
            verify(interactor, times(1)).revertFilters()
            assertFalse(viewModel.viewState.value.isEditingFilters)
            assertFalse(viewModel.viewState.value.isRefreshPending)
        }

    /**
     * 1. The Remove sheet of a pending document is open.
     * 2. The document is issued, and then Remove is tapped on the closing sheet.
     *
     * Expected result:
     * The sheet closes, the documents reload and the Remove tap deletes nothing.
     */
    @Test
    fun `Given its Remove sheet open, When the document is issued, Then the sheet closes`() =
        coroutineRule.runTest {
            // Given
            openRemovalSheet(PENDING_ID)

            // When
            viewModel.handleEvents(Event.DeferredDocumentIssued(PENDING_ID))
            viewModel.handleEvents(removeTapped(PENDING_ID))
            runCurrent()

            // Then
            assertEquals(listOf(Effect.ShowBottomSheet, Effect.CloseBottomSheet), effects)
            verify(interactor, times(1)).getDocuments()
            verify(interactor, never()).deleteDocument(any())
        }

    @Test
    fun `Given its Remove sheet open, When Remove is tapped, Then the document is deleted`() =
        coroutineRule.runTest {
            // Given
            openRemovalSheet(PENDING_ID)

            // When
            viewModel.handleEvents(removeTapped(PENDING_ID))
            runCurrent()

            // Then
            assertEquals(listOf(Effect.ShowBottomSheet, Effect.CloseBottomSheet), effects)
            verify(interactor).deleteDocument(PENDING_ID)
        }

    /**
     * 1. The Remove sheet of a pending document is requested.
     * 2. The document is issued before the sheet reports that it is open.
     *
     * Expected result:
     * The sheet closes as soon as it opens, and the Remove tap deletes nothing.
     */
    @Test
    fun `Given its Remove sheet opening, When the document is issued first, Then the sheet closes`() =
        coroutineRule.runTest {
            // Given
            viewModel.handleEvents(documentSelected(PENDING_ID))
            runCurrent()

            // When
            givenUnseenIssuance(PENDING_ID)
            viewModel.handleEvents(Event.DeferredDocumentIssued(PENDING_ID))
            viewModel.handleEvents(Event.BottomSheet.UpdateBottomSheetState(isOpen = true))
            viewModel.handleEvents(removeTapped(PENDING_ID))
            runCurrent()

            // Then
            assertEquals(listOf(Effect.ShowBottomSheet, Effect.CloseBottomSheet), effects)
            verify(interactor, never()).deleteDocument(any())
        }

    /** The row still shows the document as pending until the reload replaces it. */
    @Test
    fun `Given an issued unseen document, When its row is tapped, Then documents reload instead`() =
        coroutineRule.runTest {
            // Given
            givenUnseenIssuance(ISSUED_ID)

            // When
            viewModel.handleEvents(documentSelected(ISSUED_ID))
            runCurrent()

            // Then
            assertEquals(emptyList<Effect>(), effects)
            assertEquals(
                DocumentsBottomSheetContent.Filters,
                viewModel.viewState.value.sheetContent,
            )
            verify(interactor, times(1)).getDocuments()
        }

    @Test
    fun `Given an issued unseen document, When Remove is tapped for it, Then nothing is deleted`() =
        coroutineRule.runTest {
            // Given
            givenUnseenIssuance(ISSUED_ID)

            // When
            viewModel.handleEvents(removeTapped(ISSUED_ID))
            runCurrent()

            // Then
            assertEquals(emptyList<Effect>(), effects)
            verify(interactor, never()).deleteDocument(any())
        }

    /**
     * 1. A document load is under way and delivers its result after one second.
     * 2. The screen is disposed before then.
     *
     * Expected result:
     * The load is cancelled and its result never rebuilds the filters.
     */
    @Test
    fun `Given a load under way, When the screen is disposed, Then the load stops`() =
        coroutineRule.runTest {
            // Given
            var loadCompletion: Throwable? = null
            whenever(interactor.getDocuments()).thenReturn(
                delayedLoad(1.seconds).onCompletion { cause -> loadCompletion = cause }
            )
            viewModel.handleEvents(Event.GetDocuments)
            runCurrent()

            // When
            viewModel.handleEvents(Event.OnScreenDisposed)
            advanceTimeBy(2.seconds)
            runCurrent()

            // Then
            assertTrue(loadCompletion is CancellationException)
            verify(interactor, never()).initializeFilters(any())
            verify(interactor, never()).applyFilters()
        }

    /**
     * 1. Filters are open with a changed selection and a refresh pending.
     * 2. The screen is disposed.
     *
     * Expected result:
     * The draft is reverted, editing ends and no reload starts.
     */
    @Test
    fun `Given a Filters draft, When the screen is disposed, Then the draft is reverted`() =
        coroutineRule.runTest {
            // Given
            openFilters()
            viewModel.handleEvents(
                Event.BottomSheet.Filters.SelectionChanged(filterId = "filter", groupId = "group")
            )
            filterResults.emit(mockedApplyResult)
            runCurrent()

            // When
            viewModel.handleEvents(Event.OnScreenDisposed)
            runCurrent()

            // Then
            verify(interactor).revertFilters()
            verify(interactor, never()).getDocuments()
            assertFalse(viewModel.viewState.value.isEditingFilters)
            assertFalse(viewModel.viewState.value.isRefreshPending)
        }

    /**
     * The list is on screen and each of its triggers arrives in turn: a return to the tab or a
     * finished background check, a deferred document that changed its status, and one that was
     * issued.
     *
     * Expected result:
     * Every one of them loads the documents again and applies the current filters to what was
     * loaded.
     */
    @Test
    fun `Given the list on screen, When any refresh arrives, Then the documents are loaded again`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getDocuments()).thenReturn(flowOf(mockedLoad))

            // When
            refreshEvents.forEach { event ->
                viewModel.handleEvents(event)
                runCurrent()
            }

            // Then
            verify(interactor, times(refreshEvents.size)).getDocuments()
            inOrder(interactor) {
                repeat(refreshEvents.size) {
                    verify(interactor).initializeFilters(mockedLoad.allDocuments)
                    verify(interactor).applyFilters()
                }
            }
            assertFalse(viewModel.viewState.value.isLoading)
        }

    /**
     * 1. Filters are open for editing.
     * 2. Every refresh trigger arrives.
     * 3. Filters close.
     *
     * Expected result:
     * Nothing loads while the filters are edited, and the documents are loaded once when they
     * close.
     */
    @Test
    fun `Given Filters open, When every refresh arrives, Then documents load once on closing`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getDocuments()).thenReturn(flowOf(mockedLoad))
            openFilters()

            // When
            refreshEvents.forEach { event -> viewModel.handleEvents(event) }
            runCurrent()

            // Then
            verify(interactor, never()).getDocuments()
            assertTrue(viewModel.viewState.value.isRefreshPending)

            // When
            viewModel.handleEvents(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))
            runCurrent()

            // Then
            verify(interactor, times(1)).getDocuments()
            verify(interactor).initializeFilters(mockedLoad.allDocuments)
            assertFalse(viewModel.viewState.value.isRefreshPending)
        }

    /**
     * 1. A load is under way.
     * 2. Filters open, and the load would deliver its documents.
     * 3. Filters close.
     *
     * Expected result:
     * The first load is dropped, and the documents are loaded again when Filters close.
     */
    @Test
    fun `Given a load under way, When Filters open and close, Then the documents are loaded again`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getDocuments()).thenReturn(delayedLoad(1.seconds))
            viewModel.handleEvents(Event.GetDocuments)
            runCurrent()

            // When
            openFilters()
            advanceTimeBy(2.seconds)
            runCurrent()

            // Then
            verify(interactor, never()).initializeFilters(any())

            // When
            viewModel.handleEvents(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))
            advanceTimeBy(2.seconds)
            runCurrent()

            // Then
            verify(interactor, times(2)).getDocuments()
            verify(interactor, times(1)).initializeFilters(any())
        }

    /**
     * 1. A load is under way.
     * 2. A second trigger arrives before it ends.
     *
     * Expected result:
     * Only the later load is shown.
     */
    @Test
    fun `Given a load under way, When a second refresh arrives, Then only the later load is shown`() =
        coroutineRule.runTest {
            // Given
            val laterLoad = DocumentInteractorGetDocumentsPartialState.Success(
                allDocuments = FilterableList(items = listOf(mockedFilterableDocument)),
            )
            whenever(interactor.getDocuments())
                .thenReturn(delayedLoad(1.seconds), flowOf(laterLoad))
            viewModel.handleEvents(Event.GetDocuments)
            runCurrent()

            // When
            viewModel.handleEvents(Event.DeferredDocumentStatusChanged(PENDING_ID))
            advanceTimeBy(2.seconds)
            runCurrent()

            // Then
            verify(interactor).initializeFilters(laterLoad.allDocuments)
            verify(interactor, never()).initializeFilters(mockedLoad.allDocuments)
            verify(interactor, times(1)).applyFilters()
        }

    @Test
    fun `Given a load under way, When the screen pauses and resumes, Then the documents are loaded again`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getDocuments())
                .thenReturn(delayedLoad(1.seconds), flowOf(mockedLoad))
            viewModel.handleEvents(Event.GetDocuments)
            runCurrent()

            // When
            viewModel.handleEvents(Event.OnPause)
            advanceTimeBy(2.seconds)
            runCurrent()

            // Then
            verify(interactor, never()).initializeFilters(any())

            // When
            viewModel.handleEvents(Event.GetDocuments)
            runCurrent()

            // Then
            verify(interactor, times(1)).initializeFilters(mockedLoad.allDocuments)
            assertFalse(viewModel.viewState.value.isLoading)
        }

    @Test
    fun `Given documents on screen, When they are loaded again, Then they stay visible`() =
        coroutineRule.runTest {
            // Given
            assertTrue(viewModel.viewState.value.isLoading)
            filterResults.emit(mockedApplyResult)
            whenever(interactor.getDocuments()).thenReturn(delayedLoad(1.seconds))

            // When
            viewModel.handleEvents(Event.GetDocuments)
            runCurrent()

            // Then
            assertFalse(viewModel.viewState.value.isLoading)
            assertEquals(mockedApplyResult.documents, viewModel.viewState.value.documentsUi)
        }

    @Test
    fun `Given a search, When the documents are loaded again, Then the search stays`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getDocuments()).thenReturn(flowOf(mockedLoad))
            viewModel.handleEvents(Event.OnSearchQueryChanged("pid"))

            // When
            viewModel.handleEvents(Event.GetDocuments)
            runCurrent()

            // Then
            assertEquals("pid", viewModel.viewState.value.searchText)
            verify(interactor, times(1)).applySearch("pid")
        }

    /**
     * 1. The documents cannot be read.
     * 2. The user tries again, and it works.
     *
     * Expected result:
     * The error of the source is shown, and it goes with the second load.
     */
    @Test
    fun `Given a failed load, When the user retries, Then the documents are loaded again`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getDocuments())
                .thenReturn(flowOf(mockedLoadFailure), flowOf(mockedLoad))
            viewModel.handleEvents(Event.GetDocuments)
            runCurrent()
            val error = viewModel.viewState.value.error
            assertEquals(mockedLoadFailure.error, error?.errorSubTitle)
            assertFalse(viewModel.viewState.value.isLoading)

            // When
            error?.onRetry?.invoke()
            runCurrent()

            // Then
            verify(interactor, times(2)).getDocuments()
            assertNull(viewModel.viewState.value.error)
        }

    /** The list stays on screen, so the message must not close the wallet. */
    @Test
    fun `Given a failed load, When its message is closed, Then the list stays on screen`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getDocuments()).thenReturn(flowOf(mockedLoadFailure))
            filterResults.emit(mockedApplyResult)
            viewModel.handleEvents(Event.GetDocuments)
            runCurrent()

            // When
            viewModel.viewState.value.error?.onCancel?.invoke()
            runCurrent()

            // Then
            val state = viewModel.viewState.value
            assertNull(state.error)
            assertEquals(mockedApplyResult.documents, state.documentsUi)
            assertFalse(state.showNoResultsFound)
            assertEquals(emptyList<Effect>(), effects)
            verify(interactor, times(1)).getDocuments()
        }

    @Test
    fun `Given a failed first load, When its message is closed, Then the screen says that nothing was found`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getDocuments()).thenReturn(flowOf(mockedLoadFailure))
            viewModel.handleEvents(Event.GetDocuments)
            runCurrent()

            // When
            viewModel.viewState.value.error?.onCancel?.invoke()
            runCurrent()

            // Then
            assertNull(viewModel.viewState.value.error)
            assertTrue(viewModel.viewState.value.showNoResultsFound)
        }

    @Test
    fun `Given Filters with a choice, When it is applied, Then the filters are used and the sheet closes`() =
        coroutineRule.runTest {
            // Given
            openFilters()

            // When
            viewModel.handleEvents(Event.BottomSheet.Filters.Apply)
            viewModel.handleEvents(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))
            filterResults.emit(mockedApplyResult)
            runCurrent()

            // Then
            verify(interactor).applyFilters()
            verify(interactor, never()).revertFilters()
            assertEquals(listOf(Effect.ShowBottomSheet, Effect.CloseBottomSheet), effects)
            assertEquals(mockedApplyResult.documents, viewModel.viewState.value.documentsUi)
            assertTrue(viewModel.viewState.value.isFilteringActive)
        }

    @Test
    fun `Given Filters with a choice, When they are reset, Then the defaults are used and the sheet closes`() =
        coroutineRule.runTest {
            // Given
            openFilters()

            // When
            viewModel.handleEvents(Event.BottomSheet.Filters.Reset)
            viewModel.handleEvents(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))
            filterResults.emit(mockedApplyResult.copy(allDefaultFiltersAreSelected = true))
            runCurrent()

            // Then
            verify(interactor).resetFilters()
            verify(interactor, never()).revertFilters()
            assertEquals(listOf(Effect.ShowBottomSheet, Effect.CloseBottomSheet), effects)
            assertEquals(mockedApplyResult.documents, viewModel.viewState.value.documentsUi)
            assertFalse(viewModel.viewState.value.isFilteringActive)
        }

    /**
     * 1. The user deletes a document, and the deletion takes a moment.
     * 2. Another refresh of the list arrives and ends before it.
     *
     * Expected result:
     * The spinner stays until the document is deleted.
     */
    @Test
    fun `Given a deletion under way, When the list is refreshed, Then the spinner stays until it ends`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.getDocuments()).thenReturn(flowOf(mockedLoad))
            whenever(interactor.deleteDocument(PENDING_ID)).thenReturn(delayedDeletion())
            openRemovalSheet(PENDING_ID)
            viewModel.handleEvents(removeTapped(PENDING_ID))
            runCurrent()

            // When
            viewModel.handleEvents(Event.GetDocuments)
            runCurrent()

            // Then
            assertFalse(viewModel.viewState.value.isLoading)
            assertTrue(viewModel.viewState.value.isDeletingDocument)

            // When
            advanceTimeBy(3.seconds)

            // Then
            assertFalse(viewModel.viewState.value.isDeletingDocument)
            verify(interactor, times(2)).getDocuments()
        }

    @Test
    fun `Given a deletion under way, When Remove is tapped again, Then the document is deleted once`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.deleteDocument(PENDING_ID)).thenReturn(delayedDeletion())
            openRemovalSheet(PENDING_ID)
            viewModel.handleEvents(removeTapped(PENDING_ID))
            runCurrent()

            // When
            viewModel.handleEvents(removeTapped(PENDING_ID))
            advanceTimeBy(3.seconds)

            // Then
            verify(interactor, times(1)).deleteDocument(any())
            assertEquals(listOf(Effect.ShowBottomSheet, Effect.CloseBottomSheet), effects)
        }

    /**
     * 1. The user deletes a document, and the deletion takes a moment.
     * 2. The user leaves the list before it ends.
     *
     * Expected result:
     * The deletion ends all the same, and the spinner is gone when the user comes back.
     */
    @Test
    fun `Given a deletion under way, When the screen is left, Then the deletion still ends`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.deleteDocument(PENDING_ID)).thenReturn(delayedDeletion())
            openRemovalSheet(PENDING_ID)
            viewModel.handleEvents(removeTapped(PENDING_ID))
            runCurrent()

            // When
            viewModel.handleEvents(Event.OnPause)
            viewModel.handleEvents(Event.OnScreenDisposed)
            advanceTimeBy(3.seconds)

            // Then
            assertFalse(viewModel.viewState.value.isDeletingDocument)
        }

    @Test
    fun `Given Filters opened during a deletion, When it ends, Then the documents load once they close`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.deleteDocument(PENDING_ID)).thenReturn(delayedDeletion())
            openRemovalSheet(PENDING_ID)
            viewModel.handleEvents(removeTapped(PENDING_ID))
            viewModel.handleEvents(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))
            openFilters()

            // When
            advanceTimeBy(3.seconds)

            // Then
            assertFalse(viewModel.viewState.value.isDeletingDocument)
            verify(interactor, never()).getDocuments()

            // When
            viewModel.handleEvents(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))
            runCurrent()

            // Then
            verify(interactor, times(1)).getDocuments()
        }

    @Test
    fun `Given one of several documents, When it is deleted, Then the documents are loaded again`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.deleteDocument(PENDING_ID))
                .thenReturn(
                    flowOf(DocumentInteractorDeleteDocumentPartialState.SingleDocumentDeleted)
                )
            whenever(interactor.getDocuments()).thenReturn(flowOf(mockedLoad))
            openRemovalSheet(PENDING_ID)

            // When
            viewModel.handleEvents(removeTapped(PENDING_ID))
            runCurrent()

            // Then
            verify(interactor).initializeFilters(mockedLoad.allDocuments)
            assertFalse(viewModel.viewState.value.isLoading)
            assertFalse(viewModel.viewState.value.isDeletingDocument)
            assertEquals(listOf(Effect.ShowBottomSheet, Effect.CloseBottomSheet), effects)
        }

    /**
     * 1. A document is deleted, and the documents cannot be read afterwards.
     * 2. The user tries again.
     *
     * Expected result:
     * The documents are loaded again. The deletion, which succeeded, is not repeated.
     */
    @Test
    fun `Given a failed load after a deletion, When the user retries, Then nothing is deleted again`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.deleteDocument(PENDING_ID))
                .thenReturn(
                    flowOf(DocumentInteractorDeleteDocumentPartialState.SingleDocumentDeleted)
                )
            whenever(interactor.getDocuments())
                .thenReturn(flowOf(mockedLoadFailure), flowOf(mockedLoad))
            openRemovalSheet(PENDING_ID)
            viewModel.handleEvents(removeTapped(PENDING_ID))
            runCurrent()

            // When
            viewModel.viewState.value.error?.onRetry?.invoke()
            runCurrent()

            // Then
            verify(interactor, times(1)).deleteDocument(any())
            verify(interactor, times(2)).getDocuments()
            assertNull(viewModel.viewState.value.error)
        }

    @Test
    fun `Given the last document, When it is deleted, Then the wallet starts again`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.deleteDocument(PENDING_ID))
                .thenReturn(
                    flowOf(DocumentInteractorDeleteDocumentPartialState.AllDocumentsDeleted)
                )
            openRemovalSheet(PENDING_ID)

            // When
            viewModel.handleEvents(removeTapped(PENDING_ID))
            runCurrent()

            // Then
            assertEquals(
                Effect.Navigation.SwitchScreen(
                    screenRoute = StartupScreens.Splash.screenRoute,
                    popUpToScreenRoute = DashboardScreens.Dashboard.screenRoute,
                    inclusive = true,
                ),
                effects.last(),
            )
            assertFalse(viewModel.viewState.value.isDeletingDocument)
            verify(interactor, never()).getDocuments()
        }

    @Test
    fun `Given a failed deletion, When the user retries, Then the document is deleted again`() =
        coroutineRule.runTest {
            // Given
            whenever(interactor.deleteDocument(PENDING_ID)).thenReturn(
                flowOf(DocumentInteractorDeleteDocumentPartialState.Failure("not deleted"))
            )
            openRemovalSheet(PENDING_ID)
            viewModel.handleEvents(removeTapped(PENDING_ID))
            runCurrent()
            val error = viewModel.viewState.value.error
            assertEquals("not deleted", error?.errorSubTitle)
            assertFalse(viewModel.viewState.value.isDeletingDocument)

            // When
            error?.onRetry?.invoke()
            runCurrent()

            // Then
            verify(interactor, times(2)).deleteDocument(PENDING_ID)
            verify(interactor, never()).getDocuments()
        }

    private val refreshEvents = listOf(
        Event.GetDocuments,
        Event.DeferredDocumentStatusChanged(PENDING_ID),
        Event.DeferredDocumentIssued(ISSUED_ID),
    )

    private val mockedDocument = DocumentUi(
        documentIssuanceState = DocumentIssuanceStateUi.Issued,
        uiData = ListItemDataUi(
            itemId = "pid",
            mainContentData = ListItemMainContentDataUi.Text("PID"),
        ),
        documentIdentifier = DocumentIdentifier.MdocPid,
        documentCategory = DocumentCategory.Government,
    )

    private val mockedFilterableDocument = FilterableItem(
        payload = mockedDocument,
        attributes = object : FilterableAttributes {
            override val searchTags = emptyList<String>()
        },
    )

    private val mockedLoad = DocumentInteractorGetDocumentsPartialState.Success(
        allDocuments = FilterableList(items = emptyList()),
    )

    private val mockedLoadFailure =
        DocumentInteractorGetDocumentsPartialState.Failure(error = "not read")

    private val mockedApplyResult = DocumentInteractorFilterPartialState.FilterApplyResult(
        documents = listOf(
            DocumentCategory.Government to listOf(mockedDocument)
        ),
        filters = emptyList(),
        allDefaultFiltersAreSelected = false,
    )

    private fun openFilters() {
        viewModel.handleEvents(Event.FiltersPressed)
        viewModel.handleEvents(Event.BottomSheet.UpdateBottomSheetState(isOpen = true))
        runCurrent()
    }

    private fun openRemovalSheet(documentId: String) {
        viewModel.handleEvents(documentSelected(documentId))
        viewModel.handleEvents(Event.BottomSheet.UpdateBottomSheetState(isOpen = true))
        runCurrent()
    }

    private fun givenUnseenIssuance(documentId: String) {
        unseenDeferredIssuanceIds.value = setOf(documentId)
        runCurrent()
    }

    private fun documentSelected(documentId: String) =
        Event.BottomSheet.DeferredDocument.DeferredNotReadyYet.DocumentSelected(documentId)

    private fun removeTapped(documentId: String) =
        Event.BottomSheet.DeferredDocument.DeferredNotReadyYet.PrimaryButtonPressed(documentId)

    private fun delayedLoad(duration: Duration): Flow<DocumentInteractorGetDocumentsPartialState> =
        flow {
            delay(duration)
            emit(mockedLoad)
        }

    private fun delayedDeletion(): Flow<DocumentInteractorDeleteDocumentPartialState> = flow {
        delay(2.seconds)
        emit(DocumentInteractorDeleteDocumentPartialState.SingleDocumentDeleted)
    }

    private fun runCurrent() = coroutineRule.testScope.testScheduler.runCurrent()

    private fun advanceTimeBy(duration: Duration) =
        coroutineRule.testScope.testScheduler.advanceTimeBy(duration)

    private companion object {
        const val PENDING_ID = "pending"
        const val ISSUED_ID = "issued"
    }
}
