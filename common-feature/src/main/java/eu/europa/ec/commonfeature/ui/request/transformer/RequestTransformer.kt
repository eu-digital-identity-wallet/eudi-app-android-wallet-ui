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

package eu.europa.ec.commonfeature.ui.request.transformer

import eu.europa.ec.businesslogic.provider.UuidProvider
import eu.europa.ec.businesslogic.util.LocaleUtils
import eu.europa.ec.commonfeature.extension.toRequestClaimItems
import eu.europa.ec.commonfeature.extension.userImageItemIds
import eu.europa.ec.commonfeature.ui.request.model.DocumentFormatDomain
import eu.europa.ec.commonfeature.ui.request.model.DocumentPayloadDomain
import eu.europa.ec.commonfeature.ui.request.model.RequestCombinationUi
import eu.europa.ec.commonfeature.ui.request.model.RequestDataUi
import eu.europa.ec.commonfeature.ui.request.model.RequestDocumentItemUi
import eu.europa.ec.commonfeature.ui.request.model.isShared
import eu.europa.ec.commonfeature.util.transformPathsToDomainClaims
import eu.europa.ec.corelogic.extension.toClaimPaths
import eu.europa.ec.corelogic.extension.toLocalizedLabel
import eu.europa.ec.corelogic.model.ClaimDomain
import eu.europa.ec.corelogic.model.ClaimItemId
import eu.europa.ec.corelogic.model.ClaimPathDomain
import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.corelogic.model.OveraskedClaimDomain
import eu.europa.ec.corelogic.model.PresentationCombinationDomain
import eu.europa.ec.corelogic.model.PresentationMatchDomain
import eu.europa.ec.corelogic.model.PresentationSelectionDomain
import eu.europa.ec.corelogic.model.toDocumentIdentifier
import eu.europa.ec.eudi.wallet.document.IssuedDocument
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemSupportingContentDataUi
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
import eu.europa.ec.uilogic.component.ThemeColorKey
import eu.europa.ec.uilogic.component.wrap.ExpandableListItemUi
import java.util.Locale

object RequestTransformer {

    /**
     * Projects the domain combinations into request-screen cards.
     * [claimsAreSelectable] = checkbox vs read-only leaves. A match that asks for no claims is
     * shown only when claims are read-only: its document is then shared without data. Where the
     * user selects claims, it would leave nothing to select or to share.
     * [overaskedClaims] = the request's claims not covered by the relying party's registration;
     * their rows get the "not registered" mark.
     * [userImageClaimKeys] = the claims that hold a picture of the holder
     * ([eu.europa.ec.uilogic.config.ConfigUILogic.userImageClaimKeys]).
     */
    fun transformToCombinationsUi(
        storageDocuments: List<IssuedDocument>,
        resourceProvider: ResourceProvider,
        uuidProvider: UuidProvider,
        combinationsDomain: List<PresentationCombinationDomain>,
        claimsAreSelectable: Boolean,
        overaskedClaims: List<OveraskedClaimDomain>,
        userImageClaimKeys: Set<String>,
    ): Result<List<RequestCombinationUi>> {
        return runCatching {
            val locale = resourceProvider.getLocale()
            combinationsDomain.mapIndexed { combinationIndex, combinationDomain ->
                // Equal match identities can still have different claim coverage.
                val representedMatches = combinationDomain.matches
                    .filterNot { match -> claimsAreSelectable && match.requestedClaims.isEmpty() }
                    .mapNotNull { match ->
                        transformMatchToDomainItem(
                            storageDocuments = storageDocuments,
                            resourceProvider = resourceProvider,
                            presentationMatchDomain = match,
                            locale = locale,
                        )?.let { documentDomain -> match to documentDomain }
                    }
                val documentsDomain =
                    representedMatches.map { (_, documentDomain) -> documentDomain }

                val documentsUi = transformToUiItems(
                    documentsDomain = documentsDomain,
                    resourceProvider = resourceProvider,
                    claimsAreSelectable = claimsAreSelectable,
                    userImageClaimKeys = userImageClaimKeys,
                    locale = locale,
                )
                val representedDomainMatches = representedMatches.map { (match, _) -> match }
                val hasTransactionData = representedDomainMatches.any { match ->
                    match.transactionData.isNotEmpty()
                }
                val transactionData = if (hasTransactionData) {
                    TransactionDataTransformer(resourceProvider = resourceProvider).transformToUi(
                        matches = representedDomainMatches,
                        sectionId = "transaction-data:${uuidProvider.provideUuid()}:$combinationIndex",
                    )
                } else {
                    null
                }

                RequestCombinationUi(
                    documents = markOveraskedClaims(
                        documentsUi = offerChoices(
                            documentsUi = documentsUi,
                            matchesDomain = representedDomainMatches,
                        ),
                        overaskedClaims = overaskedClaims,
                        storageDocuments = storageDocuments,
                        resourceProvider = resourceProvider,
                    ),
                    matches = combinationDomain.matches,
                    transactionData = transactionData,
                )
            }
        }
    }


