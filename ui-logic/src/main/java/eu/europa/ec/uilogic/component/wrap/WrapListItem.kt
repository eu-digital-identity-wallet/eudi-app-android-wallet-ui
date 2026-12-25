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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CardColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ClickableArea
import eu.europa.ec.uilogic.component.ListItem
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemLeadingContentDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemSupportingContentDataUi
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
import eu.europa.ec.uilogic.component.preview.PreviewTheme
import eu.europa.ec.uilogic.component.preview.TextLengthPreviewProvider
import eu.europa.ec.uilogic.component.preview.ThemeModePreviews
import eu.europa.ec.uilogic.component.utils.SIZE_SMALL
import eu.europa.ec.uilogic.component.utils.SPACING_MEDIUM

@Immutable
object WrapListItemDefaults {

    val GroupedItemSpacing = 2.dp

    fun groupedShape(index: Int, itemCount: Int): Shape {
        return when {
            itemCount == 1 -> RoundedCornerShape(SIZE_SMALL.dp)

            index == 0 -> RoundedCornerShape(
                topStart = SIZE_SMALL.dp,
                topEnd = SIZE_SMALL.dp
            )

            index == itemCount - 1 -> RoundedCornerShape(
                bottomStart = SIZE_SMALL.dp,
                bottomEnd = SIZE_SMALL.dp
            )

            else -> RectangleShape
        }
    }
}

@Composable
fun WrapListItem(
    modifier: Modifier = Modifier,
    item: ListItemDataUi,
    onItemClick: ((item: ListItemDataUi) -> Unit)?,
    throttleClicks: Boolean = true,
    hideSensitiveContent: Boolean = false,
    mainContentVerticalPadding: Dp? = null,
    contentHorizontalPadding: Dp? = null,
    mainContentTextStyle: TextStyle? = null,
    overlineTextStyle: (@Composable (item: ListItemDataUi) -> TextStyle)? = null,
    clickableAreas: List<ClickableArea>? = null,
    shape: Shape? = null,
    colors: CardColors? = null,
    collectionItemIndex: Int? = null,
    isExpanded: Boolean? = null,
) {
    WrapCard(
        modifier = modifier,
        throttleClicks = throttleClicks,
        shape = shape,
        colors = colors,
    ) {
        ListItem(
            modifier = Modifier.fillMaxWidth(),
            item = item,
            onItemClick = onItemClick,
            hideSensitiveContent = hideSensitiveContent,
            mainContentVerticalPadding = mainContentVerticalPadding,
            contentHorizontalPadding = contentHorizontalPadding,
            mainContentTextStyle = mainContentTextStyle,
            overlineTextStyle = overlineTextStyle?.invoke(item)
                ?: MaterialTheme.typography.labelMedium.copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                ),
            clickableAreas = clickableAreas ?: listOf(ClickableArea.ENTIRE_ROW),
            collectionItemIndex = collectionItemIndex,
            isExpanded = isExpanded,
        )
    }
}

@ThemeModePreviews
@Composable
private fun WrapListItemPreview(
    @PreviewParameter(TextLengthPreviewProvider::class) text: String
) {
    PreviewTheme {
        Column(
            verticalArrangement = Arrangement.spacedBy(SPACING_MEDIUM.dp)
        ) {
            WrapListItem(
                modifier = Modifier.fillMaxWidth(),
                item = ListItemDataUi(
                    itemId = "1",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Main text $text"),
                ),
                onItemClick = {},
            )
            WrapListItem(
                modifier = Modifier.fillMaxWidth(),
                item = ListItemDataUi(
                    itemId = "2",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Main text $text"),
                    overlineText = "",
                    supportingContentData = ListItemSupportingContentDataUi.Text(
                        text = "",
                    ),
                ),
                onItemClick = {},
            )
            WrapListItem(
                modifier = Modifier.fillMaxWidth(),
                item = ListItemDataUi(
                    itemId = "3",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Main text $text"),
                    overlineText = "Overline text $text",
                    supportingContentData = ListItemSupportingContentDataUi.Text(
                        text = "Supporting text $text",
                    ),
                    leadingContentData = ListItemLeadingContentDataUi.Icon(iconData = AppIcons.Sign),
                    trailingContentData = ListItemTrailingContentDataUi.Icon(
                        iconData = AppIcons.KeyboardArrowRight,
                    ),
                ),
                onItemClick = {},
            )
            WrapListItem(
                modifier = Modifier.fillMaxWidth(),
                item = ListItemDataUi(
                    itemId = "4",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Main text $text"),
                    supportingContentData = ListItemSupportingContentDataUi.Text(
                        text = "Supporting text $text",
                    ),
                    trailingContentData = ListItemTrailingContentDataUi.Icon(
                        iconData = AppIcons.KeyboardArrowRight,
                    ),
                ),
                onItemClick = {},
            )
        }
    }
}