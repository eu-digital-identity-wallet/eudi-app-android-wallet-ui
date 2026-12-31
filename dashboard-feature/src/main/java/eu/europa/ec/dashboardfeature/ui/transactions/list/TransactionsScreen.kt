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

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import eu.europa.ec.dashboardfeature.model.SearchItemUi
import eu.europa.ec.dashboardfeature.ui.transactions.list.model.FilterDateRangeSelectionUi
import eu.europa.ec.dashboardfeature.ui.transactions.list.model.TransactionCategoryUi
import eu.europa.ec.dashboardfeature.ui.transactions.list.model.TransactionFilterIds
import eu.europa.ec.dashboardfeature.ui.transactions.list.model.TransactionUi
import eu.europa.ec.dashboardfeature.ui.transactions.model.TransactionStatusUi
import eu.europa.ec.eudi.rqesui.domain.util.safeLet
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.theme.values.success
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.DatePickerDialogType
import eu.europa.ec.uilogic.component.FiltersDatePickerDialog
import eu.europa.ec.uilogic.component.FiltersSearchBar
import eu.europa.ec.uilogic.component.InlineSnackbar
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.SectionTitle
import eu.europa.ec.uilogic.component.content.BroadcastAction
import eu.europa.ec.uilogic.component.content.ContentScreen
import eu.europa.ec.uilogic.component.content.ScreenNavigateAction
import eu.europa.ec.uilogic.component.preview.PreviewTheme
import eu.europa.ec.uilogic.component.preview.ThemeModePreviews
import eu.europa.ec.uilogic.component.utils.HSpacer
import eu.europa.ec.uilogic.component.utils.LifecycleEffect
import eu.europa.ec.uilogic.component.utils.OncePerViewModelEffect
import eu.europa.ec.uilogic.component.utils.SPACING_LARGE
import eu.europa.ec.uilogic.component.utils.SPACING_MEDIUM
import eu.europa.ec.uilogic.component.utils.SPACING_SMALL
import eu.europa.ec.uilogic.component.utils.VSpacer
import eu.europa.ec.uilogic.component.wrap.ButtonConfig
import eu.europa.ec.uilogic.component.wrap.ButtonType
import eu.europa.ec.uilogic.component.wrap.ExpandableListItemUi
import eu.europa.ec.uilogic.component.wrap.GenericBottomSheet
import eu.europa.ec.uilogic.component.wrap.WrapButton
import eu.europa.ec.uilogic.component.wrap.WrapExpandableCard
import eu.europa.ec.uilogic.component.wrap.WrapExpandableListItem
import eu.europa.ec.uilogic.component.wrap.WrapIcon
import eu.europa.ec.uilogic.component.wrap.WrapIconButton
import eu.europa.ec.uilogic.component.wrap.WrapListItem
import eu.europa.ec.uilogic.component.wrap.WrapListItemDefaults
import eu.europa.ec.uilogic.component.wrap.WrapModalBottomSheet
import eu.europa.ec.uilogic.component.wrap.hide
import eu.europa.ec.uilogic.component.wrap.rememberWrapModalBottomSheetState
import eu.europa.ec.uilogic.extension.finish
import eu.europa.ec.uilogic.extension.paddingFrom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.onEach

