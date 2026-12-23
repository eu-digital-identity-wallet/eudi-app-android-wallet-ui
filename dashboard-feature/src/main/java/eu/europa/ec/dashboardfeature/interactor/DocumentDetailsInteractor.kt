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

package eu.europa.ec.dashboardfeature.interactor

import android.content.Context
import eu.europa.ec.authenticationlogic.controller.authentication.BiometricsAvailability
import eu.europa.ec.authenticationlogic.controller.authentication.DeviceAuthenticationResult
import eu.europa.ec.authenticationlogic.controller.session.SessionController
import eu.europa.ec.authenticationlogic.model.BiometricCrypto
import eu.europa.ec.businesslogic.config.ConfigLogic
import eu.europa.ec.businesslogic.controller.storage.PrefKeys
import eu.europa.ec.businesslogic.extension.safeAsync
import eu.europa.ec.commonfeature.interactor.DeviceAuthenticationInteractor
import eu.europa.ec.corelogic.controller.DeleteAllDocumentsPartialState
import eu.europa.ec.corelogic.controller.DeleteDocumentPartialState
import eu.europa.ec.corelogic.controller.IssueDocumentsPartialState
import eu.europa.ec.corelogic.controller.WalletCoreDocumentsController
import eu.europa.ec.corelogic.extension.isExpired
import eu.europa.ec.corelogic.extension.localizedIssuerName
import eu.europa.ec.corelogic.model.DocumentIdentifier
import eu.europa.ec.corelogic.model.UntrustedIssuerReasonDomain
import eu.europa.ec.corelogic.model.toDocumentIdentifier
import eu.europa.ec.dashboardfeature.ui.documents.detail.model.DocumentDetailsUi
import eu.europa.ec.dashboardfeature.ui.documents.detail.transformer.DocumentDetailsTransformer.createDocumentCredentialsInfoUi
import eu.europa.ec.dashboardfeature.ui.documents.detail.transformer.DocumentDetailsTransformer.transformToDocumentDetailsDomain
import eu.europa.ec.dashboardfeature.ui.documents.detail.transformer.DocumentDetailsTransformer.transformToDocumentDetailsUi
import eu.europa.ec.dashboardfeature.ui.documents.model.DocumentCredentialsInfoUi
import eu.europa.ec.eudi.wallet.document.DocumentId
import eu.europa.ec.eudi.wallet.document.IssuedDocument
import eu.europa.ec.eudi.wallet.document.format.MsoMdocFormat
import eu.europa.ec.eudi.wallet.document.format.SdJwtVcFormat
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.uilogic.component.IssuerDetailsCardDataUi
import eu.europa.ec.uilogic.config.ConfigUILogic
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

sealed class DocumentDetailsInteractorIssuancePartialState {
    data object Success : DocumentDetailsInteractorIssuancePartialState()

    /** [isRetryable] is false when a new attempt would only be refused again. */
    data class Failure(
        val errorMessage: String,
        val isRetryable: Boolean = true,
    ) : DocumentDetailsInteractorIssuancePartialState()

    /**
     * The issuer has revoked or suspended the document, so it was not re-issued. The details on
     * screen may predate that and are reloaded.
     */
    data class Blocked(val errorMessage: String) : DocumentDetailsInteractorIssuancePartialState()

    data class IssuerNotTrusted(
        val reason: UntrustedIssuerReasonDomain,
    ) : DocumentDetailsInteractorIssuancePartialState()

    data class UserAuthRequired(
        val crypto: BiometricCrypto,
        val resultHandler: DeviceAuthenticationResult,
    ) : DocumentDetailsInteractorIssuancePartialState()
}

sealed class DocumentDetailsInteractorPartialState {
    data class Success(
        val issuerDetails: IssuerDetailsCardDataUi,
        val documentDetailsUi: DocumentDetailsUi,
        val documentIsBookmarked: Boolean,
        val documentCredentialsInfoUi: DocumentCredentialsInfoUi?,
    ) : DocumentDetailsInteractorPartialState()

    data class Failure(val error: String) : DocumentDetailsInteractorPartialState()
}

sealed class DocumentDetailsInteractorDeleteDocumentPartialState {
    data object SingleDocumentDeleted : DocumentDetailsInteractorDeleteDocumentPartialState()
    data object AllDocumentsDeleted : DocumentDetailsInteractorDeleteDocumentPartialState()
    data class Failure(
        val errorMessage: String
    ) : DocumentDetailsInteractorDeleteDocumentPartialState()
}

sealed class DocumentDetailsInteractorStoreBookmarkPartialState {
    data class Success(
        val bookmarkId: String
    ) : DocumentDetailsInteractorStoreBookmarkPartialState()

