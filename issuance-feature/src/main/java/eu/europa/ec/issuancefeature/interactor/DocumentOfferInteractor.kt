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

import android.content.Context
import eu.europa.ec.authenticationlogic.controller.authentication.BiometricsAvailability
import eu.europa.ec.authenticationlogic.controller.authentication.DeviceAuthenticationResult
import eu.europa.ec.authenticationlogic.model.BiometricCrypto
import eu.europa.ec.authenticationlogic.secure.SecurePin
import eu.europa.ec.businesslogic.config.ConfigLogic
import eu.europa.ec.businesslogic.extension.safeAsync
import eu.europa.ec.businesslogic.util.LocaleUtils
import eu.europa.ec.commonfeature.config.SuccessUIConfig
import eu.europa.ec.commonfeature.interactor.DeviceAuthenticationInteractor
import eu.europa.ec.corelogic.controller.IssueDocumentsPartialState
import eu.europa.ec.corelogic.controller.ResolveDocumentOfferPartialState
import eu.europa.ec.corelogic.controller.WalletCoreDocumentsController
import eu.europa.ec.corelogic.extension.documentIdentifier
import eu.europa.ec.corelogic.extension.getIssuerName
import eu.europa.ec.corelogic.extension.getIssuerNameLabel
import eu.europa.ec.corelogic.model.DocumentIdentifier
import eu.europa.ec.corelogic.model.IssuerRegistrationDomain
import eu.europa.ec.corelogic.model.LocalizedLabel
import eu.europa.ec.corelogic.model.UntrustedIssuerReasonDomain
import eu.europa.ec.eudi.openid4vci.TxCodeInputMode
import eu.europa.ec.eudi.wallet.document.DocumentId
import eu.europa.ec.eudi.wallet.issue.openid4vci.Offer
import eu.europa.ec.issuancefeature.ui.offer.model.DocumentOfferUi
import eu.europa.ec.issuancefeature.ui.offer.transformer.DocumentOfferTransformer.toListItemDataUiList
import eu.europa.ec.resourceslogic.R
import eu.europa.ec.resourceslogic.provider.ResourceProvider
import eu.europa.ec.uilogic.component.AppIcons
import eu.europa.ec.uilogic.component.ThemeColorKey
import eu.europa.ec.uilogic.component.utils.PERCENTAGE_25
import eu.europa.ec.uilogic.config.ConfigNavigation
import eu.europa.ec.uilogic.navigation.CommonScreens
import eu.europa.ec.uilogic.navigation.helper.generateComposableArguments
import eu.europa.ec.uilogic.navigation.helper.generateComposableNavigationLink
import eu.europa.ec.uilogic.serializer.UiSerializer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.Locale

sealed class ResolveDocumentOfferInteractorPartialState {
    data class Success(
        val offer: DocumentOfferUi,
        val txCodeLength: Int?,
        val issuerRegistration: IssuerRegistrationDomain,
    ) : ResolveDocumentOfferInteractorPartialState()

    data class NoDocument(
        val offer: DocumentOfferUi,
        val issuerRegistration: IssuerRegistrationDomain,
    ) : ResolveDocumentOfferInteractorPartialState()

    data class Failure(val errorMessage: String) : ResolveDocumentOfferInteractorPartialState()

    data class IssuerNotTrusted(
        val reason: UntrustedIssuerReasonDomain,
    ) : ResolveDocumentOfferInteractorPartialState()
}

sealed class IssueDocumentsInteractorPartialState {
    /**
     * The documents in [documentIds] were issued. [notIssuedDocuments] names those of the offer that
     * the issuer did not issue, when there are any.
     */
    data class Success(
        val documentIds: List<DocumentId>,
        val notIssuedDocuments: List<LocalizedLabel> = emptyList(),
    ) : IssueDocumentsInteractorPartialState()

    /**
     * The documents in [issuedDocumentIds] were issued; some came from an issuer that could not be
     * trusted and were refused. [notIssuedDocuments] names every document of the offer not added.
     */
    data class PartialSuccessWithUntrustedIssuer(
        val issuedDocumentIds: List<DocumentId>,
        val notIssuedDocuments: List<LocalizedLabel>,
    ) : IssueDocumentsInteractorPartialState()

    data class DeferredSuccess(
        val successRoute: String,
    ) : IssueDocumentsInteractorPartialState()

    data class Failure(val errorMessage: String) : IssueDocumentsInteractorPartialState()

    data class IssuerNotTrusted(
        val reason: UntrustedIssuerReasonDomain,
    ) : IssueDocumentsInteractorPartialState()

    data class UserAuthRequired(
        val crypto: BiometricCrypto,
        val resultHandler: DeviceAuthenticationResult
    ) : IssueDocumentsInteractorPartialState()
}

interface DocumentOfferInteractor {

    val credentialOffers: MutableMap<String, Offer>

    fun resolveDocumentOffer(offerUri: String): Flow<ResolveDocumentOfferInteractorPartialState>

