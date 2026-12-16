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

package eu.europa.ec.commonfeature.extension

import eu.europa.ec.commonfeature.ui.request.model.DocumentPayloadDomain
import eu.europa.ec.commonfeature.util.keyIsSignature
import eu.europa.ec.commonfeature.util.keyIsUserImage
import eu.europa.ec.corelogic.model.ClaimDomain
import eu.europa.ec.corelogic.model.ClaimItemId
import eu.europa.ec.corelogic.model.ClaimPathDomain
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemLeadingContentDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
import eu.europa.ec.uilogic.component.wrap.CheckboxDataUi
import eu.europa.ec.uilogic.component.wrap.ExpandableListItemUi
import java.util.Locale

internal fun DocumentPayloadDomain.toRequestClaimItems(
    userImageClaimKeys: Set<String>,
    claimsAreSelectable: Boolean,
    locale: Locale,
    currentItems: List<ExpandableListItemUi>,
): List<ExpandableListItemUi> = docClaimsDomain.toExpandableListItems(
    docId = docId,
    queryId = queryId,
    userImageClaimKeys = userImageClaimKeys,
    claimsAreSelectable = claimsAreSelectable,
    locale = locale,
    currentItems = currentItems,
)

/** Maps claims in the supplied order and restores group expansion by item ID. */
fun List<ClaimDomain>.toExpandableListItems(
    docId: String,
    queryId: String?,
    userImageClaimKeys: Set<String>,
    claimsAreSelectable: Boolean,
    locale: Locale,
    currentItems: List<ExpandableListItemUi>,
): List<ExpandableListItemUi> {
    // Fields sharing an mdoc disclosure share checkbox and warning state, but each
    // field supplies its own title, value and image.
    val previousItems = mutableMapOf<String, ExpandableListItemUi>()
    fun rememberItems(items: List<ExpandableListItemUi>) {
        items.forEach { item ->
            previousItems[item.header.itemId] = item
            if (item is ExpandableListItemUi.NestedListItem) rememberItems(item.nestedItems)
        }
    }
    rememberItems(currentItems)

    return map { claim ->
        claim.toExpandableListItem(
            docId = docId,
            queryId = queryId,
            userImageClaimKeys = userImageClaimKeys,
            claimsAreSelectable = claimsAreSelectable,
            locale = locale,
            previousItems = previousItems,
        )
    }
}

fun ClaimDomain.toExpandableListItems(
    docId: String,
    queryId: String?,
    userImageClaimKeys: Set<String>,
    locale: Locale,
): ExpandableListItemUi = toExpandableListItem(
    docId = docId,
    queryId = queryId,
    userImageClaimKeys = userImageClaimKeys,
    claimsAreSelectable = false,
    locale = locale,
    previousItems = emptyMap(),
)

private fun ClaimDomain.toExpandableListItem(
    docId: String,
    queryId: String?,
    userImageClaimKeys: Set<String>,
    claimsAreSelectable: Boolean,
    locale: Locale,
    previousItems: Map<String, ExpandableListItemUi>,
): ExpandableListItemUi {
    val resolvedTitle = title.resolve(locale)
    return when (this) {
        is ClaimDomain.Group -> {
            val id = ClaimItemId.Group(
                docId = docId,
                queryId = queryId,
                path = path,
            ).encode()
            val expanded =
                (previousItems[id] as? ExpandableListItemUi.NestedListItem)?.isExpanded == true
            ExpandableListItemUi.NestedListItem(
                header = ListItemDataUi(
                    itemId = id,
                    mainContentData = ListItemMainContentDataUi.Text(text = resolvedTitle),
                    trailingContentData = ListItemTrailingContentDataUi.Icon(
                        iconData = if (expanded) AppIcons.KeyboardArrowUp
                        else AppIcons.KeyboardArrowDown,
                    ),
                ),
                nestedItems = items.map { child ->
                    child.toExpandableListItem(
                        docId = docId,
                        queryId = queryId,
                        userImageClaimKeys = userImageClaimKeys,
                        claimsAreSelectable = claimsAreSelectable,
                        locale = locale,
                        previousItems = previousItems,
                    )
                },
                isExpanded = expanded,
            )
        }

        is ClaimDomain.Primitive -> {
            val id = ClaimItemId.Claim(
                docId = docId,
                queryId = queryId,
                path = path,
            ).encode()
            val previousHeader = (previousItems[id] as? ExpandableListItemUi.SingleListItem)?.header
            ExpandableListItemUi.SingleListItem(
                header = ListItemDataUi(
                    itemId = id,
                    mainContentData = calculateMainContent(key, value, userImageClaimKeys),
                    overlineText = calculateOverlineText(displayTitle = resolvedTitle),
                    leadingContentData = calculateLeadingContent(key, value, userImageClaimKeys),
                    supportingContentData = previousHeader?.supportingContentData,
                    trailingContentData = if (claimsAreSelectable) {
                        previousHeader?.trailingContentData
                            ?: ListItemTrailingContentDataUi.Checkbox(
                                checkboxData = CheckboxDataUi(
                                    isChecked = true,
                                    enabled = !isRequired
                                )
                            )
                    } else {
                        null
                    }
                )
            )
        }
    }
}

private fun calculateMainContent(
    key: String,
    value: String,
    userImageClaimKeys: Set<String>,
): ListItemMainContentDataUi {
    return when {
        keyIsUserImage(key = key, userImageClaimKeys = userImageClaimKeys) -> {
            ListItemMainContentDataUi.Text(text = "")
        }

        keyIsSignature(key = key) -> {
            ListItemMainContentDataUi.Image(base64Image = value)
        }

        else -> {
            ListItemMainContentDataUi.Text(text = value)
        }
    }
}

private fun calculateLeadingContent(
    key: String,
    value: String,
    userImageClaimKeys: Set<String>,
): ListItemLeadingContentDataUi? {
    return if (keyIsUserImage(key = key, userImageClaimKeys = userImageClaimKeys)) {
        ListItemLeadingContentDataUi.UserImage(userBase64Image = value)
    } else {
        null
    }
}

private fun calculateOverlineText(displayTitle: String): String? {
    return displayTitle.ifBlank {
        null
    }
}

/**
 * The ids of this document's rows that hold a picture of the holder, meaning a claim named in
 * [userImageClaimKeys]. They are the ids the rows are built with.
 */
fun DocumentPayloadDomain.userImageItemIds(userImageClaimKeys: Set<String>): Set<String> =
    docClaimsDomain
        .flatMap { claim -> claim.userImagePaths(userImageClaimKeys) }
        .map { path ->
            ClaimItemId.Claim(
                docId = docId,
                queryId = queryId,
                path = path,
            ).encode()
        }
        .toSet()

private fun ClaimDomain.userImagePaths(userImageClaimKeys: Set<String>): List<ClaimPathDomain> =
    when (this) {
        is ClaimDomain.Primitive -> if (keyIsUserImage(
                key = key,
                userImageClaimKeys = userImageClaimKeys
            )
        ) {
            listOf(path)
        } else {
            emptyList()
        }

        is ClaimDomain.Group -> items.flatMap { item -> item.userImagePaths(userImageClaimKeys) }
    }