    data object Failure : DocumentDetailsInteractorStoreBookmarkPartialState()
}

sealed class DocumentDetailsInteractorDeleteBookmarkPartialState {
    data object Success : DocumentDetailsInteractorDeleteBookmarkPartialState()
    data object Failure : DocumentDetailsInteractorDeleteBookmarkPartialState()
}

interface DocumentDetailsInteractor {
    fun getDocumentDetails(documentId: DocumentId): Flow<DocumentDetailsInteractorPartialState>

    /**
     * Removes [documentId]. When PID activation is required, removing the main PID removes all
     * documents, including Pending replacements. Other originals leave their replacements intact.
     */
    fun deleteDocument(
        documentId: DocumentId
    ): Flow<DocumentDetailsInteractorDeleteDocumentPartialState>

    fun storeBookmark(
        documentId: String
    ): Flow<DocumentDetailsInteractorStoreBookmarkPartialState>

    fun deleteBookmark(
        documentId: String
    ): Flow<DocumentDetailsInteractorDeleteBookmarkPartialState>

    /**
     * Re-issues the document from its issuer. A revoked, suspended or unrecognised document is
     * refused, because the new copy would carry no revocation record and the block would be lost;
     * so is any document whose records cannot be read. The details screen disables Re-issue for a
     * blocked document; this check also covers one blocked while the screen is open.
     */
    fun reIssueDocument(
        documentId: String,
        issuerId: String,
    ): Flow<DocumentDetailsInteractorIssuancePartialState>

    fun handleUserAuth(
        context: Context,
        crypto: BiometricCrypto,
        notifyOnAuthenticationFailure: Boolean,
        resultHandler: DeviceAuthenticationResult
    )

    fun resumeOpenId4VciWithAuthorization(uri: String): Boolean
}

