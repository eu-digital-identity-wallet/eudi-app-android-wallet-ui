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

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.skydoves.cloudy.cloudy
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.uilogic.component.ClickableArea.ENTIRE_ROW
import eu.europa.ec.uilogic.component.ClickableArea.TRAILING_CONTENT
import eu.europa.ec.uilogic.component.preview.PreviewTheme
import eu.europa.ec.uilogic.component.preview.ThemeModePreviews
import eu.europa.ec.uilogic.component.utils.DEFAULT_ICON_SIZE
import eu.europa.ec.uilogic.component.utils.ICON_SIZE_40
import eu.europa.ec.uilogic.component.utils.SIZE_MEDIUM
import eu.europa.ec.uilogic.component.utils.SPACING_MEDIUM
import eu.europa.ec.uilogic.component.utils.SPACING_SMALL
import eu.europa.ec.uilogic.component.wrap.CheckboxDataUi
import eu.europa.ec.uilogic.component.wrap.RadioButtonDataUi
import eu.europa.ec.uilogic.component.wrap.SwitchDataUi
import eu.europa.ec.uilogic.component.wrap.TextConfig
import eu.europa.ec.uilogic.component.wrap.TextStyleKey
import eu.europa.ec.uilogic.component.wrap.WrapAsyncImage
import eu.europa.ec.uilogic.component.wrap.WrapCheckbox
import eu.europa.ec.uilogic.component.wrap.WrapIcon
import eu.europa.ec.uilogic.component.wrap.WrapIconButton
import eu.europa.ec.uilogic.component.wrap.WrapRadioButton
import eu.europa.ec.uilogic.component.wrap.WrapSwitch
import eu.europa.ec.uilogic.component.wrap.WrapText

/**
 * Represents the data displayed within a single item in a list.
 *
 * This class encapsulates all the information needed to render a list item,
 * including its content, optional visual elements like leading/trailing icons or checkboxes,
 * and any associated data.
 *
 * @param itemId A unique identifier for this specific list item. This is crucial for identifying
 * the item within the list, especially when handling interactions.
 * @param mainContentData The primary content displayed in the list item. This is typically text
 * but could be other UI elements. See [ListItemMainContentDataUi] for details on how to structure
 * the main content.
 * @param overlineText Optional text displayed above the `mainContentData`, providing context
 * or a brief heading for the item.
 * @param supportingContentData Optional data for content displayed below the `mainContentData`,
 * offering additional details or description to supplement the main content. See
 * [ListItemSupportingContentDataUi] for details on supported supporting content types.
 * @param leadingContentData Optional data for content displayed at the beginning of the list item.
 * This could be an icon, image, or other visual element. See [ListItemLeadingContentDataUi]
 * for details on supported leading content types.
 * @param trailingContentData Optional data for content displayed at the end of the list item.
 * This could be an icon, checkbox, or other interactive element. See [ListItemTrailingContentDataUi]
 * for details on supported trailing content types.
 */
data class ListItemDataUi(
    val itemId: String,
    val mainContentData: ListItemMainContentDataUi,
    val overlineText: String? = null,
    val supportingContentData: ListItemSupportingContentDataUi? = null,
    val leadingContentData: ListItemLeadingContentDataUi? = null,
    val trailingContentData: ListItemTrailingContentDataUi? = null,
)

/**
 * Represents the main content data for an item in a list.
 * This sealed class provides different types of content that can be displayed:
 * - [Text]: Simple text content.
 * - [Image]: An image represented as a Base64 encoded string.
 */
sealed class ListItemMainContentDataUi {
    data class Text(val text: String) : ListItemMainContentDataUi()
    data class Image(val base64Image: String) : ListItemMainContentDataUi()
}

/**
 * Represents the supporting content displayed below a list item's main content.
 *
 * @property textColorKey Optional [ThemeColorKey] for the supporting content, resolved at
 * render time. When null, [ListItem] renders it with the default supporting text color,
 * `onSurfaceVariant`.
 */
sealed class ListItemSupportingContentDataUi {
    abstract val textColorKey: ThemeColorKey?

    data class Text(
        val text: String,
        val maxLines: Int = 1,
        override val textColorKey: ThemeColorKey? = null,
    ) : ListItemSupportingContentDataUi()
}

