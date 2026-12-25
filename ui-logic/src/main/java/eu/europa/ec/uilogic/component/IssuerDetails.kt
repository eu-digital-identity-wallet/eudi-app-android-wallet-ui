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

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import eu.europa.ec.corelogic.extension.toIssuerVerificationTextResId
import eu.europa.ec.corelogic.model.IssuerTrustVerdictDomain
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.uilogic.component.preview.PreviewTheme
import eu.europa.ec.uilogic.component.preview.ThemeModePreviews
import eu.europa.ec.uilogic.component.utils.SIZE_SMALL
import eu.europa.ec.uilogic.component.utils.SPACING_EXTRA_SMALL
import eu.europa.ec.uilogic.component.utils.SPACING_MEDIUM
import eu.europa.ec.uilogic.component.utils.SPACING_SMALL
import eu.europa.ec.uilogic.component.wrap.ButtonConfig
import eu.europa.ec.uilogic.component.wrap.ButtonType
import eu.europa.ec.uilogic.component.wrap.WrapButton
import eu.europa.ec.uilogic.component.wrap.WrapCard
import eu.europa.ec.uilogic.component.wrap.WrapExpandableCard
import eu.europa.ec.uilogic.component.wrap.WrapListItem
import java.net.URI

/**
 * Data class representing the UI state for the issuer details card.
 *
 * @property issuerName The name of the entity that issued the document.
 * @property issuerLogo The [URI] pointing to the issuer's logo image.
 * @property documentState The current state of the document (e.g., Issued or Revoked),
 * containing relevant dates.
 * @property isExpanded Boolean flag indicating whether the card is currently in its expanded state.
 * @property issuerTrustVerdict The issuer-trust outcome recorded at issuance, or null when unavailable.
 * @property hasStatusRefreshFailed True when the last attempt to refresh the document's status failed,
 * so the state shown is the one from the last successful check.
 * @property hasReIssuanceFailed True when the wallet's last automatic re-issuance of the document
 * failed, so the user may need to re-issue it by hand.
 */
data class IssuerDetailsCardDataUi(
    val issuerName: String?,
    val issuerLogo: URI?,
    val documentState: DocumentState,
    val isExpanded: Boolean,
    val issuerTrustVerdict: IssuerTrustVerdictDomain?,
    val hasStatusRefreshFailed: Boolean,
    val hasReIssuanceFailed: Boolean,
) {
    sealed class DocumentState {
        data class Issued(
            val issuanceDate: String,
            val expirationDate: String?
        ) : DocumentState()

        data class Expired(
            val issuanceDate: String,
            val expirationDate: String?
        ) : DocumentState()

        data object Revoked : DocumentState()

        /** Blocked because the issuer suspended it; unlike [Revoked], the issuer can lift it. */
        data object Suspended : DocumentState()
    }

    val isIssuerVerified: Boolean
        get() = issuerTrustVerdict == IssuerTrustVerdictDomain.TRUSTED

    val issuerVerificationTextResId: Int
        @StringRes
        get() = issuerTrustVerdict.toIssuerVerificationTextResId()

    /** The colour of the line saying whether the issuer was verified. */
    val issuerVerificationTextColorKey: ThemeColorKey
        get() = if (isIssuerVerified) ThemeColorKey.Success else ThemeColorKey.Warning

    /**
     * The string resource ID for the message text displayed when the card is expanded.
     * The value depends on whether the document is in an [DocumentState.Issued] or [DocumentState.Revoked] state.
     */
    val expandedMessageTextResId: Int
        @StringRes
        get() {
            return when (documentState) {
                is DocumentState.Issued -> {
                    R.string.document_details_issuer_card_issued_message_text
                }

                is DocumentState.Expired -> {
                    R.string.document_details_issuer_card_expired_message_text
                }

                is DocumentState.Revoked -> {
                    R.string.document_details_issuer_card_revoked_message_text
                }

                is DocumentState.Suspended -> {
                    R.string.document_details_issuer_card_suspended_message_text
                }
            }
        }

    /**
     * The string resource ID for the text displayed on the action button in the expanded state.
     * Returns a valid resource ID for [DocumentState.Issued] or null if the document is [DocumentState.Revoked].
     */
    val expandedActionButtonTextResId: Int?
        @StringRes
        get() {
            return when (documentState) {
                is DocumentState.Issued -> {
                    R.string.document_details_issuer_card_issued_action_btn_text
                }

                is DocumentState.Expired -> {
                    R.string.document_details_issuer_card_expired_action_btn_text
                }

                is DocumentState.Revoked,
                is DocumentState.Suspended -> {
                    null
                }
            }
        }


    /**
     * Indicates whether the card should bypass its expandable behavior and only display its
     * expanded content. This occurs when the collapsed header would be empty (no issuer name
     * and no expiration date for an issued document). Documents in Expired or Revoked states
     * always show status information, so this property remains false for those states.
     */
    val showsExpandedContentOnly: Boolean
        get() {
            val state = documentState
            return issuerName == null
                    && state is DocumentState.Issued
                    && state.expirationDate == null
        }
}