class DocumentDetailsInteractorImpl(
    private val walletCoreDocumentsController: WalletCoreDocumentsController,
    private val deviceAuthenticationInteractor: DeviceAuthenticationInteractor,
    private val resourceProvider: ResourceProvider,
    private val configLogic: ConfigLogic,
    private val configUILogic: ConfigUILogic,
    private val prefKeys: PrefKeys,
    private val sessionController: SessionController,
) : DocumentDetailsInteractor {

    private val genericErrorMsg
        get() = resourceProvider.genericErrorMessage()

    override fun getDocumentDetails(
        documentId: DocumentId,
    ): Flow<DocumentDetailsInteractorPartialState> =
        flow {
            val issuedDocument =
                walletCoreDocumentsController.getDocumentById(documentId = documentId)
                        as? IssuedDocument

            issuedDocument?.let { safeIssuedDocument ->
                val userLocale = resourceProvider.getLocale()
                val documentDetailsDomain = transformToDocumentDetailsDomain(
                    document = safeIssuedDocument,
                    resourceProvider = resourceProvider,
                    locale = userLocale,
                ).getOrThrow()
                val documentDetailsUi = documentDetailsDomain.transformToDocumentDetailsUi(
                    userImageClaimKeys = configUILogic.userImageClaimKeys,
                    locale = userLocale,
                )

                val documentCredentialsInfo = if (prefKeys.getShowBatchIssuanceCounter()) {
                    createDocumentCredentialsInfoUi(
                        document = safeIssuedDocument,
                        resourceProvider = resourceProvider
                    )
                } else {
                    null
                }

                val issuerName = safeIssuedDocument.localizedIssuerName(userLocale)
                val issuerLogo =
                    walletCoreDocumentsController.getIssuerLogo(safeIssuedDocument, userLocale)

                val documentIsBookmarked =
                    walletCoreDocumentsController.isDocumentBookmarked(documentId)

                val documentIsRevoked = walletCoreDocumentsController.isDocumentRevoked(documentId)
                val documentIsSuspended = documentIsRevoked &&
                        walletCoreDocumentsController.isDocumentSuspended(documentId)
                val hasStatusRefreshFailed =
                    walletCoreDocumentsController.hasStatusRefreshFailed(documentId)
                val hasReIssuanceFailed =
                    walletCoreDocumentsController.hasReIssuanceFailed(documentId)
                val issuerTrustVerdict =
                    walletCoreDocumentsController.getIssuerTrustVerdict(documentId)
                val issuerDetails = IssuerDetailsCardDataUi(
                    issuerName = issuerName,
                    issuerLogo = issuerLogo,
                    documentState = when {
                        documentIsSuspended -> IssuerDetailsCardDataUi.DocumentState.Suspended

                        documentIsRevoked -> IssuerDetailsCardDataUi.DocumentState.Revoked

                        safeIssuedDocument.isExpired() -> IssuerDetailsCardDataUi.DocumentState
                            .Expired(
                                issuanceDate = documentDetailsDomain.documentIssuanceDate,
                                expirationDate = documentDetailsDomain.documentExpirationDate
                            )

                        else -> IssuerDetailsCardDataUi.DocumentState.Issued(
                            issuanceDate = documentDetailsDomain.documentIssuanceDate,
                            expirationDate = documentDetailsDomain.documentExpirationDate
                        )
                    },
                    isExpanded = hasStatusRefreshFailed || hasReIssuanceFailed,
                    issuerTrustVerdict = issuerTrustVerdict,
                    hasStatusRefreshFailed = hasStatusRefreshFailed,
                    hasReIssuanceFailed = hasReIssuanceFailed,
                )

                emit(
                    DocumentDetailsInteractorPartialState.Success(
                        issuerDetails = issuerDetails,
                        documentDetailsUi = documentDetailsUi,
                        documentIsBookmarked = documentIsBookmarked,
                        documentCredentialsInfoUi = documentCredentialsInfo,
                    )
                )
            } ?: emit(DocumentDetailsInteractorPartialState.Failure(error = genericErrorMsg))
        }.safeAsync {
            DocumentDetailsInteractorPartialState.Failure(
                error = it.localizedMessage ?: genericErrorMsg
            )
        }

    override fun deleteDocument(
        documentId: DocumentId
    ): Flow<DocumentDetailsInteractorDeleteDocumentPartialState> =
        flow {
            val document = walletCoreDocumentsController.getDocumentById(documentId = documentId)
            val format = document?.format
            val docType = (format as? MsoMdocFormat)?.docType ?: (format as? SdJwtVcFormat)?.vct
            val docIdentifier = docType?.toDocumentIdentifier()

            val shouldDeleteAllDocuments: Boolean = if (configLogic.forcePidActivation
                && (docIdentifier == DocumentIdentifier.MdocPid ||
                        docIdentifier == DocumentIdentifier.SdJwtPid)
            ) {
                val allPidDocuments = walletCoreDocumentsController.getAllDocumentsByType(
                    documentIdentifiers = listOf(
                        DocumentIdentifier.MdocPid,
                        DocumentIdentifier.SdJwtPid
                    )
                )

                if (allPidDocuments.count() > 1) {
                    walletCoreDocumentsController.getMainPidDocument()?.id == documentId
                } else {
                    true
                }
            } else {
                false
            }

            if (shouldDeleteAllDocuments) {
                walletCoreDocumentsController.deleteAllDocuments().map { result ->
                    when (result) {
                        is DeleteAllDocumentsPartialState.Failure ->
                            DocumentDetailsInteractorDeleteDocumentPartialState.Failure(
                                errorMessage = result.errorMessage
                            )

                        is DeleteAllDocumentsPartialState.Success ->
                            DocumentDetailsInteractorDeleteDocumentPartialState.AllDocumentsDeleted
                    }
                }
            } else {
                walletCoreDocumentsController.deleteDocument(documentId = documentId)
                    .map { result ->
                        when (result) {
                            is DeleteDocumentPartialState.Failure ->
                                DocumentDetailsInteractorDeleteDocumentPartialState.Failure(
                                    errorMessage = result.errorMessage
                                )

                            is DeleteDocumentPartialState.Success ->
                                DocumentDetailsInteractorDeleteDocumentPartialState
                                    .SingleDocumentDeleted
                        }
                    }
            }.collect { state ->
                emit(state)
            }
        }.safeAsync {
            DocumentDetailsInteractorDeleteDocumentPartialState.Failure(
                errorMessage = it.localizedMessage ?: genericErrorMsg
            )
        }

    override fun storeBookmark(
        documentId: DocumentId
    ): Flow<DocumentDetailsInteractorStoreBookmarkPartialState> =
        flow {
            walletCoreDocumentsController.storeBookmark(documentId)
            emit(DocumentDetailsInteractorStoreBookmarkPartialState.Success(documentId))
        }.safeAsync {
            DocumentDetailsInteractorStoreBookmarkPartialState.Failure
        }

    override fun deleteBookmark(
        documentId: DocumentId
    ): Flow<DocumentDetailsInteractorDeleteBookmarkPartialState> =
        flow {
            walletCoreDocumentsController.deleteBookmark(documentId)
            emit(DocumentDetailsInteractorDeleteBookmarkPartialState.Success)
        }.safeAsync {
            DocumentDetailsInteractorDeleteBookmarkPartialState.Failure
        }

    override fun reIssueDocument(
        documentId: String,
        issuerId: String,
    ): Flow<DocumentDetailsInteractorIssuancePartialState> = flow {

        if (walletCoreDocumentsController.isDocumentRevoked(documentId)) {
            emit(
                DocumentDetailsInteractorIssuancePartialState.Blocked(
                    errorMessage = resourceProvider.getString(
                        R.string.document_details_reissue_blocked_text
                    )
                )
            )
            return@flow
        }

        sessionController.beginExternalFlow()
        try {
            emitReIssuanceStates(documentId = documentId, issuerId = issuerId)
        } finally {
            sessionController.endExternalFlow()
        }
    }.safeAsync {
        DocumentDetailsInteractorIssuancePartialState.Failure(
            errorMessage = it.localizedMessage ?: genericErrorMsg
        )
    }

    /**
     * Re-issuance can continue at the issuer's website, so it runs as an external flow for the
     * session lock: from document details, which is not a protected-flow screen, the background
     * timeout would otherwise end the session before the user returns. The flow ends with the
     * first final outcome.
     */
    private suspend fun FlowCollector<DocumentDetailsInteractorIssuancePartialState>.emitReIssuanceStates(
        documentId: String,
        issuerId: String,
    ) {
        walletCoreDocumentsController.reIssueDocument(
            documentId = documentId,
            issuerId = issuerId,
            allowAuthorizationFallback = true
        ).collect { state ->

            val successIds: MutableList<String> = mutableListOf()
            var isDeferred = false
            var issuerNotTrustedReason: UntrustedIssuerReasonDomain? = null
            var failure: DocumentDetailsInteractorIssuancePartialState.Failure? = null
            var authenticationData: Pair<BiometricCrypto, DeviceAuthenticationResult>? = null

            when (state) {
                is IssueDocumentsPartialState.DeferredSuccess -> {
                    isDeferred = true
                }

                is IssueDocumentsPartialState.Failure -> {
                    failure = DocumentDetailsInteractorIssuancePartialState.Failure(
                        errorMessage = state.errorMessage,
                        isRetryable = state.isRetryable,
                    )
                }

                is IssueDocumentsPartialState.IssuerNotTrusted -> {
                    issuerNotTrustedReason = state.reason
                }

                is IssueDocumentsPartialState.PartialSuccess -> {
                    successIds.addAll(state.documentIds)
                }

                is IssueDocumentsPartialState.PartialSuccessWithUntrustedIssuer -> {
                    successIds.addAll(state.issuedDocumentIds)
                }

                is IssueDocumentsPartialState.Success -> {
                    successIds.addAll(state.documentIds)
                }

                is IssueDocumentsPartialState.UserAuthRequired -> {
                    authenticationData = state.crypto to state.resultHandler
                }
            }

            val state = if (issuerNotTrustedReason != null) {
                DocumentDetailsInteractorIssuancePartialState.IssuerNotTrusted(
                    reason = issuerNotTrustedReason
                )
            } else if (successIds.isNotEmpty() || isDeferred) {
                DocumentDetailsInteractorIssuancePartialState.Success
            } else if (failure != null) {
                failure
            } else if (authenticationData != null) {
                DocumentDetailsInteractorIssuancePartialState.UserAuthRequired(
                    authenticationData.first,
                    authenticationData.second
                )
            } else {
                DocumentDetailsInteractorIssuancePartialState.Failure(genericErrorMsg)
            }

            if (state !is DocumentDetailsInteractorIssuancePartialState.UserAuthRequired) {
                sessionController.endExternalFlow()
            }
            emit(state)
        }
    }

    override fun handleUserAuth(
        context: Context,
        crypto: BiometricCrypto,
        notifyOnAuthenticationFailure: Boolean,
        resultHandler: DeviceAuthenticationResult
    ) {
        when (deviceAuthenticationInteractor.getBiometricsAvailability(crypto)) {
            is BiometricsAvailability.CanAuthenticate -> {
                deviceAuthenticationInteractor.authenticateWithBiometrics(
                    context = context,
                    crypto = crypto,
                    notifyOnAuthenticationFailure = notifyOnAuthenticationFailure,
                    resultHandler = resultHandler
                )
            }

            is BiometricsAvailability.NonEnrolled -> {
                resultHandler.onAuthenticationError()
                deviceAuthenticationInteractor.launchBiometricSystemScreen(crypto)
            }

            is BiometricsAvailability.Failure -> {
                resultHandler.onAuthenticationError()
            }
        }
    }

    override fun resumeOpenId4VciWithAuthorization(uri: String): Boolean {
        return walletCoreDocumentsController.resumeOpenId4VciWithAuthorization(uri)
    }
}