typealias DashboardEvent = eu.europa.ec.dashboardfeature.ui.dashboard.Event
typealias OpenSideMenuEvent = eu.europa.ec.dashboardfeature.ui.dashboard.Event.SideMenu.Open

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionsScreen(
    navHostController: NavController,
    viewModel: TransactionsViewModel,
    onDashboardEventSent: (DashboardEvent) -> Unit,
) {
    val state: State by viewModel.viewState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val datePickerDialogConfig = state.datePickerDialogConfig

    val scope = rememberCoroutineScope()
    val bottomSheetState = rememberWrapModalBottomSheetState()

    ContentScreen(
        isLoading = state.isLoading,
        contentErrorConfig = null,
        navigatableAction = ScreenNavigateAction.NONE,
        onBack = { context.finish() },
        topBar = {
            TopBar(
                onDashboardEventSent = onDashboardEventSent
            )
        },
        snackbarHost = { snackbarPaddings ->
            state.error?.let { error ->
                InlineSnackbar(
                    error = error,
                    modifier = Modifier.padding(snackbarPaddings),
                )
            }
        },
        broadcastAction = BroadcastAction(
            intentFilters = listOf(
                Intent.ACTION_DATE_CHANGED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED,
            ),
            callback = { viewModel.setEvent(Event.OnDayChanged) }
        )
    ) { paddingValues ->
        Content(
            state = state,
            effectFlow = viewModel.effect,
            onEventSend = { viewModel.setEvent(it) },
            onNavigationRequested = { navigationEffect ->
                handleNavigationEffect(navigationEffect, navHostController)
            },
            paddingValues = paddingValues,
            coroutineScope = scope,
            modalBottomSheetState = bottomSheetState,
        )

        if (state.isBottomSheetOpen) {
            WrapModalBottomSheet(
                onDismissRequest = {
                    viewModel.setEvent(
                        Event.BottomSheet.UpdateBottomSheetState(
                            isOpen = false
                        )
                    )
                },
                sheetState = bottomSheetState
            ) {
                TransactionsSheetContent(
                    sheetContent = state.sheetContent,
                    filtersUi = state.filtersUi,
                    snapshotFilterDateRangeData = state.snapshotFilterDateRangeSelectionUi,
                    onEventSent = {
                        viewModel.setEvent(it)
                    }
                )
            }
        }

        if (state.isDatePickerDialogVisible) {
            FiltersDatePickerDialog(
                onDateSelected = { millis ->
                    safeLet(
                        datePickerDialogConfig.type,
                        millis,
                    ) { dateSelectionType, safeMillis ->
                        when (dateSelectionType) {
                            DatePickerDialogType.SelectStartDate -> {
                                viewModel.setEvent(
                                    Event.OnStartDateSelected(
                                        selectedDateUtcMillis = safeMillis
                                    )
                                )
                            }

                            DatePickerDialogType.SelectEndDate -> {
                                viewModel.setEvent(
                                    Event.OnEndDateSelected(
                                        selectedDateUtcMillis = safeMillis
                                    )
                                )
                            }
                        }
                    }
                },
                onDismiss = {
                    viewModel.setEvent(
                        Event.DatePickerDialog.UpdateDialogState(isVisible = false)
                    )
                },
                datePickerDialogConfig = datePickerDialogConfig
            )
        }
    }

    OncePerViewModelEffect(viewModel) {
        viewModel.setEvent(Event.Init)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Content(
    state: State,
    effectFlow: Flow<Effect>,
    onEventSend: (Event) -> Unit,
    onNavigationRequested: (navigationEffect: Effect.Navigation) -> Unit,
    paddingValues: PaddingValues,
    coroutineScope: CoroutineScope,
    modalBottomSheetState: SheetState,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .paddingFrom(paddingValues, bottom = false)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = SPACING_MEDIUM.dp),
        ) {
            item {
                val searchItemUi =
                    SearchItemUi(searchLabel = stringResource(R.string.transactions_screen_search_label))
                FiltersSearchBar(
                    placeholder = searchItemUi.searchLabel,
                    onValueChange = { onEventSend(Event.OnSearchQueryChanged(it)) },
                    onFilterClick = { onEventSend(Event.FiltersPressed) },
                    onClearClick = { onEventSend(Event.OnSearchQueryChanged("")) },
                    isFilteringActive = state.isFilteringActive,
                    text = state.searchText
                )
                VSpacer.Large()
            }

            if (state.showNoResultsFound) {
                item {
                    NoResults(modifier = Modifier.fillMaxWidth())
                }
            } else {
                itemsIndexed(items = state.transactionsUi) { index, (documentCategory, documents) ->
                    TransactionCategory(
                        modifier = Modifier.fillMaxWidth(),
                        category = documentCategory,
                        transactions = documents,
                        onEventSend = onEventSend
                    )

                    if (index != state.transactionsUi.lastIndex) {
                        VSpacer.ExtraLarge()
                    }
                }
            }
        }
    }

    LifecycleEffect(
        lifecycleOwner = LocalLifecycleOwner.current,
        lifecycleEvent = Lifecycle.Event.ON_RESUME
    ) {
        onEventSend(Event.OnResume)
    }
    LifecycleEffect(
        lifecycleOwner = LocalLifecycleOwner.current,
        lifecycleEvent = Lifecycle.Event.ON_PAUSE
    ) {
        onEventSend(Event.OnPause)
    }

    LaunchedEffect(Unit) {
        effectFlow.onEach { effect ->
            when (effect) {
                is Effect.Navigation -> onNavigationRequested(effect)

                is Effect.CloseBottomSheet -> {
                    modalBottomSheetState.hide(coroutineScope) {
                        onEventSend(Event.BottomSheet.UpdateBottomSheetState(isOpen = false))
                    }
                }

                is Effect.ShowBottomSheet -> {
                    onEventSend(Event.BottomSheet.UpdateBottomSheetState(isOpen = true))
                }

                is Effect.ShowDatePickerDialog -> {
                    onEventSend(Event.DatePickerDialog.UpdateDialogState(isVisible = true))
                }
            }
        }.collect()
    }
}

