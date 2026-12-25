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

package eu.europa.ec.uilogic.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests what accessibility services read on the filters button of [FiltersSearchBar], whose dot
 * shows that a filter is active.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h800dp")
class TestFiltersSearchBar {

    @get:Rule
    val composeRule = createComposeRule()

    private val filtersDescription = "Filters"

    @Test
    fun `Given an active filter, When accessibility services read the filters button, Then it reads Active`() {
        // Given
        setSearchBar(isFilteringActive = true)

        // Then
        composeRule.onNodeWithContentDescription(filtersDescription)
            .assertHasClickAction()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Active"))
    }

    @Test
    fun `Given no active filter, When accessibility services read the filters button, Then it reads no state`() {
        // Given
        setSearchBar(isFilteringActive = false)

        // Then
        composeRule.onNodeWithContentDescription(filtersDescription)
            .assertHasClickAction()
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
    }

    private fun setSearchBar(isFilteringActive: Boolean) {
        composeRule.setContent {
            MaterialTheme {
                FiltersSearchBar(
                    text = "",
                    placeholder = "Search documents",
                    onValueChange = {},
                    onFilterClick = {},
                    onClearClick = {},
                    isFilteringActive = isFilteringActive,
                )
            }
        }
    }
}
