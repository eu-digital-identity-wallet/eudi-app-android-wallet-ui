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

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavController
import androidx.test.core.app.ApplicationProvider
import eu.europa.ec.businesslogic.validator.model.SortOrder
import eu.europa.ec.dashboardfeature.interactor.TransactionInteractorFilterPartialState
import eu.europa.ec.dashboardfeature.interactor.TransactionsInteractor
import eu.europa.ec.dashboardfeature.ui.transactions.list.model.TransactionFilterIds
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
import eu.europa.ec.uilogic.component.wrap.ExpandableListItemUi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TestTransactionsScreen {

    @get:Rule
    val composeRule = createComposeRule()

    private val dateFilter = ExpandableListItemUi.NestedListItem(
        header = ListItemDataUi(
            itemId = TransactionFilterIds.FILTER_BY_TRANSACTION_DATE_GROUP_ID,
            mainContentData = ListItemMainContentDataUi.Text(text = "Date"),
            trailingContentData = ListItemTrailingContentDataUi.Icon(
                iconData = AppIcons.KeyboardArrowDown,
            ),
        ),
        nestedItems = emptyList(),
        isExpanded = false,
    )

    /**
     * 1. The user opens the filters. The date filter is closed.
     * 2. The user taps it.
     *
     * Expected result:
     * Accessibility services read it as "Collapsed" and then as "Expanded".
     */
    @Test
    fun `Given the closed date filter, When it is tapped, Then accessibility services read that it is open`() {
        // Given
        openFilters()
        composeRule.onNodeWithText("Date").assert(hasState("Collapsed"))

        // When
        composeRule.onNodeWithText("Date").performClick()

        // Then
        composeRule.onNodeWithText("Date").assert(hasState("Expanded"))
    }

    private fun openFilters() {
        val interactor = mock<TransactionsInteractor> {
            on { getTransactions() } doReturn emptyFlow()
            on { onFilterStateChange() } doReturn flowOf(
                TransactionInteractorFilterPartialState.FilterUpdateResult(
                    filters = listOf(dateFilter),
                    sortOrder = SortOrder.Descending(isDefault = true),
                )
            )
        }
        val viewModel = TransactionsViewModel(interactor = interactor)
        composeRule.setContent {
            TransactionsScreen(
                navHostController = NavController(
                    ApplicationProvider.getApplicationContext<Context>()
                ),
                viewModel = viewModel,
                onDashboardEventSent = {},
            )
        }
        composeRule.runOnIdle { viewModel.setEvent(Event.FiltersPressed) }
        composeRule.waitForIdle()
    }

    private fun hasState(description: String): SemanticsMatcher =
        SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, description)
}
