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

package eu.europa.ec.issuancefeature.interactor

import eu.europa.ec.businesslogic.controller.log.LogController
import eu.europa.ec.businesslogic.extension.safeAsync
import eu.europa.ec.commonfeature.extension.toExpandableListItems
import eu.europa.ec.commonfeature.util.transformPathsToDomainClaims
import eu.europa.ec.corelogic.controller.WalletCoreDocumentsController
import eu.europa.ec.corelogic.extension.localizedIssuerName
import eu.europa.ec.corelogic.extension.localizedName
import eu.europa.ec.corelogic.extension.toClaimPaths
import eu.europa.ec.corelogic.extension.toIssuerVerificationTextResId
import eu.europa.ec.corelogic.model.IssuerTrustVerdictDomain
import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.eudi.wallet.document.DeferredDocument
import eu.europa.ec.eudi.wallet.document.DocumentId
import eu.europa.ec.eudi.wallet.document.IssuedDocument
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ListItemDataUi
import eu.europa.ec.uilogic.component.ListItemMainContentDataUi
import eu.europa.ec.uilogic.component.ListItemSupportingContentDataUi
import eu.europa.ec.uilogic.component.ListItemTrailingContentDataUi
import eu.europa.ec.uilogic.component.RelyingPartyDataUi
import eu.europa.ec.uilogic.component.ThemeColorKey
import eu.europa.ec.uilogic.component.content.ContentHeaderConfig
import eu.europa.ec.uilogic.component.wrap.ExpandableListItemUi
import eu.europa.ec.uilogic.config.ConfigUILogic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.net.URI

sealed class DocumentIssuanceSuccessInteractorGetUiItemsPartialState {
    data class Success(
        val documentsUi: List<ExpandableListItemUi.NestedListItem>,
        val headerConfig: ContentHeaderConfig,
        val bannerText: String,
        val warningText: String? = null,
    ) : DocumentIssuanceSuccessInteractorGetUiItemsPartialState()

    data class Failed(
        val errorMessage: String,
    ) : DocumentIssuanceSuccessInteractorGetUiItemsPartialState()
}

interface DocumentIssuanceSuccessInteractor {
    /**
     * The success screen for the issued [documentIds]. When [notIssuedDocuments] is not empty, the
     * screen also warns that those documents were not issued. A deferred document is left out: the
     * documents list shows it as pending.
     */
    fun getUiItems(
        documentIds: List<DocumentId>,
        notIssuedDocuments: List<LocalizedLabel> = emptyList(),
    ): Flow<DocumentIssuanceSuccessInteractorGetUiItemsPartialState>
}

