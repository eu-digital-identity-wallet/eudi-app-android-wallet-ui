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

package eu.europa.ec.commonfeature.ui.document_success.transformer

import eu.europa.ec.businesslogic.extension.ifEmptyOrNull
import eu.europa.ec.commonfeature.extension.toExpandableListItems
import eu.europa.ec.commonfeature.util.transformPathsToDomainClaims
import eu.europa.ec.corelogic.extension.localizedName
import eu.europa.ec.corelogic.extension.toClaimPaths
import eu.europa.ec.corelogic.model.ClaimItemId
import eu.europa.ec.corelogic.model.ClaimPathDomain
import eu.europa.ec.corelogic.model.PresentationSelectionDomain
import eu.europa.ec.eudi.wallet.document.IssuedDocument
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemSupportingContentDataUi
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
import eu.europa.ec.uilogic.component.RelyingPartyDataUi
import eu.europa.ec.uilogic.component.content.ContentHeaderConfig
import eu.europa.ec.uilogic.component.wrap.ExpandableListItemUi
import java.util.Locale

/**
 * Builds the document cards and the header of the success screen after a presentation, remote or in
 * proximity.
 */
object DocumentSuccessTransformer {

    /**
     * The card of a shared [document], with the stored claims that [selection] disclosed, or null
     * when it names claims that the document does not have. A document shared without claims has a
     * card that does not open and says that no details are requested.
     *
     * A selected path can be a wildcard or an ancestor (for example `["nationalities", null]`) that
     * equals no stored path, so every stored leaf it matches is kept ([ClaimPathDomain.matches]).
     * [userImageClaimKeys] = the claims that hold a picture of the holder
     * ([eu.europa.ec.uilogic.config.ConfigUILogic.userImageClaimKeys]).
     */
    fun transformToDocumentUi(
        document: IssuedDocument,
        selection: PresentationSelectionDomain,
        resourceProvider: ResourceProvider,
        userImageClaimKeys: Set<String>,
        locale: Locale,
    ): ExpandableListItemUi.NestedListItem? {
        val storagePaths = document.data.claims.flatMap { claim -> claim.toClaimPaths() }
        val disclosedClaimPaths = storagePaths.filter { available ->
            selection.selectedClaims.any { requested -> requested.matches(available) }
        }

        val disclosedClaims = transformPathsToDomainClaims(
            paths = disclosedClaimPaths,
            claims = document.data.claims,
            resourceProvider = resourceProvider,
            locale = locale,
        )
        val hasClaims = disclosedClaims.isNotEmpty()
        if (!hasClaims && selection.selectedClaims.isNotEmpty()) return null

        return ExpandableListItemUi.NestedListItem(
            header = ListItemDataUi(
                itemId = ClaimItemId.DocumentHeader(
                    docId = selection.documentId,
                    queryId = selection.queryId,
                ).encode(),
                mainContentData = ListItemMainContentDataUi.Text(
                    text = document.localizedName(locale),
                ),
                supportingContentData = ListItemSupportingContentDataUi.Text(
                    text = resourceProvider.getString(
                        if (hasClaims) {
                            R.string.document_success_collapsed_supporting_text
                        } else {
                            R.string.document_success_no_claims_supporting_text
                        }
                    ),
                ),
                trailingContentData = if (hasClaims) {
                    ListItemTrailingContentDataUi.Icon(
                        iconData = AppIcons.KeyboardArrowDown
                    )
                } else {
                    null
                }
            ),
            nestedItems = disclosedClaims.map { disclosedClaim ->
                disclosedClaim.toExpandableListItems(
                    docId = selection.documentId,
                    queryId = selection.queryId,
                    userImageClaimKeys = userImageClaimKeys,
                    locale = locale,
                )
            },
            isExpanded = false,
        )
    }

    /**
     * The header with the relying party that received the data. Without a card to show, its
     * description does not announce a list. A relying party without a name gets the default one.
     */
    fun transformToHeaderConfig(
        documentsUi: List<ExpandableListItemUi.NestedListItem>,
        relyingPartyName: String?,
        relyingPartyIsVerified: Boolean,
        resourceProvider: ResourceProvider,
    ): ContentHeaderConfig {
        val description = if (documentsUi.isEmpty()) {
            resourceProvider.getString(R.string.document_success_header_description_when_error)
        } else {
            resourceProvider.getString(R.string.document_success_header_description)
        }

        return ContentHeaderConfig(
            description = description,
            relyingPartyData = RelyingPartyDataUi(
                logo = null,
                isVerified = relyingPartyIsVerified,
                name = relyingPartyName.ifEmptyOrNull(
                    default = resourceProvider.getString(
                        R.string.document_success_relying_party_default_name
                    )
                ),
                uniqueId = null,
                description = null,
            )
        )
    }
}