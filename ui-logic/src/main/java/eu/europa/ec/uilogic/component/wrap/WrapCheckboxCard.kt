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

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemLeadingContentDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemSupportingContentDataUi
import eu.europa.ec.uilogic.component.preview.PreviewTheme
import eu.europa.ec.uilogic.component.preview.ThemeModePreviews
import eu.europa.ec.uilogic.component.utils.SPACING_EXTRA_SMALL
import eu.europa.ec.uilogic.component.utils.SPACING_SMALL

@Stable
object WrapCheckboxCardDefaults {

    val UNCHECKED_BORDER_WIDTH = 1.dp

    val MIN_HEADER_HEIGHT = 48.dp
}

/**
 * A card the user can pick together with others like it: a checkbox and [title] above the caller's
 * [content].
 *
 * Only the title row changes the choice, so [content] takes clicks of its own. To accessibility
 * services that row is one checkbox, named by [title] and [contentName], because the cards of a
 * group share their title.
 *
 * @param isEnabled False when the user cannot change the choice; the checkbox and the border are
 * then grey.
 * @param headerModifier Applied to the title row.
 */
@Composable
fun WrapCheckboxCard(
    modifier: Modifier = Modifier,
    title: String,
    contentName: String,
    isChecked: Boolean,
    isEnabled: Boolean,
    onCheckedChange: () -> Unit,
    headerModifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val isHighlighted = isChecked && isEnabled
    val shape = RoundedCornerShape(WrapSelectableCardDefaults.CORNER_RADIUS)
    val borderWidth by animateDpAsState(
        targetValue = if (isHighlighted) {
            WrapSelectableCardDefaults.SELECTED_BORDER_WIDTH
        } else {
            WrapCheckboxCardDefaults.UNCHECKED_BORDER_WIDTH
        },
        label = "wrapCheckboxCardBorderWidth",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isHighlighted) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.outlineVariant
        },
        label = "wrapCheckboxCardBorderColor",
    )

    WrapCard(
        modifier = modifier,
        shape = shape,
        border = BorderStroke(
            width = borderWidth,
            color = borderColor,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(SPACING_SMALL.dp),
            verticalArrangement = Arrangement.spacedBy(SPACING_EXTRA_SMALL.dp),
        ) {
            WrapListItem(
                modifier = headerModifier
                    .heightIn(min = WrapCheckboxCardDefaults.MIN_HEADER_HEIGHT)
                    .clip(shape)
                    .toggleable(
                        value = isChecked,
                        enabled = isEnabled,
                        role = Role.Checkbox,
                        onValueChange = { onCheckedChange() },
                    )
                    .semantics { contentDescription = "$title, $contentName" },
                item = ListItemDataUi(
                    itemId = title,
                    mainContentData = ListItemMainContentDataUi.Text(text = title),
                    leadingContentData = ListItemLeadingContentDataUi.Checkbox(
                        checkboxData = CheckboxDataUi(
                            isChecked = isChecked,
                            enabled = isEnabled,
                            onCheckedChange = null,
                        ),
                    ),
                ),
                onItemClick = null,
                mainContentVerticalPadding =
                    WrapSelectableCardDefaults.MAIN_CONTENT_VERTICAL_PADDING,
            )
            content()
        }
    }
}

@ThemeModePreviews
@Composable
private fun WrapCheckboxCardPreview() {
    PreviewTheme {
        Column(
            verticalArrangement = Arrangement.spacedBy(SPACING_SMALL.dp),
        ) {
            listOf(true to true, false to true, true to false).forEach { (isChecked, isEnabled) ->
                WrapCheckboxCard(
                    title = "Share this document",
                    contentName = "PID (SD-JWT VC)",
                    isChecked = isChecked,
                    isEnabled = isEnabled,
                    onCheckedChange = {},
                ) {
                    WrapListItem(
                        item = ListItemDataUi(
                            itemId = "0",
                            mainContentData = ListItemMainContentDataUi.Text(
                                text = "PID (SD-JWT VC)"
                            ),
                            supportingContentData = ListItemSupportingContentDataUi.Text(
                                text = "View details",
                            )
                        ),
                        onItemClick = null,
                    )
                }
            }
        }
    }
}
