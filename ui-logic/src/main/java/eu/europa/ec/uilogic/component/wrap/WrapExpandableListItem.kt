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

package eu.europa.ec.uilogic.component.wrap

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.CardColors
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ClickableArea
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemSupportingContentDataUi
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
import eu.europa.ec.uilogic.component.preview.PreviewTheme
import eu.europa.ec.uilogic.component.preview.ThemeModePreviews
import eu.europa.ec.uilogic.component.utils.SPACING_MEDIUM
import kotlinx.coroutines.launch

sealed class ExpandableListItemUi {
    abstract val header: ListItemDataUi

    data class SingleListItem(
        override val header: ListItemDataUi,
    ) : ExpandableListItemUi()

    data class NestedListItem(
        override val header: ListItemDataUi,
        val nestedItems: List<ExpandableListItemUi>,
        val isExpanded: Boolean,
    ) : ExpandableListItemUi()
}

/**
 * An expandable card that lists [data], with nested groups that expand in turn. A header that takes
 * clicks tells accessibility services whether its card is open.
 *
 * When [data] holds two or more rows and every one ends in a radio button, the open card reports
 * them to accessibility services as one list with each row's position, so that TalkBack reads
 * "1 of 3". Each row sits in its own card surface, which Compose's `selectableGroup` cannot reach.
 *
 * @param shouldBringOpenedIntoView when true, a card or nested group that the user opens is brought into view in the
 * enclosing scrollable container once it has opened: scrolled the least that shows it whole when it fits, its top
 * aligned with the container's top when it is taller. The container must not extend under a bar that covers it.
 */
@Composable
fun WrapExpandableListItem(
    modifier: Modifier = Modifier,
    header: ListItemDataUi,
    data: List<ExpandableListItemUi>,
    onItemClick: ((item: ListItemDataUi) -> Unit)?,
    isItemClickable: (ListItemDataUi) -> Boolean,
    hideSensitiveContent: Boolean = false,
    isExpanded: Boolean,
    onExpandedChange: ((item: ListItemDataUi) -> Unit)?,
    throttleClicks: Boolean = true,
    collapsedMainContentVerticalPadding: Dp? = null,
    collapsedClickableAreas: List<ClickableArea>? = null,
    expandedMainContentVerticalPadding: Dp? = null,
    expandedClickableAreas: List<ClickableArea>? = null,
    addDivider: Boolean = true,
    shape: Shape? = null,
    colors: CardColors? = null,
    shouldBringOpenedIntoView: Boolean = false,
) {
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val coroutineScope = rememberCoroutineScope()
    val isRadioGroup = isRadioButtonGroup(data)

    WrapExpandableCard(
        modifier = if (shouldBringOpenedIntoView) {
            modifier.bringIntoViewRequester(bringIntoViewRequester)
        } else {
            modifier
        },
        isExpanded = isExpanded,
        throttleClicks = throttleClicks,
        shape = shape,
        colors = colors,
        onExpandedChange = null,
        onExpandFinished = if (shouldBringOpenedIntoView) {
            { coroutineScope.launch { bringIntoViewRequester.bringIntoView() } }
        } else {
            null
        },
        expandedContentModifier = if (isRadioGroup) {
            Modifier.semantics {
                collectionInfo = CollectionInfo(rowCount = data.size, columnCount = 1)
            }
        } else {
            Modifier
        },
        cardCollapsedContent = {
            ExpandableListItemHeader(
                modifier = Modifier.fillMaxWidth(),
                item = header,
                isExpanded = isExpanded,
                onExpandedChange = onExpandedChange,
                throttleClicks = throttleClicks,
                mainContentVerticalPadding = collapsedMainContentVerticalPadding,
                clickableAreas = collapsedClickableAreas,
                colors = colors,
            )
        },
        cardExpandedContent = {
            data.forEachIndexed { index, listItem ->
                when (listItem) {
                    is ExpandableListItemUi.SingleListItem -> {
                        WrapListItem(
                            modifier = Modifier.fillMaxWidth(),
                            item = listItem.header,
                            onItemClick = onItemClick.takeIf { isItemClickable(listItem.header) },
                            throttleClicks = throttleClicks,
                            hideSensitiveContent = hideSensitiveContent,
                            mainContentVerticalPadding = expandedMainContentVerticalPadding,
                            clickableAreas = expandedClickableAreas,
                            shape = RectangleShape,
                            colors = colors,
                            collectionItemIndex = index.takeIf { isRadioGroup },
                        )
                    }

                    is ExpandableListItemUi.NestedListItem -> {
                        WrapExpandableListItem(
                            modifier = Modifier.fillMaxWidth(),
                            header = listItem.header,
                            data = listItem.nestedItems,
                            onItemClick = onItemClick,
                            isItemClickable = isItemClickable,
                            onExpandedChange = onExpandedChange,
                            throttleClicks = throttleClicks,
                            hideSensitiveContent = hideSensitiveContent,
                            isExpanded = listItem.isExpanded,
                            collapsedMainContentVerticalPadding = collapsedMainContentVerticalPadding,
                            collapsedClickableAreas = collapsedClickableAreas,
                            expandedMainContentVerticalPadding = expandedMainContentVerticalPadding,
                            expandedClickableAreas = expandedClickableAreas,
                            shape = RectangleShape,
                            colors = colors,
                            shouldBringOpenedIntoView = shouldBringOpenedIntoView,
                        )
                    }
                }

                if (addDivider && index < data.lastIndex) {
                    HorizontalDivider(modifier = Modifier.padding(horizontal = SPACING_MEDIUM.dp))
                }
            }
        }
    )
}