private fun handleNavigationEffect(
    navigationEffect: Effect.Navigation,
    navController: NavController,
) {
    when (navigationEffect) {
        is Effect.Navigation.SwitchScreen -> {
            navController.navigate(navigationEffect.screenRoute) {
                popUpTo(navigationEffect.popUpToScreenRoute) {
                    inclusive = navigationEffect.inclusive
                }
            }
        }
    }
}

@Composable
private fun TransactionCategory(
    modifier: Modifier = Modifier,
    category: TransactionCategoryUi,
    transactions: List<TransactionUi>,
    onEventSend: (Event) -> Unit,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(SPACING_MEDIUM.dp)
    ) {
        SectionTitle(
            modifier = Modifier.fillMaxWidth(),
            text = category.displayName ?: stringResource(category.stringResId)
        )

        val transactionMap = remember(key1 = transactions) {
            transactions.associateBy { it.uiData.header.itemId }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(WrapListItemDefaults.GroupedItemSpacing)
        ) {
            transactions.forEachIndexed { index, transactionItem: TransactionUi ->
                WrapListItem(
                    modifier = Modifier.fillMaxWidth(),
                    item = transactionItem.uiData.header,
                    onItemClick = { item ->
                        onEventSend(
                            Event.TransactionItemPressed(itemId = item.itemId)
                        )
                    },
                    overlineTextStyle = { item ->
                        val transactionUi = transactionMap[item.itemId]

                        val overlineTextColor = when (transactionUi?.uiStatus) {
                            TransactionStatusUi.Completed -> MaterialTheme.colorScheme.success
                            TransactionStatusUi.NotCompleted -> MaterialTheme.colorScheme.error
                            null -> MaterialTheme.colorScheme.onSurfaceVariant
                        }

                        MaterialTheme.typography.labelMedium.copy(
                            color = overlineTextColor
                        )
                    },
                    shape = WrapListItemDefaults.groupedShape(
                        index = index,
                        itemCount = transactions.size
                    ),
                )
            }
        }
    }
}

@Composable
private fun NoResults(
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        WrapListItem(
            item = ListItemDataUi(
                itemId = TRANSACTIONS_NO_RESULTS_ITEM_ID,
                mainContentData = ListItemMainContentDataUi.Text(
                    text = stringResource(R.string.transactions_screen_search_no_results)
                ),
            ),
            onItemClick = null,
            modifier = Modifier.fillMaxWidth(),
            mainContentVerticalPadding = SPACING_MEDIUM.dp,
        )
    }
}

@Composable
private fun TopBar(
    onDashboardEventSent: (DashboardEvent) -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                all = SPACING_SMALL.dp
            )
    ) {
        WrapIconButton(
            modifier = Modifier.align(Alignment.CenterStart),
            iconData = AppIcons.Menu,
            customTint = MaterialTheme.colorScheme.onSurface,
        ) {
            onDashboardEventSent(OpenSideMenuEvent)
        }

        Text(
            modifier = Modifier.align(Alignment.Center),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.headlineMedium,
            text = stringResource(R.string.transactions_screen_title)
        )
    }
}