/**
 * A composable function that displays an issuer details card.
 *
 * This card shows information about an issuer, such as their logo, name,
 * and document status (e.g., Issued or Revoked). It supports an expandable
 * state to reveal additional details and action buttons. When
 * [IssuerDetailsCardDataUi.showsExpandedContentOnly] is true, it shows those details directly
 * instead.
 *
 * @param data The data object containing the issuer details and current state to display.
 * @param modifier Modifier used to adjust the layout or appearance of the card.
 * @param shape The shape of the card. Defaults to a rounded corner shape.
 * @param colors Optional [CardColors] to customize the card's background and content colors.
 * @param onExpandedChange Callback invoked when the expansion state is toggled.
 * @param onActionButtonClick Callback invoked when the action button in the expanded view is clicked.
 */
@Composable
fun IssuerDetailsCard(
    data: IssuerDetailsCardDataUi,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(SIZE_SMALL.dp),
    colors: CardColors? = null,
    onExpandedChange: (() -> Unit),
    onActionButtonClick: (() -> Unit),
) {
    if (data.showsExpandedContentOnly) {
        WrapCard(
            modifier = modifier,
            shape = shape,
            colors = colors,
        ) {
            IssuerDetailsCardExpanded(
                data = data,
                onActionButtonClick = onActionButtonClick,
            )
        }
    } else {
        WrapExpandableCard(
            modifier = modifier,
            isExpanded = data.isExpanded,
            onExpandedChange = onExpandedChange,
            cardCollapsedContent = {
                val issuerLogoContentDescription =
                    stringResource(R.string.content_description_issuer_logo_icon)

                val leadingContent = remember(data.issuerLogo) {
                    ListItemLeadingContentDataUi.AsyncImage(
                        imageUrl = data.issuerLogo?.toString().orEmpty(),
                        contentDescription = issuerLogoContentDescription,
                        errorImage = AppIcons.Id,
                    )
                }

                val supportingContentData: ListItemSupportingContentDataUi? =
                    when (data.documentState) {
                        is IssuerDetailsCardDataUi.DocumentState.Issued -> {
                            data.documentState.expirationDate?.let { safeExpirationDate ->
                                ListItemSupportingContentDataUi.Text(
                                    text = stringResource(
                                        R.string.document_details_issuer_card_expires_on_text,
                                        safeExpirationDate
                                    ),
                                )
                            }
                        }

                        is IssuerDetailsCardDataUi.DocumentState.Expired -> {
                            val expiredText =
                                data.documentState.expirationDate?.let { safeExpirationDate ->
                                    stringResource(
                                        R.string.document_details_issuer_card_expired_on_text,
                                        safeExpirationDate
                                    )
                                }
                                    ?: stringResource(R.string.document_details_issuer_card_expired_text)
                            ListItemSupportingContentDataUi.Text(
                                text = expiredText,
                                textColorKey = ThemeColorKey.Error,
                            )
                        }

                        is IssuerDetailsCardDataUi.DocumentState.Revoked -> {
                            ListItemSupportingContentDataUi.Text(
                                text = stringResource(R.string.document_details_issuer_card_revoked_text),
                                textColorKey = ThemeColorKey.Error,
                            )
                        }

                        is IssuerDetailsCardDataUi.DocumentState.Suspended -> {
                            ListItemSupportingContentDataUi.Text(
                                text = stringResource(R.string.document_details_issuer_card_suspended_text),
                                textColorKey = ThemeColorKey.Error,
                            )
                        }
                    }

                WrapListItem(
                    modifier = Modifier.fillMaxWidth(),
                    item = ListItemDataUi(
                        itemId = ISSUER_DETAILS_CARD_ITEM_ID,
                        mainContentData = ListItemMainContentDataUi.Text(
                            text = data.issuerName
                                ?: stringResource(R.string.document_details_issuer_card_unknown_issuer)
                        ),
                        overlineText = stringResource(data.issuerVerificationTextResId),
                        supportingContentData = supportingContentData,
                        leadingContentData = leadingContent,
                        trailingContentData = ListItemTrailingContentDataUi.Icon(
                            iconData = if (data.isExpanded)
                                AppIcons.KeyboardArrowUp
                            else AppIcons.KeyboardArrowDown
                        )
                    ),
                    onItemClick = {
                        onExpandedChange()
                    },
                    mainContentVerticalPadding = SPACING_MEDIUM.dp,
                    colors = colors,
                    overlineTextStyle = {
                        MaterialTheme.typography.labelMedium.copy(
                            color = data.issuerVerificationTextColorKey.toColor()
                        )
                    },
                    isExpanded = data.isExpanded,
                )
            },
            cardExpandedContent = {
                IssuerDetailsCardExpanded(
                    data = data,
                    onActionButtonClick = onActionButtonClick
                )
            },
            shape = shape,
            colors = colors,
            throttleClicks = true,
        )
    }
}