    suspend fun getLocalizedOffer(offerUri: String, languageTags: String): DocumentOfferUi?

    suspend fun getLocalizedIssuerName(offerUri: String, languageTags: String): String?

    fun issueDocuments(
        offerUri: String,
        issuerName: String,
        navigation: ConfigNavigation,
        txCode: SecurePin? = null
    ): Flow<IssueDocumentsInteractorPartialState>

    fun handleUserAuthentication(
        context: Context,
        crypto: BiometricCrypto,
        notifyOnAuthenticationFailure: Boolean,
        resultHandler: DeviceAuthenticationResult
    )

    fun resumeOpenId4VciWithAuthorization(uri: String): Boolean
}

class DocumentOfferInteractorImpl(
    private val walletCoreDocumentsController: WalletCoreDocumentsController,
    private val deviceAuthenticationInteractor: DeviceAuthenticationInteractor,
    private val resourceProvider: ResourceProvider,
    private val uiSerializer: UiSerializer,
    private val configLogic: ConfigLogic,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : DocumentOfferInteractor {

    private val genericErrorMsg
        get() = resourceProvider.genericErrorMessage()

    override val credentialOffers: MutableMap<String, Offer> = mutableMapOf()

    override fun resolveDocumentOffer(offerUri: String): Flow<ResolveDocumentOfferInteractorPartialState> =
        flow {
            walletCoreDocumentsController.resolveDocumentOffer(
                offerUri = offerUri
            ).map { response ->
                when (response) {
                    is ResolveDocumentOfferPartialState.Failure -> {
                        ResolveDocumentOfferInteractorPartialState.Failure(errorMessage = response.errorMessage)
                    }

                    is ResolveDocumentOfferPartialState.IssuerNotTrusted -> {
                        ResolveDocumentOfferInteractorPartialState.IssuerNotTrusted(
                            reason = response.reason
                        )
                    }

                    is ResolveDocumentOfferPartialState.Success -> {
                        val offer = response.offer
                        credentialOffers[offerUri] = offer
                        val documents = offer.offeredDocuments
                        if (documents.isEmpty()) {
                            ResolveDocumentOfferInteractorPartialState.NoDocument(
                                offer = offer.toDocumentOfferUi(resourceProvider.getLocale()),
                                issuerRegistration = response.issuerRegistration,
                            )
                        } else {

                            val codeMinLength = 4
                            val codeMaxLength = 6

                            offer.txCodeSpec?.let { txCodeSpec ->
                                val length = txCodeSpec.length
                                if (length == null ||
                                    length !in codeMinLength..codeMaxLength ||
                                    txCodeSpec.inputMode == TxCodeInputMode.TEXT
                                ) {
                                    return@map ResolveDocumentOfferInteractorPartialState.Failure(
                                        errorMessage = resourceProvider.getQuantityString(
                                            R.plurals.issuance_document_offer_error_invalid_txcode_format,
                                            codeMaxLength,
                                            codeMinLength,
                                            codeMaxLength
                                        )
                                    )
                                }
                            }

                            val hasMainPid =
                                walletCoreDocumentsController.getMainPidDocument() != null

                            val hasPidInOffer =
                                documents.any { offeredDocument ->
                                    val id = offeredDocument.documentIdentifier
                                    id == DocumentIdentifier.MdocPid || id == DocumentIdentifier.SdJwtPid
                                }

                            if (hasMainPid || hasPidInOffer || !configLogic.forcePidActivation) {

                                ResolveDocumentOfferInteractorPartialState.Success(
                                    offer = offer.toDocumentOfferUi(resourceProvider.getLocale()),
                                    txCodeLength = offer.txCodeSpec?.length,
                                    issuerRegistration = response.issuerRegistration,
                                )
                            } else {
                                ResolveDocumentOfferInteractorPartialState.Failure(
                                    errorMessage = resourceProvider.getString(
                                        R.string.issuance_document_offer_error_missing_pid_text
                                    )
                                )
                            }
                        }
                    }
                }
            }.collect {
                emit(it)
            }
        }.safeAsync(dispatcher) {
            ResolveDocumentOfferInteractorPartialState.Failure(
                errorMessage = it.localizedMessage ?: genericErrorMsg
            )
        }

    override suspend fun getLocalizedOffer(
        offerUri: String,
        languageTags: String,
    ): DocumentOfferUi? = withContext(dispatcher) {
        runCatching {
            val locale =
                LocaleUtils.getLocaleFromSelectedLanguage(languageTags.substringBefore(','))
            credentialOffers[offerUri]?.toDocumentOfferUi(locale)
        }.getOrNull()
    }

    override suspend fun getLocalizedIssuerName(
        offerUri: String,
        languageTags: String,
    ): String? = withContext(dispatcher) {
        runCatching {
            val locale =
                LocaleUtils.getLocaleFromSelectedLanguage(languageTags.substringBefore(','))
            credentialOffers[offerUri]?.getIssuerName(locale)
        }.getOrNull()
    }

    private fun Offer.toDocumentOfferUi(locale: Locale): DocumentOfferUi = DocumentOfferUi(
        issuerName = getIssuerName(locale),
        issuerLogo = walletCoreDocumentsController.getIssuerLogo(this, locale),
        documents = offeredDocuments.toListItemDataUiList(locale),
    )

    override fun issueDocuments(
        offerUri: String,
        issuerName: String,
        navigation: ConfigNavigation,
        txCode: SecurePin?
    ): Flow<IssueDocumentsInteractorPartialState> =
        flow {
            credentialOffers[offerUri]?.let { offer ->
                walletCoreDocumentsController.issueDocumentsByOffer(
                    offer = offer,
                    txCode = txCode?.getAndClearAsString()
                ).map { response ->
                    when (response) {
                        is IssueDocumentsPartialState.Failure -> {
                            IssueDocumentsInteractorPartialState.Failure(errorMessage = response.errorMessage)
                        }

                        is IssueDocumentsPartialState.IssuerNotTrusted -> {
                            IssueDocumentsInteractorPartialState.IssuerNotTrusted(
                                reason = response.reason
                            )
                        }

                        is IssueDocumentsPartialState.PartialSuccess -> {
                            IssueDocumentsInteractorPartialState.Success(
                                documentIds = response.documentIds,
                                notIssuedDocuments = response.nonIssuedDocuments.values.toList(),
                            )
                        }

                        is IssueDocumentsPartialState.PartialSuccessWithUntrustedIssuer -> {
                            IssueDocumentsInteractorPartialState.PartialSuccessWithUntrustedIssuer(
                                issuedDocumentIds = response.issuedDocumentIds,
                                notIssuedDocuments = response.untrustedDocuments.values +
                                        response.nonIssuedDocuments.values,
                            )
                        }

                        is IssueDocumentsPartialState.Success -> {
                            IssueDocumentsInteractorPartialState.Success(
                                documentIds = response.documentIds
                            )
                        }

                        is IssueDocumentsPartialState.UserAuthRequired -> {
                            IssueDocumentsInteractorPartialState.UserAuthRequired(
                                crypto = response.crypto,
                                resultHandler = response.resultHandler
                            )
                        }

                        is IssueDocumentsPartialState.DeferredSuccess -> {
                            IssueDocumentsInteractorPartialState.DeferredSuccess(
                                successRoute = buildGenericSuccessRouteForDeferred(
                                    issuerName = offer.getIssuerNameLabel(fallback = issuerName),
                                    navigation = navigation
                                )
                            )
                        }
                    }
                }.collect {
                    emit(it)
                }
            } ?: emit(
                IssueDocumentsInteractorPartialState.Failure(
                    errorMessage = genericErrorMsg
                )
            )
        }.safeAsync {
            IssueDocumentsInteractorPartialState.Failure(
                errorMessage = it.localizedMessage ?: genericErrorMsg
            )
        }

    override fun handleUserAuthentication(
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

    private fun buildGenericSuccessRouteForDeferred(
        issuerName: LocalizedLabel,
        navigation: ConfigNavigation
    ): String {
        val successScreenArguments = getDeferredSuccessScreenArguments(issuerName, navigation)
        return generateComposableNavigationLink(
            screen = CommonScreens.Success,
            arguments = successScreenArguments
        )
    }

    private fun getDeferredSuccessScreenArguments(
        issuerName: LocalizedLabel,
        navigation: ConfigNavigation
    ): String {
        val (textElementsConfig, imageConfig, buttonText) = Triple(
            first = SuccessUIConfig.TextElementsConfig(
                text = resourceProvider.getString(R.string.issuance_document_offer_deferred_success_text),
                descriptionResId = R.string.issuance_document_offer_deferred_success_description,
                descriptionArgument = issuerName,
                color = ThemeColorKey.Pending
            ),
            second = SuccessUIConfig.ImageConfig(
                type = SuccessUIConfig.ImageConfig.Type.Drawable(
                    icon = AppIcons.InProgress,
                ),
                tint = ThemeColorKey.Primary,
                screenPercentageSize = PERCENTAGE_25,
            ),
            third = resourceProvider.getString(R.string.issuance_document_offer_deferred_success_primary_button_text)
        )

        return generateComposableArguments(
            mapOf(
                SuccessUIConfig.serializedKeyName to uiSerializer.toBase64(
                    SuccessUIConfig(
                        textElementsConfig = textElementsConfig,
                        imageConfig = imageConfig,
                        buttonConfig = listOf(
                            SuccessUIConfig.ButtonConfig(
                                text = buttonText,
                                style = SuccessUIConfig.ButtonConfig.Style.PRIMARY,
                                navigation = navigation
                            )
                        ),
                        onBackScreenToNavigate = navigation,
                    ),
                    SuccessUIConfig.Parser
                ).orEmpty()
            )
        )
    }
}