    /**
     * One [DocumentPayloadDomain] per match: look up the stored document, expand its claim paths,
     * keep the ones the verifier asked for (path matching per [ClaimPathDomain.matches]). A match
     * whose requested claims cannot be shown is left out; one that asks for no claims is kept.
     */
    fun transformToDomainItems(
        storageDocuments: List<IssuedDocument>,
        resourceProvider: ResourceProvider,
        requestMatchesDomain: List<PresentationMatchDomain>,
        locale: Locale,
    ): Result<List<DocumentPayloadDomain>> = runCatching {
        requestMatchesDomain.mapNotNull { presentationMatchDomain ->
            transformMatchToDomainItem(
                storageDocuments = storageDocuments,
                resourceProvider = resourceProvider,
                presentationMatchDomain = presentationMatchDomain,
                locale = locale,
            )
        }
    }

    private fun transformMatchToDomainItem(
        storageDocuments: List<IssuedDocument>,
        resourceProvider: ResourceProvider,
        presentationMatchDomain: PresentationMatchDomain,
        locale: Locale,
    ): DocumentPayloadDomain? {
        val storageDocument = storageDocuments.firstOrNull { document ->
            document.id == presentationMatchDomain.documentId
        } ?: return null

        val documentClaims = storageDocument.data.claims
        val claimsPaths = documentClaims.flatMap { claim -> claim.toClaimPaths() }
        val filteredPaths = claimsPaths.filter { available ->
            presentationMatchDomain.requestedClaims.any { requested ->
                requested.matches(available)
            }
        }
        val domainClaims = transformPathsToDomainClaims(
            paths = filteredPaths,
            claims = documentClaims,
            resourceProvider = resourceProvider,
            locale = locale,
        )
        if (domainClaims.isEmpty() && presentationMatchDomain.requestedClaims.isNotEmpty()) {
            return null
        }

        return DocumentPayloadDomain(
            docName = storageDocument.issuerMetadata
                ?.toLocalizedLabel(fallback = storageDocument.name)
                ?: LocalizedLabel(storageDocument.name),
            docId = storageDocument.id,
            docFormatDomain = DocumentFormatDomain.getFormat(format = storageDocument.format),
            docClaimsDomain = domainClaims,
            queryId = presentationMatchDomain.queryId,
        )
    }