@Composable
private fun IssuerDetailsCardExpanded(
    data: IssuerDetailsCardDataUi,
    onActionButtonClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                top = SPACING_MEDIUM.dp,
                bottom = SPACING_SMALL.dp,
                start = SPACING_MEDIUM.dp,
                end = SPACING_MEDIUM.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(SPACING_MEDIUM.dp),
        horizontalAlignment = Alignment.Start
    ) {
        if (data.showsExpandedContentOnly) {
            Text(
                text = stringResource(data.issuerVerificationTextResId),
                modifier = Modifier.fillMaxWidth(),
                color = data.issuerVerificationTextColorKey.toColor(),
                style = MaterialTheme.typography.labelMedium
            )
        }

        if (data.hasStatusRefreshFailed) {
            Text(
                text = stringResource(R.string.document_details_issuer_card_status_refresh_failed_text),
                modifier = Modifier.fillMaxWidth(),
                color = ThemeColorKey.Warning.toColor(),
                style = MaterialTheme.typography.bodySmall
            )
        }

        if (data.hasReIssuanceFailed) {
            Text(
                text = stringResource(R.string.document_details_issuer_card_reissuance_failed_text),
                modifier = Modifier.fillMaxWidth(),
                color = ThemeColorKey.Warning.toColor(),
                style = MaterialTheme.typography.bodySmall
            )
        }

        when (val docState = data.documentState) {
            is IssuerDetailsCardDataUi.DocumentState.Issued -> {
                IssuedOnText(
                    issuanceDate = docState.issuanceDate,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            is IssuerDetailsCardDataUi.DocumentState.Expired -> {
                IssuedOnText(
                    issuanceDate = docState.issuanceDate,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            is IssuerDetailsCardDataUi.DocumentState.Revoked,
            is IssuerDetailsCardDataUi.DocumentState.Suspended -> {
                // Nothing to show
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(SPACING_MEDIUM.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = SPACING_EXTRA_SMALL.dp),
                text = stringResource(data.expandedMessageTextResId),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )

            data.expandedActionButtonTextResId?.let { safeExpandedActionButtonTextResId ->
                WrapButton(
                    buttonConfig = ButtonConfig(
                        type = ButtonType.PRIMARY,
                        onClick = onActionButtonClick,
                        buttonColors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.primary
                        )
                    )
                ) {
                    Text(text = stringResource(safeExpandedActionButtonTextResId))
                }
            }
        }
    }
}

@Composable
private fun IssuedOnText(
    issuanceDate: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = stringResource(
            R.string.document_details_issuer_card_issued_on_text,
            issuanceDate
        ),
        modifier = modifier,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium
    )
}

private const val ISSUER_DETAILS_CARD_ITEM_ID = "issuerDetailsCardId"

@ThemeModePreviews
@Composable
private fun IssuerDetailsCardPreview() {
    PreviewTheme {
        var isExpanded by remember {
            mutableStateOf(false)
        }
        val issuerName = "Hellenic Government"
        val issuedState = IssuerDetailsCardDataUi.DocumentState.Issued(
            issuanceDate = "16 February 2024 - 13:18",
            expirationDate = "22 March 2030"
        )
        val revokedState = IssuerDetailsCardDataUi.DocumentState.Revoked
        val expiredState = IssuerDetailsCardDataUi.DocumentState.Expired(
            issuanceDate = "16 February 2024 - 13:18",
            expirationDate = "22 March 2024"
        )
        val issuedNoNameNoExpiryState = IssuerDetailsCardDataUi.DocumentState.Issued(
            issuanceDate = "16 February 2024 - 13:18",
            expirationDate = null
        )

        val issuerDetailsItems = listOf(
            IssuerDetailsCardDataUi(
                issuerName = issuerName,
                issuerLogo = null,
                documentState = issuedState,
                isExpanded = false,
                issuerTrustVerdict = IssuerTrustVerdictDomain.TRUSTED,
                hasStatusRefreshFailed = false,
                hasReIssuanceFailed = false,
            ),
            IssuerDetailsCardDataUi(
                issuerName = issuerName,
                issuerLogo = null,
                documentState = issuedState,
                isExpanded = true,
                issuerTrustVerdict = IssuerTrustVerdictDomain.TRUSTED,
                hasStatusRefreshFailed = true,
                hasReIssuanceFailed = false,
            ),
            IssuerDetailsCardDataUi(
                issuerName = issuerName,
                issuerLogo = null,
                documentState = revokedState,
                isExpanded = false,
                issuerTrustVerdict = IssuerTrustVerdictDomain.NOT_TRUSTED,
                hasStatusRefreshFailed = false,
                hasReIssuanceFailed = false,
            ),
            IssuerDetailsCardDataUi(
                issuerName = issuerName,
                issuerLogo = null,
                documentState = revokedState,
                isExpanded = true,
                issuerTrustVerdict = IssuerTrustVerdictDomain.NOT_TRUSTED,
                hasStatusRefreshFailed = false,
                hasReIssuanceFailed = false,
            ),
            IssuerDetailsCardDataUi(
                issuerName = issuerName,
                issuerLogo = null,
                documentState = expiredState,
                isExpanded = false,
                issuerTrustVerdict = IssuerTrustVerdictDomain.TRUSTED,
                hasStatusRefreshFailed = false,
                hasReIssuanceFailed = false,
            ),
            IssuerDetailsCardDataUi(
                issuerName = issuerName,
                issuerLogo = null,
                documentState = expiredState,
                isExpanded = true,
                issuerTrustVerdict = IssuerTrustVerdictDomain.TRUSTED,
                hasStatusRefreshFailed = false,
                hasReIssuanceFailed = false,
            ),
            IssuerDetailsCardDataUi(
                issuerName = null,
                issuerLogo = null,
                documentState = issuedNoNameNoExpiryState,
                isExpanded = false,
                issuerTrustVerdict = IssuerTrustVerdictDomain.NOT_TRUSTED,
                hasStatusRefreshFailed = false,
                hasReIssuanceFailed = false,
            )
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(SPACING_MEDIUM.dp)
        ) {
            issuerDetailsItems.forEach { issuerDetailsItem ->
                IssuerDetailsCard(
                    data = issuerDetailsItem,
                    onExpandedChange = {
                        isExpanded = !isExpanded
                    },
                    onActionButtonClick = {},
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceDim,
                    ),
                )
            }
        }
    }
}