class DocumentIssuanceSuccessInteractorImpl(
    private val walletCoreDocumentsController: WalletCoreDocumentsController,
    private val resourceProvider: ResourceProvider,
    private val configUILogic: ConfigUILogic,
    private val logController: LogController,
) : DocumentIssuanceSuccessInteractor {

    private val genericErrorMsg
        get() = resourceProvider.genericErrorMessage()

    override fun getUiItems(
        documentIds: List<DocumentId>,
        notIssuedDocuments: List<LocalizedLabel>,
    ): Flow<DocumentIssuanceSuccessInteractorGetUiItemsPartialState> {
        return flow {

            val documentsUi = mutableListOf<ExpandableListItemUi.NestedListItem>()

            var issuerName =
                resourceProvider.getString(R.string.issuance_success_header_issuer_default_name)
            var allIssuersTrusted = true
            var issuerLogo: URI? = null

            val userLocale = resourceProvider.getLocale()

            documentIds.forEach { documentId ->
                try {
                    val storedDocument =
                        walletCoreDocumentsController.getDocumentById(documentId = documentId)
                    if (storedDocument is DeferredDocument) return@forEach
                    val document = storedDocument as IssuedDocument

                    val issuerTrustVerdict = getIssuerTrustVerdict(documentId)
                    val documentIssuerIsTrusted =
                        issuerTrustVerdict == IssuerTrustVerdictDomain.TRUSTED

                    document.localizedIssuerName(userLocale)?.let { safeIssuerName ->
                        issuerName = safeIssuerName
                    }

                    walletCoreDocumentsController.getIssuerLogo(document, userLocale)
                        ?.let { safeIssuerLogo ->
                            issuerLogo = safeIssuerLogo
                        }

                    val claimsPaths = document.data.claims.flatMap { claim ->
                        claim.toClaimPaths()
                    }

                    val domainClaims = transformPathsToDomainClaims(
                        paths = claimsPaths,
                        claims = document.data.claims,
                        resourceProvider = resourceProvider,
                        locale = userLocale,
                    )

                    val claimsUi = domainClaims.map { selectedDomainClaim ->
                        selectedDomainClaim.toExpandableListItems(
                            docId = documentId,
                            queryId = null,
                            userImageClaimKeys = configUILogic.userImageClaimKeys,
                            locale = userLocale,
                        )
                    }

                    val documentUi = ExpandableListItemUi.NestedListItem(
                        header = ListItemDataUi(
                            itemId = documentId,
                            mainContentData = ListItemMainContentDataUi.Text(
                                text = document.localizedName(userLocale),
                            ),
                            supportingContentData = if (documentIssuerIsTrusted) {
                                ListItemSupportingContentDataUi.Text(
                                    text = resourceProvider.getString(R.string.document_success_collapsed_supporting_text),
                                )
                            } else {
                                ListItemSupportingContentDataUi.Text(
                                    text = resourceProvider.getString(
                                        issuerTrustVerdict.toIssuerVerificationTextResId()
                                    ),
                                    textColorKey = ThemeColorKey.Warning,
                                )
                            },
                            trailingContentData = ListItemTrailingContentDataUi.Icon(
                                iconData = AppIcons.KeyboardArrowDown
                            )
                        ),
                        nestedItems = claimsUi,
                        isExpanded = false,
                    )

                    documentsUi.add(documentUi)
                    if (!documentIssuerIsTrusted) {
                        allIssuersTrusted = false
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logFailure(e)
                }
            }

            val headerConfigDescription = if (documentsUi.isEmpty()) {
                resourceProvider.getString(R.string.issuance_success_header_description_when_error)
            } else {
                resourceProvider.getString(R.string.issuance_success_header_description)
            }
            val headerConfig = ContentHeaderConfig(
                description = headerConfigDescription,
                relyingPartyData = RelyingPartyDataUi(
                    logo = issuerLogo,
                    isVerified = documentsUi.isNotEmpty() && allIssuersTrusted,
                    name = issuerName,
                    uniqueId = null,
                    description = null,
                )
            )

            emit(
                DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Success(
                    documentsUi = documentsUi,
                    headerConfig = headerConfig,
                    bannerText = resourceProvider.getString(R.string.issuance_success_banner_text),
                    warningText = if (notIssuedDocuments.isEmpty()) null else {
                        resourceProvider.getString(
                            R.string.issuance_success_not_issued_text,
                            notIssuedDocuments.joinToString(separator = ", ") { name ->
                                name.resolve(userLocale)
                            },
                        )
                    },
                )
            )
        }.safeAsync {
            DocumentIssuanceSuccessInteractorGetUiItemsPartialState.Failed(
                errorMessage = it.localizedMessage ?: genericErrorMsg
            )
        }
    }

    /**
     * The stored issuer-trust verdict for [documentId]. If the lookup fails, keep the document
     * visible with verification unavailable and without a verified badge.
     */
    private suspend fun getIssuerTrustVerdict(documentId: DocumentId): IssuerTrustVerdictDomain? =
        try {
            walletCoreDocumentsController.getIssuerTrustVerdict(documentId = documentId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logFailure(e)
            null
        }

    private fun logFailure(error: Throwable) {
        logController.e(javaClass.simpleName, error)
    }
}