    /**
     * Builds the request-screen rows.
     * [claimsAreSelectable] = selectable (checkbox) vs read-only
     * leaves; the document headers are the same either way. A document without claims has nothing
     * to open: its header has no arrow and says that no details are requested.
     * [userImageClaimKeys] = the claims rendered as images; their row ids fill
     * [RequestDocumentItemUi.userImageItemIds].
     */
    fun transformToUiItems(
        documentsDomain: List<DocumentPayloadDomain>,
        resourceProvider: ResourceProvider,
        claimsAreSelectable: Boolean,
        userImageClaimKeys: Set<String>,
        locale: Locale,
    ): List<RequestDocumentItemUi> {
        return documentsDomain.map { documentDomain ->
            val hasClaims = documentDomain.docClaimsDomain.isNotEmpty()
            RequestDocumentItemUi(
                domainPayload = documentDomain,
                headerUi = ExpandableListItemUi.NestedListItem(
                    header = ListItemDataUi(
                        itemId = ClaimItemId.DocumentHeader(
                            docId = documentDomain.docId,
                            queryId = documentDomain.queryId,
                        ).encode(),
                        mainContentData = ListItemMainContentDataUi.Text(
                            text = documentDomain.docName.resolve(locale),
                        ),
                        supportingContentData = ListItemSupportingContentDataUi.Text(
                            text = resourceProvider.getString(
                                if (hasClaims) {
                                    R.string.request_collapsed_supporting_text
                                } else {
                                    R.string.request_no_claims_supporting_text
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
                    nestedItems = documentDomain.toRequestClaimItems(
                        userImageClaimKeys = userImageClaimKeys,
                        claimsAreSelectable = claimsAreSelectable,
                        locale = locale,
                        currentItems = emptyList(),
                    ),
                    isExpanded = false,
                ),
                userImageItemIds = documentDomain.userImageItemIds(userImageClaimKeys = userImageClaimKeys),
                isChosen = null,
            )
        }
    }

    /**
     * Lets the user choose among the documents of a query that accepts several, when two or more
     * are shown: none is chosen at first. Every other document is shared with its combination. So
     * is one that carries transaction data the others of its query do not carry, because without
     * it the transaction would not be authorized.
     */
    private fun offerChoices(
        documentsUi: List<RequestDocumentItemUi>,
        matchesDomain: List<PresentationMatchDomain>,
    ): List<RequestDocumentItemUi> {
        val matchesByQueryId = matchesDomain.groupBy { it.queryId }

        return documentsUi.zip(matchesDomain) { documentUi, match ->
            val matchesOfQuery = matchesByQueryId.getValue(match.queryId)
            val isReplaceable = match.transactionData.isEmpty() ||
                    matchesOfQuery.all { it.transactionData == match.transactionData }
            val isChoosable = match.allowsMultiple && matchesOfQuery.size > 1 && isReplaceable
            documentUi.copy(isChosen = if (isChoosable) false else null)
        }
    }

    /** Updates document and claim names in every combination, preserving each card's selections and expansion state. */
    fun updateLocalizedNames(
        request: RequestDataUi,
        languageTags: String,
        claimsAreSelectable: Boolean,
        userImageClaimKeys: Set<String>,
    ): RequestDataUi {
        val locale = LocaleUtils.getLocaleFromLanguageTags(languageTags)

        fun localize(combination: RequestCombinationUi): RequestCombinationUi = combination.copy(
            documents = combination.documents.map { document ->
                val payload = document.domainPayload
                val card = document.headerUi

                val header = card.header.copy(
                    mainContentData = ListItemMainContentDataUi.Text(
                        text = payload.docName.resolve(locale)
                    )
                )

                val claimItems = payload.toRequestClaimItems(
                    userImageClaimKeys = userImageClaimKeys,
                    claimsAreSelectable = claimsAreSelectable,
                    locale = locale,
                    currentItems = card.nestedItems,
                )

                document.copy(
                    headerUi = card.copy(
                        header = header,
                        nestedItems = claimItems,
                    )
                )
            }
        )

        return when (request) {
            is RequestDataUi.Initial, is RequestDataUi.NoData, is RequestDataUi.Declined -> request
            is RequestDataUi.Single -> request.copy(
                combination = localize(request.combination)
            )

            is RequestDataUi.Multiple -> request.copy(
                combinations = request.combinations.map { combination ->
                    localize(combination)
                }
            )
        }
    }

    /**
     * Inverse of the projection: the user's kept rows → [PresentationSelectionDomain]s, one per
     * document that is shared (matched back by `(documentId, queryId)`; documents with no match, or
     * nothing kept, are dropped). When [claimsAreSelectable] is false each document discloses the verifier's full set.
     */
    fun createSelectionsDomain(
        documentItemsUi: List<RequestDocumentItemUi>,
        matchesDomain: List<PresentationMatchDomain>,
        claimsAreSelectable: Boolean,
    ): List<PresentationSelectionDomain> {
        // key by (documentId, queryId): one doc can match several DCQL queries, so documentId alone isn't unique
        val matchesDomainByKey = matchesDomain.associateBy { it.documentId to it.queryId }

        return documentItemsUi.filter { it.isShared }.mapNotNull { documentUi ->
            val matchKey = documentUi.domainPayload.docId to documentUi.domainPayload.queryId
            val matchDomain = matchesDomainByKey[matchKey] ?: return@mapNotNull null

            if (claimsAreSelectable) {
                documentUi.toSelectionDomainOrNull(matchDomain = matchDomain)
            } else {
                matchDomain.toFullSelectionDomain()
            }
        }
    }

    /**
     * Applies the overasked ("not registered") mark to every leaf row whose claim satisfies an
     * overasked claim of the row's document attestation — query-blind on purpose: registrations
     * key claims by attestation type, so a claim outside the registered scope is marked wherever
     * it renders. Rows are resolved by re-encoding the stored leaves into ids (same contract as
     * the backward pass — ids are never parsed).
     */
    private fun markOveraskedClaims(
        documentsUi: List<RequestDocumentItemUi>,
        overaskedClaims: List<OveraskedClaimDomain>,
        storageDocuments: List<IssuedDocument>,
        resourceProvider: ResourceProvider,
    ): List<RequestDocumentItemUi> {
        if (overaskedClaims.isEmpty()) return documentsUi

        val commonNotRegisteredSupportingContentMark = ListItemSupportingContentDataUi.Text(
            text = resourceProvider.getString(R.string.request_claim_not_registered_supporting_text),
            textColorKey = ThemeColorKey.Pending,
        )

        return documentsUi.map { documentUi ->
            val payload = documentUi.domainPayload

            // every payload was built from a stored document, so this resolves; a rendered
            // document that cannot be re-resolved just goes unmarked
            val storageDocument = storageDocuments.firstOrNull { it.id == payload.docId }
                ?: return@map documentUi

            val documentFormatType = storageDocument.toDocumentIdentifier().formatType

            val overaskedPathsForDocument = overaskedClaims
                .filter { overasked -> overasked.appliesTo(formatType = documentFormatType) }
                .map { overasked -> overasked.path }
            if (overaskedPathsForDocument.isEmpty()) return@map documentUi

            // ids of the leaf rows whose stored path satisfies an overasked claim
            val overaskedItemIds = payload.docClaimsDomain
                .flatMap { claim -> claim.leafStoragePaths() }
                .filter { stored ->
                    overaskedPathsForDocument.any { overasked -> overasked.matches(stored) }
                }
                .map { path ->
                    ClaimItemId.Claim(
                        docId = payload.docId,
                        queryId = payload.queryId,
                        path = path,
                    ).encode()
                }
                .toSet()
            if (overaskedItemIds.isEmpty()) return@map documentUi

            documentUi.copy(
                headerUi = documentUi.headerUi.copy(
                    nestedItems = documentUi.headerUi.nestedItems.map { item ->
                        item.withOveraskedMark(
                            overaskedItemIds = overaskedItemIds,
                            commonSupportingContentMark = commonNotRegisteredSupportingContentMark,
                        )
                    },
                ),
            )
        }
    }

    private fun ExpandableListItemUi.withOveraskedMark(
        overaskedItemIds: Set<String>,
        commonSupportingContentMark: ListItemSupportingContentDataUi,
    ): ExpandableListItemUi {
        return when (this) {
            is ExpandableListItemUi.SingleListItem -> {
                if (header.itemId in overaskedItemIds) {
                    copy(
                        header = header.withOveraskedMark(
                            supportingContentMark = commonSupportingContentMark,
                        ),
                    )
                } else {
                    this
                }
            }

            is ExpandableListItemUi.NestedListItem -> copy(
                nestedItems = nestedItems.map { item ->
                    item.withOveraskedMark(
                        overaskedItemIds = overaskedItemIds,
                        commonSupportingContentMark = commonSupportingContentMark,
                    )
                },
            )
        }
    }

    /**
     * The overasked ("not registered") presentation of a leaf row: the warning supporting
     * line, plus the pending checkbox tint when the row is selectable (read-only rows carry
     * no checkbox and keep their trailing content unchanged).
     */
    private fun ListItemDataUi.withOveraskedMark(
        supportingContentMark: ListItemSupportingContentDataUi,
    ): ListItemDataUi {
        val trailingContent = trailingContentData
        val markedTrailingContent = if (trailingContent is ListItemTrailingContentDataUi.Checkbox) {
            trailingContent.copy(tint = ThemeColorKey.Pending)
        } else {
            trailingContent
        }

        return copy(
            supportingContentData = supportingContentMark,
            trailingContentData = markedTrailingContent,
        )
    }

    private fun PresentationMatchDomain.toFullSelectionDomain(): PresentationSelectionDomain {
        return PresentationSelectionDomain(
            requestId = requestId,
            documentId = documentId,
            credentialId = credentialId,
            queryId = queryId,
            selectedClaims = requestedClaims.toSet(),
        )
    }

    /**
     * One rendered card → its selection, or null if the user kept nothing. Checked-row ids are
     * resolved to storage paths by re-encoding the stored leaves (never by parsing the id).
     */
    private fun RequestDocumentItemUi.toSelectionDomainOrNull(
        matchDomain: PresentationMatchDomain,
    ): PresentationSelectionDomain? {
        val docId = domainPayload.docId
        val queryId = domainPayload.queryId

        // ids of the checked rows
        val checkedIds = headerUi.nestedItems
            .flatMap { item -> item.collectCheckedItemIds() }
            .toSet()
        if (checkedIds.isEmpty()) return null

        // rebuild id -> storage-path by re-encoding this doc's stored leaves
        val storagePathById = domainPayload.docClaimsDomain
            .flatMap { claim -> claim.leafStoragePaths() }
            .associateBy { path ->
                ClaimItemId.Claim(
                    docId = docId,
                    queryId = queryId,
                    path = path,
                ).encode()
            }

        // checked ids -> their storage paths
        val selectedStoragePaths = checkedIds.mapNotNull { id -> storagePathById[id] }

        // keep the requested paths a kept leaf satisfies; wildcard match: [nationalities,null] <- [nationalities,0]
        val selectedClaims = matchDomain.requestedClaims
            .filter { requested -> selectedStoragePaths.any { kept -> requested.matches(kept) } }
            .toSet()
        if (selectedClaims.isEmpty()) return null

        return PresentationSelectionDomain(
            requestId = matchDomain.requestId,
            documentId = matchDomain.documentId,
            credentialId = matchDomain.credentialId,
            queryId = matchDomain.queryId,
            selectedClaims = selectedClaims,
        )
    }
}

/** Storage paths of the Primitive leaves; group nodes contribute nothing. */
private fun ClaimDomain.leafStoragePaths(): List<ClaimPathDomain> {
    return when (this) {
        is ClaimDomain.Primitive -> {
            listOf(path)
        }

        is ClaimDomain.Group -> {
            items.flatMap { claimDomain ->
                claimDomain.leafStoragePaths()
            }
        }
    }
}

/** Depth-first ids of the checked leaf rows; group nodes carry no checkbox. */
private fun ExpandableListItemUi.collectCheckedItemIds(): List<String> {
    return when (this) {
        is ExpandableListItemUi.SingleListItem -> {
            val checkbox = header.trailingContentData as? ListItemTrailingContentDataUi.Checkbox
            if (checkbox?.checkboxData?.isChecked == true) {
                listOf(header.itemId)
            } else {
                emptyList()
            }
        }

        is ExpandableListItemUi.NestedListItem -> {
            nestedItems.flatMap { item ->
                item.collectCheckedItemIds()
            }
        }
    }
}