/**
 * True when [items] are two or more rows that all end in a radio button, the rows that
 * [WrapExpandableListItem] reports to accessibility services as one list.
 */
private fun isRadioButtonGroup(items: List<ExpandableListItemUi>): Boolean =
    items.size > 1 && items.all { item ->
        item is ExpandableListItemUi.SingleListItem &&
                item.header.trailingContentData is ListItemTrailingContentDataUi.RadioButton
    }

@Composable
private fun ExpandableListItemHeader(
    modifier: Modifier,
    item: ListItemDataUi,
    isExpanded: Boolean,
    onExpandedChange: ((ListItemDataUi) -> Unit)?,
    throttleClicks: Boolean,
    mainContentVerticalPadding: Dp?,
    clickableAreas: List<ClickableArea>?,
    colors: CardColors?,
) {
    WrapListItem(
        modifier = modifier,
        item = item,
        onItemClick = onExpandedChange,
        throttleClicks = throttleClicks,
        hideSensitiveContent = false,
        mainContentVerticalPadding = mainContentVerticalPadding,
        clickableAreas = clickableAreas,
        shape = RectangleShape,
        colors = colors,
        mainContentTextStyle = MaterialTheme.typography.bodyLarge.copy(
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        ),
        isExpanded = isExpanded,
    )
}

@ThemeModePreviews
@Composable
private fun WrapExpandableListItemPreview() {
    PreviewTheme {
        val data = ExpandableListItemUi.NestedListItem(
            header = ListItemDataUi(
                itemId = "0",
                mainContentData = ListItemMainContentDataUi.Text(text = "Digital ID"),
                supportingContentData = ListItemSupportingContentDataUi.Text(
                    text = stringResource(R.string.request_collapsed_supporting_text),
                ),
                trailingContentData = ListItemTrailingContentDataUi.Icon(
                    iconData = AppIcons.KeyboardArrowDown
                ),
            ),
            isExpanded = true,
            nestedItems = listOf(
                ExpandableListItemUi.SingleListItem(
                    ListItemDataUi(
                        itemId = "1",
                        overlineText = "Family name",
                        mainContentData = ListItemMainContentDataUi.Text(text = "Doe"),
                    )
                ),
                ExpandableListItemUi.SingleListItem(
                    ListItemDataUi(
                        itemId = "1",
                        overlineText = "Given Name",
                        mainContentData = ListItemMainContentDataUi.Text(text = "Doe"),
                    )
                ),
            )
        )

        WrapExpandableListItem(
            header = data.header,
            data = listOf(data),
            isExpanded = true,
            onExpandedChange = {},
            onItemClick = {},
            isItemClickable = { true },
        )
    }
}