/**
 * Represents data for the leading content within a list item.
 *
 * This sealed class provides a structured way to define the different types of
 * content that can be displayed at the leading edge of a list item. It supports
 * icons, user images (loaded from base64 strings), images loaded asynchronously
 * from URLs, radio buttons (for single-choice rows such as selectable cards'
 * headers), and checkboxes (for the headers of checkbox cards).
 *
 * Each subclass of `ListItemLeadingContentData` represents a distinct type of
 * leading content, allowing for flexible and varied visual elements in lists.
 *
 * @property size The size (width and height) of the leading content in dp. This determines
 *                 the visual dimensions of the icon, image, etc.
 */
sealed class ListItemLeadingContentDataUi {
    abstract val size: Int?

    data class Icon(
        override val size: Int = DEFAULT_ICON_SIZE,
        val iconData: IconDataUi,
        val tint: ThemeColorKey? = null,
    ) : ListItemLeadingContentDataUi()

    data class UserImage(
        override val size: Int = ICON_SIZE_40,
        val userBase64Image: String,
    ) : ListItemLeadingContentDataUi()

    data class AsyncImage(
        override val size: Int = ICON_SIZE_40,
        val imageUrl: String,
        val contentDescription: String?,
        val errorImage: IconDataUi? = null,
        val placeholderImage: IconDataUi? = null,
    ) : ListItemLeadingContentDataUi()

    data class RadioButton(
        override val size: Int? = null,
        val radioButtonData: RadioButtonDataUi,
    ) : ListItemLeadingContentDataUi()

    data class Checkbox(
        override val size: Int? = null,
        val checkboxData: CheckboxDataUi,
    ) : ListItemLeadingContentDataUi()
}

/**
 * Represents the data for the trailing content of a list item.
 *
 * This sealed class defines the possible types of trailing content that can be displayed
 * in a list item, allowing for different visual elements such as icons, checkboxes, and
 * radio buttons.
 *
 * The possible types are:
 *  - [Icon]: Represents an icon to be displayed as trailing content.
 *  - [Checkbox]: Represents a checkbox to be displayed as trailing content.
 *  - [RadioButton]: Represents a radio button to be displayed as trailing content.
 *  - [Switch]: Represents a switch to be displayed as trailing content.
 *  - [TextWithIcon]: Represents text and an icon to be displayed as trailing content.
 */
sealed class ListItemTrailingContentDataUi {
    data class Icon(
        val iconData: IconDataUi,
        val tint: ThemeColorKey? = null,
    ) : ListItemTrailingContentDataUi()

    data class Checkbox(
        val checkboxData: CheckboxDataUi,
        val tint: ThemeColorKey? = null,
    ) : ListItemTrailingContentDataUi()

    data class RadioButton(val radioButtonData: RadioButtonDataUi) : ListItemTrailingContentDataUi()
    data class Switch(val switchData: SwitchDataUi) : ListItemTrailingContentDataUi()
    data class TextWithIcon(
        val text: String,
        val iconData: IconDataUi,
        val tint: ThemeColorKey? = null,
    ) : ListItemTrailingContentDataUi()
}

/**
 * Represents the clickable area of a [ListItem].
 *
 * This enum defines the regions within a [ListItem] that respond to user clicks.
 *
 * @property ENTIRE_ROW  The entire row of the [ListItem] is clickable.
 * @property TRAILING_CONTENT The trailing content (e.g., an icon or checkbox) of the [ListItem] is clickable.
 */
enum class ClickableArea {
    ENTIRE_ROW, TRAILING_CONTENT,
}

