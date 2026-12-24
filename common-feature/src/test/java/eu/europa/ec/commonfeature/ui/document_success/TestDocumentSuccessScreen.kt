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

package eu.europa.ec.commonfeature.ui.document_success

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
import eu.europa.ec.uilogic.component.content.ContentHeaderConfig
import eu.europa.ec.uilogic.component.wrap.ExpandableListItemUi
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests which cards of the success screen take clicks ([Content]).
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1600dp")
class TestDocumentSuccessScreen {

    @get:Rule
    val composeRule = createComposeRule()

    /**
     * A document that was shared without claims has a card without an arrow: there is nothing to
     * open, so only the other card takes a click.
     */
    @Test
    fun `Given a card without an arrow, When the documents are shown, Then only the other card takes clicks`() {
        // When
        setItems(
            item(name = "Digital ID", hasArrow = true),
            item(name = "Diploma", hasArrow = false),
        )

        // Then
        card(name = "Digital ID").assertExists()
        card(name = "Diploma").assertDoesNotExist()
    }

    /** The card of [name] that takes clicks; the panel around the cards is a disabled one. */
    private fun card(name: String): SemanticsNodeInteraction =
        composeRule.onNode(hasText(name) and hasClickAction() and isEnabled())

    private fun setItems(vararg items: ExpandableListItemUi.NestedListItem) {
        composeRule.setContent {
            MaterialTheme {
                Content(
                    state = State(
                        headerConfig = ContentHeaderConfig(description = null),
                        items = items.toList(),
                    ),
                    effectFlow = emptyFlow(),
                    onEventSend = {},
                    onNavigationRequested = {},
                    paddingValues = PaddingValues(0.dp),
                )
            }
        }
    }

    private fun item(name: String, hasArrow: Boolean): ExpandableListItemUi.NestedListItem =
        ExpandableListItemUi.NestedListItem(
            header = ListItemDataUi(
                itemId = name,
                mainContentData = ListItemMainContentDataUi.Text(text = name),
                trailingContentData = if (hasArrow) {
                    ListItemTrailingContentDataUi.Icon(iconData = AppIcons.KeyboardArrowDown)
                } else {
                    null
                },
            ),
            nestedItems = emptyList(),
            isExpanded = false,
        )
}