@Composable
private fun TransactionsSheetContent(
    sheetContent: TransactionsBottomSheetContent,
    filtersUi: List<ExpandableListItemUi.NestedListItem>,
    snapshotFilterDateRangeData: FilterDateRangeSelectionUi,
    onEventSent: (event: Event) -> Unit,
) {
    when (sheetContent) {
        is TransactionsBottomSheetContent.Filters -> {
            GenericBottomSheet(
                titleContent = {
                    Text(
                        text = stringResource(R.string.transactions_screen_filters_title),
                        style = MaterialTheme.typography.headlineSmall
                    )
                },
                bodyContent = {
                    var buttonsRowHeight by remember { mutableIntStateOf(0) }

                    Box {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(bottom = with(LocalDensity.current) { buttonsRowHeight.toDp() }),
                            verticalArrangement = Arrangement.spacedBy(SPACING_LARGE.dp)
                        ) {
                            filtersUi.forEach { filter ->
                                when {
                                    filter.header.itemId == TransactionFilterIds.FILTER_BY_TRANSACTION_DATE_GROUP_ID -> {
                                        WrapExpandableCard(
                                            cardCollapsedContent = {
                                                WrapListItem(
                                                    mainContentVerticalPadding = 18.dp,
                                                    item = filter.header,
                                                    onItemClick = {
                                                        onEventSent(
                                                            Event.OnFilterGroupExpansionChanged(
                                                                filter.header.itemId
                                                            )
                                                        )
                                                    },
                                                    mainContentTextStyle = MaterialTheme.typography.bodyLarge.copy(
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    ),
                                                    isExpanded = filter.isExpanded,
                                                )
                                            },
                                            cardExpandedContent = {
                                                Column(
                                                    modifier = Modifier.padding(
                                                        start = 20.dp,
                                                        end = 20.dp,
                                                        bottom = 20.dp,
                                                    ),
                                                    verticalArrangement = Arrangement.spacedBy(
                                                        SPACING_SMALL.dp
                                                    )
                                                ) {
                                                    FiltersDatePickerField(
                                                        dialogType = DatePickerDialogType.SelectStartDate,
                                                        selectDateLabel = stringResource(R.string.transactions_screen_filters_date_from),
                                                        displayedSelectedDate = snapshotFilterDateRangeData.displayedStartDate,
                                                        onEventSent = onEventSent
                                                    )

                                                    FiltersDatePickerField(
                                                        dialogType = DatePickerDialogType.SelectEndDate,
                                                        selectDateLabel = stringResource(R.string.transactions_screen_filters_date_to),
                                                        displayedSelectedDate = snapshotFilterDateRangeData.displayedEndDate,
                                                        onEventSent = onEventSent
                                                    )
                                                }
                                            },
                                            isExpanded = filter.isExpanded,
                                        )
                                    }

                                    filter.nestedItems.isNotEmpty() -> {
                                        WrapExpandableListItem(
                                            header = filter.header,
                                            data = filter.nestedItems,
                                            isItemClickable = { true },
                                            isExpanded = filter.isExpanded,
                                            onExpandedChange = {
                                                onEventSent(
                                                    Event.OnFilterGroupExpansionChanged(it.itemId)
                                                )
                                            },
                                            onItemClick = {
                                                val id = it.itemId
                                                val groupId = filter.header.itemId
                                                onEventSent(
                                                    Event.OnFilterSelectionChanged(
                                                        filterId = id,
                                                        groupId
                                                    )
                                                )
                                            },
                                            addDivider = false,
                                            collapsedMainContentVerticalPadding = 18.dp,
                                            expandedMainContentVerticalPadding = 18.dp,
                                            shape = RoundedCornerShape(12.dp),
                                        )
                                    }
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                                .onGloballyPositioned { coordinates ->
                                    buttonsRowHeight = coordinates.size.height
                                }
                                .padding(top = SPACING_LARGE.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            WrapButton(
                                modifier = Modifier.weight(1f),
                                buttonConfig = ButtonConfig(
                                    type = ButtonType.SECONDARY,
                                    onClick = {
                                        onEventSent(Event.OnFiltersReset)
                                    }
                                )
                            ) {
                                Text(text = stringResource(R.string.transactions_screen_filters_reset))
                            }
                            HSpacer.Small()
                            WrapButton(
                                modifier = Modifier.weight(1f),
                                buttonConfig = ButtonConfig(
                                    type = ButtonType.PRIMARY,
                                    onClick = {
                                        onEventSent(Event.OnFiltersApply)
                                    }
                                )
                            ) {
                                Text(text = stringResource(R.string.transactions_screen_filters_apply))
                            }
                        }
                    }
                }
            )
        }
    }
}

@Composable
fun FiltersDatePickerField(
    modifier: Modifier = Modifier,
    dialogType: DatePickerDialogType,
    selectDateLabel: String,
    displayedSelectedDate: String,
    onEventSent: (event: Event) -> Unit
) {
    OutlinedTextField(
        readOnly = true,
        value = displayedSelectedDate,
        onValueChange = {},
        label = { Text(selectDateLabel) },
        placeholder = { Text(stringResource(R.string.transactions_screen_text_field_date_pattern)) },
        trailingIcon = { WrapIcon(AppIcons.DateRange) },
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest
        ),
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(displayedSelectedDate) {
                awaitEachGesture {
                    awaitFirstDown(pass = PointerEventPass.Initial)
                    val upEvent = waitForUpOrCancellation(pass = PointerEventPass.Initial)
                    if (upEvent != null) {
                        onEventSent(
                            Event.ShowDatePicker(datePickerType = dialogType)
                        )
                    }
                }
            }
    )
}

private const val TRANSACTIONS_NO_RESULTS_ITEM_ID = "noTransactionsId"

@ThemeModePreviews
@Composable
private fun TransactionsScreenPreview() {
    PreviewTheme {
        ContentScreen(
            isLoading = false,
            navigatableAction = ScreenNavigateAction.NONE,
            onBack = { },
            topBar = {
                TopBar(
                    onDashboardEventSent = {}
                )
            },
        ) {}
    }
}