/**
 * A composable function that displays a list item with various content options.
 *
 * This function provides a flexible way to display list items with customizable content,
 * including leading and trailing elements, main and supporting text, and optional image content.
 * It also supports hiding sensitive content by blurring it.
 *
 * **Content Customization:**
 * - **Leading Content:** Can be an icon or a user image specified by [ListItemDataUi.leadingContentData].
 * - **Main Content:** Can be text or an image specified by [ListItemDataUi.mainContentData].
 * - **Supporting Content:** Provides additional information below the main content, specified by [ListItemDataUi.supportingContentData].
 * - **Trailing Content:** Can be a checkbox or an icon specified by [ListItemDataUi.trailingContentData].
 * - **Overline Text:**  Displays text above the main content, specified by [ListItemDataUi.overlineText].
 *
 * **Sensitivity Handling:**
 * - If `hideSensitiveContent` is true, the leading and the main content are blurred, on every
 *   Android version.
 * - Accessibility services do not get the hidden content either: they read "Hidden" in place of the
 *   main content and skip the leading content. The overline text, which names the content, is still
 *   read.
 *
 * **Click Handling:**
 * - `onItemClick` is invoked when a clickable area of the item is clicked. It receives the [ListItemDataUi] object as a parameter.
 *   This allows you to handle item clicks and perform actions based on the selected item.
 * - `clickableAreas` defines which areas of the list item are clickable. By default, only the trailing content is clickable.
 *    You can set it to [ClickableArea.ENTIRE_ROW] to make the entire row clickable, or provide a custom list of clickable areas.
 * - A trailing checkbox, radio button or switch that takes no clicks of its own
 *   ([ClickableArea.TRAILING_CONTENT] is not in `clickableAreas`) reports neither its role nor
 *   its state, so the row reports both to accessibility services: it acts as that control when it
 *   takes the click, and otherwise reports the control's state read-only, as disabled when the
 *   control is disabled. Touch input is the same as on a plain clickable row.
 *
 * @param item The [ListItemDataUi] object containing the data to display in the list item.
 * @param onItemClick An optional lambda function that is invoked when a clickable area of the item is clicked.
 * @param modifier A [Modifier] that can be used to customize the appearance of the list item.
 * @param hideSensitiveContent A boolean flag indicating whether to hide sensitive content by blurring it. Defaults to false.
 * @param mainContentVerticalPadding An optional value specifying the vertical padding
 * @param contentHorizontalPadding Horizontal row padding; null keeps the default 16.dp.
 * @param collectionItemIndex The row's index in a group of rows that accessibility services are
 * told is a list, such as a radio-button group, so that TalkBack reads its position ("1 of 3");
 * null for a row outside such a group.
 * @param isExpanded For a row whose click opens and closes content below it, whether that content
 * is open, so that TalkBack reads "Expanded" or "Collapsed"; null for any other row. A row that
 * takes no clicks reports no such state.
 */
