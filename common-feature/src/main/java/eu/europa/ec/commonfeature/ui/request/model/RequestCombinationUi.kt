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

package eu.europa.ec.commonfeature.ui.request.model

import eu.europa.ec.corelogic.model.ClaimDomain
import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.corelogic.model.PresentationMatchDomain
import eu.europa.ec.eudi.wallet.document.DocumentId
import eu.europa.ec.eudi.wallet.document.format.DocumentFormat
import eu.europa.ec.eudi.wallet.document.format.MsoMdocFormat
import eu.europa.ec.eudi.wallet.document.format.SdJwtVcFormat
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
import eu.europa.ec.uilogic.component.wrap.ExpandableListItemUi

/**
 * One selectable combination card on the request screen — the UI projection of a single
 * [PresentationCombinationDomain][eu.europa.ec.corelogic.model.PresentationCombinationDomain].
 */
data class RequestCombinationUi(
    val documents: List<RequestDocumentItemUi>,
    val matches: List<PresentationMatchDomain>,
    val transactionData: RequestTransactionDataUi?,
)

/** True when the user chooses whether to share at least one of the documents. */
val RequestCombinationUi.offersChoice: Boolean
    get() = documents.any { document -> document.isChoosable }

/** True when Share sends a document for every query of the combination. */
val RequestCombinationUi.answersEveryQuery: Boolean
    get() {
        val queryIds = documents.map { it.domainPayload.queryId }.toSet()
        val answeredQueryIds = documents
            .filter { it.isShared }
            .map { it.domainPayload.queryId }
            .toSet()
        return answeredQueryIds == queryIds
    }

/**
 * One document card on the request screen.
 *
 * @property userImageItemIds the ids of its rows that hold a picture of the holder, such as the
 * portrait (see [eu.europa.ec.commonfeature.extension.userImageItemIds]).
 * @property isChosen whether the user has chosen this document among those that a query accepting
 * several can be answered with; null for a document that is always shared with its combination.
 */
data class RequestDocumentItemUi(
    val domainPayload: DocumentPayloadDomain,
    val headerUi: ExpandableListItemUi.NestedListItem,
    val userImageItemIds: Set<String>,
    val isChosen: Boolean?,
)

/** True when the user chooses whether to share this document. */
val RequestDocumentItemUi.isChoosable: Boolean
    get() = isChosen != null

/** True when Share sends this document: always, unless the user can choose it and has not. */
val RequestDocumentItemUi.isShared: Boolean
    get() = isChosen != false

/** Reverses the choice of the document whose header is [itemId], if the user can choose it. */
fun List<RequestDocumentItemUi>.toggleChoice(itemId: String): List<RequestDocumentItemUi> =
    map { document ->
        if (document.headerUi.header.itemId == itemId) {
            document.copy(isChosen = document.isChosen?.not())
        } else {
            document
        }
    }

/** True if the request asks this document for a picture of the holder, such as the portrait. */
val RequestDocumentItemUi.requestsUserImage: Boolean
    get() = userImageItemIds.isNotEmpty()

/**
 * True if Share would disclose a picture of the holder from this document: its row is checked, or
 * it has no checkbox because the request's claims are disclosed as a whole.
 */
val RequestDocumentItemUi.sharesUserImage: Boolean
    get() {
        if (!isShared || userImageItemIds.isEmpty()) return false
        return headerUi.nestedItems.any { item -> item.disclosesAnyOf(userImageItemIds) }
    }

private fun ExpandableListItemUi.disclosesAnyOf(itemIds: Set<String>): Boolean = when (this) {
    is ExpandableListItemUi.NestedListItem -> nestedItems.any { item -> item.disclosesAnyOf(itemIds) }
    is ExpandableListItemUi.SingleListItem -> header.itemId in itemIds &&
            (header.trailingContentData as? ListItemTrailingContentDataUi.Checkbox)
                ?.checkboxData?.isChecked != false
}

data class DocumentPayloadDomain(
    val docName: LocalizedLabel,
    val docId: DocumentId,
    val docFormatDomain: DocumentFormatDomain,
    val docClaimsDomain: List<ClaimDomain>,
    /**
     * The originating DCQL query id (null for non-DCQL flows like proximity); distinguishes two
     * payloads for the same document under different queries.
     */
    val queryId: String?,
)

sealed class DocumentFormatDomain {
    data object SdJwtVc : DocumentFormatDomain()
    data object MsoMdoc : DocumentFormatDomain()

    companion object {
        fun getFormat(format: DocumentFormat): DocumentFormatDomain {
            return when (format) {
                is SdJwtVcFormat -> SdJwtVc
                is MsoMdocFormat -> MsoMdoc
            }
        }
    }
}