@Composable
fun ListItem(
    item: ListItemDataUi,
    onItemClick: ((item: ListItemDataUi) -> Unit)?,
    modifier: Modifier = Modifier,
    hideSensitiveContent: Boolean = false,
    mainContentVerticalPadding: Dp? = null,
    contentHorizontalPadding: Dp? = null,
    clickableAreas: List<ClickableArea> = listOf(TRAILING_CONTENT),
    overlineTextStyle: TextStyle = MaterialTheme.typography.labelMedium.copy(
        color = MaterialTheme.colorScheme.onSurfaceVariant
    ),
    mainContentTextStyle: TextStyle? = null,
    collectionItemIndex: Int? = null,
    isExpanded: Boolean? = null,
) {
    val textOverflow = TextOverflow.Ellipsis
    val mainTextStyle = mainContentTextStyle ?: MaterialTheme.typography.bodyLarge.copy(
        color = MaterialTheme.colorScheme.onSurface
    )

    val blurModifier = if (hideSensitiveContent && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Modifier.blur(10.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
    } else if (hideSensitiveContent) {
        Modifier.cloudy(radius = 20)
    } else {
        Modifier
    }

    val hiddenContentDescription = stringResource(R.string.content_description_hidden_value)
    val leadingContentVisibilityModifier = if (hideSensitiveContent) {
        blurModifier.clearAndSetSemantics { }
    } else {
        Modifier
    }
    val mainContentVisibilityModifier = if (hideSensitiveContent) {
        blurModifier.clearAndSetSemantics { contentDescription = hiddenContentDescription }
    } else {
        Modifier
    }

    // Determines the appropriate click handling for a list item's row based on its trailing content.
    // - If the trailing content is a radiobutton, checkbox or switch, the handling is only enabled if it is enabled.
    // - If the trailing content is an icon, or there is no trailing content, the handling is always the provided `onItemClick` function.
    val handleRowItemClick = when (val trailingContentData = item.trailingContentData) {
        is ListItemTrailingContentDataUi.RadioButton ->
            if (trailingContentData.radioButtonData.enabled) onItemClick
            else null

        is ListItemTrailingContentDataUi.Checkbox ->
            if (trailingContentData.checkboxData.enabled) onItemClick
            else null

        is ListItemTrailingContentDataUi.Switch ->
            if (trailingContentData.switchData.enabled) onItemClick
            else null

        is ListItemTrailingContentDataUi.Icon -> onItemClick
        is ListItemTrailingContentDataUi.TextWithIcon -> onItemClick
        null -> onItemClick
    }
    val onRowClick = if (clickableAreas.contains(ENTIRE_ROW) && handleRowItemClick != null) {
        { handleRowItemClick(item) }
    } else {
        null
    }
    val expansionStateDescription = isExpanded?.let { safeIsExpanded ->
        stringResource(
            if (safeIsExpanded) R.string.content_description_expanded
            else R.string.content_description_collapsed
        )
    }

    with(item) {
        Row(
            modifier = Modifier
                .applyRowSemantics(
                    trailingContentData = trailingContentData
                        .takeUnless { clickableAreas.contains(TRAILING_CONTENT) },
                    expansionStateDescription = expansionStateDescription,
                    onRowClick = onRowClick,
                )
                .then(
                    other = if (collectionItemIndex != null) {
                        Modifier.semantics {
                            collectionItemInfo = CollectionItemInfo(
                                rowIndex = collectionItemIndex,
                                rowSpan = 1,
                                columnIndex = 0,
                                columnSpan = 1,
                            )
                        }
                    } else {
                        Modifier
                    }
                )
                .then(
                    other = modifier.padding(
                        horizontal = contentHorizontalPadding ?: SPACING_MEDIUM.dp
                    )
                ),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Leading Content
            leadingContentData?.let { safeLeadingContentData ->
                val leadingContentModifier = Modifier
                    .padding(end = SIZE_MEDIUM.dp)
                    .then(
                        other = safeLeadingContentData.size?.let { safeLeadingContentDataSize ->
                            Modifier.size(safeLeadingContentDataSize.dp)
                        } ?: Modifier
                    )
                    .then(leadingContentVisibilityModifier)

                when (safeLeadingContentData) {
                    is ListItemLeadingContentDataUi.Icon -> WrapIcon(
                        modifier = leadingContentModifier,
                        iconData = safeLeadingContentData.iconData,
                        customTint = safeLeadingContentData.tint?.toColor()
                            ?: MaterialTheme.colorScheme.primary,
                    )

                    is ListItemLeadingContentDataUi.UserImage -> ImageOrPlaceholder(
                        modifier = leadingContentModifier,
                        base64Image = safeLeadingContentData.userBase64Image,
                    )

                    is ListItemLeadingContentDataUi.AsyncImage -> WrapAsyncImage(
                        modifier = leadingContentModifier,
                        source = safeLeadingContentData.imageUrl,
                        error = safeLeadingContentData.errorImage,
                        placeholder = safeLeadingContentData.placeholderImage,
                        contentDescription = safeLeadingContentData.contentDescription
                    )

                    is ListItemLeadingContentDataUi.RadioButton -> WrapRadioButton(
                        modifier = leadingContentModifier,
                        radioButtonData = safeLeadingContentData.radioButtonData,
                    )

                    is ListItemLeadingContentDataUi.Checkbox -> WrapCheckbox(
                        modifier = leadingContentModifier,
                        checkboxData = safeLeadingContentData.checkboxData,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = mainContentVerticalPadding ?: SPACING_SMALL.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.Start
            ) {
                // Overline Text
                overlineText?.let { safeOverlineText ->
                    Text(
                        text = safeOverlineText,
                        style = overlineTextStyle,
                    )
                }

                // Main Content
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when (mainContentData) {
                        is ListItemMainContentDataUi.Image -> ImageOrPlaceholder(
                            modifier = Modifier
                                .wrapContentWidth()
                                .padding(top = SPACING_SMALL.dp)
                                .then(mainContentVisibilityModifier),
                            base64Image = mainContentData.base64Image,
                            contentScale = ContentScale.Fit,
                        )

                        is ListItemMainContentDataUi.Text -> Text(
                            modifier = Modifier
                                .weight(1f)
                                .then(mainContentVisibilityModifier),
                            text = mainContentData.text,
                            style = mainTextStyle,
                            overflow = textOverflow,
                        )
                    }

                    if (trailingContentData is ListItemTrailingContentDataUi.TextWithIcon) {
                        WrapText(
                            modifier = Modifier
                                .padding(start = SIZE_MEDIUM.dp),
                            text = trailingContentData.text,
                            textConfig = TextConfig(
                                styleKey = TextStyleKey.LabelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = Int.MAX_VALUE,
                            )
                        )

                        WrapIconButton(
                            modifier = Modifier
                                .padding(start = SPACING_SMALL.dp)
                                .size(DEFAULT_ICON_SIZE.dp),
                            iconData = trailingContentData.iconData,
                            customTint = trailingContentData.tint?.toColor()
                                ?: MaterialTheme.colorScheme.primary,
                            onClick = if (clickableAreas.contains(TRAILING_CONTENT)) {
                                { onItemClick?.invoke(item) }
                            } else null,
                            throttleClicks = false,
                        )
                    }
                }

                // Supporting Content
                supportingContentData?.let { safeSupportingContentData ->
                    when (safeSupportingContentData) {
                        is ListItemSupportingContentDataUi.Text -> Text(
                            text = safeSupportingContentData.text,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = safeSupportingContentData.textColorKey?.toColor()
                                    ?: MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            maxLines = safeSupportingContentData.maxLines,
                            overflow = textOverflow,
                        )
                    }
                }
            }

            // Trailing Content
            trailingContentData?.let { safeTrailingContentData ->
                when (safeTrailingContentData) {
                    is ListItemTrailingContentDataUi.Checkbox -> WrapCheckbox(
                        checkboxData = safeTrailingContentData.checkboxData.copy(
                            onCheckedChange = if (clickableAreas.contains(TRAILING_CONTENT)) {
                                { onItemClick?.invoke(item) }
                            } else null
                        ),
                        modifier = Modifier.padding(start = SIZE_MEDIUM.dp),
                        checkboxColors = safeTrailingContentData.tint?.let { safeTint ->
                            val checkboxColor = safeTint.toColor()
                            CheckboxDefaults.colors(
                                checkedColor = checkboxColor,
                                uncheckedColor = checkboxColor,
                            )
                        }
                    )

                    is ListItemTrailingContentDataUi.Icon -> WrapIconButton(
                        modifier = Modifier
                            .padding(start = SIZE_MEDIUM.dp)
                            .size(DEFAULT_ICON_SIZE.dp),
                        iconData = safeTrailingContentData.iconData,
                        customTint = safeTrailingContentData.tint?.toColor()
                            ?: MaterialTheme.colorScheme.primary,
                        onClick = if (clickableAreas.contains(TRAILING_CONTENT)) {
                            { onItemClick?.invoke(item) }
                        } else null,
                        throttleClicks = false,
                    )

                    is ListItemTrailingContentDataUi.RadioButton -> WrapRadioButton(
                        radioButtonData = safeTrailingContentData.radioButtonData.copy(
                            onCheckedChange = if (clickableAreas.contains(TRAILING_CONTENT)) {
                                { onItemClick?.invoke(item) }
                            } else null
                        ),
                        modifier = Modifier.padding(start = SIZE_MEDIUM.dp),
                    )

                    is ListItemTrailingContentDataUi.TextWithIcon -> Unit // No-op, it is handled by the main content.

                    is ListItemTrailingContentDataUi.Switch -> WrapSwitch(
                        switchData = safeTrailingContentData.switchData,
                        onCheckedChange = if (clickableAreas.contains(TRAILING_CONTENT)) {
                            { onItemClick?.invoke(item) }
                        } else null,
                        modifier = Modifier.padding(start = SIZE_MEDIUM.dp),
                    )
                }
            }
        }
    }
}

/**
 * Makes a [ListItem] row take its clicks and describes the row to accessibility services.
 *
 * A trailing checkbox, radio button or switch whose own click handler is null reports neither
 * its role nor its state, so the row reports both. When the row takes the click, it acts as that
 * control and its click runs [onRowClick]. Otherwise it reports the control's state with no click
 * action, and as disabled when the control is disabled. Any other row is a plain clickable row
 * when it takes the click, and reports [expansionStateDescription] as its state. Touch input is the
 * same as on a plain clickable row in every case.
 *
 * @param trailingContentData The row's trailing content; null when the row has none, or when its
 * trailing control takes its own clicks and reports its own state.
 * @param expansionStateDescription Says whether the content that the row's click opens and closes
 * is open; null when the click does something else.
 * @param onRowClick The row's click handler, or null when the row takes no clicks.
 * @return This modifier with the row's click handling and semantics.
 */
private fun Modifier.applyRowSemantics(
    trailingContentData: ListItemTrailingContentDataUi?,
    expansionStateDescription: String?,
    onRowClick: (() -> Unit)?,
): Modifier = when (trailingContentData) {
    is ListItemTrailingContentDataUi.Checkbox -> applyToggleableRowSemantics(
        isChecked = trailingContentData.checkboxData.isChecked,
        isEnabled = trailingContentData.checkboxData.enabled,
        role = Role.Checkbox,
        onRowClick = onRowClick,
    )

    is ListItemTrailingContentDataUi.Switch -> applyToggleableRowSemantics(
        isChecked = trailingContentData.switchData.isChecked,
        isEnabled = trailingContentData.switchData.enabled,
        role = Role.Switch,
        onRowClick = onRowClick,
    )

    is ListItemTrailingContentDataUi.RadioButton -> applySelectableRowSemantics(
        isSelected = trailingContentData.radioButtonData.isSelected,
        isEnabled = trailingContentData.radioButtonData.enabled,
        onRowClick = onRowClick,
    )

    is ListItemTrailingContentDataUi.Icon,
    is ListItemTrailingContentDataUi.TextWithIcon,
    null -> when {
        onRowClick == null -> this
        expansionStateDescription == null -> clickable(onClick = onRowClick)
        else -> clickable(onClick = onRowClick)
            .semantics { stateDescription = expansionStateDescription }
    }
}

/**
 * Makes a [ListItem] row report the checked state of its trailing checkbox or switch, as
 * described in [applyRowSemantics].
 *
 * @param isChecked Whether the checkbox is checked or the switch is on.
 * @param isEnabled Whether the control is enabled.
 * @param role [Role.Checkbox] or [Role.Switch].
 * @param onRowClick The row's click handler, or null when the row takes no clicks.
 * @return This modifier with the row's click handling and semantics.
 */
private fun Modifier.applyToggleableRowSemantics(
    isChecked: Boolean,
    isEnabled: Boolean,
    role: Role,
    onRowClick: (() -> Unit)?,
): Modifier = if (onRowClick != null) {
    toggleable(
        value = isChecked,
        enabled = isEnabled,
        role = role,
        onValueChange = { onRowClick() },
    )
} else {
    semantics(mergeDescendants = true) {
        this.role = role
        toggleableState = ToggleableState(isChecked)
        if (!isEnabled) disabled()
    }
}

/**
 * Makes a [ListItem] row report whether its trailing radio button is selected, as described in
 * [applyRowSemantics].
 *
 * @param isSelected Whether the radio button is selected.
 * @param isEnabled Whether the radio button is enabled.
 * @param onRowClick The row's click handler, or null when the row takes no clicks.
 * @return This modifier with the row's click handling and semantics.
 */
private fun Modifier.applySelectableRowSemantics(
    isSelected: Boolean,
    isEnabled: Boolean,
    onRowClick: (() -> Unit)?,
): Modifier = if (onRowClick != null) {
    selectable(
        selected = isSelected,
        enabled = isEnabled,
        role = Role.RadioButton,
        onClick = onRowClick,
    )
} else {
    semantics(mergeDescendants = true) {
        role = Role.RadioButton
        selected = isSelected
        if (!isEnabled) disabled()
    }
}

@ThemeModePreviews
@Composable
private fun ListItemPreview() {
    PreviewTheme {
        val modifier = Modifier.fillMaxWidth()
        Column(
            modifier = modifier
                .padding(SPACING_MEDIUM.dp),
            verticalArrangement = Arrangement.spacedBy(SPACING_SMALL.dp)
        ) {
            // Basic ListItem with only mainText
            ListItem(
                item = ListItemDataUi(
                    itemId = "1",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Basic Item")
                ),
                modifier = modifier,
                onItemClick = {},
            )

            // ListItem with overlineText and supporting content
            ListItem(
                item = ListItemDataUi(
                    itemId = "2",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Item with Overline and Supporting Text"),
                    overlineText = "Overline Text",
                    supportingContentData = ListItemSupportingContentDataUi.Text(
                        text = "Supporting Text",
                    )
                ),
                modifier = modifier,
                onItemClick = {},
            )

            // ListItem with leadingIcon
            ListItem(
                item = ListItemDataUi(
                    itemId = "3",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Item with Leading Icon"),
                    leadingContentData = ListItemLeadingContentDataUi.Icon(iconData = AppIcons.Add),
                ),
                modifier = modifier,
                onItemClick = {},
            )

            // ListItem with icon for trailing content
            ListItem(
                item = ListItemDataUi(
                    itemId = "4",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Item with Trailing Icon"),
                    trailingContentData = ListItemTrailingContentDataUi.Icon(
                        iconData = AppIcons.KeyboardArrowDown,
                    )
                ),
                modifier = modifier,
                onItemClick = {},
            )

            // ListItem with normal text for main content,
            // normal overline and supporting text,
            // and text with icon with normal text for trailing content
            ListItem(
                item = ListItemDataUi(
                    itemId = "5",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Item with trailing TextWithIcon and Text"),
                    overlineText = "Overline Text",
                    trailingContentData = ListItemTrailingContentDataUi.TextWithIcon(
                        text = "1/2",
                        iconData = AppIcons.KeyboardArrowRight
                    ),
                    supportingContentData = ListItemSupportingContentDataUi.Text(
                        text = "Supporting Text",
                    )
                ),
                modifier = modifier,
                onItemClick = {},
            )

            // ListItem with normal text for main content,
            // normal overline text,
            // and text with icon with normal text for trailing content
            ListItem(
                item = ListItemDataUi(
                    itemId = "6",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Item with trailing TextWithIcon and Text"),
                    overlineText = "Overline Text",
                    trailingContentData = ListItemTrailingContentDataUi.TextWithIcon(
                        text = "1/2",
                        iconData = AppIcons.KeyboardArrowRight
                    ),
                ),
                modifier = modifier,
                onItemClick = {},
            )

            // ListItem with normal text for main content,
            // and text with icon with normal text for trailing content
            ListItem(
                item = ListItemDataUi(
                    itemId = "7",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Item with TextWithIcon and Text"),
                    trailingContentData = ListItemTrailingContentDataUi.TextWithIcon(
                        text = "1/2",
                        iconData = AppIcons.KeyboardArrowRight
                    ),
                ),
                modifier = modifier,
                onItemClick = {},
            )

            // ListItem with very big text for main content,
            // normal overline text,
            // and text with icon with normal text for trailing content
            ListItem(
                item = ListItemDataUi(
                    itemId = "8",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Item with very very very very very very big text"),
                    overlineText = "Overline Text",
                    trailingContentData = ListItemTrailingContentDataUi.TextWithIcon(
                        text = "1/2",
                        iconData = AppIcons.KeyboardArrowRight
                    )
                ),
                modifier = modifier,
                onItemClick = {},
            )

            // ListItem with normal text for main content,
            // very big overline text,
            // and text with icon with normal text for trailing content
            ListItem(
                item = ListItemDataUi(
                    itemId = "9",
                    overlineText = "Very very very very very very very very very very very very big Overline Text",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Item with trailing Icon and Text"),
                    trailingContentData = ListItemTrailingContentDataUi.TextWithIcon(
                        text = "1/2",
                        iconData = AppIcons.KeyboardArrowRight
                    )
                ),
                modifier = modifier,
                onItemClick = {},
            )

            // ListItem with normal text for main content,
            // very big overline text,
            // and text with icon with very big text for trailing content
            ListItem(
                item = ListItemDataUi(
                    itemId = "10",
                    overlineText = "Very very very very very very very very very very very very big Overline Text",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Item with trailing Icon and Text"),
                    trailingContentData = ListItemTrailingContentDataUi.TextWithIcon(
                        text = "Very very big trailing TextWithIcon",
                        iconData = AppIcons.KeyboardArrowRight
                    )
                ),
                modifier = modifier,
                onItemClick = {},
            )

            // ListItem with trailing enabled checkbox
            ListItem(
                item = ListItemDataUi(
                    itemId = "11",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Item with Trailing Enabled Checkbox"),
                    trailingContentData = ListItemTrailingContentDataUi.Checkbox(
                        checkboxData = CheckboxDataUi(
                            isChecked = true,
                        )
                    )
                ),
                modifier = modifier,
                onItemClick = {},
            )

            // ListItem with trailing disabled checkbox
            ListItem(
                item = ListItemDataUi(
                    itemId = "12",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Item with Trailing Disabled Checkbox"),
                    trailingContentData = ListItemTrailingContentDataUi.Checkbox(
                        checkboxData = CheckboxDataUi(
                            isChecked = true,
                            enabled = false,
                        )
                    )
                ),
                modifier = modifier,
                onItemClick = {},
            )

            // ListItem with trailing enabled radiobutton
            ListItem(
                item = ListItemDataUi(
                    itemId = "13",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Item with Trailing Enabled Radiobutton"),
                    trailingContentData = ListItemTrailingContentDataUi.RadioButton(
                        radioButtonData = RadioButtonDataUi(
                            isSelected = true,
                        )
                    )
                ),
                modifier = modifier,
                onItemClick = {},
            )

            // ListItem with trailing disabled radiobutton
            ListItem(
                item = ListItemDataUi(
                    itemId = "14",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Item with Trailing Disabled Radiobutton"),
                    trailingContentData = ListItemTrailingContentDataUi.RadioButton(
                        radioButtonData = RadioButtonDataUi(
                            isSelected = true,
                            enabled = false,
                        )
                    )
                ),
                modifier = modifier,
                onItemClick = {},
            )

            // ListItem with trailing enabled switch
            ListItem(
                item = ListItemDataUi(
                    itemId = "15",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Item with Trailing Enabled Switch"),
                    trailingContentData = ListItemTrailingContentDataUi.Switch(
                        switchData = SwitchDataUi(
                            isChecked = true,
                        )
                    )
                ),
                modifier = modifier,
                onItemClick = {},
            )

            // ListItem with trailing disabled switch
            ListItem(
                item = ListItemDataUi(
                    itemId = "16",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Item with Trailing Disabled Switch"),
                    trailingContentData = ListItemTrailingContentDataUi.Switch(
                        switchData = SwitchDataUi(
                            isChecked = true,
                            enabled = false,
                        )
                    )
                ),
                modifier = modifier,
                onItemClick = {},
            )

            // ListItem with a leading radio button (e.g. a selectable card's header)
            ListItem(
                item = ListItemDataUi(
                    itemId = "leading-radio",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Item with Leading Radiobutton"),
                    leadingContentData = ListItemLeadingContentDataUi.RadioButton(
                        radioButtonData = RadioButtonDataUi(
                            isSelected = true,
                        )
                    )
                ),
                modifier = modifier,
                onItemClick = {},
            )

            // ListItem with all elements
            ListItem(
                item = ListItemDataUi(
                    itemId = "17",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Full Item Example"),
                    overlineText = "Overline Text",
                    supportingContentData = ListItemSupportingContentDataUi.Text(
                        text = "Supporting Text",
                    ),
                    leadingContentData = ListItemLeadingContentDataUi.Icon(iconData = AppIcons.Add),
                    trailingContentData = ListItemTrailingContentDataUi.Icon(
                        iconData = AppIcons.KeyboardArrowDown,
                    )
                ),
                modifier = modifier,
                onItemClick = {},
            )

            // ListItem with a pending-colored supporting text (e.g. a not-registered request claim)
            ListItem(
                item = ListItemDataUi(
                    itemId = "warning-supporting-text",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Doe"),
                    overlineText = "Family name",
                    supportingContentData = ListItemSupportingContentDataUi.Text(
                        text = "Not registered data",
                        textColorKey = ThemeColorKey.Pending,
                    ),
                ),
                modifier = modifier,
                onItemClick = {},
            )

            // ListItem with a multi-line supporting text
            ListItem(
                item = ListItemDataUi(
                    itemId = "multiline-supporting-text",
                    mainContentData = ListItemMainContentDataUi.Text(text = "Item with Multi-line Supporting Text"),
                    overlineText = "Overline Text",
                    supportingContentData = ListItemSupportingContentDataUi.Text(
                        text = "A very very very very very very very very very very very very very very long supporting text",
                        maxLines = 5,
                    ),
                ),
                modifier = modifier,
                onItemClick = {},
            )
        }
    }
}